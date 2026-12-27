package com.netlet.marketplace.ui.components

import android.graphics.Matrix
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * The new logo's roof as a path, in the logo picture's own pixels
 * (`brand-logo.png`, 968 × 431) — the iPhone's `LogoMark`, number for number:
 * two rounded bars at forty-five degrees, mirrored about the middle, and a
 * navy dot near each foot. Fitted to the owner's file, so the drawn roof and
 * the file's roof are the same pixels but for two in a thousand, and the
 * opening's window opens exactly where the orange was. Drawn, not a picture,
 * so it is as sharp at a hundred times its size as at its own.
 */
object LogoMark {
    /** The picture's size, in its pixels. */
    const val WIDTH = 968f
    const val HEIGHT = 431f
    /** The logo's own navy, the letters' and the dots'. */
    const val NAVY = 0xFF1A2E51
    /** The line the two bars mirror about. */
    const val AXIS = 520f
    /** Inside the roof where its two bars overlap, under the notch and over the inside corner: the point the zoom goes into. */
    const val APEX_X = 520f
    const val APEX_Y = 64.75f
    /** How far the nearest edge of the roof is from the apex. */
    const val APEX_REACH = 18.88f
    /** The left bar: its middle, length, thickness and corner, before it is turned up to the right. */
    private const val BAR_X = 393.58f
    private const val BAR_Y = 154.35f
    private const val BAR_LENGTH = 332f
    private const val BAR_THICKNESS = 78.84f
    private const val BAR_CORNER = 20.09f
    /** The left foot's dot. */
    const val DOT_X = 305.52f
    const val DOT_Y = 247.29f
    const val DOT_RADIUS = 23.11f

    /** The roof, both bars, without its dots. A new path each time, since the caller transforms it. */
    fun roof(): Path {
        val left = Path().apply {
            addRoundRect(RectF(-BAR_LENGTH / 2, -BAR_THICKNESS / 2, BAR_LENGTH / 2, BAR_THICKNESS / 2), BAR_CORNER, BAR_CORNER, Path.Direction.CW)
            transform(Matrix().apply { setRotate(-45f); postTranslate(BAR_X, BAR_Y) })
        }
        val right = Path(left).apply { transform(Matrix().apply { setValues(floatArrayOf(-1f, 0f, 2 * AXIS, 0f, 1f, 0f, 0f, 0f, 1f)) }) }
        return Path(left).apply { op(right, Path.Op.UNION) }
    }

    /** The two dots. */
    fun dots(): Path = Path().apply {
        addCircle(DOT_X, DOT_Y, DOT_RADIUS, Path.Direction.CW)
        addCircle(2 * AXIS - DOT_X, DOT_Y, DOT_RADIUS, Path.Direction.CW)
    }

    /**
     * Where the picture's pixels go on screen: the logo `width` wide and
     * centred in a `w` × `h` box at zoom 1, and scaled by `zoom` about the
     * apex, which stays where it is.
     */
    fun placement(w: Float, h: Float, width: Float, zoom: Float): Matrix {
        val rest = width / WIDTH
        val anchorX = w / 2 + (APEX_X - WIDTH / 2) * rest
        val anchorY = h / 2 + (APEX_Y - HEIGHT / 2) * rest
        val scale = rest * zoom
        return Matrix().apply {
            setTranslate(-APEX_X, -APEX_Y)
            postScale(scale, scale)
            postTranslate(anchorX, anchorY)
        }
    }

    /**
     * The zoom at which the roof round the apex covers the whole screen: the
     * roof's nearest edge has to be past the screen's farthest corner from
     * the apex, with `spare` to spare.
     */
    fun zoomToCover(w: Float, h: Float, width: Float, spare: Float): Float {
        val rest = width / WIDTH
        val rise = abs(APEX_Y - HEIGHT / 2) * rest
        val farthest = hypot(w / 2, h / 2 + rise) + spare
        return max(1f, farthest / (APEX_REACH * rest))
    }

    /** The two shapes made once: the opening places them afresh on every frame, and joining the two bars is the slow part. */
    private val roofShape by lazy { roof() }
    private val dotsShape by lazy { dots() }

    /** The roof placed on screen. */
    fun placedRoof(w: Float, h: Float, width: Float, zoom: Float): Path =
        Path().also { roofShape.transform(placement(w, h, width, zoom), it) }

    /** The dots placed on screen. */
    fun placedDots(w: Float, h: Float, width: Float, zoom: Float): Path =
        Path().also { dotsShape.transform(placement(w, h, width, zoom), it) }

    /** Where the whole picture goes on screen: left, top, right, bottom. */
    fun placedPicture(w: Float, h: Float, width: Float, zoom: Float): RectF =
        RectF(0f, 0f, WIDTH, HEIGHT).also { placement(w, h, width, zoom).mapRect(it) }
}
