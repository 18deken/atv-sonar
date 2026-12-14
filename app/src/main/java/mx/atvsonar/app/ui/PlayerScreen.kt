package mx.atvsonar.app.ui

import androidx.compose.ui.graphics.graphicsLayer

import androidx.compose.foundation.lazy.itemsIndexed

import androidx.compose.ui.zIndex

import androidx.compose.foundation.gestures.detectDragGestures

import androidx.compose.material.icons.rounded.DragHandle

import kotlinx.coroutines.launch

import mx.atvsonar.app.playback.remoteVideoId
import mx.atvsonar.app.playback.isOnline
import mx.atvsonar.app.playback.deezerId

import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import kotlinx.coroutines.delay
import mx.atvsonar.app.data.Collections
import mx.atvsonar.app.data.FolderRules
import mx.atvsonar.app.data.Keys
import mx.atvsonar.app.data.Library
import mx.atvsonar.app.data.Song
import mx.atvsonar.app.data.Store
import mx.atvsonar.app.data.formatDuration
import mx.atvsonar.app.playback.PlayerConn
import kotlin.math.roundToInt

@Composable
fun rememberPosition(): Long {
    val ui by PlayerConn.ui.collectAsState()
    var pos by remember { mutableLongStateOf(PlayerConn.position()) }
    LaunchedEffect(ui.isPlaying, ui.current?.id, ui.index) {
        pos = PlayerConn.position()
        var n = 0
        while (ui.isPlaying) {
            delay(250); pos = PlayerConn.position()
            if (++n % 40 == 0) PlayerConn.persist()
        }
    }
    return pos
}

/** Estado del audio de la canción actual, para el indicador de la barra. */
enum class StreamStatus { NONE, LOCAL, SEARCHING, LOADING, STREAMING, CACHED }

data class StreamInfo(val buffered: Float, val status: StreamStatus)

/** Cuánto está cargado y si está buscando, cargando, en línea o ya completo en caché. */
@Composable
fun rememberStream(): StreamInfo {
    val ui by PlayerConn.ui.collectAsState()
    val resolving by mx.atvsonar.app.playback.OnlineResolver.resolving.collectAsState()
    val song = ui.current
    var buffered by remember { mutableFloatStateOf(0f) }
    var cached by remember(song?.path, song?.id) { mutableStateOf(false) }
    val key = song?.takeIf { it.isOnline }?.let { mx.atvsonar.app.playback.OnlineCache.keyForMediaId(it.path) }
    LaunchedEffect(song?.id, song?.path, ui.durationMs) {
        while (true) {
            val d = ui.durationMs
            buffered = if (d > 0) (PlayerConn.bufferedPosition().toFloat() / d).coerceIn(0f, 1f) else 0f
            if (key != null && !cached) cached = mx.atvsonar.app.playback.OnlineCache.isFullyCached(key)
            if (cached || (key == null && buffered >= 0.999f)) break
            delay(400)
        }
    }
    val dz = song?.deezerId
    val status = when {
        song == null -> StreamStatus.NONE
        !song.isOnline -> StreamStatus.LOCAL
        dz != null && dz in resolving -> StreamStatus.SEARCHING
        cached -> StreamStatus.CACHED
        ui.buffering -> StreamStatus.LOADING
        else -> StreamStatus.STREAMING
    }
    return StreamInfo(if (cached) 1f else buffered, status)
}

@Composable
private fun StreamLabel(status: StreamStatus) {
    val (icon, text) = when (status) {
        StreamStatus.SEARCHING -> null to "Buscando…"
        StreamStatus.LOADING -> null to "Cargando…"
        StreamStatus.STREAMING -> Icons.Rounded.Cloud to "En línea"
        StreamStatus.CACHED -> Icons.Rounded.CloudDone to "En caché"
        StreamStatus.LOCAL -> Icons.Rounded.DownloadDone to "Descargada"
        StreamStatus.NONE -> return
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (icon == null) androidx.compose.material3.CircularProgressIndicator(Modifier.size(10.dp), color = Color.White.copy(alpha = .8f), strokeWidth = 1.5.dp)
        else Icon(icon, null, tint = if (status == StreamStatus.CACHED || status == StreamStatus.LOCAL) C.Accent else Color.White.copy(alpha = .7f), modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(5.dp))
        Text(text, fontSize = 12.sp, color = Color.White.copy(alpha = .7f))
    }
}

