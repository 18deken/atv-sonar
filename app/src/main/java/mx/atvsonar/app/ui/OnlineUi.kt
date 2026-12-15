package mx.atvsonar.app.ui

import androidx.compose.material.icons.rounded.Download

import androidx.compose.material3.HorizontalDivider

import androidx.compose.foundation.rememberScrollState

import androidx.compose.foundation.horizontalScroll

import androidx.compose.foundation.border

import androidx.compose.ui.graphics.graphicsLayer

import androidx.compose.foundation.layout.BoxWithConstraints

import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight

import androidx.compose.material.icons.rounded.Share

import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd

import androidx.compose.material.icons.rounded.AddCircleOutline

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.work.WorkInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import mx.atvsonar.app.data.Library
import mx.atvsonar.app.data.Store
import mx.atvsonar.app.data.YtCandidate
import mx.atvsonar.app.online.DeezerCatalog
import mx.atvsonar.app.online.DzAlbum
import mx.atvsonar.app.online.DzAlbumPage
import mx.atvsonar.app.online.DzArtist
import mx.atvsonar.app.online.DzArtistPage
import mx.atvsonar.app.online.DzTrack
import mx.atvsonar.app.online.LocalMatch
import mx.atvsonar.app.online.MatchOutcome
import mx.atvsonar.app.online.OnlineActions
import mx.atvsonar.app.online.OnlineAudioDownloads
import mx.atvsonar.app.online.OnlineList
import mx.atvsonar.app.online.OnlineLists
import mx.atvsonar.app.online.YtDlpResolver
import mx.atvsonar.app.playback.OnlineResolver
import mx.atvsonar.app.playback.PlayerConn
import mx.atvsonar.app.playback.deezerId

// =====================================================================  acciones

/**
 * Reproduce una fila online empezando en [index]. La canción tocada se busca antes para
 * poder preguntar «¿Es alguna de estas?» si no hay coincidencia clara; las demás se
 * resuelven solas justo antes de sonar. Lo que ya tienes en el teléfono suena local.
 */
fun AppState.playOnline(scope: CoroutineScope, tracks: List<DzTrack>, index: Int, label: String, key: String) {
    val t = tracks.getOrNull(index) ?: return
    if (!mx.atvsonar.app.data.Net.isOnline()) {
        val mine = tracks.drop(index).filter { LocalMatch.find(it) != null }
        if (mine.isEmpty()) say("Sin conexión: esta canción no está en tu teléfono")
        else { PlayerConn.playOnline(mine, 0, label, key); if (LocalMatch.find(t) == null) say("Sin conexión: suenan solo las que tienes") }
        return
    }
    val start = { PlayerConn.playOnline(tracks, index, label, key) }
    if (LocalMatch.find(t) != null || OnlineResolver.chosen(t.id) != null) { start(); return }
    if (resolvingId != null) return
    resolvingId = t.id
    scope.launch {
        try {
            when (val m = OnlineActions.match(t)) {
                is MatchOutcome.Found -> start()
                is MatchOutcome.Choose -> choose = ChooseReq(t, m.result) { c -> OnlineResolver.choose(t.id, c); start() }
                MatchOutcome.NotFound -> {
                    say("No se encontró «${t.title}» en línea")
                    if (index + 1 < tracks.size) PlayerConn.playOnline(tracks, index + 1, label, key)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            say("Sin conexión: ${YtDlpResolver.shortError(e).take(80)}")
        } finally {
            resolvingId = null
        }
    }
}

fun fmtDuration(sec: Int) = if (sec <= 0) "" else "%d:%02d".format(sec / 60, sec % 60)

fun fmtFans(n: Int) = when {
    n >= 1_000_000 -> "%.1f M de fans".format(n / 1_000_000.0)
    n >= 1_000 -> "%d mil fans".format(n / 1_000)
    n > 0 -> "$n fans"
    else -> ""
}

// =====================================================================  «+»

/** Ficha de Deezer y videoId de una canción online que suena o está en la fila. */
fun onlineInfo(song: mx.atvsonar.app.data.Song): Pair<DzTrack?, String?> {
    val dz = song.deezerId?.let { mx.atvsonar.app.online.DzRegistry.get(it) }
    val vid = song.path.takeIf { it.startsWith("remote:") }?.removePrefix("remote:")
    return (dz ?: vid?.let { mx.atvsonar.app.playback.OnlineSession.get(it)?.deezer }) to (vid ?: dz?.let { OnlineResolver.videoIdOf(it.id) })
}

/**
 * Descarga una canción online y, al terminar, la agrega a Tus me gusta (y a [playlistId] si se pidió).
 * Devuelve false si no se pudo iniciar.
 */
suspend fun downloadOnline(
    ctx: android.content.Context, app: AppState, track: DzTrack?, videoId: String?, title: String, playlistId: String? = null,
): Boolean = try {
    if (!mx.atvsonar.app.data.Net.isOnline()) { app.say("Sin conexión: no se puede descargar ahora"); false }
    else {
        val vid = videoId ?: OnlineResolver.videoIdOf(track!!.id) ?: OnlineResolver.candidate(track!!).videoId
        OnlineAudioDownloads.enqueue(ctx, vid, track?.let { "${it.artist} - ${it.title}" } ?: title, track)
        Store.addPendingLike(vid)
        if (playlistId != null) Store.addPendingPlaylist(vid, playlistId)
        app.say(if (playlistId != null) "Descargando · se agregará a la playlist al terminar" else "Se agregará a Tus me gusta al terminar de descargar")
        true
    }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    app.say("No se pudo descargar: ${YtDlpResolver.shortError(e).take(80)}"); false
}

/** Compartir una canción online: texto con artista y título. */
fun shareOnline(ctx: android.content.Context, title: String, artist: String) {
    val i = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(android.content.Intent.EXTRA_TEXT, "$artist – $title")
    }
    runCatching { ctx.startActivity(android.content.Intent.createChooser(i, "Compartir canción")) }
}

/**
 * Botón «+» para una canción online. Si ya la tienes, funciona como Me gusta normal.
 * Si no, la descarga y al terminar queda en Tus me gusta.
 */
@Composable
fun OnlinePlus(track: DzTrack?, size: Dp = 26.dp, videoId: String? = null, title: String = "", localKnown: Boolean? = null) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val lib = Snap.lib
    val local = localKnown ?: remember(track, lib) { track?.let { LocalMatch.find(it, lib) } != null }
    // ya la tienes: sin «+», solo la marca (se quita desde tu biblioteca)
    if (local) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { LikedBadge(size = size * .85f) }
        return
    }
    val online by mx.atvsonar.app.data.Net.online.collectAsState()
    if (!online) return
    // solo se redibuja si cambia la descarga de ESTA canción
    val entry by remember(track?.id, videoId) {
        androidx.compose.runtime.derivedStateOf { Snap.downloads.firstOrNull { (track != null && it.deezerId == track.id) || (videoId != null && it.videoId == videoId) } }
    }
    var busy by remember { mutableStateOf(false) }
    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
        when {
            busy || entry?.state == WorkInfo.State.ENQUEUED || entry?.state == WorkInfo.State.BLOCKED ->
                CircularProgressIndicator(Modifier.size(size * .85f), color = C.Accent, strokeWidth = 2.5.dp)
            entry?.state == WorkInfo.State.RUNNING -> {
                val p = entry!!.progress
                if (p > 0) CircularProgressIndicator(progress = { p / 100f }, modifier = Modifier.size(size * .85f), color = C.Accent, strokeWidth = 2.5.dp, trackColor = Color.White.copy(alpha = .2f))
                else CircularProgressIndicator(Modifier.size(size * .85f), color = C.Accent, strokeWidth = 2.5.dp)
            }
            entry?.state == WorkInfo.State.SUCCEEDED -> LikedBadge(size = size)
            else -> LikeButton(false, {
                busy = true
                scope.launch {
                    try { downloadOnline(ctx, app, track, videoId, title) } finally { busy = false }
                }
            }, size)
        }
    }
}

