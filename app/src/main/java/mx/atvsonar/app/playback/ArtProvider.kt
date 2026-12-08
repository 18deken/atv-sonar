package mx.atvsonar.app.playback

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import mx.atvsonar.app.data.ArtLoader
import java.io.File
import java.io.FileNotFoundException

/** Sirve las portadas como JPEG para Android Auto y la pantalla de bloqueo (content://mx.atvsonar.app.art/album/<id>?song=<id>). */
class ArtProvider : ContentProvider() {
    companion object {
        const val AUTHORITY = "mx.atvsonar.app.art"
        fun uri(albumId: Long, songId: Long): Uri = Uri.parse("content://$AUTHORITY/album/$albumId?song=$songId")
        fun coverUri(collKey: String): Uri = Uri.parse("content://$AUTHORITY/cover/${Uri.encode(collKey)}")
        fun artistUri(name: String): Uri = Uri.parse("content://$AUTHORITY/artist/${mx.atvsonar.app.data.ArtistPhotos.hash(name)}?name=${Uri.encode(name)}")
    }

    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val ctx = context ?: throw FileNotFoundException()
        if (uri.pathSegments.firstOrNull() == "cover") {
            val f = mx.atvsonar.app.data.Covers.file(ctx, uri.pathSegments.getOrNull(1) ?: "") ?: throw FileNotFoundException("sin portada")
            return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
        }
        if (uri.pathSegments.firstOrNull() == "artist") {
            val name = uri.getQueryParameter("name") ?: throw FileNotFoundException()
            val f = mx.atvsonar.app.data.ArtistPhotos.file(ctx, name) ?: throw FileNotFoundException("sin foto")
            return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
        }
        val albumId = uri.pathSegments.getOrNull(1)?.toLongOrNull() ?: throw FileNotFoundException(uri.toString())
        val songId = uri.getQueryParameter("song")?.toLongOrNull() ?: 0L
        val dir = File(ctx.cacheDir, "art").apply { mkdirs() }
        val f = File(dir, "$albumId.jpg")
        if (!f.exists() || f.length() == 0L) {
            val bmp = ArtLoader.load(ctx, albumId, songId, 360) ?: throw FileNotFoundException("sin portada")
            val tmp = File(dir, "$albumId.tmp")
            tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            tmp.renameTo(f)
        }
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri) = "image/jpeg"
    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
}
