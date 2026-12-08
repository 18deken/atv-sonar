package mx.atvsonar.app.online

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import androidx.work.WorkInfo
import mx.atvsonar.app.data.Library
import mx.atvsonar.app.data.Store

/**
 * «+» en una canción online = descargarla y agregarla a Tus me gusta.
 * Cuando la descarga termina se reescanea la biblioteca y la canción local queda marcada.
 */
object LikeSync {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var started = false
    private val seenDone = HashSet<java.util.UUID>()

    fun start(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext
        // Tus me gusta = tu biblioteca: todo lo que hay en el teléfono (y lo que llegue) entra solo
        scope.launch {
            Library.state.collect { lib ->
                if (!lib.loaded || lib.scanning) return@collect
                val likes = Store.d.likes
                val missing = lib.songs.filter { !likes.containsKey(it.id) }
                if (missing.isEmpty()) { if (!Store.d.likesImported) Store.likeMany(emptyMap()); return@collect }
                val first = !Store.d.likesImported
                val now = System.currentTimeMillis()
                // la primera vez se respeta la fecha en que se agregó cada archivo, para que el orden tenga sentido
                Store.likeMany(missing.associate { it.id to if (first && it.dateAdded > 0) it.dateAdded * 1000 else now })
            }
        }
        scope.launch {
            combine(OnlineAudioDownloads.observe(app), Library.state) { d, l -> d to l }.collect { (downloads, lib) ->
                val newDone = downloads.filter { it.state == WorkInfo.State.SUCCEEDED && seenDone.add(it.workId) }
                if (newDone.isNotEmpty()) Library.rescan(app, debounceMs = 800)
                // canciones online agregadas a una playlist: entran al terminar su descarga
                for ((vid, pl) in Store.d.pendingPlaylist) {
                    if (!lib.loaded) break
                    val e = downloads.firstOrNull { it.videoId == vid } ?: continue
                    when (e.state) {
                        WorkInfo.State.SUCCEEDED -> {
                            val name = e.savedAs?.lineSequence()?.firstOrNull()?.substringAfterLast('/') ?: continue
                            val song = lib.allSongs.firstOrNull { it.path.endsWith("/$name") } ?: continue
                            Store.addToPlaylist(pl, listOf(song.id))
                            Store.removePendingPlaylist(vid)
                        }
                        WorkInfo.State.FAILED, WorkInfo.State.CANCELLED -> Store.removePendingPlaylist(vid)
                        else -> {}
                    }
                }
                val pending = Store.d.pendingLikes
                if (pending.isEmpty() || !lib.loaded) return@collect
                for (vid in pending) {
                    val e = downloads.firstOrNull { it.videoId == vid } ?: continue
                    when (e.state) {
                        WorkInfo.State.SUCCEEDED -> {
                            val name = e.savedAs?.lineSequence()?.firstOrNull()?.substringAfterLast('/') ?: continue
                            val song = lib.allSongs.firstOrNull { it.path.endsWith("/$name") } ?: continue
                            if (lib.byId[song.id] == null && song.folder.isNotEmpty()) { Store.addInclude(song.folder); Library.rescan(app, debounceMs = 300) }
                            Store.like(song.id)
                            Store.removePendingLike(vid)
                        }
                        WorkInfo.State.FAILED, WorkInfo.State.CANCELLED -> Store.removePendingLike(vid)
                        else -> {}
                    }
                }
            }
        }
    }
}