// =====================================================================  filas y tarjetas

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun OnlineTrackRow(
    t: DzTrack, number: Int?, onClick: () -> Unit,
    showCover: Boolean = true, showAlbum: Boolean = true,
    listStyle: Boolean = false,
) {
    if (listStyle) Box(Modifier.fillMaxWidth()) {
        OnlineTrackRowInner(t, number, onClick, showCover, false, true)
        HorizontalDivider(Modifier.align(Alignment.BottomStart).padding(start = if (showCover) 78.dp else 16.dp, end = 12.dp), color = Color.White.copy(alpha = .08f))
    } else OnlineTrackRowInner(t, number, onClick, showCover, showAlbum, false)
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun OnlineTrackRowInner(t: DzTrack, number: Int?, onClick: () -> Unit, showCover: Boolean, showAlbum: Boolean, listStyle: Boolean) {
    val app = LocalApp.current
    val lib = Snap.lib
    val local = remember(t, lib) { LocalMatch.find(t, lib) }
    val isCurrent = Snap.currentDz == t.id || (local != null && Snap.currentId == local.id)
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = { menu = true })
            .padding(start = 16.dp, end = 4.dp, top = if (listStyle) 9.dp else 7.dp, bottom = if (listStyle) 9.dp else 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (number != null) {
            Box(Modifier.width(30.dp)) {
                if (isCurrent) Equalizer(playing = Snap.playing) else Text(number.toString(), color = C.Sub, fontSize = 14.sp)
            }
        }
        if (showCover) {
            RemoteImage(t.coverSmall, if (listStyle) 52.dp else 48.dp, shape = RoundedCornerShape(if (listStyle) 8.dp else 4.dp), seed = t.album)
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(t.title, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (isCurrent) C.Accent else C.Text)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (local != null) {
                    Icon(Icons.Rounded.DownloadDone, "En tu teléfono", tint = C.Accent, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                }
                if (t.explicit) {
                    Text("E", color = Color.Black, fontSize = 9.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(2.dp)).background(C.Sub).padding(horizontal = 4.dp))
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    listOf(t.artist, if (showAlbum) t.album else "", if (listStyle) "" else fmtDuration(t.durationSec)).filter { it.isNotBlank() }.joinToString(" · "),
                    color = C.Sub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (app.resolvingId == t.id) {
            CircularProgressIndicator(Modifier.size(20.dp), color = C.Accent, strokeWidth = 2.dp)
        }
        if (listStyle && t.durationSec > 0) Text(fmtDuration(t.durationSec), color = C.Sub, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp, end = 4.dp))
        OnlinePlus(t, 24.dp, localKnown = local != null)
        DropdownMenu(menu, { menu = false }, containerColor = C.Sheet) {
            DropdownMenuItem({ Text("Reproducir a continuación") }, { menu = false; PlayerConn.addOnlineToQueue(listOf(t), next = true); app.say("Sonará a continuación") },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, null) })
            DropdownMenuItem({ Text("Agregar a la fila") }, { menu = false; PlayerConn.addOnlineToQueue(listOf(t)); app.say("Se agregó a la fila") },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, null) })
            if (t.artistId > 0) DropdownMenuItem({ Text("Ir al artista") }, { menu = false; app.go(Route.OnlineArtist(t.artistId, t.artist)) },
                leadingIcon = { Icon(Icons.Rounded.Person, null) })
            if (t.albumId > 0) DropdownMenuItem({ Text("Ir al álbum") }, { menu = false; app.go(Route.OnlineAlbum(t.albumId, t.album)) },
                leadingIcon = { Icon(Icons.Rounded.Album, null) })
        }
    }
}

