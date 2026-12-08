package mx.atvsonar.app.data

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore

data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val albumArtist: String,
    val durationMs: Long,
    val track: Int,
    val year: Int,
    val genre: String,
    val path: String,      // ruta completa del archivo
    val folder: String,    // carpeta que lo contiene
    val dateAdded: Long,   // segundos
    val mime: String,
    val size: Long,
) {
    val uri: Uri get() = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
    val artists: List<String> by lazy { splitArtists(artist) }
}

data class Album(
    val id: Long,
    val title: String,
    val artist: String,
    val year: Int,
    val songs: List<Song>,
    val dateAdded: Long,
)

data class Artist(
    val name: String,
    val songs: List<Song>,
    val albums: List<Album>,
)

data class Folder(
    val path: String,
    val songs: List<Song>,
) {
    val name: String get() = path.substringAfterLast('/').ifEmpty { path }
}

data class Playlist(
    val id: String,
    val name: String,
    val songIds: List<Long>,
    val created: Long,
)

const val UNKNOWN_ARTIST = "Artista desconocido"
const val UNKNOWN_ALBUM = "Álbum desconocido"

private val artistSplit = Regex("""\s*(?:,|;|&|/|\s+feat\.?\s+|\s+ft\.?\s+|\s+featuring\s+)\s*""", RegexOption.IGNORE_CASE)

fun splitArtists(s: String): List<String> {
    if (s.isBlank()) return listOf(UNKNOWN_ARTIST)
    val parts = s.split(artistSplit).map { it.trim() }.filter { it.isNotEmpty() }
    return parts.ifEmpty { listOf(s.trim()) }.distinct()
}

fun formatDuration(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

fun formatLongDuration(ms: Long): String {
    val totalMin = ms / 60000
    val h = totalMin / 60
    val m = totalMin % 60
    return if (h > 0) "$h h $m min" else "$m min"
}

/** Claves de colecciones que se pueden abrir y reproducir. */
object Keys {
    const val LIKED = "liked"
    const val RECENT_ADDED = "recent"
    const val TOP = "top"
    const val ALL = "all"
    fun album(id: Long) = "album:$id"
    fun artist(name: String) = "artist:$name"
    fun playlist(id: String) = "playlist:$id"
    fun folder(path: String) = "folder:$path"
    fun genre(name: String) = "genre:$name"
}
