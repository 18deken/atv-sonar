package mx.atvsonar.app.online

import mx.atvsonar.app.data.Library
import mx.atvsonar.app.data.LibState
import mx.atvsonar.app.data.Matcher
import mx.atvsonar.app.data.Song
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/** Guardar/leer fichas de Deezer (historial, caché del inicio). */
object DzJson {
    fun to(t: DzTrack): JSONObject = JSONObject()
        .put("id", t.id).put("t", t.title).put("a", t.artist).put("ai", t.artistId)
        .put("al", t.album).put("ali", t.albumId).put("d", t.durationSec)
        .put("cs", t.coverSmall ?: "").put("cb", t.coverBig ?: "").put("e", t.explicit)
        .put("n", t.trackNumber).put("dn", t.discNumber)

    fun from(o: JSONObject): DzTrack? {
        val id = o.optLong("id").takeIf { it != 0L } ?: return null
        return DzTrack(
            id = id, title = o.optString("t"), artist = o.optString("a"), artistId = o.optLong("ai"),
            album = o.optString("al"), albumId = o.optLong("ali"), durationSec = o.optInt("d"),
            coverSmall = o.optString("cs").ifBlank { null }, coverBig = o.optString("cb").ifBlank { null },
            explicit = o.optBoolean("e"), trackNumber = o.optInt("n"), discNumber = o.optInt("dn"),
        )
    }

    fun albumTo(a: DzAlbum): JSONObject = JSONObject().put("id", a.id).put("t", a.title).put("a", a.artist)
        .put("c", a.cover ?: "").put("cb", a.coverBig ?: "").put("y", a.year).put("ty", a.type).put("n", a.tracks).put("r", a.released)

    fun albumFrom(o: JSONObject) = DzAlbum(
        o.optLong("id"), o.optString("t"), o.optString("a"), o.optString("c").ifBlank { null },
        o.optString("cb").ifBlank { null }, o.optString("y"), o.optString("ty"), o.optInt("n"), o.optString("r"),
    )

    fun artistTo(a: DzArtist): JSONObject = JSONObject().put("id", a.id).put("n", a.name).put("p", a.picture ?: "").put("f", a.fans)
    fun artistFrom(o: JSONObject) = DzArtist(o.optLong("id"), o.optString("n"), o.optString("p").ifBlank { null }, o.optInt("f"))
}

/** Fichas de Deezer conocidas en esta sesión (para portadas, cola y reproductor). */
object DzRegistry {
    private val tracks = ConcurrentHashMap<Long, DzTrack>()
    fun put(t: DzTrack) { if (tracks.size > 3000) tracks.clear(); tracks[t.id] = t }
    fun putAll(list: List<DzTrack>) = list.forEach(::put)
    fun get(id: Long): DzTrack? = tracks[id]
}

/** ¿Ya tengo esta canción en el teléfono? Compara título, artista y duración con la biblioteca. */
object LocalMatch {
    @Volatile private var indexed: LibState? = null
    @Volatile private var byTitle: Map<String, List<Song>> = emptyMap()

    private fun index(lib: LibState): Map<String, List<Song>> {
        if (indexed === lib) return byTitle
        byTitle = lib.songs.groupBy { Matcher.norm(it.title) }
        indexed = lib
        return byTitle
    }

    @Volatile private var albumsIndexed: LibState? = null
    @Volatile private var albumsByTitle: Map<String, List<mx.atvsonar.app.data.Album>> = emptyMap()

    private fun albumIndex(lib: LibState): Map<String, List<mx.atvsonar.app.data.Album>> {
        if (albumsIndexed === lib) return albumsByTitle
        albumsByTitle = lib.albums.groupBy { Matcher.norm(it.title) }
        albumsIndexed = lib
        return albumsByTitle
    }

    /** Álbum local que corresponde a uno de Deezer (mismo título y artista), o null. */
    fun album(a: DzAlbum, lib: LibState = Library.state.value): mx.atvsonar.app.data.Album? {
        if (!lib.loaded) return null
        val list = albumIndex(lib)[Matcher.norm(a.title)] ?: return null
        return list.firstOrNull { al ->
            al.songs.any { s -> s.artists.any { Matcher.sim(it, a.artist) >= 0.8 } || Matcher.norm(s.albumArtist.ifBlank { s.artist }).contains(Matcher.norm(a.artist)) }
        }
    }

    /** ¿Tienes el álbum completo? (sabiendo cuántas canciones trae en Deezer) */
    fun albumOwned(a: DzAlbum, lib: LibState = Library.state.value): Boolean {
        val local = album(a, lib) ?: return false
        return a.tracks > 0 && local.songs.size >= a.tracks
    }

    fun find(t: DzTrack, lib: LibState = Library.state.value): Song? {
        if (!lib.loaded || lib.songs.isEmpty()) return null
        val list = index(lib)[Matcher.norm(t.title)] ?: return null
        return list.firstOrNull { s ->
            val artistOk = s.artists.any { Matcher.sim(it, t.artist) >= 0.8 } || Matcher.sim(s.artist, t.artist) >= 0.8 ||
                Matcher.norm(s.artist).contains(Matcher.norm(t.artist))
            val durOk = t.durationSec <= 0 || s.durationMs <= 0 || abs(s.durationMs / 1000 - t.durationSec) <= 4
            artistOk && durOk
        }
    }
}
