package mx.atvsonar.app.ui

import androidx.compose.material.icons.rounded.ImageSearch
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mx.atvsonar.app.data.ArtistCandidate
import mx.atvsonar.app.data.ArtistPhotos
import mx.atvsonar.app.data.Http
import mx.atvsonar.app.data.LyricLine
import mx.atvsonar.app.data.Lyrics
import mx.atvsonar.app.data.LyricsRepo
import mx.atvsonar.app.data.Lrc
import mx.atvsonar.app.data.Song
import mx.atvsonar.app.data.TagEdit
import mx.atvsonar.app.data.TagWriter
import mx.atvsonar.app.data.formatDuration
import mx.atvsonar.app.playback.PlayerConn

data class LyricsLoad(val loading: Boolean, val lyrics: Lyrics?)

@Composable
fun rememberLyrics(song: Song?): LyricsLoad {
    val ctx = LocalContext.current
    val ver by LyricsRepo.version.collectAsState()
    val st by produceState(LyricsLoad(true, null), song?.id, ver) {
        value = value.copy(loading = true)
        value = LyricsLoad(false, song?.let { LyricsRepo.get(ctx, it) })
    }
    return st
}

/** Índice de la línea que suena (la última cuyo tiempo ya pasó). */
fun currentLine(lines: List<LyricLine>, posMs: Long): Int {
    var idx = -1
    for (i in lines.indices) { if (lines[i].timeMs <= posMs + 150) idx = i else break }
    return idx
}

// ---------------- tarjeta en el reproductor ----------------

