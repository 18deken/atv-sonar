package mx.atvsonar.app.data

import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import com.kyant.taglib.Picture
import com.kyant.taglib.TagLib
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/** Etiquetas de un archivo, como las ve/edita el usuario. */
data class TagData(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val albumArtist: String = "",
    val year: String = "",
    val track: String = "",
    val disc: String = "",
    val genre: String = "",
) {
    val isEmpty get() = title.isBlank() && artist.isBlank() && album.isBlank()

    fun toJson() = JSONObject().put("t", title).put("a", artist).put("al", album).put("aa", albumArtist)
        .put("y", year).put("n", track).put("d", disc).put("g", genre)

    companion object {
        fun fromJson(o: JSONObject) = TagData(
            o.optString("t"), o.optString("a"), o.optString("al"), o.optString("aa"),
            o.optString("y"), o.optString("n"), o.optString("d"), o.optString("g"),
        )

        fun fromMap(m: Map<String, Array<String>>): TagData {
            fun g(k: String) = m[k]?.firstOrNull { it.isNotBlank() }?.trim().orEmpty()
            return TagData(
                title = g("TITLE"),
                artist = m["ARTIST"]?.filter { it.isNotBlank() }?.joinToString(", ")?.trim().orEmpty(),
                album = g("ALBUM"),
                albumArtist = g("ALBUMARTIST"),
                year = g("DATE").take(4).takeIf { it.all(Char::isDigit) } ?: g("DATE"),
                track = g("TRACKNUMBER").substringBefore('/'),
                disc = g("DISCNUMBER").substringBefore('/'),
                genre = g("GENRE"),
            )
        }
    }
}

/** Qué cambiar en un archivo. cover: null = no tocar; vacío = quitar. */
data class TagEdit(
    val song: Song, val tags: TagData?, val cover: ByteArray? = null, val coverMime: String = "image/jpeg",
    val lyrics: String? = null, // null = no tocar; vacío = quitar
)

/**
 * Lector propio de etiquetas (TagLib). MediaStore no lee las etiquetas de WAV/AIFF en muchos teléfonos,
 * así que esos archivos (y los que MediaStore deja sin artista) se leen aquí, con caché en disco.
 */
object TagReader {
    private lateinit var file: File
    private val cache = HashMap<Long, Pair<String, TagData>>() // id -> (firma, etiquetas)
    private var loaded = false
    private var dirty = false

    private val ownExt = setOf("wav", "wave", "aif", "aiff", "aifc", "dsf", "wv", "ape", "tta", "mka")

    fun needsOwnReader(path: String, mime: String, artist: String, title: String): Boolean {
        val ext = path.substringAfterLast('.', "").lowercase()
        if (ext in ownExt || mime.contains("wav") || mime.contains("aiff")) return true
        val base = path.substringAfterLast('/').substringBeforeLast('.')
        return artist == UNKNOWN_ARTIST && (title.isBlank() || title == base)
    }

    @Synchronized
    private fun load(context: Context) {
        if (loaded) return
        file = File(context.filesDir, "tagcache.json")
        runCatching {
            val o = JSONObject(file.readText())
            o.keys().forEach { k -> val e = o.getJSONObject(k); cache[k.toLong()] = e.getString("sig") to TagData.fromJson(e.getJSONObject("tags")) }
        }
        loaded = true
    }

    @Synchronized
    fun saveIfDirty() {
        if (!dirty || !loaded) return
        runCatching {
            val o = JSONObject()
            cache.forEach { (id, v) -> o.put(id.toString(), JSONObject().put("sig", v.first).put("tags", v.second.toJson())) }
            file.writeText(o.toString())
        }
        dirty = false
    }

    @Synchronized
    fun invalidate(ids: Collection<Long>) { ids.forEach { cache.remove(it) }; dirty = true }

    /** Devuelve las etiquetas leídas del archivo (con caché por fecha y tamaño). */
    fun read(context: Context, id: Long, sig: String): TagData? {
        load(context)
        synchronized(this) { cache[id]?.let { if (it.first == sig) return it.second } }
        val tags = readNow(context, ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)) ?: TagData()
        synchronized(this) { cache[id] = sig to tags; dirty = true }
        return tags
    }

    fun readNow(context: Context, uri: Uri): TagData? = runCatching {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            TagLib.getMetadata(pfd.dup().detachFd(), false)?.let { TagData.fromMap(it.propertyMap) }
        }
    }.getOrNull()

    fun cover(context: Context, songId: Long): ByteArray? = runCatching {
        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, songId)
        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd -> TagLib.getFrontCover(pfd.dup().detachFd())?.data }
    }.getOrNull()
}

