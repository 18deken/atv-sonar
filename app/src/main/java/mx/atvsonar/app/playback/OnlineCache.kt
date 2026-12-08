package mx.atvsonar.app.playback

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import mx.atvsonar.app.online.LocalMatch
import java.io.File

/**
 * Caché de 1 GB del audio online: repetir o adelantar una canción no la vuelve a descargar.
 * Se guarda por canción (no por enlace, que caduca). Sin internet NO se usa: el modo sin
 * conexión sigue mostrando solo tu biblioteca.
 */
@OptIn(UnstableApi::class)
object OnlineCache {
    private const val MAX_BYTES = 1L shl 30   // 1 GB
    @Volatile private var cache: SimpleCache? = null

    fun get(context: Context): SimpleCache = cache ?: synchronized(this) {
        cache ?: SimpleCache(
            File(context.applicationContext.cacheDir, "audio"),
            LeastRecentlyUsedCacheEvictor(MAX_BYTES),
            StandaloneDatabaseProvider(context.applicationContext),
        ).also { cache = it }
    }

    /** Clave de caché de una canción online, o null si no es online (los archivos locales no se cachean). */
    fun keyFor(uri: Uri): String? = when {
        uri.scheme == "sonar" && uri.authority == "dz" -> uri.lastPathSegment?.let { "dz:$it" }
        uri.scheme == "https" && uri.host.orEmpty().contains("googlevideo") ->
            OnlineSession.videoIdForUrl(uri.toString())?.let { "yt:$it" } ?: uri.toString()
        else -> null
    }

    fun keyForMediaId(mediaId: String): String? = when {
        mediaId.startsWith(DZ_PREFIX) -> "dz:" + mediaId.removePrefix(DZ_PREFIX)
        mediaId.startsWith("remote:") -> "yt:" + mediaId.removePrefix("remote:")
        else -> null
    }

    /** ¿La canción está completa en la caché? */
    fun isFullyCached(key: String): Boolean {
        val c = cache ?: return false
        return runCatching {
            val len = ContentMetadata.getContentLength(c.getContentMetadata(key))
            len > 0 && c.getCachedBytes(key, 0, len) >= len
        }.getOrDefault(false)
    }

    /**
     * Fuente de datos que usa la caché solo para canciones online.
     * [upstream] resuelve las canciones de Deezer y pone las cabeceras.
     */
    fun dataSourceFactory(context: Context, upstream: DataSource.Factory): DataSource.Factory {
        val app = context.applicationContext
        val cached = CacheDataSource.Factory()
            .setCache(get(app))
            .setUpstreamDataSourceFactory(upstream)
            .setCacheKeyFactory { spec -> keyFor(spec.uri) ?: spec.key ?: spec.uri.toString() }
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        return DataSource.Factory { Router(cached.createDataSource(), upstream.createDataSource()) }
    }

    /** Elige por canción: online -> con caché; local -> directo. */
    private class Router(private val cached: DataSource, private val plain: DataSource) : DataSource {
        private var current: DataSource? = null

        override fun addTransferListener(transferListener: TransferListener) {
            cached.addTransferListener(transferListener); plain.addTransferListener(transferListener)
        }

        override fun open(dataSpec: DataSpec): Long {
            val uri = dataSpec.uri
            // sin internet, nada online (ni siquiera lo que está en caché)
            if (keyFor(uri) != null && !mx.atvsonar.app.data.Net.isOnline()) {
                val local = if (uri.scheme == "sonar") OnlineItems.trackFrom(uri)?.let { LocalMatch.find(it) } else null
                if (local == null) throw java.io.IOException("Sin conexión")
            }
            // una canción de Deezer que ya tienes suena desde el archivo, sin caché
            val useCache = keyFor(uri) != null &&
                !(uri.scheme == "sonar" && OnlineItems.trackFrom(uri)?.let { LocalMatch.find(it) } != null)
            val ds = if (useCache) cached else plain
            current = ds
            return ds.open(dataSpec)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            current?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT

        override fun getUri(): Uri? = current?.uri
        override fun getResponseHeaders(): Map<String, List<String>> = current?.responseHeaders ?: emptyMap()
        override fun close() { try { current?.close() } finally { current = null } }
    }
}
