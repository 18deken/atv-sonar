package mx.atvsonar.app.data

import android.app.RecoverableSecurityException
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Borra archivos de audio del teléfono pidiendo el permiso que corresponda a cada versión de Android. */
object Deleter {
    sealed interface Result {
        data class Done(val deleted: Int, val failed: Int) : Result
        data object Cancelled : Result
    }

    suspend fun delete(context: Context, access: WriteAccess, songs: List<Song>): Result {
        if (songs.isEmpty()) return Result.Done(0, 0)
        val cr = context.contentResolver
        val gone = ArrayList<Song>()
        when {
            Build.VERSION.SDK_INT >= 30 -> {
                // los archivos que descargó la app se pueden borrar sin preguntar
                val rest = withContext(Dispatchers.IO) {
                    songs.filter { sng ->
                        val ok = runCatching { cr.delete(sng.uri, null, null) > 0 }.getOrDefault(false)
                        if (ok) gone += sng
                        !ok
                    }
                }
                if (rest.isNotEmpty()) {
                    // para los demás el sistema muestra su propio aviso y los borra si el usuario acepta
                    val sender = MediaStore.createDeleteRequest(cr, rest.map { it.uri }).intentSender
                    if (!access.ask(sender) && gone.isEmpty()) return Result.Cancelled
                    withContext(Dispatchers.IO) { rest.filterTo(gone) { !exists(context, it) } }
                }
            }
            Build.VERSION.SDK_INT == 29 -> for (s in songs) {
                val r = runCatching { withContext(Dispatchers.IO) { cr.delete(s.uri, null, null) } }
                val err = r.exceptionOrNull()
                val ok = if (err is RecoverableSecurityException) {
                    access.ask(err.userAction.actionIntent.intentSender) &&
                        runCatching { withContext(Dispatchers.IO) { cr.delete(s.uri, null, null) } }.getOrDefault(0) > 0
                } else (r.getOrDefault(0) > 0)
                if (ok) gone += s
            }
            else -> {
                val p = android.Manifest.permission.WRITE_EXTERNAL_STORAGE
                if (context.checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED && !access.askLegacyPermission()) return Result.Cancelled
                withContext(Dispatchers.IO) {
                    for (s in songs) {
                        val rows = runCatching { cr.delete(s.uri, null, null) }.getOrDefault(0)
                        val f = java.io.File(s.path)
                        if (f.exists()) runCatching { f.delete() }
                        if (rows > 0 || !f.exists()) gone += s
                    }
                }
            }
        }
        forget(context, gone)
        return Result.Done(gone.size, songs.size - gone.size)
    }

    private fun exists(context: Context, s: Song): Boolean = runCatching {
        context.contentResolver.query(s.uri, arrayOf(MediaStore.Audio.Media._ID), null, null, null)?.use { it.count > 0 } ?: false
    }.getOrDefault(false)

    /** Quita las canciones borradas de la fila, Me gusta, playlists e historial. */
    private fun forget(context: Context, gone: List<Song>) {
        if (gone.isEmpty()) return
        val ids = gone.map { it.id }.toSet()
        mx.atvsonar.app.playback.PlayerConn.removeIds(ids)
        Store.forgetSongs(ids)
        TagReader.invalidate(ids)
        LyricsRepo.forget(context, ids)
        TagReader.saveIfDirty()
        Library.rescan(context, debounceMs = 500)
    }
}
