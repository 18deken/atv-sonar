package mx.atvsonar.app.playback

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import mx.atvsonar.app.data.Library
import mx.atvsonar.app.data.SavedQueue
import mx.atvsonar.app.data.Song
import mx.atvsonar.app.data.Store
import mx.atvsonar.app.data.UNKNOWN_ALBUM
import mx.atvsonar.app.data.UNKNOWN_ARTIST

data class PlayerUi(
    val connected: Boolean = false,
    val current: Song? = null,
    val index: Int = -1,
    val count: Int = 0,
    val isPlaying: Boolean = false,
    val buffering: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: Int = Player.REPEAT_MODE_OFF,
    val durationMs: Long = 0,
    val upNext: List<Pair<Int, Long>> = emptyList(), // (índice en la fila, id)
    val upNextSongs: List<Pair<Int, Song>> = emptyList(), // incluye canciones online
    val contextKey: String = "",
    val contextLabel: String = "",
    val sleepAt: Long = 0,          // epoch ms; 0 = apagado
    val sleepEndOfSong: Boolean = false,
    val error: String? = null,
)

object PlayerConn {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _ui = MutableStateFlow(PlayerUi())
    val ui: StateFlow<PlayerUi> = _ui
    var controller: MediaController? = null
        private set
    private var connecting = false
    private var sleepJob: Job? = null
    private var contextKey = ""
    private var contextLabel = ""

    fun connect(context: Context) {
        if (controller != null || connecting) return
        connecting = true
        val app = context.applicationContext
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        future.addListener({
            connecting = false
            val c = runCatching { future.get() }.getOrNull() ?: return@addListener
            controller = c
            c.addListener(listener)
            contextKey = Store.d.queue.contextKey
            contextLabel = Store.d.queue.contextLabel
            sync()
            pendingSearch?.let { (q, e) -> pendingSearch = null; playFromSearch(q, e); return@addListener }
            if (c.mediaItemCount == 0) scope.launch { restore() }
        }, ContextCompat.getMainExecutor(app))
    }

    private suspend fun restore() {
        val q = Store.d.queue
        if (q.ids.isEmpty()) return
        val lib = Library.state.first { it.loaded }
        val c = controller ?: return
        if (c.mediaItemCount > 0) return
        val keep = q.ids.withIndex().filter { lib.byId.containsKey(it.value) }
        if (keep.isEmpty()) return
        var idx = keep.indexOfFirst { it.index == q.index }
        val pos = if (idx >= 0) q.positionMs else 0L
        if (idx < 0) idx = 0
        c.setMediaItems(keep.map { MediaItems.from(lib.byId[it.value]!!) }, idx, pos)
        c.shuffleModeEnabled = q.shuffle
        c.repeatMode = q.repeat
        c.prepare()
        sync()
    }

    private var localChange = false

