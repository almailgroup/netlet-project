package com.netlet.marketplace.core

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** One of the fixes a product photo was given on the way in (3.3.4), the web's `Fix`: its name is what the seller is told. */
enum class PhotoFix(val labelKey: String) {
    TRIMMED("media.fixTrimmed"),
    SQUARED("media.fixSquared"),
    LEVELLED("media.fixLevelled"),
    RESIZED("media.fixResized"),
}

/** A photo made ready to store: a JPEG the server takes, and what was done to it. */
class PreparedPhoto(val jpeg: ByteArray, val width: Int, val height: Int, val fixes: List<PhotoFix>) {
    /** Whether anything but the resize happened: what makes "Fixed" worth offering. */
    val changed: Boolean get() = fixes.any { it != PhotoFix.RESIZED }
}

/**
 * A seller's photo, fixed and made ready to store — the iPhone's
 * `PhotoFixer`, which is the web's `Shared/commerce/media.ts` and
 * `lib/preparePhoto.ts`, rule for rule, so a photo added from an Android
 * phone gets what one added in a browser or on an iPhone does.
 *
 * In order, and each only where it applies: **trim** a border of one colour,
 * when the four corners agree what that colour is; **square** it on that
 * colour with a margin, so a grid of cards lines up; **level** a flat photo,
 * every channel together and capped, so nothing is tinted or blown out;
 * **shrink** to the longest edge the shop stores and re-encode, which also
 * drops the camera's location. Each one that happened is named, and the
 * seller chooses between this and the photo as they took it.
 *
 * The decisions are plain arithmetic over ARGB pixels, tested on the shared
 * rule's own cases; only [prepare] touches a picture.
 */
object PhotoFixer {
    data class Rgb(val r: Int, val g: Int, val b: Int)
    data class Box(val x: Int, val y: Int, val width: Int, val height: Int)

    /** Within this many levels of each other, two colours are the same background. */
    const val BACKGROUND_TOLERANCE = 18

    /** The working copy is analysed at most this large: reading every pixel of a 12-megapixel photo stalls a phone. */
    const val ANALYSIS_EDGE = 2400

    /** How far apart two colours are, as the largest channel difference. */
    fun gap(a: Rgb, b: Rgb): Int = max(abs(a.r - b.r), max(abs(a.g - b.g), abs(a.b - b.b)))

    fun pixel(data: IntArray, width: Int, x: Int, y: Int): Rgb {
        val p = data[y * width + x]
        return Rgb((p shr 16) and 0xff, (p shr 8) and 0xff, p and 0xff)
    }

    /** The average colour round a picture's edge, to widen it with when it has no one background colour (`edgeColour` on the web). */
    fun edgeColour(data: IntArray, width: Int, height: Int): Rgb {
        if (width <= 0 || height <= 0 || data.size < width * height) return Rgb(255, 255, 255)
        var r = 0L
        var g = 0L
        var b = 0L
        var count = 0
        fun add(x: Int, y: Int) {
            val p = pixel(data, width, x, y)
            r += p.r; g += p.g; b += p.b; count++
        }
        for (x in 0 until width) { add(x, 0); add(x, height - 1) }
        for (y in 0 until height) { add(0, y); add(width - 1, y) }
        return Rgb((r / count).toInt(), (g / count).toInt(), (b / count).toInt())
    }

    /** The background colour, when the four corners agree on one; null for a photo with no uniform border, which is then neither trimmed nor padded. */
    fun uniformBackground(data: IntArray, width: Int, height: Int): Rgb? {
        if (width <= 2 || height <= 2 || data.size < width * height) return null
        val inset = max(1, (min(width, height) * 0.01).toInt())
        val corners = listOf(
            pixel(data, width, inset, inset),
            pixel(data, width, width - 1 - inset, inset),
            pixel(data, width, inset, height - 1 - inset),
            pixel(data, width, width - 1 - inset, height - 1 - inset),
        )
        if (corners.drop(1).any { gap(it, corners[0]) > BACKGROUND_TOLERANCE }) return null
        fun average(channel: (Rgb) -> Int): Int = (corners.sumOf(channel) / 4.0).roundToInt()
        return Rgb(average { it.r }, average { it.g }, average { it.b })
    }