/** Pide al sistema permiso para modificar archivos de otros (Android 10+) o el permiso de almacenamiento (Android 6–9). */
interface WriteAccess {
    suspend fun ask(sender: IntentSender): Boolean
    suspend fun askLegacyPermission(): Boolean
}

object TagWriter {
    sealed interface Result {
        data class Done(val ok: Int, val failed: List<String>) : Result
        data object Cancelled : Result
    }

    suspend fun saveAll(context: Context, access: WriteAccess, edits: List<TagEdit>, progress: (Int, Int) -> Unit = { _, _ -> }): Result {
        if (edits.isEmpty()) return Result.Done(0, emptyList())
        val cr = context.contentResolver
        when {
            Build.VERSION.SDK_INT >= 30 -> {
                val sender = MediaStore.createWriteRequest(cr, edits.map { it.song.uri }).intentSender
                if (!access.ask(sender)) return Result.Cancelled
            }
            Build.VERSION.SDK_INT < 29 -> {
                val p = android.Manifest.permission.WRITE_EXTERNAL_STORAGE
                if (context.checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED && !access.askLegacyPermission()) return Result.Cancelled
            }
        }
        var ok = 0
        val failed = ArrayList<String>()
        val paths = ArrayList<String>()
        edits.forEachIndexed { i, e ->
            progress(i, edits.size)
            var done = runCatching { withContext(Dispatchers.IO) { writeOne(context, e) } }
            // Android 10: el permiso se pide archivo por archivo
            val err = done.exceptionOrNull()
            if (Build.VERSION.SDK_INT == 29 && err is RecoverableSecurityException) {
                if (access.ask(err.userAction.actionIntent.intentSender)) done = runCatching { withContext(Dispatchers.IO) { writeOne(context, e) } }
            }
            if (done.isSuccess) { ok++; if (e.song.path.isNotEmpty()) paths += e.song.path } else failed += e.song.title
        }
        progress(edits.size, edits.size)
        TagReader.invalidate(edits.map { it.song.id })
        TagReader.saveIfDirty()
        ArtLoader.clearAll()
        if (paths.isNotEmpty()) MediaScannerConnection.scanFile(context, paths.toTypedArray(), null, null)
        Library.rescan(context, debounceMs = 1500)
        return Result.Done(ok, failed)
    }

    /**
     * Escribe sobre una copia temporal, la verifica y luego reemplaza el contenido del original.
     * Así un fallo de TagLib nunca deja el archivo original a medias.
     */
    private fun writeOne(context: Context, e: TagEdit) {
        val cr = context.contentResolver
        val uri = e.song.uri
        val tmp = File(context.cacheDir, "tag-${e.song.id}.tmp")
        try {
            cr.openInputStream(uri)!!.use { input -> tmp.outputStream().use { input.copyTo(it, 1 shl 16) } }
            ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_WRITE).use { pfd ->
                val current = TagLib.getMetadata(pfd.dup().detachFd(), false)?.propertyMap ?: HashMap()
                val map = HashMap<String, Array<String>>(current)
                fun put(k: String, v: String) { if (v.isBlank()) map.remove(k) else map[k] = arrayOf(v.trim()) }
                e.tags?.let { t ->
                    put("TITLE", t.title)
                    put("ARTIST", t.artist)
                    put("ALBUM", t.album)
                    put("ALBUMARTIST", t.albumArtist)
                    put("DATE", t.year)
                    put("TRACKNUMBER", t.track)
                    put("DISCNUMBER", t.disc)
                    put("GENRE", t.genre)
                }
                e.lyrics?.let { put("LYRICS", it) }
                check(TagLib.savePropertyMap(pfd.dup().detachFd(), map)) { "TagLib no pudo guardar" }
                if (e.cover != null) {
                    val pics = if (e.cover.isEmpty()) emptyArray() else arrayOf(Picture(e.cover, "", "Front Cover", e.coverMime))
                    check(TagLib.savePictures(pfd.dup().detachFd(), pics)) { "TagLib no pudo guardar la portada" }
                }
                // verificación: el archivo sigue legible y trae el título nuevo
                val back = TagLib.getMetadata(pfd.dup().detachFd(), false)?.propertyMap
                check(back != null && (e.tags == null || e.tags.title.isBlank() || back["TITLE"]?.firstOrNull() == e.tags.title.trim())) { "verificación falló" }
            }
            check(tmp.length() > 0)
            // "wt" trunca; en algunos Android 10 "w" no lo hace
            cr.openOutputStream(uri, "wt")!!.use { out -> tmp.inputStream().use { it.copyTo(out, 1 shl 16) } }
        } finally {
            tmp.delete()
        }
    }
}
