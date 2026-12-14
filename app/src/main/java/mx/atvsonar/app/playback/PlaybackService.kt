package mx.atvsonar.app.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import mx.atvsonar.app.MainActivity
import mx.atvsonar.app.data.Library
import mx.atvsonar.app.data.Store

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackService : MediaLibraryService() {
    private var session: MediaLibrarySession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        Library.start(this) // Android Auto puede abrir el servicio sin que la app esté abierta
        OnlineResolver.init(this)
        scope.launch { runCatching { mx.atvsonar.app.data.RemoteConfig.load(this@PlaybackService) } }
        mx.atvsonar.app.data.Net.start(this)
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(
                androidx.media3.exoplayer.source.DefaultMediaSourceFactory(OnlineCache.dataSourceFactory(this, RemoteHeaders.dataSourceFactory(this)))
            )
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        player.addListener(AutoContinue(player, scope))
        player.addListener(OnlinePrefetch(player))
        player.addListener(QueuePrecache(player, this, scope))
        session = MediaLibrarySession.Builder(this, player, AutoLibrary(this, scope))
            .setSessionActivity(open)
            .setBitmapLoader(ArtBitmapLoader(this))
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0 || p.playbackState == Player.STATE_ENDED) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        session?.run { player.release(); release() }
        session = null
        scope.cancel()
        super.onDestroy()
    }
}

object MediaItems {
    fun uriOf(id: Long) = android.content.ContentUris.withAppendedId(
        android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id,
    )

    fun fromId(id: Long): MediaItem {
        val song = Library.state.value.byId[id]
        return if (song != null) from(song) else MediaItem.Builder().setMediaId(id.toString()).setUri(uriOf(id)).build()
    }

    fun remote(track: RemoteTrack): MediaItem = RemoteMediaItems.from(track)

    fun from(s: mx.atvsonar.app.data.Song): MediaItem = MediaItem.Builder()
        .setMediaId(s.id.toString())
        .setUri(s.uri)
        .setMediaMetadata(
            androidx.media3.common.MediaMetadata.Builder()
                .setTitle(s.title)
                .setArtist(s.artist)
                .setAlbumTitle(s.album)
                .setAlbumArtist(s.albumArtist.ifEmpty { null })
                .setArtworkUri(ArtProvider.uri(s.albumId, s.id))
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .setExtras(Bundle().apply { putLong("albumId", s.albumId); putLong("songId", s.id) })
                .build(),
        )
        .build()
}

/** Portadas para la notificación y la pantalla de bloqueo usando el mismo cargador que la app. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class ArtBitmapLoader(private val context: android.content.Context) : androidx.media3.common.util.BitmapLoader {
    private val exec = com.google.common.util.concurrent.MoreExecutors.listeningDecorator(
        java.util.concurrent.Executors.newSingleThreadExecutor(),
    )
    override fun supportsMimeType(mimeType: String) = mimeType.startsWith("image/")
    override fun decodeBitmap(data: ByteArray): ListenableFuture<android.graphics.Bitmap> = exec.submit<android.graphics.Bitmap> {
        android.graphics.BitmapFactory.decodeByteArray(data, 0, data.size) ?: throw IllegalArgumentException("imagen")
    }
    override fun loadBitmap(uri: android.net.Uri): ListenableFuture<android.graphics.Bitmap> = exec.submit<android.graphics.Bitmap> {
        if (uri.scheme == "https" || uri.scheme == "http") {
            java.net.URL(uri.toString()).openConnection().apply {
                connectTimeout = 10_000
                readTimeout = 15_000
            }.getInputStream().use { input ->
                android.graphics.BitmapFactory.decodeStream(input) ?: throw IllegalStateException("imagen remota inválida")
            }
        } else {
            val albumId = uri.pathSegments.getOrNull(1)?.toLongOrNull() ?: uri.lastPathSegment?.toLongOrNull() ?: throw IllegalArgumentException("uri")
            val songId = uri.getQueryParameter("song")?.toLongOrNull() ?: 0L
            mx.atvsonar.app.data.ArtLoader.load(context, albumId, songId, 720) ?: throw IllegalStateException("sin portada")
        }
    }
    override fun loadBitmapFromMetadata(metadata: androidx.media3.common.MediaMetadata): ListenableFuture<android.graphics.Bitmap>? {
        val ex = metadata.extras
        val albumId = ex?.getLong("albumId", -1L) ?: -1L
        if (albumId < 0) return super.loadBitmapFromMetadata(metadata)
        val songId = ex?.getLong("songId", 0L) ?: 0L
        return exec.submit<android.graphics.Bitmap> {
            mx.atvsonar.app.data.ArtLoader.load(context, albumId, songId, 720) ?: throw IllegalStateException("sin portada")
        }
    }
}

/**
 * Cuando empieza la última canción de la fila (sin repetir), agrega una al azar de toda la biblioteca,
 * así la música no se detiene. Vive en el servicio: funciona con la app cerrada y en Android Auto.
 */
