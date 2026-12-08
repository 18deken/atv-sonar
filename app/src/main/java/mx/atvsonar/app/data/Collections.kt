package mx.atvsonar.app.data

enum class CollKind(val label: String) {
    LIKED("Playlist"), PLAYLIST("Playlist"), ALBUM("Álbum"), ARTIST("Artista"), FOLDER("Carpeta"),
    GENRE("Género"), SMART("Lista"),
}

data class Coll(
    val key: String,
    val kind: CollKind,
    val title: String,
    val subtitle: String,
    val songs: List<Song>,
    val artSongs: List<Song>,  // canciones cuyas portadas forman la imagen
)

object Collections {
    fun resolve(key: String, lib: LibState, s: StoreData): Coll? {
        val (type, arg) = key.substringBefore(':') to key.substringAfter(':', "")
        return when (type) {
            Keys.LIKED -> {
                val songs = s.likes.entries.sortedByDescending { it.value }.mapNotNull { lib.byId[it.key] }
                Coll(key, CollKind.LIKED, "Tus me gusta", "Playlist · ${count(songs.size)}", songs, songs)
            }
            Keys.RECENT_ADDED -> {
                val songs = lib.songs.sortedByDescending { it.dateAdded }.take(150)
                Coll(key, CollKind.SMART, "Agregadas recientemente", "Lo último que llegó a tus carpetas", songs, songs)
            }
            Keys.TOP -> {
                val songs = lib.songs.filter { (s.playCounts[it.id] ?: 0) > 0 }
                    .sortedByDescending { s.playCounts[it.id] ?: 0 }.take(100)
                Coll(key, CollKind.SMART, "Tus más escuchadas", "Lo que más pones", songs, songs)
            }
            Keys.ALL -> Coll(key, CollKind.SMART, "Todas tus canciones", count(lib.songs.size), lib.songs, lib.songs.shuffled().take(4))
            "album" -> lib.albumById[arg.toLongOrNull()]?.let { a ->
                Coll(key, CollKind.ALBUM, a.title, listOfNotNull(a.artist, a.year.takeIf { it > 0 }?.toString()).joinToString(" · "), a.songs, a.songs)
            }
            "artist" -> lib.artist(arg)?.let { a ->
                val ordered = a.songs.sortedWith(compareByDescending<Song> { s.playCounts[it.id] ?: 0 }.thenBy { it.title.lowercase() })
                Coll(key, CollKind.ARTIST, a.name, "${count(a.songs.size)} · ${a.albums.size} ${if (a.albums.size == 1) "álbum" else "álbumes"}", ordered, ordered)
            }
            "playlist" -> s.playlists.firstOrNull { it.id == arg }?.let { p ->
                val songs = p.songIds.mapNotNull { lib.byId[it] }
                Coll(key, CollKind.PLAYLIST, p.name, "Playlist · ${count(songs.size)}", songs, songs)
            }
            "folder" -> lib.folderByPath[arg]?.let { f ->
                Coll(key, CollKind.FOLDER, f.name, FolderRules.pretty(f.path.substringBeforeLast('/')), f.songs, f.songs)
            }
            "genre" -> lib.genres[arg]?.let { list ->
                val songs = list.sortedBy { it.title.lowercase() }
                Coll(key, CollKind.GENRE, arg, "Género · ${count(songs.size)}", songs, songs)
            }
            else -> null
        }
    }

    fun count(n: Int) = if (n == 1) "1 canción" else "$n canciones"
}
