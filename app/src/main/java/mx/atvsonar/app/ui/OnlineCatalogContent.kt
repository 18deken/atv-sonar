package mx.atvsonar.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import mx.atvsonar.app.data.Innertube
import mx.atvsonar.app.data.InnertubeItem
import mx.atvsonar.app.online.OnlineAudioDownloads
import mx.atvsonar.app.online.YtDlpResolver
import mx.atvsonar.app.playback.PlayerConn

/** Búsqueda secundaria: catálogo de video (Innertube). */
@Composable
fun VideoCatalogContent(query: String, bottom: androidx.compose.ui.unit.Dp) {
    val context = LocalContext.current
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var selectedBrowseId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedTitle by rememberSaveable { mutableStateOf("") }
    var items by remember { mutableStateOf<List<InnertubeItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableStateOf(0) }
    var sectionId by rememberSaveable { mutableStateOf("FEmusic_home") }
    val normalizedQuery = query.trim()

    LaunchedEffect(normalizedQuery, selectedBrowseId, retry, sectionId) {
        loading = true
        error = null
        try {
            items = when {
                selectedBrowseId != null -> Innertube.browse(selectedBrowseId!!)
                normalizedQuery.isNotEmpty() -> Innertube.search(normalizedQuery)
                else -> Innertube.browse(sectionId)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            items = emptyList()
            error = e.message ?: "No se pudo cargar el catálogo"
        } finally {
            loading = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        if (selectedBrowseId != null) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                IconButton(onClick = { selectedBrowseId = null; selectedTitle = "" }) {
                    Icon(Icons.Rounded.ArrowBack, contentDescription = "Volver")
                }
                Text(selectedTitle, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        } else {
            Text(
                if (normalizedQuery.isBlank()) "Explorar videos" else "Resultados en video",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            )
            if (normalizedQuery.isBlank()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Inicio" to "FEmusic_home", "Explorar" to "FEmusic_explore", "Charts" to "FEmusic_charts", "Novedades" to "FEmusic_new_releases", "Géneros" to "FEmusic_moods_and_genres").forEach { (label, id) ->
                        Pill(label, sectionId == id, { sectionId = id; selectedBrowseId = null })
                    }
                }
            }
        }
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            error != null -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("No se pudo conectar", style = MaterialTheme.typography.titleMedium)
                    Text(error!!, color = C.Sub, style = MaterialTheme.typography.bodySmall)
                    Text("Toca para volver a intentar", color = C.Accent, modifier = Modifier.clickable { retry++ })
                }
            }
            items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No hay resultados disponibles.", color = C.Sub)
            }
            else -> LazyColumn(contentPadding = PaddingValues(bottom = bottom + 16.dp)) {
                items(items, key = { it.kind + ":" + it.id }) { item ->
                    OnlineCatalogRow(item, onDownload = {
                        val videoId = item.videoId
                        if (videoId != null) {
                            runCatching { OnlineAudioDownloads.enqueue(context, videoId, item.title) }
                                .onSuccess { app.say("Descarga añadida · mírala en Biblioteca › Descargas") }
                                .onFailure { app.say("No se pudo iniciar la descarga: ${it.message}") }
                        } else {
                            app.say("Este resultado no es una canción descargable.")
                        }
                    }) {
                        when {
                            item.browseId != null -> {
                                selectedBrowseId = item.browseId
                                selectedTitle = item.title
                            }
                            item.playlistId != null -> {
                                selectedBrowseId = "VL${item.playlistId}"
                                selectedTitle = item.title
                            }
                            item.videoId != null -> {
                                scope.launch {
                                    app.say("Preparando reproducción…")
                                    runCatching {
                                        YtDlpResolver.resolveYouTubeAudio(context, item.videoId!!, item.title, item.thumbnailUrl)
                                    }.onSuccess { track ->
                                        PlayerConn.playRemote(listOf(track), label = "Online")
                                        app.say("Reproduciendo: ${track.title}")
                                    }.onFailure {
                                        app.say("No se pudo resolver el audio: ${it.message}")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnlineCatalogRow(item: InnertubeItem, onDownload: () -> Unit, onClick: () -> Unit) {
    val icon = when (item.kind) {
        "Artista" -> Icons.Rounded.Person
        "Álbum" -> Icons.Rounded.Album
        "Playlist", "Colección", "Categoría" -> Icons.Rounded.PlaylistPlay
        else -> Icons.Rounded.MusicNote
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = C.Sub, modifier = Modifier.size(38.dp).padding(6.dp))
        Spacer(Modifier.size(10.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val detail = listOf(item.kind, item.subtitle).filter { it.isNotBlank() }.joinToString(" · ")
            Text(detail, style = MaterialTheme.typography.bodySmall, color = C.Sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (item.videoId != null) OnlinePlus(null, 24.dp, videoId = item.videoId, title = item.title)
    }
}
