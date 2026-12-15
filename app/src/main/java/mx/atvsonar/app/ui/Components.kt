package mx.atvsonar.app.ui

import androidx.compose.foundation.layout.statusBarsPadding

import androidx.compose.material.icons.rounded.DownloadDone

import androidx.compose.ui.draw.shadow

import androidx.compose.ui.geometry.Offset

import androidx.compose.ui.draw.drawBehind

import mx.atvsonar.app.data.formatDuration

import androidx.compose.material.icons.rounded.PlayArrow
import mx.atvsonar.app.playback.remoteVideoId

import android.graphics.Bitmap
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mx.atvsonar.app.R
import mx.atvsonar.app.data.ArtLoader
import mx.atvsonar.app.data.Coll
import mx.atvsonar.app.data.CollKind
import mx.atvsonar.app.data.Keys
import mx.atvsonar.app.data.Song
import mx.atvsonar.app.data.Store
import mx.atvsonar.app.playback.PlayerConn

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
private val artDispatcher = Dispatchers.IO.limitedParallelism(4)

private val placeholderColors = listOf(
    0xFF1E3264, 0xFF8D67AB, 0xFF27856A, 0xFFE8115B, 0xFFD84315, 0xFF503750, 0xFFBA5D07,
    0xFF0D73EC, 0xFF477D95, 0xFFAF2896, 0xFF509BF5, 0xFF7D4B32, 0xFF283EA0, 0xFF1D7A4E,
).map { Color(it) }

fun seedColor(seed: String): Color = placeholderColors[(seed.hashCode() and 0x7fffffff) % placeholderColors.size]

@Composable
fun Logo(modifier: Modifier = Modifier, height: Dp = 22.dp) {
    Image(
        painterResource(R.drawable.logo_sonar), contentDescription = "SONAR",
        modifier = modifier.height(height).aspectRatio(701f / 277f),
    )
}

/** Logo original con ATV: solo en «Acerca de». */
@Composable
fun LogoAtv(modifier: Modifier = Modifier, height: Dp = 36.dp) {
    Image(
        painterResource(R.drawable.logo_atv_sonar), contentDescription = "ATV SONAR",
        modifier = modifier.height(height).aspectRatio(719f / 256f),
    )
}

/** Logo horizontal (una línea) para las cabeceras de Inicio y Buscar. */
@Composable
fun LogoWide(modifier: Modifier = Modifier, height: Dp = 22.dp) {
    // en pantallas angostas se achica para no empujar los botones
    androidx.compose.foundation.layout.BoxWithConstraints(modifier, contentAlignment = Alignment.CenterStart) {
        val h = if (maxWidth == Dp.Infinity) height else minOf(height, maxWidth / LOGO_WIDE_RATIO)
        Image(
            painterResource(R.drawable.logo_sonar_h), contentDescription = "SONAR",
            modifier = Modifier.height(h).aspectRatio(LOGO_WIDE_RATIO),
        )
    }
}

private const val LOGO_WIDE_RATIO = 967f / 116f

@Composable
fun rememberArt(albumId: Long, songId: Long, px: Int): Bitmap? {
    val ctx = LocalContext.current
    var bmp by remember(albumId, px) { mutableStateOf(ArtLoader.cached(albumId, px)) }
    LaunchedEffect(albumId, px) {
        if (bmp == null && albumId >= 0 && !ArtLoader.isMissing(albumId, px)) {
            bmp = withContext(artDispatcher) { ArtLoader.load(ctx, albumId, songId, px) }
        }
    }
    return bmp
}

/** Color dominante de la portada (para fondos degradados). */
@Composable
fun rememberArtColor(song: Song?): Color {
    val ctx = LocalContext.current
    val id = song?.albumId ?: -1
    var c by remember(id) { mutableStateOf(ArtLoader.cachedColor(id)?.let { Color(it) }) }
    LaunchedEffect(id) {
        if (c == null && song != null) {
            c = withContext(artDispatcher) { ArtLoader.color(ctx, song.albumId, song.id) }?.let { Color(it) }
                ?: seedColor(song.album).copy(alpha = 1f)
        }
    }
    return c ?: Color(0xFF3A3A3A)
}

