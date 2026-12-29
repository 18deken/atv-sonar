package mx.atvsonar.app.online

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mx.atvsonar.app.playback.RemoteHeaders
import mx.atvsonar.app.playback.RemoteTrack
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Resuelve audio público de YouTube a través del Worker de SONAR.
 * La clave del backend permanece exclusivamente en Cloudflare.
 */
object YtDlpCloudResolver {
    private const val ENDPOINT = "https://sonar.atvapp.cc/api/audio/resolve"

    suspend fun resolve(
        videoId: String,
        fallbackTitle: String,
        artworkUrl: String?,
        deezer: DzTrack? = null,
    ): RemoteTrack = withContext(Dispatchers.IO) {
        require(videoId.isNotBlank()) { "Identificador de vídeo vacío" }
        val connection = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 12_000
            readTimeout = 35_000
            doOutput = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("User-Agent", "SONAR/1.0 (Android)")
        }
        try {
            val payload = JSONObject().put("url", "https://www.youtube.com/watch?v=$videoId")
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val root = runCatching { JSONObject(text) }.getOrElse {
                throw IllegalStateException("Respuesta inválida del servicio de audio")
            }
            if (status !in 200..299) {
                val detail = root.optString("detail").ifBlank {
                    root.optString("error").ifBlank { "El servicio de audio respondió HTTP $status" }
                }
                throw IllegalStateException(detail.take(240))
            }

            val audio = root.optJSONObject("audio")
                ?: throw IllegalStateException("El servicio no devolvió una fuente de audio")
            val audioUrl = audio.optString("url").takeIf { it.startsWith("https://") }
                ?: throw IllegalStateException("La fuente de audio no es una URL HTTPS válida")

            val headersJson = audio.optJSONObject("http_headers") ?: JSONObject()
            val headers = LinkedHashMap<String, String>()
            val keys = headersJson.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = headersJson.optString(key)
                if (key.isNotBlank() && value.isNotBlank()) headers[key] = value
            }
            RemoteHeaders.put(audioUrl, headers)

            val mime = audio.optString("mime_type").takeIf { it.startsWith("audio/") }
            RemoteTrack(
                id = videoId,
                title = deezer?.title ?: root.optString("title").ifBlank { fallbackTitle },
                artist = deezer?.artist ?: "Online",
                album = deezer?.album.orEmpty(),
                durationMs = root.optLong("duration", 0L).coerceAtLeast(0L) * 1000L,
                artworkUrl = deezer?.coverBig ?: artworkUrl ?: root.optString("thumbnail").takeIf { it.startsWith("https://") },
                audioUrl = audioUrl,
                mimeType = mime,
                deezer = deezer,
            )
        } finally {
            connection.disconnect()
        }
    }
}
