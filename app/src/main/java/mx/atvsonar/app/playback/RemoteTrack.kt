package mx.atvsonar.app.playback

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata

/** Audio remoto (URL HTTPS) con sus datos para mostrar en el reproductor. */
data class RemoteTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0L,
    val artworkUrl: String? = null,
    val audioUrl: String,
    val mimeType: String? = null,
    /** Ficha de Deezer de la que salió (para etiquetar si se descarga). */
    val deezer: mx.atvsonar.app.online.DzTrack? = null,
)

/** Canciones online que se están reproduciendo, por videoId. */
object OnlineSession {
    private val tracks = java.util.concurrent.ConcurrentHashMap<String, RemoteTrack>()
    fun put(t: RemoteTrack) { if (tracks.size > 300) tracks.clear(); tracks[t.id] = t }
    fun get(videoId: String): RemoteTrack? = tracks[videoId]
    fun videoIdForUrl(url: String): String? = tracks.values.firstOrNull { it.audioUrl == url }?.id
}

/** videoId si la canción es online (ver PlayerConn.fromItem), o null si es local. */
val mx.atvsonar.app.data.Song.remoteVideoId: String?
    get() = if (path.startsWith("remote:")) path.removePrefix("remote:") else null

class RemotePlaybackException(message: String) : IllegalArgumentException(message)

object RemoteMediaItems {
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun from(track: RemoteTrack): MediaItem {
        val audio = Uri.parse(track.audioUrl)
        if (audio.scheme != "https" || audio.host.isNullOrBlank()) {
            throw RemotePlaybackException("La fuente remota debe ser una URL HTTPS válida.")
        }
        if (track.id.isBlank() || track.title.isBlank()) {
            throw RemotePlaybackException("La canción remota necesita identificador y título.")
        }
        OnlineSession.put(track)
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album.takeIf { it.isNotBlank() })
            .setArtworkUri(track.artworkUrl?.let(Uri::parse))
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .setDurationMs(track.durationMs.takeIf { it > 0 })
            .build()
        val builder = MediaItem.Builder()
            .setMediaId("remote:${track.id}")
            .setUri(audio)
            .setMediaMetadata(metadata)
        track.mimeType?.takeIf { it.isNotBlank() }?.let(builder::setMimeType)
        return builder.build()
    }
}
