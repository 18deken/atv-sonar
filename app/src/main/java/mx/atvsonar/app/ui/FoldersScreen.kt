package mx.atvsonar.app.ui

import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.ui.graphics.Brush
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.CircularProgressIndicator

import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SdCard
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mx.atvsonar.app.BuildConfig
import kotlinx.coroutines.launch
import mx.atvsonar.app.data.FolderRules
import mx.atvsonar.app.data.Library
import mx.atvsonar.app.data.Store

@Composable
private fun TopBar(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Atrás") }
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

@Composable
private fun SettingRow(icon: ImageVector, title: String, sub: String? = null, onClick: (() -> Unit)? = null, trailing: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = C.Sub, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp)
            if (sub != null) Text(sub, color = C.Sub, fontSize = 13.sp)
        }
        trailing?.invoke()
    }
}

private data class SettingsGroup(val key: String, val icon: ImageVector, val title: String, val sub: String)

private val GROUPS = listOf(
    SettingsGroup("lib", Icons.Rounded.LibraryMusic, "Biblioteca", "Carpetas, escaneo y audios cortos"),
    SettingsGroup("play", Icons.Rounded.PlayCircleOutline, "Reproducción", "Continuar al terminar y precarga"),
    SettingsGroup("dl", Icons.Rounded.Download, "Descargas", "Administrador, ubicación y caché"),
    SettingsGroup("tags", Icons.Rounded.Sell, "Etiquetas y fotos", "Completar datos y fotos de artistas"),
    SettingsGroup("lyrics", Icons.Rounded.Lyrics, "Letras", "Fuentes y sincronización"),
    SettingsGroup("status", Icons.Rounded.Sensors, "Estado de los servicios", "Catálogo, búsqueda en línea y motor"),
    SettingsGroup("about", Icons.Rounded.Info, "Acerca de", "SONAR · v${BuildConfig.VERSION_NAME}"),
)

