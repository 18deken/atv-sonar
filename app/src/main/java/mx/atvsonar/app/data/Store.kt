package mx.atvsonar.app.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class SavedQueue(
    val ids: List<Long> = emptyList(),
    val index: Int = 0,
    val positionMs: Long = 0,
    val contextKey: String = "",
    val contextLabel: String = "",
    val shuffle: Boolean = false,
    val repeat: Int = 0,
)

data class StoreData(
    val scanAll: Boolean = true,                // true = todo el teléfono (las incluidas sirven para rescatar subcarpetas)
    val includes: List<String> = emptyList(),
    val excludes: List<String> = emptyList(),
    val minDurationSec: Int = 30,
    val likes: Map<Long, Long> = emptyMap(),    // id -> momento en que se agregó
    val playlists: List<Playlist> = emptyList(),
    val playCounts: Map<Long, Int> = emptyMap(),
    val lastPlayedSong: Map<Long, Long> = emptyMap(),
    val contexts: Map<String, Long> = emptyMap(), // colección -> última vez reproducida
    val recentSearches: List<String> = emptyList(), // claves de colección o "song:ID"
    val queue: SavedQueue = SavedQueue(),
    val tagSource: String = "spotify",   // "spotify" | "deezer"
    val spotifyId: String = "",
    val spotifySecret: String = "",
    val artistPhotos: Boolean = true,
    val lyricsOnline: Boolean = true,
    val mxmKey: String = "",
    val autoplayRandom: Boolean = true,
    val onlineRecent: List<OnlinePlay> = emptyList(),  // canciones online escuchadas (más reciente primero)
    val pendingLikes: Set<String> = emptySet(),        // videoId descargándose con «+»: se agregan a Me gusta al terminar
    val pendingPlaylist: Map<String, String> = emptyMap(), // videoId -> playlist a la que se agrega al terminar la descarga
    val likesImported: Boolean = false,                // ya se agregó toda la biblioteca a Me gusta
    val artistLinks: Map<String, Long> = emptyMap(),   // artista (nombre normalizado) -> id de Deezer elegido a mano; 0 = solo biblioteca
    val coverNoTitle: Set<String> = emptySet(),        // playlists sin el nombre sobre la portada
    val precacheOnData: Boolean = true,                // precargar la fila también con datos móviles
)

data class OnlinePlay(val at: Long, val track: mx.atvsonar.app.online.DzTrack)

object Store {
    private lateinit var file: File
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var saveJob: Job? = null
    private val _data = MutableStateFlow(StoreData())
    val data: StateFlow<StoreData> = _data
    private var ready = false

    @Synchronized
    fun init(context: Context) {
        if (ready) return
        file = File(context.filesDir, "sonar.json")
        _data.value = runCatching { parse(JSONObject(file.readText())) }.getOrElse { StoreData() }
        ready = true
    }

    val d: StoreData get() = _data.value

    private fun edit(block: (StoreData) -> StoreData) {
        _data.update(block)
        saveJob?.cancel()
        saveJob = scope.launch { delay(400); writeNow() }
    }

    fun flush() { saveJob?.cancel(); scope.launch { writeNow() } }

    @Synchronized
    private fun writeNow() {
        runCatching {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(toJson(_data.value).toString())
            tmp.renameTo(file)
        }
    }

    // ---------- carpetas ----------
    fun addInclude(path: String) = edit { s ->
        val p = normalize(path)
        s.copy(includes = (s.includes.filterNot { it == p } + p).sorted(), excludes = s.excludes.filterNot { it == p })
    }
    fun addExclude(path: String) = edit { s ->
        val p = normalize(path)
        s.copy(excludes = (s.excludes.filterNot { it == p } + p).sorted(), includes = s.includes.filterNot { it == p })
    }
    fun removeRule(path: String) = edit { s -> s.copy(includes = s.includes - path, excludes = s.excludes - path) }
    fun setScanAll(all: Boolean) = edit { it.copy(scanAll = all) }
    fun setMinDuration(sec: Int) = edit { it.copy(minDurationSec = sec) }

