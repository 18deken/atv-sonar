package mx.atvsonar.app.ui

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mx.atvsonar.app.data.Coll
import mx.atvsonar.app.data.CollKind
import mx.atvsonar.app.data.Collections
import mx.atvsonar.app.data.FolderRules
import mx.atvsonar.app.data.Keys
import mx.atvsonar.app.data.Library
import mx.atvsonar.app.data.Store
import mx.atvsonar.app.playback.PlayerConn

private data class LibItem(val coll: Coll, val sub: String, val recent: Long, val added: Long, val pinned: Boolean = false)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen() {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val lib by Library.state.collectAsState()
    val store by Store.data.collectAsState()
    val ui by PlayerConn.ui.collectAsState()
    var sort by rememberSaveable { mutableStateOf(0) } // 0 recientes, 1 alfabético, 2 agregado
    var grid by rememberSaveable { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var filterText by rememberSaveable { mutableStateOf("") }
    val filter = app.libFilter
    val bottom = LocalBottomPad.current

    val items = remember(lib, store, filter) {
        fun item(key: String, sub: String, added: Long, pinned: Boolean = false) =
            Collections.resolve(key, lib, store)?.let { LibItem(it, sub, store.contexts[key] ?: 0, added, pinned) }
        val out = ArrayList<LibItem>()
        if (filter == null || filter == LibFilter.PLAYLISTS) {
            item(Keys.LIKED, "Playlist • ${Collections.count(store.likes.size)}", Long.MAX_VALUE, pinned = true)?.let { out += it }
            store.playlists.forEach { p -> item(Keys.playlist(p.id), "Playlist • ${Collections.count(p.songIds.size)}", p.created / 1000)?.let { out += it } }
        }
        if (filter == null || filter == LibFilter.ALBUMS) lib.albums.forEach { a -> item(Keys.album(a.id), "Álbum • ${a.artist}", a.dateAdded)?.let { out += it } }
        if (filter == null || filter == LibFilter.ARTISTS) lib.artists.forEach { a -> item(Keys.artist(a.name), "Artista", a.songs.maxOf { it.dateAdded })?.let { out += it } }
        if (filter == null || filter == LibFilter.FOLDERS) lib.folders.forEach { f ->
            item(Keys.folder(f.path), "Carpeta • ${FolderRules.pretty(f.path.substringBeforeLast('/'))}", f.songs.maxOf { it.dateAdded })?.let { out += it }
        }
        out
    }
    val nq = normalizeSearch(filterText.trim())
    val shown = remember(items, sort, nq) {
        val f = if (nq.isEmpty()) items else items.filter { normalizeSearch(it.coll.title).contains(nq) }
        val (pinned, rest) = f.partition { it.pinned }
        pinned + when (sort) {
            0 -> rest.sortedWith(compareByDescending<LibItem> { it.recent }.thenByDescending { it.added })
            1 -> rest.sortedBy { normalizeSearch(it.coll.title) }
            else -> rest.sortedByDescending { it.added }
        }
    }
    val songs = remember(lib, nq) { if (nq.isEmpty()) lib.songs else lib.songs.filter { normalizeSearch(it.title + " " + it.artist).contains(nq) } }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (searching) {
                Row(Modifier.weight(1f).height(42.dp).clip(CircleShape).padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Search, null, tint = C.Sub)
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f)) {
                        if (filterText.isEmpty()) Text("Buscar en Tu biblioteca", color = C.Sub)
                        BasicTextField(filterText, { filterText = it }, singleLine = true, textStyle = TextStyle(color = C.Text, fontSize = 16.sp), cursorBrush = SolidColor(C.Accent), modifier = Modifier.fillMaxWidth())
                    }
                }
                IconButton(onClick = { searching = false; filterText = "" }) { Icon(Icons.Rounded.Close, "Cerrar") }
            } else {
                Text("Tu biblioteca", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = { searching = true }) { Icon(Icons.Rounded.Search, "Buscar", modifier = Modifier.size(28.dp)) }
                IconButton(onClick = { app.createPlaylist = emptyList() }) { Icon(Icons.Rounded.Add, "Crear playlist", modifier = Modifier.size(30.dp)) }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (filter != null) {
                Box(Modifier.size(36.dp).clip(CircleShape).clickable { app.libFilter = null }, contentAlignment = Alignment.Center) {
                    Box(Modifier.size(34.dp).clip(CircleShape).padding(0.dp), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Close, "Quitar filtro", tint = C.Text) }
                }
                Pill(filter.label, true, { app.libFilter = null })
            } else LibFilter.entries.forEach { f -> Pill(f.label, false, { app.libFilter = f }) }
        }
        if (filter != LibFilter.SONGS) {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box {
                    Row(Modifier.clip(CircleShape).clickable { sortMenu = true }.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.AutoMirrored.Rounded.Sort, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(listOf("Recientes", "Alfabético", "Agregado recientemente")[sort], fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    }
                    DropdownMenu(sortMenu, { sortMenu = false }) {
                        listOf("Recientes", "Alfabético", "Agregado recientemente").forEachIndexed { i, s ->
                            DropdownMenuItem(text = { Text(s, color = if (i == sort) C.Accent else C.Text) }, onClick = { sort = i; sortMenu = false })
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { grid = !grid }) {
                    Icon(if (grid) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView, if (grid) "Ver como lista" else "Ver como cuadrícula", modifier = Modifier.size(20.dp))
                }
            }
        }

        PullToRefreshBox(lib.scanning, onRefresh = { Library.rescan(ctx) }, modifier = Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottom + 16.dp)) {
                if (filter == LibFilter.SONGS) {
                    item {
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(Collections.count(songs.size), color = C.Sub, modifier = Modifier.weight(1f))
                            OutlineButton("Mezclar", { PlayerConn.play(songs, -1, Keys.ALL, "Todas tus canciones", shuffle = true) })
                        }
                    }
                    items(songs, key = { it.id }) { s -> SongRow(s, onClick = { PlayerConn.play(songs, songs.indexOf(s), Keys.ALL, "Todas tus canciones") }, contextKey = Keys.ALL) }
                } else if (grid) {
                    val rows = shown.chunked(3)
                    items(rows.size) { i ->
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            rows[i].forEach { it2 -> Box(Modifier.weight(1f)) { GridCard(it2.coll) { app.go(Route.Coll(it2.coll.key)) } } }
                            repeat(3 - rows[i].size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                } else {
                    items(shown, key = { it.coll.key }) { it2 ->
                        LibRow(it2, ui.contextKey == it2.coll.key) { app.go(Route.Coll(it2.coll.key)) }
                    }
                }
                if (shown.isEmpty() && filter != LibFilter.SONGS) item {
                    Text(
                        if (filter == LibFilter.PLAYLISTS) "Crea tu primera playlist con el botón +." else "Nada por aquí todavía.",
                        color = C.Sub, modifier = Modifier.padding(24.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun LibRow(it: LibItem, playing: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        CollArt(it.coll, 64.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(it.coll.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge, color = if (playing) C.Accent else C.Text)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (it.pinned) { Icon(Icons.Rounded.PushPin, null, tint = C.Accent, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(4.dp)) }
                Text(it.sub, maxLines = 1, overflow = TextOverflow.Ellipsis, color = C.Sub, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (playing) Equalizer()
        if (it.coll.kind == CollKind.FOLDER) Spacer(Modifier.width(4.dp))
    }
}
