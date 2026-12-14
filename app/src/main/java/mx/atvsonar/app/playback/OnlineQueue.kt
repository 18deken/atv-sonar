package mx.atvsonar.app.playback

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import mx.atvsonar.app.data.Song
import mx.atvsonar.app.data.YtCandidate
import mx.atvsonar.app.online.DzRegistry
import mx.atvsonar.app.online.DzTrack
import mx.atvsonar.app.online.LocalMatch
import mx.atvsonar.app.online.MatchTarget
import mx.atvsonar.app.online.TrackMatcher
import mx.atvsonar.app.online.YtDlpResolver
import java.util.concurrent.ConcurrentHashMap

/** Prefijo de mediaId para canciones de Deezer que se resuelven al momento de sonar. */
const val DZ_PREFIX = "dz:"

/** Id de Deezer si es una canción online del catálogo, o null. */
val Song.deezerId: Long?
    get() = if (path.startsWith(DZ_PREFIX)) path.removePrefix(DZ_PREFIX).toLongOrNull() else null

/** Canción que no es un archivo del teléfono (catálogo o video). */
val Song.isOnline: Boolean get() = path.startsWith(DZ_PREFIX) || path.startsWith("remote:")

/** Portada remota para canciones online. */
fun onlineArtOf(song: Song): String? =
    song.deezerId?.let { DzRegistry.get(it)?.coverBig ?: DzRegistry.get(it)?.coverSmall }
        ?: song.remoteVideoId?.let { OnlineSession.get(it)?.artworkUrl }

/** Construye los MediaItem de una fila mixta: lo que ya está en el teléfono suena local. */
object OnlineItems {
    fun item(t: DzTrack): MediaItem {
        DzRegistry.put(t)
        // la ficha viaja en la URI: el servicio puede resolverla aunque la app se haya cerrado
        val uri = Uri.Builder().scheme("sonar").authority("dz").appendPath(t.id.toString())
            .appendQueryParameter("t", t.title).appendQueryParameter("a", t.artist)
            .appendQueryParameter("ai", t.artistId.toString()).appendQueryParameter("al", t.album)
            .appendQueryParameter("ali", t.albumId.toString()).appendQueryParameter("d", t.durationSec.toString())
            .appendQueryParameter("cs", t.coverSmall.orEmpty()).appendQueryParameter("cb", t.coverBig.orEmpty())
            .build()
        return MediaItem.Builder()
            .setMediaId(DZ_PREFIX + t.id)
            .setUri(uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(t.title)
                    .setArtist(t.artist)
                    .setAlbumTitle(t.album)
                    .setArtworkUri((t.coverBig ?: t.coverSmall)?.let(Uri::parse))
                    .setIsPlayable(true)
                    .setIsBrowsable(false)
                    .setExtras(Bundle().apply { putLong("deezerId", t.id); putLong("durationMs", t.durationSec * 1000L) })
                    .build(),
            )
            .build()
    }

    fun forQueue(tracks: List<DzTrack>): List<MediaItem> = tracks.map { t ->
        LocalMatch.find(t)?.let { MediaItems.from(it) } ?: item(t)
    }

    fun trackFrom(uri: Uri): DzTrack? {
        if (uri.scheme != "sonar" || uri.authority != "dz") return null
        val id = uri.lastPathSegment?.toLongOrNull() ?: return null
        DzRegistry.get(id)?.let { return it }
        fun q(k: String) = uri.getQueryParameter(k).orEmpty()
        return DzTrack(
            id = id, title = q("t"), artist = q("a"), artistId = q("ai").toLongOrNull() ?: 0,
            album = q("al"), albumId = q("ali").toLongOrNull() ?: 0, durationSec = q("d").toIntOrNull() ?: 0,
            coverSmall = q("cs").ifBlank { null }, coverBig = q("cb").ifBlank { null },
        ).also { DzRegistry.put(it) }
    }
}

/**
 * Convierte una canción de Deezer en audio reproducible justo antes de que suene:
 * archivo local si ya la tienes, o la mejor coincidencia en línea vía yt-dlp.
 */
object OnlineResolver {
    data class Resolved(val uri: Uri, val headers: Map<String, String>, val videoId: String?, val at: Long)

    private const val TTL_MS = 3L * 60 * 60 * 1000   // las URL de audio caducan en unas horas
    private val cache = ConcurrentHashMap<Long, Resolved>()
    private val locks = ConcurrentHashMap<Long, Mutex>()
    /** Versión elegida a mano en «¿Es alguna de estas?» o ya resuelta, por id de Deezer. */
    private val chosen = ConcurrentHashMap<Long, YtCandidate>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var appContext: Context? = null
    /** Canciones de Deezer que se están buscando en línea ahora mismo (para el indicador «Buscando…»). */
    val resolving = kotlinx.coroutines.flow.MutableStateFlow<Set<Long>>(emptySet())