@Composable
fun SettingsScreen() {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val lib by Library.state.collectAsState()
    val store by Store.data.collectAsState()
    val bottom = LocalBottomPad.current
    var section by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    androidx.activity.compose.BackHandler(enabled = section != null) { section = null }
    val group = GROUPS.firstOrNull { it.key == section }
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(C.AccentDark.copy(alpha = .18f), Color.Transparent), endY = 600f))) {
        TopBar(group?.title ?: "Ajustes", { if (section != null) section = null else app.back() })
        LazyColumn(contentPadding = PaddingValues(bottom = bottom + 16.dp)) {
            when (section) {
                null -> item {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp).clip(RoundedCornerShape(14.dp)).background(C.Card)) {
                        GROUPS.forEachIndexed { i, g ->
                            SettingRow(g.icon, g.title, g.sub, { section = g.key }) {
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = C.Sub)
                            }
                            if (i < GROUPS.lastIndex) HorizontalDivider(Modifier.padding(start = 56.dp), color = Color.White.copy(alpha = .06f))
                        }
                    }
                }
                "lib" -> {
                    item {
                        val where = if (store.scanAll) "Todo el teléfono" else "${store.includes.size} ${if (store.includes.size == 1) "carpeta elegida" else "carpetas elegidas"}"
                        val ex = if (store.excludes.isEmpty()) "" else " · ${store.excludes.size} excluidas"
                        SettingRow(Icons.Rounded.Folder, "Carpetas de música", where + ex, { app.go(Route.Folders) }) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = C.Sub)
                        }
                    }
                    item {
                        SettingRow(Icons.Rounded.Timer, "Ignorar audios cortos", "Oculta audios de menos de 30 segundos (notas de voz, tonos)", { Store.setMinDuration(if (store.minDurationSec > 0) 0 else 30) }) {
                            AccentSwitch(store.minDurationSec > 0) { Store.setMinDuration(if (it) 30 else 0) }
                        }
                    }
                    item {
                        SettingRow(
                            Icons.Rounded.Refresh, "Volver a escanear",
                            if (lib.scanning) "Escaneando…" else "${lib.songs.size} canciones · ${lib.albums.size} álbumes · ${lib.artists.size} artistas",
                            { Library.rescan(ctx); mx.atvsonar.app.data.ArtLoader.clearMisses(); app.say("Escaneando tu música…") },
                        )
                    }
                }
                "play" -> {
                    item {
                        SettingRow(Icons.Rounded.Shuffle, "Al terminar, seguir con música al azar", "Cuando se acaba la fila, agrega canciones al azar (o el radio del artista si era en línea)", { Store.setAutoplayRandom(!store.autoplayRandom) }) {
                            AccentSwitch(store.autoplayRandom) { Store.setAutoplayRandom(it) }
                        }
                    }
                    item {
                        SettingRow(Icons.Rounded.SignalCellularAlt, "Precargar con datos móviles", "Guarda en caché hasta 10 canciones siguientes de la fila también sin Wi-Fi (unos 4 MB por canción)", { Store.setPrecacheOnData(!store.precacheOnData) }) {
                            AccentSwitch(store.precacheOnData) { Store.setPrecacheOnData(it) }
                        }
                    }
                }
                "dl" -> {
                    item {
                        SettingRow(Icons.Rounded.Download, "Administrador de descargas", "Progreso, errores y reintentos", { app.go(Route.Downloads) }) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = C.Sub)
                        }
                    }
                    item { SettingRow(Icons.Rounded.Folder, "Ubicación", "Música/Sonar/Online (MP3 con datos y portada)") }
                    item {
                        SettingRow(Icons.Rounded.Storage, "Caché de audio en línea", "Hasta 1 GB · se borra sola lo más viejo")
                    }
                }
                "tags" -> {
                    item { TagSettings() }
                    item {
                        SettingRow(Icons.Rounded.AutoFixHigh, "Completar canciones sin datos", "Busca título, artista, álbum y portada para las canciones que no tienen etiquetas", { app.go(Route.AutoTag(KEY_UNTAGGED)) }) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = C.Sub)
                        }
                    }
                    item {
                        SettingRow(Icons.Rounded.Person, "Fotos de artistas", "Descarga la foto de cada artista (Spotify o Deezer)", { Store.setArtistPhotos(!store.artistPhotos) }) {
                            AccentSwitch(store.artistPhotos) { Store.setArtistPhotos(it) }
                        }
                    }
                    if (store.artistPhotos) item { AllArtistPhotosRow() }
                }
                "lyrics" -> item { LyricsSettings() }
                "status" -> item { ServiceStatus() }
                "about" -> item {
                    Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        LogoAtv(height = 72.dp)
                        Spacer(Modifier.height(14.dp))
                        Text("SONAR · por ATV", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text("Versión ${BuildConfig.VERSION_NAME}", color = C.Sub, fontSize = 13.sp)
                        Text("Tu música. Tu espacio. Tu sonido.", color = C.Sub, fontSize = 13.sp)
                        Text("github.com/18deken/atv-sonar", color = C.Accent, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)
                            .clickable { runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/18deken/atv-sonar"))) } })
                    }
                }
            }
        }
    }
}

/** Estado de los servicios en línea: qué responde y con qué versión. */
@Composable
private fun ServiceStatus() {
    val ctx = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val online by mx.atvsonar.app.data.Net.online.collectAsState()
    val engine by mx.atvsonar.app.online.YtDlpRuntime.state.collectAsState()
    var deezer by remember { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    suspend fun check() {
        checking = true
        deezer = runCatching { mx.atvsonar.app.online.DeezerCatalog.chart(0); "✓ Responde" }.getOrElse { "✗ ${it.message?.take(80)}" }
        search = runCatching {
            val r = mx.atvsonar.app.online.OnlineSearch.candidates("Queen Bohemian Rhapsody", videos = false)
            if (r.isNotEmpty()) "✓ Responde (${mx.atvsonar.app.online.OnlineSearch.lastSource})" else "✗ Sin resultados"
        }.getOrElse { "✗ ${it.message?.take(80)}" }
        checking = false
    }
    androidx.compose.runtime.LaunchedEffect(online) { if (online) check() }
    Column {
        if (!online) SettingRow(Icons.Rounded.CloudOff, "Sin conexión", "Conéctate a internet para revisar los servicios")
        mx.atvsonar.app.data.RemoteConfig.notice?.let { SettingRow(Icons.Rounded.Info, "Aviso", it) }
        SettingRow(Icons.Rounded.Album, "Catálogo (Deezer)", deezer ?: if (checking) "Revisando…" else "—")
        SettingRow(Icons.Rounded.Search, "Búsqueda en línea", search ?: if (checking) "Revisando…" else "—")
        SettingRow(
            Icons.Rounded.Sensors, "Innertube",
            when {
                !mx.atvsonar.app.data.RemoteConfig.innertubeEnabled -> "Desactivado en remoto · se usa yt-dlp"
                mx.atvsonar.app.online.OnlineSearch.innertubePaused() -> "En pausa por fallas · se usa yt-dlp unos minutos"
                else -> "Activo · yt-dlp de respaldo"
            },
        )
        SettingRow(Icons.Rounded.Memory, "Motor yt-dlp", engine.message ?: engine.version?.let { "Versión $it · canal ${mx.atvsonar.app.data.RemoteConfig.ytdlpChannel}" } ?: "Se prepara al primer uso")
        SettingRow(Icons.Rounded.CloudSync, "Ajustes remotos", "Cargados de: ${mx.atvsonar.app.data.RemoteConfig.loadedFrom}")
        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
            if (checking) CircularProgressIndicator(Modifier.size(26.dp), color = C.Accent)
            else OutlineButton("Comprobar de nuevo", { scope.launch { runCatching { mx.atvsonar.app.data.RemoteConfig.load(ctx) }; check() } })
        }
    }
}

