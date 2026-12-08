package mx.atvsonar.app.data

import android.content.Context
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LibState(
    val loaded: Boolean = false,
    val scanning: Boolean = false,
    val allSongs: List<Song> = emptyList(),
    val songs: List<Song> = emptyList(),
    val byId: Map<Long, Song> = emptyMap(),
    val albums: List<Album> = emptyList(),
    val albumById: Map<Long, Album> = emptyMap(),
    val artists: List<Artist> = emptyList(),
    val artistByKey: Map<String, Artist> = emptyMap(),
    val folders: List<Folder> = emptyList(),
    val folderByPath: Map<String, Folder> = emptyMap(),
    val genres: Map<String, List<Song>> = emptyMap(),
    val hiddenByFolder: Int = 0,
    val hiddenShort: Int = 0,
    val tree: FolderTree = FolderTree(),
) {
    fun artist(name: String) = artistByKey[name.lowercase()]
}

/** Árbol de carpetas (de todos los audios encontrados, sin filtrar) para el explorador. */
data class FolderTree(
    val roots: List<String> = emptyList(),
    val totals: Map<String, Int> = emptyMap(),
    val direct: Map<String, Int> = emptyMap(),
    val children: Map<String, List<String>> = emptyMap(),
)

object FolderRules {
    fun under(path: String, root: String) = root == "/" || path == root || path.startsWith("$root/")

    /** La regla más específica (ruta más larga) gana. Con scanAll todo empieza incluido. */
    fun isIncluded(folder: String, scanAll: Boolean, includes: List<String>, excludes: List<String>): Boolean {
        val inc = maxOf(if (scanAll) 0 else -1, includes.filter { under(folder, it) }.maxOfOrNull { it.length } ?: -1)
        if (inc < 0) return false
        val exc = excludes.filter { under(folder, it) }.maxOfOrNull { it.length } ?: -1
        return exc < inc
    }

    fun storageLabel(root: String): String = when {
        root.matches(Regex("/storage/emulated/0")) -> "Memoria interna"
        root.matches(Regex("/storage/emulated/\\d+")) -> "Memoria interna (" + root.substringAfterLast('/') + ")"
        root.startsWith("/storage/") -> "Tarjeta SD / USB (" + root.removePrefix("/storage/") + ")"
        else -> root
    }

    fun isStorageRoot(p: String) = p.matches(Regex("/storage/emulated/\\d+")) ||
        p.matches(Regex("/storage/[^/]+")) || p == "/" || p.matches(Regex("/mnt/[^/]+"))

    /** Ruta para mostrar: "Memoria interna › Music › Rock". */
    fun pretty(path: String): String {
        var p = path
        var root = ""
        while (p.isNotEmpty() && p != "/") {
            if (isStorageRoot(p)) { root = p; break }
            p = p.substringBeforeLast('/', "")
        }
        if (root.isEmpty()) return path
        val rest = path.removePrefix(root).trim('/')
        return if (rest.isEmpty()) storageLabel(root) else storageLabel(root) + " › " + rest.replace("/", " › ")
    }
}

object Library {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(LibState())
    val state: StateFlow<LibState> = _state
    private var started = false
    private var scanJob: Job? = null
    private var raw: List<Song> = emptyList()

    internal fun setForPreview(songs: List<Song>) { raw = songs; rebuild() }

