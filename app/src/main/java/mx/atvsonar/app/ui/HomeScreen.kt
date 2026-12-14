package mx.atvsonar.app.ui

import androidx.compose.ui.graphics.graphicsLayer

import androidx.compose.foundation.layout.BoxWithConstraints

import androidx.compose.material.icons.rounded.PlayArrow

import androidx.compose.foundation.shape.CircleShape

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mx.atvsonar.app.data.Coll
import mx.atvsonar.app.data.Collections
import mx.atvsonar.app.data.Keys
import mx.atvsonar.app.data.Library
import mx.atvsonar.app.data.Store
import mx.atvsonar.app.online.HomeFeedRepo
import mx.atvsonar.app.playback.PlayerConn
import java.util.Calendar

@Composable
fun HomeScreen() {
    val app = LocalApp.current
    val lib by Library.state.collectAsState()
    val store by Store.data.collectAsState()
    val ui by PlayerConn.ui.collectAsState()
    var filter by rememberSaveable { mutableStateOf(0) }
    val filters = listOf("Inicio", "Canciones", "Álbumes", "Artistas", "Carpetas")

    val quick = remember(lib, store) {
        val keys = LinkedHashSet<String>()
        store.contexts.entries.sortedByDescending { it.value }.forEach { keys += it.key }
        if (store.likes.isNotEmpty()) keys += Keys.LIKED
        keys += Keys.RECENT_ADDED
        lib.albums.sortedByDescending { it.dateAdded }.take(8).forEach { keys += Keys.album(it.id) }
        keys.mapNotNull { Collections.resolve(it, lib, store) }.filter { it.songs.isNotEmpty() }
    }
    val recentAlbums = remember(lib) { lib.albums.sortedByDescending { it.dateAdded }.take(15).map { Collections.resolve(Keys.album(it.id), lib, store)!! } }
    val topArtists = remember(lib, store.playCounts) {
        lib.artists.sortedByDescending { a -> a.songs.sumOf { store.playCounts[it.id] ?: 0 } * 1000 + a.songs.size }
            .take(15).mapNotNull { Collections.resolve(Keys.artist(it.name), lib, store) }
    }
    val topSongs = remember(lib, store.playCounts) {
        lib.songs.filter { (store.playCounts[it.id] ?: 0) > 0 }.sortedByDescending { store.playCounts[it.id] }.take(5)
    }
    val folders = remember(lib) { lib.folders.sortedByDescending { f -> f.songs.maxOf { it.dateAdded } }.take(15).map { Collections.resolve(Keys.folder(it.path), lib, store)!! } }
    val bottom = LocalBottomPad.current

    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val online by mx.atvsonar.app.data.Net.online.collectAsState()
    val feedAll by HomeFeedRepo.feed.collectAsState()
    // sin internet: solo lo local
    val feed = if (online) feedAll else mx.atvsonar.app.online.HomeFeed()
    val feedLoading by HomeFeedRepo.loading.collectAsState()
    val feedError by HomeFeedRepo.error.collectAsState()
    androidx.compose.runtime.LaunchedEffect(lib.loaded, online) {
        // se espera a la biblioteca para recomendar según lo que escuchas (sin bloquear si no carga)
        if (!lib.loaded) kotlinx.coroutines.delay(4000)
        HomeFeedRepo.load(ctx)
    }

    // escuchado recientemente: local y online juntos, lo más nuevo primero
    val recentAll = remember(lib, store.lastPlayedSong, store.onlineRecent) {
        val local = store.lastPlayedSong.entries.sortedByDescending { it.value }.take(20)
            .mapNotNull { (id, at) -> lib.byId[id]?.let { RecentItem(at, it, null) } }
        val onl = store.onlineRecent.take(20).map { RecentItem(it.at, null, it.track) }
        (local + onl).sortedByDescending { it.at }
            .distinctBy { it.song?.let { s -> "l" + s.id } ?: ("o" + it.track!!.id) }.take(16)
    }

    val recent = if (online) recentAll else recentAll.filter { it.song != null || mx.atvsonar.app.online.LocalMatch.find(it.track!!, lib) != null }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottom + 16.dp)) {
            item {
                Column(
                    Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(C.AccentDark.copy(alpha = .35f), Color.Transparent)))
                        .statusBarsPadding(),
                ) {
                    HomeHeader { HomeFeedRepo.load(ctx, force = true) }
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        filters.forEachIndexed { i, f -> Pill(f, filter == i, { filter = i }) }
                    }
                }
            }
            if (!online) item { OfflineBanner() }
            when (filter) {
                0 -> {
                    // tarjeta principal: tu mix del día
                    feed.mixes.firstOrNull()?.let { m ->
                        item(key = "hero") {
                            MixHero(m, onOpen = { app.go(Route.OnlineList(m.key, m.title)) },
                                onPlay = { PlayerConn.playOnline(m.tracks, -1, m.title, "ol:${m.key}", shuffle = true) })
                        }
                    }
                    if (lib.loaded && lib.songs.isEmpty()) item {
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(C.Card)
                                .clickable { app.go(Route.Folders) }.padding(14.dp),
                        ) {
                            Column {
                                Text("Tu biblioteca está vacía", fontWeight = FontWeight.Bold)
                                Text("Toca + en cualquier canción para descargarla, o elige las carpetas de tu música.", color = C.Sub, fontSize = 13.sp)
                            }
                        }
                    }
                    if (recent.isNotEmpty()) {
                        item { SectionTitle("Seguir escuchando") }
                        item {
                            CardStrip(recent, { it.song?.let { s -> "rl" + s.id } ?: ("ro" + it.track!!.id) }) { r ->
                                if (r.song != null) SongCard(r.song) { PlayerConn.play(listOf(r.song), 0, "", "Escuchado recientemente") }
                                else TrackCard(r.track!!, { app.playOnline(scope, listOf(r.track), 0, "Escuchado recientemente", "recent") })
                            }
                        }
                    }
                    if (online && feed.isEmpty && feedLoading) item {
                        Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.CircularProgressIndicator(Modifier.size(20.dp), color = C.Accent, strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text("Preparando tus recomendaciones…", color = C.Sub)
                        }
                    }
                    if (online && feed.isEmpty && !feedLoading && feedError != null) item {
                        Text("Sin conexión: no se pudieron cargar las recomendaciones. Toca para reintentar.", color = C.Sub, fontSize = 13.sp,
                            modifier = Modifier.fillMaxWidth().clickable { HomeFeedRepo.load(ctx, force = true) }.padding(16.dp))
                    }
                    if (feed.mixes.size > 1) {
                        item { SectionTitle("Mixes para ti") }
                        item {
                            val rest = feed.mixes.drop(1)
                            CardStrip(rest, { it.key }) { m -> MixColorCard(m, rest.indexOf(m), { app.go(Route.OnlineList(m.key, m.title)) }) }
                        }
                    }
                    if (quick.isNotEmpty()) {
                        item { SectionTitle("Tus accesos") }
                        item {
                            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                quick.take(8).chunked(2).forEach { row ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        row.forEach { c -> QuickTile(c, ui.contextKey == c.key && ui.isPlaying, Modifier.weight(1f)) { app.go(Route.Coll(c.key)) } }
                                        if (row.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                    feed.because?.let { b ->
                        item { SectionTitle(b.title, action = "Ver todo") { app.go(Route.OnlineList(b.key, b.title)) } }
                        item { CardStrip(b.tracks.take(15), { "b" + it.id }) { t -> TrackCard(t, { app.playOnline(scope, b.tracks, b.tracks.indexOf(t), b.title, "ol:${b.key}") }) } }
                    }
                    if (feed.fromYourArtists.isNotEmpty()) {
                        item { SectionTitle("Novedades de tus artistas") }
                        item { CardStrip(feed.fromYourArtists, { "n" + it.id }) { a -> AlbumCard(a, { app.go(Route.OnlineAlbum(a.id, a.title)) }) } }
                    }
                    if (lib.songs.isNotEmpty()) item { ShuffleAllCard(lib.songs.size) { PlayerConn.play(lib.songs, -1, Keys.ALL, "Todas tus canciones", shuffle = true) } }
                    feed.topMx?.let { l ->
                        item { SectionTitle(l.title, action = "Ver todo") { app.go(Route.OnlineList(l.key, l.title)) } }
                        item { CardStrip(l.tracks.take(20), { "mx" + it.id }) { t -> TrackCard(t, { app.playOnline(scope, l.tracks, l.tracks.indexOf(t), l.title, "ol:${l.key}") }) } }
                    }
                    if (recentAlbums.isNotEmpty()) {
                        item { SectionTitle("Agregadas recientemente", action = "Ver todo") { app.go(Route.Coll(Keys.RECENT_ADDED)) } }
                        item { CardRow(recentAlbums) }
                    }
                    if (feed.similar.isNotEmpty()) {
                        item { SectionTitle("Parecidos a ${feed.similarTo}") }
                        item { CardStrip(feed.similar, { "sa" + it.id }) { a -> ArtistCircle(a, { app.go(Route.OnlineArtist(a.id, a.name)) }) } }
                    }
                    if (topArtists.isNotEmpty()) {
                        item { SectionTitle("Tus artistas", action = "Ver todo") { app.openLibrary(LibFilter.ARTISTS) } }
                        item { CardRow(topArtists) }
                    }
                    if (topSongs.isNotEmpty()) {
                        item { SectionTitle("Tus más escuchadas", action = "Ver todo") { app.go(Route.Coll(Keys.TOP)) } }
                        items(topSongs, key = { "top${it.id}" }) { s ->
                            SongRow(s, onClick = { PlayerConn.play(topSongs, topSongs.indexOf(s), Keys.TOP, "Tus más escuchadas") }, contextKey = Keys.TOP)
                        }
                    }
                    feed.topGlobal?.let { l ->
                        item { SectionTitle(l.title, action = "Ver todo") { app.go(Route.OnlineList(l.key, l.title)) } }
                        item { CardStrip(l.tracks.take(20), { "gl" + it.id }) { t -> TrackCard(t, { app.playOnline(scope, l.tracks, l.tracks.indexOf(t), l.title, "ol:${l.key}") }) } }
                    }
                    if (feed.releases.isNotEmpty()) {
                        item { SectionTitle("Lanzamientos") }
                        item { CardStrip(feed.releases, { "rel" + it.id }) { a -> AlbumCard(a, { app.go(Route.OnlineAlbum(a.id, a.title)) }) } }
                    }
                    val back = quick.drop(8)
                    if (back.isNotEmpty()) {
                        item { SectionTitle("Volver a escuchar") }
                        item { CardRow(back) }
                    }
                    if (folders.isNotEmpty()) {
                        item { SectionTitle("Tus carpetas", action = "Ver todo") { app.openLibrary(LibFilter.FOLDERS) } }
                        item { CardRow(folders) }
                    }
                }
                1 -> {
                    item { ShuffleAllCard(lib.songs.size) { PlayerConn.play(lib.songs, -1, Keys.ALL, "Todas tus canciones", shuffle = true) } }
                    items(lib.songs, key = { "s${it.id}" }) { s ->
                        SongRow(s, onClick = { PlayerConn.play(lib.songs, lib.songs.indexOf(s), Keys.ALL, "Todas tus canciones") }, contextKey = Keys.ALL)
                    }
                }
                2 -> gridItems(lib.albums.map { Keys.album(it.id) })
                3 -> gridItems(lib.artists.map { Keys.artist(it.name) })
                4 -> gridItems(lib.folders.map { Keys.folder(it.path) })
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.gridItems(keys: List<String>) {
    val rows = keys.chunked(2)
    items(rows.size, key = { "g$it" }) { i ->
        val app = LocalApp.current
        val lib by Library.state.collectAsState()
        val store by Store.data.collectAsState()
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            rows[i].forEach { k ->
                val c = Collections.resolve(k, lib, store)
                Box(Modifier.weight(1f)) {
                    if (c != null) GridCard(c) { app.go(Route.Coll(k)) }
                }
            }
            if (rows[i].size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
fun GridCard(c: Coll, onClick: () -> Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        val w = maxWidth
        Column(Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onClick)) {
            CollArt(c, w)
            Spacer(Modifier.height(8.dp))
            Text(c.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            Text(if (c.kind == mx.atvsonar.app.data.CollKind.ARTIST) "Artista" else c.subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, color = C.Sub, style = MaterialTheme.typography.bodySmall)
        }
    }
}

private data class RecentItem(val at: Long, val song: mx.atvsonar.app.data.Song?, val track: mx.atvsonar.app.online.DzTrack?)

/** Tarjeta de canción local del mismo tamaño que las online. */
@Composable
private fun SongCard(s: mx.atvsonar.app.data.Song, onClick: () -> Unit) {
    Column(Modifier.width(140.dp).clip(RoundedCornerShape(6.dp)).clickable(onClick = onClick)) {
        Art(s, size = 140.dp)
        Spacer(Modifier.height(8.dp))
        Text(s.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
        Text(s.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, color = C.Sub, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun HomeHeader(onRefresh: () -> Unit) {
    val app = LocalApp.current
    val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val greet = when (h) { in 5..11 -> "Buenos días"; in 12..18 -> "Buenas tardes"; else -> "Buenas noches" }
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LogoWide(Modifier.weight(1f).padding(end = 8.dp), height = 22.dp)
            IconButton(onClick = onRefresh) { Icon(Icons.Rounded.Refresh, "Actualizar recomendaciones", tint = C.Text) }
            // en el diseño va el avatar: aquí, Ajustes en un círculo
            Box(Modifier.padding(end = 8.dp).size(36.dp).clip(CircleShape).background(C.CardHi).clickable { app.go(Route.Settings) }, contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Settings, "Ajustes", tint = C.Text, modifier = Modifier.size(20.dp))
            }
        }
        Text(greet, style = MaterialTheme.typography.titleMedium, color = C.Sub, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun QuickTile(c: Coll, playing: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.height(56.dp).clip(RoundedCornerShape(5.dp)).background(C.CardHi).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CollArt(c, 56.dp, corner = 0.dp, square = true)
        Text(
            c.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp), lineHeight = 16.sp,
        )
        if (playing) { Equalizer(); Spacer(Modifier.width(8.dp)) }
    }
}

@Composable
private fun ShuffleAllCard(n: Int, onClick: () -> Unit) {
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp))
            .background(Brush.horizontalGradient(listOf(C.AccentDark, Color(0xFF3D1A00)))).clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Mezcla de todo", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text("${Collections.count(n)} en orden aleatorio", color = Color.White.copy(alpha = .8f), fontSize = 13.sp)
        }
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(50)).background(Color.Black), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Shuffle, "Mezclar", tint = C.Accent)
        }
    }
}

@Composable
fun CardRow(colls: List<Coll>) {
    val app = LocalApp.current
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items(colls, key = { it.key }) { c -> CollCard(c, { app.go(Route.Coll(c.key)) }) }
    }
}

