package mx.atvsonar.app.online

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import mx.atvsonar.app.data.Http
import mx.atvsonar.app.data.OnlineException
import org.json.JSONArray
import org.json.JSONObject

/** Canción del catálogo de Deezer: sirve para identificar qué buscar y para etiquetar. */
data class DzTrack(
    val id: Long,
    val title: String,
    val artist: String,
    val artistId: Long,
    val album: String,
    val albumId: Long,
    val durationSec: Int,
    val coverSmall: String?,
    val coverBig: String?,
    val explicit: Boolean = false,
    val trackNumber: Int = 0,
    val discNumber: Int = 0,
)

data class DzArtist(val id: Long, val name: String, val picture: String?, val fans: Int)

data class DzAlbum(
    val id: Long,
    val title: String,
    val artist: String,
    val cover: String?,
    val coverBig: String?,
    val year: String = "",
    val type: String = "",
    val tracks: Int = 0,
    val released: String = "",
)

data class DzGenre(val id: Long, val name: String, val picture: String?)

data class DzSearch(val tracks: List<DzTrack>, val artists: List<DzArtist>, val albums: List<DzAlbum>)

data class DzAlbumPage(val album: DzAlbum, val genre: String, val releaseDate: String, val tracks: List<DzTrack>)

data class DzArtistPage(val artist: DzArtist, val top: List<DzTrack>, val albums: List<DzAlbum>)

/** Datos completos para etiquetar el MP3 descargado. */
data class DzDetails(
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String,
    val year: String,
    val track: Int,
    val disc: Int,
    val genre: String,
    val coverUrl: String?,
    val isrc: String,
)

/** Cliente del catálogo público de Deezer (sin cuenta ni clave). */
object DeezerCatalog {
    private const val API = "https://api.deezer.com"

    private fun get(path: String, attempt: Int = 0): JSONObject {
        val o = JSONObject(Http.get(API + path))
        o.optJSONObject("error")?.let { e ->
            val code = e.optInt("code")
            // límite de Deezer (50 cada 5 s): esperar un poco y reintentar
            if (code == 4 && attempt < 3) { Thread.sleep(1200L * (attempt + 1)); return get(path, attempt + 1) }
            throw OnlineException(if (code == 4) "Deezer: demasiadas búsquedas seguidas, espera un momento" else "Deezer: " + e.optString("message"))
        }
        return o
    }

    private fun data(path: String): JSONArray = get(path).optJSONArray("data") ?: JSONArray()

    // ------------------------------------------------------------- consultas

    suspend fun search(query: String): DzSearch = withContext(Dispatchers.IO) {
        val q = Http.enc(query.trim())
        coroutineScope {
            val t = async { parseTracks(data("/search/track?limit=40&q=$q")) }
            val a = async { runCatching { parseArtists(data("/search/artist?limit=6&q=$q")) }.getOrDefault(emptyList()) }
            val al = async { runCatching { parseAlbums(data("/search/album?limit=10&q=$q")) }.getOrDefault(emptyList()) }
            DzSearch(t.await(), a.await(), al.await())
        }
    }

    /** Top global (o de un género si se pasa su id). */
    suspend fun chart(genreId: Long = 0): List<DzTrack> = withContext(Dispatchers.IO) {
        parseTracks(data("/chart/$genreId/tracks?limit=100"))
    }

    /** Top de un país: playlist oficial «Top <país>» de Deezer Charts. */
    suspend fun countryTop(country: String = "Mexico"): List<DzTrack> = withContext(Dispatchers.IO) {
        val lists = data("/search/playlist?limit=15&q=${Http.enc("Top $country")}")
        val pick = (0 until lists.length()).map { lists.getJSONObject(it) }.firstOrNull { p ->
            val title = p.optString("title")
            val owner = p.optJSONObject("user")?.optString("name").orEmpty()
            title.contains("Top", true) && (title.contains(country, true) || title.contains("México", true)) &&
                owner.contains("Deezer", true)
        } ?: return@withContext chart(0)
        parseTracks(data("/playlist/${pick.optLong("id")}/tracks?limit=100"))
    }

    /** Playlist editorial que mejor coincide con [query] (de preferencia hecha por Deezer). */
    suspend fun playlistTracks(query: String): Pair<String?, List<DzTrack>> = withContext(Dispatchers.IO) {
        val lists = data("/search/playlist?limit=20&q=${Http.enc(query)}")
        val all = (0 until lists.length()).map { lists.getJSONObject(it) }
        val pick = all.firstOrNull { it.optJSONObject("user")?.optString("name").orEmpty().contains("Deezer", true) } ?: all.firstOrNull()
            ?: return@withContext null to emptyList()
        pick.optString("picture_xl").ifBlank { null } to parseTracks(data("/playlist/${pick.optLong("id")}/tracks?limit=100"))
    }