fun Color.darken(f: Float) = Color(red * (1 - f), green * (1 - f), blue * (1 - f), alpha)

@Composable
fun Art(
    song: Song?,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    shape: Shape = RoundedCornerShape(4.dp),
) {
    // canción online: portada remota (Deezer o miniatura)
    if (song != null && (song.path.startsWith("dz:") || song.path.startsWith("remote:"))) {
        RemoteImage(mx.atvsonar.app.playback.onlineArtOf(song), size, modifier, shape, seed = song.album)
        return
    }
    val px = with(LocalDensity.current) { size.roundToPx() }
    val bmp = if (song != null) rememberArt(song.albumId, song.id, px) else null
    Box(
        modifier.size(size).clip(shape).background(
            Brush.linearGradient(listOf(seedColor(song?.album ?: "").copy(alpha = .9f), Color(0xFF1A1A1A))),
        ),
        contentAlignment = Alignment.Center,
    ) {
        if (bmp != null) {
            Image(bmp.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(Icons.Rounded.MusicNote, null, tint = Color.White.copy(alpha = .55f), modifier = Modifier.size(size * 0.42f))
        }
    }
}

@Composable
private fun IconTile(icon: ImageVector, brush: Brush, size: Dp, shape: Shape, modifier: Modifier) {
    Box(modifier.size(size).clip(shape).background(brush), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(size * 0.38f))
    }
}

/** Imagen de una colección: portada, mosaico, círculo de artista o ícono. */
@Composable
fun CollArt(coll: Coll, size: Dp, modifier: Modifier = Modifier, corner: Dp = 4.dp, square: Boolean = false) {
    val shape = if (coll.kind == CollKind.ARTIST && !square) artShape(size) else RoundedCornerShape(corner)
    if (mx.atvsonar.app.data.Covers.supports(coll.key)) {
        val ctx = LocalContext.current
        val ver by mx.atvsonar.app.data.Covers.version.collectAsState()
        var custom by remember(coll.key, ver) { mutableStateOf(mx.atvsonar.app.data.Covers.cached(coll.key)) }
        LaunchedEffect(coll.key, ver) { if (custom == null) custom = withContext(artDispatcher) { mx.atvsonar.app.data.Covers.bitmap(ctx, coll.key) } }
        custom?.let { b ->
            Image(b.asImageBitmap(), coll.title, contentScale = ContentScale.Crop, modifier = modifier.size(size).clip(shape))
            return
        }
    }
    when {
        coll.kind == CollKind.LIKED -> IconTile(
            Icons.Rounded.Favorite, Brush.linearGradient(listOf(Color(0xFF5C2700), C.Accent, Color(0xFFFFD2A8))), size, shape, modifier,
        )
        coll.key == Keys.RECENT_ADDED -> IconTile(
            Icons.Rounded.Schedule, Brush.linearGradient(listOf(Color(0xFF283EA0), Color(0xFF509BF5))), size, shape, modifier,
        )
        coll.key == Keys.TOP -> IconTile(
            Icons.AutoMirrored.Rounded.TrendingUp, Brush.linearGradient(listOf(Color(0xFFAF2896), Color(0xFFF59B23))), size, shape, modifier,
        )
        coll.key == Keys.ALL -> IconTile(
            Icons.Rounded.Shuffle, Brush.linearGradient(listOf(Color.Black, C.AccentDark)), size, shape, modifier,
        )
        coll.kind == CollKind.PLAYLIST -> {
            val distinct = coll.artSongs.distinctBy { it.albumId }.take(4)
            when {
                distinct.isEmpty() -> IconTile(Icons.Rounded.MusicNote, Brush.linearGradient(listOf(C.CardHi, C.CardHi)), size, shape, modifier)
                distinct.size < 4 -> Art(distinct.first(), modifier, size, shape)
                else -> Column(modifier.size(size).clip(shape)) {
                    Row(Modifier.weight(1f)) { Art(distinct[0], size = size / 2, shape = RoundedCornerShape(0.dp)); Art(distinct[1], size = size / 2, shape = RoundedCornerShape(0.dp)) }
                    Row(Modifier.weight(1f)) { Art(distinct[2], size = size / 2, shape = RoundedCornerShape(0.dp)); Art(distinct[3], size = size / 2, shape = RoundedCornerShape(0.dp)) }
                }
            }
        }
        coll.kind == CollKind.FOLDER -> Box(modifier.size(size)) {
            Art(coll.artSongs.firstOrNull(), size = size, shape = shape)
            Box(
                Modifier.align(Alignment.BottomEnd).padding(size * 0.05f).size(size * 0.32f).clip(RoundedCornerShape(4.dp)).background(Color.Black.copy(alpha = .75f)),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Folder, null, tint = C.Accent, modifier = Modifier.size(size * 0.22f)) }
        }
        coll.kind == CollKind.ARTIST -> ArtistArt(coll.title, coll.artSongs.firstOrNull(), size, modifier, shape)
        else -> Art(coll.artSongs.firstOrNull(), modifier, size, shape)
    }
}

