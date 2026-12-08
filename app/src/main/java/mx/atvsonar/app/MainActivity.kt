package mx.atvsonar.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import mx.atvsonar.app.data.Library
import mx.atvsonar.app.data.Store
import mx.atvsonar.app.playback.PlayerConn
import mx.atvsonar.app.ui.AddSongsScreen
import mx.atvsonar.app.ui.AddToPlaylistSheet
import mx.atvsonar.app.ui.SonarTheme
import mx.atvsonar.app.ui.AppState
import mx.atvsonar.app.ui.BrowseScreen
import mx.atvsonar.app.ui.C
import mx.atvsonar.app.ui.CollectionScreen
import mx.atvsonar.app.ui.ConfirmExcludeDialog
import mx.atvsonar.app.ui.CreatePlaylistDialog
import mx.atvsonar.app.ui.CreateSheet
import mx.atvsonar.app.ui.FoldersScreen
import mx.atvsonar.app.ui.AccentButton
import mx.atvsonar.app.ui.HomeScreen
import mx.atvsonar.app.ui.LibraryScreen
import mx.atvsonar.app.ui.LocalApp
import mx.atvsonar.app.ui.LocalBottomPad
import mx.atvsonar.app.ui.Logo
import mx.atvsonar.app.ui.MiniPlayer
import mx.atvsonar.app.ui.PlayerScreen
import mx.atvsonar.app.ui.QueueScreen
import mx.atvsonar.app.ui.Route
import mx.atvsonar.app.ui.SearchScreen
import mx.atvsonar.app.ui.SettingsScreen
import mx.atvsonar.app.ui.SleepSheet
import mx.atvsonar.app.ui.SongMenuSheet

class MainActivity : ComponentActivity() {
    private val audioPerm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        Store.init(this)
        handleVoice(intent)
        setContent {
            SonarTheme {
                var granted by remember { mutableStateOf(hasPerm()) }
                val owner = LocalLifecycleOwner.current
                LaunchedEffect(owner) {
                    owner.lifecycle.addObserver(LifecycleEventObserver { _, e ->
                        if (e == Lifecycle.Event.ON_RESUME) granted = hasPerm()
                        if (e == Lifecycle.Event.ON_STOP) { PlayerConn.persist(); Store.flush() }
                    })
                }
                if (!granted) PermissionScreen(audioPerm) { granted = hasPerm() }
                else {
                    LaunchedEffect(Unit) { Library.start(this@MainActivity); PlayerConn.connect(this@MainActivity); mx.atvsonar.app.online.YtDlpRuntime.warmUp(this@MainActivity); mx.atvsonar.app.playback.OnlineResolver.init(this@MainActivity); mx.atvsonar.app.online.LikeSync.start(this@MainActivity); mx.atvsonar.app.data.Net.start(this@MainActivity)
                    mx.atvsonar.app.ui.RemoteImages.init(this@MainActivity)
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { mx.atvsonar.app.ui.RemoteImages.trim() }
                    runCatching { mx.atvsonar.app.data.Covers.migrate(this@MainActivity) }
                    mx.atvsonar.app.ui.Snap.run(this@MainActivity) }
                    AppRoot()
                }
            }
        }
    }

    private fun hasPerm() = ContextCompat.checkSelfPermission(this, audioPerm) == PackageManager.PERMISSION_GRANTED

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); handleVoice(intent) }

    private fun handleVoice(i: Intent?) {
        if (i?.action != android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH || !hasPerm()) return
        Library.start(this)
        PlayerConn.connect(this)
        PlayerConn.playFromSearch(i.getStringExtra(android.app.SearchManager.QUERY).orEmpty(), i.extras)
        i.action = Intent.ACTION_MAIN
    }
}

