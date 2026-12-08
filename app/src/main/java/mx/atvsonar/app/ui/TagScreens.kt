package mx.atvsonar.app.ui

import android.app.Activity
import android.content.IntentSender
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mx.atvsonar.app.data.Collections
import mx.atvsonar.app.data.Http
import mx.atvsonar.app.data.Library
import mx.atvsonar.app.data.Match
import mx.atvsonar.app.data.Matcher
import mx.atvsonar.app.data.Online
import mx.atvsonar.app.data.OnlineException
import mx.atvsonar.app.data.Song
import mx.atvsonar.app.data.Store
import mx.atvsonar.app.data.TagData
import mx.atvsonar.app.data.TagEdit
import mx.atvsonar.app.data.TagReader
import mx.atvsonar.app.data.TagWriter
import mx.atvsonar.app.data.TrackQuery
import mx.atvsonar.app.data.UNKNOWN_ALBUM
import mx.atvsonar.app.data.UNKNOWN_ARTIST
import mx.atvsonar.app.data.WriteAccess
import java.io.ByteArrayOutputStream

// ---------------- permisos de escritura ----------------

private class WriteAccessImpl : WriteAccess {
    var pending: CompletableDeferred<Boolean>? = null
    var launchSender: (IntentSender) -> Unit = {}
    var launchPerm: () -> Unit = {}
    override suspend fun ask(sender: IntentSender): Boolean {
        val d = CompletableDeferred<Boolean>(); pending = d; launchSender(sender); return d.await()
    }
    override suspend fun askLegacyPermission(): Boolean {
        val d = CompletableDeferred<Boolean>(); pending = d; launchPerm(); return d.await()
    }
    fun done(ok: Boolean) { pending?.complete(ok); pending = null }
}

@Composable
fun rememberWriteAccess(): WriteAccess {
    val h = remember { WriteAccessImpl() }
    val l1 = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { h.done(it.resultCode == Activity.RESULT_OK) }
    val l2 = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { h.done(it) }
    h.launchSender = { l1.launch(IntentSenderRequest.Builder(it).build()) }
    h.launchPerm = { l2.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) }
    return h
}

// ---------------- imágenes de internet ----------------

private val urlCache = LruCache<String, Bitmap>(40)

@Composable
fun UrlImage(url: String?, size: Dp, modifier: Modifier = Modifier) {
    var bmp by remember(url) { mutableStateOf(url?.let { urlCache.get(it) }) }
    val px = with(LocalDensity.current) { size.roundToPx() }
    LaunchedEffect(url) {
        if (bmp == null && url != null) bmp = withContext(Dispatchers.IO) {
            runCatching {
                val b = Http.bytes(url)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(b, 0, b.size, bounds)
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= px) sample *= 2
                BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inSampleSize = sample })
            }.getOrNull()?.also { urlCache.put(url, it) }
        }
    }
    Box(modifier.size(size).clip(RoundedCornerShape(4.dp)).background(C.CardHi), contentAlignment = Alignment.Center) {
        bmp?.let { Image(it.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
            ?: Icon(Icons.Rounded.MusicNote, null, tint = C.Dim, modifier = Modifier.size(size * .4f))
    }
}

/** Portada lista para guardar en el archivo: JPEG de máximo 1000 px. */
private fun prepareCover(bytes: ByteArray): Pair<ByteArray, String> {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
    val isJpeg = o.outMimeType == "image/jpeg"
    if (isJpeg && o.outWidth <= 1200 && bytes.size < 600_000) return bytes to "image/jpeg"
    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return bytes to (o.outMimeType ?: "image/jpeg")
    val scale = minOf(1f, 1000f / maxOf(bmp.width, bmp.height))
    val sc = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
    val out = ByteArrayOutputStream(); sc.compress(Bitmap.CompressFormat.JPEG, 90, out)
    return out.toByteArray() to "image/jpeg"
}

fun Song.currentTags() = TagData(
    title = title, artist = if (artist == UNKNOWN_ARTIST) "" else artist, album = if (album == UNKNOWN_ALBUM) "" else album,
    albumArtist = albumArtist, year = if (year > 0) year.toString() else "",
    track = (track % 1000).takeIf { it > 0 }?.toString().orEmpty(), disc = (track / 1000).takeIf { it > 0 }?.toString().orEmpty(), genre = genre,
)

/** Lo encontrado en línea, sin borrar lo que ya había cuando la fuente no trae ese dato. */
fun TagData.over(base: TagData) = TagData(
    title.ifBlank { base.title }, artist.ifBlank { base.artist }, album.ifBlank { base.album }, albumArtist.ifBlank { base.albumArtist },
    year.ifBlank { base.year }, track.ifBlank { base.track }, disc.ifBlank { base.disc }, genre.ifBlank { base.genre },
)

private fun resultMessage(r: TagWriter.Result): String = when (r) {
    TagWriter.Result.Cancelled -> "No se dio permiso para modificar los archivos"
    is TagWriter.Result.Done -> when {
        r.failed.isEmpty() -> if (r.ok == 1) "Etiquetas guardadas" else "Etiquetas guardadas en ${r.ok} canciones"
        r.ok == 0 -> "No se pudieron guardar las etiquetas"
        else -> "Guardadas ${r.ok}; fallaron ${r.failed.size}"
    }
}

@Composable
private fun Field(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, number: Boolean = false) {
    OutlinedTextField(
        value, onChange, label = { Text(label) }, singleLine = true, modifier = modifier.fillMaxWidth(),
        keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = C.Accent, cursorColor = C.Accent, focusedLabelColor = C.Accent, unfocusedBorderColor = Color(0xFF4A4A4A)),
    )
}

