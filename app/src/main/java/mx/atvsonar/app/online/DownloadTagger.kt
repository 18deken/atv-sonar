package mx.atvsonar.app.online

import android.os.ParcelFileDescriptor
import androidx.work.Data
import androidx.work.workDataOf
import com.kyant.taglib.Picture
import com.kyant.taglib.TagLib
import mx.atvsonar.app.data.Covers
import mx.atvsonar.app.data.Http
import java.io.File

/** Pasa una ficha de Deezer por WorkManager (solo admite tipos simples). */
object DzWork {
    fun toData(t: DzTrack): Array<Pair<String, Any?>> = arrayOf(
        "dz_id" to t.id, "dz_title" to t.title, "dz_artist" to t.artist, "dz_artist_id" to t.artistId,
        "dz_album" to t.album, "dz_album_id" to t.albumId, "dz_dur" to t.durationSec,
        "dz_cover_s" to t.coverSmall, "dz_cover_b" to t.coverBig, "dz_track" to t.trackNumber, "dz_disc" to t.discNumber,
    )

    fun fromData(d: Data): DzTrack? {
        val id = d.getLong("dz_id", 0L).takeIf { it != 0L } ?: return null
        return DzTrack(
            id = id, title = d.getString("dz_title").orEmpty(), artist = d.getString("dz_artist").orEmpty(),
            artistId = d.getLong("dz_artist_id", 0), album = d.getString("dz_album").orEmpty(),
            albumId = d.getLong("dz_album_id", 0), durationSec = d.getInt("dz_dur", 0),
            coverSmall = d.getString("dz_cover_s"), coverBig = d.getString("dz_cover_b"),
            trackNumber = d.getInt("dz_track", 0), discNumber = d.getInt("dz_disc", 0),
        )
    }
}

/** Escribe en el archivo descargado los datos y la portada de Deezer. */
object DownloadTagger {
    /** Devuelve el nombre de archivo sugerido «Artista - Título.ext». */
    suspend fun tag(file: File, track: DzTrack): String {
        val d = runCatching { DeezerCatalog.details(track) }.getOrElse {
            DzDetails(track.title, track.artist, track.album, track.artist, "", track.trackNumber, track.discNumber, "", track.coverBig, "")
        }
        val cover = d.coverUrl?.let { url -> runCatching { Http.bytes(url) }.getOrNull() }
            ?.let { Covers.squareJpeg(it, 1000) ?: it }

        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_WRITE).use { pfd ->
            val current = TagLib.getMetadata(pfd.dup().detachFd(), false)?.propertyMap ?: HashMap()
            val map = HashMap<String, Array<String>>(current)
            // se quitan las etiquetas que puso yt-dlp desde el video (descripción, url, etc.)
            listOf("COMMENT", "DESCRIPTION", "SYNOPSIS", "PURL", "URL", "WWWAUDIOSOURCE").forEach { map.remove(it) }
            fun put(k: String, v: String) { if (v.isBlank()) map.remove(k) else map[k] = arrayOf(v.trim()) }
            put("TITLE", d.title)
            put("ARTIST", d.artist)
            put("ALBUM", d.album)
            put("ALBUMARTIST", d.albumArtist)
            put("DATE", d.year)
            put("TRACKNUMBER", if (d.track > 0) d.track.toString() else "")
            put("DISCNUMBER", if (d.disc > 0) d.disc.toString() else "")
            put("GENRE", d.genre)
            put("ISRC", d.isrc)
            TagLib.savePropertyMap(pfd.dup().detachFd(), map)
            if (cover != null) {
                TagLib.savePictures(pfd.dup().detachFd(), arrayOf(Picture(cover, "", "Front Cover", "image/jpeg")))
            }
        }
        val name = "${d.artist.substringBefore(",").trim()} - ${d.title}"
            .replace(Regex("[\\\\/:*?\"<>|]"), "_").take(150).trim()
        return "$name.${file.extension}"
    }
}
