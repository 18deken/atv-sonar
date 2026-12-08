package mx.atvsonar.app.online

import android.content.ContentValues
import android.content.Context
import android.content.pm.ServiceInfo
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.distinctUntilChanged
import mx.atvsonar.app.SonarApplication
import java.io.File

/** Una descarga tal como la muestra la pantalla «Descargas». */
data class DownloadEntry(
    val workId: java.util.UUID,
    val videoId: String,
    val deezerId: Long?,
    val title: String,
    val state: WorkInfo.State,
    val progress: Int,
    val detail: String,
    val error: String?,
    val savedAs: String?,
)

/** Descargas de audio desde fuentes para las que el usuario tiene permiso de descarga. */
object OnlineAudioDownloads {
    const val TAG = "atv-online-audio"
    private const val PREFIX_VIDEO = "video:"
    private const val PREFIX_TITLE = "title:"
    private const val PREFIX_DZ = "dz:"

    fun enqueue(context: Context, videoId: String, title: String, deezer: DzTrack? = null) {
        require(videoId.isNotBlank())
        val url = "https://www.youtube.com/watch?v=$videoId"
        val request = OneTimeWorkRequestBuilder<OnlineAudioDownloadWorker>()
            .setInputData(workDataOf(
                OnlineAudioDownloadWorker.KEY_URL to url,
                OnlineAudioDownloadWorker.KEY_TITLE to title,
                OnlineAudioDownloadWorker.KEY_VIDEO to videoId,
                *(deezer?.let { DzWork.toData(it) } ?: emptyArray()),
            ))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .addTag(TAG)
            .addTag(PREFIX_VIDEO + videoId)
            .apply { if (deezer != null) addTag(PREFIX_DZ + deezer.id) }
            .addTag(PREFIX_TITLE + (deezer?.let { "${it.artist} - ${it.title}" } ?: title).take(200))
            .build()
        // REPLACE permite reintentar una descarga que falló; si sigue en curso no se toca
        val wm = WorkManager.getInstance(context)
        val running = runCatching {
            wm.getWorkInfosForUniqueWork("atv-audio-$videoId").get().any { !it.state.isFinished }
        }.getOrDefault(false)
        if (running) return
        wm.enqueueUniqueWork("atv-audio-$videoId", ExistingWorkPolicy.REPLACE, request)
    }

    fun cancel(context: Context, videoId: String) {
        WorkManager.getInstance(context).cancelUniqueWork("atv-audio-$videoId")
        YoutubeDL.getInstance().destroyProcessById(OnlineAudioDownloadWorker.processId(videoId))
    }

    fun cancelAll(context: Context) {
        WorkManager.getInstance(context).cancelAllWorkByTag(TAG)
    }

    /** Borra del historial las terminadas (no borra los archivos). */
    fun clearFinished(context: Context) {
        WorkManager.getInstance(context).pruneWork()
    }

