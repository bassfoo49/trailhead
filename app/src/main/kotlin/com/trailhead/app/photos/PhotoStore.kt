package com.trailhead.app.photos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max

/** Trailhead and pin photos, stored (downsized) in the app's private storage. */
object PhotoStore {
    private const val MAX_SIDE_PX = 1_600
    private val SAFE_NAME = Regex("[A-Za-z0-9-]{1,64}\\.jpg")

    private fun dir(context: Context) = File(context.filesDir, "photos").apply { mkdirs() }

    fun file(context: Context, name: String): File? {
        if (!SAFE_NAME.matches(name)) return null
        return File(dir(context), name).takeIf { it.exists() }
    }

    fun delete(context: Context, name: String) {
        if (SAFE_NAME.matches(name)) File(dir(context), name).delete()
    }

    /** Copies a picture the user picked, scaled down so photos stay small. Returns its file name, or null. */
    suspend fun import(context: Context, uri: Uri): String? =
        save(context, ImageDecoder.createSource(context.contentResolver, uri))

    /** Where the camera app should write the next picture. */
    fun captureUri(context: Context): Uri {
        val file = captureFile(context)
        file.parentFile?.mkdirs()
        file.delete()
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    /** Copies the camera's picture into the photo folder and removes the temporary file. */
    suspend fun importCapture(context: Context): String? {
        val file = captureFile(context)
        if (!file.exists()) return null
        val name = save(context, ImageDecoder.createSource(file))
        file.delete()
        return name
    }

    private fun captureFile(context: Context) = File(File(context.cacheDir, "photos_tmp"), "capture.jpg")

    private suspend fun save(context: Context, source: ImageDecoder.Source): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE // so it can be re-encoded
                    val longest = max(info.size.width, info.size.height)
                    decoder.setTargetSampleSize((longest / MAX_SIDE_PX).coerceAtLeast(1))
                }
                val name = UUID.randomUUID().toString() + ".jpg"
                FileOutputStream(File(dir(context), name)).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                bitmap.recycle()
                name
            }.getOrNull()
        }
}
