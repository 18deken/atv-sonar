package mx.atvsonar.app.ui

import androidx.compose.material.icons.rounded.Share

import androidx.compose.material.icons.rounded.Edit

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mx.atvsonar.app.data.CollKind
import mx.atvsonar.app.data.Collections
import mx.atvsonar.app.data.FolderRules
import mx.atvsonar.app.data.Keys
import mx.atvsonar.app.data.Library
import mx.atvsonar.app.data.Store
import mx.atvsonar.app.data.formatLongDuration
import mx.atvsonar.app.playback.PlayerConn

@Composable
fun CollectionScreen(key: String) {
    val app = LocalApp.current
    val lib by Library.state.collectAsState()
    val store by Store.data.collectAsState()
    val ui by PlayerConn.ui.collectAsState()
    val coll = remember(key, lib, store) { Collections.resolve(key, lib, store) }
    val bottom = LocalBottomPad.current
    val listState = rememberLazyListState()
    var menu by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    var showAll by rememberSaveable { mutableStateOf(false) }

    if (coll == null) {
        Box(Modifier.fillMaxSize().statusBarsPadding()) {
            IconButton(onClick = { app.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Atrás") }
            CenterMessage("No disponible", "Esta colección ya no existe o sus canciones están ocultas por tus carpetas.")
        }
        return
    }
    val ctxC = androidx.compose.ui.platform.LocalContext.current
    val coverVer by mx.atvsonar.app.data.Covers.version.collectAsState()
    val customColor by androidx.compose.runtime.produceState<Color?>(null, key, coverVer) {
        value = if (mx.atvsonar.app.data.Covers.supports(key)) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { mx.atvsonar.app.data.Covers.color(ctxC, key) }?.let { Color(it) } else null
    }
    val color = customColor ?: rememberArtColor(coll.artSongs.firstOrNull())
    val headerColor = when {
        customColor != null -> customColor!!
        coll.kind == CollKind.LIKED -> Color(0xFFB34700)
        coll.artSongs.isEmpty() -> Color(0xFF3A3A3A)
        else -> color
    }
    val label = coll.title
    val isThis = ui.contextKey == key
    val songs = coll.songs
    val playlistId = if (key.startsWith("playlist:")) key.removePrefix("playlist:") else null
    val collapsed by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 700 } }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottom + 24.dp)) {
            item {
                val ctxShare = androidx.compose.ui.platform.LocalContext.current
                val kindLabel = when (coll.kind) {
                    CollKind.ALBUM -> "Álbum"; CollKind.ARTIST -> "Artista"; CollKind.FOLDER -> "Carpeta"; CollKind.GENRE -> "Género"; else -> "Playlist"
                }
                val year = if (coll.kind == CollKind.ALBUM) coll.subtitle.substringAfter(" · ", "").takeIf { it.isNotEmpty() } else null
                val meta = listOfNotNull(kindLabel, year, "${songs.size} ${if (songs.size == 1) "canción" else "canciones"}").joinToString(" • ")
                val actions = buildList {
                    if (playlistId != null) add(HeaderAction(Icons.Rounded.AddCircleOutline, "Agregar") { app.go(Route.AddSongs(playlistId)) })
                    else if (songs.isNotEmpty()) add(HeaderAction(Icons.Rounded.AddCircleOutline, "Agregar") { app.addToPlaylist = songs })
                    if (playlistId != null) add(HeaderAction(Icons.Rounded.Edit, "Editar") { rename = true })
                    else if (mx.atvsonar.app.data.Covers.supports(key)) add(HeaderAction(Icons.Rounded.Edit, "Portada") { app.coverFor = key })
                    if (songs.isNotEmpty()) add(HeaderAction(Icons.AutoMirrored.Rounded.QueueMusic, "A la fila") { PlayerConn.addToQueue(songs); app.say("Se agregó a la fila") })
                    if (songs.isNotEmpty()) add(HeaderAction(Icons.Rounded.Share, "Compartir") { shareList(ctxShare, coll.title, songs) })
                }
                ListHeader(
                    title = coll.title, meta = meta,
                    status = if (songs.isNotEmpty()) "Guardada en tu biblioteca" else null, statusDone = true,
                    actions = actions,
                    onPlay = if (songs.isEmpty()) null else ({ if (isThis && ui.count > 0) PlayerConn.toggle() else PlayerConn.play(songs, 0, key, label) }),
                    onShuffle = if (songs.isEmpty()) null else ({ PlayerConn.play(songs, -1, key, label, shuffle = true) }),
                    extraLine = if (coll.kind == CollKind.ALBUM) ({
                        val artist = lib.albumById[key.removePrefix("album:").toLongOrNull()]?.artist ?: ""
                        Text(artist, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.clickable {
                            lib.artist(mx.atvsonar.app.data.splitArtists(artist).first())?.let { app.go(Route.Coll(Keys.artist(it.name))) }
                        })
                    }) else null,
                ) { size ->
                    CollArt(coll, size, Modifier.clickable(enabled = mx.atvsonar.app.data.Covers.supports(key)) { app.coverFor = key }, corner = 14.dp, square = true)
                }
            }
            if (songs.isEmpty()) item {
                Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        when (coll.kind) { CollKind.LIKED -> "Las canciones que marques con ✓ aparecerán aquí."; CollKind.PLAYLIST -> "Empecemos a armar tu playlist"; else -> "No hay canciones." },
                        style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
                    )
                    if (playlistId != null) { Spacer(Modifier.height(16.dp)); AccentButton("Agregar canciones", { app.go(Route.AddSongs(playlistId)) }, white = true) }
                }
            }
            if (coll.kind == CollKind.ARTIST) {
                val artist = lib.artist(key.removePrefix("artist:"))
                item { SectionTitle("Populares") }
                val top = if (showAll) songs else songs.take(5)
                itemsIndexed(top, key = { _, s -> "p${s.id}" }) { i, s ->
                    SongRow(s, onClick = { PlayerConn.play(songs, i, key, label) }, contextKey = key, number = i + 1, subtitle = s.album)
                }
                if (songs.size > 5) item {
                    Text(if (showAll) "Mostrar menos" else "Ver todas (${songs.size})", color = C.Sub, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp).clickable { showAll = !showAll })
                }
                if (artist != null && artist.albums.isNotEmpty()) {
                    item { SectionTitle("Discografía") }
                    item { CardRow(artist.albums.mapNotNull { Collections.resolve(Keys.album(it.id), lib, store) }) }
                }
            } else {
                itemsIndexed(songs, key = { i, s -> "$i-${s.id}" }) { i, s ->
                    SongRow(
                        s, onClick = { PlayerConn.play(songs, i, key, label) }, contextKey = key,
                        showArt = coll.kind != CollKind.ALBUM,
                        number = if (coll.kind == CollKind.ALBUM) i + 1 else null,
                        subtitle = if (coll.kind == CollKind.ALBUM) s.artist else null,
                        listStyle = true,
                    )
                }
                if (coll.kind == CollKind.FOLDER) {
                    val path = key.removePrefix("folder:")
                    item {
                        Text(
                            FolderRules.pretty(path), color = C.Dim, fontSize = 12.sp,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            }
        }

        // barra superior (aparece el título al desplazarse, como en Spotify)
        Row(
            Modifier.fillMaxWidth().background(if (collapsed) C.Bg else Color.Transparent).statusBarsPadding()
                .height(56.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { app.back() }) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Atrás")
            }
            if (collapsed) Text(coll.title, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            else Spacer(Modifier.weight(1f))
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Más") }
                DropdownMenu(menu, { menu = false }, containerColor = C.Sheet) {
                    if (songs.isNotEmpty()) DropdownMenuItem({ Text("Reproducir a continuación") }, { menu = false; PlayerConn.playNext(songs); app.say("Sonará a continuación") })
                    if (playlistId != null) {
                        DropdownMenuItem({ Text("Cambiar nombre") }, { menu = false; rename = true })
                        DropdownMenuItem({ Text("Cambiar portada") }, { menu = false; app.coverFor = key })
                        DropdownMenuItem({ Text("Eliminar playlist", color = C.Red) }, { menu = false; delete = true })
                    }
                    if (songs.isNotEmpty()) DropdownMenuItem({ Text("Etiquetar con ${mx.atvsonar.app.data.Online.source().name}") }, { menu = false; app.go(Route.AutoTag(key)) })
                    if (coll.kind == CollKind.FOLDER) {
                        DropdownMenuItem({ Text("Excluir esta carpeta") }, { menu = false; app.confirmExclude = key.removePrefix("folder:") })
                    }
                    if (coll.kind == CollKind.LIKED) DropdownMenuItem({ Text("Cambiar portada") }, { menu = false; app.coverFor = key })
                    if (coll.kind == CollKind.ARTIST) DropdownMenuItem({ Text("Cambiar foto del artista") }, { menu = false; app.artistPhotoFor = coll.title })
                    if (coll.kind == CollKind.ARTIST) DropdownMenuItem({ Text("Buscar su perfil en línea") }, { menu = false; app.pickArtistFor = coll.title })
                    if (coll.kind == CollKind.ARTIST && mx.atvsonar.app.data.Store.artistLink(coll.title) != null)
                        DropdownMenuItem({ Text("Restablecer perfil en línea") }, { menu = false; mx.atvsonar.app.data.Store.unlinkArtist(coll.title); app.say("Se buscará su perfil automáticamente") })
                    if (songs.isNotEmpty()) DropdownMenuItem({ Text("Eliminar canciones…", color = C.Red) }, { menu = false; app.go(Route.SelectDelete(key)) })
                    if (store.contexts.containsKey(key)) DropdownMenuItem({ Text("Quitar de recientes") }, { menu = false; Store.removeContext(key) })
                }
            }
        }
    }

    if (rename && playlistId != null) {
        val ctxRename = androidx.compose.ui.platform.LocalContext.current
        var name by remember { mutableStateOf(coll.title) }
        AlertDialog(
            onDismissRequest = { rename = false },
            title = { Text("Cambiar nombre") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = { TextButton({ Store.renamePlaylist(playlistId, name); rename = false
                mx.atvsonar.app.data.Covers.renderLater(ctxRename, "playlist:$playlistId") }) { Text("Guardar", color = C.Accent) } },
            dismissButton = { TextButton({ rename = false }) { Text("Cancelar", color = C.Sub) } },
            containerColor = C.Sheet,
        )
    }
    if (delete && playlistId != null) {
        AlertDialog(
            onDismissRequest = { delete = false },
            title = { Text("¿Eliminar «${coll.title}»?") },
            text = { Text("Las canciones no se borran del teléfono, solo la playlist.") },
            confirmButton = { TextButton({ delete = false; app.back(); mx.atvsonar.app.data.Covers.remove(ctxC, key); Store.deletePlaylist(playlistId) }) { Text("Eliminar", color = C.Red) } },
            dismissButton = { TextButton({ delete = false }) { Text("Cancelar", color = C.Sub) } },
            containerColor = C.Sheet,
        )
    }
}

