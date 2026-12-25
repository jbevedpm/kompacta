package app.camara2004

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlin.math.max

/** Saves to the phone's gallery (Pictures/Kompacta) and lists only what this app took. */
class Store(private val c: Context) {
    companion object {
        const val ALBUM = "Kompacta"
        private val IMAGES: Uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        private val VIDEOS: Uri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        fun isVideo(u: Uri) = u.toString().contains("/video/")
    }

    fun save(data: ByteArray, name: String, mime: String = "image/jpeg", ext: String = "jpg"): Uri = save(data.inputStream(), name, mime, ext)

    fun save(data: InputStream, name: String, mime: String, ext: String): Uri {
        val video = mime.startsWith("video")
        val table = if (video) VIDEOS else IMAGES
        val folder = if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
        val v = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$name.$ext")
            put(MediaStore.Images.Media.MIME_TYPE, mime)
            put(MediaStore.Images.Media.DATE_TAKEN, System.currentTimeMillis())
        }
        val r = c.contentResolver
        if (Build.VERSION.SDK_INT >= 29) {
            v.put(MediaStore.Images.Media.RELATIVE_PATH, "$folder/$ALBUM")
            v.put(MediaStore.Images.Media.IS_PENDING, 1)
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(folder), ALBUM)
            dir.mkdirs()
            var f = File(dir, "$name.$ext"); var n = 1
            while (f.exists()) f = File(dir, "$name-${n++}.$ext")
            @Suppress("DEPRECATION")
            v.put(MediaStore.Images.Media.DATA, f.path)
        }
        val uri = r.insert(table, v) ?: throw IOException("sin lugar en la galería")
        try {
            (r.openOutputStream(uri) ?: throw IOException("no se pudo escribir")).use { o -> data.use { it.copyTo(o, 1 shl 16) } }
            if (Build.VERSION.SDK_INT >= 29) {
                r.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            }
        } catch (e: Exception) {
            r.delete(uri, null, null)
            throw e
        }
        return uri
    }

    fun list(): List<Uri> {
        // Both tables number their rows from the same list, so the id tells which came first
        val out = ArrayList<Pair<Long, Uri>>()
        try {
            for ((table, names) in listOf(IMAGES to "%", VIDEOS to "KMP%")) c.contentResolver.query(
                table, arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.Images.Media.BUCKET_DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?", arrayOf(ALBUM, names), null,
            )?.use { while (it.moveToNext()) { val id = it.getLong(0); out.add(id to ContentUris.withAppendedId(table, id)) } }
        } catch (_: SecurityException) {
            // Android 9 without storage permission: nothing to show
        }
        return out.sortedBy { it.first }.map { it.second }
    }

    fun delete(uri: Uri): Boolean = try {
        c.contentResolver.delete(uri, null, null) > 0
    } catch (_: SecurityException) { false }

    /** The first picture of a video. */
    fun cover(uri: Uri): Bitmap? {
        val m = MediaMetadataRetriever()
        return try { m.setDataSource(c, uri); m.getFrameAtTime(0) } finally { m.release() }
    }

    /** Decodes any picture upright (EXIF applied) with its long side at most [side]. */
    fun load(uri: Uri, side: Int): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, uri)) { d, info, _ ->
            val s = side.toFloat() / max(info.size.width, info.size.height)
            if (s < 1f) d.setTargetSize(max(1, (info.size.width * s).toInt()), max(1, (info.size.height * s).toInt()))
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            d.setTargetColorSpace(android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.SRGB))
        }
}