/** Barras animadas que indican lo que suena. */
@Composable
fun Equalizer(modifier: Modifier = Modifier, playing: Boolean = true, color: Color = C.Accent) {
    val t = rememberInfiniteTransition(label = "eq")
    val a by t.animateFloat(.3f, 1f, infiniteRepeatable(tween(420), RepeatMode.Reverse), label = "a")
    val b by t.animateFloat(1f, .25f, infiniteRepeatable(tween(530), RepeatMode.Reverse), label = "b")
    val c by t.animateFloat(.5f, .9f, infiniteRepeatable(tween(370), RepeatMode.Reverse), label = "c")
    Row(modifier.size(14.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        listOf(a, b, c).forEach { h ->
            Box(Modifier.width(3.dp).fillMaxHeight(if (playing) h else .35f).background(color, RoundedCornerShape(1.dp)))
        }
    }
}

@Composable
fun LikedBadge(modifier: Modifier = Modifier, size: Dp = 16.dp) {
    Box(modifier.size(size).clip(CircleShape).background(C.Accent), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Check, null, tint = Color.Black, modifier = Modifier.size(size * .72f))
    }
}

@Composable
fun LikeButton(liked: Boolean, onClick: () -> Unit, size: Dp = 26.dp) {
    IconButton(onClick = onClick) {
        if (liked) LikedBadge(size = size)
        else Box(
            Modifier.size(size).border(1.6.dp, C.Sub, CircleShape), contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Add, "Agregar a Tus me gusta", tint = C.Sub, modifier = Modifier.size(size * .72f)) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongRow(
    song: Song,
    onClick: () -> Unit,
    contextKey: String = "",
    showArt: Boolean = true,
    number: Int? = null,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    listStyle: Boolean = false,
) {
    val app = LocalApp.current
    val isCurrent = Snap.currentId == song.id
    if (listStyle) Box(Modifier.fillMaxWidth()) {
        SongRowInner(song, onClick, contextKey, showArt, number, subtitle, trailing, true)
        androidx.compose.material3.HorizontalDivider(Modifier.align(Alignment.BottomStart).padding(start = if (showArt) 78.dp else 16.dp, end = 12.dp), color = Color.White.copy(alpha = .08f))
    } else SongRowInner(song, onClick, contextKey, showArt, number, subtitle, trailing, false)
}

@Composable
private fun SongRowInner(
    song: Song, onClick: () -> Unit, contextKey: String, showArt: Boolean, number: Int?, subtitle: String?,
    trailing: (@Composable () -> Unit)?, listStyle: Boolean,
) {
    val app = LocalApp.current
    val isCurrent = Snap.currentId == song.id
    Row(
        Modifier.fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = { app.menu = MenuReq(song, contextKey) })
            .padding(start = 16.dp, top = if (listStyle) 9.dp else 6.dp, bottom = if (listStyle) 9.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (number != null) {
            Box(Modifier.width(28.dp), contentAlignment = Alignment.CenterStart) {
                if (isCurrent) Equalizer(playing = Snap.playing)
                else Text("$number", color = C.Sub, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (showArt) { Art(song, size = if (listStyle) 52.dp else 50.dp, shape = if (listStyle) RoundedCornerShape(8.dp) else RoundedCornerShape(4.dp)); Spacer(Modifier.width(12.dp)) }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isCurrent && number == null) { Equalizer(playing = Snap.playing); Spacer(Modifier.width(6.dp)) }
                Text(
                    song.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (isCurrent) C.Accent else C.Text, style = MaterialTheme.typography.bodyLarge,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (Snap.likes.containsKey(song.id)) { LikedBadge(size = 13.dp); Spacer(Modifier.width(5.dp)) }
                Text(
                    subtitle ?: song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = C.Sub, style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        if (listStyle && song.durationMs > 0) Text(formatDuration(song.durationMs), color = C.Sub, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp))
        if (trailing != null) trailing()
        else IconButton(onClick = { app.menu = MenuReq(song, contextKey) }) {
            Icon(Icons.Rounded.MoreVert, "Más opciones", tint = C.Sub)
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (action != null) Text(action, color = C.Sub, style = MaterialTheme.typography.labelLarge, modifier = Modifier.clickable(onClick = onAction))
    }
}

@Composable
fun Pill(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.clip(RoundedCornerShape(50)).background(if (selected) C.Accent else C.CardHi)
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
    ) { Text(text, color = C.Text, fontSize = 14.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium) }
}

/** Tarjeta vertical (álbum, playlist, artista) para filas horizontales. */
@Composable
fun CollCard(coll: Coll, onClick: () -> Unit, width: Dp = 140.dp) {
    val round = coll.kind == CollKind.ARTIST
    Column(Modifier.width(width).clip(RoundedCornerShape(6.dp)).clickable(onClick = onClick)) {
        CollArt(coll, width)
        Spacer(Modifier.height(8.dp))
        Text(
            coll.title, maxLines = if (round) 1 else 2, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
            modifier = if (round) Modifier.align(Alignment.CenterHorizontally) else Modifier,
        )
        Text(
            if (round) "Artista" else coll.subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = C.Sub, style = MaterialTheme.typography.bodySmall,
            modifier = if (round) Modifier.align(Alignment.CenterHorizontally) else Modifier,
        )
    }
}

@Composable
fun BoxScope.CenterMessage(title: String, body: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(body, color = C.Sub, style = MaterialTheme.typography.bodyMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(20.dp))
            AccentButton(action, onAction)
        }
    }
}

@Composable
fun AccentButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, white: Boolean = false) {
    Box(
        modifier.clip(RoundedCornerShape(50)).background(if (white) Color.White else C.Accent)
            .clickable(onClick = onClick).padding(horizontal = 28.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (white) Color.Black else Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp) }
}

/** Botones «Reproducir» (naranja) y «Aleatorio» (gris), lado a lado como en el diseño de SONAR. */
@Composable
fun PlayShufflePills(onPlay: () -> Unit, onShuffle: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(50)).background(C.Accent).clickable(onClick = onPlay),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(6.dp))
            Text("Reproducir", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        Row(
            Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(50)).background(C.CardHi).clickable(onClick = onShuffle),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Shuffle, null, tint = C.Text, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text("Aleatorio", color = C.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        }
    }
}