@Composable
private fun Header(t: String) {
    Text(t, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp))
}

@Composable
fun AccentSwitch(on: Boolean, onChange: (Boolean) -> Unit) {
    Switch(on, onChange, colors = SwitchDefaults.colors(checkedTrackColor = C.Accent, checkedThumbColor = Color.White, uncheckedTrackColor = C.CardHi, uncheckedBorderColor = C.Dim, uncheckedThumbColor = C.Sub))
}

/** Convierte una carpeta elegida en el selector del sistema a ruta: primary:Music → /storage/emulated/0/Music. */
fun treeUriToPath(uri: Uri): String? = runCatching {
    val doc = DocumentsContract.getTreeDocumentId(uri)
    val vol = doc.substringBefore(':')
    val rel = doc.substringAfter(':', "").trim('/')
    val base = if (vol.equals("primary", true)) "/storage/emulated/0" else if (vol.equals("home", true)) "/storage/emulated/0/Documents" else "/storage/$vol"
    if (rel.isEmpty()) base else "$base/$rel"
}.getOrNull()

@Composable
fun FoldersScreen() {
    val app = LocalApp.current
    val lib by Library.state.collectAsState()
    val store by Store.data.collectAsState()
    val bottom = LocalBottomPad.current
    var pickFor by remember { mutableStateOf(PickMode.NONE) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val path = uri?.let { treeUriToPath(it) }
        if (path != null) {
            if (pickFor == PickMode.EXCLUDE) Store.addExclude(path) else Store.addInclude(path)
            app.say((if (pickFor == PickMode.EXCLUDE) "Excluida: " else "Incluida: ") + FolderRules.pretty(path))
        } else if (uri != null) app.say("No se pudo leer esa carpeta")
    }
    var addMenu by remember { mutableStateOf<PickMode?>(null) }

    Column(Modifier.fillMaxSize()) {
        TopBar("Carpetas de música", { app.back() })
        LazyColumn(contentPadding = PaddingValues(bottom = bottom + 24.dp)) {
            item {
                Row(
                    Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(C.Card).padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("${lib.songs.size} canciones en tu biblioteca", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        val hidden = buildList {
                            if (lib.hiddenByFolder > 0) add("${lib.hiddenByFolder} ocultas por carpetas")
                            if (lib.hiddenShort > 0) add("${lib.hiddenShort} audios cortos")
                        }
                        Text(if (hidden.isEmpty()) "${lib.allSongs.size} audios encontrados en el teléfono" else hidden.joinToString(" · "), color = C.Sub, fontSize = 13.sp)
                    }
                    if (lib.scanning) Text("Escaneando…", color = C.Accent, fontSize = 13.sp)
                }
            }
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text("¿Dónde buscar música?", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Spacer(Modifier.height(8.dp))
                    ModeOption("Todo el teléfono", "Se escanean todas las carpetas, menos las excluidas.", store.scanAll) {
                        Store.setScanAll(true)
                    }
                    Spacer(Modifier.height(8.dp))
                    ModeOption("Solo las carpetas que elija", "Solo se usan las carpetas incluidas (y sus subcarpetas).", !store.scanAll) {
                        Store.setScanAll(false)
                        if (store.includes.isEmpty()) app.go(Route.Browse(null, PickMode.INCLUDE))
                    }
                }
            }
            item {
                RuleHeader(
                    "Carpetas incluidas",
                    when {
                        store.includes.isNotEmpty() -> if (store.scanAll) "En modo «todo el teléfono» sirven para rescatar subcarpetas de una carpeta excluida." else null
                        store.scanAll -> "Ninguna (no hace falta: se usa todo el teléfono)"
                        else -> "Ninguna: agrega al menos una carpeta"
                    },
                ) { addMenu = PickMode.INCLUDE }
            }
            items(store.includes, key = { "i$it" }) { p -> RuleRow(p, true, lib.tree.totals[p] ?: 0) { Store.removeRule(p) } }
            item {
                RuleHeader("Carpetas excluidas", if (store.excludes.isEmpty()) "Ninguna" else null) { addMenu = PickMode.EXCLUDE }
            }
            items(store.excludes, key = { "e$it" }) { p -> RuleRow(p, false, lib.tree.totals[p] ?: 0) { Store.removeRule(p) } }
            item {
                Spacer(Modifier.height(16.dp))
                SettingRow(Icons.Rounded.FolderOpen, "Explorar carpetas con música", "Ve qué carpetas tienen canciones e incluye o excluye cada una", { app.go(Route.Browse(null)) }) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = C.Sub)
                }
                Row(Modifier.padding(16.dp)) {
                    Icon(Icons.Rounded.Info, null, tint = C.Dim, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "La regla más específica gana: puedes incluir «Music» y excluir «Music/WhatsApp», o excluir «Download» e incluir «Download/Discos». Excluir no borra nada del teléfono.",
                        color = C.Dim, fontSize = 13.sp,
                    )
                }
            }
        }
    }

    addMenu?.let { mode ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { addMenu = null },
            containerColor = C.Sheet,
            title = { Text(if (mode == PickMode.INCLUDE) "Incluir una carpeta" else "Excluir una carpeta") },
            text = {
                Column {
                    Text("Elige de las carpetas que ya tienen música o usa el selector de archivos del teléfono.", color = C.Sub)
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton({ addMenu = null; app.go(Route.Browse(null, mode)) }) { Text("Carpetas con música", color = C.Accent, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton({ addMenu = null; pickFor = mode; runCatching { picker.launch(null) }.onFailure { app.say("Este teléfono no tiene selector de carpetas") } }) {
                    Text("Selector del sistema", color = C.Text)
                }
            },
        )
    }
}

@Composable
private fun ModeOption(title: String, sub: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (selected) C.Accent.copy(alpha = .14f) else C.Card)
            .clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(20.dp).clip(RoundedCornerShape(50)).background(if (selected) C.Accent else C.CardHi), contentAlignment = Alignment.Center) {
            if (selected) Box(Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(Color.Black))
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(sub, color = C.Sub, fontSize = 13.sp)
        }
    }
}