    // ---------- me gusta ----------
    fun isLiked(id: Long) = d.likes.containsKey(id)
    fun toggleLike(id: Long) = edit { s ->
        s.copy(likes = if (s.likes.containsKey(id)) s.likes - id else s.likes + (id to System.currentTimeMillis()))
    }

    // ---------- playlists ----------
    fun createPlaylist(name: String, songs: List<Long> = emptyList()): String {
        val id = UUID.randomUUID().toString().take(8)
        edit { s -> s.copy(playlists = s.playlists + Playlist(id, name.trim().ifEmpty { "Mi playlist" }, songs.distinct(), System.currentTimeMillis())) }
        return id
    }
    fun renamePlaylist(id: String, name: String) = edit { s ->
        s.copy(playlists = s.playlists.map { if (it.id == id) it.copy(name = name.trim().ifEmpty { it.name }) else it })
    }
    fun deletePlaylist(id: String) = edit { s ->
        s.copy(playlists = s.playlists.filterNot { it.id == id }, contexts = s.contexts - Keys.playlist(id))
    }
    fun addToPlaylist(id: String, songs: List<Long>) = edit { s ->
        s.copy(playlists = s.playlists.map { p -> if (p.id == id) p.copy(songIds = p.songIds + songs.filterNot { it in p.songIds }) else p })
    }
    fun forgetSongs(ids: Set<Long>) = edit { s ->
        s.copy(
            likes = s.likes - ids, playCounts = s.playCounts - ids, lastPlayedSong = s.lastPlayedSong - ids,
            playlists = s.playlists.map { p -> p.copy(songIds = p.songIds.filterNot { it in ids }) },
            recentSearches = s.recentSearches.filterNot { k -> k.startsWith("song:") && k.removePrefix("song:").toLongOrNull() in ids },
            queue = s.queue.copy(ids = s.queue.ids.filterNot { it in ids }),
        )
    }

    fun removeFromPlaylist(id: String, songId: Long) = edit { s ->
        s.copy(playlists = s.playlists.map { p -> if (p.id == id) p.copy(songIds = p.songIds - songId) else p })
    }
    fun movePlaylistSong(id: String, from: Int, to: Int) = edit { s ->
        s.copy(playlists = s.playlists.map { p ->
            if (p.id != id || from !in p.songIds.indices || to !in p.songIds.indices) p
            else p.copy(songIds = p.songIds.toMutableList().apply { add(to, removeAt(from)) })
        })
    }

    // ---------- online ----------
    fun recordOnline(t: mx.atvsonar.app.online.DzTrack) = edit { s ->
        s.copy(onlineRecent = (listOf(OnlinePlay(System.currentTimeMillis(), t)) + s.onlineRecent.filterNot { it.track.id == t.id }).take(80))
    }
    fun addPendingLike(videoId: String) = edit { s -> s.copy(pendingLikes = s.pendingLikes + videoId) }
    fun removePendingLike(videoId: String) = edit { s -> s.copy(pendingLikes = s.pendingLikes - videoId) }
    fun like(id: Long) = edit { s -> if (s.likes.containsKey(id)) s else s.copy(likes = s.likes + (id to System.currentTimeMillis())) }
    /** Agrega varias a Me gusta de una vez (id -> momento). */
    fun likeMany(items: Map<Long, Long>) = edit { s ->
        val add = items.filterKeys { !s.likes.containsKey(it) }
        if (add.isEmpty() && s.likesImported) s else s.copy(likes = s.likes + add, likesImported = true)
    }
    fun linkArtist(name: String, deezerId: Long) = edit { s -> s.copy(artistLinks = s.artistLinks + (Matcher.norm(name) to deezerId)) }
    fun unlinkArtist(name: String) = edit { s -> s.copy(artistLinks = s.artistLinks - Matcher.norm(name)) }
    fun artistLink(name: String): Long? = d.artistLinks[Matcher.norm(name)]
    fun setCoverTitle(collKey: String, show: Boolean) = edit { s -> s.copy(coverNoTitle = if (show) s.coverNoTitle - collKey else s.coverNoTitle + collKey) }
    fun addPendingPlaylist(videoId: String, playlistId: String) = edit { s -> s.copy(pendingPlaylist = s.pendingPlaylist + (videoId to playlistId)) }
    fun removePendingPlaylist(videoId: String) = edit { s -> s.copy(pendingPlaylist = s.pendingPlaylist - videoId) }