    @Volatile private var shared: kotlinx.coroutines.flow.StateFlow<List<DownloadEntry>>? = null
    private val sharedScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)

    /** Estado de todas las descargas, compartido por toda la app (una sola consulta a WorkManager). */
    fun observe(context: Context): kotlinx.coroutines.flow.StateFlow<List<DownloadEntry>> =
        shared ?: synchronized(this) {
            shared ?: build(context.applicationContext).stateIn(sharedScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, emptyList()).also { shared = it }
        }

    private fun build(context: Context): Flow<List<DownloadEntry>> =
        WorkManager.getInstance(context).getWorkInfosByTagFlow(TAG).map { infos ->
            infos.map { wi ->
                val videoId = wi.tags.firstOrNull { it.startsWith(PREFIX_VIDEO) }?.removePrefix(PREFIX_VIDEO).orEmpty()
                val title = wi.tags.firstOrNull { it.startsWith(PREFIX_TITLE) }?.removePrefix(PREFIX_TITLE).orEmpty()
                val data = if (wi.state.isFinished) wi.outputData else wi.progress
                DownloadEntry(
                    workId = wi.id,
                    videoId = videoId,
                    deezerId = wi.tags.firstOrNull { it.startsWith(PREFIX_DZ) }?.removePrefix(PREFIX_DZ)?.toLongOrNull(),
                    title = title.ifBlank { videoId },
                    state = wi.state,
                    progress = if (wi.state == WorkInfo.State.SUCCEEDED) 100 else data.getInt(OnlineAudioDownloadWorker.KEY_PROGRESS, 0),
                    detail = data.getString(OnlineAudioDownloadWorker.KEY_DETAIL).orEmpty(),
                    error = wi.outputData.getString(OnlineAudioDownloadWorker.KEY_ERROR),
                    savedAs = wi.outputData.getString(OnlineAudioDownloadWorker.KEY_SAVED),
                )
            }.sortedWith(compareBy<DownloadEntry> { order(it.state) }.thenBy { it.title })
        }.distinctUntilChanged()

    private fun order(s: WorkInfo.State) = when (s) {
        WorkInfo.State.RUNNING -> 0
        WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> 1
        WorkInfo.State.FAILED -> 2
        WorkInfo.State.SUCCEEDED -> 3
        WorkInfo.State.CANCELLED -> 4
    }
}

class OnlineAudioDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    companion object {
        const val KEY_URL = "url"
        const val KEY_TITLE = "title"
        const val KEY_VIDEO = "videoId"
        const val KEY_PROGRESS = "progress"
        const val KEY_DETAIL = "detail"
        const val KEY_ERROR = "error"
        const val KEY_SAVED = "saved"
        const val PUBLIC_DIR = "Sonar/Online"
        fun processId(videoId: String) = "atv-audio-$videoId"
    }

    private val title: String
        get() = inputData.getString(KEY_TITLE).orEmpty().ifBlank { "Audio online" }
    private val videoId: String
        get() = inputData.getString(KEY_VIDEO).orEmpty()
    private val notificationId: Int
        get() = 8200 + (videoId.hashCode() and 0x3FF)

    override suspend fun getForegroundInfo(): ForegroundInfo = foreground(0, "Preparando…")

    private fun foreground(progress: Int, detail: String): ForegroundInfo {
        val notification = NotificationCompat.Builder(applicationContext, SonarApplication.ONLINE_DOWNLOAD_CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(detail)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setProgress(100, progress, progress <= 0)
            .build()
        return if (Build.VERSION.SDK_INT >= 29) {
            ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notificationId, notification)
        }
    }

    private suspend fun report(progress: Int, detail: String) {
        setProgress(workDataOf(KEY_PROGRESS to progress, KEY_DETAIL to detail))
    }

    override suspend fun doWork(): Result {
        val url = inputData.getString(KEY_URL) ?: return Result.failure(workDataOf(KEY_ERROR to "Falta la URL"))
        runCatching { setForeground(foreground(0, "Preparando motor…")) }
        report(0, "Preparando motor de descarga…")

        val ready = runCatching { YtDlpRuntime.ensureReady(applicationContext) }
        if (ready.isFailure) {
            return Result.failure(workDataOf(KEY_ERROR to ("No se pudo iniciar yt-dlp: " + ready.exceptionOrNull()?.message)))
        }

        val tempDir = File(applicationContext.cacheDir, "atv-online-downloads/$id")
        var lastError: Throwable? = null

        // Con ficha de Deezer la portada y los datos se ponen después; si no, se usan los del video.
        val deezer = DzWork.fromData(inputData)
        // 1º intento con todo (portada y metadatos). Si falla, se prueban otros clientes y sin portada.
        val attempts = YtDlpResolver.CLIENT_FALLBACKS.mapIndexed { i, client -> client to (i == 0 && deezer == null) }
        for ((index, attempt) in attempts.withIndex()) {
            if (isStopped) return Result.failure()
            val (client, embedArt) = attempt
            tempDir.deleteRecursively(); tempDir.mkdirs()
            report(0, if (index == 0) "Descargando…" else "Reintentando (${index + 1}/${attempts.size})…")
            val request = YoutubeDLRequest(url).apply {
                addOption("-o", "${tempDir.absolutePath}/%(title).150B [%(id)s].%(ext)s")
                addOption("--no-playlist")
                addOption("--no-mtime")
                addOption("-f", "bestaudio/best")
                addOption("-x")
                addOption("--audio-format", "mp3")
                addOption("--audio-quality", "0")
                addOption("--embed-metadata")
                if (embedArt) {
                    addOption("--embed-thumbnail")
                    addOption("--convert-thumbnails", "jpg")
                }
                if (client != null) addOption("--extractor-args", "youtube:player_client=$client")
            }
            try {
                var lastPercent = -1
                YoutubeDL.getInstance().execute(request, OnlineAudioDownloadWorker.processId(videoId)) { percent, eta, line ->
                    val p = percent.toInt().coerceIn(0, 100)
                    if (p != lastPercent) {
                        lastPercent = p
                        setProgressAsync(workDataOf(KEY_PROGRESS to p, KEY_DETAIL to (if (eta > 0) "$p% · ${eta}s restantes" else line.take(120))))
                        setForegroundAsync(foreground(p, if (eta > 0) "$p% · ${eta}s restantes" else "$p%"))
                    }
                }
                val files = tempDir.walkTopDown().filter { it.isFile && it.extension.lowercase() in setOf("mp3", "m4a", "opus", "webm", "ogg") }.toList()
                if (files.isEmpty()) error("yt-dlp terminó sin generar un archivo de audio")
                report(100, if (deezer != null) "Etiquetando con Deezer…" else "Guardando…")
                val saved = files.map { f ->
                    val name = if (deezer != null) runCatching { DownloadTagger.tag(f, deezer) }.getOrNull() else null
                    publishAudio(f, name ?: f.name)
                }
                tempDir.deleteRecursively()
                return Result.success(workDataOf(KEY_SAVED to saved.joinToString("\n"), KEY_PROGRESS to 100))
            } catch (e: YoutubeDL.CanceledException) {
                tempDir.deleteRecursively()
                return Result.failure(workDataOf(KEY_ERROR to "Cancelada"))
            } catch (e: Exception) {
                lastError = e
                if (isStopped) { tempDir.deleteRecursively(); return Result.failure() }
            }
        }
        tempDir.deleteRecursively()
        val full = lastError?.message.orEmpty()
        return Result.failure(workDataOf(
            KEY_ERROR to YtDlpResolver.shortError(lastError),
            KEY_DETAIL to full.takeLast(3000),   // registro completo para el botón «Ver detalle»
        ))
    }

    /** Copia el archivo a Música/Sonar/Online y devuelve dónde quedó. */
    private fun publishAudio(file: File, displayName: String): String {
        if (Build.VERSION.SDK_INT >= 29) {
            val ext = file.extension.lowercase()
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "audio/mpeg"
            val resolver = applicationContext.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/$PUBLIC_DIR")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("No se pudo crear el archivo en Música/$PUBLIC_DIR")
            resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
                ?: error("No se pudo escribir el archivo descargado")
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            val real = runCatching {
                resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
            }.getOrNull() ?: displayName
            return "Música/$PUBLIC_DIR/$real"
        } else {
            // Android 7–9: carpeta pública Música (WRITE_EXTERNAL_STORAGE hasta API 28)
            @Suppress("DEPRECATION")
            val music = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
            val target = File(music, PUBLIC_DIR).apply { mkdirs() }
            val dest = File(target, displayName)
            val ok = runCatching { file.copyTo(dest, overwrite = true) }.isSuccess
            val finalFile = if (ok) dest else {
                val private = File(applicationContext.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: applicationContext.filesDir, PUBLIC_DIR).apply { mkdirs() }
                file.copyTo(File(private, displayName), overwrite = true)
            }
            MediaScannerConnection.scanFile(applicationContext, arrayOf(finalFile.absolutePath), null, null)
            return finalFile.absolutePath
        }
    }
}
