package mx.atvsonar.app.data

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.Normalizer

/** Un resultado de búsqueda en línea. */
data class Match(
    val source: String,          // "Spotify" | "Deezer"
    val id: String,
    val title: String,
    val artists: List<String>,
    val album: String,
    val albumArtists: List<String>,
    val date: String,            // "2024-05-01" o "2024"
    val track: Int,
    val disc: Int,
    val durationMs: Long,
    val coverUrl: String?,
    val artistId: String? = null,
    val albumId: String? = null,
    val genre: String = "",
) {
    val year get() = date.take(4)
    fun toTags(genreFallback: String = "") = TagData(
        title = title, artist = artists.joinToString(", "), album = album,
        albumArtist = albumArtists.joinToString(", "), year = year,
        track = if (track > 0) track.toString() else "", disc = if (disc > 0) disc.toString() else "",
        genre = genre.ifBlank { genreFallback },
    )
}

class OnlineException(msg: String) : Exception(msg)

object Http {
    fun get(url: String, headers: Map<String, String> = emptyMap()): String = request(url, "GET", headers, null)

    fun request(url: String, method: String, headers: Map<String, String>, body: String?): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 12_000
        c.readTimeout = 15_000
        c.setRequestProperty("User-Agent", "Sonar/1.0 (Android)")
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        if (body != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        c.disconnect()
        if (code == 429) throw OnlineException("Demasiadas búsquedas seguidas; espera un momento")
        if (code !in 200..299) throw HttpError(code, text)
        return text
    }

    fun bytes(url: String): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 12_000; c.readTimeout = 20_000
        c.setRequestProperty("User-Agent", "Sonar/1.0 (Android)")
        return c.inputStream.use { it.readBytes() }.also { c.disconnect() }
    }

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    class HttpError(val code: Int, val body: String) : Exception("HTTP $code")
}

interface MetaSource {
    val name: String
    suspend fun search(query: TrackQuery): List<Match>
    /** Completa datos que la búsqueda no trae (género, número de pista). */
    suspend fun details(m: Match): Match = m
}

/** Lo que sabemos de la canción local para buscarla. */
data class TrackQuery(val title: String, val artist: String, val album: String, val durationMs: Long) {
    val free get() = listOf(artist, title).filter { it.isNotBlank() }.joinToString(" ")
}

object Spotify : MetaSource {
    override val name = "Spotify"
    private var token: String? = null
    private var tokenUntil = 0L
    private val genreCache = HashMap<String, String>()

    fun configured() = Store.d.spotifyId.isNotBlank() && Store.d.spotifySecret.isNotBlank()

    private fun auth(): String {
        if (token != null && System.currentTimeMillis() < tokenUntil) return token!!
        val s = Store.d
        if (s.spotifyId.isBlank() || s.spotifySecret.isBlank()) throw OnlineException("Falta el Client ID / Secret de Spotify (Ajustes › Etiquetas)")
        val basic = Base64.encodeToString("${s.spotifyId.trim()}:${s.spotifySecret.trim()}".toByteArray(), Base64.NO_WRAP)
        val text = try {
            Http.request("https://accounts.spotify.com/api/token", "POST", mapOf("Authorization" to "Basic $basic"), "grant_type=client_credentials")
        } catch (e: Http.HttpError) {
            throw OnlineException(if (e.code == 400 || e.code == 401) "Spotify rechazó el Client ID / Secret" else "Spotify respondió ${e.code}")
        }
        val o = JSONObject(text)
        token = o.getString("access_token")
        tokenUntil = System.currentTimeMillis() + (o.optLong("expires_in", 3600) - 60) * 1000
        return token!!
    }

    /** Prueba las claves (para el botón «Probar» de Ajustes). */
    suspend fun test(): String = withContext(Dispatchers.IO) { token = null; auth(); "Conectado a Spotify" }

    internal fun api(path: String): JSONObject {
        val t = auth()
        return try {
            JSONObject(Http.get("https://api.spotify.com/v1$path", mapOf("Authorization" to "Bearer $t")))
        } catch (e: Http.HttpError) {
            if (e.code == 401) { token = null; JSONObject(Http.get("https://api.spotify.com/v1$path", mapOf("Authorization" to "Bearer ${auth()}"))) }
            else if (e.code == 403) throw OnlineException("Spotify negó el acceso (las apps en modo desarrollo requieren Premium)")
            else throw OnlineException("Spotify respondió ${e.code}")
        }
    }