    // ---------- historial ----------
    fun recordPlay(id: Long) = edit { s ->
        s.copy(
            playCounts = s.playCounts + (id to ((s.playCounts[id] ?: 0) + 1)),
            lastPlayedSong = (s.lastPlayedSong + (id to System.currentTimeMillis())).let { m ->
                if (m.size > 600) m.entries.sortedByDescending { it.value }.take(500).associate { it.key to it.value } else m
            },
        )
    }
    fun recordContext(key: String) {
        if (key.isEmpty() || key == Keys.ALL) return
        edit { s -> s.copy(contexts = (s.contexts + (key to System.currentTimeMillis())).let { m ->
            if (m.size > 80) m.entries.sortedByDescending { it.value }.take(60).associate { it.key to it.value } else m
        }) }
    }
    fun removeContext(key: String) = edit { s -> s.copy(contexts = s.contexts - key) }
    fun addRecentSearch(key: String) = edit { s -> s.copy(recentSearches = (listOf(key) + s.recentSearches.filterNot { it == key }).take(20)) }
    fun removeRecentSearch(key: String) = edit { s -> s.copy(recentSearches = s.recentSearches - key) }
    fun clearRecentSearches() = edit { s -> s.copy(recentSearches = emptyList()) }

    fun setTagSource(src: String) = edit { it.copy(tagSource = src) }
    fun setArtistPhotos(on: Boolean) = edit { it.copy(artistPhotos = on) }
    fun setLyricsOnline(on: Boolean) = edit { it.copy(lyricsOnline = on) }
    fun setAutoplayRandom(on: Boolean) = edit { it.copy(autoplayRandom = on) }
    fun setPrecacheOnData(on: Boolean) = edit { it.copy(precacheOnData = on) }
    fun setMxmKey(k: String) = edit { it.copy(mxmKey = k.trim()) }
    fun setSpotifyKeys(id: String, secret: String) = edit { it.copy(spotifyId = id.trim(), spotifySecret = secret.trim()) }

    fun saveQueue(q: SavedQueue) = edit { it.copy(queue = q) }

    fun normalize(path: String) = path.trimEnd('/').ifEmpty { "/" }

    // ---------- JSON ----------
    private fun toJson(s: StoreData) = JSONObject().apply {
        put("v", 1)
        put("scanAll", s.scanAll)
        put("includes", JSONArray(s.includes))
        put("excludes", JSONArray(s.excludes))
        put("minDurationSec", s.minDurationSec)
        put("likes", JSONObject().apply { s.likes.forEach { (k, v) -> put(k.toString(), v) } })
        put("playlists", JSONArray().apply {
            s.playlists.forEach { p ->
                put(JSONObject().put("id", p.id).put("name", p.name).put("created", p.created)
                    .put("songs", JSONArray(p.songIds)))
            }
        })
        put("playCounts", JSONObject().apply { s.playCounts.forEach { (k, v) -> put(k.toString(), v) } })
        put("lastPlayedSong", JSONObject().apply { s.lastPlayedSong.forEach { (k, v) -> put(k.toString(), v) } })
        put("contexts", JSONObject().apply { s.contexts.forEach { (k, v) -> put(k, v) } })
        put("recentSearches", JSONArray(s.recentSearches))
        put("tagSource", s.tagSource); put("spotifyId", s.spotifyId); put("spotifySecret", s.spotifySecret)
        put("artistPhotos", s.artistPhotos); put("lyricsOnline", s.lyricsOnline); put("mxmKey", s.mxmKey); put("autoplayRandom", s.autoplayRandom)
        put("onlineRecent", JSONArray().apply {
            s.onlineRecent.forEach { put(mx.atvsonar.app.online.DzJson.to(it.track).put("at", it.at)) }
        })
        put("pendingLikes", JSONArray(s.pendingLikes.toList()))
        put("pendingPlaylist", JSONObject().apply { s.pendingPlaylist.forEach { (k, v) -> put(k, v) } })
        put("likesImported", s.likesImported)
        put("artistLinks", JSONObject().apply { s.artistLinks.forEach { (k, v) -> put(k, v) } })
        put("coverNoTitle", JSONArray(s.coverNoTitle.toList()))
        put("precacheOnData", s.precacheOnData)
        put("queue", JSONObject().apply {
            put("ids", JSONArray(s.queue.ids)); put("index", s.queue.index); put("pos", s.queue.positionMs)
            put("ctx", s.queue.contextKey); put("label", s.queue.contextLabel)
            put("shuffle", s.queue.shuffle); put("repeat", s.queue.repeat)
        })
    }

