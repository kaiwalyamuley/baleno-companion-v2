package com.baleno.companion.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File

/** The user's own photo of their car, copied into app storage (downscaled, upright). */
object CarPhoto {
    /** Bumped whenever the photo changes so screens reload it. */
    val version = MutableStateFlow(0)

    private fun file(context: Context) = File(context.filesDir, "car_photo.jpg")

    suspend fun save(context: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching false
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= 1400) sample *= 2
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: return@runCatching false

            val rotation = when (ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            val upright = if (rotation == 0f) decoded else
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, Matrix().apply { postRotate(rotation) }, true)

            file(context).outputStream().use { upright.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            version.value++
            true
        }.getOrDefault(false)
    }

    suspend fun load(context: Context): ImageBitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val f = file(context)
            if (f.exists()) BitmapFactory.decodeFile(f.path)?.asImageBitmap() else null
        }.getOrNull()
    }
}