@Composable
fun LyricsCard() {
    val app = LocalApp.current
    val ui by PlayerConn.ui.collectAsState()
    val song = ui.current ?: return
    val load = rememberLyrics(song)
    val pos = rememberPosition()
    val l = load.lyrics
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(C.AccentDark.copy(alpha = .55f)).clickable { app.lyricsOpen = true }.padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Letra", fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
            if (l != null) Text(l.label.substringBefore(" · ") + if (l.synced) " · sincronizada" else "", color = Color.White.copy(alpha = .7f), fontSize = 12.sp)
        }
        Spacer(Modifier.height(12.dp))
        when {
            load.loading -> Text("Buscando letra…", color = Color.White.copy(alpha = .7f))
            l == null -> Text("No encontramos la letra. Toca para elegir otra fuente o escribirla.", color = Color.White.copy(alpha = .8f))
            l.synced -> {
                val idx = currentLine(l.lines, pos)
                val from = (idx - 1).coerceAtLeast(0)
                l.lines.drop(from).take(3).forEachIndexed { i, line ->
                    val cur = from + i == idx
                    Text(
                        line.text.ifBlank { "♪" }, fontSize = 18.sp, fontWeight = FontWeight.Bold, lineHeight = 24.sp,
                        color = if (cur) Color.White else Color.White.copy(alpha = .45f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            else -> Text(l.preview, fontSize = 17.sp, fontWeight = FontWeight.Bold, lineHeight = 23.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ---------------- pantalla completa ----------------

@Composable
fun LyricsScreen() {
    val app = LocalApp.current
    val ui by PlayerConn.ui.collectAsState()
    val song = ui.current
    if (song == null) { LaunchedEffect(Unit) { app.lyricsOpen = false }; return }
    val load = rememberLyrics(song)
    val l = load.lyrics
    val pos = rememberPosition()
    val color = rememberArtColor(song)
    val list = rememberLazyListState()
    val idx = if (l != null && l.synced) currentLine(l.lines, pos) else -1
    var userScrollAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(list.isScrollInProgress) { if (list.isScrollInProgress) userScrollAt = System.currentTimeMillis() }
    LaunchedEffect(idx) {
        if (idx >= 0 && System.currentTimeMillis() - userScrollAt > 3000) list.animateScrollToItem((idx - 2).coerceAtLeast(0))
    }

    Column(
        Modifier.fillMaxSize().background(C.Bg)
            .background(Brush.verticalGradient(listOf(color.darken(.25f), color.darken(.65f))))
            .statusBarsPadding().navigationBarsPadding(),
    ) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { app.lyricsOpen = false }) { Icon(Icons.Rounded.KeyboardArrowDown, "Cerrar", modifier = Modifier.size(32.dp)) }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(song.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(song.artist, color = Color.White.copy(alpha = .75f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = { app.lyricsEditor = true }) { Icon(Icons.Rounded.Edit, "Editar letra") }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(if (l == null) "Fuente: ninguna" else "Fuente: " + l.label.substringBefore(" · ") + if (l.synced) " · sincronizada" else "", Icons.Rounded.Tune) { app.lyricsSources = true }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                load.loading -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Color.White); Spacer(Modifier.height(12.dp)); Text("Buscando letra…")
                }
                l == null -> Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No encontramos la letra", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    Spacer(Modifier.height(16.dp))
                    AccentButton("Elegir otra fuente", { app.lyricsSources = true }, white = true)
                    Spacer(Modifier.height(10.dp))
                    OutlineButton("Escribirla o importar .lrc", { app.lyricsEditor = true })
                }
                else -> LazyColumn(state = list, contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 200.dp)) {
                    itemsIndexed(l.lines) { i, line ->
                        val past = l.synced && i < idx
                        val cur = i == idx
                        val c by animateColorAsState(
                            when { !l.synced -> Color.White; cur -> Color.White; past -> Color.White.copy(alpha = .6f); else -> Color.White.copy(alpha = .35f) },
                            label = "c",
                        )
                        Text(
                            line.text.ifBlank { if (l.synced) "♪" else "" }, color = c,
                            fontSize = if (l.synced) 26.sp else 20.sp, lineHeight = if (l.synced) 32.sp else 28.sp, fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.fillMaxWidth()
                                .then(if (l.synced && line.timeMs >= 0) Modifier.clickable { PlayerConn.seek(line.timeMs); userScrollAt = 0 } else Modifier)
                                .padding(vertical = if (l.synced) 8.dp else 2.dp),
                        )
                    }
                }
            }
        }
        // controles mínimos
        Column(Modifier.background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .4f)))).padding(horizontal = 24.dp, vertical = 8.dp)) {
            SeekBar(
                fraction = if (ui.durationMs > 0) (pos.toFloat() / ui.durationMs).coerceIn(0f, 1f) else 0f,
                onSeek = { PlayerConn.seek((it * ui.durationMs).toLong()) }, onSeekEnd = {},
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(formatDuration(pos), fontSize = 12.sp, color = Color.White.copy(alpha = .7f))
                Spacer(Modifier.weight(1f))
                Box(Modifier.size(56.dp).clip(CircleShape).background(Color.White).clickable { PlayerConn.toggle() }, contentAlignment = Alignment.Center) {
                    Icon(if (ui.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(32.dp))
                }
                Spacer(Modifier.weight(1f))
                Text(formatDuration(ui.durationMs), fontSize = 12.sp, color = Color.White.copy(alpha = .7f))
            }
        }
    }
}

@Composable
private fun Chip(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = .3f)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