    private val listener = object : Player.Listener {
        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            // la fila cambió desde fuera de la app (Android Auto, voz): tomar el nombre que guardó el servicio
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED && !localChange) {
                val q = Store.d.queue
                if (q.contextKey.isNotEmpty() && q.contextKey != contextKey) { contextKey = q.contextKey; contextLabel = q.contextLabel }
            }
            localChange = false
        }
        override fun onEvents(player: Player, events: Player.Events) { sync() }
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val c = controller ?: return
            val id = mediaItem?.mediaId?.toLongOrNull()
            if (id != null && c.playWhenReady && reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) Store.recordPlay(id)
            if (mediaItem != null && mediaItem.mediaId.startsWith(DZ_PREFIX) && reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                mediaItem.localConfiguration?.uri?.let { OnlineItems.trackFrom(it) }?.let { Store.recordOnline(it) }
            }
            if (_ui.value.sleepEndOfSong && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                c.pause(); c.seekTo(c.currentMediaItemIndex, 0); cancelSleep()
            }
            persist()
        }
        override fun onIsPlayingChanged(isPlaying: Boolean) { if (!isPlaying) persist() }
        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            _ui.value = _ui.value.copy(error = if (!mx.atvsonar.app.data.Net.isOnline()) "Sin conexión: se saltó una canción en línea" else "No se pudo reproducir esta canción")
            val c = controller ?: return
            if (c.hasNextMediaItem()) { c.seekToNextMediaItem(); c.prepare(); c.play() }
        }
    }

    internal fun previewState(p: PlayerUi) { _ui.value = p }

    fun clearError() { _ui.value = _ui.value.copy(error = null) }

    fun sync() {
        val c = controller ?: return
        val item = c.currentMediaItem
        val id = item?.mediaId?.toLongOrNull()
        val song = id?.let { Library.state.value.byId[it] } ?: item?.let { fromItem(it) }
        val upNext = ArrayList<Pair<Int, Long>>()
        val upNextSongs = ArrayList<Pair<Int, Song>>()
        val tl = c.currentTimeline
        val libNow = Library.state.value
        if (!tl.isEmpty && c.currentMediaItemIndex >= 0) {
            var i = tl.getNextWindowIndex(c.currentMediaItemIndex, Player.REPEAT_MODE_OFF, c.shuffleModeEnabled)
            while (i != C.INDEX_UNSET && upNextSongs.size < 300) {
                val it2 = c.getMediaItemAt(i)
                val lid = it2.mediaId.toLongOrNull()
                if (lid != null) upNext += i to lid
                val s2 = lid?.let { libNow.byId[it] } ?: if (lid == null && it2.mediaId.isNotEmpty()) fromItem(it2) else null
                if (s2 != null) upNextSongs += i to s2
                i = tl.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, c.shuffleModeEnabled)
            }
        }
        val auto = id != null && id in mx.atvsonar.app.data.Autoplay.ids
        _ui.value = _ui.value.copy(
            connected = true, current = song, index = c.currentMediaItemIndex, count = c.mediaItemCount,
            isPlaying = c.isPlaying, buffering = c.playbackState == Player.STATE_BUFFERING,
            shuffle = c.shuffleModeEnabled, repeat = c.repeatMode,
            durationMs = c.duration.takeIf { it != C.TIME_UNSET } ?: (song?.durationMs ?: 0),
            upNext = upNext, upNextSongs = upNextSongs,
            contextKey = if (auto) mx.atvsonar.app.data.Keys.ALL else contextKey,
            contextLabel = if (auto) mx.atvsonar.app.data.Autoplay.LABEL else contextLabel,
        )
    }

    private fun fromItem(it: MediaItem): Song {
        val m = it.mediaMetadata
        // los ids negativos distinguen canciones online entre sí (no chocan con los de MediaStore)
        val online = it.mediaId.startsWith("remote:") || it.mediaId.startsWith(DZ_PREFIX)
        if (it.mediaId.startsWith(DZ_PREFIX)) it.localConfiguration?.uri?.let { u -> OnlineItems.trackFrom(u) }
        return Song(
            id = it.mediaId.toLongOrNull() ?: -(it.mediaId.hashCode().toLong().and(0x7fffffff) + 1), title = m.title?.toString() ?: "Canción",
            artist = m.artist?.toString() ?: UNKNOWN_ARTIST, album = m.albumTitle?.toString() ?: UNKNOWN_ALBUM,
            albumId = m.extras?.getLong("albumId", -1) ?: -1, albumArtist = "", durationMs = m.extras?.getLong("durationMs", 0) ?: 0, track = 0, year = 0,
            genre = "", path = if (online) it.mediaId else "", folder = "", dateAdded = 0, mime = "", size = 0,
        )
    }

    fun position(): Long = controller?.currentPosition ?: 0
    fun bufferedPosition(): Long = controller?.bufferedPosition ?: 0
    fun buffered(): Long = controller?.bufferedPosition ?: 0

    fun persist() {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return
        // SavedQueue currently stores MediaStore Long IDs only. Avoid corrupting a mixed/remote queue.
        if ((0 until c.mediaItemCount).any { c.getMediaItemAt(it).mediaId.toLongOrNull() == null }) return
        val n = c.mediaItemCount
        val ids = (0 until n).mapNotNull { c.getMediaItemAt(it).mediaId.toLongOrNull() }
        Store.saveQueue(SavedQueue(ids, c.currentMediaItemIndex, c.currentPosition, contextKey, contextLabel, c.shuffleModeEnabled, c.repeatMode))
    }

    // ---------- acciones ----------
    /**
     * Reproduce URLs HTTPS proporcionadas por una fuente autorizada.
     * Innertube/catalog metadata alone is not an audio source and cannot be passed here.
     */
    fun playRemote(tracks: List<RemoteTrack>, start: Int = 0, label: String = "En línea") {
        val c = controller ?: return
        if (tracks.isEmpty()) return
        val mediaItems = try { tracks.map(RemoteMediaItems::from) } catch (e: Exception) {
            _ui.value = _ui.value.copy(error = e.message ?: "Fuente remota no válida")
            return
        }
        contextKey = "remote"
        contextLabel = label
        localChange = true
        mx.atvsonar.app.data.Autoplay.ids.clear()
        c.shuffleModeEnabled = false
        c.setMediaItems(mediaItems, start.coerceIn(0, mediaItems.lastIndex), 0L)
        c.prepare()
        c.play()
        clearError()
        sync()
    }

    /**
     * Fila del catálogo (Deezer): lo que ya tienes suena desde el teléfono; lo demás se busca en línea
     * justo antes de sonar. [key] identifica la fila (para resaltar lo que suena).
     */
    fun playOnline(tracks: List<mx.atvsonar.app.online.DzTrack>, start: Int = 0, label: String = "Online", key: String = "online", shuffle: Boolean = false) {
        val c = controller ?: return
        if (tracks.isEmpty()) return
        contextKey = key; contextLabel = label
        localChange = true
        mx.atvsonar.app.data.Autoplay.ids.clear()
        val items = OnlineItems.forQueue(tracks)
        val startIdx = if (shuffle && start < 0) items.indices.random() else start.coerceIn(0, items.lastIndex)
        c.shuffleModeEnabled = shuffle
        c.setMediaItems(items, startIdx, 0L)
        c.prepare()
        c.play()
        clearError()
        sync()
    }

    fun addOnlineToQueue(tracks: List<mx.atvsonar.app.online.DzTrack>, next: Boolean = false) {
        val c = controller ?: return
        if (tracks.isEmpty()) return
        if (c.mediaItemCount == 0) { playOnline(tracks); return }
        val items = OnlineItems.forQueue(tracks)
        if (next) c.addMediaItems(c.currentMediaItemIndex + 1, items) else c.addMediaItems(items)
    }

    fun addRemoteToQueue(tracks: List<RemoteTrack>) {
        val c = controller ?: return
        if (tracks.isEmpty()) return
        val mediaItems = try { tracks.map(RemoteMediaItems::from) } catch (e: Exception) {
            _ui.value = _ui.value.copy(error = e.message ?: "Fuente remota no válida")
            return
        }
        if (c.mediaItemCount == 0) playRemote(tracks) else c.addMediaItems(mediaItems)
    }

    fun play(songs: List<Song>, start: Int = 0, key: String = "", label: String = "", shuffle: Boolean = false) {
        val c = controller ?: return
        if (songs.isEmpty()) return
        contextKey = key; contextLabel = label
        localChange = true
        mx.atvsonar.app.data.Autoplay.ids.clear()
        val startIdx = if (shuffle && start < 0) songs.indices.random() else start.coerceIn(0, songs.size - 1)
        c.shuffleModeEnabled = shuffle
        c.setMediaItems(songs.map { MediaItems.from(it) }, startIdx, 0)
        c.prepare()
        c.play()
        Store.recordContext(key)
        clearError()
        sync()
    }

    private var pendingSearch: Pair<String, android.os.Bundle?>? = null

    /** Reproduce lo que se pidió por voz; el servicio decide si es artista, álbum o canción. */
    fun playFromSearch(query: String, extras: android.os.Bundle?) {
        val c = controller ?: run { pendingSearch = query to extras; return }
        val item = MediaItem.Builder().setRequestMetadata(
            MediaItem.RequestMetadata.Builder().setSearchQuery(query).setExtras(extras).build(),
        ).build()
        contextKey = ""; contextLabel = if (query.isBlank()) "Mezcla" else "«$query»"
        localChange = true
        c.setMediaItem(item); c.prepare(); c.play()
    }

    fun toggle() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else {
            if (c.playbackState == Player.STATE_ENDED) c.seekTo(0, 0)
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
    }
    fun next() { controller?.seekToNext() }
    fun previous() { controller?.seekToPrevious() }
    fun seek(ms: Long) { controller?.seekTo(ms) }
    fun toggleShuffle() { controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }
    fun cycleRepeat() {
        controller?.let {
            it.repeatMode = when (it.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    /** Inserta justo después de la canción actual (respeta el orden aleatorio). */
    fun playNext(songs: List<Song>) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) { play(songs, 0, "", ""); return }
        c.addMediaItems(c.currentMediaItemIndex + 1, songs.map { MediaItems.from(it) })
    }
    fun addToQueue(songs: List<Song>) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) { play(songs, 0, "", ""); return }
        c.addMediaItems(songs.map { MediaItems.from(it) })
    }
    fun jumpTo(index: Int) { controller?.let { it.seekTo(index, 0); it.play() } }
    fun removeAt(index: Int) { controller?.removeMediaItem(index) }
    fun move(from: Int, to: Int) { if (from != to) controller?.moveMediaItem(from, to) }
    fun moveToNext(index: Int) {
        val c = controller ?: return
        val target = c.currentMediaItemIndex + if (index > c.currentMediaItemIndex) 1 else 0
        c.moveMediaItem(index, target)
    }
    fun removeIds(ids: Set<Long>) {
        val c = controller ?: return
        for (i in c.mediaItemCount - 1 downTo 0) if (c.getMediaItemAt(i).mediaId.toLongOrNull() in ids) c.removeMediaItem(i)
        sync()
    }

    fun clearUpNext() {
        val c = controller ?: return
        val cur = c.currentMediaItemIndex
        if (cur + 1 < c.mediaItemCount) c.removeMediaItems(cur + 1, c.mediaItemCount)
        if (cur > 0) c.removeMediaItems(0, cur)
    }

    // ---------- temporizador ----------
    fun sleepIn(minutes: Int) {
        sleepJob?.cancel()
        val at = System.currentTimeMillis() + minutes * 60_000L
        _ui.value = _ui.value.copy(sleepAt = at, sleepEndOfSong = false)
        sleepJob = scope.launch {
            delay(minutes * 60_000L)
            controller?.pause()
            cancelSleep()
        }
    }
    fun sleepEndOfSong() {
        sleepJob?.cancel()
        _ui.value = _ui.value.copy(sleepAt = 0, sleepEndOfSong = true)
        sleepJob = scope.launch {
            while (isActive) {
                val c = controller
                if (c != null && c.repeatMode == Player.REPEAT_MODE_ONE && c.duration > 0 && c.currentPosition >= c.duration - 600) {
                    c.pause(); cancelSleep(); break
                }
                delay(400)
            }
        }
    }
    fun cancelSleep() {
        sleepJob?.cancel(); sleepJob = null
        _ui.value = _ui.value.copy(sleepAt = 0, sleepEndOfSong = false)
    }
}
