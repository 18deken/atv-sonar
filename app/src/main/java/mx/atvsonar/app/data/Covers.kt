package mx.atvsonar.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Portadas propias de playlists (y de «Tus me gusta»), guardadas en files/covers/<clave>.jpg. */
object Covers {
    private val cache = LruCache<String, Bitmap>(30)
    private val colors = HashMap<String, Int>()
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version

    /** Clave de archivo a partir de la clave de colección («playlist:ab12», «liked»). */
    fun fileKey(collKey: String) = collKey.replace(Regex("[^A-Za-z0-9_-]"), "_")

    fun supports(collKey: String) = collKey == Keys.LIKED || collKey.startsWith("playlist:")

    private fun dir(context: Context) = File(context.filesDir, "covers").apply { mkdirs() }

    fun file(context: Context, collKey: String): File? =
        File(dir(context), fileKey(collKey) + ".jpg").takeIf { it.exists() && it.length() > 0 }

    fun cached(collKey: String): Bitmap? = cache.get(collKey)

    fun bitmap(context: Context, collKey: String): Bitmap? {
        cache.get(collKey)?.let { return it }
        val f = file(context, collKey) ?: return null
        return BitmapFactory.decodeFile(f.path)?.also { cache.put(collKey, it) }
    }

    fun color(context: Context, collKey: String): Int? {
        synchronized(colors) { colors[collKey]?.let { return it } }
        val b = bitmap(context, collKey) ?: return null
        val p = Palette.from(b).maximumColorCount(16).generate()
        val c = p.getDarkVibrantColor(p.getDominantColor(0xFF333333.toInt()))
        synchronized(colors) { colors[collKey] = c }
        return c
    }

    private fun orig(context: Context, collKey: String) = File(dir(context), fileKey(collKey) + ".orig.jpg")

    /** Recorta al centro en cuadrado, reduce a 800 px y guarda (con el nombre encima si es playlist). */
    suspend fun save(context: Context, collKey: String, bytes: ByteArray): Boolean = withContext(Dispatchers.IO) {
        val sq = squareJpeg(bytes, 800) ?: return@withContext false
        // se guarda la imagen original aparte para poder volver a escribir el nombre si cambia
        val o = orig(context, collKey)
        File(o.path + ".tmp").apply { writeBytes(sq); renameTo(o) }
        render(context, collKey)
    }

    /** Vuelve a armar la portada desde la original: con o sin el nombre de la playlist. */
    suspend fun render(context: Context, collKey: String): Boolean = withContext(Dispatchers.IO) {
        val o = orig(context, collKey)
        val f = File(dir(context), fileKey(collKey) + ".jpg")
        if (!o.exists()) {
            // portadas de versiones anteriores: la actual se vuelve la original
            if (!f.exists()) return@withContext false
            f.copyTo(o, overwrite = true)
        }
        val base = BitmapFactory.decodeFile(o.path) ?: return@withContext false
        val name = if (collKey.startsWith("playlist:") && collKey !in Store.d.coverNoTitle)
            Store.d.playlists.firstOrNull { "playlist:" + it.id == collKey }?.name else null
        val out = if (name.isNullOrBlank()) base else CoverTitle.draw(base, name)
        val bytes = java.io.ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
        val tmp = File(f.path + ".tmp")
        tmp.writeBytes(bytes)
        tmp.renameTo(f)
        cache.remove(collKey); synchronized(colors) { colors.remove(collKey) }
        File(context.cacheDir, "art/cover-${fileKey(collKey)}.jpg").delete()
        _version.value++
        true
    }

    private val bg = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    /** Lo mismo que [render], sin esperar (al renombrar o cambiar el interruptor). */
    fun renderLater(context: Context, collKey: String) {
        val app = context.applicationContext
        bg.launch { runCatching { render(app, collKey) } }
    }

    /** Una vez: a las portadas de playlist que ya existían se les pone el nombre (si está activado). */
    suspend fun migrate(context: Context) = withContext(Dispatchers.IO) {
        Store.d.playlists.forEach { p ->
            val key = "playlist:" + p.id
            if (file(context, key) != null && !orig(context, key).exists()) runCatching { render(context, key) }
        }
    }

    fun remove(context: Context, collKey: String) {
        orig(context, collKey).delete()
        File(dir(context), fileKey(collKey) + ".jpg").delete()
        cache.remove(collKey); synchronized(colors) { colors.remove(collKey) }
        _version.value++
    }

    fun squareJpeg(bytes: ByteArray, max: Int): ByteArray? {
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val side = minOf(bmp.width, bmp.height)
        val sq = Bitmap.createBitmap(bmp, (bmp.width - side) / 2, (bmp.height - side) / 2, side, side)
        val out = if (side > max) Bitmap.createScaledBitmap(sq, max, max, true) else sq
        return java.io.ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    }
}

