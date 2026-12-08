package mx.atvsonar.app.ui

import androidx.compose.runtime.collectAsState
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.TextFields
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mx.atvsonar.app.data.Covers
import mx.atvsonar.app.data.ImageLink

/**
 * Pegar el link de una imagen, verla y usarla. Se usa en portadas (etiquetas), fotos de artistas y portadas de playlists.
 */
@Composable
fun ImageFromLinkDialog(onDismiss: () -> Unit, onImage: (ByteArray) -> Unit) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var url by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var bytes by remember { mutableStateOf<ByteArray?>(null) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }

    fun load() {
        if (url.isBlank() || loading) return
        loading = true; error = null; bytes = null; preview = null
        scope.launch {
            try {
                val b = ImageLink.fetch(url)
                val bmp = withContext(Dispatchers.Default) {
                    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(b, 0, b.size, o)
                    var sample = 1
                    while (o.outWidth / (sample * 2) >= 600) sample *= 2
                    BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inSampleSize = sample })
                }
                if (bmp == null) error = "El link no es una imagen" else { bytes = b; preview = bmp }
            } catch (e: ImageLink.LinkError) {
                error = e.message
            } catch (e: Exception) {
                error = "No se pudo descargar (revisa el link o tu conexión)"
            }
            loading = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss, containerColor = C.Sheet,
        title = { Text("Imagen desde un link") },
        text = {
            Column {
                OutlinedTextField(
                    url, { url = it; error = null }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("https://…") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onGo = { load() }),
                    trailingIcon = {
                        IconButton(onClick = { clipboard.getText()?.text?.trim()?.let { url = it; error = null; load() } }) {
                            Icon(Icons.Rounded.ContentPaste, "Pegar")
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = C.Accent, cursorColor = C.Accent),
                )
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(8.dp)).background(C.CardHi), contentAlignment = Alignment.Center) {
                    val p = preview
                    when {
                        loading -> CircularProgressIndicator(color = C.Accent)
                        p != null -> Image(p.asImageBitmap(), "Vista previa", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().height(200.dp))
                        error != null -> Text(error!!, color = C.Red, modifier = Modifier.padding(16.dp))
                        else -> Text("Pega el link de una imagen (o de una página que la tenga) y toca «Cargar».", color = C.Sub, fontSize = 13.sp, modifier = Modifier.padding(16.dp))
                    }
                }
                if (preview != null) Text("${preview!!.width} × ${preview!!.height}", color = C.Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            }
        },
        confirmButton = {
            if (bytes != null) TextButton({ onImage(bytes!!); onDismiss() }) { Text("Usar esta imagen", color = C.Accent, fontWeight = FontWeight.Bold) }
            else TextButton({ load() }, enabled = url.isNotBlank() && !loading) { Text("Cargar", color = C.Accent, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar", color = C.Sub) } },
    )
}

@Composable
fun PickRow(icon: ImageVector, text: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = C.Sub); Spacer(Modifier.width(16.dp)); Text(text)
    }
}

/** Cambiar la portada de una playlist o de «Tus me gusta». */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistCoverSheet(collKey: String, title: String) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val close = { app.coverFor = null }
    var link by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val hasCustom = remember(collKey) { Covers.file(ctx, collKey) != null }

    fun use(bytes: ByteArray) {
        scope.launch {
            busy = true
            val ok = Covers.save(ctx, collKey, bytes)
            busy = false
            app.say(if (ok) "Portada actualizada" else "No se pudo usar esa imagen")
            if (ok) close()
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val b = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() } }.getOrNull() }
            if (b != null) use(b) else app.say("No se pudo abrir la imagen")
        }
    }
    ModalBottomSheet(onDismissRequest = close, containerColor = C.Sheet) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 20.dp, vertical = 4.dp)) {
            Text("Portada de «$title»", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text("Se recorta en cuadrado. Solo cambia en SONAR.", color = C.Sub, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            if (busy) Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(20.dp), color = C.Accent, strokeWidth = 2.dp); Spacer(Modifier.width(12.dp)); Text("Guardando…", color = C.Sub)
            }
            PickRow(Icons.Rounded.Image, "Elegir de la galería") { runCatching { gallery.launch("image/*") } }
            PickRow(Icons.Rounded.Link, "Desde un link") { link = true }
            PickRow(androidx.compose.material.icons.Icons.Rounded.ImageSearch, "Buscar en línea") { search = true }
            // nombre de la playlist sobre la portada (se puede apagar por playlist)
            if (hasCustom && collKey.startsWith("playlist:")) {
                val store by mx.atvsonar.app.data.Store.data.collectAsState()
                val show = collKey !in store.coverNoTitle
                Row(
                    Modifier.fillMaxWidth().clickable { mx.atvsonar.app.data.Store.setCoverTitle(collKey, !show); Covers.renderLater(ctx, collKey) }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.TextFields, null, tint = C.Sub)
                    Spacer(Modifier.width(16.dp))
                    Text("Mostrar nombre en la portada", modifier = Modifier.weight(1f))
                    AccentSwitch(show) { v -> mx.atvsonar.app.data.Store.setCoverTitle(collKey, v); Covers.renderLater(ctx, collKey) }
                }
            }
            if (hasCustom) PickRow(Icons.Rounded.Delete, "Quitar portada (volver a la automática)") { Covers.remove(ctx, collKey); app.say("Portada quitada"); close() }
            Spacer(Modifier.height(8.dp))
        }
    }
    if (link) ImageFromLinkDialog({ link = false }) { use(it) }
    if (search) ImageSearchDialog(title, startTab = 2, onDismiss = { search = false }) { use(it) }
}