    fun start(context: Context) {
        val app = context.applicationContext
        Store.init(app)
        if (started) return
        started = true
        scope.launch {
            Store.data.map { listOf(it.scanAll, it.includes, it.excludes, it.minDurationSec) }
                .distinctUntilChanged()
                .collect { if (_state.value.loaded) rebuild() }
        }
        app.contentResolver.registerContentObserver(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true,
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) { rescan(app, debounceMs = 2500) }
            },
        )
        rescan(app)
    }

    fun rescan(context: Context, debounceMs: Long = 0) {
        val app = context.applicationContext
        scanJob?.cancel()
        scanJob = scope.launch {
            if (debounceMs > 0) delay(debounceMs)
            _state.value = _state.value.copy(scanning = true)
            raw = withContext(Dispatchers.IO) { runCatching { Scanner.scan(app) }.getOrElse { raw } }
            rebuild()
        }
    }

    private fun rebuild() {
        val s = Store.d
        val all = raw
        val minMs = s.minDurationSec * 1000L
        var short = 0
        var hidden = 0
        val songs = all.filter { song ->
            when {
                song.durationMs in 1 until minMs -> { short++; false }
                !FolderRules.isIncluded(song.folder, s.scanAll, s.includes, s.excludes) -> { hidden++; false }
                else -> true
            }
        }.sortedBy { it.title.lowercase() }

        val albums = songs.groupBy { it.albumId }.map { (id, list) ->
            val sorted = list.sortedWith(compareBy({ it.track.takeIf { t -> t > 0 } ?: Int.MAX_VALUE }, { it.title.lowercase() }))
            val aa = list.map { it.albumArtist }.firstOrNull { it.isNotBlank() }
            val artistsCount = list.groupingBy { it.artist }.eachCount()
            val artist = aa ?: if (artistsCount.size > 3) "Varios artistas" else artistsCount.maxByOrNull { it.value }!!.key
            Album(id, list.first().album, artist, list.maxOf { it.year }, sorted, list.maxOf { it.dateAdded })
        }.sortedBy { it.title.lowercase() }

        val artistSongs = LinkedHashMap<String, MutableList<Song>>()
        val artistName = HashMap<String, String>()
        for (song in songs) for (a in song.artists) {
            val k = a.lowercase()
            if (k !in artistName) artistName[k] = a
            artistSongs.getOrPut(k) { mutableListOf() }.add(song)
        }
        val albumById = albums.associateBy { it.id }
        val artists = artistSongs.map { (k, list) ->
            val albs = list.map { it.albumId }.distinct().mapNotNull { albumById[it] }.sortedByDescending { it.year }
            Artist(artistName[k]!!, list, albs)
        }.sortedBy { it.name.lowercase() }

        val folders = songs.groupBy { it.folder }.map { (p, list) ->
            Folder(p, list.sortedWith(compareBy({ it.track.takeIf { t -> t > 0 } ?: Int.MAX_VALUE }, { it.title.lowercase() })))
        }.sortedBy { it.name.lowercase() }

        val genres = songs.filter { it.genre.isNotBlank() }.groupBy { it.genre.trim() }

        _state.value = LibState(
            loaded = true, scanning = false,
            allSongs = all, songs = songs, byId = songs.associateBy { it.id },
            albums = albums, albumById = albumById,
            artists = artists, artistByKey = artists.associateBy { it.name.lowercase() },
            folders = folders, folderByPath = folders.associateBy { it.path },
            genres = genres, hiddenByFolder = hidden, hiddenShort = short,
            tree = buildTree(all),
        )
    }

    private fun buildTree(all: List<Song>): FolderTree {
        val direct = all.groupingBy { it.folder }.eachCount()
        val totals = HashMap<String, Int>()
        val children = HashMap<String, MutableSet<String>>()
        val roots = LinkedHashSet<String>()
        for ((folder, n) in direct) {
            var p = folder
            while (true) {
                totals[p] = (totals[p] ?: 0) + n
                if (FolderRules.isStorageRoot(p)) { roots += p; break }
                val parent = p.substringBeforeLast('/', "")
                if (parent.isEmpty()) { roots += p; break }
                children.getOrPut(parent) { mutableSetOf() }.add(p)
                p = parent
            }
        }
        return FolderTree(
            roots = roots.sortedWith(compareBy({ !it.startsWith("/storage/emulated") }, { it })),
            totals = totals, direct = direct,
            children = children.mapValues { (_, v) -> v.sortedBy { it.substringAfterLast('/').lowercase() } },
        )
    }
}

