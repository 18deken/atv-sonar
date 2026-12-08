package mx.atvsonar.app.data

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.palette.graphics.Palette
import java.util.concurrent.ConcurrentHashMap

/** Carga portadas desde MediaStore (o la imagen incrustada en el archivo) con caché en memoria. */
object ArtLoader {
    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val missing: MutableSet<String> = java.util.Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    private val colors = ConcurrentHashMap<Long, Int>()

    fun bucket(px: Int) = when {
        px <= 160 -> 160
        px <= 360 -> 360
        else -> 720
    }

    fun cached(albumId: Long, px: Int): Bitmap? = cache.get("$albumId:${bucket(px)}")
    fun isMissing(albumId: Long, px: Int) = "$albumId:${bucket(px)}" in missing
    fun cachedColor(albumId: Long): Int? = colors[albumId]

    fun load(context: Context, albumId: Long, songId: Long, px: Int): Bitmap? {
        val size = bucket(px)
        val key = "$albumId:$size"
        cache.get(key)?.let { return it }
        if (key in missing) return null
        val bmp = (if (albumId < Scanner.SYNTH_ALBUM) fromStore(context, albumId, size) else null)
            ?: embedded(context, songId, size)
            ?: TagReader.cover(context, songId)?.let { b -> decodeSampled({ b }, size) }
        if (bmp == null) missing += key else cache.put(key, bmp)
        return bmp
    }

    /** Color dominante oscurecido para fondos (estilo Spotify). */
    fun color(context: Context, albumId: Long, songId: Long): Int? {
        colors[albumId]?.let { return it }
        val bmp = load(context, albumId, songId, 160) ?: return null
        val p = Palette.from(bmp).maximumColorCount(16).generate()
        val c = p.getDarkVibrantColor(p.getDominantColor(p.getMutedColor(0xFF333333.toInt())))
        colors[albumId] = c
        return c
    }

    fun clearMisses() = missing.clear()
    fun clearAll() { missing.clear(); cache.evictAll(); colors.clear() }

    private fun fromStore(context: Context, albumId: Long, size: Int): Bitmap? = runCatching {
        if (Build.VERSION.SDK_INT >= 29) {
            context.contentResolver.loadThumbnail(
                ContentUris.withAppendedId(MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI, albumId), Size(size, size), null,
            )
        } else {
            val uri = Uri.parse("content://media/external/audio/albumart/$albumId")
            decodeSampled({ context.contentResolver.openInputStream(uri)!!.use { s -> s.readBytes() } }, size)
        }
    }.getOrNull()

    private fun embedded(context: Context, songId: Long, size: Int): Bitmap? = runCatching {
        if (songId <= 0) return null
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, songId))
            val bytes = r.embeddedPicture ?: return null
            decodeSampled({ bytes }, size)
        } finally { runCatching { r.release() } }
    }.getOrNull()

    private fun decodeSampled(bytes: () -> ByteArray, size: Int): Bitmap? {
        val b = bytes()
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(b, 0, b.size, o)
        var sample = 1
        while (o.outWidth / (sample * 2) >= size && o.outHeight / (sample * 2) >= size) sample *= 2
        return BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }
}
