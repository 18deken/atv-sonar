package mx.atvsonar.app.online

import android.content.Context
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mx.atvsonar.app.playback.RemoteHeaders
import mx.atvsonar.app.playback.RemoteTrack

/**
 * Resuelve una URL de audio para Media3 mediante yt-dlp.
 * Debe utilizarse únicamente con recursos cuya reproducción esté permitida.
 */
object YtDlpResolver {

    /** Clientes de YouTube a probar en orden si el primero falla. */
    internal val CLIENT_FALLBACKS = listOf(null, "android_vr", "tv,web_safari", "mweb")

    suspend fun resolveYouTubeAudio(
        context: Context,
        videoId: String,
        fallbackTitle: String,
        artworkUrl: String?,
        deezer: DzTrack? = null,
    ): RemoteTrack = withContext(Dispatchers.IO) {
        require(videoId.isNotBlank()) { "Identificador de vídeo vacío" }
        YtDlpRuntime.ensureReady(context.applicationContext)

        var lastError: Throwable? = null
        for (client in CLIENT_FALLBACKS) {
            val request = YoutubeDLRequest("https://www.youtube.com/watch?v=$videoId").apply {
                // Formatos de solo audio que ExoPlayer reproduce bien
                addOption("-f", "bestaudio[ext=m4a]/bestaudio[acodec=opus]/bestaudio/best")
                addOption("--no-playlist")
                if (client != null) addOption("--extractor-args", "youtube:player_client=$client")
            }
            val info = runCatching { YoutubeDL.getInstance().getInfo(request) }
                .onFailure { lastError = it }
                .getOrNull() ?: continue
            val audioUrl = info.url?.takeIf { it.startsWith("https://") }
            if (audioUrl == null) { lastError = IllegalStateException("yt-dlp no devolvió una URL de audio"); continue }

            // googlevideo rechaza (403) si el reproductor no manda las mismas cabeceras que yt-dlp usó
            RemoteHeaders.put(audioUrl, info.httpHeaders.orEmpty())

            // Si viene de Deezer, se muestran sus datos (limpios) en vez de los del video
            return@withContext RemoteTrack(
                id = videoId,
                title = deezer?.title ?: info.title?.takeIf { it.isNotBlank() } ?: fallbackTitle,
                artist = deezer?.artist ?: info.uploader?.takeIf { it.isNotBlank() }?.removeSuffix(" - Topic") ?: "Online",
                album = deezer?.album.orEmpty(),
                durationMs = (info.duration.toLong() * 1000L).coerceAtLeast(0L),
                artworkUrl = deezer?.coverBig ?: artworkUrl ?: info.thumbnail,
                audioUrl = audioUrl,
                deezer = deezer,
            )
        }
        throw IllegalStateException(shortError(lastError))
    }

    /** Extrae la línea ERROR: de yt-dlp, que es la útil para el usuario. */
    fun shortError(e: Throwable?): String {
        val msg = e?.message.orEmpty()
        return msg.lineSequence().lastOrNull { it.contains("ERROR:") }?.substringAfter("ERROR:")?.trim()
            ?: msg.lineSequence().firstOrNull { it.isNotBlank() }?.take(300)
            ?: "Error desconocido de yt-dlp"
    }
}
