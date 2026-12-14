package mx.atvsonar.app.online

import android.content.Context
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mx.atvsonar.app.data.Http
import mx.atvsonar.app.data.Innertube
import mx.atvsonar.app.data.RemoteConfig
import mx.atvsonar.app.data.YtCandidate
import org.json.JSONObject

/**
 * Búsqueda en línea con respaldo: primero Innertube (rápido); si falla o no trae nada,
 * la búsqueda de yt-dlp (más lenta, pero la mantiene el equipo de yt-dlp y se actualiza sola).
 * Si Innertube falla varias veces seguidas, se usa yt-dlp directo durante un rato.
 */
object OnlineSearch {
    private const val MAX_FAILS = 3
    private const val COOLDOWN_MS = 15L * 60 * 1000
    @Volatile private var appContext: Context? = null
    @Volatile private var fails = 0
    @Volatile private var downUntil = 0L
    @Volatile var lastError: String? = null; private set
    @Volatile var lastSource: String = "—"; private set

    fun init(context: Context) { appContext = context.applicationContext }

    /** ¿Innertube está en pausa por fallas recientes? */
    fun innertubePaused() = System.currentTimeMillis() < downUntil || !RemoteConfig.innertubeEnabled

    private fun ok() { fails = 0; downUntil = 0 }
    private fun failed(e: Throwable) {
        lastError = e.message
        if (++fails >= MAX_FAILS) { downUntil = System.currentTimeMillis() + COOLDOWN_MS; fails = 0 }
    }

    suspend fun candidates(query: String, videos: Boolean): List<YtCandidate> {
        if (!innertubePaused()) {
            try {
                val r = Innertube.searchCandidates(query, videos)
                ok()
                if (r.isNotEmpty()) { lastSource = "Innertube"; return r }
            } catch (e: Exception) {
                failed(e)
            }
        }
        return ytDlp(query, videos).also { if (it.isNotEmpty()) lastSource = "yt-dlp" }
    }

    /** Búsqueda con yt-dlp: YouTube Music (canciones) y, si no hay, YouTube normal. */
    suspend fun ytDlp(query: String, videos: Boolean): List<YtCandidate> = withContext(Dispatchers.IO) {
        val ctx = appContext ?: return@withContext emptyList()
        runCatching { YtDlpRuntime.ensureInitialized(ctx) }.onFailure { return@withContext emptyList() }
        val urls = buildList {
            if (!videos) add("https://music.youtube.com/search?q=${Http.enc(query)}#songs")
            add("ytsearch10:$query")
        }
        for (u in urls) {
            val list = runCatching {
                val req = YoutubeDLRequest(u).apply {
                    addOption("--flat-playlist")
                    addOption("--playlist-end", "10")
                    addOption("-J")
                    addOption("--no-warnings")
                }
                val out = YoutubeDL.getInstance().execute(req, null, null).out
                parse(JSONObject(out), fromMusic = u.contains("music.youtube.com"))
            }.onFailure { lastError = it.message }.getOrDefault(emptyList())
            if (list.isNotEmpty()) return@withContext list
        }
        emptyList()
    }

    private fun parse(o: JSONObject, fromMusic: Boolean): List<YtCandidate> {
        val entries = o.optJSONArray("entries") ?: return emptyList()
        return (0 until entries.length()).mapNotNull { i ->
            val e = entries.optJSONObject(i) ?: return@mapNotNull null
            val id = e.optString("id").takeIf { it.length == 11 } ?: return@mapNotNull null
            val channel = e.optString("channel").ifBlank { e.optString("uploader") }.removeSuffix(" - Topic")
            val artists = e.optJSONArray("artists")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }
                ?: listOfNotNull(channel.ifBlank { null })
            YtCandidate(
                videoId = id,
                title = e.optString("title"),
                artists = artists,
                album = e.optString("album"),
                durationSec = e.optDouble("duration", 0.0).toInt(),
                // en YouTube Music los canales «- Topic» son audio oficial
                officialAudio = fromMusic && e.optString("channel").endsWith(" - Topic"),
                isVideo = !fromMusic,
                thumbnailUrl = e.optJSONArray("thumbnails")?.let { t -> t.optJSONObject(t.length() - 1)?.optString("url") },
            )
        }
    }
}
