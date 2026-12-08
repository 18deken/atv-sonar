package mx.atvsonar.app.playback

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mx.atvsonar.app.data.Net
import mx.atvsonar.app.data.Store
import mx.atvsonar.app.online.LocalMatch

/**
 * Precarga en la caché las siguientes canciones online de la fila (hasta 10), una tras otra.
 * Va después de la que suena (no le quita velocidad) y respeta el interruptor de datos móviles.
 */
@OptIn(UnstableApi::class)
class QueuePrecache(private val player: Player, private val context: Context, private val scope: CoroutineScope) : Player.Listener {
    companion object {
        private const val AHEAD = 10
        private val _active = MutableStateFlow<String?>(null)
        /** Clave de caché de la canción que se está precargando ahora. */
        val active: StateFlow<String?> = _active
        private val _done = MutableStateFlow(0)
        /** Cambia cada vez que termina una precarga (para refrescar las marcas de la fila). */
        val done: StateFlow<Int> = _done
    }

    private var job: Job? = null
    @Volatile private var writer: CacheWriter? = null
    private val upstream by lazy { RemoteHeaders.dataSourceFactory(context) }

    private fun schedule() {
        job?.cancel()
        writer?.cancel()
        job = scope.launch {
            delay(1500)   // espera a que la fila se acomode (saltos rápidos, reordenar)
            runCatching { run() }
        }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = schedule()
    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = schedule()
    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) schedule()
    }

    private fun allowed() = Net.isOnline() && (Store.d.precacheOnData || Net.isUnmetered())

    /** Las siguientes de la fila en el orden en que van a sonar. */
    private fun upcoming(): List<MediaItem> {
        val tl = player.currentTimeline
        if (tl.isEmpty) return emptyList()
        val out = ArrayList<MediaItem>()
        var i = player.currentMediaItemIndex
        var guard = 0
        while (out.size < AHEAD && guard++ < 300) {
            i = tl.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
            if (i == C.INDEX_UNSET) break
            val item = player.getMediaItemAt(i)
            if (OnlineCache.keyForMediaId(item.mediaId) != null) out += item
        }
        return out
    }

    /** Prioridad a lo que suena: se espera a que la canción actual esté cargada. */
    private suspend fun waitForCurrent() {
        repeat(90) {
            val d = player.duration
            val loaded = player.playbackState != Player.STATE_BUFFERING &&
                (d == C.TIME_UNSET || player.bufferedPosition >= d - 2_000)
            val key = player.currentMediaItem?.mediaId?.let { OnlineCache.keyForMediaId(it) }
            if (loaded || key == null || OnlineCache.isFullyCached(key)) return
            delay(1_000)
        }
    }

    private suspend fun run() {
        for (item in upcoming()) {
            if (!allowed()) return
            val uri = item.localConfiguration?.uri ?: continue
            val key = OnlineCache.keyFor(uri) ?: continue
            // ya la tienes o ya está en caché: nada que hacer
            if (uri.scheme == "sonar" && OnlineItems.trackFrom(uri)?.let { LocalMatch.find(it) } != null) continue
            if (OnlineCache.isFullyCached(key)) continue
            waitForCurrent()
            if (!allowed()) return
            _active.value = key
            try {
                withContext(Dispatchers.IO) {
                    val ds = CacheDataSource.Factory()
                        .setCache(OnlineCache.get(context))
                        .setUpstreamDataSourceFactory(upstream)
                        .setCacheKeyFactory { key }
                        .createDataSource()
                    val w = CacheWriter(ds, DataSpec.Builder().setUri(uri).setKey(key).build(), null, null)
                    writer = w
                    w.cache()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // no se pudo (sin versión en línea, se cortó la red…): se sigue con la siguiente
            } finally {
                writer = null
                _active.value = null
                _done.value++
            }
        }
    }
}
