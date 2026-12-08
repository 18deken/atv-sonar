package mx.atvsonar.app.playback

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.withTimeoutOrNull
import mx.atvsonar.app.data.Collections
import mx.atvsonar.app.data.Keys
import mx.atvsonar.app.data.LibState
import mx.atvsonar.app.data.Library
import mx.atvsonar.app.data.Song
import mx.atvsonar.app.data.Store
import java.text.Normalizer

/**
 * Biblioteca navegable para Android Auto (y otros controles «browser»).
 * Pestañas: Inicio · Playlists · Álbumes · Artistas. Las canciones llevan el id «s|<colección>|<id>»
 * para que al elegir una se reproduzca toda su colección desde ahí.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class AutoLibrary(private val context: Context, private val scope: CoroutineScope) : MediaLibrarySession.Callback {

    private companion object {
        const val ROOT = "root"
        const val HOME = "tab:home"
        const val PLAYLISTS = "tab:playlists"
        const val ALBUMS = "tab:albums"
        const val ARTISTS = "tab:artists"
        const val FOLDERS = "cat:folders"
        const val SHUFFLE = "play:shuffle"
        const val COLL = "c|"
        const val SONG = "s|"
    }

    private suspend fun lib(): LibState =
        withTimeoutOrNull(8000) { Library.state.first { it.loaded } } ?: Library.state.value

    // ---------- navegación ----------

    override fun onGetLibraryRoot(
        session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        val extras = Bundle().apply {
            putBoolean("android.media.browse.SEARCH_SUPPORTED", true)
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM)
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
        }
        val root = folder(ROOT, "SONAR", null, null)
        return LibraryResult.ofItem(root, LibraryParams.Builder().setExtras(extras).build()).let { com.google.common.util.concurrent.Futures.immediateFuture(it) }
    }

    override fun onGetChildren(
        session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String,
        page: Int, pageSize: Int, params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future {
        val l = lib(); val s = Store.d
        val all: List<MediaItem> = when {
            parentId == ROOT -> listOf(
                folder(HOME, "Inicio", null, null, list = true),
                folder(PLAYLISTS, "Playlists", null, null),
                folder(ALBUMS, "Álbumes", null, null),
                folder(ARTISTS, "Artistas", null, null),
            )
            parentId == HOME -> buildList {
                if (l.songs.isNotEmpty()) add(playable(SHUFFLE, "Mezcla de todo", "${l.songs.size} canciones en orden aleatorio", l.songs.firstOrNull()))
                add(coll(Keys.LIKED, l))
                add(coll(Keys.RECENT_ADDED, l))
                if (s.playCounts.isNotEmpty()) add(coll(Keys.TOP, l))
                s.contexts.entries.sortedByDescending { it.value }.take(6).map { it.key }
                    .filter { it != Keys.LIKED && it != Keys.RECENT_ADDED && it != Keys.TOP }
                    .forEach { k -> Collections.resolve(k, l, s)?.let { add(coll(k, l)) } }
                add(folder(FOLDERS, "Carpetas", "${l.folders.size} carpetas", l.folders.firstOrNull()?.songs?.firstOrNull()))
            }.filterNotNull()
            parentId == PLAYLISTS -> (listOf(Keys.LIKED) + s.playlists.map { Keys.playlist(it.id) }).mapNotNull { coll(it, l) }
            parentId == ALBUMS -> l.albums.mapNotNull { coll(Keys.album(it.id), l) }
            parentId == ARTISTS -> l.artists.mapNotNull { coll(Keys.artist(it.name), l) }
            parentId == FOLDERS -> l.folders.mapNotNull { coll(Keys.folder(it.path), l) }
            parentId.startsWith(COLL) -> {
                val key = parentId.removePrefix(COLL)
                Collections.resolve(key, l, s)?.songs.orEmpty().map { song(key, it) }
            }
            else -> emptyList()
        }
        grant(browser, all)
        LibraryResult.ofItemList(paged(all, page, pageSize), params)
    }

    override fun onGetItem(
        session: MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> = scope.future {
        val l = lib()
        val item = when {
            mediaId.startsWith(SONG) -> l.byId[mediaId.substringAfterLast('|').toLongOrNull()]?.let { song(mediaId.removePrefix(SONG).substringBeforeLast('|'), it) }
            mediaId.startsWith(COLL) -> coll(mediaId.removePrefix(COLL), l)
            else -> mediaId.toLongOrNull()?.let { l.byId[it] }?.let { MediaItems.from(it) }
        }
        if (item != null) LibraryResult.ofItem(item, null) else LibraryResult.ofError(androidx.media3.session.SessionError.ERROR_BAD_VALUE)
    }

    // ---------- búsqueda (pantalla de búsqueda del auto) ----------

    override fun onSearch(
        session: MediaLibrarySession, browser: MediaSession.ControllerInfo, query: String, params: LibraryParams?,
    ): ListenableFuture<LibraryResult<Void>> = scope.future {
        val n = search(query, lib()).size
        session.notifySearchResultChanged(browser, query, n, params)
        LibraryResult.ofVoid()
    }

    override fun onGetSearchResult(
        session: MediaLibrarySession, browser: MediaSession.ControllerInfo, query: String,
        page: Int, pageSize: Int, params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future {
        val items = search(query, lib())
        grant(browser, items)
        LibraryResult.ofItemList(paged(items, page, pageSize), params)
    }

    private fun search(query: String, l: LibState): List<MediaItem> {
        val q = norm(query)
        if (q.isEmpty()) return emptyList()
        val artists = l.artists.filter { norm(it.name).contains(q) }.take(5).mapNotNull { coll(Keys.artist(it.name), l) }
        val albums = l.albums.filter { norm(it.title).contains(q) }.take(5).mapNotNull { coll(Keys.album(it.id), l) }
        val songs = matchSongs(q, l).take(40)
        val key = "search:" + query
        return artists + albums + songs.map { song(key, it) }
    }

    // ---------- reproducir lo elegido o lo pedido por voz ----------

    override fun onSetMediaItems(
        mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>,
        startIndex: Int, startPositionMs: Long,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future {
        val first = mediaItems.firstOrNull()
        val voice = first?.requestMetadata?.searchQuery
        when {
            first != null && first.mediaId.isEmpty() && voice != null -> playFromSearch(voice, first.requestMetadata.extras)
            mediaItems.size == 1 && (first!!.mediaId.startsWith(SONG) || first.mediaId.startsWith(COLL) || first.mediaId == SHUFFLE) -> expand(first.mediaId)
            else -> MediaSession.MediaItemsWithStartPosition(mediaItems.map { fill(it) }, startIndex, startPositionMs)
        }
    }

    override fun onAddMediaItems(
        mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>,
    ): ListenableFuture<MutableList<MediaItem>> = scope.future {
        val l = lib()
        mediaItems.flatMap { item ->
            val id = item.mediaId
            when {
                id.startsWith(SONG) -> listOfNotNull(l.byId[id.substringAfterLast('|').toLongOrNull()]?.let { MediaItems.from(it) })
                id.startsWith(COLL) -> Collections.resolve(id.removePrefix(COLL), l, Store.d)?.songs.orEmpty().map { MediaItems.from(it) }
                else -> listOf(fill(item))
            }
        }.toMutableList()
    }

    /** Botón «play» de audífonos/auto cuando la app estaba cerrada: retoma la última fila. */
    override fun onPlaybackResumption(
        mediaSession: MediaSession, controller: MediaSession.ControllerInfo,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future {
        val l = lib()
        val q = Store.d.queue
        val keep = q.ids.withIndex().filter { l.byId.containsKey(it.value) }
        val items = keep.map { MediaItems.from(l.byId[it.value]!!) }
        val idx = keep.indexOfFirst { it.index == q.index }
        MediaSession.MediaItemsWithStartPosition(items, idx.coerceAtLeast(0), if (idx >= 0) q.positionMs else 0)
    }

    private suspend fun expand(mediaId: String): MediaSession.MediaItemsWithStartPosition {
        val l = lib()
        if (mediaId == SHUFFLE) {
            val list = l.songs.shuffled()
            remember(Keys.ALL, "Todas tus canciones", list)
            return MediaSession.MediaItemsWithStartPosition(list.map { MediaItems.from(it) }, 0, 0)
        }
        val (key, songId) = if (mediaId.startsWith(SONG)) {
            mediaId.removePrefix(SONG).substringBeforeLast('|') to mediaId.substringAfterLast('|').toLongOrNull()
        } else mediaId.removePrefix(COLL) to null
        val songs = if (key.startsWith("search:")) listOfNotNull(songId?.let { l.byId[it] })
        else Collections.resolve(key, l, Store.d)?.songs.orEmpty()
        val start = songs.indexOfFirst { it.id == songId }.coerceAtLeast(0)
        if (!key.startsWith("search:")) Collections.resolve(key, l, Store.d)?.let { remember(key, it.title, songs) }
        return MediaSession.MediaItemsWithStartPosition(songs.map { MediaItems.from(it) }, start, 0)
    }

    /** «Ok Google, pon X en SONAR»: artista → sus canciones; álbum → el álbum; si no, canciones que coincidan. */
    private suspend fun playFromSearch(query: String, extras: Bundle?): MediaSession.MediaItemsWithStartPosition {
        val l = lib()
        val q = norm(query)
        val artistHint = extras?.getString(android.provider.MediaStore.EXTRA_MEDIA_ARTIST)?.let { norm(it) }
        val albumHint = extras?.getString(android.provider.MediaStore.EXTRA_MEDIA_ALBUM)?.let { norm(it) }
        val songs: List<Song> = when {
            q.isEmpty() -> l.songs.shuffled()
            else -> {
                val album = l.albums.firstOrNull { norm(it.title) == (albumHint ?: q) } ?: l.albums.firstOrNull { albumHint != null && norm(it.title).contains(albumHint) }
                val artist = l.artists.firstOrNull { norm(it.name) == (artistHint ?: q) } ?: l.artists.firstOrNull { norm(it.name).contains(artistHint ?: q) }
                val direct = matchSongs(q, l)
                when {
                    album != null -> album.songs
                    direct.isNotEmpty() && (artist == null || norm(direct.first().title) == q || q.contains(norm(direct.first().title))) -> direct
                    artist != null -> artist.songs.shuffled()
                    else -> direct
                }
            }
        }
        return MediaSession.MediaItemsWithStartPosition(songs.map { MediaItems.from(it) }, 0, 0)
    }

    private fun matchSongs(q: String, l: LibState): List<Song> {
        val words = q.split(' ').filter { it.isNotEmpty() }
        return l.songs.filter { s -> val t = norm("${s.title} ${s.artist} ${s.album}"); words.all { t.contains(it) } }
            .sortedByDescending { norm(it.title).startsWith(q) || q.contains(norm(it.title)) }
    }

    // ---------- construcción de elementos ----------

    private fun folder(id: String, title: String, subtitle: String?, art: Song?, list: Boolean = false): MediaItem {
        val extras = Bundle().apply {
            if (list) putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
        }
        return MediaItem.Builder().setMediaId(id).setMediaMetadata(
            MediaMetadata.Builder().setTitle(title).setSubtitle(subtitle).setIsBrowsable(true).setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                .apply { art?.let { setArtworkUri(ArtProvider.uri(it.albumId, it.id)) } }
                .setExtras(extras).build(),
        ).build()
    }

    private fun playable(id: String, title: String, subtitle: String, art: Song?): MediaItem =
        MediaItem.Builder().setMediaId(id).setMediaMetadata(
            MediaMetadata.Builder().setTitle(title).setSubtitle(subtitle).setIsBrowsable(false).setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_PLAYLIST)
                .apply { art?.let { setArtworkUri(ArtProvider.uri(it.albumId, it.id)) } }.build(),
        ).build()

    private fun coll(key: String, l: LibState): MediaItem? {
        val c = Collections.resolve(key, l, Store.d) ?: return null
        val type = when (c.kind) {
            mx.atvsonar.app.data.CollKind.ALBUM -> MediaMetadata.MEDIA_TYPE_ALBUM
            mx.atvsonar.app.data.CollKind.ARTIST -> MediaMetadata.MEDIA_TYPE_ARTIST
            mx.atvsonar.app.data.CollKind.PLAYLIST, mx.atvsonar.app.data.CollKind.LIKED -> MediaMetadata.MEDIA_TYPE_PLAYLIST
            else -> MediaMetadata.MEDIA_TYPE_FOLDER_MIXED
        }
        val art = c.artSongs.firstOrNull()
        val photo = c.kind == mx.atvsonar.app.data.CollKind.ARTIST && mx.atvsonar.app.data.ArtistPhotos.file(context, c.title) != null
        return MediaItem.Builder().setMediaId(COLL + key).setMediaMetadata(
            MediaMetadata.Builder().setTitle(c.title).setSubtitle(c.subtitle).setIsBrowsable(true).setIsPlayable(c.songs.isNotEmpty())
                .setMediaType(type)
                .apply {
                    if (mx.atvsonar.app.data.Covers.supports(key) && mx.atvsonar.app.data.Covers.file(context, key) != null) setArtworkUri(ArtProvider.coverUri(key))
                    else if (photo) setArtworkUri(ArtProvider.artistUri(c.title))
                    else art?.let { setArtworkUri(ArtProvider.uri(it.albumId, it.id)) }
                }.build(),
        ).build()
    }

    private fun song(key: String, s: Song): MediaItem = MediaItems.from(s).buildUpon().setMediaId(SONG + key + "|" + s.id).build()

    private fun fill(item: MediaItem): MediaItem {
        if (item.localConfiguration != null) return item
        val id = item.mediaId.toLongOrNull() ?: return item
        return item.buildUpon().setUri(MediaItems.uriOf(id)).build()
    }

    private fun <T : Any> paged(list: List<T>, page: Int, size: Int): ImmutableList<T> {
        if (size <= 0 || size == Int.MAX_VALUE) return ImmutableList.copyOf(list)
        val from = (page * size).coerceAtMost(list.size)
        return ImmutableList.copyOf(list.subList(from, (from + size).coerceAtMost(list.size)))
    }

    /** El auto lee las portadas desde nuestro proveedor: se le da permiso de lectura a ese paquete. */
    private fun grant(browser: MediaSession.ControllerInfo, items: List<MediaItem>) {
        val pkg = browser.packageName
        if (pkg == context.packageName) return
        items.forEach { it.mediaMetadata.artworkUri?.let { u -> runCatching { context.grantUriPermission(pkg, u, Intent.FLAG_GRANT_READ_URI_PERMISSION) } } }
    }

    /** Para que la app muestre «Reproduciendo desde…» y lo cuente en Recientes. */
    private fun remember(key: String, label: String, songs: List<Song>) {
        Store.recordContext(key)
        Store.saveQueue(Store.d.queue.copy(contextKey = key, contextLabel = label, ids = songs.map { it.id }, index = 0, positionMs = 0))
    }

    private fun norm(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").trim()
}