    /** The smallest box holding everything that is not background, or null for a blank frame. Sampled on a grid rather than every pixel. */
    fun contentBox(data: IntArray, width: Int, height: Int, background: Rgb): Box? {
        val step = max(1, min(width, height) / 400)
        var minX = width
        var minY = height
        var maxX = -1
        var maxY = -1
        var y = 0
        while (y < height) {
            var x = 0
            while (x < width) {
                if (gap(pixel(data, width, x, y), background) > BACKGROUND_TOLERANCE) {
                    if (x < minX) minX = x
                    if (y < minY) minY = y
                    if (x > maxX) maxX = x
                    if (y > maxY) maxY = y
                }
                x += step
            }
            y += step
        }
        if (maxX < 0) return null
        minX = max(0, minX - step)
        minY = max(0, minY - step)
        maxX = min(width - 1, maxX + step)
        maxY = min(height - 1, maxY + step)
        return Box(minX, minY, maxX - minX + 1, maxY - minY + 1)
    }

    /** The square a trimmed product sits in, with this share of margin on each side. */
    fun squareAround(box: Box, margin: Double = 0.08): Int = (max(box.width, box.height) * (1 + margin * 2)).roundToInt()

    /**
     * The black and white points to stretch to, or null when the photo
     * already spans the range. The histogram is of every channel value
     * together, the darkest and lightest half-percent are clipped, and the
     * points are capped — black at 40, white at 215 — so the strongest lift
     * is about a third: measured on brightness and uncapped, a dim brown
     * product came out maroon.
     */
    fun levels(histogram: IntArray, total: Int): Pair<Int, Int>? {
        if (histogram.size != 256) return null
        val clip = total * 0.005
        var low = 0
        var seen = 0
        while (low < 255 && (seen + histogram[low]) <= clip) {
            seen += histogram[low]
            low++
        }
        var high = 255
        seen = 0
        while (high > 0 && (seen + histogram[high]) <= clip) {
            seen += histogram[high]
            high--
        }
        // Already close to full range, or too narrow to stretch without inventing detail.
        if ((low <= 10 && high >= 245) || high - low < 64) return null
        return min(low, 40) to max(high, 215)
    }

    /** A lookup table that stretches `low..high` to `0..255`. */
    fun levelsTable(low: Int, high: Int): IntArray = IntArray(256) { value ->
        ((value - low) * 255.0 / (high - low)).roundToInt().coerceIn(0, 255)
    }