class AutoContinue(private val player: Player, private val scope: CoroutineScope) : Player.Listener {
    private var radioBusy = false
    private fun queueIds(): Set<Long> = (0 until player.mediaItemCount).mapNotNull { player.getMediaItemAt(it).mediaId.toLongOrNull() }.toSet()

    private fun enabled() = Store.d.autoplayRandom && player.repeatMode == Player.REPEAT_MODE_OFF &&
        player.mediaItemCount > 0 &&
        !player.currentMediaItem?.mediaId.orEmpty().startsWith("remote:") &&
        !PlayerConn.ui.value.sleepEndOfSong

    private fun onlineNow() = player.currentMediaItem?.mediaId.orEmpty().startsWith(DZ_PREFIX)

    /** Fila online: al llegar al final se agregan canciones del radio del artista (como Spotify). */
    private fun addRadio() {
        if (radioBusy) return
        val item = player.currentMediaItem ?: return
        val t = item.localConfiguration?.uri?.let { OnlineItems.trackFrom(it) } ?: return
        radioBusy = true
        scope.launch {
            try {
                val inQueue = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }.toSet()
                val radio = runCatching { mx.atvsonar.app.online.DeezerCatalog.radio(t.artistId, t.artist) }.getOrDefault(emptyList())
                    .filter { DZ_PREFIX + it.id !in inQueue }.shuffled().take(10)
                if (radio.isNotEmpty()) {
                    mx.atvsonar.app.data.Autoplay.ids.clear()
                    player.addMediaItems(OnlineItems.forQueue(radio))
                    if (player.playbackState == Player.STATE_ENDED) { player.seekTo(player.mediaItemCount - radio.size, 0); player.prepare(); player.play() }
                }
            } finally { radioBusy = false }
        }
    }

    private fun addOne(): Boolean {
        val s = mx.atvsonar.app.data.Autoplay.pick(queueIds()) ?: return false
        mx.atvsonar.app.data.Autoplay.ids += s.id
        player.addMediaItem(MediaItems.from(s))
        return true
    }

    /** Sin aleatorio: agregar por adelantado para que no haya silencio entre canciones. */
    private fun extendIfLast() {
        if (!enabled()) return
        if (onlineNow() && mx.atvsonar.app.data.Net.isOnline()) { if (!player.hasNextMediaItem()) addRadio(); return }
        if (player.shuffleModeEnabled) return
        if (!player.hasNextMediaItem()) addOne()
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { extendIfLast() }
    override fun onRepeatModeChanged(repeatMode: Int) { extendIfLast() }
    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) { extendIfLast() }

    override fun onPlaybackStateChanged(state: Int) {
        // con aleatorio (o si algo falló): al terminar, agregar una y seguir
        if (state == Player.STATE_ENDED && enabled() && onlineNow() && mx.atvsonar.app.data.Net.isOnline()) { addRadio(); return }
        if (state == Player.STATE_ENDED && enabled() && addOne()) {
            player.seekTo(player.mediaItemCount - 1, 0)
            player.prepare()
            player.play()
        }
    }
}


/** Resuelve por adelantado la siguiente canción online para que no haya pausa entre canciones. */
class OnlinePrefetch(private val player: Player) : Player.Listener {
    private fun next(offset: Int): MediaItem? {
        val tl = player.currentTimeline
        if (tl.isEmpty) return null
        var i = player.currentMediaItemIndex
        repeat(offset) {
            i = tl.getNextWindowIndex(i, player.repeatMode, player.shuffleModeEnabled)
            if (i == C.INDEX_UNSET) return null
        }
        return player.getMediaItemAt(i)
    }

    private fun run() {
        if (!mx.atvsonar.app.data.Net.isOnline()) return
        listOfNotNull(player.currentMediaItem, next(1), next(2)).forEach { item ->
            if (item.mediaId.startsWith(DZ_PREFIX)) item.localConfiguration?.uri?.let { OnlineItems.trackFrom(it) }?.let(OnlineResolver::prefetch)
        }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = run()
    override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) = run()
}