@Composable
fun MiniPlayer(modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val ui by PlayerConn.ui.collectAsState()
    val store by Store.data.collectAsState()
    val song = ui.current ?: return
    val color = rememberArtColor(song)
    val pos = rememberPosition()
    val stream = rememberStream()
    var drag by remember { mutableFloatStateOf(0f) }
    val sheet = LocalSheet.current
    Box(
        modifier.padding(horizontal = 8.dp).fillMaxWidth().height(60.dp).clip(RoundedCornerShape(8.dp))
            .background(color.darken(.35f)).clickable { app.playerOpen = true }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = { if (drag < -120) PlayerConn.next() else if (drag > 120) PlayerConn.previous(); drag = 0f },
                    onDragCancel = { drag = 0f },
                ) { _, d -> drag += d }
            }
            .pointerInput(sheet) {
                // deslizar hacia arriba abre el reproductor siguiendo al dedo
                val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
                detectVerticalDragGestures(
                    onDragStart = { tracker.resetTracking() },
                    onDragEnd = { sheet?.settle(tracker.calculateVelocity().y) },
                    onDragCancel = { sheet?.settle(0f) },
                ) { change, d ->
                    tracker.addPosition(change.uptimeMillis, change.position)
                    change.consume()
                    if (sheet != null) {
                        if (sheet.pos.value >= 0.999f && d > 0) return@detectVerticalDragGestures
                        sheet.dragBy(d)
                    }
                }
            },
    ) {
        Row(Modifier.fillMaxSize().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Art(song, Modifier.offset { IntOffset((drag / 3).roundToInt(), 0) }, size = 42.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f).offset { IntOffset((drag / 3).roundToInt(), 0) }) {
                MarqueeText(song.title, MaterialTheme.typography.titleSmall)
                Text(song.artist, color = Color.White.copy(alpha = .75f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!song.isOnline) LikeButton(store.likes.containsKey(song.id), { app.toggleLike(song) }, 24.dp)
            else OnlinePlusFor(song, 24.dp)
            IconButton(onClick = { PlayerConn.toggle() }) {
                // gira mientras busca o carga
                if (stream.status == StreamStatus.SEARCHING || stream.status == StreamStatus.LOADING)
                    androidx.compose.material3.CircularProgressIndicator(Modifier.size(24.dp), color = Color.White, strokeWidth = 2.5.dp)
                else Icon(if (ui.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (ui.isPlaying) "Pausar" else "Reproducir", modifier = Modifier.size(32.dp))
            }
        }
        val frac = if (ui.durationMs > 0) (pos.toFloat() / ui.durationMs).coerceIn(0f, 1f) else 0f
        Box(Modifier.align(Alignment.BottomStart).padding(horizontal = 8.dp).fillMaxWidth().height(2.dp).clip(RoundedCornerShape(1.dp)).background(Color.White.copy(alpha = .2f))) {
            if (song.isOnline) Box(Modifier.fillMaxWidth(maxOf(stream.buffered, frac)).height(2.dp).background(Color.White.copy(alpha = .45f)))
            Box(Modifier.fillMaxWidth(frac).height(2.dp).background(Color.White))
        }
    }
}

@Composable
fun PlayerScreen() {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val ui by PlayerConn.ui.collectAsState()
    val store by Store.data.collectAsState()
    val lib by Library.state.collectAsState()
    val song = ui.current
    if (song == null) { LaunchedEffect(Unit) { app.playerOpen = false }; return }
    val remoteId = if (song.isOnline) (song.remoteVideoId ?: song.path) else null
    val dblScope = androidx.compose.runtime.rememberCoroutineScope()
    val color = rememberArtColor(song)
    val pos = rememberPosition()
    var seeking by remember { mutableStateOf<Float?>(null) }
    var drag by remember { mutableFloatStateOf(0f) }
    var tab by remember { mutableStateOf(0) }
    val ctxKind = when {
        ui.contextKey.startsWith("album:") -> "Reproduciendo desde álbum"
        ui.contextKey.startsWith("artist:") -> "Reproduciendo desde artista"
        ui.contextKey.startsWith("folder:") -> "Reproduciendo desde carpeta"
        ui.contextKey.startsWith("playlist:") || ui.contextKey == Keys.LIKED -> "Reproduciendo desde playlist"
        ui.contextKey.startsWith("genre:") -> "Reproduciendo desde género"
        remoteId != null -> "Reproduciendo en línea"
        else -> "Reproduciendo"
    }

    Box(Modifier.fillMaxSize().background(C.Bg).background(Brush.verticalGradient(0f to color.darken(.2f), .55f to color.darken(.7f), 1f to C.Bg))) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { app.playerOpen = false }) { Icon(Icons.Rounded.KeyboardArrowDown, "Cerrar", modifier = Modifier.size(32.dp)) }
                Column(Modifier.weight(1f).clickable(enabled = ui.contextKey.isNotEmpty() && ui.contextKey != Keys.ALL) { app.go(Route.Coll(ui.contextKey)) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(ctxKind, fontSize = 12.sp, color = Color.White.copy(alpha = .85f))
                    Text(ui.contextLabel.ifEmpty { "SONAR" }, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { app.menu = MenuReq(song, ui.contextKey) }) { Icon(Icons.Rounded.MoreVert, "Más opciones") }
            }
            PlayerTabs(tab) { i -> if (i == 1) app.lyricsOpen = true else tab = i }
            if (tab == 2) { SimilarTracks(song); return@Column }
            Spacer(Modifier.height(20.dp))
            Box(
                Modifier.padding(horizontal = 24.dp).fillMaxWidth().aspectRatio(1f)
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragEnd = { if (drag < -150) PlayerConn.next() else if (drag > 150) PlayerConn.previous(); drag = 0f },
                            onDragCancel = { drag = 0f },
                        ) { _, d -> drag += d }
                    }
                    .pointerInput(Unit) { detectTapGestures(onDoubleTap = {
                        // doble toque = «+»: local, a Me gusta; online, la descarga (si no la tienes)
                        val cur = PlayerConn.ui.value.current ?: return@detectTapGestures
                        if (!cur.isOnline) { if (!Store.isLiked(cur.id)) Store.like(cur.id) }
                        else {
                            val (dz, vid) = onlineInfo(cur)
                            if (dz == null || mx.atvsonar.app.online.LocalMatch.find(dz) == null) dblScope.launch { downloadOnline(ctx, app, dz, vid, cur.title) }
                        }
                    }) },
            ) {
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().offset { IntOffset((drag / 2).roundToInt(), 0) }) {
                    Art(song, Modifier.shadow(16.dp, RoundedCornerShape(8.dp)), size = maxWidth, shape = RoundedCornerShape(8.dp))
                }
            }
            Spacer(Modifier.height(36.dp))
            Row(Modifier.padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    MarqueeText(song.title, MaterialTheme.typography.headlineMedium)
                    Text(
                        song.artist, color = Color.White.copy(alpha = .75f), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable { openArtist(app, lib, song, song.artists.first()) },
                    )
                }
                if (remoteId != null) OnlinePlusFor(song, 30.dp)
                else LikeButton(store.likes.containsKey(song.id), { app.toggleLike(song) }, 30.dp)
            }
            Spacer(Modifier.height(16.dp))
            val stream = rememberStream()
            SeekBar(
                fraction = seeking ?: if (ui.durationMs > 0) (pos.toFloat() / ui.durationMs).coerceIn(0f, 1f) else 0f,
                buffered = if (song.isOnline) stream.buffered else 0f,
                onSeek = { seeking = it },
                onSeekEnd = { seeking?.let { f -> PlayerConn.seek((f * ui.durationMs).toLong()) }; seeking = null },
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                val shown = seeking?.let { (it * ui.durationMs).toLong() } ?: pos
                Text(formatDuration(shown), fontSize = 12.sp, color = Color.White.copy(alpha = .7f))
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { StreamLabel(stream.status) }
                Text("-" + formatDuration((ui.durationMs - shown).coerceAtLeast(0)), fontSize = 12.sp, color = Color.White.copy(alpha = .7f))
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                ToggleIcon(Icons.Rounded.Shuffle, "Aleatorio", ui.shuffle) { PlayerConn.toggleShuffle() }
                IconButton(onClick = { PlayerConn.previous() }, modifier = Modifier.size(56.dp)) { Icon(Icons.Rounded.SkipPrevious, "Anterior", modifier = Modifier.size(44.dp)) }
                Box(Modifier.size(72.dp).shadow(18.dp, CircleShape, ambientColor = C.Accent, spotColor = C.Accent).clip(CircleShape).background(C.Accent).clickable { PlayerConn.toggle() }, contentAlignment = Alignment.Center) {
                    if (stream.status == StreamStatus.SEARCHING || stream.status == StreamStatus.LOADING)
                        androidx.compose.material3.CircularProgressIndicator(Modifier.size(34.dp), color = Color.White, strokeWidth = 3.dp)
                    else Icon(if (ui.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (ui.isPlaying) "Pausar" else "Reproducir", tint = Color.White, modifier = Modifier.size(42.dp))
                }
                IconButton(onClick = { PlayerConn.next() }, modifier = Modifier.size(56.dp)) { Icon(Icons.Rounded.SkipNext, "Siguiente", modifier = Modifier.size(44.dp)) }
                ToggleIcon(if (ui.repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Repetir", ui.repeat != Player.REPEAT_MODE_OFF) { PlayerConn.cycleRepeat() }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                val sleeping = ui.sleepAt > 0 || ui.sleepEndOfSong
                Row(Modifier.clip(RoundedCornerShape(50)).clickable { app.sleepOpen = true }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Bedtime, "Temporizador", tint = if (sleeping) C.Accent else C.Text, modifier = Modifier.size(22.dp))
                    if (sleeping) {
                        Spacer(Modifier.width(6.dp))
                        Text(if (ui.sleepEndOfSong) "Fin de la canción" else sleepLeft(ui.sleepAt), color = C.Accent, fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { if (remoteId == null) share(ctx, song) else shareOnline(ctx, song.title, song.artist) }) { Icon(Icons.Rounded.Share, "Compartir") }
                IconButton(onClick = { app.queueOpen = true }) { Icon(Icons.AutoMirrored.Rounded.QueueMusic, "Fila") }
            }

            // ---------- tarjetas inferiores ----------
            Spacer(Modifier.height(20.dp))
            LyricsCard()
            val next = ui.upNextSongs.firstOrNull()?.second
            if (next != null) InfoCard("A continuación", "Abrir la fila", { app.queueOpen = true }) {
                Row(Modifier.fillMaxWidth().clickable { PlayerConn.next() }, verticalAlignment = Alignment.CenterVertically) {
                    Art(next, size = 64.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(next.title, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(next.artist, color = C.Sub, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            val artist = lib.artist(song.artists.first())
            val dzNow = song.deezerId?.let { mx.atvsonar.app.online.DzRegistry.get(it) }
            if (artist == null && dzNow != null && dzNow.artistId > 0) {
                InfoCard("Explora ${dzNow.artist}") {
                    Row(Modifier.fillMaxWidth().clickable { app.go(Route.OnlineArtist(dzNow.artistId, dzNow.artist)) }, verticalAlignment = Alignment.CenterVertically) {
                        RemoteImage(dzNow.coverSmall, 64.dp, shape = androidx.compose.foundation.shape.CircleShape, seed = dzNow.artist)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(dzNow.artist, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Ver perfil, populares y álbumes", color = C.Sub, fontSize = 14.sp)
                        }
                    }
                }
            }
            if (artist != null) {
                val colls = buildList {
                    Collections.resolve(Keys.artist(artist.name), lib, store)?.let { add(it) }
                    artist.albums.take(4).forEach { a -> Collections.resolve(Keys.album(a.id), lib, store)?.let { add(it) } }
                }
                InfoCard("Explora ${artist.name}") {
                    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(colls, key = { it.key }) { c -> CollCard(c, { app.go(Route.Coll(c.key)) }, width = 120.dp) }
                    }
                }
            }
            InfoCard("Créditos y detalles") {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    song.artists.forEach { a -> Credit(a, "Artista") { openArtist(app, lib, song, a) } }
                    Credit(song.album, "Álbum" + (if (song.year > 0) " • ${song.year}" else "")) {
                        val dz = song.deezerId?.let { mx.atvsonar.app.online.DzRegistry.get(it) }
                        if (dz != null && dz.albumId > 0) app.go(Route.OnlineAlbum(dz.albumId, dz.album))
                        else if (lib.albumById.containsKey(song.albumId)) app.go(Route.Coll(Keys.album(song.albumId)))
                    }
                    if (song.folder.isNotEmpty()) Credit(song.folder.substringAfterLast('/'), "Carpeta • " + FolderRules.pretty(song.folder.substringBeforeLast('/'))) {
                        if (lib.folderByPath.containsKey(song.folder)) app.go(Route.Coll(Keys.folder(song.folder)))
                    }
                    val fmt = listOfNotNull(
                        song.mime.substringAfter('/').uppercase().takeIf { it.isNotBlank() },
                        song.size.takeIf { it > 0 }?.let { "%.1f MB".format(it / 1_048_576.0) },
                        song.genre.takeIf { it.isNotBlank() },
                        "${store.playCounts[song.id] ?: 0} reproducciones",
                    ).joinToString(" • ")
                    Text(fmt, color = C.Sub, fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun sleepLeft(at: Long): String {
    val m = ((at - System.currentTimeMillis()) / 60000).coerceAtLeast(0) + 1
    return "$m min"
}

fun share(ctx: android.content.Context, song: Song) {
    val i = Intent(Intent.ACTION_SEND).apply {
        type = song.mime.ifEmpty { "audio/*" }
        putExtra(Intent.EXTRA_STREAM, song.uri)
        putExtra(Intent.EXTRA_TEXT, "${song.title} — ${song.artist}")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching { ctx.startActivity(Intent.createChooser(i, "Compartir canción")) }
}

@Composable
private fun ToggleIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, on: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(onClick = onClick) { Icon(icon, desc, tint = if (on) C.Accent else C.Text, modifier = Modifier.size(28.dp)) }
        Box(Modifier.size(4.dp).clip(CircleShape).background(if (on) C.Accent else Color.Transparent))
    }
}

@Composable
private fun Credit(title: String, sub: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Text(title, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(sub, color = C.Sub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun InfoCard(title: String, action: String? = null, onAction: () -> Unit = {}, content: @Composable () -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = .08f)).padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (action != null) Text(action, color = C.Accent, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.clickable(onClick = onAction))
        }
        Spacer(Modifier.height(16.dp))
        content()
    }
}

@Composable
fun SeekBar(fraction: Float, onSeek: (Float) -> Unit, onSeekEnd: () -> Unit, modifier: Modifier = Modifier, buffered: Float = 0f) {
    var active by remember { mutableStateOf(false) }
    Canvas(
        modifier.fillMaxWidth().height(28.dp)
            .pointerInput(Unit) {
                detectTapGestures(onPress = { o ->
                    active = true; onSeek((o.x / size.width).coerceIn(0f, 1f))
                    tryAwaitRelease(); active = false; onSeekEnd()
                })
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> active = true; onSeek((o.x / size.width).coerceIn(0f, 1f)) },
                    onDragEnd = { active = false; onSeekEnd() },
                    onDragCancel = { active = false; onSeekEnd() },
                ) { change, _ -> onSeek((change.position.x / size.width).coerceIn(0f, 1f)) }
            },
    ) {
        val h = if (active) 6.dp.toPx() else 4.dp.toPx()
        val y = size.height / 2
        drawRoundRect(Color.White.copy(alpha = .3f), Offset(0f, y - h / 2), Size(size.width, h), CornerRadius(h / 2))
        // tramo ya cargado (canciones online)
        if (buffered > fraction) drawRoundRect(Color.White.copy(alpha = .5f), Offset(0f, y - h / 2), Size(size.width * buffered, h), CornerRadius(h / 2))
        drawRoundRect(if (active) C.Accent else Color.White, Offset(0f, y - h / 2), Size(size.width * fraction, h), CornerRadius(h / 2))
        drawCircle(Color.White, if (active) 8.dp.toPx() else 6.dp.toPx(), Offset(size.width * fraction, y))
    }
}

@Composable
fun QueueScreen() {
    val app = LocalApp.current
    val ui by PlayerConn.ui.collectAsState()
    val cur = ui.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val rowPx = with(density) { 66.dp.toPx() }
    Column(Modifier.fillMaxSize().background(C.Bg).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { app.queueOpen = false }) { Icon(Icons.Rounded.KeyboardArrowDown, "Cerrar", modifier = Modifier.size(30.dp)) }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Reproduciendo desde", fontSize = 12.sp, color = C.Sub)
                Text(ui.contextLabel.ifEmpty { "SONAR" }, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (ui.upNextSongs.isNotEmpty()) Text("Borrar", color = C.Sub, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.clickable { PlayerConn.clearUpNext() }.padding(12.dp))
            else Spacer(Modifier.width(48.dp))
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            if (cur != null) item {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(C.Accent.copy(alpha = .14f)).clickable { app.queueOpen = false }.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Art(cur, size = 52.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(cur.title, color = C.Accent, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(cur.artist, color = C.Sub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (ui.isPlaying) Equalizer()
                }
            }
            if (ui.upNextSongs.isNotEmpty()) {
                item {
                    Text(
                        "A continuación" + (if (ui.shuffle) " (aleatorio)" else ""),
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
                    )
                }
                val list = ui.upNextSongs
                itemsIndexed(list, key = { _, it -> "${it.first}-${it.second.id}" }) { pos, (idx, s) ->
                    var dy by remember { mutableFloatStateOf(0f) }
                    Row(
                        Modifier.fillMaxWidth().height(66.dp)
                            .graphicsLayer { translationY = dy; shadowElevation = if (dy != 0f) 12f else 0f }
                            .zIndex(if (dy != 0f) 1f else 0f)
                            .background(if (dy != 0f) C.CardHi else Color.Transparent)
                            .clickable { PlayerConn.jumpTo(idx) }.padding(start = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Art(s, size = 48.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(s.artist, color = C.Sub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (s.isOnline) PrecacheMark(s)
                        IconButton(onClick = { PlayerConn.removeAt(idx) }) { Icon(Icons.Rounded.Close, "Quitar de la fila", tint = C.Sub, modifier = Modifier.size(20.dp)) }
                        // asa para arrastrar y reordenar
                        Box(
                            Modifier.size(48.dp).pointerInput(idx) {
                                detectDragGestures(
                                    onDragEnd = {
                                        val steps = (dy / rowPx).roundToInt()
                                        val target = (pos + steps).coerceIn(0, list.lastIndex)
                                        dy = 0f
                                        if (target != pos) PlayerConn.move(idx, list[target].first)
                                    },
                                    onDragCancel = { dy = 0f },
                                ) { change, amount -> change.consume(); dy += amount.y }
                            },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Rounded.DragHandle, "Arrastrar para mover", tint = C.Sub) }
                    }
                }
            } else item { Text("No hay más canciones en la fila.", color = C.Sub, modifier = Modifier.padding(16.dp)) }
        }
    }
}

@Composable
private fun PlayerTabs(selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        listOf("Reproducción", "Letra", "Similares").forEachIndexed { i, t ->
            Column(Modifier.clip(RoundedCornerShape(8.dp)).clickable { onSelect(i) }.padding(horizontal = 8.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(t, fontSize = 14.sp, fontWeight = if (i == selected) FontWeight.Bold else FontWeight.Medium, color = if (i == selected) Color.White else Color.White.copy(alpha = .6f))
                Spacer(Modifier.height(4.dp))
                Box(Modifier.width(28.dp).height(3.dp).clip(RoundedCornerShape(50)).background(if (i == selected) C.Accent else Color.Transparent))
            }
        }
    }
}

/** «Similares»: radio del artista que suena (en línea). */
@Composable
private fun SimilarTracks(song: Song) {
    val app = LocalApp.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val online by mx.atvsonar.app.data.Net.online.collectAsState()
    val artist = song.artists.first()
    var tracks by remember(artist) { mutableStateOf<List<mx.atvsonar.app.online.DzTrack>?>(null) }
    var error by remember(artist) { mutableStateOf<String?>(null) }
    LaunchedEffect(artist, online) {
        if (!online) return@LaunchedEffect
        error = null
        try {
            val id = song.deezerId?.let { mx.atvsonar.app.online.DzRegistry.get(it) }?.artistId?.takeIf { it > 0 }
                ?: mx.atvsonar.app.online.DeezerCatalog.artistIdFor(artist) ?: error("No encontramos al artista")
            tracks = mx.atvsonar.app.online.DeezerCatalog.radio(id, artist).filter { it.title != song.title }.take(25)
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { error = e.message ?: "Sin conexión" }
    }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        when {
            !online -> Text("Sin conexión: los similares necesitan internet.", color = C.Sub, modifier = Modifier.padding(24.dp))
            error != null -> Text("No se pudieron cargar: $error", color = C.Sub, modifier = Modifier.padding(24.dp))
            tracks == null -> Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator(color = C.Accent) }
            else -> {
                val list = tracks!!
                Text("Parecidas a «${song.title}»", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                list.forEachIndexed { i, t -> OnlineTrackRow(t, null, { app.playOnline(scope, list, i, "Similares a ${song.title}", "sim:${song.id}") }) }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

/** «+» del reproductor para canciones online: descarga y agrega a Tus me gusta. */
@Composable
private fun OnlinePlusFor(song: mx.atvsonar.app.data.Song, size: androidx.compose.ui.unit.Dp) {
    val dz = song.deezerId?.let { mx.atvsonar.app.online.DzRegistry.get(it) }
    val vid = song.remoteVideoId
    if (dz != null) OnlinePlus(dz, size)
    else if (vid != null) OnlinePlus(mx.atvsonar.app.playback.OnlineSession.get(vid)?.deezer, size, videoId = vid, title = song.title)
}

/** Artista local si lo tienes; si la canción es online, su página en línea. */
private fun openArtist(app: AppState, lib: mx.atvsonar.app.data.LibState, song: mx.atvsonar.app.data.Song, name: String) {
    lib.artist(name)?.let { app.go(Route.Coll(Keys.artist(it.name))); return }
    val dz = song.deezerId?.let { mx.atvsonar.app.online.DzRegistry.get(it) }
    if (dz != null && dz.artistId > 0) app.go(Route.OnlineArtist(dz.artistId, dz.artist))
}

/** En la fila: ✓ si la canción online ya está en caché, círculo si se está precargando. */
@Composable
private fun PrecacheMark(s: mx.atvsonar.app.data.Song) {
    val key = remember(s.path) { mx.atvsonar.app.playback.OnlineCache.keyForMediaId(s.path) } ?: return
    val active by mx.atvsonar.app.playback.QueuePrecache.active.collectAsState()
    val done by mx.atvsonar.app.playback.QueuePrecache.done.collectAsState()
    val cached = remember(key, done) { mx.atvsonar.app.playback.OnlineCache.isFullyCached(key) }
    when {
        cached -> Icon(Icons.Rounded.CloudDone, "En caché", tint = C.Accent, modifier = Modifier.size(18.dp))
        active == key -> androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), color = C.Sub, strokeWidth = 2.dp)
    }
}
