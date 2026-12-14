package com.netlet.marketplace.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.State
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * When the tab bar steps out of the way, on the owner's word: it slides away
 * once the shopper has scrolled *down a little* and comes back as soon as
 * they scroll up — never on the first point of a scroll. The web's
 * `tabBarScroll.ts` and the iPhone's `TabBarScroll`, number for number, and
 * tested on the web's cases.
 *
 * The rule is the distance travelled in one direction, reset whenever the
 * direction turns: `TUCK_AFTER` down sends it away, `SHOW_AFTER` up brings it
 * back, so a small bounce either way changes nothing. Near the top of a page
 * it is always there, and at its foot too, where there is nothing more to
 * scroll to. A single move longer than a screen is a jump, not somebody
 * scrolling, and shows it. Distances are dp.
 */
data class TabBarScroll(
    /** Out of the way. */
    val away: Boolean = false,
    /** Distance travelled since the direction last turned: down is positive. */
    val travel: Float = 0f,
    /** The scroll position this was decided at. */
    val y: Float = 0f,
) {
    fun next(y: Float, viewport: Float, height: Float): TabBarScroll {
        val delta = y - this.y
        if (y <= TOP_ZONE) return TabBarScroll(y = y)
        if (y + viewport >= height - 2) return TabBarScroll(y = y)
        if (abs(delta) > viewport) return TabBarScroll(y = y)
        if (delta == 0f) return this
        if (delta > 0) {
            val travel = max(this.travel, 0f) + delta
            return TabBarScroll(away = away || travel >= TUCK_AFTER, travel = travel, y = y)
        }
        val travel = min(this.travel, 0f) + delta
        return TabBarScroll(away = away && -travel < SHOW_AFTER, travel = travel, y = y)
    }

    companion object {
        /** How far down, in one go, before the bar slides away. */
        const val TUCK_AFTER = 64f
        /** How far back up before it returns. */
        const val SHOW_AFTER = 12f
        /** Within this of the top of a page the bar is always shown. */
        const val TOP_ZONE = 96f
    }
}

/**
 * Follows every vertical scroll of the page under it, through nested
 * scrolling, so no page has to report its own: a list's consumed distance is
 * the page moving, a scroll down that nothing could take is the page's foot
 * (the bar shown, the page having kept its room), and one up that nothing
 * could take is its top, which puts the count back to nought — a page Back
 * restores half-way down starts counting from where it is. Holds its state in
 * a plain field, so a scroll draws nothing again; only a flip is handed on.
 */
class TabBarFollower(
    private val density: () -> Float,
    private val changed: (Boolean) -> Unit,
) : NestedScrollConnection {
    /** The page's height on screen, in pixels; set as it is laid out. */
    var viewportPx = 0f
    private var state = TabBarScroll()

    /** A new page starts with the bar shown. */
    fun reset() {
        val was = state.away
        state = TabBarScroll()
        if (was) changed(false)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        follow(consumed.y, available.y)
        return Offset.Zero
    }

    /** One scroll step: what the page took and what was left, in pixels, as nested scrolling hands them over. */
    fun follow(consumedY: Float, availableY: Float) {
        val px = density()
        val viewport = if (viewportPx > 0) viewportPx / px else Float.MAX_VALUE
        val y = state.y - consumedY / px
        val was = state.away
        state = when {
            availableY < -0.5f -> TabBarScroll(y = y)
            availableY > 0.5f -> TabBarScroll()
            else -> state.next(y, viewport, Float.MAX_VALUE)
        }
        if (state.away != was) changed(state.away)
    }
}

/** The tab bar's slide out of the way, nought to one, for what floats over it to ride down with. */
val LocalTabBarSlide = staticCompositionLocalOf<State<Float>?> { null }

/** How far the tab bar's room is above the system's bar: its height and its gap. */
val TAB_BAR_HEIGHT = 72.dp

/** The curve the bar slides on: the web's `.tab-bar`, 380ms on the sheets' curve. */
val TabBarEasing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

/**
 * What floats over the tab bar rides down into the room it left while it is
 * away (the web's `.rides-tab-bar`). Read in the layout pass, so the slide
 * moves it without drawing anything again.
 */
fun Modifier.ridesTabBar(slide: State<Float>?): Modifier =
    if (slide == null) this else layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) {
            placeable.placeRelative(0, (slide.value * TAB_BAR_HEIGHT.toPx()).roundToInt())
        }
    }
