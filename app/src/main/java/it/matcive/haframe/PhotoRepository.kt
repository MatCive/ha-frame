package it.matcive.haframe

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

/** Gestisce le foto salvate nella memoria dell'app (Android/data/<pkg>/files/photos). */
class PhotoRepository(context: Context) {

    val dir: File = File(context.getExternalFilesDir(null) ?: context.filesDir, "photos").apply { mkdirs() }

    fun list(): List<File> =
        dir.listFiles { f -> f.isFile && f.extension.lowercase() in EXTENSIONS }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()

    fun count() = list().size

    /** Restituisce il file solo se il nome è "sicuro" e sta dentro la cartella foto. */
    fun resolve(name: String): File? {
        if (name.isBlank() || name.contains('/') || name.contains('\\') || name.startsWith(".")) return null
        val f = File(dir, name)
        return if (f.exists() && f.parentFile?.canonicalPath == dir.canonicalPath) f else null
    }

    fun delete(name: String): Boolean = resolve(name)?.delete() ?: false

    /** Salva un nuovo file; il nome viene ripulito e reso univoco. */
    fun save(originalName: String, input: InputStream): File {
        val ext = originalName.substringAfterLast('.', "jpg").lowercase().let { if (it in EXTENSIONS) it else "jpg" }
        val base = originalName.substringBeforeLast('.')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trim('_', '.')
            .take(60)
            .ifEmpty { "foto" }
        var target = File(dir, "$base.$ext")
        var i = 1
        while (target.exists()) target = File(dir, "${base}_${i++}.$ext")
        val tmp = File(dir, ".upload_${System.nanoTime()}")
        tmp.outputStream().use { out -> input.copyTo(out) }
        if (!isDecodable(tmp)) {
            tmp.delete()
            throw IllegalArgumentException("Il file non è un'immagine valida")
        }
        tmp.renameTo(target)
        return target
    }

    private fun isDecodable(f: File): Boolean {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.absolutePath, o)
        return o.outWidth > 0 && o.outHeight > 0
    }

    fun totalBytes(): Long = list().sumOf { it.length() }

    fun thumbnailJpeg(f: File, size: Int = 320): ByteArray? {
        val bmp = decode(f, size, size) ?: return null
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 80, out)
        bmp.recycle()
        return out.toByteArray()
    }

    companion object {
        val EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")

        /**
         * Decodifica ridimensionando (inSampleSize) per non saturare la memoria
         * dei tablet più vecchi, e ruota secondo i dati EXIF.
         */
        fun decode(f: File, reqW: Int, reqH: Int): Bitmap? = try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, bounds)
            if (bounds.outWidth <= 0) null else {
                val rotation = exifRotation(f)
                val (w, h) = if (rotation == 90 || rotation == 270)
                    bounds.outHeight to bounds.outWidth else bounds.outWidth to bounds.outHeight
                var sample = 1
                while (w / (sample * 2) >= reqW && h / (sample * 2) >= reqH) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                val bmp = BitmapFactory.decodeFile(f.absolutePath, opts)
                if (bmp == null || rotation == 0) bmp else {
                    val m = Matrix().apply { postRotate(rotation.toFloat()) }
                    Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true).also {
                        if (it != bmp) bmp.recycle()
                    }
                }
            }
        } catch (e: OutOfMemoryError) {
            System.gc(); null
        } catch (e: Exception) {
            null
        }

        private fun exifRotation(f: File): Int = try {
            when (ExifInterface(f.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        } catch (e: Exception) { 0 }
    }
}
