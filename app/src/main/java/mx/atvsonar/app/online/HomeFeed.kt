package mx.atvsonar.app.online

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import mx.atvsonar.app.data.Library
import mx.atvsonar.app.data.Matcher
import mx.atvsonar.app.data.Store
import mx.atvsonar.app.data.UNKNOWN_ARTIST
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

/** Lista de canciones online con nombre (mix, top, «porque escuchaste…»). */
data class OnlineList(val key: String, val title: String, val subtitle: String, val cover: String?, val tracks: List<DzTrack>)

data class HomeFeed(
    val mixes: List<OnlineList> = emptyList(),
    val because: OnlineList? = null,
    val similarTo: String = "",
    val similar: List<DzArtist> = emptyList(),
    val fromYourArtists: List<DzAlbum> = emptyList(),
    val topMx: OnlineList? = null,
    val topGlobal: OnlineList? = null,
    val releases: List<DzAlbum> = emptyList(),
    val at: Long = 0,
) {
    val isEmpty get() = mixes.isEmpty() && topMx == null && topGlobal == null && releases.isEmpty()
}

/** Listas online abiertas en esta sesión, por clave (para la pantalla de lista). */
object OnlineLists {
    private val lists = ConcurrentHashMap<String, OnlineList>()
    fun put(l: OnlineList) { lists[l.key] = l; DzRegistry.putAll(l.tracks) }
    fun get(key: String): OnlineList? = lists[key]

    /** Carga una lista por su clave aunque no esté en memoria. */
    suspend fun load(key: String): OnlineList? {
        get(key)?.let { return it }
        val l = when {
            key == "topmx" -> OnlineList(key, "Top México", "Lo más escuchado en México", null, DeezerCatalog.countryTop("Mexico"))
            key == "topglobal" -> OnlineList(key, "Top Global", "Lo más escuchado en el mundo", null, DeezerCatalog.chart(0))
            key.startsWith("genre:") -> {
                val id = key.removePrefix("genre:").substringBefore('|').toLongOrNull() ?: return null
                OnlineList(key, key.substringAfter('|', "Género"), "Lo más escuchado del género", null, DeezerCatalog.chart(id))
            }
            key.startsWith("mood:") -> {
                val q = key.removePrefix("mood:").substringBefore('|')
                val (cover, tracks) = DeezerCatalog.playlistTracks(q)
                OnlineList(key, key.substringAfter('|', q), "Para tu estado de ánimo", cover, tracks)
            }
            key.startsWith("mix:") -> {
                val id = key.removePrefix("mix:").toLongOrNull() ?: return null
                val a = runCatching { DeezerCatalog.artistInfo(id) }.getOrNull()
                OnlineList(key, "Mix de ${a?.name ?: "artista"}", "${a?.name ?: ""} y artistas parecidos", a?.picture, DeezerCatalog.radio(id))
            }
            else -> null
        } ?: return null
        put(l.copy(cover = l.cover ?: l.tracks.firstOrNull()?.coverBig))
        return get(key)
    }
}

/** Arma el inicio tipo Spotify a partir de lo que escuchas (local y online). */
object HomeFeedRepo {
    private const val FRESH_MS = 3L * 60 * 60 * 1000
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _feed = MutableStateFlow(HomeFeed())
    val feed: StateFlow<HomeFeed> = _feed
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error
    private var job: Job? = null
    private var file: File? = null

    fun load(context: Context, force: Boolean = false) {
        if (file == null) {
            file = File(context.filesDir, "home_feed.json")
            runCatching { parse(JSONObject(file!!.readText())) }.getOrNull()?.let { publish(it) }
        }
        if (job?.isActive == true) return
        if (!mx.atvsonar.app.data.Net.isOnline()) return
        if (!force && System.currentTimeMillis() - _feed.value.at < FRESH_MS) return
        job = scope.launch {
            _loading.value = true
            try {
                val f = build()
                publish(f)
                _error.value = null
                runCatching { file?.writeText(toJson(f).toString()) }
            } catch (e: Exception) {
                _error.value = e.message ?: "Sin conexión"
            } finally {
                _loading.value = false
            }
        }
    }

    private fun publish(f: HomeFeed) {
        f.mixes.forEach(OnlineLists::put)
        f.because?.let(OnlineLists::put)
        f.topMx?.let(OnlineLists::put)
        f.topGlobal?.let(OnlineLists::put)
        _feed.value = f
    }

    /** Artistas semilla: lo que más escuchas en línea y en tu biblioteca. */
    private fun seeds(): List<Pair<String, Long>> {
        val st = Store.d
        val lib = Library.state.value
        val online = st.onlineRecent.groupBy { Matcher.norm(it.track.artist) }
            .entries.sortedByDescending { it.value.size * 10 + (it.value.maxOf { p -> p.at } / 86_400_000L).toInt() % 10 }
            .map { it.value.first().track.let { t -> t.artist to t.artistId } }
        val local = lib.artists
            .filter { it.name.isNotBlank() && it.name != UNKNOWN_ARTIST }
            .sortedByDescending { a -> a.songs.sumOf { st.playCounts[it.id] ?: 0 } * 1000 + a.songs.size }
            .map { it.name to 0L }
        val out = LinkedHashMap<String, Pair<String, Long>>()
        // se intercalan para que pese lo uno y lo otro
        val a = online.iterator(); val b = local.iterator()
        while (out.size < 8 && (a.hasNext() || b.hasNext())) {
            if (a.hasNext()) a.next().let { out.putIfAbsent(Matcher.norm(it.first), it) }
            if (out.size < 8 && b.hasNext()) b.next().let { out.putIfAbsent(Matcher.norm(it.first), it) }
        }
        return out.values.toList()
    }