    /**
     * The photo made ready to store. With [fix] false only the shrink and the
     * re-encode happen: the seller's framing, kept as they took it, still has
     * to be a size and a type NetLet stores. [square] widens or heightens a
     * picture that is not square to one, on its own background or the colour
     * round its edge, and never crops it — what a picture NetLet AI drew for a
     * card gets if the model kept the photo's shape. A picture whose result
     * is under `minEdge` is refused as too small.
     */
    fun prepare(bytes: ByteArray, fix: Boolean, square: Boolean = false, rules: MediaRules = MediaRules()): PreparedPhoto {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw PhotoPrep.Problem.Unreadable
        val turn = turnOf(bytes)
        val sideways = turn == 90f || turn == 270f
        val fullWidth = if (sideways) bounds.outHeight else bounds.outWidth
        val fullHeight = if (sideways) bounds.outWidth else bounds.outHeight
        val fixes = mutableListOf<PhotoFix>()

        // The working copy, upright, on white, at most ANALYSIS_EDGE on its long side.
        val scale = min(1.0, ANALYSIS_EDGE.toDouble() / max(fullWidth, fullHeight))
        val workWidth = max(1, (fullWidth * scale).roundToInt())
        val workHeight = max(1, (fullHeight * scale).roundToInt())
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= max(workWidth, workHeight)) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: throw PhotoPrep.Problem.Unreadable
        val work = Bitmap.createBitmap(workWidth, workHeight, Bitmap.Config.ARGB_8888)
        Canvas(work).apply {
            drawColor(Color.WHITE)
            val placed = Matrix().apply {
                // Turned about the decoded picture's middle, then fitted to the working copy.
                postRotate(turn ?: 0f, decoded.width / 2f, decoded.height / 2f)
                val turnedBox = RectF(0f, 0f, decoded.width.toFloat(), decoded.height.toFloat()).also { mapRect(it) }
                postTranslate(-turnedBox.left, -turnedBox.top)
                postScale(workWidth / turnedBox.width(), workHeight / turnedBox.height())
            }
            drawBitmap(decoded, placed, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        var pixels: IntArray? = null
        fun pixelsOf(): IntArray = pixels ?: IntArray(workWidth * workHeight).also { work.getPixels(it, 0, workWidth, 0, 0, workWidth, workHeight); pixels = it }

        var source = Box(0, 0, workWidth, workHeight)
        var background: Rgb? = null
        if (fix) {
            val data = pixelsOf()
            background = uniformBackground(data, workWidth, workHeight)
            val box = background?.let { contentBox(data, workWidth, workHeight, it) }
            if (box != null && (box.width < workWidth * 0.97 || box.height < workHeight * 0.97)) {
                source = box
                fixes += PhotoFix.TRIMMED
            }
        }

        // Squared on its own background, with a margin, when there is one.
        var side = if (fix && background != null) squareAround(source) else 0
        val notSquare = abs(source.width - source.height) > max(source.width, source.height) * 0.02
        // Or squared because the card needs it, padded and never cut.
        if (side == 0 && square && notSquare) {
            side = max(source.width, source.height)
            if (background == null) background = edgeColour(pixelsOf(), workWidth, workHeight)
        }
        val wantedWidth = if (side > 0) side else source.width
        val wantedHeight = if (side > 0) side else source.height
        val shrink = min(1.0, rules.maxEdge.toDouble() / max(wantedWidth, wantedHeight))
        val outWidth = (wantedWidth * shrink).roundToInt()
        val outHeight = (wantedHeight * shrink).roundToInt()
        if (min(outWidth, outHeight) < rules.minEdge) throw PhotoPrep.Problem.TooSmall
        if (shrink < 1 || scale < 1 || sample > 1) fixes += PhotoFix.RESIZED

        val out = Bitmap.createBitmap(outWidth, outHeight, Bitmap.Config.ARGB_8888)
        Canvas(out).apply {
            val from = Rect(source.x, source.y, source.x + source.width, source.y + source.height)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            val fill = background
            if (side > 0 && fill != null) {
                drawColor(Color.rgb(fill.r, fill.g, fill.b))
                val drawWidth = (source.width * shrink).toFloat()
                val drawHeight = (source.height * shrink).toFloat()
                val left = (outWidth - drawWidth) / 2f
                val top = (outHeight - drawHeight) / 2f
                drawBitmap(work, from, RectF(left, top, left + drawWidth, top + drawHeight), paint)
            } else {
                drawColor(Color.WHITE)
                drawBitmap(work, from, RectF(0f, 0f, outWidth.toFloat(), outHeight.toFloat()), paint)
            }
        }
        if (side > 0 && notSquare) fixes += PhotoFix.SQUARED

        if (fix) {
            val data = IntArray(outWidth * outHeight)
            out.getPixels(data, 0, outWidth, 0, 0, outWidth, outHeight)
            // Every channel value, not brightness — see `levels`.
            val histogram = IntArray(256)
            for (p in data) {
                histogram[(p shr 16) and 0xff]++
                histogram[(p shr 8) and 0xff]++
                histogram[p and 0xff]++
            }
            levels(histogram, outWidth * outHeight * 3)?.let { (low, high) ->
                val table = levelsTable(low, high)
                for (i in data.indices) {
                    val p = data[i]
                    data[i] = (0xff shl 24) or (table[(p shr 16) and 0xff] shl 16) or (table[(p shr 8) and 0xff] shl 8) or table[p and 0xff]
                }
                out.setPixels(data, 0, outWidth, 0, 0, outWidth, outHeight)
                fixes += PhotoFix.LEVELLED
            }
        }

        // Quality steps down until it fits, though at 1200 pixels it nearly always fits first time.
        for (quality in listOf(86, 76, 64, 50, 35)) {
            val stream = ByteArrayOutputStream()
            out.compress(Bitmap.CompressFormat.JPEG, quality, stream)
            if (stream.size() <= rules.maxUploadBytes) return PreparedPhoto(stream.toByteArray(), outWidth, outHeight, fixes)
        }
        throw PhotoPrep.Problem.TooLarge
    }

    /** The same JPEG written again at a lower [quality], lighter for a route that takes about a megabyte. */
    fun recompress(jpeg: ByteArray, quality: Int): ByteArray {
        val picture = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size) ?: return jpeg
        return ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
    }

    /** The turn the camera recorded, in degrees, or null when it took none. */
    private fun turnOf(bytes: ByteArray): Float? = runCatching {
        when (ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> null
        }
    }.getOrNull()
}