// ---------------- elegir la fuente ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsSourceSheet() {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val ui by PlayerConn.ui.collectAsState()
    val song = ui.current ?: run { LaunchedEffect(Unit) { app.lyricsSources = false }; return }
    val current = rememberLyrics(song).lyrics
    val options by produceState<List<Lyrics>?>(null, song.id) { value = LyricsRepo.candidates(ctx, song) }
    val scope = rememberCoroutineScope()
    val close = { app.lyricsSources = false }
    val importLrc = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() } }.getOrNull() }
            if (text.isNullOrBlank()) app.say("No se pudo leer el archivo") else { LyricsRepo.saveCustom(ctx, song, text); app.say("Letra importada"); close() }
        }
    }
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = C.Sheet) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 16.dp)) {
            Text("Fuente de la letra", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text("${song.title} — ${song.artist}", color = C.Sub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.heightIn(max = 520.dp)) {
                if (options == null) item {
                    Row(Modifier.padding(vertical = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), color = C.Accent, strokeWidth = 2.dp); Spacer(Modifier.width(12.dp)); Text("Buscando en LRCLIB y en el archivo…", color = C.Sub)
                    }
                }
                items(options.orEmpty()) { o ->
                    val chosen = current != null && current.raw == o.raw
                    Row(Modifier.fillMaxWidth().clickable { LyricsRepo.choose(ctx, song, o); close() }.padding(vertical = 10.dp), verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f)) {
                            Text(o.label, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = if (chosen) C.Accent else C.Text)
                            Text(o.preview, color = C.Sub, fontSize = 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                        if (chosen) Icon(Icons.Rounded.Check, null, tint = C.Accent)
                    }
                    HorizontalDivider(color = Color.White.copy(alpha = .06f))
                }
                if (options != null && options!!.isEmpty()) item { Text("No hay letras disponibles para esta canción.", color = C.Sub, modifier = Modifier.padding(vertical = 12.dp)) }
                item {
                    Column(Modifier.padding(vertical = 8.dp)) {
                        TextButton({ close(); app.lyricsEditor = true }) { Text("Escribir o editar la letra", color = C.Accent) }
                        TextButton({ runCatching { importLrc.launch("*/*") } }) { Text("Importar archivo .lrc", color = C.Accent) }
                        TextButton({ LyricsRepo.choose(ctx, song, null); close() }) { Text("Sin letra para esta canción", color = C.Sub) }
                    }
                }
            }
        }
    }
}

// ---------------- editor ----------------

@Composable
fun LyricsEditor() {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val ui by PlayerConn.ui.collectAsState()
    val song = ui.current ?: run { LaunchedEffect(Unit) { app.lyricsEditor = false }; return }
    val load = rememberLyrics(song)
    var text by remember(song.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(load.loading, song.id) { if (!load.loading && text == null) text = load.lyrics?.raw.orEmpty() }
    var syncing by remember { mutableStateOf(false) }
    var saveDialog by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val access = rememberWriteAccess()
    val synced = Lrc.isSynced(text.orEmpty())
    val importLrc = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() } }.getOrNull() }
                ?.let { text = it.replace("\r\n", "\n") } ?: app.say("No se pudo leer el archivo")
        }
    }

    Column(Modifier.fillMaxSize().background(C.Bg).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { if (syncing) syncing = false else app.lyricsEditor = false }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Atrás") }
            Column(Modifier.weight(1f)) {
                Text(if (syncing) "Sincronizar a mano" else "Editar letra", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(song.title, color = C.Sub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!syncing) {
                if (saving) CircularProgressIndicator(Modifier.size(22.dp).padding(end = 8.dp), color = C.Accent, strokeWidth = 2.dp)
                else TextButton({ saveDialog = true }, enabled = text != null) { Text("Guardar", color = C.Accent, fontWeight = FontWeight.Bold, fontSize = 16.sp) }
            }
        }
        if (text == null) { Box(Modifier.fillMaxSize()) { CircularProgressIndicator(Modifier.align(Alignment.Center), color = C.Accent) }; return@Column }
        if (syncing) {
            SyncByHand(Lrc.plain(text!!).lines().map { it.trim() }.filter { it.isNotEmpty() }) { lrc -> text = lrc; syncing = false }
            return@Column
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (synced) {
                item { OutlineButton("−0.5 s", { text = Lrc.shift(text!!, -500) }) }
                item { OutlineButton("+0.5 s", { text = Lrc.shift(text!!, 500) }) }
            }
            item { OutlineButton("Sincronizar a mano", { syncing = true }) }
            item { OutlineButton("Importar .lrc", { runCatching { importLrc.launch("*/*") } }) }
        }
        Text(
            if (synced) "Formato LRC: cada línea empieza con [mm:ss.cc]. «+0.5 s» hace que la letra aparezca más tarde."
            else "Texto sin tiempos. Usa «Sincronizar a mano» para ponerle tiempos mientras suena la canción.",
            color = C.Dim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        OutlinedTextField(
            text!!, { text = it }, modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 4.dp),
            textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp, color = C.Text),
            placeholder = { Text("Escribe o pega la letra aquí…") },
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = C.Accent, cursorColor = C.Accent, unfocusedBorderColor = Color(0xFF4A4A4A)),
        )
    }

    if (saveDialog) {
        AlertDialog(
            onDismissRequest = { saveDialog = false }, containerColor = C.Sheet,
            title = { Text("Guardar letra") },
            text = { Text("«Solo en la app» la guarda para SONAR. «En el archivo» la escribe dentro de la canción (otras apps también la verán); Android pedirá permiso.", color = C.Sub) },
            confirmButton = {
                TextButton({
                    saveDialog = false; saving = true
                    scope.launch {
                        val r = TagWriter.saveAll(ctx, access, listOf(TagEdit(song, tags = null, lyrics = text!!.trim())))
                        saving = false
                        if (r is TagWriter.Result.Done && r.ok == 1) {
                            LyricsRepo.choose(ctx, song, Lyrics("embedded", "Incrustada en el archivo" + if (synced) " · sincronizada" else "", text!!.trim(), synced))
                            app.say("Letra guardada en el archivo"); app.lyricsEditor = false
                        } else app.say("No se pudo guardar en el archivo")
                    }
                }) { Text("En el archivo", color = C.Accent) }
            },
            dismissButton = {
                TextButton({ saveDialog = false; LyricsRepo.saveCustom(ctx, song, text!!); app.say("Letra guardada"); app.lyricsEditor = false }) {
                    Text("Solo en la app", color = C.Accent, fontWeight = FontWeight.Bold)
                }
            },
        )
    }
}