/** Tarjeta cuadrada de canción para las filas horizontales del inicio. */
@Composable
fun TrackCard(t: DzTrack, onClick: () -> Unit, width: Dp = 140.dp) {
    val app = LocalApp.current
    Column(Modifier.width(width).clip(RoundedCornerShape(6.dp)).clickable(onClick = onClick)) {
        Box {
            RemoteImage(t.coverBig ?: t.coverSmall, width, shape = RoundedCornerShape(6.dp), seed = t.album)
            if (app.resolvingId == t.id) {
                Box(Modifier.size(width).background(Color.Black.copy(alpha = .45f)), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(28.dp), color = C.Accent, strokeWidth = 3.dp)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
        Text(t.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, color = C.Sub, style = MaterialTheme.typography.bodySmall)
    }
}

/** Tarjeta de mix/lista con la portada y el nombre encima, estilo «Daily Mix». */
@Composable
fun OnlineListCard(l: OnlineList, onClick: () -> Unit, width: Dp = 150.dp) {
    Column(Modifier.width(width).clip(RoundedCornerShape(6.dp)).clickable(onClick = onClick)) {
        Box(Modifier.size(width).clip(RoundedCornerShape(6.dp))) {
            RemoteImage(l.cover, width, shape = RoundedCornerShape(6.dp), seed = l.title)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .75f)))))
            Box(Modifier.align(Alignment.TopStart).padding(8.dp).size(10.dp).clip(CircleShape).background(C.Accent))
            Text(l.title, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomStart).padding(10.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(l.subtitle, maxLines = 2, overflow = TextOverflow.Ellipsis, color = C.Sub, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun AlbumCard(a: DzAlbum, onClick: () -> Unit, width: Dp = 140.dp) {
    val lib = Snap.lib
    val owned = remember(a, lib) { LocalMatch.albumOwned(a, lib) }
    Column(Modifier.width(width).clip(RoundedCornerShape(6.dp)).clickable(onClick = onClick)) {
        Box {
            RemoteImage(a.coverBig ?: a.cover, width, shape = RoundedCornerShape(6.dp), placeholder = Icons.Rounded.Album, seed = a.title)
            if (owned) DownloadedChip(Modifier.align(Alignment.BottomStart).padding(6.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(a.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
        Text(listOf(a.type.replaceFirstChar { it.uppercase() }.let { if (it == "Album") "Álbum" else it }, a.artist).filter { it.isNotBlank() }.joinToString(" • "),
            maxLines = 1, overflow = TextOverflow.Ellipsis, color = C.Sub, style = MaterialTheme.typography.bodySmall)
    }
}

/** Etiqueta «Descargado» para álbumes que ya tienes completos. */
@Composable
fun DownloadedChip(modifier: Modifier = Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = .7f)).padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LikedBadge(size = 12.dp)
        Spacer(Modifier.width(4.dp))
        Text("Descargado", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun ArtistCircle(a: DzArtist, onClick: () -> Unit, width: Dp = 120.dp) {
    Column(Modifier.width(width).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        RemoteImage(a.picture, width, shape = artShape(width), placeholder = Icons.Rounded.Person, seed = a.name)
        Spacer(Modifier.height(8.dp))
        Text(a.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
        Text("Artista", color = C.Sub, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun <T> CardStrip(items: List<T>, key: (T) -> Any, content: @Composable (T) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items(items, key = key) { content(it) }
    }
}

// =====================================================================  elegir versión

@Composable
fun ChooseDialog(req: ChooseReq) {
    val app = LocalApp.current
    val t = req.track
    AlertDialog(
        onDismissRequest = { app.choose = null },
        containerColor = C.Sheet,
        title = { Text("¿Es alguna de estas?") },
        text = {
            Column {
                Text("No hay una coincidencia exacta para «${t.title}» de ${t.artist} (${fmtDuration(t.durationSec)}).", color = C.Sub, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                LazyColumn(Modifier.height(340.dp)) {
                    items(req.result.ranked.take(8), key = { it.candidate.videoId }) { s ->
                        val c: YtCandidate = s.candidate
                        Row(Modifier.fillMaxWidth().clickable { app.choose = null; req.onPick(c) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            RemoteImage(c.thumbnailUrl, 46.dp, seed = c.title)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(c.title, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(
                                    listOf(c.artist, fmtDuration(c.durationSec), if (c.officialAudio) "Audio oficial" else if (c.isVideo) "Video" else "")
                                        .filter { it.isNotBlank() }.joinToString(" · "),
                                    color = C.Sub, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { app.choose = null }) { Text("Cancelar", color = C.Accent) } },
    )
}

// =====================================================================  pantallas

@Composable
private fun OnlineTopBar(title: String, actions: (@Composable () -> Unit)? = null) {
    val app = LocalApp.current
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { app.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Atrás") }
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        actions?.invoke()
    }
}

/** Carga genérica con reintento. */
@Composable
private fun <T> rememberLoad(key: Any, load: suspend () -> T): Triple<T?, String?, () -> Unit> {
    var data by remember(key) { mutableStateOf<T?>(null) }
    var error by remember(key) { mutableStateOf<String?>(null) }
    var retry by remember(key) { mutableIntStateOf(0) }
    LaunchedEffect(key, retry) {
        error = null
        try { data = load() } catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.message ?: "Sin conexión" }
    }
    return Triple(data, error, { retry++ })
}

@Composable
private fun Loading(error: String?, retry: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        if (error != null) CenterMessage("No se pudo cargar", error, "Reintentar", retry)
        else CircularProgressIndicator(Modifier.align(Alignment.Center), color = C.Accent)
    }
}

@Composable
private fun PlayShuffleRow(onPlay: () -> Unit, onShuffle: () -> Unit, extra: (@Composable () -> Unit)? = null) {
    PlayShufflePills(onPlay, onShuffle)
    if (extra != null) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.Center) { extra() }
}

/** Fila de íconos del álbum: + (guardar todo), compartir y más. */
@Composable
private fun AlbumActions(p: DzAlbumPage, ownedAll: Boolean, onArtist: (() -> Unit)?) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val lib = Snap.lib
    var menu by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        if (ownedAll) Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { LikedBadge(size = 24.dp) }
        else IconButton(onClick = {
            if (saving) return@IconButton
            val missing = p.tracks.filter { LocalMatch.find(it, lib) == null }
            saving = true
            app.say("Guardando ${missing.size} canciones · mira el avance en Biblioteca › Descargas")
            scope.launch { try { missing.forEach { t -> runCatching { downloadOnline(ctx, app, t, null, t.title) } } } finally { saving = false } }
        }) {
            if (saving) CircularProgressIndicator(Modifier.size(22.dp), color = C.Accent, strokeWidth = 2.dp)
            else Icon(Icons.Rounded.AddCircleOutline, "Guardar álbum completo", tint = C.Text, modifier = Modifier.size(28.dp))
        }
        IconButton(onClick = { PlayerConn.addOnlineToQueue(p.tracks); app.say("Agregado a la fila") }) {
            Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, "Agregar a la fila", tint = C.Text, modifier = Modifier.size(28.dp))
        }
        IconButton(onClick = { shareOnline(ctx, p.album.title, p.album.artist) }) {
            Icon(Icons.Rounded.Share, "Compartir", tint = C.Text, modifier = Modifier.size(24.dp))
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Más opciones", tint = C.Text) }
            DropdownMenu(menu, { menu = false }, containerColor = C.Sheet) {
                DropdownMenuItem({ Text("Reproducir a continuación") }, { menu = false; PlayerConn.addOnlineToQueue(p.tracks, next = true); app.say("Sonará a continuación") })
                if (onArtist != null) DropdownMenuItem({ Text("Ir al artista") }, { menu = false; onArtist() })
            }
        }
    }
}

@Composable
fun OnlineListScreen(key: String, title: String) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val bottom = LocalBottomPad.current
    val (list, error, retry) = rememberLoad(key) { OnlineLists.load(key) ?: error("Lista no disponible") }
    Column(Modifier.fillMaxSize()) {
        OnlineTopBar(list?.title ?: title)
        if (list == null) { Loading(error, retry); return@Column }
        LazyColumn(contentPadding = PaddingValues(bottom = bottom + 16.dp)) {
            item {
                val ctx = LocalContext.current
                val lib = Snap.lib
                val owned = remember(list, lib) { list.tracks.count { LocalMatch.find(it, lib) != null } }
                var saving by remember { mutableStateOf(false) }
                val all = owned >= list.tracks.size && list.tracks.isNotEmpty()
                val actions = buildList {
                    add(HeaderAction(Icons.Rounded.AddCircleOutline, "Agregar") { PlayerConn.addOnlineToQueue(list.tracks); app.say("Agregado a la fila") })
                    if (!all) add(HeaderAction(Icons.Rounded.Download, if (saving) "Guardando…" else "Descargar") {
                        if (saving) return@HeaderAction
                        val missing = list.tracks.filter { LocalMatch.find(it, lib) == null }
                        saving = true
                        app.say("Guardando ${missing.size} canciones · mira el avance en Biblioteca › Descargas")
                        scope.launch { try { missing.forEach { t -> runCatching { downloadOnline(ctx, app, t, null, t.title) } } } finally { saving = false } }
                    })
                    add(HeaderAction(Icons.Rounded.Share, "Compartir") { shareOnline(ctx, list.title, list.subtitle) })
                }
                ListHeader(
                    title = list.title, meta = "Playlist • ${list.tracks.size} canciones",
                    status = when { all -> "Guardada en tu biblioteca"; owned > 0 -> "$owned de ${list.tracks.size} descargadas"; else -> null },
                    statusDone = all, actions = actions,
                    onPlay = { app.playOnline(scope, list.tracks, 0, list.title, "ol:$key") },
                    onShuffle = { PlayerConn.playOnline(list.tracks, -1, list.title, "ol:$key", shuffle = true) },
                    extraLine = if (list.subtitle.isNotBlank()) ({ Text(list.subtitle, color = C.Sub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }) else null,
                    underTopBar = false,
                ) { size -> RemoteImage(list.cover, size, shape = RoundedCornerShape(14.dp), seed = list.title) }
            }
            itemsIndexed(list.tracks, key = { _, t -> "t" + t.id }) { i, t ->
                OnlineTrackRow(t, if (key.startsWith("top") || key.startsWith("genre:")) i + 1 else null, { app.playOnline(scope, list.tracks, i, list.title, "ol:$key") }, listStyle = true)
            }
        }
    }
}

@Composable
fun OnlineAlbumScreen(id: Long, title: String, localAlbumId: Long? = null) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val bottom = LocalBottomPad.current
    val lib by Library.state.collectAsState()
    val (p, error, retry) = rememberLoad<DzAlbumPage>(id) { DeezerCatalog.album(id).also { mx.atvsonar.app.online.DzRegistry.putAll(it.tracks) } }
    // si no carga (sin internet) y lo tienes, se muestra tu álbum
    val localId = localAlbumId ?: p?.let { LocalMatch.album(it.album, lib)?.id }
    if (p == null && error != null && localId != null && lib.albumById.containsKey(localId)) { CollectionScreen(mx.atvsonar.app.data.Keys.album(localId)); return }
    Column(Modifier.fillMaxSize()) {
        OnlineTopBar(p?.album?.title ?: title)
        if (p == null) { Loading(error, retry); return@Column }
        val ownedCount = remember(p, lib) { p.tracks.count { LocalMatch.find(it, lib) != null } }
        val label = p.album.title
        LazyColumn(contentPadding = PaddingValues(bottom = bottom + 16.dp)) {
            item {
                Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    RemoteImage(p.album.coverBig ?: p.album.cover, 260.dp, shape = RoundedCornerShape(12.dp), placeholder = Icons.Rounded.Album, seed = p.album.title)
                    Spacer(Modifier.height(16.dp))
                    Text(p.album.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, maxLines = 3, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    val artistId = p.tracks.firstOrNull()?.artistId ?: 0
                    Text(
                        listOf(p.album.artist, p.album.type.replaceFirstChar { it.uppercase() }.let { if (it == "Album" || it.isBlank()) "Álbum" else it }, p.releaseDate.take(4))
                            .filter { it.isNotBlank() }.joinToString(" · "),
                        color = C.Sub, fontSize = 14.sp,
                        modifier = Modifier.clickable(enabled = artistId > 0) { app.go(Route.OnlineArtist(artistId, p.album.artist)) }.padding(4.dp),
                    )
                    Text(listOf(p.genre, "${p.tracks.size} canciones").filter { it.isNotBlank() }.joinToString(" · "), color = C.Dim, fontSize = 12.sp)
                    if (ownedCount > 0 && ownedCount >= p.tracks.size) { Spacer(Modifier.height(8.dp)); DownloadedChip() }
                }
            }
            item {
                val artistId = p.tracks.firstOrNull()?.artistId ?: 0
                AlbumActions(p, ownedCount > 0 && ownedCount >= p.tracks.size, if (artistId > 0) ({ app.go(Route.OnlineArtist(artistId, p.album.artist)) }) else null)
            }
            val localAlbum = localId?.let { lib.albumById[it] }
            if (localAlbum != null) item {
                LibraryLink("En tu biblioteca", "${localAlbum.songs.size} canciones · ver tu álbum") { app.go(Route.LocalColl(mx.atvsonar.app.data.Keys.album(localAlbum.id))) }
            }
            item {
                PlayShuffleRow(
                    { app.playOnline(scope, p.tracks, 0, label, "oal:$id") },
                    { PlayerConn.playOnline(p.tracks, -1, label, "oal:$id", shuffle = true) },
                )
            }
            itemsIndexed(p.tracks, key = { _, t -> "at" + t.id }) { i, t ->
                OnlineTrackRow(t, t.trackNumber.takeIf { it > 0 } ?: (i + 1), { app.playOnline(scope, p.tracks, i, label, "oal:$id") }, showCover = false, showAlbum = false)
            }
        }
    }
}

@Composable
fun OnlineArtistScreen(id: Long, name: String, localName: String? = null) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val bottom = LocalBottomPad.current
    val lib by Library.state.collectAsState()
    val store by Store.data.collectAsState()
    val (p, error, retry) = rememberLoad<DzArtistPage>(id) { DeezerCatalog.artist(id).also { mx.atvsonar.app.online.DzRegistry.putAll(it.top) } }
    val (related) = rememberLoad<List<DzArtist>>("rel$id") { DeezerCatalog.related(id) }
    // tu artista: por nombre, o el que asignaste a mano a este perfil
    val local = remember(lib, localName, p, store.artistLinks) {
        localArtist(lib, localName ?: p?.artist?.name ?: name)
            ?: store.artistLinks.entries.firstOrNull { it.value == id }?.key?.let { k -> lib.artists.firstOrNull { mx.atvsonar.app.data.Matcher.norm(it.name) == k } }
    }
    // si no carga (sin internet) y lo tienes, se muestra tu artista
    if (p == null && error != null && local != null) { CollectionScreen(mx.atvsonar.app.data.Keys.artist(local.name)); return }
    val linkName = local?.name ?: localName ?: name
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        OnlineTopBar(p?.artist?.name ?: name) {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Más opciones") }
                DropdownMenu(menu, { menu = false }, containerColor = C.Sheet) {
                    DropdownMenuItem({ Text("No es este artista") }, { menu = false; app.pickArtistFor = linkName })
                    if (local != null) DropdownMenuItem({ Text("Usar solo mi biblioteca") }, {
                        menu = false; Store.linkArtist(linkName, 0); app.say("«$linkName» se mostrará solo con tu música")
                    })
                    if (store.artistLinks.containsKey(mx.atvsonar.app.data.Matcher.norm(linkName))) DropdownMenuItem({ Text("Restablecer") }, {
                        menu = false; Store.unlinkArtist(linkName); app.say("Se buscará su perfil automáticamente")
                    })
                }
            }
        }
        if (p == null) { Loading(error, retry); return@Column }
        val label = p.artist.name
        var tab by androidx.compose.runtime.saveable.rememberSaveable(id) { mutableIntStateOf(0) }
        val albums = p.albums.filter { it.type == "album" || it.type.isBlank() }
        val singles = p.albums - albums.toSet()
        val latest = remember(p) { p.albums.maxByOrNull { it.released.ifBlank { it.year } } }
        LazyColumn(contentPadding = PaddingValues(bottom = bottom + 16.dp)) {
            item {
                // portada ancha con la foto redonda encima, como en el diseño
                Box(Modifier.fillMaxWidth().height(250.dp)) {
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        RemoteImage(p.artist.picture, maxWidth, Modifier.align(Alignment.Center).graphicsLayer { alpha = .55f }, shape = RoundedCornerShape(0.dp), seed = p.artist.name)
                    }
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, C.AccentDark.copy(alpha = .25f), C.Bg))))
                    Row(Modifier.align(Alignment.BottomStart).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        RemoteImage(p.artist.picture, 88.dp, Modifier.border(2.dp, C.Accent, artShape(88.dp)), shape = artShape(88.dp), placeholder = Icons.Rounded.Person, seed = p.artist.name)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(p.artist.name, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOf("Artista", "${p.albums.size} lanzamientos", "${p.top.size} canciones").joinToString(" · "),
                                color = C.Sub, fontSize = 13.sp,
                            )
                            if (p.artist.fans > 0) Text(fmtFans(p.artist.fans), color = C.Dim, fontSize = 12.sp)
                        }
                    }
                }
            }
            item {
                PlayShuffleRow(
                    { app.playOnline(scope, p.top, 0, label, "oar:$id") },
                    { PlayerConn.playOnline(p.top, -1, label, "oar:$id", shuffle = true) },
                ) {
                    OutlineButton("Mix del artista", { app.go(Route.OnlineList("mix:$id", "Mix de ${p.artist.name}")) })
                }
            }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Inicio", "Álbumes", "Canciones", "Parecidos").forEachIndexed { i, t -> Pill(t, tab == i, { tab = i }) }
                }
            }
            if (tab == 1) {
                val rows = p.albums.chunked(2)
                items(rows.size, key = { "ab$it" }) { i ->
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        rows[i].forEach { a -> Box(Modifier.weight(1f)) { AlbumCard(a, { app.go(Route.OnlineAlbum(a.id, a.title)) }, width = 170.dp) } }
                        if (rows[i].size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                return@LazyColumn
            }
            if (tab == 2) {
                itemsIndexed(p.top, key = { _, t -> "all" + t.id }) { i, t -> OnlineTrackRow(t, i + 1, { app.playOnline(scope, p.top, i, label, "oar:$id") }) }
                return@LazyColumn
            }
            if (tab == 3) {
                val rel = related.orEmpty()
                if (rel.isEmpty()) item { Text("Sin artistas parecidos por ahora.", color = C.Sub, modifier = Modifier.padding(16.dp)) }
                val rows = rel.chunked(3)
                items(rows.size, key = { "rl$it" }) { i ->
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rows[i].forEach { a -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { ArtistCircle(a, { app.go(Route.OnlineArtist(a.id, a.name)) }, width = 104.dp) } }
                        repeat(3 - rows[i].size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                return@LazyColumn
            }
            if (latest != null) {
                item { SectionTitle("Último lanzamiento") }
                item {
                    Row(
                        Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.Card)
                            .clickable { app.go(Route.OnlineAlbum(latest.id, latest.title)) }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RemoteImage(latest.coverBig ?: latest.cover, 72.dp, shape = RoundedCornerShape(8.dp), seed = latest.title)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(latest.title, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(listOf(latest.released.ifBlank { latest.year }, latest.type.replaceFirstChar { it.uppercase() }.let { if (it == "Album") "Álbum" else it }).filter { it.isNotBlank() }.joinToString(" · "), color = C.Sub, fontSize = 13.sp)
                        }
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = C.Sub)
                    }
                }
            }
            if (p.top.isNotEmpty()) {
                item { SectionTitle("Populares") }
                itemsIndexed(p.top.take(10), key = { _, t -> "top" + t.id }) { i, t ->
                    OnlineTrackRow(t, i + 1, { app.playOnline(scope, p.top, i, label, "oar:$id") })
                }
            }
            // lo que ya tienes de este artista
            if (local != null) {
                val mine = local.songs.sortedByDescending { store.playCounts[it.id] ?: 0 }.take(5)
                item { SectionTitle("En tu biblioteca", action = "Ver todo") { app.go(Route.LocalColl(mx.atvsonar.app.data.Keys.artist(local.name))) } }
                items(mine, key = { "mine" + it.id }) { s ->
                    SongRow(s, onClick = { PlayerConn.play(local.songs, local.songs.indexOf(s), mx.atvsonar.app.data.Keys.artist(local.name), local.name) },
                        contextKey = mx.atvsonar.app.data.Keys.artist(local.name))
                }
                val localAlbums = local.albums.mapNotNull { mx.atvsonar.app.data.Collections.resolve(mx.atvsonar.app.data.Keys.album(it.id), lib, store) }
                if (localAlbums.size > 0) item { CardRow(localAlbums) }
            }
            if (albums.isNotEmpty()) {
                item { SectionTitle("Álbumes") }
                item { CardStrip(albums, { "a" + it.id }) { a -> AlbumCard(a, { app.go(Route.OnlineAlbum(a.id, a.title)) }) } }
            }
            if (singles.isNotEmpty()) {
                item { SectionTitle("Sencillos y EP") }
                item { CardStrip(singles, { "s" + it.id }) { a -> AlbumCard(a, { app.go(Route.OnlineAlbum(a.id, a.title)) }) } }
            }
            if (!related.isNullOrEmpty()) {
                item { SectionTitle("A los fans también les gusta") }
                item { CardStrip(related, { "r" + it.id }) { a -> ArtistCircle(a, { app.go(Route.OnlineArtist(a.id, a.name)) }) } }
            }
            if (p.top.size > 10) {
                item { SectionTitle("Más canciones") }
                itemsIndexed(p.top.drop(10), key = { _, t -> "more" + t.id }) { i, t ->
                    OnlineTrackRow(t, i + 11, { app.playOnline(scope, p.top, i + 10, label, "oar:$id") })
                }
            }
        }
    }
}

