package com.netlet.marketplace.core

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A shopper's photo made ready on the phone before it goes up — the iPhone's
 * `ImagePreparation.jpeg`, by the shared rule (`MediaRules`): turned the way
 * the camera held it, shrunk so its long side is at most `maxEdge`, and
 * written as a JPEG under `maxUploadBytes`. One smaller than `minEdge` on its
 * short side is refused, since it would not look sharp on the shop.
 */
object PhotoPrep {
    sealed class Problem(message: String) : Exception(message) {
        data object Unreadable : Problem("media.notAnImage")
        data object TooSmall : Problem("media.tooSmall")
        data object TooLarge : Problem("media.tooLarge")
    }

    fun jpeg(bytes: ByteArray, rules: MediaRules = MediaRules()): ByteArray {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw Problem.Unreadable
        if (min(bounds.outWidth, bounds.outHeight) < rules.minEdge) throw Problem.TooSmall
        // Decode no larger than twice what is kept, so a 48-megapixel photo never sits whole in memory.
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= rules.maxEdge * 2) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: throw Problem.Unreadable
        val long = max(decoded.width, decoded.height)
        val scale = if (long > rules.maxEdge) rules.maxEdge.toFloat() / long else 1f
        val matrix = Matrix().apply {
            if (scale < 1f) postScale(scale, scale)
            orientation(bytes)?.let { postRotate(it) }
        }
        val shaped = if (matrix.isIdentity) decoded else Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        var quality = 85
        while (true) {
            val out = ByteArrayOutputStream()
            shaped.compress(Bitmap.CompressFormat.JPEG, quality, out)
            if (out.size() <= rules.maxUploadBytes) return out.toByteArray()
            if (quality <= 45) throw Problem.TooLarge
            quality -= 10
        }
    }

    /** The turn the camera recorded, in degrees, or null when it took none. */
    private fun orientation(bytes: ByteArray): Float? = runCatching {
        when (ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> null
        }
    }.getOrNull()

    /** The size the shrunk photo will be, for a test: the long side held to [maxEdge]. */
    fun shrunkSize(width: Int, height: Int, maxEdge: Int): Pair<Int, Int> {
        val long = max(width, height)
        if (long <= maxEdge) return width to height
        val scale = maxEdge.toFloat() / long
        return (width * scale).roundToInt() to (height * scale).roundToInt()
    }
}
