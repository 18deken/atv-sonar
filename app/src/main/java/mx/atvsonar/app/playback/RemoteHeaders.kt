package mx.atvsonar.app.playback

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import android.content.Context
import java.util.concurrent.ConcurrentHashMap

/**
 * Cabeceras HTTP que yt-dlp indicó para cada URL de audio remota.
 * Sin ellas (sobre todo el User-Agent) googlevideo suele responder 403 y la canción no suena.
 */
object RemoteHeaders {
    private const val DEFAULT_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    private val byUrl = ConcurrentHashMap<String, Map<String, String>>()

    fun put(url: String, headers: Map<String, String>) {
        if (byUrl.size > 200) byUrl.clear()
        byUrl[url] = headers
    }

    fun forUri(uri: Uri): Map<String, String>? = byUrl[uri.toString()]

    @OptIn(UnstableApi::class)
    fun dataSourceFactory(context: Context): DataSource.Factory {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(DEFAULT_UA)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
        val upstream = DefaultDataSource.Factory(context, http)
        return ResolvingDataSource.Factory(upstream) { spec ->
            if (spec.uri.scheme == "sonar") {
                // canción de Deezer: se resuelve aquí, justo antes de cargarla
                if (!mx.atvsonar.app.data.Net.isOnline() && mx.atvsonar.app.online.LocalMatch.find(OnlineItems.trackFrom(spec.uri) ?: throw java.io.IOException("Canción online no válida")) == null)
                    throw java.io.IOException("Sin conexión")
                val r = try {
                    OnlineResolver.resolveBlocking(spec.uri) ?: throw java.io.IOException("Canción online no válida")
                } catch (e: java.io.IOException) { throw e } catch (e: Exception) {
                    throw java.io.IOException(e.message ?: "No se pudo obtener el audio", e)
                }
                val s2 = spec.withUri(r.uri)
                if (r.headers.isEmpty()) s2 else s2.withAdditionalHeaders(r.headers)
            } else {
                val h = forUri(spec.uri)
                if (h.isNullOrEmpty()) spec else spec.withAdditionalHeaders(h)
            }
        }
    }
}
