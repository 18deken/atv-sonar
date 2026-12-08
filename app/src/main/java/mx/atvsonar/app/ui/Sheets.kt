package mx.atvsonar.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import mx.atvsonar.app.data.Collections
import mx.atvsonar.app.data.FolderRules
import mx.atvsonar.app.data.Keys
import mx.atvsonar.app.data.Library
import mx.atvsonar.app.data.Store
import mx.atvsonar.app.data.formatDuration
import mx.atvsonar.app.playback.PlayerConn

@Composable
private fun SheetItem(icon: ImageVector, text: String, tint: Color = C.Sub, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(18.dp))
        Text(text, fontSize = 16.sp)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongMenuSheet(req: MenuReq) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val lib by Library.state.collectAsState()
    val store by Store.data.collectAsState()
    val s = req.song
    val liked = store.likes.containsKey(s.id)
    var pickArtist by remember { mutableStateOf(false) }
    val close = { app.menu = null }
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = C.Sheet) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Art(s, size = 52.dp)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(s.title, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${s.artist} • ${formatDuration(s.durationMs)}", color = C.Sub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            HorizontalDivider(Modifier.padding(top = 16.dp, bottom = 4.dp), color = Color.White.copy(alpha = .1f))
            if (s.id < 0) { OnlineMenuItems(s, close); return@Column }
            if (pickArtist) {
                s.artists.forEach { a ->
                    SheetItem(Icons.Rounded.Person, a) { close(); lib.artist(a)?.let { app.go(Route.Coll(Keys.artist(it.name))) } }
                }
                return@Column
            }
            SheetItem(if (liked) Icons.Rounded.CheckCircle else Icons.Rounded.AddCircleOutline, if (liked) "Quitar de Tus me gusta" else "Agregar a Tus me gusta", if (liked) C.Accent else C.Sub) {
                close(); app.toggleLike(s)
            }
            SheetItem(Icons.AutoMirrored.Rounded.PlaylistAdd, "Agregar a playlist") { close(); app.addToPlaylist = listOf(s) }
            if (req.contextKey.startsWith("playlist:")) {
                SheetItem(Icons.Rounded.RemoveCircleOutline, "Quitar de esta playlist") { Store.removeFromPlaylist(req.contextKey.removePrefix("playlist:"), s.id); close() }
            }
            SheetItem(Icons.AutoMirrored.Rounded.PlaylistPlay, "Reproducir a continuación") { PlayerConn.playNext(listOf(s)); close(); app.say("Sonará a continuación") }
            SheetItem(Icons.AutoMirrored.Rounded.QueueMusic, "Agregar a la fila") { PlayerConn.addToQueue(listOf(s)); close(); app.say("Se agregó a la fila") }
            if (lib.albumById.containsKey(s.albumId)) SheetItem(Icons.Rounded.Album, "Ir al álbum") { close(); app.go(Route.Coll(Keys.album(s.albumId))) }
            SheetItem(Icons.Rounded.Person, if (s.artists.size > 1) "Ir a los artistas" else "Ir al artista") {
                if (s.artists.size > 1) pickArtist = true
                else { close(); lib.artist(s.artists.first())?.let { app.go(Route.Coll(Keys.artist(it.name))) } }
            }
            if (lib.folderByPath.containsKey(s.folder)) SheetItem(Icons.Rounded.Folder, "Ir a la carpeta") { close(); app.go(Route.Coll(Keys.folder(s.folder))) }
            SheetItem(Icons.Rounded.Edit, "Editar etiquetas") { close(); app.go(Route.TagEdit(s.id)) }
            SheetItem(Icons.Rounded.Share, "Compartir") { close(); share(ctx, s) }
            if (s.folder.isNotEmpty()) SheetItem(Icons.Rounded.Block, "Excluir su carpeta de la biblioteca") { close(); app.confirmExclude = s.folder }
            SheetItem(Icons.Rounded.Delete, "Eliminar del teléfono", C.Red) { close(); app.confirmDelete = listOf(s) }
            Text(
                FolderRules.pretty(s.path), color = C.Dim, fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            )
        }
    }
}