    private fun parse(o: JSONObject): StoreData {
        fun strs(a: JSONArray?) = (0 until (a?.length() ?: 0)).map { a!!.getString(it) }
        fun longs(a: JSONArray?) = (0 until (a?.length() ?: 0)).map { a!!.getLong(it) }
        fun longMap(m: JSONObject?) = m?.keys()?.asSequence()?.associate { it.toLong() to m.getLong(it) } ?: emptyMap()
        val q = o.optJSONObject("queue")
        return StoreData(
            scanAll = o.optBoolean("scanAll", true),
            includes = strs(o.optJSONArray("includes")),
            excludes = strs(o.optJSONArray("excludes")),
            minDurationSec = o.optInt("minDurationSec", 30),
            likes = longMap(o.optJSONObject("likes")),
            playlists = o.optJSONArray("playlists")?.let { a ->
                (0 until a.length()).map { i ->
                    val p = a.getJSONObject(i)
                    Playlist(p.getString("id"), p.getString("name"), longs(p.optJSONArray("songs")), p.optLong("created"))
                }
            } ?: emptyList(),
            playCounts = o.optJSONObject("playCounts")?.let { m -> m.keys().asSequence().associate { it.toLong() to m.getInt(it) } } ?: emptyMap(),
            lastPlayedSong = longMap(o.optJSONObject("lastPlayedSong")),
            contexts = o.optJSONObject("contexts")?.let { m -> m.keys().asSequence().associateWith { m.getLong(it) } } ?: emptyMap(),
            recentSearches = strs(o.optJSONArray("recentSearches")),
            tagSource = o.optString("tagSource", "spotify"),
            spotifyId = o.optString("spotifyId"), spotifySecret = o.optString("spotifySecret"),
            artistPhotos = o.optBoolean("artistPhotos", true), lyricsOnline = o.optBoolean("lyricsOnline", true), mxmKey = o.optString("mxmKey"), autoplayRandom = o.optBoolean("autoplayRandom", true),
            onlineRecent = o.optJSONArray("onlineRecent")?.let { a ->
                (0 until a.length()).mapNotNull { i ->
                    val j = a.getJSONObject(i)
                    mx.atvsonar.app.online.DzJson.from(j)?.let { OnlinePlay(j.optLong("at"), it) }
                }
            } ?: emptyList(),
            pendingLikes = strs(o.optJSONArray("pendingLikes")).toSet(),
            pendingPlaylist = o.optJSONObject("pendingPlaylist")?.let { m -> m.keys().asSequence().associateWith { m.getString(it) } } ?: emptyMap(),
            likesImported = o.optBoolean("likesImported"),
            artistLinks = o.optJSONObject("artistLinks")?.let { m -> m.keys().asSequence().associateWith { m.getLong(it) } } ?: emptyMap(),
            coverNoTitle = strs(o.optJSONArray("coverNoTitle")).toSet(),
            precacheOnData = o.optBoolean("precacheOnData", true),
            queue = if (q == null) SavedQueue() else SavedQueue(
                longs(q.optJSONArray("ids")), q.optInt("index"), q.optLong("pos"),
                q.optString("ctx"), q.optString("label"), q.optBoolean("shuffle"), q.optInt("repeat"),
            ),
        )
    }
}
