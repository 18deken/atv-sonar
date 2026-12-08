package mx.atvsonar.app.data

import android.content.Context
import com.kyant.taglib.TagLib
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.abs

data class LyricLine(val timeMs: Long, val text: String)

/** Una letra lista para mostrar. source: lrclib | musixmatch | embedded | custom | none */
data class Lyrics(
    val source: String,
    val label: String,       // texto para el usuario: «LRCLIB · sincronizada», «Incrustada en el archivo»…
    val raw: String,         // LRC o texto simple
    val synced: Boolean,
    val ref: String = "",    // id en la fuente (p. ej. id de LRCLIB)
) {
    val lines: List<LyricLine> by lazy { if (synced) Lrc.parse(raw) else raw.lines().map { LyricLine(-1, it.trim()) } }
    val preview: String get() = Lrc.plain(raw).lines().filter { it.isNotBlank() }.take(3).joinToString("\n")
}

/** Lectura y escritura del formato LRC ([mm:ss.xx] texto). */
object Lrc {
    private val stamp = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val offsetTag = Regex("""\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)

    fun isSynced(raw: String) = raw.lines().count { stamp.containsMatchIn(it) } >= 2

    fun parse(raw: String): List<LyricLine> {
        val offset = offsetTag.find(raw)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val out = ArrayList<LyricLine>()
        for (line in raw.lines()) {
            val stamps = stamp.findAll(line).toList()
            if (stamps.isEmpty()) continue
            val text = line.substring(stamps.last().range.last + 1).trim()
            for (m in stamps) {
                val (mm, ss, frac) = m.destructured
                val ms = when (frac.length) { 0 -> 0L; 1 -> frac.toLong() * 100; 2 -> frac.toLong() * 10; else -> frac.take(3).toLong() }
                // en LRC un offset positivo adelanta la letra
                out += LyricLine((mm.toLong() * 60_000 + ss.toLong() * 1000 + ms - offset).coerceAtLeast(0), text)
            }
        }
        return out.sortedBy { it.timeMs }
    }

    fun stampOf(ms: Long): String {
        val t = ms.coerceAtLeast(0)
        return "[%02d:%02d.%02d]".format(t / 60_000, (t / 1000) % 60, (t % 1000) / 10)
    }

    fun format(lines: List<LyricLine>) = lines.joinToString("\n") { stampOf(it.timeMs) + " " + it.text }

    /** Mueve todos los tiempos (ms positivos = la letra aparece más tarde). */
    fun shift(raw: String, ms: Long): String = format(parse(raw).map { it.copy(timeMs = (it.timeMs + ms).coerceAtLeast(0)) })

    /** Solo el texto, sin marcas de tiempo ni etiquetas [ar:] etc. */
    fun plain(raw: String): String = raw.lines()
        .filterNot { it.trim().matches(Regex("""\[[a-zA-Z]+:.*]""")) }
        .joinToString("\n") { stamp.replace(it, "").trim() }
        .trim()
}

/** Busca, guarda y recuerda la letra elegida para cada canción. */
object LyricsRepo {
    private lateinit var lyricsDir: File
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version
    private const val RETRY_MS = 14L * 24 * 3600 * 1000

    private fun dir(context: Context): File {
        if (!::lyricsDir.isInitialized) lyricsDir = File(context.filesDir, "lyrics").apply { mkdirs() }
        return lyricsDir
    }

    private fun file(context: Context, id: Long) = File(dir(context), "$id.json")

    private fun readSaved(context: Context, id: Long): JSONObject? = runCatching { JSONObject(file(context, id).readText()) }.getOrNull()

    private fun write(context: Context, id: Long, l: Lyrics?, manual: Boolean) {
        val o = JSONObject().put("manual", manual).put("t", System.currentTimeMillis())
        if (l != null) o.put("source", l.source).put("label", l.label).put("raw", l.raw).put("synced", l.synced).put("ref", l.ref)
        else o.put("source", "none")
        runCatching { file(context, id).writeText(o.toString()) }
    }

    private fun fromJson(o: JSONObject): Lyrics? =
        if (o.optString("source") == "none" || o.optString("raw").isBlank()) null
        else Lyrics(o.getString("source"), o.optString("label"), o.getString("raw"), o.optBoolean("synced"), o.optString("ref"))

    /** La letra de la canción: la elegida/guardada, o la mejor que se encuentre (en este orden: sincronizada en línea, incrustada, texto en línea). */
    suspend fun get(context: Context, song: Song): Lyrics? = withContext(Dispatchers.IO) {
        val saved = readSaved(context, song.id)
        if (saved != null) {
            val manual = saved.optBoolean("manual")
            val l = fromJson(saved)
            if (l != null || manual) return@withContext l
            // «no encontrada» automática: reintentar después de un tiempo
            if (System.currentTimeMillis() - saved.optLong("t") < RETRY_MS) return@withContext embedded(context, song)
        }
        val emb = embedded(context, song)
        netFailed = false
        val online = if (Store.d.lyricsOnline) runCatching { bestOnline(song) }.getOrNull() else null
        val pick = when {
            online != null && online.synced -> online
            emb != null && emb.synced -> emb
            online != null -> online
            else -> emb
        }
        // solo se guardan en caché las de internet (la incrustada se vuelve a leer del archivo)
        // sin internet no se guarda «no encontrada», para volver a intentar luego
        if (pick != null && pick.source != "embedded") write(context, song.id, pick, manual = false)
        else if (pick == null && !netFailed && Store.d.lyricsOnline) write(context, song.id, null, manual = false)
        pick
    }

    /** Todas las opciones disponibles, para el selector «Fuente». */
    suspend fun candidates(context: Context, song: Song): List<Lyrics> = withContext(Dispatchers.IO) {
        val out = ArrayList<Lyrics>()
        embedded(context, song)?.let { out += it }
        if (Store.d.lyricsOnline) {
            runCatching { lrclibSearch(song) }.getOrNull()?.let { out += it }
            if (Store.d.mxmKey.isNotBlank()) runCatching { musixmatch(song) }.getOrNull()?.let { out += it }
        }
        readSaved(context, song.id)?.let { fromJson(it) }?.takeIf { it.source == "custom" }?.let { out.add(0, it) }
        out.distinctBy { it.source + it.ref + it.raw.hashCode() }
    }

    fun choose(context: Context, song: Song, l: Lyrics?) {
        write(context, song.id, l, manual = true)
        _version.value++
    }

    fun saveCustom(context: Context, song: Song, raw: String) {
        val synced = Lrc.isSynced(raw)
        write(context, song.id, Lyrics("custom", "Editada por ti" + if (synced) " · sincronizada" else "", raw.trim(), synced), manual = true)
        _version.value++
    }

    fun forget(context: Context, ids: Collection<Long>) { ids.forEach { file(context, it).delete() }; _version.value++ }

    // ---------- fuentes ----------

    fun embedded(context: Context, song: Song): Lyrics? {
        val tag = runCatching {
            context.contentResolver.openFileDescriptor(song.uri, "r")?.use { pfd ->
                TagLib.getMetadata(pfd.dup().detachFd(), false)?.propertyMap?.get("LYRICS")?.firstOrNull { it.isNotBlank() }
            }
        }.getOrNull()
        // .lrc con el mismo nombre junto al audio (si Android deja leerlo)
        val side = if (tag.isNullOrBlank() && song.path.isNotEmpty()) runCatching {
            File(song.path.substringBeforeLast('.') + ".lrc").takeIf { it.canRead() }?.readText()
        }.getOrNull() else null
        val raw = (tag ?: side)?.replace("\r\n", "\n")?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val synced = Lrc.isSynced(raw)
        val label = (if (tag != null) "Incrustada en el archivo" else "Archivo .lrc") + if (synced) " · sincronizada" else ""
        return Lyrics("embedded", label, raw, synced)
    }

    private fun query(song: Song) = Matcher.queryFor(song)

    private fun lrclibItem(o: JSONObject): Lyrics? {
        if (o.optBoolean("instrumental")) return Lyrics("lrclib", "LRCLIB · instrumental", "♪ Instrumental ♪", false, o.opt("id")?.toString().orEmpty())
        val synced = o.optString("syncedLyrics").takeIf { it != "null" && it.isNotBlank() }
        val plain = o.optString("plainLyrics").takeIf { it != "null" && it.isNotBlank() }
        val raw = synced ?: plain ?: return null
        val who = "${o.optString("artistName")} – ${o.optString("trackName")}"
        val dur = o.optDouble("duration", 0.0).toLong().let { if (it > 0) " (${formatDuration(it * 1000)})" else "" }
        return Lyrics("lrclib", "LRCLIB · " + (if (synced != null) "sincronizada" else "sin tiempos") + " · $who$dur", raw.trim(), synced != null, o.opt("id")?.toString().orEmpty())
    }

    @Volatile private var netFailed = false
    private fun <T> net(block: () -> T): T? = try { block() } catch (e: java.io.IOException) { netFailed = true; null } catch (e: Exception) { null }

    private val ua = mapOf("User-Agent" to "Sonar/1.0 (Android; reproductor local)")

    private fun bestOnline(song: Song): Lyrics? {
        val q = query(song)
        val sec = song.durationMs / 1000
        // 1) coincidencia exacta (LRCLIB acepta ±2 s de diferencia en la duración)
        val exact = net {
            val url = "https://lrclib.net/api/get?track_name=${Http.enc(q.title)}&artist_name=${Http.enc(q.artist)}" +
                (if (q.album.isNotBlank()) "&album_name=${Http.enc(q.album)}" else "") + (if (sec > 0) "&duration=$sec" else "")
            lrclibItem(JSONObject(Http.get(url, ua)))
        }
        if (exact != null && exact.synced) return exact
        // 2) Musixmatch oficial, si el usuario puso su clave
        val mxm = if (Store.d.mxmKey.isNotBlank()) runCatching { musixmatch(song) }.getOrNull()?.firstOrNull { it.synced } else null
        if (mxm != null) return mxm
        // 3) búsqueda en LRCLIB, preferir sincronizada y duración parecida
        val found = net { lrclibSearch(song) }.orEmpty()
        return found.firstOrNull { it.synced } ?: exact ?: found.firstOrNull()
    }

    private fun lrclibSearch(song: Song): List<Lyrics> {
        val q = query(song)
        val url = if (q.artist.isNotBlank()) "https://lrclib.net/api/search?track_name=${Http.enc(q.title)}&artist_name=${Http.enc(q.artist)}"
        else "https://lrclib.net/api/search?q=${Http.enc(q.title)}"
        val arr = JSONArray(Http.get(url, ua))
        val items = (0 until arr.length()).map { arr.getJSONObject(it) }
            .filter { o -> Matcher.sim(o.optString("trackName"), q.title) >= 0.6 }
            .sortedWith(compareBy<JSONObject> { o ->
                val d = o.optDouble("duration", 0.0) * 1000
                if (song.durationMs > 0 && d > 0) abs(d - song.durationMs) / 1000 else 30.0
            }.thenByDescending { it.optString("syncedLyrics").let { s -> s != "null" && s.isNotBlank() } })
        return items.take(8).mapNotNull { lrclibItem(it) }
    }

    /** API oficial de Musixmatch (clave de developer.musixmatch.com). El plan gratis solo da parte de la letra y sin tiempos. */
    private fun musixmatch(song: Song): List<Lyrics> {
        val key = Store.d.mxmKey
        val q = query(song)
        val base = "https://api.musixmatch.com/ws/1.1/"
        val params = "q_track=${Http.enc(q.title)}&q_artist=${Http.enc(q.artist)}&apikey=${Http.enc(key)}"
        val out = ArrayList<Lyrics>()
        runCatching {
            val sec = song.durationMs / 1000
            val o = JSONObject(Http.get("${base}matcher.subtitle.get?$params&f_subtitle_length=$sec&f_subtitle_length_max_deviation=3"))
            val body = o.getJSONObject("message").optJSONObject("body")?.optJSONObject("subtitle")?.optString("subtitle_body").orEmpty()
            if (body.isNotBlank()) out += Lyrics("musixmatch", "Musixmatch · sincronizada", body.trim(), Lrc.isSynced(body))
        }
        runCatching {
            val o = JSONObject(Http.get("${base}matcher.lyrics.get?$params"))
            val body = o.getJSONObject("message").optJSONObject("body")?.optJSONObject("lyrics")?.optString("lyrics_body").orEmpty()
                .replace(Regex("""\*{3,}.*\*{3,}"""), "").trim()
            if (body.isNotBlank()) out += Lyrics("musixmatch", "Musixmatch · sin tiempos", body, false)
        }
        return out
    }
}
