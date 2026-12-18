package com.meidaswell.signalradar.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

object PhotoStore {
    fun dir(context: Context): File = File(context.filesDir, "signal_photos").apply { if (!exists()) mkdirs() }

    fun safeId(signalId: String): String = signalId.replace(Regex("[^A-Za-z0-9_-]"), "_")

    fun targetFile(context: Context, signalId: String): File = File(dir(context), safeId(signalId) + ".jpg")

    /** Temp file the camera writes into, exposed through FileProvider. */
    fun cameraTempUri(context: Context, signalId: String): Pair<File, Uri> {
        val tmpDir = File(context.cacheDir, "camera").apply { if (!exists()) mkdirs() }
        val f = File(tmpDir, safeId(signalId) + "_capture.jpg")
        if (f.exists()) f.delete()
        f.createNewFile()
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", f)
        return f to uri
    }

    /** Copies/downscales an image into app storage as JPEG (max ~1280 px). Returns saved path or null. */
    fun saveFrom(context: Context, source: Uri, signalId: String): String? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (bounds.outWidth / sample > 1280 || bounds.outHeight / sample > 1280) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            var bmp: Bitmap = context.contentResolver.openInputStream(source)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return null
            val rotation = try {
                context.contentResolver.openInputStream(source)?.use { input ->
                    when (ExifInterface(input).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                        else -> 0f
                    }
                } ?: 0f
            } catch (_: Exception) { 0f }
            if (rotation != 0f) {
                val m = Matrix().apply { postRotate(rotation) }
                bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            }
            val out = targetFile(context, signalId)
            out.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            out.absolutePath
        } catch (e: Exception) {
            null
        }
    }

    fun saveFromFile(context: Context, file: File, signalId: String): String? =
        if (file.exists() && file.length() > 0) saveFrom(context, Uri.fromFile(file), signalId) else null

    fun delete(path: String?) {
        if (path.isNullOrBlank()) return
        try { File(path).delete() } catch (_: Exception) {}
    }

    fun loadThumbnail(path: String?, maxPx: Int = 256): Bitmap? {
        if (path.isNullOrBlank()) return null
        val f = File(path)
        if (!f.exists()) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            var sample = 1
            while (bounds.outWidth / sample > maxPx || bounds.outHeight / sample > maxPx) sample *= 2
            BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
        } catch (_: Exception) { null }
    }
}
