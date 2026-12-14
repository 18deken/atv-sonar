package mx.atvsonar.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Cliente experimental de solo lectura para el catálogo público de video/música en línea (Innertube).
 * No utiliza cookies, OAuth, cuentas ni credenciales del usuario.
 * No solicita URLs de audio ni implementa extracción/reproducción de streams.
 */
data class InnertubeItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val kind: String,
    val thumbnailUrl: String? = null,
    val browseId: String? = null,
    val videoId: String? = null,
    val playlistId: String? = null,
)

class InnertubeException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Resultado de canción/video con los datos necesarios para compararlo contra Deezer. */
data class YtCandidate(
    val videoId: String,
    val title: String,
    val artists: List<String>,
    val album: String,
    val durationSec: Int,
    val officialAudio: Boolean,   // MUSIC_VIDEO_TYPE_ATV: pista de audio oficial
    val isVideo: Boolean,
    val thumbnailUrl: String?,
) {
    val artist get() = artists.joinToString(", ")
}

object Innertube {
    private const val HOST = "https://music.youtube.com"
    private const val HOME_ID = "FEmusic_home"
    private const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    @Volatile private var apiKey: String? = null
    @Volatile private var clientVersion: String? = null

    suspend fun home(): List<InnertubeItem> = browse(HOME_ID)