/** Menú de una canción online: lo mismo que una local, menos lo que solo aplica a archivos. */
@Composable
private fun OnlineMenuItems(s: mx.atvsonar.app.data.Song, close: () -> Unit) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val (dz, vid) = onlineInfo(s)
    val local = dz?.let { mx.atvsonar.app.online.LocalMatch.find(it) }
    if (local == null) SheetItem(Icons.Rounded.AddCircleOutline, "Agregar a Tus me gusta (descargar)") {
        close(); mx.atvsonar.app.online.OnlineDownloadScope.launch { downloadOnline(ctx, app, dz, vid, s.title) }
    } else SheetItem(Icons.Rounded.CheckCircle, "Ya está en Tus me gusta", C.Accent) { close() }
    SheetItem(Icons.AutoMirrored.Rounded.PlaylistAdd, "Agregar a playlist") { close(); app.addToPlaylist = listOf(local ?: s) }
    if (dz != null) {
        SheetItem(Icons.AutoMirrored.Rounded.PlaylistPlay, "Reproducir a continuación") { PlayerConn.addOnlineToQueue(listOf(dz), next = true); close(); app.say("Sonará a continuación") }
        SheetItem(Icons.AutoMirrored.Rounded.QueueMusic, "Agregar a la fila") { PlayerConn.addOnlineToQueue(listOf(dz)); close(); app.say("Se agregó a la fila") }
        if (dz.albumId > 0) SheetItem(Icons.Rounded.Album, "Ir al álbum") { close(); app.go(Route.OnlineAlbum(dz.albumId, dz.album)) }
        if (dz.artistId > 0) SheetItem(Icons.Rounded.Person, "Ir al artista") { close(); app.go(Route.OnlineArtist(dz.artistId, dz.artist)) }
    }
    SheetItem(Icons.Rounded.Share, "Compartir") { close(); shareOnline(ctx, s.title, s.artist) }
    Text("Canción en línea · descárgala para editar sus etiquetas", color = C.Dim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistSheet(songs: List<mx.atvsonar.app.data.Song>) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    // canciones online: se descargan y entran a la playlist al terminar
    fun addOnline(playlistId: String?) = songs.filter { it.id < 0 }.forEach { s ->
        val (dz, vid) = onlineInfo(s)
        mx.atvsonar.app.online.OnlineDownloadScope.launch { downloadOnline(ctx, app, dz, vid, s.title, playlistId) }
    }
    val store by Store.data.collectAsState()
    val lib by Library.state.collectAsState()
    val close = { app.addToPlaylist = null }
    ModalBottomSheet(onDismissRequest = close, containerColor = C.Sheet) {
        Column(Modifier.navigationBarsPadding()) {
            Text("Agregar a playlist", fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp), textAlign = TextAlign.Center)
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                AccentButton("Nueva playlist", { close(); app.createPlaylist = songs }, white = true)
            }
            Spacer(Modifier.height(12.dp))
            LazyColumn(Modifier.heightIn(max = 460.dp)) {
                item {
                    val liked = songs.all { store.likes.containsKey(it.id) }
                    Collections.resolve(Keys.LIKED, lib, store)?.let { c ->
                        ResultRow(c, "Tus me gusta • ${Collections.count(store.likes.size)}", trailing = { if (liked) LikedBadge(Modifier.padding(end = 4.dp), 22.dp) }) {
                            songs.filter { it.id >= 0 && !store.likes.containsKey(it.id) }.forEach { Store.like(it.id) }
                            addOnline(null)
                            close(); app.say("Se agregó a Tus me gusta")
                        }
                    }
                }
                items(store.playlists.sortedByDescending { store.contexts[Keys.playlist(it.id)] ?: it.created }, key = { it.id }) { p ->
                    val c = Collections.resolve(Keys.playlist(p.id), lib, store) ?: return@items
                    val has = songs.all { it.id in p.songIds }
                    ResultRow(c, Collections.count(p.songIds.size), trailing = { if (has) LikedBadge(Modifier.padding(end = 4.dp), 22.dp) }) {
                        Store.addToPlaylist(p.id, songs.filter { it.id >= 0 }.map { it.id }); addOnline(p.id); close()
                        if (songs.all { it.id >= 0 }) app.say("Se agregó a «${p.name}»")
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
fun CreatePlaylistDialog(songs: List<mx.atvsonar.app.data.Song>) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    var name by remember { mutableStateOf("Mi playlist n.º ${Store.d.playlists.size + 1}") }
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
    AlertDialog(
        onDismissRequest = { app.createPlaylist = null },
        containerColor = C.Sheet,
        title = { Text("Dale un nombre a tu playlist", fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                name, { name = it }, singleLine = true, modifier = Modifier.focusRequester(fr),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = C.Accent, cursorColor = C.Accent),
            )
        },
        confirmButton = {
            TextButton({
                val id = Store.createPlaylist(name, songs.filter { it.id >= 0 }.map { it.id })
                app.createPlaylist = null
                // las online se descargan y entran al terminar
                songs.filter { it.id < 0 }.forEach { s2 ->
                    val (dz, vid) = onlineInfo(s2)
                    mx.atvsonar.app.online.OnlineDownloadScope.launch { downloadOnline(ctx, app, dz, vid, s2.title, id) }
                }
                if (songs.isEmpty()) app.go(Route.Coll(Keys.playlist(id))) else app.say("Playlist creada")
            }) { Text("Crear", color = C.Accent, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton({ app.createPlaylist = null }) { Text("Cancelar", color = C.Sub) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateSheet() {
    val app = LocalApp.current
    val lib by Library.state.collectAsState()
    val close = { app.createSheet = false }
    ModalBottomSheet(onDismissRequest = close, containerColor = C.Sheet) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
            CreateItem(Icons.Rounded.MusicNote, "Playlist", "Crea una playlist con tus canciones") { close(); app.createPlaylist = emptyList() }
            CreateItem(Icons.Rounded.Shuffle, "Mezcla de todo", "Todas tus canciones en orden aleatorio") {
                close(); PlayerConn.play(lib.songs, -1, Keys.ALL, "Todas tus canciones", shuffle = true); app.playerOpen = true
            }
            CreateItem(Icons.Rounded.Folder, "Carpetas de música", "Elige qué carpetas se escanean y cuáles se excluyen") { close(); app.go(Route.Folders) }
            CreateItem(Icons.Rounded.Bedtime, "Temporizador", "Pausa la música después de un tiempo") { close(); app.sleepOpen = true }
        }
    }
}

@Composable
private fun CreateItem(icon: ImageVector, title: String, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(56.dp).clip(CircleShape).background(C.CardHi), contentAlignment = Alignment.Center) { Icon(icon, null, tint = C.Text, modifier = Modifier.size(28.dp)) }
        Spacer(Modifier.width(16.dp))
        Column {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text(sub, color = C.Sub, fontSize = 14.sp)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepSheet() {
    val app = LocalApp.current
    val ui by PlayerConn.ui.collectAsState()
    val close = { app.sleepOpen = false }
    ModalBottomSheet(onDismissRequest = close, containerColor = C.Sheet) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
            Text("Temporizador", fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp), textAlign = TextAlign.Center)
            listOf(5, 10, 15, 30, 45, 60).forEach { m ->
                Text("$m minutos", fontSize = 16.sp, modifier = Modifier.fillMaxWidth().clickable { PlayerConn.sleepIn(m); close(); app.say("La música se pausará en $m min") }.padding(horizontal = 24.dp, vertical = 14.dp))
            }
            Text("Al terminar la canción", fontSize = 16.sp, modifier = Modifier.fillMaxWidth().clickable { PlayerConn.sleepEndOfSong(); close() }.padding(horizontal = 24.dp, vertical = 14.dp))
            if (ui.sleepAt > 0 || ui.sleepEndOfSong) {
                Text("Apagar temporizador", color = C.Accent, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.fillMaxWidth().clickable { PlayerConn.cancelSleep(); close() }.padding(horizontal = 24.dp, vertical = 14.dp))
            }
        }
    }
}

@Composable
fun ConfirmExcludeDialog(path: String) {
    val app = LocalApp.current
    val lib by Library.state.collectAsState()
    val n = lib.tree.totals[path] ?: 0
    AlertDialog(
        onDismissRequest = { app.confirmExclude = null },
        containerColor = C.Sheet,
        title = { Text("¿Excluir esta carpeta?") },
        text = {
            Column {
                Text(FolderRules.pretty(path), fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Text("Se ocultarán $n ${if (n == 1) "canción" else "canciones"} (incluidas sus subcarpetas). No se borra nada del teléfono; puedes volver a incluirla en Ajustes › Carpetas de música.", color = C.Sub)
            }
        },
        confirmButton = { TextButton({ Store.addExclude(path); app.confirmExclude = null; app.say("Carpeta excluida") }) { Text("Excluir", color = C.Accent, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton({ app.confirmExclude = null }) { Text("Cancelar", color = C.Sub) } },
    )
}

@Composable
fun ConfirmDeleteDialog(songs: List<mx.atvsonar.app.data.Song>, unlike: Boolean = false) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val access = rememberWriteAccess()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val one = songs.size == 1
    AlertDialog(
        onDismissRequest = { if (!busy) { app.confirmDelete = null; app.confirmUnlike = null } },
        containerColor = C.Sheet,
        title = { Text(if (unlike) "¿Quitar «${songs[0].title}» de Tus me gusta?" else if (one) "¿Eliminar «${songs[0].title}»?" else "¿Eliminar ${songs.size} canciones?") },
        text = {
            Column {
                if (unlike) Text(
                    "Tus me gusta son tus canciones descargadas. Quitarla borra el archivo del teléfono" +
                        (if (android.os.Build.VERSION.SDK_INT >= 30) " (Android puede pedirte confirmarlo)" else "") +
                        ". La podrás seguir escuchando en línea.",
                    color = C.Sub,
                ) else Text(
                    "Se borra${if (one) "" else "n"} el archivo${if (one) "" else "s"} del teléfono" +
                        (if (android.os.Build.VERSION.SDK_INT >= 30) "; Android te pedirá confirmarlo." else ".") +
                        " También se quita${if (one) "" else "n"} de tus playlists y de Tus me gusta. No se puede deshacer.",
                    color = C.Sub,
                )
                if (one) { Spacer(Modifier.height(8.dp)); Text(FolderRules.pretty(songs[0].path), color = C.Dim, fontSize = 12.sp) }
                if (busy) { Spacer(Modifier.height(12.dp)); Text("Eliminando…", color = C.Text) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    val r = mx.atvsonar.app.data.Deleter.delete(ctx, access, songs)
                    busy = false
                    app.confirmDelete = null; app.confirmUnlike = null
                    app.say(when (r) {
                        mx.atvsonar.app.data.Deleter.Result.Cancelled -> if (unlike) "Se quedó en Tus me gusta" else "No se eliminó nada"
                        is mx.atvsonar.app.data.Deleter.Result.Done -> if (unlike) (if (r.deleted > 0) "Se quitó de Tus me gusta y se borró el archivo" else "No se pudo borrar el archivo") else when {
                            r.failed == 0 -> if (r.deleted == 1) "Canción eliminada" else "${r.deleted} canciones eliminadas"
                            r.deleted == 0 -> "No se pudo eliminar"
                            else -> "Eliminadas ${r.deleted}; fallaron ${r.failed}"
                        }
                    })
                    if (r is mx.atvsonar.app.data.Deleter.Result.Done && r.deleted > 0 && app.route is Route.SelectDelete) app.back()
                }
            }) { Text(if (unlike) "Quitar y borrar" else "Eliminar", color = C.Red, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = { app.confirmDelete = null; app.confirmUnlike = null }) { Text("Cancelar", color = C.Sub) } },
    )
}