// ---------------- editor de una canción ----------------

@Composable
fun TagEditorScreen(songId: Long) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val lib by Library.state.collectAsState()
    val song = lib.byId[songId] ?: lib.allSongs.firstOrNull { it.id == songId }
    val scope = rememberCoroutineScope()
    val access = rememberWriteAccess()
    if (song == null) { Box(Modifier.fillMaxSize().statusBarsPadding()) { CenterMessage("No disponible", "No encontramos esta canción.") }; return }

    var tags by remember(songId) { mutableStateOf(song.currentTags()) }
    LaunchedEffect(songId) {
        withContext(Dispatchers.IO) { TagReader.readNow(ctx, song.uri) }?.let { t -> if (!t.isEmpty) tags = t.over(TagData()) }
    }
    var cover by remember { mutableStateOf<ByteArray?>(null) }   // null = sin cambio, vacío = quitar
    var coverMime by remember { mutableStateOf("image/jpeg") }
    var coverBmp by remember { mutableStateOf<Bitmap?>(null) }
    var coverLink by remember { mutableStateOf(false) }
    var coverSearch by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf(Matcher.queryFor(song).free) }
    var results by remember { mutableStateOf<List<Pair<Match, Double>>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var applied by remember { mutableStateOf<String?>(null) }
    val source = remember(Store.d.tagSource, Store.d.spotifyId) { Online.source() }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val prepared = withContext(Dispatchers.IO) { runCatching { prepareCover(ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }) }.getOrNull() }
            if (prepared != null) { cover = prepared.first; coverMime = prepared.second; coverBmp = BitmapFactory.decodeByteArray(prepared.first, 0, prepared.first.size) }
            else app.say("No se pudo abrir la imagen")
        }
    }

    fun search() {
        searching = true; searchError = null
        scope.launch {
            val q = TrackQuery(query, "", "", song.durationMs)
            val base = Matcher.queryFor(song)
            runCatching { source.search(q) }
                .onSuccess { list -> results = list.map { it to Matcher.score(base, it) }.sortedByDescending { it.second }; if (list.isEmpty()) searchError = "Sin resultados en ${source.name}" }
                .onFailure { searchError = (it as? OnlineException)?.message ?: "No se pudo conectar a ${source.name}" }
            searching = false
        }
    }

    fun apply(m: Match) {
        scope.launch {
            applied = "Aplicando datos de ${m.source}…"
            val full = runCatching { source.details(m) }.getOrDefault(m)
            tags = full.toTags().over(tags)
            val img = full.coverUrl?.let { u -> withContext(Dispatchers.IO) { runCatching { prepareCover(Http.bytes(u)) }.getOrNull() } }
            if (img != null) { cover = img.first; coverMime = img.second; coverBmp = BitmapFactory.decodeByteArray(img.first, 0, img.first.size) }
            applied = "Datos de ${m.source} aplicados. Revisa y toca Guardar."
            results = emptyList()
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { app.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Atrás") }
            Text("Editar etiquetas", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (saving) CircularProgressIndicator(Modifier.size(22.dp).padding(end = 4.dp), color = C.Accent, strokeWidth = 2.dp)
            else TextButton(onClick = {
                saving = true
                scope.launch {
                    val r = TagWriter.saveAll(ctx, access, listOf(TagEdit(song, tags, cover, coverMime)))
                    saving = false
                    app.say(resultMessage(r))
                    if (r is TagWriter.Result.Done && r.failed.isEmpty()) app.back()
                }
            }) { Text("Guardar", color = C.Accent, fontWeight = FontWeight.Bold, fontSize = 16.sp) }
        }
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = LocalBottomPad.current + 24.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(120.dp).clip(RoundedCornerShape(6.dp))) {
                        val b = coverBmp
                        when {
                            cover?.isEmpty() == true -> Box(Modifier.fillMaxSize().background(C.CardHi), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.MusicNote, null, tint = C.Dim) }
                            b != null -> Image(b.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            else -> Art(song, size = 120.dp, shape = RoundedCornerShape(6.dp))
                        }
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlineButton("Cambiar portada", { pickImage.launch("image/*") })
                        OutlineButton("Desde un link", { coverLink = true })
                        OutlineButton("Buscar en línea", { coverSearch = true })
                        Row(Modifier.clip(RoundedCornerShape(50)).clickable { cover = ByteArray(0); coverBmp = null }.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Delete, null, tint = C.Sub, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Quitar portada", color = C.Sub, fontSize = 14.sp)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
            // ---- búsqueda en línea ----
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(C.Card).padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.CloudDownload, null, tint = C.Accent, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Buscar datos en ${source.name}", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        if (source.name == "Deezer" && !mx.atvsonar.app.data.Spotify.configured()) Text("Spotify: configúralo en Ajustes", color = C.Dim, fontSize = 11.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Field("Artista y título", query, { query = it }, Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.size(48.dp).clip(CircleShape).background(C.Accent).clickable(enabled = !searching && query.isNotBlank()) { search() }, contentAlignment = Alignment.Center) {
                            if (searching) CircularProgressIndicator(Modifier.size(20.dp), color = Color.Black, strokeWidth = 2.dp)
                            else Icon(Icons.Rounded.Search, "Buscar", tint = Color.Black)
                        }
                    }
                    searchError?.let { Text(it, color = C.Red, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)) }
                    applied?.let { Text(it, color = C.Accent, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)) }
                }
            }
            items(results, key = { it.first.source + it.first.id }) { (m, sc) -> MatchRow(m, sc) { apply(m) } }
            item { Spacer(Modifier.height(12.dp)) }
            item { Field("Título", tags.title, { tags = tags.copy(title = it) }) }
            item { Field("Artista", tags.artist, { tags = tags.copy(artist = it) }) }
            item { Field("Álbum", tags.album, { tags = tags.copy(album = it) }) }
            item { Field("Artista del álbum", tags.albumArtist, { tags = tags.copy(albumArtist = it) }) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field("Año", tags.year, { tags = tags.copy(year = it) }, Modifier.weight(1f), number = true)
                    Field("Pista", tags.track, { tags = tags.copy(track = it) }, Modifier.weight(1f), number = true)
                    Field("Disco", tags.disc, { tags = tags.copy(disc = it) }, Modifier.weight(1f), number = true)
                }
            }
            item { Field("Género", tags.genre, { tags = tags.copy(genre = it) }) }
            item {
                Text(
                    mx.atvsonar.app.data.FolderRules.pretty(song.path) + "\n" + song.mime.substringAfter('/').uppercase(),
                    color = C.Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 16.dp),
                )
            }
        }
    }
    if (coverSearch) ImageSearchDialog(listOf(tags.artist, tags.album.ifBlank { tags.title }).filter { it.isNotBlank() }.joinToString(" "), startTab = 0,
        onDismiss = { coverSearch = false }) { b ->
        scope.launch {
            val prepared = withContext(Dispatchers.IO) { runCatching { prepareCover(b) }.getOrNull() }
            if (prepared != null) { cover = prepared.first; coverMime = prepared.second; coverBmp = BitmapFactory.decodeByteArray(prepared.first, 0, prepared.first.size) }
            else app.say("No se pudo usar esa imagen")
        }
    }
    CoverLinkHost(coverLink, { coverLink = false }) { b ->
        scope.launch {
            val prepared = withContext(Dispatchers.IO) { runCatching { prepareCover(b) }.getOrNull() }
            if (prepared != null) { cover = prepared.first; coverMime = prepared.second; coverBmp = BitmapFactory.decodeByteArray(prepared.first, 0, prepared.first.size) }
            else app.say("No se pudo usar esa imagen")
        }
    }
}