    override suspend fun search(query: TrackQuery): List<Match> = withContext(Dispatchers.IO) {
        val out = LinkedHashMap<String, Match>()
        val qs = buildList {
            if (query.title.isNotBlank() && query.artist.isNotBlank()) add("track:${query.title} artist:${query.artist}")
            add(query.free)
        }
        for (q in qs) {
            // desde feb-2026 el máximo por página es 10
            val o = api("/search?type=track&limit=10&q=${Http.enc(q)}")
            val items = o.optJSONObject("tracks")?.optJSONArray("items") ?: JSONArray()
            for (i in 0 until items.length()) parse(items.getJSONObject(i))?.let { out.putIfAbsentCompat(it.id, it) }
            if (out.size >= 6) break
        }
        out.values.toList()
    }

    private fun parse(t: JSONObject): Match? {
        val album = t.optJSONObject("album") ?: return null
        val images = album.optJSONArray("images")
        val artists = t.optJSONArray("artists").names()
        return Match(
            source = name, id = t.getString("id"), title = t.getString("name"),
            artists = artists, album = album.optString("name"),
            albumArtists = album.optJSONArray("artists").names(),
            date = album.optString("release_date"), track = t.optInt("track_number"), disc = t.optInt("disc_number"),
            durationMs = t.optLong("duration_ms"),
            coverUrl = images?.takeIf { it.length() > 0 }?.getJSONObject(0)?.optString("url"),
            artistId = t.optJSONArray("artists")?.optJSONObject(0)?.optString("id"),
            albumId = album.optString("id"),
        )
    }

    override suspend fun details(m: Match): Match = withContext(Dispatchers.IO) {
        val aid = m.artistId ?: return@withContext m
        val g = synchronized(genreCache) { genreCache[aid] } ?: runCatching {
            val arr = api("/artists/$aid").optJSONArray("genres")
            (0 until (arr?.length() ?: 0)).map { arr!!.getString(it) }.firstOrNull()?.let { titleCase(it) }.orEmpty()
        }.getOrDefault("").also { synchronized(genreCache) { genreCache[aid] = it } }
        m.copy(genre = g)
    }
}

object Deezer : MetaSource {
    override val name = "Deezer"

    override suspend fun search(query: TrackQuery): List<Match> = withContext(Dispatchers.IO) {
        val out = LinkedHashMap<String, Match>()
        val qs = buildList {
            if (query.title.isNotBlank() && query.artist.isNotBlank()) add("artist:\"${query.artist}\" track:\"${query.title}\"")
            add(query.free)
        }
        for (q in qs) {
            val o = JSONObject(Http.get("https://api.deezer.com/search?limit=10&q=${Http.enc(q)}"))
            o.optJSONObject("error")?.let { throw OnlineException("Deezer: " + it.optString("message")) }
            val arr = o.optJSONArray("data") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val t = arr.getJSONObject(i)
                val al = t.optJSONObject("album") ?: continue
                val m = Match(
                    source = name, id = t.get("id").toString(), title = t.optString("title"),
                    artists = listOf(t.optJSONObject("artist")?.optString("name").orEmpty()).filter { it.isNotBlank() },
                    album = al.optString("title"), albumArtists = emptyList(), date = "", track = 0, disc = 0,
                    durationMs = t.optLong("duration") * 1000,
                    coverUrl = al.optString("cover_xl").ifBlank { al.optString("cover_big") }.ifBlank { null },
                    albumId = al.get("id").toString(),
                )
                out.putIfAbsentCompat(m.id, m)
            }
            if (out.size >= 6) break
        }
        out.values.toList()
    }

    override suspend fun details(m: Match): Match = withContext(Dispatchers.IO) {
        runCatching {
            val t = JSONObject(Http.get("https://api.deezer.com/track/${m.id}"))
            val contributors = t.optJSONArray("contributors")
            val artists = (0 until (contributors?.length() ?: 0)).map { contributors!!.getJSONObject(it).optString("name") }.filter { it.isNotBlank() }.distinct()
            val al = runCatching { JSONObject(Http.get("https://api.deezer.com/album/${m.albumId}")) }.getOrNull()
            val genre = al?.optJSONObject("genres")?.optJSONArray("data")?.optJSONObject(0)?.optString("name").orEmpty()
            m.copy(
                artists = artists.ifEmpty { m.artists },
                albumArtists = listOfNotNull(al?.optJSONObject("artist")?.optString("name")).filter { it.isNotBlank() },
                date = t.optString("release_date").ifBlank { al?.optString("release_date").orEmpty() },
                track = t.optInt("track_position"), disc = t.optInt("disk_number"), genre = genre,
            )
        }.getOrDefault(m)
    }
}

