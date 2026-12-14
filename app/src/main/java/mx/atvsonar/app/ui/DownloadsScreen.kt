package mx.atvsonar.app.ui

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.work.WorkInfo
import kotlinx.coroutines.launch
import mx.atvsonar.app.data.Library
import mx.atvsonar.app.online.DownloadEntry
import mx.atvsonar.app.online.OnlineAudioDownloads
import mx.atvsonar.app.online.YtDlpRuntime

/** Pestaña «Descargas»: cola, progreso, errores y estado del motor yt-dlp. */
@Composable
fun DownloadsScreen() {
    val ctx = LocalContext.current
    val app = LocalApp.current
    val bottom = LocalBottomPad.current
    val scope = rememberCoroutineScope()
    val entries by remember { OnlineAudioDownloads.observe(ctx.applicationContext) }.collectAsState(initial = emptyList())
    val engine by YtDlpRuntime.state.collectAsState()
    var detailOf by remember { mutableStateOf<DownloadEntry?>(null) }

    // Cuando termina una descarga, se reescanea para que aparezca en la biblioteca
    val done = entries.count { it.state == WorkInfo.State.SUCCEEDED }
    LaunchedEffect(done) { if (done > 0) Library.rescan(ctx) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { app.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Atrás") }
            Text("Descargas", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (entries.any { it.state.isFinished }) {
                TextButton(onClick = { OnlineAudioDownloads.clearFinished(ctx) }) { Text("Limpiar", color = C.Sub) }
            }
            if (entries.any { !it.state.isFinished }) {
                TextButton(onClick = { OnlineAudioDownloads.cancelAll(ctx) }) { Text("Cancelar todo", color = C.Red) }
            }
        }

        // Estado del motor
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(10.dp)).background(C.Card).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Motor yt-dlp", fontWeight = FontWeight.SemiBold)
                Text(
                    engine.message ?: engine.version?.let { "Versión $it" } ?: "Se prepara al primer uso",
                    color = C.Sub, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            if (engine.busy) CircularProgressIndicator(Modifier.size(22.dp), color = C.Accent, strokeWidth = 2.dp)
            else IconButton(onClick = {
                scope.launch {
                    runCatching { YtDlpRuntime.update(ctx) }
                        .onSuccess { app.say("yt-dlp: $it") }
                        .onFailure { app.say("No se pudo actualizar: ${it.message?.take(80)}") }
                }
            }) { Icon(Icons.Rounded.SystemUpdate, "Actualizar yt-dlp", tint = C.Accent) }
        }

        if (entries.isEmpty()) {
            Box(Modifier.fillMaxSize()) {
                CenterMessage(
                    "Sin descargas",
                    "Toca + en cualquier canción en línea (en listas o en el reproductor) para descargarla. Los archivos se guardan en Música/Sonar/Online con sus datos y portada.",
                )
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = bottom + 16.dp)) {
                items(entries, key = { it.workId }) { e ->
                    DownloadRow(
                        e,
                        onCancel = { OnlineAudioDownloads.cancel(ctx, e.videoId) },
                        onRetry = { OnlineAudioDownloads.enqueue(ctx, e.videoId, e.title); app.say("Reintentando: ${e.title}") },
                        onDetail = { detailOf = e },
                    )
                }
            }
        }
    }

    detailOf?.let { e ->
        AlertDialog(
            onDismissRequest = { detailOf = null },
            confirmButton = { TextButton(onClick = { detailOf = null }) { Text("Cerrar", color = C.Accent) } },
            title = { Text(e.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                SelectionContainer {
                    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                        e.error?.let { Text(it, fontWeight = FontWeight.SemiBold, color = C.Red) ; Spacer(Modifier.size(8.dp)) }
                        e.savedAs?.let { Text("Guardado en:\n$it") }
                        if (e.detail.isNotBlank()) Text(e.detail, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = C.Sub)
                    }
                }
            },
            containerColor = C.Sheet,
        )
    }
}

@Composable
private fun DownloadRow(e: DownloadEntry, onCancel: () -> Unit, onRetry: () -> Unit, onDetail: () -> Unit) {
    val (icon, tint) = when (e.state) {
        WorkInfo.State.SUCCEEDED -> Icons.Rounded.CheckCircle to C.Accent
        WorkInfo.State.FAILED -> Icons.Rounded.ErrorOutline to C.Red
        WorkInfo.State.RUNNING -> Icons.Rounded.Downloading to C.Text
        WorkInfo.State.CANCELLED -> Icons.Rounded.Close to C.Dim
        else -> Icons.Rounded.Schedule to C.Sub
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onDetail).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(e.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp)
            if (e.state == WorkInfo.State.RUNNING) {
                if (e.progress > 0) LinearProgressIndicator(progress = { e.progress / 100f }, color = C.Accent, trackColor = C.CardHi, modifier = Modifier.fillMaxWidth())
                else LinearProgressIndicator(color = C.Accent, trackColor = C.CardHi, modifier = Modifier.fillMaxWidth())
            }
            Text(
                when (e.state) {
                    WorkInfo.State.ENQUEUED -> "En cola (esperando conexión)"
                    WorkInfo.State.BLOCKED -> "En cola"
                    WorkInfo.State.RUNNING -> e.detail.ifBlank { "${e.progress}%" }
                    WorkInfo.State.SUCCEEDED -> "Listo · Música/Sonar/Online"
                    WorkInfo.State.FAILED -> "Error: ${e.error ?: "desconocido"} · toca para ver detalle"
                    WorkInfo.State.CANCELLED -> "Cancelada"
                },
                color = if (e.state == WorkInfo.State.FAILED) C.Red else C.Sub,
                fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        when {
            !e.state.isFinished -> IconButton(onClick = onCancel) { Icon(Icons.Rounded.Close, "Cancelar", tint = C.Sub) }
            e.state == WorkInfo.State.FAILED || e.state == WorkInfo.State.CANCELLED ->
                IconButton(onClick = onRetry) { Icon(Icons.Rounded.Refresh, "Reintentar", tint = C.Accent) }
        }
    }
}
