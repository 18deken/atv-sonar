package mx.atvsonar.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Ajustes remotos que se leen al abrir la app desde el repositorio de GitHub
 * (config/remote.json). Si YouTube cambia algo sencillo, se corrige editando ese
 * archivo, sin publicar una versión nueva. Si no se puede leer, se usa lo último guardado.
 */
object RemoteConfig {
    private const val URL = "https://raw.githubusercontent.com/18deken/atv-sonar/main/config/remote.json"
    private const val PREFS = "remote_config"

    @Volatile var innertubeEnabled = true; private set
    @Volatile var clientVersion: String? = null; private set
    @Volatile var apiKey: String? = null; private set
    @Volatile var filterSongs = "EgWKAQIIAWoKEAkQBRAKEAMQBA=="; private set
    @Volatile var filterVideos = "EgWKAQIQAWoKEAkQChAFEAMQBA=="; private set
    @Volatile var ytdlpChannel = "nightly"; private set
    @Volatile var notice: String? = null; private set
    @Volatile var loadedFrom: String = "integrado"; private set

    private fun apply(o: JSONObject, from: String) {
        o.optJSONObject("innertube")?.let { i ->
            innertubeEnabled = i.optBoolean("enabled", true)
            clientVersion = i.optString("clientVersion").ifBlank { null }
            apiKey = i.optString("apiKey").ifBlank { null }
            i.optString("filterSongs").ifBlank { null }?.let { filterSongs = it }
            i.optString("filterVideos").ifBlank { null }?.let { filterVideos = it }
        }
        o.optJSONObject("ytdlp")?.let { y -> y.optString("channel").ifBlank { null }?.let { ytdlpChannel = it } }
        notice = o.optString("notice").ifBlank { null }
        loadedFrom = from
    }

    /** Aplica lo guardado al instante y luego intenta traer lo más reciente. */
    suspend fun load(context: Context) = withContext(Dispatchers.IO) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString("json", null)?.let { runCatching { apply(JSONObject(it), "guardado") } }
        if (!Net.isOnline()) return@withContext
        runCatching {
            val text = Http.get(URL)
            val o = JSONObject(text)
            apply(o, "GitHub")
            prefs.edit().putString("json", text).putLong("at", System.currentTimeMillis()).apply()
        }
    }
}
