package mx.atvsonar.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import mx.atvsonar.app.data.Http
import java.io.File
import java.security.MessageDigest

/**
 * Imágenes remotas (portadas de Deezer, miniaturas): se piden del tamaño justo,
 * se guardan en disco y en memoria, y se decodifican fuera del hilo principal.
 */
object RemoteImages {
    private val maxMem = (Runtime.getRuntime().maxMemory() / 6).toInt().coerceIn(16 shl 20, 96 shl 20)
    private val cache = object : LruCache<String, Bitmap>(maxMem) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    @OptIn(ExperimentalCoroutinesApi::class)
    private val io = Dispatchers.IO.limitedParallelism(6)
    @Volatile private var dir: File? = null

    fun init(context: Context) {
        if (dir == null) dir = File(context.cacheDir, "img").apply { mkdirs() }
    }

    /** Pide a Deezer el tamaño adecuado (sus URL llevan «1000x1000» o «250x250»). */
    fun sized(url: String, px: Int): String {
        if (!url.contains("dzcdn.net")) return url
        val target = when { px <= 120 -> 120; px <= 250 -> 250; px <= 500 -> 500; else -> 1000 }
        return url.replace(Regex("/\\d{2,4}x\\d{2,4}-"), "/${target}x$target-")
    }

    private fun key(url: String, px: Int) = "$px|$url"

    fun cached(url: String, px: Int): Bitmap? = cache.get(key(url, px))

    private fun diskFile(url: String): File? = dir?.let { d ->
        val h = MessageDigest.getInstance("MD5").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }
        File(d, h)
    }

    suspend fun load(url: String, px: Int): Bitmap? = cache.get(key(url, px)) ?: withContext(io) {
        cache.get(key(url, px))?.let { return@withContext it }
        runCatching {
            val f = diskFile(url)
            val bytes = if (f != null && f.length() > 0) f.readBytes() else Http.bytes(url).also { b ->
                if (f != null) runCatching { val t = File(f.path + ".tmp"); t.writeBytes(b); t.renameTo(f) }
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= px && bounds.outHeight / (sample * 2) >= px) sample *= 2
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            // a la medida exacta: menos memoria y dibujo más rápido al hacer scroll
            if (decoded != null && decoded.width > px * 1.3f) {
                val h = (decoded.height * px.toFloat() / decoded.width).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(decoded, px, h, true).also { if (it !== decoded) decoded.recycle() }
            } else decoded
        }.getOrNull()?.also { cache.put(key(url, px), it) }
    }

    /** Limpia el caché de disco si pasa de ~150 MB (se llama de vez en cuando). */
    fun trim() {
        val d = dir ?: return
        val files = d.listFiles()?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (f in files) { if (total < 150L shl 20) break; total -= f.length(); f.delete() }
    }
}

@Composable
fun RemoteImage(
    url: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(4.dp),
    placeholder: ImageVector = Icons.Rounded.MusicNote,
    seed: String = url.orEmpty(),
) {
    val px = with(LocalDensity.current) { size.roundToPx() }
    val src = remember(url, px) { url?.let { RemoteImages.sized(it, px) } }
    // al cambiar la URL (otra canción) se reinicia: nunca se queda la portada anterior
    val bmp by produceState(initialValue = src?.let { RemoteImages.cached(it, px) }, src, px) {
        value = src?.let { RemoteImages.cached(it, px) }
        if (src != null && value == null) value = RemoteImages.load(src, px)
    }
    val bg = remember(seed) { Brush.linearGradient(listOf(seedColor(seed).copy(alpha = .9f), Color(0xFF1A1A1A))) }
    Box(modifier.size(size).clip(shape).background(bg), contentAlignment = Alignment.Center) {
        val b = bmp
        if (b != null) Image(remember(b) { b.asImageBitmap() }, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Icon(placeholder, null, tint = Color.White.copy(alpha = .55f), modifier = Modifier.size(size * 0.42f))
    }
}