/** Suena la canción y el usuario toca «Marcar» al empezar cada línea. */
@Composable
private fun SyncByHand(lines: List<String>, onDone: (String) -> Unit) {
    val ui by PlayerConn.ui.collectAsState()
    val pos = rememberPosition()
    val times = remember { mutableStateListOf<Long>() }
    val list = rememberLazyListState()
    LaunchedEffect(times.size) { if (times.size > 0) list.animateScrollToItem((times.size - 2).coerceAtLeast(0)) }
    if (lines.isEmpty()) {
        Text("Primero escribe o pega la letra (sin tiempos) y luego vuelve aquí.", color = C.Sub, modifier = Modifier.padding(24.dp))
        return
    }
    Column(Modifier.fillMaxSize()) {
        Text(
            "Toca «Marcar» justo cuando empiece cada línea. Puedes deshacer la última marca.",
            color = C.Sub, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        LazyColumn(Modifier.weight(1f), state = list, contentPadding = PaddingValues(16.dp)) {
            itemsIndexed(lines) { i, line ->
                val done = i < times.size
                val next = i == times.size
                Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (done) Lrc.stampOf(times[i]).trim('[', ']') else "--:--", fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = if (done) C.Accent else C.Dim, modifier = Modifier.width(64.dp))
                    Text(line, fontSize = if (next) 20.sp else 16.sp, fontWeight = if (next) FontWeight.ExtraBold else FontWeight.Normal, color = if (next) C.Text else if (done) C.Sub else C.Dim)
                }
            }
        }
        Column(Modifier.fillMaxWidth().background(C.Card).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(formatDuration(pos), fontFamily = FontFamily.Monospace, color = C.Sub)
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { PlayerConn.toggle() }) { Icon(if (ui.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null) }
                TextButton({ PlayerConn.seek(0); times.clear() }) { Text("Empezar de nuevo", color = C.Sub) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlineButton("Deshacer", { if (times.isNotEmpty()) times.removeAt(times.lastIndex) })
                if (times.size < lines.size) AccentButton("Marcar línea ${times.size + 1} de ${lines.size}", {
                    if (!ui.isPlaying && times.isEmpty()) { PlayerConn.toggle() } else times.add(PlayerConn.position())
                }, Modifier.weight(1f))
                else AccentButton("Listo", { onDone(Lrc.format(lines.indices.map { LyricLine(times[it], lines[it]) })) }, Modifier.weight(1f))
            }
            if (!ui.isPlaying && times.isEmpty()) Text("El primer toque inicia la canción.", color = C.Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

// ---------------- foto del artista ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtistPhotoSheet(name: String) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val close = { app.artistPhotoFor = null }
    var busy by remember { mutableStateOf(false) }
    var link by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf(false) }
    val options by produceState<List<ArtistCandidate>?>(null, name) { value = runCatching { ArtistPhotos.candidates(name) }.getOrDefault(emptyList()) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            val bytes = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() } }.getOrNull() }
            val ok = bytes != null && ArtistPhotos.save(ctx, name, bytes, "Galería", "", manual = true)
            busy = false
            app.say(if (ok) "Foto actualizada" else "No se pudo usar esa imagen"); if (ok) close()
        }
    }
    ModalBottomSheet(onDismissRequest = close, containerColor = C.Sheet) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 4.dp)) {
            Text("Foto de $name", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Spacer(Modifier.height(12.dp))
            when {
                busy || options == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = C.Accent, strokeWidth = 2.dp); Spacer(Modifier.width(12.dp)); Text("Buscando…", color = C.Sub)
                }
                options!!.isEmpty() -> Text("No encontramos fotos en internet. Puedes elegir una de tu galería.", color = C.Sub)
                else -> LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(options!!) { c ->
                        Column(Modifier.width(110.dp).clickable {
                            scope.launch {
                                busy = true
                                val bytes = withContext(Dispatchers.IO) { runCatching { Http.bytes(c.imageUrl) }.getOrNull() }
                                val ok = bytes != null && ArtistPhotos.save(ctx, name, bytes, c.source, c.id, manual = true)
                                busy = false
                                app.say(if (ok) "Foto actualizada" else "No se pudo descargar"); if (ok) close()
                            }
                        }, horizontalAlignment = Alignment.CenterHorizontally) {
                            UrlImage(c.imageUrl, 100.dp, Modifier.clip(CircleShape))
                            Text(c.name, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                            Text(c.source, fontSize = 11.sp, color = C.Dim)
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth().clickable { runCatching { gallery.launch("image/*") } }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Image, null, tint = C.Sub); Spacer(Modifier.width(16.dp)); Text("Elegir de la galería")
            }
            PickRow(androidx.compose.material.icons.Icons.Rounded.Link, "Desde un link") { link = true }
            PickRow(androidx.compose.material.icons.Icons.Rounded.ImageSearch, "Buscar en línea") { search = true }
            Row(Modifier.fillMaxWidth().clickable { ArtistPhotos.remove(ctx, name); app.say("Foto quitada"); close() }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Delete, null, tint = C.Sub); Spacer(Modifier.width(16.dp)); Text("Quitar foto (usar la portada del álbum)")
            }
            Spacer(Modifier.height(8.dp))
        }
    }
    if (search) ImageSearchDialog(name, startTab = 1, onDismiss = { search = false }) { b ->
        scope.launch {
            busy = true
            val ok = ArtistPhotos.save(ctx, name, b, "Búsqueda", "", manual = true)
            busy = false
            app.say(if (ok) "Foto actualizada" else "No se pudo usar esa imagen"); if (ok) close()
        }
    }
    if (link) ImageFromLinkDialog({ link = false }) { b ->
        scope.launch {
            busy = true
            val ok = ArtistPhotos.save(ctx, name, b, "Link", "", manual = true)
            busy = false
            app.say(if (ok) "Foto actualizada" else "No se pudo usar esa imagen"); if (ok) close()
        }
    }
}