@Composable
fun PlayCircle(playing: Boolean, size: androidx.compose.ui.unit.Dp = 56.dp, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.size(size).clip(CircleShape).background(if (enabled) C.Accent else C.CardHi).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pausar" else "Reproducir", tint = Color.Black, modifier = Modifier.size(size * .55f))
    }
}

/** Buscar canciones para agregarlas a una playlist. */
@Composable
fun AddSongsScreen(playlistId: String) {
    val app = LocalApp.current
    val lib by Library.state.collectAsState()
    val store by Store.data.collectAsState()
    val playlist = store.playlists.firstOrNull { it.id == playlistId }
    var q by rememberSaveable { mutableStateOf("") }
    val nq = normalizeSearch(q.trim())
    val bottom = LocalBottomPad.current
    val list = remember(nq, lib) {
        if (nq.isEmpty()) lib.songs.sortedByDescending { it.dateAdded }.take(300)
        else lib.songs.filter { normalizeSearch("${it.title} ${it.artist} ${it.album}").contains(nq) }.take(300)
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { app.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Atrás") }
            Text("Agregar a «${playlist?.name ?: ""}»", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().height(44.dp).clip(CircleShape).background(C.CardHi).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Search, null, tint = C.Sub)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f)) {
                if (q.isEmpty()) Text("Buscar canciones", color = C.Sub)
                BasicTextField(q, { q = it }, singleLine = true, textStyle = TextStyle(color = C.Text, fontSize = 16.sp), cursorBrush = SolidColor(C.Accent), modifier = Modifier.fillMaxWidth())
            }
        }
        if (nq.isEmpty()) Text("Agregadas recientemente", color = C.Sub, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        LazyColumn(contentPadding = PaddingValues(bottom = bottom + 16.dp)) {
            itemsIndexed(list, key = { _, s -> s.id }) { _, s ->
                val added = playlist?.songIds?.contains(s.id) == true
                SongRow(s, onClick = {
                    if (added) Store.removeFromPlaylist(playlistId, s.id) else Store.addToPlaylist(playlistId, listOf(s.id))
                }, trailing = {
                    IconButton(onClick = { if (added) Store.removeFromPlaylist(playlistId, s.id) else Store.addToPlaylist(playlistId, listOf(s.id)) }) {
                        Icon(if (added) Icons.Rounded.CheckCircle else Icons.Rounded.Add, if (added) "Quitar" else "Agregar", tint = if (added) C.Accent else C.Sub)
                    }
                })
            }
        }
    }
}

