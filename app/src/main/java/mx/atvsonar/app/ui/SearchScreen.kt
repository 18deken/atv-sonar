package mx.atvsonar.app.ui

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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mx.atvsonar.app.data.Coll
import mx.atvsonar.app.data.CollKind
import mx.atvsonar.app.data.Collections
import mx.atvsonar.app.data.Keys
import mx.atvsonar.app.data.Library
import mx.atvsonar.app.data.Song
import mx.atvsonar.app.data.Store
import mx.atvsonar.app.playback.PlayerConn

private data class Tile(val title: String, val color: Color, val art: Song?, val picture: String? = null, val colors: List<Color>? = null, val onClick: () -> Unit)

@Composable
fun SearchScreen() {
    val app = LocalApp.current
    val lib by Library.state.collectAsState()
    val store by Store.data.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    var kind by rememberSaveable { mutableStateOf(0) }
    val focus = LocalFocusManager.current
    val fr = remember { FocusRequester() }
    val bottom = LocalBottomPad.current
    val active = focused || query.isNotEmpty()

    val index = remember(lib) { lib.songs.map { it to normalizeSearch("${it.title} ${it.artist} ${it.album}") } }
    val q = normalizeSearch(query.trim())
    val words = q.split(' ').filter { it.isNotEmpty() }
    val songs = remember(q, index) { if (words.isEmpty()) emptyList() else index.filter { (_, t) -> words.all { t.contains(it) } }.map { it.first }
        .sortedByDescending { normalizeSearch(it.title).startsWith(q) }.take(80) }
    val artists = remember(q, lib) { if (q.isEmpty()) emptyList() else lib.artists.filter { normalizeSearch(it.name).contains(q) }.take(20) }
    val albums = remember(q, lib) { if (q.isEmpty()) emptyList() else lib.albums.filter { words.all { w -> normalizeSearch(it.title + " " + it.artist).contains(w) } }.take(20) }
    val playlists = remember(q, store.playlists) { if (q.isEmpty()) emptyList() else store.playlists.filter { normalizeSearch(it.name).contains(q) } }
    val folders = remember(q, lib) { if (q.isEmpty()) emptyList() else lib.folders.filter { normalizeSearch(it.name).contains(q) }.take(20) }

    fun open(key: String) { Store.addRecentSearch(key); focus.clearFocus(); app.go(Route.Coll(key)) }

    // resultados online (Deezer), con una pequeña espera mientras se escribe
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var online by remember { mutableStateOf<mx.atvsonar.app.online.DzSearch?>(null) }
    var onlineLoading by remember { mutableStateOf(false) }
    var onlineError by remember { mutableStateOf<String?>(null) }
    val raw = query.trim()
    val connected by mx.atvsonar.app.data.Net.online.collectAsState()
    androidx.compose.runtime.LaunchedEffect(raw, connected) {
        online = null; onlineError = null
        if (raw.length < 2 || !connected) return@LaunchedEffect
        kotlinx.coroutines.delay(350)
        onlineLoading = true
        try { online = mx.atvsonar.app.online.DeezerCatalog.search(raw) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { onlineError = e.message ?: "Sin conexión" }
        finally { onlineLoading = false }
    }

    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(C.AccentDark.copy(alpha = .22f), Color.Transparent), endY = 500f)).statusBarsPadding()) {
        if (!active) {
            Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Explorar", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
            }
        }
        Row(Modifier.padding(horizontal = if (active) 8.dp else 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (active) IconButton(onClick = { query = ""; focus.clearFocus() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Atrás") }
            Row(
                Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(50)).background(C.CardHi)
                    .clickable { fr.requestFocus() }.padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!active) { Icon(Icons.Rounded.Search, null, tint = C.Sub, modifier = Modifier.size(24.dp)); Spacer(Modifier.width(10.dp)) }
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text("Artistas, canciones o álbumes", color = C.Sub, fontSize = 16.sp)
                    BasicTextField(
                        query, { query = it }, singleLine = true,
                        textStyle = TextStyle(color = C.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                        cursorBrush = SolidColor(C.Accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(fr).onFocusChanged { focused = it.isFocused },
                    )
                }
                if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Borrar", tint = C.Text) }
            }
        }

        if (!connected) OfflineBanner()
        when {
            !active -> ExploreGrid(bottom)
            q.isEmpty() -> RecentSearches(bottom) { open(it) }
            else -> {
                val tabs = listOf("Todo", "Canciones", "Artistas", "Álbumes", "Playlists", "Carpetas") + (if (connected) listOf("Videos") else emptyList())
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    tabs.forEachIndexed { i, t -> Pill(t, kind == i, { kind = i }) }
                }
                if (kind == 6 && connected) { VideoCatalogContent(query, bottom); return@Column }
                val localTotal = songs.size + artists.size + albums.size + playlists.size + folders.size
                val o = online
                val onlineTotal = o?.let { it.tracks.size + it.artists.size + it.albums.size } ?: 0
                if (localTotal == 0 && onlineTotal == 0 && !onlineLoading) {
                    Box(Modifier.fillMaxSize()) {
                        if (connected) CenterMessage(
                            "No encontramos «${query.trim()}»",
                            onlineError?.let { "Sin conexión para buscar en línea. $it" } ?: "Revisa la ortografía o prueba en Videos.",
                            "Buscar en videos",
                        ) { kind = 6 }
                        else CenterMessage("No encontramos «${query.trim()}» en tu música", "Sin conexión: solo se busca en tu biblioteca.")
                    }
                    return@Column
                }
                val onlineKind = if (!connected) -1 else when (kind) { 0 -> 0; 1 -> 1; 2 -> 2; 3 -> 3; else -> -1 }
                LazyColumn(contentPadding = PaddingValues(bottom = bottom + 16.dp)) {
                    // ---- en tu biblioteca
                    val showLocal = localTotal > 0 && (kind != 0 || true)
                    if (showLocal && kind == 0) item { SectionTitle("En tu biblioteca") }
                    if (kind == 0 || kind == 2) items(if (kind == 0) artists.take(2) else artists, key = { "a" + it.name }) { a ->
                        ResultRow(Collections.resolve(Keys.artist(a.name), lib, store)!!, "Artista") { open(Keys.artist(a.name)) }
                    }
                    if (kind == 0 || kind == 1) items(if (kind == 0) songs.take(5) else songs, key = { "s${it.id}" }) { s ->
                        SongRow(s, onClick = {
                            Store.addRecentSearch("song:${s.id}"); focus.clearFocus()
                            PlayerConn.play(listOf(s), 0, "", "Búsqueda")
                        }, subtitle = "Canción • ${s.artist}")
                    }
                    if (kind == 0 || kind == 3) items(if (kind == 0) albums.take(3) else albums, key = { "al${it.id}" }) { a ->
                        ResultRow(Collections.resolve(Keys.album(a.id), lib, store)!!, "Álbum • ${a.artist}") { open(Keys.album(a.id)) }
                    }
                    if (kind == 0 || kind == 4) items(if (kind == 0) playlists.take(3) else playlists, key = { "p" + it.id }) { p ->
                        Collections.resolve(Keys.playlist(p.id), lib, store)?.let { c -> ResultRow(c, "Playlist") { open(c.key) } }
                    }
                    if (kind == 0 || kind == 5) items(if (kind == 0) folders.take(2) else folders, key = { "f" + it.path }) { f ->
                        ResultRow(Collections.resolve(Keys.folder(f.path), lib, store)!!, "Carpeta • ${Collections.count(f.songs.size)}") { open(Keys.folder(f.path)) }
                    }
                    // ---- en línea
                    if (onlineKind >= 0) {
                        item(key = "o-head") {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                SectionTitle("En línea", Modifier.weight(1f))
                                if (onlineLoading) androidx.compose.material3.CircularProgressIndicator(Modifier.padding(end = 16.dp).size(18.dp), color = C.Accent, strokeWidth = 2.dp)
                            }
                        }
                        if (o != null) onlineSearchItems(o, onlineKind, app, scope)
                        else if (onlineError != null) item { Text("Sin conexión para buscar en línea.", color = C.Sub, modifier = Modifier.padding(16.dp)) }
                        if (kind == 0) item(key = "o-video") {
                            Text("¿No está? Buscar en videos", color = C.Accent, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.fillMaxWidth().clickable { kind = 6 }.padding(16.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ResultRow(c: Coll, subtitle: String, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        CollArt(c, 50.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(c.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, color = C.Sub, style = MaterialTheme.typography.bodySmall)
        }
        trailing?.invoke()
    }
}

@Composable
private fun RecentSearches(bottom: androidx.compose.ui.unit.Dp, open: (String) -> Unit) {
    val lib by Library.state.collectAsState()
    val store by Store.data.collectAsState()
    LazyColumn(contentPadding = PaddingValues(bottom = bottom + 16.dp)) {
        if (store.recentSearches.isEmpty()) {
            item {
                Column(Modifier.fillMaxWidth().padding(top = 80.dp, start = 32.dp, end = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Busca en tu música", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(6.dp))
                    Text("Canciones, artistas, álbumes, playlists y carpetas.", color = C.Sub)
                }
            }
            return@LazyColumn
        }
        item { Text("Recientes", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(16.dp)) }
        items(store.recentSearches, key = { it }) { key ->
            val x: @Composable () -> Unit = {
                IconButton(onClick = { Store.removeRecentSearch(key) }) { Icon(Icons.Rounded.Close, "Quitar", tint = C.Sub) }
            }
            if (key.startsWith("song:")) {
                lib.byId[key.removePrefix("song:").toLongOrNull()]?.let { s ->
                    SongRow(s, onClick = { PlayerConn.play(listOf(s), 0, "", "Búsqueda") }, subtitle = "Canción • ${s.artist}", trailing = x)
                }
            } else {
                Collections.resolve(key, lib, store)?.let { c ->
                    val sub = when (c.kind) {
                        CollKind.ARTIST -> "Artista"; CollKind.ALBUM -> "Álbum • ${c.subtitle.substringBefore(" · ")}"
                        CollKind.FOLDER -> "Carpeta"; CollKind.GENRE -> "Género"; else -> "Playlist"
                    }
                    ResultRow(c, sub, x) { open(key) }
                }
            }
        }
        item {
            Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                OutlineButton("Borrar búsquedas recientes", { Store.clearRecentSearches() })
            }
        }
    }
}

private data class Mood(val name: String, val query: String, val colors: List<Color>)

private val MOODS = listOf(
    Mood("Para entrenar", "Workout", listOf(Color(0xFFFF6A00), Color(0xFFB33A00))),
    Mood("Relajarse", "Chill", listOf(Color(0xFF2D6BFF), Color(0xFF1530A0))),
    Mood("Fiesta", "Party Hits", listOf(Color(0xFFE0245E), Color(0xFF7A0F35))),
    Mood("Concentración", "Focus", listOf(Color(0xFF00A884), Color(0xFF005C48))),
    Mood("Romántica", "Romántica", listOf(Color(0xFFFF4F8B), Color(0xFF8E1F4A))),
    Mood("Para dormir", "Sleep", listOf(Color(0xFF5B4BDB), Color(0xFF231A6B))),
    Mood("Feliz", "Happy Hits", listOf(Color(0xFFFFB300), Color(0xFFB36B00))),
    Mood("Nostalgia", "Throwback", listOf(Color(0xFF8E2DE2), Color(0xFF4A00A0))),
    Mood("Desamor", "Desamor", listOf(Color(0xFF546E7A), Color(0xFF263238))),
    Mood("De viaje", "Road Trip", listOf(Color(0xFF00B8D4), Color(0xFF006978))),
)

@Composable
private fun ExploreGrid(bottom: androidx.compose.ui.unit.Dp) {
    val app = LocalApp.current
    val lib by Library.state.collectAsState()
    val store by Store.data.collectAsState()
    var tab by rememberSaveable { mutableStateOf(0) }
    val tiles = remember(lib, store.playlists, store.likes.size) {
        fun first(list: List<Song>) = list.firstOrNull()
        buildList {
            add(Tile("Canciones", Color(0xFFDC148C), first(lib.songs.shuffled())) { app.go(Route.Coll(Keys.ALL)) })
            add(Tile("Tus me gusta", Color(0xFFB34700), lib.byId[store.likes.keys.firstOrNull() ?: -1]) { app.go(Route.Coll(Keys.LIKED)) })
            add(Tile("Agregadas recientemente", Color(0xFFE8115B), first(lib.songs.sortedByDescending { it.dateAdded })) { app.go(Route.Coll(Keys.RECENT_ADDED)) })
            add(Tile("Tus más escuchadas", Color(0xFFBA5D07), null) { app.go(Route.Coll(Keys.TOP)) })
            lib.genres.entries.sortedByDescending { it.value.size }.filter { it.value.size >= 2 }.take(14).forEach { (g, list) ->
                add(Tile(g, seedColor(g), list.random()) { app.go(Route.Coll(Keys.genre(g))) })
            }
        }
    }
    var genres by remember { mutableStateOf<List<mx.atvsonar.app.online.DzGenre>>(emptyList()) }
    var releases by remember { mutableStateOf<List<mx.atvsonar.app.online.DzAlbum>>(emptyList()) }
    val connected by mx.atvsonar.app.data.Net.online.collectAsState()
    androidx.compose.runtime.LaunchedEffect(connected) {
        if (!connected) return@LaunchedEffect
        if (genres.isEmpty()) genres = runCatching { mx.atvsonar.app.online.DeezerCatalog.genres() }.getOrDefault(emptyList())
        if (releases.isEmpty()) releases = runCatching { mx.atvsonar.app.online.DeezerCatalog.newReleases() }.getOrDefault(emptyList())
    }
    val genreTiles = if (!connected) emptyList() else buildList {
        add(Tile("Top México", Color(0xFF0D72EA), null) { app.go(Route.OnlineList("topmx", "Top México")) })
        add(Tile("Top Global", Color(0xFF477D95), null) { app.go(Route.OnlineList("topglobal", "Top Global")) })
        genres.forEach { g -> add(Tile(g.name, seedColor("g" + g.name), null, g.picture) { app.go(Route.OnlineList("genre:${g.id}|${g.name}", g.name)) }) }
    }
    val moodTiles = MOODS.map { m -> Tile(m.name, m.colors[0], null, null, m.colors) { app.go(Route.OnlineList("mood:${m.query}|${m.name}", m.name)) } }

    fun androidx.compose.foundation.lazy.LazyListScope.grid(list: List<Tile>, prefix: String) {
        val rows = list.chunked(2)
        items(rows.size, key = { "$prefix$it" }) { i ->
            Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                rows[i].forEach { t -> ExploreTile(t, Modifier.weight(1f)) }
                if (rows[i].size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }

    LazyColumn(contentPadding = PaddingValues(bottom = bottom + 16.dp)) {
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Todo", "Géneros", "Estados de ánimo").forEachIndexed { i, t -> Pill(t, tab == i, { tab = i }) }
            }
        }
        if (!connected && tab != 0) item {
            Text("Sin conexión: esta sección necesita internet.", color = C.Sub, modifier = Modifier.padding(16.dp))
        }
        when (tab) {
            0 -> {
                if (connected && releases.isNotEmpty()) {
                    item { SectionTitle("Novedades") }
                    item {
                        androidx.compose.foundation.lazy.LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(releases.take(20), key = { it.id }) { a -> AlbumCard(a, { app.go(Route.OnlineAlbum(a.id, a.title)) }) }
                        }
                    }
                }
                if (genreTiles.isNotEmpty()) {
                    item { SectionTitle("Géneros", action = "Ver todo") { tab = 1 } }
                    grid(genreTiles.take(6), "g")
                    item { SectionTitle("Estados de ánimo", action = "Ver todo") { tab = 2 } }
                    grid(moodTiles.take(4), "m")
                }
                item { SectionTitle("Tu biblioteca") }
                grid(tiles, "l")
            }
            1 -> grid(genreTiles, "g")
            2 -> if (connected) grid(moodTiles, "m")
        }
    }
}

@Composable
private fun ExploreTile(t: Tile, modifier: Modifier) {
    Box(
        modifier.height(100.dp).clip(RoundedCornerShape(12.dp))
            .background(Brush.linearGradient(t.colors ?: listOf(t.color, t.color.copy(red = t.color.red * .55f, green = t.color.green * .55f, blue = t.color.blue * .55f))))
            .clickable(onClick = t.onClick),
    ) {
        if (t.picture != null) RemoteImage(t.picture, 74.dp, Modifier.align(Alignment.BottomEnd).offset(x = 14.dp, y = 8.dp).rotate(22f), shape = RoundedCornerShape(6.dp), seed = t.title)
        Text(
            t.title, fontWeight = FontWeight.Bold, fontSize = 17.sp, lineHeight = 20.sp, maxLines = 2,
            modifier = Modifier.padding(12.dp).fillMaxWidth(0.7f),
        )
        if (t.art != null) {
            Art(t.art, Modifier.align(Alignment.BottomEnd).offset(x = 16.dp, y = 6.dp).rotate(25f), size = 66.dp)
        }
    }
}
