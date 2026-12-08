package mx.atvsonar.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Una imagen encontrada en línea: miniatura para la cuadrícula y la grande para usar. */
data class ImgHit(val thumb: String, val full: String, val label: String, val credit: String)

/**
 * Buscar imágenes en línea para portadas y fotos:
 * portadas de álbum y fotos de artista (Deezer) e imágenes de libre uso (Openverse).
 */
object ImageSearch {
    suspend fun covers(q: String): List<ImgHit> = withContext(Dispatchers.IO) {
        val a = JSONObject(Http.get("https://api.deezer.com/search/album?limit=30&q=${Http.enc(q.trim())}")).optJSONArray("data")
        (0 until (a?.length() ?: 0)).mapNotNull { i ->
            val o = a!!.getJSONObject(i)
            val full = o.optString("cover_xl").ifBlank { return@mapNotNull null }
            ImgHit(o.optString("cover_medium").ifBlank { full }, full, o.optString("title"), o.optJSONObject("artist")?.optString("name").orEmpty())
        }
    }

    suspend fun artists(q: String): List<ImgHit> = withContext(Dispatchers.IO) {
        val a = JSONObject(Http.get("https://api.deezer.com/search/artist?limit=30&q=${Http.enc(q.trim())}")).optJSONArray("data")
        (0 until (a?.length() ?: 0)).mapNotNull { i ->
            val o = a!!.getJSONObject(i)
            val full = o.optString("picture_xl").ifBlank { return@mapNotNull null }
            // Deezer devuelve una silueta genérica cuando el artista no tiene foto
            if (full.contains("/artist//")) return@mapNotNull null
            ImgHit(o.optString("picture_medium").ifBlank { full }, full, o.optString("name"), "Artista")
        }
    }

    /** Fotos de dominio público o Creative Commons (Openverse). */
    suspend fun images(q: String): List<ImgHit> = withContext(Dispatchers.IO) {
        val o = JSONObject(Http.get("https://api.openverse.org/v1/images/?page_size=30&mature=false&q=${Http.enc(q.trim())}"))
        val a = o.optJSONArray("results")
        (0 until (a?.length() ?: 0)).mapNotNull { i ->
            val r = a!!.getJSONObject(i)
            val full = r.optString("url").ifBlank { return@mapNotNull null }
            val credit = listOf(r.optString("creator"), r.optString("license").uppercase().let { if (it.isBlank()) "" else "CC $it" })
                .filter { it.isNotBlank() && it != "null" }.joinToString(" · ")
            ImgHit(r.optString("thumbnail").ifBlank { full }, full, r.optString("title"), credit)
        }
    }
}