@Composable
private fun PermissionScreen(perm: String, onResult: () -> Unit) {
    val ctx = LocalContext.current
    var asked by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { asked = true; onResult() }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF4A2200), Color.Black))).navigationBarsPadding()) {
        Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Logo(height = 80.dp)
            Spacer(Modifier.height(36.dp))
            Text("Toda tu música, en un solo lugar", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, lineHeight = 30.sp)
            Spacer(Modifier.height(12.dp))
            Text(
                "SONAR necesita permiso para leer los audios del teléfono. Después eliges qué carpetas usar y cuáles excluir.",
                color = C.Sub, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(32.dp))
            AccentButton(if (asked) "Abrir ajustes del permiso" else "Permitir acceso a la música", {
                if (asked) {
                    ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)))
                } else {
                    val perms = buildList { add(perm); if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS) }
                    launcher.launch(perms.toTypedArray())
                }
            }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun AppRoot() {
    val app = remember { AppState() }
    val activity = androidx.activity.compose.LocalActivity.current
    val ui by PlayerConn.ui.collectAsState()
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val hasMini = ui.current != null
    val appCtx = LocalContext.current.applicationContext
    val downloads by remember { mx.atvsonar.app.online.OnlineAudioDownloads.observe(appCtx) }.collectAsState(initial = emptyList())
    val activeDownloads = downloads.count { !it.state.isFinished }
    val bottomPad = 64.dp + navInset + if (hasMini) 68.dp else 0.dp

    BackHandler { if (!app.back()) activity?.moveTaskToBack(true) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val sheet = remember { mx.atvsonar.app.ui.PlayerSheet(scope, app) }
    LaunchedEffect(app.playerOpen) { sheet.animateTo(app.playerOpen) }

    CompositionLocalProvider(LocalApp provides app, LocalBottomPad provides bottomPad, mx.atvsonar.app.ui.LocalSheet provides sheet) {
        Box(Modifier.fillMaxSize().background(C.Bg).onSizeChanged { sheet.heightPx = it.height.toFloat().coerceAtLeast(1f) }) {
            AnimatedContent(
                targetState = app.tab to app.route, label = "nav",
                transitionSpec = {
                    if (initialState.first == targetState.first) (slideInHorizontally { it / 6 } + fadeIn()) togetherWith fadeOut()
                    else fadeIn() togetherWith fadeOut()
                },
            ) { (_, route) ->
                Box(Modifier.fillMaxSize()) {
                    when (route) {
                        Route.Home -> HomeScreen()
                        Route.Search -> SearchScreen()
                        Route.Library -> LibraryScreen()
                        is Route.Coll -> when {
                            // artistas y álbumes: perfil único (online + «En tu biblioteca»)
                            route.key.startsWith("artist:") -> mx.atvsonar.app.ui.ArtistProfile(route.key.removePrefix("artist:"))
                            route.key.startsWith("album:") && route.key.removePrefix("album:").toLongOrNull() != null ->
                                mx.atvsonar.app.ui.AlbumProfile(route.key.removePrefix("album:").toLong())
                            else -> CollectionScreen(route.key)
                        }
                        is Route.LocalColl -> CollectionScreen(route.key)
                        Route.Settings -> SettingsScreen()
                        Route.Downloads -> mx.atvsonar.app.ui.DownloadsScreen()
                        Route.Folders -> FoldersScreen()
                        is Route.Browse -> BrowseScreen(route.path, route.pick)
                        is Route.AddSongs -> AddSongsScreen(route.playlistId)
                        is Route.TagEdit -> mx.atvsonar.app.ui.TagEditorScreen(route.songId)
                        is Route.AutoTag -> mx.atvsonar.app.ui.AutoTagScreen(route.key)
                        is Route.SelectDelete -> mx.atvsonar.app.ui.SelectDeleteScreen(route.key)
                        is Route.OnlineArtist -> mx.atvsonar.app.ui.ArtistProfile(route.name, route.id)
                        is Route.OnlineAlbum -> mx.atvsonar.app.ui.OnlineAlbumScreen(route.id, route.title)
                        is Route.OnlineList -> mx.atvsonar.app.ui.OnlineListScreen(route.key, route.title)
                    }
                }
            }

            // degradado + barra inferior
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                if (hasMini) MiniPlayer(Modifier.padding(bottom = 4.dp))
                Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .75f), Color.Black)))) {
                    Row(Modifier.fillMaxWidth().navigationBarsPadding().height(64.dp), verticalAlignment = Alignment.CenterVertically) {
                        NavItem("Inicio", Icons.Rounded.Home, Icons.Outlined.Home, app.tab == 0, Modifier.weight(1f)) { app.selectTab(0) }
                        NavItem("Buscar", Icons.Rounded.Search, Icons.Rounded.Search, app.tab == 1, Modifier.weight(1f)) { app.selectTab(1) }
                        NavItem("Tu biblioteca", Icons.Rounded.LibraryMusic, Icons.Outlined.LibraryMusic, app.tab == 2, Modifier.weight(1f)) { app.selectTab(2) }
                        NavItem(
                            if (activeDownloads > 0) "Descargas ($activeDownloads)" else "Descargas",
                            Icons.Rounded.Download, Icons.Outlined.Download, app.tab == 3, Modifier.weight(1f),
                        ) { app.selectTab(3) }
                        NavItem("Crear", Icons.Rounded.Add, Icons.Rounded.Add, false, Modifier.weight(1f)) { app.createSheet = true }
                    }
                }
            }

            // reproductor completo: sigue al dedo (ver PlayerSheet)
            if (hasMini && sheet.visible) {
                Box(
                    Modifier.fillMaxSize()
                        .graphicsLayer { translationY = sheet.pos.value * sheet.heightPx }
                        .nestedScroll(sheet.nested)
                        .clickable(remember { MutableInteractionSource() }, null) {},
                ) { PlayerScreen() }
            }
            AnimatedVisibility(app.lyricsOpen && hasMini, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
                Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) {}) { mx.atvsonar.app.ui.LyricsScreen() }
            }
            AnimatedVisibility(app.lyricsEditor && hasMini, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
                Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) {}) { mx.atvsonar.app.ui.LyricsEditor() }
            }
            AnimatedVisibility(app.queueOpen, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
                Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) {}) { QueueScreen() }
            }

            // aviso breve
            app.toast?.let { msg ->
                LaunchedEffect(msg) { delay(2200); if (app.toast == msg) app.toast = null }
                Box(Modifier.align(Alignment.BottomCenter).padding(bottom = bottomPad + 8.dp, start = 16.dp, end = 16.dp)) {
                    Text(msg, color = Color.Black, fontWeight = FontWeight.SemiBold, modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color.White).padding(horizontal = 16.dp, vertical = 12.dp))
                }
            }
            ui.error?.let { err ->
                LaunchedEffect(err) { app.say(err); PlayerConn.clearError() }
            }
        }

        app.menu?.let { SongMenuSheet(it) }
        app.addToPlaylist?.let { AddToPlaylistSheet(it) }
        app.createPlaylist?.let { CreatePlaylistDialog(it) }
        if (app.createSheet) CreateSheet()
        if (app.sleepOpen) SleepSheet()
        app.confirmExclude?.let { ConfirmExcludeDialog(it) }
        app.confirmDelete?.let { mx.atvsonar.app.ui.ConfirmDeleteDialog(it) }
        app.confirmUnlike?.let { mx.atvsonar.app.ui.ConfirmDeleteDialog(listOf(it), unlike = true) }
        app.choose?.let { mx.atvsonar.app.ui.ChooseDialog(it) }
        app.pickArtistFor?.let { mx.atvsonar.app.ui.ArtistPickDialog(it) }
        if (app.lyricsSources) mx.atvsonar.app.ui.LyricsSourceSheet()
        app.artistPhotoFor?.let { mx.atvsonar.app.ui.ArtistPhotoSheet(it) }
        app.coverFor?.let { k ->
            val title = mx.atvsonar.app.data.Collections.resolve(k, Library.state.value, Store.d)?.title ?: ""
            mx.atvsonar.app.ui.PlaylistCoverSheet(k, title)
        }
    }
}

@Composable
private fun NavItem(label: String, on: ImageVector, off: ImageVector, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clickable(remember { MutableInteractionSource() }, null, onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(if (selected) on else off, null, tint = if (selected) Color.White else C.Sub, modifier = Modifier.size(26.dp))
        Spacer(Modifier.height(3.dp))
        Text(label, fontSize = 11.sp, color = if (selected) Color.White else C.Sub, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}
