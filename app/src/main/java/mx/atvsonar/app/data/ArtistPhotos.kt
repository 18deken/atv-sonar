package mx.atvsonar.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/** Un resultado posible para la foto de un artista. */
data class ArtistCandidate(val name: String, val imageUrl: String, val source: String, val id: String)

/**
 * Fotos de artistas descargadas de Spotify (o Deezer si no hay claves / no hay resultado).
 * Se guardan en files/artists/<hash>.jpg con un índice en files/artists.json.
 */
object ArtistPhotos {
    private class Entry(val file: String?, val source: String, val id: String, val time: Long, val manual: Boolean)

    private lateinit var dir: File
    private lateinit var indexFile: File
    private val index = HashMap<String, Entry>()
    private var loaded = false
    private val cache = LruCache<String, Bitmap>(60)
    private val gate = Semaphore(2)
    private val inFlight = HashSet<String>()
    private val _version = MutableStateFlow(0)
    /** Cambia cada vez que se guarda o quita una foto (para refrescar la interfaz). */
    val version: StateFlow<Int> = _version

    private const val RETRY_MS = 30L * 24 * 3600 * 1000

    fun key(name: String) = name.trim().lowercase()
    fun hash(name: String): String =
        MessageDigest.getInstance("SHA-1").digest(key(name).toByteArray()).joinToString("") { "%02x".format(it) }.take(16)

    @Synchronized
    private fun load(context: Context) {
        if (loaded) return
        dir = File(context.filesDir, "artists").apply { mkdirs() }
        indexFile = File(context.filesDir, "artists.json")
        runCatching {
            val o = JSONObject(indexFile.readText())
            o.keys().forEach { k ->
                val e = o.getJSONObject(k)
                index[k] = Entry(e.optString("file").ifEmpty { null }, e.optString("src"), e.optString("id"), e.optLong("t"), e.optBoolean("manual"))
            }
        }
        loaded = true
    }

    @Synchronized
    private fun saveIndex() {
        runCatching {
            val o = JSONObject()
            index.forEach { (k, e) -> o.put(k, JSONObject().put("file", e.file ?: "").put("src", e.source).put("id", e.id).put("t", e.time).put("manual", e.manual)) }
            indexFile.writeText(o.toString())
        }
    }

    /** Archivo de la foto si ya existe. */
    fun file(context: Context, name: String): File? {
        load(context)
        val e = synchronized(this) { index[key(name)] } ?: return null
        return e.file?.let { File(dir, it) }?.takeIf { it.exists() }
    }

    fun cached(name: String): Bitmap? = cache.get(key(name))

    fun bitmap(context: Context, name: String): Bitmap? {
        cache.get(key(name))?.let { return it }
        val f = file(context, name) ?: return null
        return BitmapFactory.decodeFile(f.path)?.also { cache.put(key(name), it) }
    }

    /** Descarga la foto si hace falta (respeta el interruptor de Ajustes y los «no encontrado» recientes). */
    suspend fun ensure(context: Context, name: String) {
        if (name.isBlank() || name == UNKNOWN_ARTIST || !Store.d.artistPhotos) return
        load(context)
        val k = key(name)
        val e = synchronized(this) { index[k] }
        if (e != null && (e.file != null || e.manual || System.currentTimeMillis() - e.time < RETRY_MS)) return
        synchronized(inFlight) { if (!inFlight.add(k)) return }
        try {
            gate.withPermit {
                val best = runCatching { candidates(name) }.getOrNull()
                    ?.firstOrNull { Matcher.sim(it.name, name) >= 0.85 }
                if (best == null) {
                    synchronized(this) { index[k] = Entry(null, "", "", System.currentTimeMillis(), false) }
                    saveIndex()
                } else {
                    val bytes = withContext(Dispatchers.IO) { runCatching { Http.bytes(best.imageUrl) }.getOrNull() }
                    if (bytes != null) save(context, name, bytes, best.source, best.id, manual = false)
                }
                delay(250)
            }
        } finally {
            synchronized(inFlight) { inFlight.remove(k) }
        }
    }

    /** Resultados de Spotify (si hay claves) y Deezer, para elegir a mano o automáticamente. */
    suspend fun candidates(name: String): List<ArtistCandidate> = withContext(Dispatchers.IO) {
        val out = ArrayList<ArtistCandidate>()
        if (Spotify.configured()) runCatching {
            val items = Spotify.api("/search?type=artist&limit=5&q=${Http.enc(name)}").optJSONObject("artists")?.optJSONArray("items")
            for (i in 0 until (items?.length() ?: 0)) {
                val a = items!!.getJSONObject(i)
                val img = a.optJSONArray("images")?.optJSONObject(0)?.optString("url").orEmpty()
                if (img.isNotBlank()) out += ArtistCandidate(a.optString("name"), img, "Spotify", a.optString("id"))
            }
        }
        runCatching {
            val arr = JSONObject(Http.get("https://api.deezer.com/search/artist?limit=5&q=${Http.enc(name)}")).optJSONArray("data")
            for (i in 0 until (arr?.length() ?: 0)) {
                val a = arr!!.getJSONObject(i)
                val img = a.optString("picture_xl").ifBlank { a.optString("picture_big") }
                // Deezer devuelve una imagen genérica cuando el artista no tiene foto
                if (img.isNotBlank() && !img.contains("/artist//")) out += ArtistCandidate(a.optString("name"), img, "Deezer", a.get("id").toString())
            }
        }
        // primero los que coinciden mejor con el nombre, Spotify antes que Deezer en empate
        out.sortedWith(compareByDescending<ArtistCandidate> { Matcher.sim(it.name, name) >= 0.85 }.thenBy { if (it.source == "Spotify") 0 else 1 })
    }

    /** Guarda una foto (de internet o de la galería), reducida a 600 px. */
    suspend fun save(context: Context, name: String, bytes: ByteArray, source: String, id: String, manual: Boolean): Boolean = withContext(Dispatchers.IO) {
        load(context)
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@withContext false
        val side = minOf(bmp.width, bmp.height)
        val square = Bitmap.createBitmap(bmp, (bmp.width - side) / 2, (bmp.height - side) / 2, side, side)
        val scaled = if (side > 600) Bitmap.createScaledBitmap(square, 600, 600, true) else square
        val fileName = hash(name) + ".jpg"
        val tmp = File(dir, "$fileName.tmp")
        tmp.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        tmp.renameTo(File(dir, fileName))
        synchronized(this@ArtistPhotos) { index[key(name)] = Entry(fileName, source, id, System.currentTimeMillis(), manual) }
        saveIndex()
        cache.put(key(name), scaled)
        File(context.cacheDir, "art/artist-${hash(name)}.jpg").delete()
        _version.value++
        true
    }

    /** Quita la foto y no la vuelve a buscar sola. */
    fun remove(context: Context, name: String) {
        load(context)
        val k = key(name)
        synchronized(this) {
            index[k]?.file?.let { File(dir, it).delete() }
            index[k] = Entry(null, "", "", System.currentTimeMillis(), manual = true)
        }
        saveIndex()
        cache.remove(k)
        _version.value++
    }

    /** Volver a permitir la búsqueda automática (p. ej. desde «Buscar fotos de todos»). */
    fun hasDecision(context: Context, name: String): Boolean {
        load(context)
        val e = synchronized(this) { index[key(name)] } ?: return false
        return e.file != null || e.manual
    }
}
