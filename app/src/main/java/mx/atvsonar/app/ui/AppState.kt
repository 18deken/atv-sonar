package mx.atvsonar.app.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import mx.atvsonar.app.data.Song

sealed interface Route {
    data object Home : Route
    data object Search : Route
    data object Library : Route
    data class Coll(val key: String) : Route
    data object Settings : Route
    data object Downloads : Route
    data object Folders : Route
    data class Browse(val path: String?, val pick: PickMode = PickMode.NONE) : Route
    data class AddSongs(val playlistId: String) : Route
    data class TagEdit(val songId: Long) : Route
    data class AutoTag(val key: String) : Route
    data class SelectDelete(val key: String) : Route
    // catálogo online (Deezer)
    data class OnlineArtist(val id: Long, val name: String) : Route
    data class OnlineAlbum(val id: Long, val title: String) : Route
    data class OnlineList(val key: String, val title: String) : Route
    /** Vista solo local de una colección (la que se abre desde «En tu biblioteca»). */
    data class LocalColl(val key: String) : Route
}

/** Elegir versión cuando no hay una coincidencia clara. */
data class ChooseReq(
    val track: mx.atvsonar.app.online.DzTrack,
    val result: mx.atvsonar.app.online.MatchResult,
    val onPick: (mx.atvsonar.app.data.YtCandidate) -> Unit,
)

enum class PickMode { NONE, INCLUDE, EXCLUDE }

enum class LibFilter(val label: String) { PLAYLISTS("Playlists"), ALBUMS("Álbumes"), ARTISTS("Artistas"), FOLDERS("Carpetas"), SONGS("Canciones") }

data class MenuReq(val song: Song, val contextKey: String = "")

@Stable
class AppState {
    var tab by mutableIntStateOf(0)
    val stacks = listOf(
        mutableStateListOf<Route>(Route.Home),
        mutableStateListOf<Route>(Route.Search),
        mutableStateListOf<Route>(Route.Library),
        mutableStateListOf<Route>(Route.Downloads),
    )
    val route: Route get() = stacks[tab].last()

    var playerOpen by mutableStateOf(false)
    var queueOpen by mutableStateOf(false)
    var menu by mutableStateOf<MenuReq?>(null)
    var addToPlaylist by mutableStateOf<List<Song>?>(null)
    var createPlaylist by mutableStateOf<List<Song>?>(null)
    var createSheet by mutableStateOf(false)
    var sleepOpen by mutableStateOf(false)
    var confirmExclude by mutableStateOf<String?>(null)
    var confirmDelete by mutableStateOf<List<Song>?>(null)
    var confirmUnlike by mutableStateOf<Song?>(null)
    var choose by mutableStateOf<ChooseReq?>(null)
    var resolvingId by mutableStateOf<Long?>(null)    // canción online que se está buscando
    var pickArtistFor by mutableStateOf<String?>(null) // elegir a mano el perfil en línea de este artista
    var lyricsOpen by mutableStateOf(false)
    var lyricsEditor by mutableStateOf(false)
    var lyricsSources by mutableStateOf(false)
    var artistPhotoFor by mutableStateOf<String?>(null)
    var coverFor by mutableStateOf<String?>(null)
    var toast by mutableStateOf<String?>(null)
    var libFilter by mutableStateOf<LibFilter?>(null)

    fun go(r: Route) {
        playerOpen = false; queueOpen = false; lyricsOpen = false; lyricsEditor = false
        val s = stacks[tab]
        if (s.last() != r) s.add(r)
    }

    fun selectTab(i: Int) {
        playerOpen = false; queueOpen = false
        if (tab == i) { val s = stacks[i]; while (s.size > 1) s.removeAt(s.lastIndex) } else tab = i
    }

    /** Devuelve false si ya no hay a dónde regresar. */
    fun back(): Boolean {
        when {
            lyricsEditor -> lyricsEditor = false
            lyricsOpen -> lyricsOpen = false
            queueOpen -> queueOpen = false
            playerOpen -> playerOpen = false
            stacks[tab].size > 1 -> stacks[tab].removeAt(stacks[tab].lastIndex)
            tab == 2 && libFilter != null -> libFilter = null
            tab != 0 -> tab = 0
            else -> return false
        }
        return true
    }

    fun openLibrary(filter: LibFilter?) {
        libFilter = filter
        tab = 2
        val s = stacks[2]; while (s.size > 1) s.removeAt(s.lastIndex)
    }

    fun say(msg: String) { toast = msg }

    /** «+»: agrega a Tus me gusta; si ya estaba, pide confirmar porque quitarla borra el archivo. */
    fun toggleLike(song: Song) {
        if (song.id < 0) return
        if (mx.atvsonar.app.data.Store.isLiked(song.id)) confirmUnlike = song else mx.atvsonar.app.data.Store.like(song.id)
    }
}

val LocalApp = compositionLocalOf { AppState() }
val LocalBottomPad = compositionLocalOf<Dp> { 0.dp }
