package mx.atvsonar.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import mx.atvsonar.app.data.ImageLink
import mx.atvsonar.app.data.ImageSearch
import mx.atvsonar.app.data.ImgHit

/**
 * Buscar una imagen en línea: portadas de álbum, fotos de artistas o imágenes de libre uso.
 * [startTab]: 0 portadas, 1 artistas, 2 imágenes.
 */
@Composable
fun ImageSearchDialog(initialQuery: String, startTab: Int, onDismiss: () -> Unit, onImage: (ByteArray) -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var q by remember { mutableStateOf(initialQuery.trim()) }
    var tab by remember { mutableIntStateOf(startTab) }
    var hits by remember { mutableStateOf<List<ImgHit>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<ImgHit?>(null) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(q, tab) {
        hits = null; error = null
        if (q.isBlank()) { hits = emptyList(); return@LaunchedEffect }
        delay(350)
        try {
            hits = when (tab) { 0 -> ImageSearch.covers(q); 1 -> ImageSearch.artists(q); else -> ImageSearch.images(q) }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { error = "No se pudo buscar: ${e.message ?: "sin conexión"}" }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(C.Bg).statusBarsPadding().navigationBarsPadding()) {
            val pv = preview
            if (pv != null) {
                // vista previa grande antes de usarla
                Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ preview = null }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Volver") }
                    Text("Vista previa", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                }
                BoxWithConstraints(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                    RemoteImage(pv.full, minOf(maxWidth, 360.dp), shape = RoundedCornerShape(8.dp), placeholder = Icons.Rounded.Image, seed = pv.label)
                }
                Text(pv.label, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 20.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (pv.credit.isNotBlank()) Text(pv.credit, color = C.Sub, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp))
                Text("Se recorta en cuadrado.", color = C.Dim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
                Spacer(Modifier.weight(1f))
                Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                    if (busy) CircularProgressIndicator(color = C.Accent)
                    else AccentButton("Usar esta imagen", {
                        busy = true
                        scope.launch {
                            try { onImage(ImageLink.fetch(pv.full)); onDismiss() }
                            catch (e: CancellationException) { throw e }
                            catch (e: Exception) { app.say(e.message ?: "No se pudo descargar la imagen") }
                            finally { busy = false }
                        }
                    })
                }
                return@Column
            }

            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onDismiss) { Icon(Icons.Rounded.Close, "Cerrar") }
                Text("Buscar imagen en línea", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
            OutlinedTextField(
                q, { q = it }, singleLine = true, label = { Text("Buscar") },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = C.Accent, cursorColor = C.Accent),
            )
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Portadas", "Artistas", "Imágenes").forEachIndexed { i, t -> Pill(t, tab == i, { tab = i }) }
            }
            if (tab == 2) Text("Imágenes de dominio público o con licencia Creative Commons (Openverse).", color = C.Dim, fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
            Box(Modifier.fillMaxSize()) {
                val h = hits
                when {
                    error != null -> CenterMessage("Sin resultados", error!!)
                    h == null -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = C.Accent)
                    h.isEmpty() -> CenterMessage("Sin resultados", "Prueba con otras palabras o en otra pestaña.")
                    else -> LazyVerticalGrid(GridCells.Fixed(3), contentPadding = PaddingValues(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(h, key = { it.full }) { hit ->
                            Column(Modifier.clickable { preview = hit }) {
                                BoxWithConstraints(Modifier.fillMaxWidth()) {
                                    RemoteImage(hit.thumb, maxWidth, shape = RoundedCornerShape(6.dp), placeholder = Icons.Rounded.Image, seed = hit.label)
                                }
                                Text(hit.label, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = C.Sub, modifier = Modifier.padding(top = 3.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