    suspend fun search(query: String): List<InnertubeItem> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext emptyList()
        val body = JSONObject().put("query", q)
        val response = post("search", body)
        parseItems(response)
    }

    /** Filtros de búsqueda de YouTube Music: solo canciones / solo videos (se pueden cambiar en remoto). */
    private val FILTER_SONGS get() = RemoteConfig.filterSongs
    private val FILTER_VIDEOS get() = RemoteConfig.filterVideos

    suspend fun searchCandidates(query: String, videos: Boolean = false): List<YtCandidate> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext emptyList()
        val body = JSONObject().put("query", q).put("params", if (videos) FILTER_VIDEOS else FILTER_SONGS)
        val out = LinkedHashMap<String, YtCandidate>()
        walk(post("search", body)) { node ->
            node.optJSONObject("musicResponsiveListItemRenderer")?.let { r ->
                parseCandidate(r, videos)?.let { c -> out.putIfAbsent(c.videoId, c) }
            }
        }
        out.values.toList()
    }

    private val TYPE_WORDS = setOf("canción", "cancion", "song", "video", "vídeo", "episodio", "episode")
    private val DURATION = Regex("^\\d{1,2}(:\\d{2}){1,2}$")

    private fun parseCandidate(r: JSONObject, isVideo: Boolean): YtCandidate? {
        val columns = r.optJSONArray("flexColumns") ?: return null
        fun col(i: Int) = columns.optJSONObject(i)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text")
        val title = runsText(col(0)).ifBlank { return null }
        // videoId: del título o del botón de play
        var videoId: String? = null
        var videoType = ""
        walk(r) { n ->
            val w = n.optJSONObject("watchEndpoint")
            if (videoId == null && w != null && w.optString("videoId").isNotBlank()) {
                videoId = w.optString("videoId")
                videoType = w.optJSONObject("watchEndpointMusicSupportedConfigs")
                    ?.optJSONObject("watchEndpointMusicConfig")?.optString("musicVideoType").orEmpty()
            }
        }
        val id = videoId ?: return null

        val artists = ArrayList<String>()
        var album = ""
        val runs = col(1)?.optJSONArray("runs") ?: JSONArray()
        val loose = ArrayList<String>()
        for (i in 0 until runs.length()) {
            val run = runs.optJSONObject(i) ?: continue
            val text = run.optString("text").trim()
            if (text.isEmpty() || text == "•" || text == "&" || text == ",") continue
            val browse = run.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId").orEmpty()
            when {
                browse.startsWith("UC") -> artists += text
                browse.startsWith("MPRE") -> album = text
                else -> loose += text
            }
        }
        // duración: texto m:ss en la subcolumna o en la columna fija
        val fixed = r.optJSONArray("fixedColumns")?.optJSONObject(0)
            ?.optJSONObject("musicResponsiveListItemFixedColumnRenderer")?.optJSONObject("text")
        val durationText = (loose + runsText(fixed)).lastOrNull { DURATION.matches(it) }.orEmpty()
        if (artists.isEmpty()) {
            // sin enlaces: «Artista • Álbum • 3:45» o «Canción • Artista • …»
            loose.filter { it.lowercase() !in TYPE_WORDS && !DURATION.matches(it) && !it.contains("reproducciones") && !it.contains("views") }
                .firstOrNull()?.let { artists += it.split(Regex("\\s*(,|&| y | x )\\s*")).filter(String::isNotBlank) }
        }
        return YtCandidate(
            videoId = id,
            title = title,
            artists = artists,
            album = album,
            durationSec = toSeconds(durationText),
            officialAudio = videoType == "MUSIC_VIDEO_TYPE_ATV",
            isVideo = isVideo || videoType == "MUSIC_VIDEO_TYPE_OMV" || videoType == "MUSIC_VIDEO_TYPE_UGC",
            thumbnailUrl = thumbnail(r),
        )
    }

    private fun toSeconds(s: String): Int =
        if (s.isBlank()) 0 else s.split(':').fold(0) { acc, p -> acc * 60 + (p.toIntOrNull() ?: 0) }

    suspend fun browse(browseId: String): List<InnertubeItem> = withContext(Dispatchers.IO) {
        if (browseId.isBlank()) return@withContext emptyList()
        parseItems(post("browse", JSONObject().put("browseId", browseId)))
    }

    private fun post(endpoint: String, payload: JSONObject): JSONObject {
        val config = config()
        val context = JSONObject().put(
            "client",
            JSONObject()
                .put("clientName", "WEB_REMIX")
                .put("clientVersion", config.second)
                .put("hl", "es")
                .put("gl", "MX")
                .put("platform", "DESKTOP")
        )
        payload.put("context", context)
        val keyParam = if (config.first.isBlank()) "" else "key=${config.first}&"
        val url = URL("$HOST/youtubei/v1/$endpoint?${keyParam}prettyPrint=false")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 20_000
            doOutput = true
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Origin", HOST)
            setRequestProperty("Referer", "$HOST/")
            setRequestProperty("X-YouTube-Client-Name", "67")
            setRequestProperty("X-YouTube-Client-Version", config.second)
            setRequestProperty("X-Goog-Api-Format-Version", "1")
        }
        return try {
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                throw InnertubeException("El servicio en línea respondió HTTP $status. Puede haber cambiado o limitado la solicitud.")
            }
            JSONObject(text)
        } catch (e: InnertubeException) {
            throw e
        } catch (e: Exception) {
            throw InnertubeException("No se pudo consultar el catálogo en línea: ${e.message ?: "error de conexión"}", e)
        } finally {
            connection.disconnect()
        }
    }

    /** Obtiene clave y versión desde la página pública, evitando fijar valores que caducan. */
    private fun config(): Pair<String, String> {
        val cachedKey = apiKey
        val cachedVersion = clientVersion
        if (cachedKey != null && !cachedVersion.isNullOrBlank()) return cachedKey to cachedVersion
        val html = try {
            val c = (URL("$HOST/").openConnection() as HttpURLConnection).apply {
                connectTimeout = 12_000
                readTimeout = 15_000
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept-Language", "es-MX,es;q=0.9,en;q=0.8")
            }
            try { c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() } }
            finally { c.disconnect() }
        } catch (e: Exception) {
            // respaldo: los valores del archivo remoto de GitHub
            val v = RemoteConfig.clientVersion
            if (!v.isNullOrBlank()) { val k = RemoteConfig.apiKey.orEmpty(); apiKey = k; clientVersion = v; return k to v }
            throw InnertubeException("No se pudo cargar la configuración del servicio en línea.", e)
        }
        val key = Regex("\\\"INNERTUBE_API_KEY\\\"\\s*:\\s*\\\"([^\\\"]+)\\\"").find(html)?.groupValues?.get(1)
        val version = Regex("\\\"INNERTUBE_CLIENT_VERSION\\\"\\s*:\\s*\\\"([^\\\"]+)\\\"")
            .find(html)?.groupValues?.get(1)
            ?: Regex("\\\"INNERTUBE_CONTEXT_CLIENT_VERSION\\\"\\s*:\\s*\\\"([^\\\"]+)\\\"").find(html)?.groupValues?.get(1)
        if (key.isNullOrBlank() || version.isNullOrBlank()) {
            val v = RemoteConfig.clientVersion
            if (!v.isNullOrBlank()) { val k = RemoteConfig.apiKey.orEmpty(); apiKey = k; clientVersion = v; return k to v }
            throw InnertubeException("No se encontró la configuración del servicio en línea. La página pudo cambiar.")
        }
        apiKey = key
        clientVersion = version
        return key to version
    }

    private fun parseItems(root: JSONObject): List<InnertubeItem> {
        val found = LinkedHashMap<String, InnertubeItem>()
        walk(root) { node ->
            val item = when {
                node.has("musicResponsiveListItemRenderer") -> parseResponsive(node.optJSONObject("musicResponsiveListItemRenderer"))
                node.has("musicTwoRowItemRenderer") -> parseTwoRow(node.optJSONObject("musicTwoRowItemRenderer"))
                node.has("musicNavigationButtonRenderer") -> parseNavigation(node.optJSONObject("musicNavigationButtonRenderer"))
                node.has("musicCardShelfRenderer") -> parseCardShelf(node.optJSONObject("musicCardShelfRenderer"))
                else -> null
            }
            if (item != null && item.title.isNotBlank()) found.putIfAbsent(item.id, item)
        }
        return found.values.toList()
    }

    private fun parseResponsive(r: JSONObject?): InnertubeItem? {
        r ?: return null
        val columns = r.optJSONArray("flexColumns") ?: JSONArray()
        val title = runsText(columns.optJSONObject(0)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text"))
        val subtitle = runsText(columns.optJSONObject(1)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text"))
        val navigation = findEndpoint(r)
        val videoId = navigation.optString("videoId").ifBlank { null }
        val browseId = navigation.optString("browseId").ifBlank { null }
        val playlistId = navigation.optString("playlistId").ifBlank { null }
        val thumb = thumbnail(r)
        val kind = when {
            videoId != null -> "Canción"
            browseId?.startsWith("UC") == true -> "Artista"
            browseId?.startsWith("MPRE") == true -> "Álbum"
            playlistId != null || browseId?.startsWith("VL") == true -> "Playlist"
            else -> "Resultado"
        }
        val id = videoId ?: browseId ?: playlistId ?: title
        return InnertubeItem(id, title, subtitle, kind, thumb, browseId, videoId, playlistId)
    }

    private fun parseTwoRow(r: JSONObject?): InnertubeItem? {
        r ?: return null
        val title = runsText(r.optJSONObject("title"))
        val subtitle = runsText(r.optJSONObject("subtitle"))
        val endpoint = findEndpoint(r)
        val browseId = endpoint.optString("browseId").ifBlank { null }
        val playlistId = endpoint.optString("playlistId").ifBlank { null }
        val videoId = endpoint.optString("videoId").ifBlank { null }
        val kind = when {
            browseId?.startsWith("UC") == true -> "Artista"
            browseId?.startsWith("MPRE") == true -> "Álbum"
            playlistId != null || browseId?.startsWith("VL") == true -> "Playlist"
            videoId != null -> "Canción"
            else -> "Colección"
        }
        val id = browseId ?: playlistId ?: videoId ?: title
        return InnertubeItem(id, title, subtitle, kind, thumbnail(r), browseId, videoId, playlistId)
    }

    private fun parseNavigation(r: JSONObject?): InnertubeItem? {
        r ?: return null
        val title = runsText(r.optJSONObject("buttonText"))
        val endpoint = findEndpoint(r)
        val browseId = endpoint.optString("browseId").ifBlank { null }
        return if (title.isBlank() || browseId == null) null else InnertubeItem(browseId, title, "Explorar", "Categoría", thumbnail(r), browseId)
    }

    private fun parseCardShelf(r: JSONObject?): InnertubeItem? {
        r ?: return null
        val title = runsText(r.optJSONObject("header")?.optJSONObject("musicCardShelfHeaderBasicRenderer")?.optJSONObject("title"))
        val endpoint = findEndpoint(r)
        val browseId = endpoint.optString("browseId").ifBlank { null }
        return if (title.isBlank()) null else InnertubeItem(browseId ?: title, title, "", "Colección", thumbnail(r), browseId)
    }

    private fun runsText(text: JSONObject?): String {
        if (text == null) return ""
        text.optString("simpleText").takeIf { it.isNotBlank() }?.let { return it }
        val runs = text.optJSONArray("runs") ?: return ""
        return (0 until runs.length()).mapNotNull { runs.optJSONObject(it)?.optString("text") }.joinToString("").trim()
    }

    private fun findEndpoint(node: JSONObject): JSONObject {
        var result = JSONObject()
        walk(node) { n ->
            if (result.length() == 0) {
                val endpoint = n.optJSONObject("watchEndpoint") ?: n.optJSONObject("browseEndpoint") ?: n.optJSONObject("playlistEndpoint")
                if (endpoint != null) result = endpoint
            }
        }
        return result
    }

    private fun thumbnail(node: JSONObject): String? {
        var result: String? = null
        walk(node) { n ->
            if (result == null) {
                val thumbs = n.optJSONObject("thumbnails")?.optJSONArray("thumbnails")
                    ?: n.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                if (thumbs != null && thumbs.length() > 0) {
                    result = thumbs.optJSONObject(thumbs.length() - 1)?.optString("url")?.takeIf { it.startsWith("https://") }
                }
            }
        }
        return result
    }

    private fun walk(value: Any?, visit: (JSONObject) -> Unit) {
        when (value) {
            is JSONObject -> {
                visit(value)
                val keys = value.keys()
                while (keys.hasNext()) walk(value.opt(keys.next()), visit)
            }
            is JSONArray -> for (i in 0 until value.length()) walk(value.opt(i), visit)
        }
    }
}