@Composable
private fun RuleHeader(title: String, empty: String?, onAdd: () -> Unit) {
    Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
            OutlineButton("Agregar", onAdd)
        }
        if (empty != null) Text(empty, color = C.Sub, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun RuleRow(path: String, include: Boolean, count: Int, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)).background(C.CardHi), contentAlignment = Alignment.Center) {
            Icon(if (include) Icons.Rounded.CheckCircle else Icons.Rounded.Block, null, tint = if (include) C.Accent else C.Red)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(path.substringAfterLast('/').ifEmpty { path }, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(FolderRules.pretty(path) + " · " + if (count == 1) "1 audio" else "$count audios", color = C.Sub, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = onRemove) { Icon(Icons.Rounded.Close, "Quitar regla", tint = C.Sub) }
    }
}

/** Explorador de carpetas que contienen audio, con el estado de cada una. */
@Composable
fun BrowseScreen(path: String?, pick: PickMode) {
    val app = LocalApp.current
    val lib by Library.state.collectAsState()
    val store by Store.data.collectAsState()
    val bottom = LocalBottomPad.current
    val tree = lib.tree
    val children = if (path == null) tree.roots else tree.children[path].orEmpty()
    val direct = path?.let { tree.direct[it] } ?: 0

    fun included(p: String) = FolderRules.isIncluded(p, store.scanAll, store.includes, store.excludes)
    fun ruleOf(p: String) = when (p) { in store.includes -> 1; in store.excludes -> -1; else -> 0 }
    fun include(p: String) {
        if (p in store.excludes) Store.removeRule(p)
        // si al quitar su exclusión ya queda dentro, no hace falta otra regla
        if (!FolderRules.isIncluded(p, store.scanAll, store.includes, store.excludes - p)) Store.addInclude(p)
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(
            when { path == null && pick == PickMode.INCLUDE -> "Elige qué incluir"; path == null && pick == PickMode.EXCLUDE -> "Elige qué excluir"; path == null -> "Carpetas con música"; FolderRules.isStorageRoot(path) -> FolderRules.storageLabel(path); else -> path.substringAfterLast('/') },
            { app.back() },
        )
        if (path != null) {
            Text(FolderRules.pretty(path), color = C.Sub, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp))
            val inc = included(path)
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!inc || ruleOf(path) == -1) AccentButton("Incluir esta carpeta", { include(path); app.say("Incluida") })
                if (inc) OutlineButton("Excluir esta carpeta", { Store.addExclude(path); app.say("Excluida") })
                if (ruleOf(path) != 0) OutlineButton("Quitar regla", { Store.removeRule(path) })
            }
            Text(
                (if (inc) "✓ En tu biblioteca" else "⊘ Fuera de tu biblioteca") + (if (direct > 0) " · $direct ${if (direct == 1) "audio" else "audios"} aquí" else ""),
                color = if (inc) C.Accent else C.Red, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp),
            )
        } else {
            Text(
                when (pick) {
                    PickMode.INCLUDE -> "Toca una carpeta para entrar; usa ✓ para incluirla con todo lo que tiene dentro."
                    PickMode.EXCLUDE -> "Toca una carpeta para entrar; usa ⊘ para excluirla con todo lo que tiene dentro."
                    else -> "Solo aparecen carpetas donde hay audio. Verde = en tu biblioteca."
                },
                color = C.Sub, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        if (!lib.loaded) { Box(Modifier.fillMaxSize()) { CenterMessage("Escaneando…", "Buscando audio en el teléfono.") }; return@Column }
        if (children.isEmpty() && path == null) { Box(Modifier.fillMaxSize()) { CenterMessage("No encontramos audio", "Copia música al teléfono y vuelve a escanear.") }; return@Column }
        LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = bottom + 24.dp)) {
            items(children, key = { it }) { child ->
                val inc = included(child)
                val rule = ruleOf(child)
                var menu by remember { mutableStateOf(false) }
                Row(
                    Modifier.fillMaxWidth().clickable { app.go(Route.Browse(child, pick)) }.padding(start = 16.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val icon = when {
                        path == null && child.startsWith("/storage/emulated") -> Icons.Rounded.PhoneAndroid
                        path == null -> Icons.Rounded.SdCard
                        else -> Icons.Rounded.Folder
                    }
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)).background(C.CardHi), contentAlignment = Alignment.Center) {
                        Icon(icon, null, tint = if (inc) C.Accent else C.Dim)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (path == null) FolderRules.storageLabel(child) else child.substringAfterLast('/'),
                            fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (inc) C.Text else C.Sub,
                        )
                        val n = tree.totals[child] ?: 0
                        val tag = when (rule) { 1 -> " · incluida"; -1 -> " · excluida"; else -> "" }
                        Text((if (n == 1) "1 audio" else "$n audios") + tag, color = if (rule == -1) C.Red else if (rule == 1) C.Accent else C.Sub, fontSize = 12.sp)
                    }
                    when (pick) {
                        PickMode.INCLUDE -> IconButton(onClick = { if (rule == 1) Store.removeRule(child) else include(child) }) {
                            Icon(Icons.Rounded.CheckCircle, "Incluir", tint = if (rule == 1) C.Accent else C.Dim)
                        }
                        PickMode.EXCLUDE -> IconButton(onClick = { if (rule == -1) Store.removeRule(child) else Store.addExclude(child) }) {
                            Icon(Icons.Rounded.Block, "Excluir", tint = if (rule == -1) C.Red else C.Dim)
                        }
                        PickMode.NONE -> Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Opciones", tint = C.Sub) }
                            DropdownMenu(menu, { menu = false }) {
                                if (!inc || rule == -1) DropdownMenuItem({ Text("Incluir") }, { menu = false; include(child) })
                                if (inc) DropdownMenuItem({ Text("Excluir") }, { menu = false; Store.addExclude(child) })
                                if (rule != 0) DropdownMenuItem({ Text("Quitar regla") }, { menu = false; Store.removeRule(child) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TagSettings() {
    val store by Store.data.collectAsState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var id by remember { mutableStateOf(store.spotifyId) }
    var secret by remember { mutableStateOf(store.spotifySecret) }
    var status by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var testing by remember { mutableStateOf(false) }
    var help by remember { mutableStateOf(false) }
    val configured = store.spotifyId.isNotBlank() && store.spotifySecret.isNotBlank()
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text("Fuente para buscar datos y portadas", color = C.Sub, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        ModeOption("Spotify", if (configured) "Usa tu Client ID de Spotify for Developers" else "Necesita Client ID y Secret (abajo)", store.tagSource == "spotify") { Store.setTagSource("spotify") }
        Spacer(Modifier.height(8.dp))
        ModeOption("Deezer", "Sin cuenta ni claves", store.tagSource == "deezer") { Store.setTagSource("deezer") }
        if (store.tagSource == "spotify") {
            Spacer(Modifier.height(12.dp))
            val colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(focusedBorderColor = C.Accent, cursorColor = C.Accent, focusedLabelColor = C.Accent)
            androidx.compose.material3.OutlinedTextField(id, { id = it }, label = { Text("Client ID") }, singleLine = true, modifier = Modifier.fillMaxWidth(), colors = colors)
            Spacer(Modifier.height(8.dp))
            androidx.compose.material3.OutlinedTextField(
                secret, { secret = it }, label = { Text("Client Secret") }, singleLine = true, modifier = Modifier.fillMaxWidth(), colors = colors,
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                AccentButton(if (testing) "Probando…" else "Guardar y probar", {
                    if (testing) return@AccentButton
                    Store.setSpotifyKeys(id, secret)
                    testing = true
                    scope.launch {
                        // Store guarda en memoria al instante; la prueba usa las claves nuevas
                        status = runCatching { true to mx.atvsonar.app.data.Spotify.test() }.getOrElse { false to (it.message ?: "No se pudo conectar") }
                        testing = false
                    }
                })
                Spacer(Modifier.width(12.dp))
                Text("¿Cómo las consigo?", color = C.Accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { help = !help })
            }
            status?.let { (ok, msg) -> Text((if (ok) "✓ " else "✕ ") + msg, color = if (ok) C.Accent else C.Red, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)) }
            if (help) Text(
                "1. Entra a developer.spotify.com/dashboard con tu cuenta (Spotify pide Premium para apps en modo desarrollo).\n" +
                    "2. «Create app»: cualquier nombre; en Redirect URI pon http://127.0.0.1:8080; marca «Web API».\n" +
                    "3. Abre la app › Settings y copia el Client ID y el Client Secret aquí.\n" +
                    "Las claves se quedan solo en este teléfono.",
                color = C.Sub, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

@Composable
private fun AllArtistPhotosRow() {
    val ctx = LocalContext.current
    val lib by Library.state.collectAsState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var progress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    SettingRow(
        Icons.Rounded.Refresh, "Buscar fotos de todos los artistas",
        progress?.let { (a, b) -> "Buscando $a de $b…" } ?: "${lib.artists.size} artistas en tu biblioteca",
        {
            if (progress != null) return@SettingRow
            scope.launch {
                val names = lib.artists.map { it.name }.filterNot { mx.atvsonar.app.data.ArtistPhotos.hasDecision(ctx, it) }
                names.forEachIndexed { i, n -> progress = (i + 1) to names.size; mx.atvsonar.app.data.ArtistPhotos.ensure(ctx, n) }
                progress = null
            }
        },
    )
}

@Composable
private fun LyricsSettings() {
    val store by Store.data.collectAsState()
    var key by remember { mutableStateOf(store.mxmKey) }
    Column(Modifier.padding(bottom = 8.dp)) {
        SettingRow(Icons.Rounded.Refresh, "Buscar letras en internet", "LRCLIB: letras sincronizadas gratis, sin cuenta", { Store.setLyricsOnline(!store.lyricsOnline) }) {
            AccentSwitch(store.lyricsOnline) { Store.setLyricsOnline(it) }
        }
        Column(Modifier.padding(horizontal = 16.dp)) {
            val colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(focusedBorderColor = C.Accent, cursorColor = C.Accent, focusedLabelColor = C.Accent)
            androidx.compose.material3.OutlinedTextField(
                key, { key = it }, label = { Text("Clave de la API de Musixmatch (opcional)") }, singleLine = true,
                modifier = Modifier.fillMaxWidth(), colors = colors,
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlineButton("Guardar clave", { Store.setMxmKey(key) })
            }
            Text(
                "Es la clave de developer.musixmatch.com. La cuenta Musixmatch Pro para artistas no la incluye. Con el plan gratis de la API, Musixmatch solo da parte de la letra y sin tiempos.",
                color = C.Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}