@Composable
fun OutlineButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.clip(RoundedCornerShape(50)).border(1.dp, Color(0xFF7C7C7C), RoundedCornerShape(50))
            .clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = C.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
}

@Composable
fun MarqueeText(text: String, style: androidx.compose.ui.text.TextStyle, color: Color = C.Text, modifier: Modifier = Modifier) {
    Text(text, style = style, color = color, maxLines = 1, modifier = modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 2000))
}

fun normalizeSearch(s: String): String =
    java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

/** Foto del artista (descargada) o, si no hay, la portada de su álbum en círculo. */
@Composable
fun ArtistArt(name: String, fallback: Song?, size: Dp, modifier: Modifier = Modifier, shape: Shape = artShape(size)) {
    val ctx = LocalContext.current
    val ver by mx.atvsonar.app.data.ArtistPhotos.version.collectAsState()
    var bmp by remember(name, ver) { mutableStateOf(mx.atvsonar.app.data.ArtistPhotos.cached(name)) }
    LaunchedEffect(name, ver) {
        if (bmp == null) bmp = withContext(artDispatcher) { mx.atvsonar.app.data.ArtistPhotos.bitmap(ctx, name) }
        if (bmp == null) mx.atvsonar.app.data.ArtistPhotos.ensure(ctx, name)
    }
    val b = bmp
    if (b != null) {
        Image(b.asImageBitmap(), name, contentScale = ContentScale.Crop, modifier = modifier.size(size).clip(shape))
    } else if (fallback != null) {
        Art(fallback, modifier, size, shape)
    } else {
        Box(modifier.size(size).clip(shape).background(C.CardHi), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Person, null, tint = Color.White, modifier = Modifier.size(size * 0.38f))
        }
    }
}