object Scanner {
    fun scan(context: Context): List<Song> {
        val cr = context.contentResolver
        val cols = mutableListOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.TRACK, MediaStore.Audio.Media.YEAR, MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.DATE_ADDED, MediaStore.Audio.Media.MIME_TYPE, MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.DATE_MODIFIED,
        )
        if (Build.VERSION.SDK_INT >= 29) { cols += MediaStore.Audio.Media.RELATIVE_PATH; cols += MediaStore.Audio.Media.VOLUME_NAME }
        if (Build.VERSION.SDK_INT >= 30) { cols += MediaStore.Audio.Media.GENRE; cols += MediaStore.Audio.Media.ALBUM_ARTIST }
        val out = ArrayList<Song>()
        cr.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cols.toTypedArray(),
            "${MediaStore.Audio.Media.IS_MUSIC} != 0", null, null,
        )?.use { c ->
            fun idx(n: String) = c.getColumnIndex(n)
            val iId = idx(MediaStore.Audio.Media._ID); val iTitle = idx(MediaStore.Audio.Media.TITLE)
            val iArtist = idx(MediaStore.Audio.Media.ARTIST); val iAlbum = idx(MediaStore.Audio.Media.ALBUM)
            val iAlbumId = idx(MediaStore.Audio.Media.ALBUM_ID); val iDur = idx(MediaStore.Audio.Media.DURATION)
            val iTrack = idx(MediaStore.Audio.Media.TRACK); val iYear = idx(MediaStore.Audio.Media.YEAR)
            val iData = idx(MediaStore.Audio.Media.DATA); val iAdded = idx(MediaStore.Audio.Media.DATE_ADDED)
            val iMime = idx(MediaStore.Audio.Media.MIME_TYPE); val iSize = idx(MediaStore.Audio.Media.SIZE)
            val iName = idx(MediaStore.Audio.Media.DISPLAY_NAME)
            val iMod = idx(MediaStore.Audio.Media.DATE_MODIFIED)
            val iRel = idx("relative_path"); val iVol = idx("volume_name")
            val iGenre = idx("genre"); val iAA = idx("album_artist")
            fun str(i: Int) = if (i >= 0) c.getString(i)?.trim().orEmpty() else ""
            fun long(i: Int) = if (i >= 0) c.getLong(i) else 0L
            while (c.moveToNext()) {
                val name = str(iName)
                var path = str(iData)
                if (path.isEmpty()) {
                    val vol = str(iVol)
                    val base = if (vol.isEmpty() || vol == "external_primary") "/storage/emulated/0" else "/storage/" + vol.uppercase()
                    path = base + "/" + str(iRel).trim('/') + "/" + name
                }
                val folder = path.substringBeforeLast('/', "/").ifEmpty { "/" }
                val title = str(iTitle).ifEmpty { name.substringBeforeLast('.') }
                val artist = str(iArtist).let { if (it.isEmpty() || it == "<unknown>") UNKNOWN_ARTIST else it }
                val album = str(iAlbum).let { if (it.isEmpty() || it == "<unknown>") UNKNOWN_ALBUM else it }
                var song = Song(
                    id = long(iId), title = title, artist = artist, album = album, albumId = long(iAlbumId),
                    albumArtist = str(iAA).let { if (it == "<unknown>") "" else it },
                    durationMs = long(iDur), track = long(iTrack).toInt(), year = long(iYear).toInt(),
                    genre = str(iGenre), path = path, folder = folder, dateAdded = long(iAdded),
                    mime = str(iMime), size = long(iSize),
                )
                if (TagReader.needsOwnReader(path, song.mime, artist, title)) {
                    val tags = TagReader.read(context, song.id, "${long(iMod)}:${song.size}")
                    if (tags != null && !tags.isEmpty) song = applyTags(song, tags)
                }
                out += song
            }
        }
        TagReader.saveIfDirty()
        return out
    }

    /** Usa las etiquetas leídas por TagLib en lugar de lo que dio MediaStore. */
    fun applyTags(s: Song, t: TagData): Song {
        val album = t.album.ifBlank { s.album }
        val albumArtist = t.albumArtist
        // MediaStore agrupa estos archivos mal (o por carpeta): se crea un id de álbum propio
        val albumId = if (t.album.isNotBlank()) {
            SYNTH_ALBUM + (("$album|" + albumArtist.ifBlank { s.folder }).lowercase().hashCode().toLong() and 0xffffffffL)
        } else s.albumId
        return s.copy(
            title = t.title.ifBlank { s.title },
            artist = t.artist.ifBlank { s.artist },
            album = album, albumId = albumId, albumArtist = albumArtist.ifBlank { s.albumArtist },
            year = t.year.take(4).toIntOrNull() ?: s.year,
            track = (t.track.toIntOrNull() ?: 0).let { n -> if (n > 0) (t.disc.toIntOrNull() ?: 0) * 1000 + n else s.track },
            genre = t.genre.ifBlank { s.genre },
        )
    }

    const val SYNTH_ALBUM = 9_000_000_000_000L
}