    suspend fun newReleases(): List<DzAlbum> = withContext(Dispatchers.IO) {
        parseAlbums(data("/editorial/0/releases?limit=60"))
    }

    suspend fun genres(): List<DzGenre> = withContext(Dispatchers.IO) {
        val arr = data("/genre")
        (0 until arr.length()).map { arr.getJSONObject(it) }
            .filter { it.optLong("id") != 0L }
            .map { DzGenre(it.optLong("id"), it.optString("name"), it.optString("picture_medium").ifBlank { null }) }
    }

    suspend fun album(id: Long): DzAlbumPage = withContext(Dispatchers.IO) {
        val o = get("/album/$id")
        val artist = o.optJSONObject("artist")?.optString("name").orEmpty()
        val album = DzAlbum(
            id = id, title = o.optString("title"), artist = artist,
            cover = o.optString("cover_medium").ifBlank { null }, coverBig = o.optString("cover_xl").ifBlank { null },
            year = o.optString("release_date").take(4), type = o.optString("record_type"), tracks = o.optInt("nb_tracks"),
        )
        val genre = o.optJSONObject("genres")?.optJSONArray("data")?.optJSONObject(0)?.optString("name").orEmpty()
        val arr = data("/album/$id/tracks?limit=200")
        val tracks = (0 until arr.length()).mapNotNull { i ->
            parseTrack(arr.getJSONObject(i), fallbackAlbum = album)
        }
        DzAlbumPage(album, genre, o.optString("release_date"), tracks)
    }

    suspend fun artist(id: Long): DzArtistPage = withContext(Dispatchers.IO) {
        coroutineScope {
            val info = async { get("/artist/$id") }
            val top = async { parseTracks(data("/artist/$id/top?limit=50")) }
            val albums = async { runCatching { parseAlbums(data("/artist/$id/albums?limit=100")) }.getOrDefault(emptyList()) }
            val o = info.await()
            DzArtistPage(
                DzArtist(id, o.optString("name"), o.optString("picture_medium").ifBlank { null }, o.optInt("nb_fan")),
                top.await(),
                albums.await().sortedByDescending { it.year },
            )
        }
    }

    private val artistsByName = java.util.concurrent.ConcurrentHashMap<String, DzArtist>()
    private val NONE = DzArtist(0, "", null, 0)

    /** Artista de Deezer por nombre (solo si el nombre coincide bien). */
    suspend fun artistFor(name: String): DzArtist? = withContext(Dispatchers.IO) {
        val key = mx.atvsonar.app.data.Matcher.norm(name)
        if (key.isBlank()) return@withContext null
        artistsByName[key]?.let { return@withContext it.takeIf { a -> a.id > 0 } }
        val found = runCatching { parseArtists(data("/search/artist?limit=3&q=${Http.enc(name)}")) }.getOrNull()
            ?.firstOrNull { mx.atvsonar.app.data.Matcher.sim(it.name, name) >= 0.85 }
        artistsByName[key] = found ?: NONE
        found
    }

    suspend fun artistIdFor(name: String): Long? = artistFor(name)?.id

    data class ArtistHit(val artist: DzArtist, val albums: Int)

    /** Lista de artistas para elegir el correcto a mano. */
    suspend fun searchArtists(query: String): List<ArtistHit> = withContext(Dispatchers.IO) {
        val arr = data("/search/artist?limit=25&q=${Http.enc(query.trim())}")
        (0 until arr.length()).map { arr.getJSONObject(it) }.map {
            ArtistHit(DzArtist(it.optLong("id"), it.optString("name"), it.optString("picture_medium").ifBlank { null }, it.optInt("nb_fan")), it.optInt("nb_album"))
        }
    }

    /** Álbum de Deezer que corresponde a uno local (por título y artista). */
    suspend fun findAlbum(title: String, artist: String): Long? = withContext(Dispatchers.IO) {
        val q = Http.enc(listOf(artist, title).filter { it.isNotBlank() }.joinToString(" "))
        val list = runCatching { parseAlbums(data("/search/album?limit=10&q=$q")) }.getOrNull() ?: return@withContext null
        list.map { it to mx.atvsonar.app.data.Matcher.sim(it.title, title) + 0.5 * mx.atvsonar.app.data.Matcher.sim(it.artist, artist) }
            .filter { (a, _) -> mx.atvsonar.app.data.Matcher.sim(a.title, title) >= 0.85 && (artist.isBlank() || mx.atvsonar.app.data.Matcher.sim(a.artist, artist) >= 0.7) }
            .maxByOrNull { it.second }?.first?.id
    }

    suspend fun artistInfo(id: Long): DzArtist = withContext(Dispatchers.IO) {
        val o = get("/artist/$id")
        DzArtist(id, o.optString("name"), o.optString("picture_medium").ifBlank { null }, o.optInt("nb_fan"))
    }

