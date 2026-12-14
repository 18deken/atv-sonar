package mx.atvsonar.app.online

import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class EngineState(
    val initialized: Boolean = false,
    val busy: Boolean = false,
    val version: String? = null,
    val message: String? = null,
)

/**
 * Motor local integrado de yt-dlp. Inicializa Python/yt-dlp/FFmpeg dentro del proceso de SONAR.
 *
 * El yt-dlp que viene dentro de youtubedl-android 0.18.1 es la versión 2025.11.12. YouTube cambia
 * seguido y una versión vieja falla (403, "n challenge", formatos faltantes), así que aquí se
 * actualiza sola al canal nightly la primera vez y luego cada [UPDATE_EVERY_MS].
 * La librería ya le pasa a yt-dlp el runtime JavaScript QuickJS que trae incluido.
 */
object YtDlpRuntime {
    private const val PREFS = "ytdlp_runtime"
    private const val KEY_LAST_UPDATE = "last_update"
    private const val UPDATE_EVERY_MS = 12L * 60 * 60 * 1000

    private val initLock = Mutex()
    private val updateLock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var initialized = false

    private val _state = MutableStateFlow(EngineState())
    val state: StateFlow<EngineState> = _state.asStateFlow()

    /** Inicializa y deja el motor actualizado en segundo plano. Se llama al abrir la app. */
    fun warmUp(context: Context) {
        val app = context.applicationContext
        scope.launch {
            runCatching { ensureReady(app) }
                .onFailure { e -> _state.update { it.copy(message = "Motor: ${e.message}") } }
        }
    }

    /** Inicializa y, si toca, actualiza yt-dlp antes de usarlo. */
    suspend fun ensureReady(context: Context) {
        ensureInitialized(context)
        maybeUpdate(context, force = false)
    }

    suspend fun ensureInitialized(context: Context) {
        if (initialized) return
        initLock.withLock {
            if (initialized) return
            _state.update { it.copy(busy = true, message = "Preparando motor de descarga…") }
            try {
                YoutubeDL.getInstance().init(context.applicationContext)
                FFmpeg.getInstance().init(context.applicationContext)
                initialized = true
                _state.update {
                    it.copy(
                        initialized = true,
                        busy = false,
                        version = YoutubeDL.getInstance().version(context.applicationContext),
                        message = null,
                    )
                }
            } catch (e: Throwable) {
                _state.update { it.copy(busy = false, message = "No se pudo iniciar yt-dlp: ${e.message}") }
                throw e
            }
        }
    }

    /** Actualiza yt-dlp (nightly). Devuelve la versión instalada. */
    suspend fun update(context: Context): String? = maybeUpdate(context, force = true)

    private suspend fun maybeUpdate(context: Context, force: Boolean): String? {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val last = prefs.getLong(KEY_LAST_UPDATE, 0L)
        if (!force && System.currentTimeMillis() - last < UPDATE_EVERY_MS) return _state.value.version
        return updateLock.withLock {
            val again = prefs.getLong(KEY_LAST_UPDATE, 0L)
            if (!force && System.currentTimeMillis() - again < UPDATE_EVERY_MS) return@withLock _state.value.version
            ensureInitialized(app)
            _state.update { it.copy(busy = true, message = "Actualizando yt-dlp…") }
            try {
                val status = YoutubeDL.getInstance().updateYoutubeDL(app,
                    if (mx.atvsonar.app.data.RemoteConfig.ytdlpChannel == "stable") YoutubeDL.UpdateChannel.STABLE else YoutubeDL.UpdateChannel.NIGHTLY)
                prefs.edit().putLong(KEY_LAST_UPDATE, System.currentTimeMillis()).apply()
                val v = YoutubeDL.getInstance().version(app)
                val msg = if (status == YoutubeDL.UpdateStatus.DONE) "yt-dlp actualizado a $v" else "yt-dlp ya está al día ($v)"
                _state.update { it.copy(busy = false, version = v, message = msg) }
                v
            } catch (e: Throwable) {
                // Sin internet o GitHub no responde: se sigue con la versión que haya
                _state.update { it.copy(busy = false, message = "No se pudo actualizar yt-dlp: ${e.message}") }
                if (force) throw e
                _state.value.version
            }
        }
    }

    fun clearMessage() = _state.update { it.copy(message = null) }
}
