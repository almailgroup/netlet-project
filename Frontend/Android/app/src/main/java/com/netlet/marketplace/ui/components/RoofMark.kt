package com.netlet.marketplace.ui.components

import android.graphics.Matrix
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * NetLet's roof, the app icon's mark, as a path in the icon's own 1024-point
 * grid — the iPhone's `RoofMark`, line for line: two bars at forty-five
 * degrees meeting at the apex, their caps making the notch on top, with a
 * hole near each foot. Drawn, not a picture, so it is as sharp at a hundred
 * times its size as at its own.
 */
object RoofMark {
    /** The mark's box in the icon's grid. */
    val box = RectF(145f, 312f, 879f, 712f)
    /** Inside the roof where its two bars overlap, under the notch and over the inside corner: the point the zoom goes into. */
    const val APEX_X = 512f
    const val APEX_Y = 390f
    /** How far the nearest edge of the roof is from the apex, in the grid: the notch above and the inside corner below are both this close. */
    const val APEX_REACH = 28f

    /** The roof, holes cut, in the grid. A new path each time, since the caller transforms it. */
    fun path(): Path {
        val s = (1 / sqrt(2.0)).toFloat()
        // A bar laid flat — along it, then across it — before it is turned.
        val flat = Path().apply {
            addRoundRect(RectF(-490 * s, 775 * s, -490 * s + 640 * s, 775 * s + 155 * s), 22f, 22f, Path.Direction.CW)
        }
        // Turned forty-five degrees up to the right: the left bar.
        val left = Path(flat).apply { transform(Matrix().apply { setValues(floatArrayOf(s, s, 0f, -s, s, 0f, 0f, 0f, 1f)) }) }
        // Mirrored across the middle: the right bar.
        val right = Path(left).apply { transform(Matrix().apply { setValues(floatArrayOf(-1f, 0f, 1024f, 0f, 1f, 0f, 0f, 0f, 1f)) }) }
        val holes = Path().apply {
            addOval(RectF(189f, 605f, 251f, 667f), Path.Direction.CW)
            addOval(RectF(773f, 605f, 835f, 667f), Path.Direction.CW)
        }
        return Path(left).apply {
            op(right, Path.Op.UNION)
            op(holes, Path.Op.DIFFERENCE)
        }
    }

    /**
     * Where the grid goes on screen: the mark `width` wide and centred in a
     * `w` × `h` box at zoom 1, and scaled by `zoom` about the apex, which
     * stays where it is.
     */
    fun placement(w: Float, h: Float, width: Float, zoom: Float): Matrix {
        val rest = width / box.width()
        val anchorX = w / 2 + (APEX_X - box.centerX()) * rest
        val anchorY = h / 2 + (APEX_Y - box.centerY()) * rest
        val scale = rest * zoom
        return Matrix().apply {
            setTranslate(-APEX_X, -APEX_Y)
            postScale(scale, scale)
            postTranslate(anchorX, anchorY)
        }
    }

    /**
     * The zoom at which the roof round the apex covers the whole screen: the
     * nearest edge of the roof has to be past the farthest edge of the
     * screen, with `spare` to spare.
     */
    fun zoomToCover(w: Float, h: Float, width: Float, spare: Float): Float {
        val rest = width / box.width()
        val farthest = max(w, h) / 2 + abs(APEX_Y - box.centerY()) * rest + spare
        return max(1f, farthest / (APEX_REACH * rest))
    }

    /** The roof placed on screen. */
    fun placed(w: Float, h: Float, width: Float, zoom: Float): Path = path().apply { transform(placement(w, h, width, zoom)) }
}