@Composable
private fun CoverLinkHost(show: Boolean, onDismiss: () -> Unit, onImage: (ByteArray) -> Unit) {
    if (show) ImageFromLinkDialog(onDismiss, onImage)
}

@Composable
private fun MatchRow(m: Match, score: Double, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        UrlImage(m.coverUrl, 52.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(m.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp)
            Text(m.artists.joinToString(", "), color = C.Sub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOf(m.album, m.year).filter { it.isNotBlank() }.joinToString(" · "), color = C.Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        ScoreChip(score)
        trailing?.invoke()
    }
}

@Composable
private fun ScoreChip(score: Double) {
    val pct = (score * 100).toInt()
    val c = when { score >= .8 -> C.Accent; score >= .6 -> Color(0xFFF5C518); else -> C.Red }
    Text("$pct%", color = c, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = .15f)).padding(horizontal = 8.dp, vertical = 3.dp))
}

// ---------------- auto-etiquetado (estilo AutomaTag) ----------------

private class AutoItem(val song: Song, val query: TrackQuery) {
    var state by mutableStateOf(0) // 0 en espera, 1 buscando, 2 encontrado, 3 sin resultados, 4 error
    var candidates by mutableStateOf<List<Pair<Match, Double>>>(emptyList())
    var chosen by mutableStateOf(0)
    var selected by mutableStateOf(false)
    val match get() = candidates.getOrNull(chosen)
}

