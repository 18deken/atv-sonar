package mx.atvsonar.app.online

import android.content.Context
import mx.atvsonar.app.data.YtCandidate
import mx.atvsonar.app.playback.PlayerConn
import kotlinx.coroutines.CancellationException

/** Qué pasó al intentar reproducir/descargar una canción de Deezer. */
sealed interface MatchOutcome {
    data class Found(val candidate: YtCandidate) : MatchOutcome
    data class Choose(val result: MatchResult) : MatchOutcome   // no hay un resultado claro
    data object NotFound : MatchOutcome
}

/** Reproducir o descargar canciones identificadas en Deezer. */
object OnlineActions {

    fun target(t: DzTrack) = MatchTarget(t.title, t.artist, t.album, t.durationSec)

    suspend fun match(t: DzTrack): MatchOutcome {
        mx.atvsonar.app.playback.OnlineResolver.chosen(t.id)?.let { return MatchOutcome.Found(it) }
        val r = TrackMatcher.find(target(t))
        return when {
            r.best == null -> MatchOutcome.NotFound
            r.confident -> MatchOutcome.Found(r.best.candidate).also { mx.atvsonar.app.playback.OnlineResolver.choose(t.id, r.best.candidate) }
            else -> MatchOutcome.Choose(r)
        }
    }

    /** El usuario eligió una opción de la lista «¿Es alguna de estas?». */
    fun remember(t: DzTrack, c: YtCandidate) = mx.atvsonar.app.playback.OnlineResolver.choose(t.id, c)

    suspend fun play(context: Context, t: DzTrack, c: YtCandidate, label: String = "Online") {
        val track = try {
            YtDlpCloudResolver.resolve(c.videoId, t.title, t.coverBig, deezer = t)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Mantiene la reproducción disponible si el servicio remoto falla.
            YtDlpResolver.resolveYouTubeAudio(context, c.videoId, t.title, t.coverBig, deezer = t)
        }
        PlayerConn.playRemote(listOf(track), label = label)
    }

    fun download(context: Context, t: DzTrack, c: YtCandidate) {
        OnlineAudioDownloads.enqueue(context, c.videoId, "${t.artist} - ${t.title}", t)
    }
}

/** Para descargas que deben seguir aunque se cierre la hoja o el diálogo que las inició. */
val OnlineDownloadScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)