    fun init(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        mx.atvsonar.app.online.OnlineSearch.init(context)
        scope.launch { loadMatches() }
    }

    // ---- coincidencias recordadas (Deezer -> video), para que sigan sonando aunque falle la búsqueda
    private fun matchesFile() = appContext?.let { java.io.File(it.filesDir, "matches.json") }

    private fun loadMatches() = runCatching {
        val f = matchesFile() ?: return@runCatching
        if (!f.exists()) return@runCatching
        val o = org.json.JSONObject(f.readText())
        o.keys().forEach { k ->
            val j = o.getJSONObject(k)
            chosen.putIfAbsent(k.toLong(), YtCandidate(j.getString("v"), j.optString("t"), listOf(j.optString("a")).filter { it.isNotBlank() },
                j.optString("al"), j.optInt("d"), j.optBoolean("o"), j.optBoolean("iv"), null))
        }
    }

    @Volatile private var saveJob: kotlinx.coroutines.Job? = null
    private fun saveMatchesLater() {
        saveJob?.cancel()
        saveJob = scope.launch {
            kotlinx.coroutines.delay(2000)
            runCatching {
                val o = org.json.JSONObject()
                chosen.entries.toList().takeLast(5000).forEach { (k, c) ->
                    o.put(k.toString(), org.json.JSONObject().put("v", c.videoId).put("t", c.title).put("a", c.artist)
                        .put("al", c.album).put("d", c.durationSec).put("o", c.officialAudio).put("iv", c.isVideo))
                }
                val f = matchesFile() ?: return@runCatching
                val tmp = java.io.File(f.path + ".tmp"); tmp.writeText(o.toString()); tmp.renameTo(f)
            }
        }
    }

    fun choose(deezerId: Long, c: YtCandidate) { chosen[deezerId] = c; cache.remove(deezerId); saveMatchesLater() }
    fun chosen(deezerId: Long): YtCandidate? = chosen[deezerId]
    fun videoIdOf(deezerId: Long): String? = cache[deezerId]?.videoId ?: chosen[deezerId]?.videoId

    /** Busca la mejor versión en línea (sin resolver el audio). Usa la elegida si la hay. */
    suspend fun candidate(t: DzTrack): YtCandidate {
        chosen[t.id]?.let { return it }
        val r = TrackMatcher.find(MatchTarget(t.title, t.artist, t.album, t.durationSec))
        val best = r.best ?: error("No se encontró «${t.title}» en línea")
        // en una fila no se puede preguntar: se acepta la mejor si es razonable
        if (!r.confident && best.score < 0.55) error("No hay una versión confiable de «${t.title}»")
        chosen[t.id] = best.candidate
        saveMatchesLater()
        return best.candidate
    }

    suspend fun resolve(t: DzTrack): Resolved {
        cache[t.id]?.takeIf { System.currentTimeMillis() - it.at < TTL_MS }?.let { return it }
        val lock = locks.getOrPut(t.id) { Mutex() }
        return lock.withLock {
            cache[t.id]?.takeIf { System.currentTimeMillis() - it.at < TTL_MS }?.let { return@withLock it }
            val ctx = appContext ?: error("Motor no listo")
            val local = LocalMatch.find(t)
            if (local == null) resolving.value = resolving.value + t.id
            try {
            val r = if (local != null) {
                Resolved(local.uri, emptyMap(), null, System.currentTimeMillis())
            } else {
                val c = candidate(t)
                val track = YtDlpResolver.resolveYouTubeAudio(ctx, c.videoId, t.title, t.coverBig, deezer = t)
                Resolved(Uri.parse(track.audioUrl), RemoteHeaders.forUri(Uri.parse(track.audioUrl)).orEmpty(), c.videoId, System.currentTimeMillis())
            }
            cache[t.id] = r
            r
            } finally { resolving.value = resolving.value - t.id }
        }
    }

    /** Llamado desde el hilo de carga de ExoPlayer (puede bloquear). */
    fun resolveBlocking(uri: Uri): Resolved? {
        val t = OnlineItems.trackFrom(uri) ?: return null
        return runBlocking { resolve(t) }
    }

    /** Prepara por adelantado (la siguiente canción de la fila). */
    fun prefetch(t: DzTrack) {
        if (cache[t.id]?.let { System.currentTimeMillis() - it.at < TTL_MS } == true) return
        scope.launch { runCatching { resolve(t) } }
    }
}
