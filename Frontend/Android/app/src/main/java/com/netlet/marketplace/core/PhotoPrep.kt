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
        data object BannerTooSmall : Problem("ads.bannerTooSmall")
    }

    /**
     * A home banner: the largest box of [aspect] the picture holds, centred,
     * at most [maxWidth] wide — the web's `prepareBanner` and the iPhone's
     * crop, so the preview is what the home page draws. A crop narrower than
     * [minWidth] is refused.
     */
    fun banner(bytes: ByteArray, aspect: Double, minWidth: Int, maxWidth: Int): ByteArray {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw Problem.Unreadable
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxWidth * 2) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: throw Problem.Unreadable
        val turned = orientation(bytes)?.let { degrees ->
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, Matrix().apply { postRotate(degrees) }, true)
        } ?: decoded
        val (cropWidth, cropHeight) = bannerCrop(turned.width, turned.height, aspect)
        if (cropWidth * sample < minWidth) throw Problem.BannerTooSmall
        val (width, height) = bannerSize(cropWidth, aspect, maxWidth)
        val cropped = Bitmap.createBitmap(turned, (turned.width - cropWidth) / 2, (turned.height - cropHeight) / 2, cropWidth, cropHeight)
        val drawn = Bitmap.createScaledBitmap(cropped, width, height, true)
        val out = ByteArrayOutputStream()
        drawn.compress(Bitmap.CompressFormat.JPEG, 86, out)
        return out.toByteArray()
    }

    /** The largest centred box of [aspect] a picture this size holds. */
    fun bannerCrop(width: Int, height: Int, aspect: Double): Pair<Int, Int> =
        if (width.toDouble() / height >= aspect) (height * aspect).roundToInt().coerceAtMost(width) to height
        else width to (width / aspect).roundToInt().coerceAtMost(height)

    /** What the crop is drawn at: its own width, held to [maxWidth], and the height the aspect gives. */
    fun bannerSize(cropWidth: Int, aspect: Double, maxWidth: Int): Pair<Int, Int> {
        val width = min(cropWidth, maxWidth)
        return width to (width / aspect).roundToInt()
    }

    /**
     * A photo for search, as the data URL `search.photo` takes
     * (`acceptablePhoto`): turned the way the camera held it, shrunk to
     * [maxEdge] on its long side, a JPEG stepped down in quality until the
     * URL is under [maxChars] (the iPhone's `PhotoShrinker`). Null when it
     * cannot be read or will not fit.
     */
    fun searchDataUrl(bytes: ByteArray, maxEdge: Int, maxChars: Int): String? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxEdge * 2) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        return searchDataUrl(decoded, maxEdge, maxChars, orientation(bytes))
    }

    /** The same from a picture already decoded — the camera's preview. */
    fun searchDataUrl(picture: Bitmap, maxEdge: Int, maxChars: Int, turn: Float? = null): String? {
        val long = max(picture.width, picture.height)
        val scale = if (long > maxEdge) maxEdge.toFloat() / long else 1f
        val matrix = Matrix().apply {
            if (scale < 1f) postScale(scale, scale)
            turn?.let { postRotate(it) }
        }
        val shaped = if (matrix.isIdentity) picture else Bitmap.createBitmap(picture, 0, 0, picture.width, picture.height, matrix, true)
        for (quality in listOf(80, 65, 50, 35)) {
            val out = ByteArrayOutputStream()
            shaped.compress(Bitmap.CompressFormat.JPEG, quality, out)
            val url = "data:image/jpeg;base64," + android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)
            if (url.length <= maxChars) return url
        }
        return null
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

    /**
     * A square picture — a subcategory's — the iPhone's `squareJPEG`: turned
     * the way the camera held it, the largest centred square, drawn at most
     * [edge] on a side, a JPEG under `maxUploadBytes`. One whose short side is
     * under `minEdge` is refused.
     */
    fun square(bytes: ByteArray, edge: Int, rules: MediaRules = MediaRules()): ByteArray {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw Problem.Unreadable
        if (min(bounds.outWidth, bounds.outHeight) < rules.minEdge) throw Problem.TooSmall
        var sample = 1
        while (min(bounds.outWidth, bounds.outHeight) / (sample * 2) >= edge * 2) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: throw Problem.Unreadable
        val turned = orientation(bytes)?.let { degrees ->
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, Matrix().apply { postRotate(degrees) }, true)
        } ?: decoded
        val (side, x, y) = squareCrop(turned.width, turned.height)
        val cropped = Bitmap.createBitmap(turned, x, y, side, side)
        val drawn = if (side > edge) Bitmap.createScaledBitmap(cropped, edge, edge, true) else cropped
        var quality = 86
        while (true) {
            val out = ByteArrayOutputStream()
            drawn.compress(Bitmap.CompressFormat.JPEG, quality, out)
            if (out.size() <= rules.maxUploadBytes) return out.toByteArray()
            if (quality <= 46) throw Problem.TooLarge
            quality -= 10
        }
    }

    /** The largest centred square a picture this size holds: its side, and where it starts. */
    fun squareCrop(width: Int, height: Int): Triple<Int, Int, Int> {
        val side = min(width, height)
        return Triple(side, (width - side) / 2, (height - side) / 2)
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

    /**
     * A picture to look at, decoded no larger than it needs to be: the
     * largest power-of-two step down whose long side still holds [maxEdge].
     * A maker's original can be 4,000 pixels a side, 64 MB once decoded,
     * and a sheet of them drawn whole could run the phone out of memory.
     * Call it off the main thread.
     */
    fun preview(bytes: ByteArray, maxEdge: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxEdge) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    /** The size the shrunk photo will be, for a test: the long side held to [maxEdge]. */
    fun shrunkSize(width: Int, height: Int, maxEdge: Int): Pair<Int, Int> {
        val long = max(width, height)
        if (long <= maxEdge) return width to height
        val scale = maxEdge.toFloat() / long
        return (width * scale).roundToInt() to (height * scale).roundToInt()
    }
}