/** Elegir varias canciones de una colección para borrarlas del teléfono. */
@Composable
fun SelectDeleteScreen(key: String) {
    val app = LocalApp.current
    val lib by Library.state.collectAsState()
    val store by Store.data.collectAsState()
    val coll = remember(key, lib, store) { Collections.resolve(key, lib, store) }
    val songs = coll?.songs.orEmpty()
    val selected = remember { androidx.compose.runtime.mutableStateListOf<Long>() }
    val bottom = LocalBottomPad.current
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { app.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Atrás") }
            Column(Modifier.weight(1f)) {
                Text(if (selected.isEmpty()) "Elige qué eliminar" else "${selected.size} seleccionadas", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(coll?.title.orEmpty(), color = C.Sub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            TextButton(onClick = { if (selected.size == songs.size) selected.clear() else { selected.clear(); selected.addAll(songs.map { it.id }) } }) {
                Text(if (selected.size == songs.size && songs.isNotEmpty()) "Ninguna" else "Todas", color = C.Accent)
            }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 8.dp)) {
            itemsIndexed(songs, key = { _, s -> s.id }) { _, s ->
                val on = s.id in selected
                val toggle = { if (on) selected.remove(s.id) else selected.add(s.id); Unit }
                SongRow(s, onClick = toggle, subtitle = s.artist + " · " + s.folder.substringAfterLast('/'), trailing = {
                    androidx.compose.material3.Checkbox(on, { toggle() }, colors = androidx.compose.material3.CheckboxDefaults.colors(checkedColor = C.Red, checkmarkColor = Color.White))
                })
            }
        }
        Box(Modifier.fillMaxWidth().background(C.Black).padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = bottom + 8.dp)) {
            Box(
                Modifier.fillMaxWidth().clip(CircleShape).background(if (selected.isEmpty()) C.CardHi else C.Red)
                    .clickable(enabled = selected.isNotEmpty()) { app.confirmDelete = songs.filter { it.id in selected } }.padding(vertical = 13.dp),
                contentAlignment = Alignment.Center,
            ) { Text(if (selected.isEmpty()) "Selecciona canciones" else "Eliminar ${selected.size} del teléfono", fontWeight = FontWeight.Bold, color = Color.White) }
        }
    }
}


/** Comparte el nombre de la lista y sus canciones como texto. */
fun shareList(ctx: android.content.Context, title: String, songs: List<mx.atvsonar.app.data.Song>) {
    val text = buildString {
        append(title).append("\n\n")
        songs.take(50).forEachIndexed { i, s -> append(i + 1).append(". ").append(s.title).append(" — ").append(s.artist).append('\n') }
        if (songs.size > 50) append("… y ${songs.size - 50} más\n")
        append("\nCompartido desde SONAR")
    }
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text)
    runCatching { ctx.startActivity(android.content.Intent.createChooser(send, "Compartir").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