/** Cuadro con esquinas redondeadas para portadas y fotos (artistas incluidos), proporcional al tamaño. */
fun artShape(size: Dp) = RoundedCornerShape((size.value * 0.08f).coerceIn(4f, 18f).dp)

data class HeaderAction(val icon: ImageVector, val label: String, val onClick: () -> Unit)

/** Encabezado de lista abierta (playlist, mix, álbum…): portada a un lado, datos, botones y fila de íconos. */
@Composable
fun ListHeader(
    title: String,
    meta: String,
    status: String?,
    statusDone: Boolean,
    actions: List<HeaderAction>,
    onPlay: (() -> Unit)?,
    onShuffle: (() -> Unit)?,
    extraLine: (@Composable () -> Unit)? = null,
    underTopBar: Boolean = true,
    cover: @Composable (Dp) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().drawBehind {
            drawCircle(
                Brush.radialGradient(listOf(C.Accent.copy(alpha = .5f), Color.Transparent), center = Offset(0f, 0f), radius = size.width * .8f),
                size.width * .8f, Offset(0f, 0f),
            )
        }.then(if (underTopBar) Modifier.statusBarsPadding().padding(top = 56.dp) else Modifier.padding(top = 8.dp)),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.shadow(14.dp, RoundedCornerShape(14.dp))) { cover(150.dp) }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title, fontWeight = FontWeight.ExtraBold, maxLines = 3, overflow = TextOverflow.Ellipsis,
                    fontSize = if (title.length > 24) 22.sp else 28.sp, lineHeight = if (title.length > 24) 26.sp else 32.sp,
                )
                Spacer(Modifier.height(6.dp))
                extraLine?.invoke()
                Text(meta, color = C.Sub, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (status != null) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (statusDone) Box(Modifier.size(24.dp).clip(CircleShape).background(C.Accent), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(16.dp))
                        } else Icon(Icons.Rounded.DownloadDone, null, tint = C.Sub, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(status, fontSize = 14.sp, color = if (statusDone) C.Text else C.Sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        if (onPlay != null && onShuffle != null) PlayShufflePills(onPlay, onShuffle)
        if (actions.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            actions.forEach { a ->
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(onClick = a.onClick).padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(a.icon, a.label, tint = C.Text, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.height(4.dp))
                    Text(a.label, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}