    /** Radio del artista: canciones suyas y de artistas parecidos. */
    suspend fun radio(artistId: Long, name: String = ""): List<DzTrack> = withContext(Dispatchers.IO) {
        val id = artistId.takeIf { it > 0 } ?: artistIdFor(name) ?: return@withContext emptyList()
        parseTracks(data("/artist/$id/radio?limit=50"))
    }

    suspend fun related(artistId: Long): List<DzArtist> = withContext(Dispatchers.IO) {
        parseArtists(data("/artist/$artistId/related?limit=12"))
    }

    suspend fun artistTop(artistId: Long, limit: Int = 10): List<DzTrack> = withContext(Dispatchers.IO) {
        parseTracks(data("/artist/$artistId/top?limit=$limit"))
    }

    suspend fun artistAlbums(artistId: Long): List<DzAlbum> = withContext(Dispatchers.IO) {
        parseAlbums(data("/artist/$artistId/albums?limit=30"))
    }

    /** Ficha completa de la canción para etiquetar el archivo. */
    suspend fun details(track: DzTrack): DzDetails = withContext(Dispatchers.IO) {
        val t = runCatching { get("/track/${track.id}") }.getOrNull()
        val al = runCatching { get("/album/${track.albumId}") }.getOrNull()
        val contributors = t?.optJSONArray("contributors")
        val artists = (0 until (contributors?.length() ?: 0))
            .map { contributors!!.getJSONObject(it).optString("name") }
            .filter { it.isNotBlank() }.distinct()
        DzDetails(
            title = t?.optString("title")?.ifBlank { null } ?: track.title,
            artist = artists.ifEmpty { listOf(track.artist) }.joinToString(", "),
            album = al?.optString("title")?.ifBlank { null } ?: track.album,
            albumArtist = al?.optJSONObject("artist")?.optString("name")?.ifBlank { null } ?: track.artist,
            year = (t?.optString("release_date")?.ifBlank { null } ?: al?.optString("release_date").orEmpty()).take(4),
            track = t?.optInt("track_position") ?: track.trackNumber,
            disc = t?.optInt("disk_number") ?: track.discNumber,
            genre = al?.optJSONObject("genres")?.optJSONArray("data")?.optJSONObject(0)?.optString("name").orEmpty(),
            coverUrl = al?.optString("cover_xl")?.ifBlank { null } ?: track.coverBig,
            isrc = t?.optString("isrc").orEmpty(),
        )
    }

    // ------------------------------------------------------------- parseo

    private fun parseTracks(arr: JSONArray): List<DzTrack> =
        (0 until arr.length()).mapNotNull { parseTrack(arr.getJSONObject(it)) }.distinctBy { it.id }

    private fun parseTrack(t: JSONObject, fallbackAlbum: DzAlbum? = null): DzTrack? {
        if (t.optString("type", "track") != "track") return null
        if (t.has("readable") && !t.optBoolean("readable", true) && t.optInt("duration") == 0) return null
        val al = t.optJSONObject("album")
        val ar = t.optJSONObject("artist")
        return DzTrack(
            id = t.optLong("id").takeIf { it != 0L } ?: return null,
            title = t.optString("title").ifBlank { return null },
            artist = ar?.optString("name").orEmpty().ifBlank { fallbackAlbum?.artist.orEmpty() },
            artistId = ar?.optLong("id") ?: 0,
            album = al?.optString("title")?.ifBlank { null } ?: fallbackAlbum?.title.orEmpty(),
            albumId = al?.optLong("id") ?: fallbackAlbum?.id ?: 0,
            durationSec = t.optInt("duration"),
            coverSmall = al?.optString("cover_medium")?.ifBlank { null } ?: fallbackAlbum?.cover,
            coverBig = al?.optString("cover_xl")?.ifBlank { null } ?: fallbackAlbum?.coverBig,
            explicit = t.optBoolean("explicit_lyrics"),
            trackNumber = t.optInt("track_position"),
            discNumber = t.optInt("disk_number"),
        )
    }

    private fun parseArtists(arr: JSONArray): List<DzArtist> = (0 until arr.length()).map { arr.getJSONObject(it) }.map {
        DzArtist(it.optLong("id"), it.optString("name"), it.optString("picture_medium").ifBlank { null }, it.optInt("nb_fan"))
    }

    private fun parseAlbums(arr: JSONArray): List<DzAlbum> = (0 until arr.length()).map { arr.getJSONObject(it) }.map {
        DzAlbum(
            id = it.optLong("id"),
            title = it.optString("title"),
            artist = it.optJSONObject("artist")?.optString("name").orEmpty(),
            cover = it.optString("cover_medium").ifBlank { null },
            coverBig = it.optString("cover_xl").ifBlank { null },
            year = it.optString("release_date").take(4),
            type = it.optString("record_type"),
            tracks = it.optInt("nb_tracks"),
            released = it.optString("release_date"),
        )
    }.distinctBy { it.id }
}