    private suspend fun build(): HomeFeed = coroutineScope {
        val gate = Semaphore(4)
        suspend fun <T> limited(block: suspend () -> T): T? = gate.withPermit { runCatching { block() }.getOrNull() }

        val topMxD = async { limited { DeezerCatalog.countryTop("Mexico") } }
        val topGlD = async { limited { DeezerCatalog.chart(0) } }
        val relD = async { limited { DeezerCatalog.newReleases() } }

        // artistas semilla con su ficha de Deezer
        val artists = seeds().filter { Store.artistLink(it.first) != 0L }.map { (name, id) ->
            async {
                val linked = Store.artistLink(name)
                limited { if (linked != null && linked > 0) DeezerCatalog.artistInfo(linked) else if (id > 0) DeezerCatalog.artistInfo(id) else DeezerCatalog.artistFor(name) }
            }
        }.awaitAll().filterNotNull().filter { it.id > 0 }.distinctBy { it.id }

        val mixes = artists.take(6).map { a ->
            async {
                limited { DeezerCatalog.radio(a.id) }?.takeIf { it.size >= 5 }?.let { tracks ->
                    OnlineList("mix:${a.id}", "Mix de ${a.name}", "${a.name} y artistas parecidos", a.picture ?: tracks.first().coverBig, tracks)
                }
            }
        }.awaitAll().filterNotNull()

        val first = artists.firstOrNull()
        val related = first?.let { limited { DeezerCatalog.related(it.id) } }.orEmpty()
        val because = if (first != null && related.isNotEmpty()) {
            val tops = related.take(6).map { r -> async { limited { DeezerCatalog.artistTop(r.id, 3) }.orEmpty() } }.awaitAll()
            val mixed = (0 until 3).flatMap { i -> tops.mapNotNull { it.getOrNull(i) } }
            OnlineList("because:${first.id}", "Porque escuchaste ${first.name}", "Artistas parecidos a ${first.name}", first.picture, mixed)
                .takeIf { mixed.isNotEmpty() }
        } else null

        val second = artists.getOrNull(1) ?: first
        val similar = if (second != null && second != first) limited { DeezerCatalog.related(second.id) }.orEmpty() else related.drop(6)

        val since = LocalDate.now().minusDays(150).toString()
        val news = artists.take(8).map { a ->
            async { limited { DeezerCatalog.artistAlbums(a.id) }.orEmpty().filter { it.released >= since } }
        }.awaitAll().flatten().distinctBy { it.id }.sortedByDescending { it.released }.take(15)

        val topMx = topMxD.await()
        val topGl = topGlD.await()
        val rel = relD.await()
        if (topMx == null && topGl == null && rel == null && mixes.isEmpty()) error("No se pudo conectar con Deezer")

        HomeFeed(
            mixes = mixes,
            because = because,
            similarTo = second?.name.orEmpty(),
            similar = similar.take(12),
            fromYourArtists = news,
            topMx = topMx?.let { OnlineList("topmx", "Top México", "Lo más escuchado en México", it.firstOrNull()?.coverBig, it) },
            topGlobal = topGl?.let { OnlineList("topglobal", "Top Global", "Lo más escuchado en el mundo", it.firstOrNull()?.coverBig, it) },
            releases = rel.orEmpty().take(20),
            at = System.currentTimeMillis(),
        )
    }

    // ------------------------------------------------------------- caché en disco
    private fun listTo(l: OnlineList) = JSONObject().put("k", l.key).put("t", l.title).put("s", l.subtitle).put("c", l.cover ?: "")
        .put("x", JSONArray().apply { l.tracks.forEach { put(DzJson.to(it)) } })
    private fun listFrom(o: JSONObject?) = o?.let {
        OnlineList(it.optString("k"), it.optString("t"), it.optString("s"), it.optString("c").ifBlank { null },
            it.optJSONArray("x")?.let { a -> (0 until a.length()).mapNotNull { i -> DzJson.from(a.getJSONObject(i)) } }.orEmpty())
    }

    private fun toJson(f: HomeFeed) = JSONObject().apply {
        put("at", f.at)
        put("mixes", JSONArray().apply { f.mixes.forEach { put(listTo(it)) } })
        f.because?.let { put("because", listTo(it)) }
        put("similarTo", f.similarTo)
        put("similar", JSONArray().apply { f.similar.forEach { put(DzJson.artistTo(it)) } })
        put("news", JSONArray().apply { f.fromYourArtists.forEach { put(DzJson.albumTo(it)) } })
        f.topMx?.let { put("topmx", listTo(it)) }
        f.topGlobal?.let { put("topglobal", listTo(it)) }
        put("releases", JSONArray().apply { f.releases.forEach { put(DzJson.albumTo(it)) } })
    }

    private fun parse(o: JSONObject): HomeFeed {
        fun <T> arr(k: String, f: (JSONObject) -> T?) = o.optJSONArray(k)?.let { a -> (0 until a.length()).mapNotNull { f(a.getJSONObject(it)) } }.orEmpty()
        return HomeFeed(
            mixes = arr("mixes") { listFrom(it) },
            because = listFrom(o.optJSONObject("because")),
            similarTo = o.optString("similarTo"),
            similar = arr("similar") { DzJson.artistFrom(it) },
            fromYourArtists = arr("news") { DzJson.albumFrom(it) },
            topMx = listFrom(o.optJSONObject("topmx")),
            topGlobal = listFrom(o.optJSONObject("topglobal")),
            releases = arr("releases") { DzJson.albumFrom(it) },
            at = o.optLong("at"),
        )
    }
}