/** Escribe el nombre de la playlist abajo de la portada: blanco, en negritas y con sombra negra. */
object CoverTitle {
    fun draw(src: Bitmap, title: String): Bitmap {
        val w = src.width.toFloat(); val h = src.height.toFloat()
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val c = android.graphics.Canvas(out)
        // un degradado muy suave para que se lea aunque la imagen sea clara abajo
        val grad = android.graphics.Paint().apply {
            shader = android.graphics.LinearGradient(0f, h * .55f, 0f, h, 0x00000000, 0x80000000.toInt(), android.graphics.Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, h * .55f, w, h, grad)
        val pad = w * .065f
        val paint = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
            setShadowLayer(w * .02f, 0f, w * .007f, 0xE6000000.toInt())
        }
        // se achica hasta que quepa en dos líneas
        var size = w * .11f
        var layout: android.text.StaticLayout
        while (true) {
            paint.textSize = size
            layout = android.text.StaticLayout.Builder.obtain(title, 0, title.length, paint, (w - 2 * pad).toInt())
                .setMaxLines(2).setEllipsize(android.text.TextUtils.TruncateAt.END).setLineSpacing(0f, .92f).setIncludePad(false).build()
            val cut = (0 until layout.lineCount).any { layout.getEllipsisCount(it) > 0 }
            if (!cut || size <= w * .062f) break
            size *= .9f
        }
        c.save()
        c.translate(pad, h - pad - layout.height)
        layout.draw(c)
        c.restore()
        return out
    }
}

/** Descarga una imagen desde un link. Si el link es de una página, usa su imagen principal (og:image). */
object ImageLink {
    class LinkError(msg: String) : Exception(msg)

    private const val MAX = 15 * 1024 * 1024

    suspend fun fetch(link: String): ByteArray = withContext(Dispatchers.IO) {
        val url = link.trim()
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) throw LinkError("El link debe empezar con http:// o https://")
        val (type, body) = get(url)
        if (isImage(type, body)) return@withContext body
        // ¿una página? buscar og:image / twitter:image
        val html = String(body, Charsets.UTF_8)
        val img = Regex("""<meta[^>]+(?:property|name)=["'](?:og:image|twitter:image)(?::url)?["'][^>]*content=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)
            ?: Regex("""<meta[^>]+content=["']([^"']+)["'][^>]*(?:property|name)=["'](?:og:image|twitter:image)["']""", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)
            ?: throw LinkError("El link no es una imagen")
        val abs = URL(URL(url), img.replace("&amp;", "&")).toString()
        val (t2, b2) = get(abs)
        if (!isImage(t2, b2)) throw LinkError("El link no es una imagen")
        b2
    }

    private fun isImage(type: String, body: ByteArray): Boolean {
        if (type.startsWith("image/")) return true
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(body, 0, body.size, o)
        return o.outWidth > 0
    }

    private fun get(url: String): Pair<String, ByteArray> {
        val c = try {
            (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 12_000; readTimeout = 20_000; instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) Sonar/1.0")
            }
        } catch (e: Exception) { throw LinkError("Link no válido") }
        try {
            val code = c.responseCode
            if (code !in 200..299) throw LinkError("No se pudo descargar (el servidor respondió $code)")
            if (c.contentLength > MAX) throw LinkError("La imagen es demasiado grande")
            val bytes = c.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(1 shl 16)
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > MAX) throw LinkError("La imagen es demasiado grande")
                }
                out.toByteArray()
            }
            return (c.contentType ?: "").lowercase() to bytes
        } catch (e: LinkError) { throw e
        } catch (e: java.io.IOException) { throw LinkError("No se pudo descargar (revisa el link o tu conexión)")
        } finally { c.disconnect() }
    }
}

/** Canciones que se agregaron solas al terminar la fila (para mostrar «Mezcla de tu biblioteca»). */
object Autoplay {
    val ids: MutableSet<Long> = java.util.Collections.synchronizedSet(HashSet())
    const val LABEL = "Mezcla de tu biblioteca"

    /** Una canción al azar de toda la biblioteca que no esté en la fila ni haya sonado hace poco. */
    fun pick(inQueue: Set<Long>): Song? {
        val all = Library.state.value.songs
        if (all.isEmpty()) return null
        val recent = Store.d.lastPlayedSong.entries.sortedByDescending { it.value }.take(50).map { it.key }.toSet()
        return all.filter { it.id !in inQueue && it.id !in recent }.randomOrNull()
            ?: all.filter { it.id !in inQueue }.randomOrNull()
            ?: all.random()
    }
}
