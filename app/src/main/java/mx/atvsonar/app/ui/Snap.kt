package mx.atvsonar.app.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import mx.atvsonar.app.data.LibState
import mx.atvsonar.app.data.Library
import mx.atvsonar.app.data.Store
import mx.atvsonar.app.online.DownloadEntry
import mx.atvsonar.app.online.OnlineAudioDownloads
import mx.atvsonar.app.playback.PlayerConn
import mx.atvsonar.app.playback.deezerId

/**
 * Lo que las filas de las listas necesitan saber, como estado de Compose.
 * Así cada fila solo se redibuja cuando cambia lo que de verdad usa (no con cada cambio de la app).
 */
object Snap {
    var currentId by mutableLongStateOf(Long.MIN_VALUE)
    var currentDz by mutableLongStateOf(0L)
    var playing by mutableStateOf(false)
    var likes by mutableStateOf<Map<Long, Long>>(emptyMap())
    var lib by mutableStateOf(LibState())
    var downloads by mutableStateOf<List<DownloadEntry>>(emptyList())

    suspend fun run(context: Context) = coroutineScope {
        launch {
            PlayerConn.ui.map { Triple(it.current?.id ?: Long.MIN_VALUE, it.current?.deezerId ?: 0L, it.isPlaying) }
                .distinctUntilChanged().collect { (id, dz, p) -> currentId = id; currentDz = dz; playing = p }
        }
        launch { Store.data.map { it.likes }.distinctUntilChanged().collect { likes = it } }
        launch { Library.state.collect { lib = it } }
        launch { OnlineAudioDownloads.observe(context).collect { downloads = it } }
    }
}