object Online {
    fun source(): MetaSource = if (Store.d.tagSource == "deezer" || !Spotify.configured()) Deezer else Spotify
}

/** Qué tanto se parece un resultado a la canción local (0..1). */
object Matcher {
    private val junk = Regex(
        """[\(\[](?:official|oficial|video|audio|lyric|letra|visualizer|hd|hq|4k|explicit|en vivo|live|remaster(?:ed)?|\d{4} remaster)[^\)\]]*[\)\]]""",
        RegexOption.IGNORE_CASE,
    )

    fun norm(s: String): String = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .replace(junk, " ")
        .replace(Regex("\\b(feat|ft|featuring)\\b.*"), " ")
        .replace(Regex("[^a-z0-9ñ ]"), " ")
        .replace(Regex("\\s+"), " ").trim()

    /** Similitud por palabras + distancia de edición. */
    fun sim(a: String, b: String): Double {
        val x = norm(a); val y = norm(b)
        if (x.isEmpty() || y.isEmpty()) return 0.0
        if (x == y) return 1.0
        val wa = x.split(' ').toSet(); val wb = y.split(' ').toSet()
        val jacc = wa.intersect(wb).size.toDouble() / wa.union(wb).size
        val lev = 1.0 - levenshtein(x, y).toDouble() / maxOf(x.length, y.length)
        val contains = if (x.contains(y) || y.contains(x)) 0.85 else 0.0
        return maxOf(jacc, lev, contains)
    }

    private fun levenshtein(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1); cur[0] = i
            for (j in 1..b.length) cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            prev = cur
        }
        return prev[b.length]
    }

    fun score(q: TrackQuery, m: Match): Double {
        val title = sim(q.title, m.title)
        val artist = if (q.artist.isBlank()) 0.5 else m.artists.maxOfOrNull { sim(q.artist, it) }?.let { maxOf(it, sim(q.artist, m.artists.joinToString(" "))) } ?: 0.0
        val dur = if (q.durationMs <= 0 || m.durationMs <= 0) 0.5 else {
            val d = kotlin.math.abs(q.durationMs - m.durationMs) / 1000.0
            when { d <= 3 -> 1.0; d <= 8 -> 0.8; d <= 20 -> 0.5; else -> 0.1 }
        }
        val album = if (q.album.isBlank()) 0.0 else sim(q.album, m.album)
        return (title * 0.45 + artist * 0.3 + dur * 0.2 + album * 0.05).coerceIn(0.0, 1.0)
    }

    /** Qué buscar: las etiquetas actuales, o el nombre del archivo («Artista - Título»). */
    fun queryFor(s: Song): TrackQuery {
        val file = s.path.substringAfterLast('/').substringBeforeLast('.')
        val hasTags = s.artist != UNKNOWN_ARTIST && s.title.isNotBlank() && s.title != file
        if (hasTags) return TrackQuery(clean(s.title), s.artists.first(), if (s.album == UNKNOWN_ALBUM) "" else s.album, s.durationMs)
        val base = clean(file.replace('_', ' ').replace(Regex("^\\s*\\d{1,3}\\s*[-.)]?\\s+"), ""))
        val parts = base.split(Regex("\\s+[-–—]\\s+"), limit = 2)
        return if (parts.size == 2) TrackQuery(parts[1].trim(), parts[0].trim(), "", s.durationMs)
        else TrackQuery(base, if (s.artist == UNKNOWN_ARTIST) "" else s.artists.first(), "", s.durationMs)
    }

    private fun clean(s: String) = s.replace(junk, " ").replace(Regex("\\s+"), " ").trim()
}

private fun JSONArray?.names(): List<String> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it)?.optString("name") }.filter { it.isNotBlank() }

private fun <K, V> LinkedHashMap<K, V>.putIfAbsentCompat(k: K, v: V) { if (!containsKey(k)) put(k, v) }

private fun titleCase(s: String) = s.split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