const val KEY_UNTAGGED = "untagged"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoTagScreen(key: String) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val lib by Library.state.collectAsState()
    val store by Store.data.collectAsState()
    val scope = rememberCoroutineScope()
    val access = rememberWriteAccess()
    val source = remember { Online.source() }
    val title = remember { if (key == KEY_UNTAGGED) "Canciones sin datos" else Collections.resolve(key, lib, store)?.title ?: "" }
    val items = remember {
        val songs = if (key == KEY_UNTAGGED) lib.songs.filter { s ->
            val f = s.path.substringAfterLast('/').substringBeforeLast('.')
            s.artist == UNKNOWN_ARTIST || s.title == f || s.album == UNKNOWN_ALBUM
        } else Collections.resolve(key, lib, store)?.songs.orEmpty()
        mutableStateListOf<AutoItem>().apply { addAll(songs.map { AutoItem(it, Matcher.queryFor(it)) }) }
    }
    var done by remember { mutableStateOf(0) }
    var fatal by remember { mutableStateOf<String?>(null) }
    var withCover by remember { mutableStateOf(true) }
    var withGenre by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf<String?>(null) }
    var picker by remember { mutableStateOf<AutoItem?>(null) }

    LaunchedEffect(Unit) {
        for (it in items) {
            if (fatal != null) break
            it.state = 1
            try {
                val list = source.search(it.query)
                it.candidates = list.map { m -> m to Matcher.score(it.query, m) }.sortedByDescending { p -> p.second }
                it.state = if (list.isEmpty()) 3 else 2
                it.selected = (it.candidates.firstOrNull()?.second ?: 0.0) >= 0.72
            } catch (e: OnlineException) {
                it.state = 4; fatal = e.message
            } catch (e: Exception) {
                it.state = 4
            }
            done++
            delay(if (source.name == "Spotify") 120 else 250)
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { app.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Atrás") }
            Column(Modifier.weight(1f)) {
                Text("Etiquetar con ${source.name}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(title, color = C.Sub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (items.isEmpty()) { Box(Modifier.fillMaxSize()) { CenterMessage("Nada que etiquetar", "No hay canciones en esta lista.") }; return@Column }
        if (done < items.size && fatal == null) {
            LinearProgressIndicator(progress = { done.toFloat() / items.size }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), color = C.Accent, trackColor = C.CardHi)
            Text("Buscando ${minOf(done + 1, items.size)} de ${items.size}…", color = C.Sub, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        }
        fatal?.let {
            Column(Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(C.Red.copy(alpha = .15f)).padding(14.dp)) {
                Text(it, color = C.Text)
                Spacer(Modifier.height(8.dp))
                OutlineButton("Ir a Ajustes", { app.go(Route.Settings) })
            }
        }
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(withCover, { withCover = it }, colors = CheckboxDefaults.colors(checkedColor = C.Accent, checkmarkColor = Color.Black))
            Text("Portadas", fontSize = 14.sp)
            Spacer(Modifier.width(12.dp))
            Checkbox(withGenre, { withGenre = it }, colors = CheckboxDefaults.colors(checkedColor = C.Accent, checkmarkColor = Color.Black))
            Text("Género", fontSize = 14.sp)
            Spacer(Modifier.weight(1f))
            val allSel = items.filter { it.state == 2 }.all { it.selected }
            TextButton({ items.filter { it.state == 2 }.forEach { it.selected = !allSel } }) { Text(if (allSel) "Ninguna" else "Todas", color = C.Accent) }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
            itemsIndexed(items, key = { _, it -> it.song.id }) { _, it -> AutoRow(it) { if (it.candidates.isNotEmpty()) picker = it } }
        }
        val n = items.count { it.selected && it.match != null }
        Box(Modifier.fillMaxWidth().background(C.Black).padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = LocalBottomPad.current + 8.dp)) {
            AccentButton(saving ?: "Guardar $n ${if (n == 1) "canción" else "canciones"}", {
                if (saving != null || n == 0) return@AccentButton
                scope.launch {
                    val sel = items.filter { it.selected && it.match != null }
                    val edits = ArrayList<TagEdit>()
                    sel.forEachIndexed { i, it ->
                        saving = "Preparando ${i + 1} de ${sel.size}…"
                        val m = runCatching { source.details(it.match!!.first) }.getOrDefault(it.match!!.first)
                        val base = it.song.currentTags()
                        var t = m.toTags().over(base)
                        if (!withGenre) t = t.copy(genre = base.genre)
                        val img = if (withCover) m.coverUrl?.let { u -> withContext(Dispatchers.IO) { runCatching { prepareCover(Http.bytes(u)) }.getOrNull() } } else null
                        edits += TagEdit(it.song, t, img?.first, img?.second ?: "image/jpeg")
                    }
                    saving = "Guardando…"
                    val r = TagWriter.saveAll(ctx, access, edits) { a, b -> saving = "Guardando ${minOf(a + 1, b)} de $b…" }
                    saving = null
                    app.say(resultMessage(r))
                    if (r is TagWriter.Result.Done && r.ok > 0) app.back()
                }
            }, Modifier.fillMaxWidth())
        }
    }

    picker?.let { it ->
        ModalBottomSheet(onDismissRequest = { picker = null }, containerColor = C.Sheet) {
            Column(Modifier.navigationBarsPadding().padding(horizontal = 16.dp)) {
                Text("Elige la coincidencia", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("${it.song.title} — ${it.song.artist}", color = C.Sub, fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp))
                LazyColumn(Modifier.height(420.dp)) {
                    itemsIndexed(it.candidates) { i, (m, sc) ->
                        MatchRow(m, sc, trailing = { if (i == it.chosen) Icon(Icons.Rounded.Check, null, tint = C.Accent, modifier = Modifier.padding(start = 8.dp)) }) {
                            it.chosen = i; it.selected = true; picker = null
                        }
                    }
                }
                TextButton({ it.selected = false; picker = null }) { Text("No cambiar esta canción", color = C.Sub) }
            }
        }
    }
}

@Composable
private fun AutoRow(it: AutoItem, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Art(it.song, size = 40.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(it.song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp, color = C.Sub)
                    Text(it.song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, color = C.Dim)
                }
            }
            val m = it.match
            Spacer(Modifier.height(6.dp))
            when (it.state) {
                0, 1 -> Text(if (it.state == 1) "Buscando…" else "En espera", color = C.Dim, fontSize = 13.sp, modifier = Modifier.padding(start = 50.dp))
                3 -> Text("Sin resultados (toca Editar etiquetas para buscar a mano)", color = C.Dim, fontSize = 13.sp, modifier = Modifier.padding(start = 50.dp))
                4 -> Text("Error al buscar", color = C.Red, fontSize = 13.sp, modifier = Modifier.padding(start = 50.dp))
                else -> if (m != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = C.Accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    UrlImage(m.first.coverUrl, 40.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(m.first.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(m.first.artists.joinToString(", ") + " · " + m.first.album + (m.first.year.takeIf { y -> y.isNotBlank() }?.let { y -> " ($y)" } ?: ""),
                            maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, color = C.Sub)
                    }
                    ScoreChip(m.second)
                }
            }
        }
        Checkbox(it.selected, { v -> it.selected = v }, enabled = it.match != null, colors = CheckboxDefaults.colors(checkedColor = C.Accent, checkmarkColor = Color.Black))
    }
}