/** Resultados online de una búsqueda (se agregan debajo de los de tu biblioteca). */
fun LazyListScope.onlineSearchItems(
    r: mx.atvsonar.app.online.DzSearch, kind: Int, app: AppState, scope: CoroutineScope,
) {
    // kind: 0 todo, 1 canciones, 2 artistas, 3 álbumes
    if (kind == 0) r.artists.firstOrNull()?.let { a ->
        item(key = "o-topartist") {
            Row(Modifier.fillMaxWidth().clickable { app.go(Route.OnlineArtist(a.id, a.name)) }.padding(horizontal = 16.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                RemoteImage(a.picture, 50.dp, shape = artShape(50.dp), placeholder = Icons.Rounded.Person, seed = a.name)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(a.name, style = MaterialTheme.typography.bodyLarge)
                    Text(listOf("Artista", fmtFans(a.fans)).filter { it.isNotBlank() }.joinToString(" • "), color = C.Sub, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
    if (kind == 0 || kind == 1) {
        val list = if (kind == 0) r.tracks.take(15) else r.tracks
        itemsIndexed(list, key = { _, t -> "o-t" + t.id }) { i, t -> OnlineTrackRow(t, null, { app.playOnline(scope, list, i, "Búsqueda", "osearch") }) }
    }
    if ((kind == 0 || kind == 3) && r.albums.isNotEmpty()) {
        if (kind == 0) {
            item(key = "o-al-t") { SectionTitle("Álbumes") }
            item(key = "o-al") { CardStrip(r.albums, { "o-al" + it.id }) { a -> AlbumCard(a, { app.go(Route.OnlineAlbum(a.id, a.title)) }) } }
        } else items(r.albums, key = { "o-al" + it.id }) { a ->
            Row(Modifier.fillMaxWidth().clickable { app.go(Route.OnlineAlbum(a.id, a.title)) }.padding(horizontal = 16.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                RemoteImage(a.cover, 50.dp, placeholder = Icons.Rounded.Album, seed = a.title)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(a.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                    Text("Álbum • ${a.artist}", maxLines = 1, overflow = TextOverflow.Ellipsis, color = C.Sub, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
    if ((kind == 0 || kind == 2) && r.artists.size > (if (kind == 0) 1 else 0)) {
        if (kind == 0) {
            item(key = "o-ar-t") { SectionTitle("Artistas") }
            item(key = "o-ar") { CardStrip(r.artists.drop(1), { "o-ar" + it.id }) { a -> ArtistCircle(a, { app.go(Route.OnlineArtist(a.id, a.name)) }, 100.dp) } }
        } else items(r.artists, key = { "o-ar" + it.id }) { a ->
            Row(Modifier.fillMaxWidth().clickable { app.go(Route.OnlineArtist(a.id, a.name)) }.padding(horizontal = 16.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                RemoteImage(a.picture, 50.dp, shape = artShape(50.dp), placeholder = Icons.Rounded.Person, seed = a.name)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(a.name, style = MaterialTheme.typography.bodyLarge)
                    Text(listOf("Artista", fmtFans(a.fans)).filter { it.isNotBlank() }.joinToString(" • "), color = C.Sub, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}


/** Artista de tu biblioteca con ese nombre (sin importar acentos ni mayúsculas). */
fun localArtist(lib: mx.atvsonar.app.data.LibState, name: String): mx.atvsonar.app.data.Artist? =
    lib.artist(name) ?: mx.atvsonar.app.data.Matcher.norm(name).let { n -> lib.artists.firstOrNull { mx.atvsonar.app.data.Matcher.norm(it.name) == n } }

@Composable
private fun LibraryLink(title: String, sub: String, onClick: () -> Unit) {
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(C.Card)
            .clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LikedBadge(size = 22.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(sub, color = C.Sub, fontSize = 13.sp)
        }
    }
}

/** Perfil único de artista: el de Deezer con «En tu biblioteca»; sin internet o sin coincidencia, el local. */
@Composable
fun ArtistProfile(name: String, deezerId: Long? = null) {
    val app = LocalApp.current
    val online by mx.atvsonar.app.data.Net.online.collectAsState()
    val lib by Library.state.collectAsState()
    val store by Store.data.collectAsState()
    val local = remember(lib, name) { localArtist(lib, name) }
    // lo elegido a mano manda: un id de Deezer, o 0 = «usar solo mi biblioteca»
    val link = store.artistLinks[mx.atvsonar.app.data.Matcher.norm(local?.name ?: name)]
    var auto by remember(name, deezerId) { mutableStateOf(deezerId) }
    var tried by remember(name, deezerId) { mutableStateOf(deezerId != null) }
    LaunchedEffect(name, deezerId, online, link) {
        if (link == null && auto == null && online) { auto = runCatching { DeezerCatalog.artistIdFor(name) }.getOrNull(); tried = true }
    }
    val dz = when { link == 0L -> null; link != null -> link; else -> auto }
    when {
        online && dz != null -> OnlineArtistScreen(dz, name, local?.name)
        local != null && (!online || tried || link == 0L) -> Box(Modifier.fillMaxSize()) {
            CollectionScreen(mx.atvsonar.app.data.Keys.artist(local.name))
            // no se encontró su perfil (y no se eligió «solo biblioteca»): ofrecer buscarlo
            if (online && link == null) {
                var hide by remember(name) { mutableStateOf(false) }
                if (!hide) Row(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = LocalBottomPad.current + 8.dp, start = 12.dp, end = 12.dp)
                        .fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(C.CardHi).padding(start = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("No encontramos su perfil en línea", fontSize = 13.sp, color = C.Sub, modifier = Modifier.weight(1f))
                    TextButton({ app.pickArtistFor = local.name }) { Text("Buscar", color = C.Accent, fontWeight = FontWeight.Bold) }
                    IconButton({ hide = true }) { Icon(Icons.Rounded.Close, "Cerrar", tint = C.Sub) }
                }
            }
        }
        !online -> Box(Modifier.fillMaxSize()) { CenterMessage("Sin conexión", "Este artista no está en tu biblioteca. Vuelve a intentarlo con internet.") }
        tried || link == 0L -> Box(Modifier.fillMaxSize()) { CenterMessage("No encontrado", "No encontramos a «$name».", "Buscar su perfil") { app.pickArtistFor = name } }
        else -> Box(Modifier.fillMaxSize()) { CircularProgressIndicator(Modifier.align(Alignment.Center), color = C.Accent) }
    }
}

/** Elegir a mano el perfil en línea correcto de un artista. */
@Composable
fun ArtistPickDialog(name: String) {
    val app = LocalApp.current
    var q by remember(name) { mutableStateOf(name) }
    var results by remember { mutableStateOf<List<DeezerCatalog.ArtistHit>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(q) {
        kotlinx.coroutines.delay(300)
        error = null
        try { results = DeezerCatalog.searchArtists(q) } catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.message ?: "Sin conexión" }
    }
    AlertDialog(
        onDismissRequest = { app.pickArtistFor = null },
        containerColor = C.Sheet,
        title = { Text("¿Cuál es «$name»?") },
        text = {
            Column {
                androidx.compose.material3.OutlinedTextField(q, { q = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text("Buscar artista") },
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(focusedBorderColor = C.Accent, cursorColor = C.Accent))
                Spacer(Modifier.height(8.dp))
                Box(Modifier.height(380.dp)) {
                    val r = results
                    when {
                        error != null -> Text(error!!, color = C.Sub, modifier = Modifier.padding(8.dp))
                        r == null -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = C.Accent)
                        r.isEmpty() -> Text("Sin resultados", color = C.Sub, modifier = Modifier.padding(8.dp))
                        else -> LazyColumn {
                            items(r, key = { it.artist.id }) { h ->
                                // una canción popular ayuda a reconocerlo
                                val hit by androidx.compose.runtime.produceState<String?>(null, h.artist.id) {
                                    value = runCatching { DeezerCatalog.artistTop(h.artist.id, 1).firstOrNull()?.title }.getOrNull()
                                }
                                Row(
                                    Modifier.fillMaxWidth().clickable {
                                        Store.linkArtist(name, h.artist.id); app.pickArtistFor = null
                                        app.say("Perfil asignado: ${h.artist.name}")
                                    }.padding(vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RemoteImage(h.artist.picture, 48.dp, shape = artShape(48.dp), placeholder = Icons.Rounded.Person, seed = h.artist.name)
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(h.artist.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(listOf(fmtFans(h.artist.fans), if (h.albums > 0) "${h.albums} álbumes" else "").filter { it.isNotBlank() }.joinToString(" · "),
                                            color = C.Sub, fontSize = 12.sp, maxLines = 1)
                                        hit?.let { Text("♪ $it", color = C.Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton({ app.pickArtistFor = null }) { Text("Cancelar", color = C.Accent) } },
    )
}

/** Página única de álbum: la de Deezer marcando lo que tienes; sin internet o sin coincidencia, la local. */
@Composable
fun AlbumProfile(localId: Long) {
    val online by mx.atvsonar.app.data.Net.online.collectAsState()
    val lib by Library.state.collectAsState()
    val al = lib.albumById[localId]
    var id by remember(localId) { mutableStateOf<Long?>(null) }
    var tried by remember(localId) { mutableStateOf(false) }
    LaunchedEffect(localId, online, al?.title) {
        if (al != null && id == null && online) {
            id = runCatching { DeezerCatalog.findAlbum(al.title, al.songs.firstOrNull()?.albumArtist?.ifBlank { null } ?: al.artist) }.getOrNull()
            tried = true
        }
    }
    val dz = id
    when {
        al == null -> CollectionScreen(mx.atvsonar.app.data.Keys.album(localId))
        online && dz != null -> OnlineAlbumScreen(dz, al.title, localId)
        !online || tried -> CollectionScreen(mx.atvsonar.app.data.Keys.album(localId))
        else -> Box(Modifier.fillMaxSize()) { CircularProgressIndicator(Modifier.align(Alignment.Center), color = C.Accent) }
    }
}