@Composable
fun OfflineBanner() {
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(C.Card).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(androidx.compose.material.icons.Icons.Rounded.CloudOff, null, tint = C.Sub, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text("Sin conexión · mostrando solo tu música", color = C.Sub, fontSize = 13.sp)
    }
}


/** «Tu mix del día»: tarjeta grande con la portada del mix y botón de play. */
@Composable
private fun MixHero(m: mx.atvsonar.app.online.OnlineList, onOpen: () -> Unit, onPlay: () -> Unit) {
    Box(
        Modifier.padding(horizontal = 16.dp, vertical = 10.dp).fillMaxWidth().height(168.dp).clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF7A2A00), Color(0xFF2A1240)))).clickable(onClick = onOpen),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            RemoteImage(m.cover, maxWidth, Modifier.align(Alignment.CenterEnd), shape = RoundedCornerShape(0.dp), seed = m.title)
        }
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = .85f), Color.Black.copy(alpha = .35f), Color.Transparent))))
        Column(Modifier.align(Alignment.BottomStart).padding(16.dp).fillMaxWidth(.7f)) {
            Text("Tu mix del día", fontWeight = FontWeight.ExtraBold, fontSize = 22.sp)
            Text("Basado en tu música y gustos · ${m.title}", color = Color.White.copy(alpha = .8f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(
            Modifier.align(Alignment.BottomEnd).padding(14.dp).size(50.dp).clip(CircleShape).background(Color.White).clickable(onClick = onPlay),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.PlayArrow, "Reproducir", tint = Color.Black, modifier = Modifier.size(30.dp)) }
    }
}

private val MIX_COLORS = listOf(
    listOf(Color(0xFFFF6A00), Color(0xFFB33A00)),
    listOf(Color(0xFF8E2DE2), Color(0xFF4A00A0)),
    listOf(Color(0xFF2D6BFF), Color(0xFF1530A0)),
    listOf(Color(0xFFE0245E), Color(0xFF7A0F35)),
    listOf(Color(0xFF00A884), Color(0xFF005C48)),
)

/** «Mixes para ti»: tarjetas de color con play arriba y el nombre abajo. */
@Composable
private fun MixColorCard(m: mx.atvsonar.app.online.OnlineList, index: Int, onClick: () -> Unit) {
    val colors = MIX_COLORS[index.mod(MIX_COLORS.size)]
    Column(Modifier.width(128.dp).clickable(onClick = onClick)) {
        Box(Modifier.size(128.dp).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(colors))) {
            RemoteImage(m.cover, 128.dp, Modifier.graphicsLayer { alpha = .22f }, shape = RoundedCornerShape(12.dp), seed = m.title)
            Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.align(Alignment.TopStart).padding(8.dp).size(26.dp))
            Text(m.title, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomStart).padding(10.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(m.subtitle, color = C.Sub, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
