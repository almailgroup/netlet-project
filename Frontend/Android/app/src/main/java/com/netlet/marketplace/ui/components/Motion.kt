package com.netlet.marketplace.ui.components

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry
import kotlin.math.min

/*
 * The app's shared motion, on the owner's word ("enhance the animations across
 * all the pages in the app") — the iPhone's `Motion.swift` in Compose. Each
 * piece answers something the shopper did or waited for: a page opened or
 * left, content arriving, a press. None moves by itself. Opacity, scale and
 * short slides only, and every one is a cut with the phone's animations off
 * (Compose scales its durations by the phone's animator scale).
 */

/** How the pages move between each other. */
object PageMotion {
    /** A page pushed or popped: Material's shared axis along the reading line. */
    const val PUSH_MS = 300
    /** How far the pages slide, as a share of the width: a nudge, not a sweep. */
    const val SLIDE_SHARE = 0.1f
    /** Between two tabs: the old fades out, then the new fades and settles in. */
    const val TAB_OUT_MS = 90
    const val TAB_IN_MS = 210
    /** Material's emphasized easing: quick out of the start, long settle. */
    val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    private val TAB_ROUTES = setOf("home", "categories", "deals", "profile", "cart")

    /** A move between two of the tab bar's own pages, which fade through rather than slide. */
    fun betweenTabs(from: String?, to: String?): Boolean = from in TAB_ROUTES && to in TAB_ROUTES

    /** The pixels a page slides by: a tenth of the width, toward the reading line's end going forward. */
    fun slide(width: Int, forward: Boolean, rtl: Boolean): Int {
        val distance = (width * SLIDE_SHARE).toInt()
        val sign = if (forward != rtl) 1 else -1
        return distance * sign
    }
}

/** The NavHost's four transitions, read from where the move starts and ends. */
fun AnimatedContentTransitionScope<NavBackStackEntry>.pageEnter(forward: Boolean, rtl: Boolean): EnterTransition {
    if (PageMotion.betweenTabs(initialState.destination.route, targetState.destination.route)) {
        return fadeIn(tween(PageMotion.TAB_IN_MS, delayMillis = PageMotion.TAB_OUT_MS, easing = LinearOutSlowInEasing)) +
            scaleIn(tween(PageMotion.TAB_IN_MS, delayMillis = PageMotion.TAB_OUT_MS, easing = PageMotion.Emphasized), initialScale = 0.96f)
    }
    return slideInHorizontally(tween(PageMotion.PUSH_MS, easing = PageMotion.Emphasized)) { width -> PageMotion.slide(width, forward, rtl) } +
        fadeIn(tween(PageMotion.PUSH_MS - PageMotion.TAB_OUT_MS, delayMillis = PageMotion.TAB_OUT_MS, easing = LinearOutSlowInEasing))
}

fun AnimatedContentTransitionScope<NavBackStackEntry>.pageExit(forward: Boolean, rtl: Boolean): ExitTransition {
    if (PageMotion.betweenTabs(initialState.destination.route, targetState.destination.route)) {
        return fadeOut(tween(PageMotion.TAB_OUT_MS))
    }
    return slideOutHorizontally(tween(PageMotion.PUSH_MS, easing = PageMotion.Emphasized)) { width -> -PageMotion.slide(width, forward, rtl) } +
        fadeOut(tween(PageMotion.TAB_OUT_MS))
}

/** How far a pressed tile gives: at most 4%, and never more than ten points across. */
object PressGive {
    const val MOST = 0.04f
    const val POINTS = 10f

    /** The scale for a tile `widthPx` wide when ten points are `pointsPx`. */
    fun scale(widthPx: Float, pointsPx: Float): Float = 1f - min(MOST, pointsPx / maxOf(widthPx, 1f))
}

/**
 * A tile or a row giving under a finger and springing back as it lifts. Hand
 * the same `source` to the tile's `clickable`. First in the chain, so the
 * tile's clip and background give with it.
 */
fun Modifier.givesUnderFinger(source: InteractionSource): Modifier = composed {
    val pressed by source.collectIsPressedAsState()
    val pressure by animateFloatAsState(if (pressed) 1f else 0f, spring(dampingRatio = 0.55f, stiffness = 700f), label = "give")
    graphicsLayer {
        val scale = 1f - (1f - PressGive.scale(size.width, PressGive.POINTS.dp.toPx())) * pressure
        scaleX = scale
        scaleY = scale
    }
}

/** What arrives after a wait fades in: a lazy page's item, the first time its key appears. */
private val ARRIVE: FiniteAnimationSpec<Float> = tween(280, easing = LinearOutSlowInEasing)

/**
 * A lazy list's item that fades in when it arrives after the page has drawn —
 * the shelves after their outline, the orders after theirs. Items there from
 * the list's first frame, and items scrolled into view, hold still: a lazy list
 * animates only keys that are new to it. Nothing slides: the placement is left
 * alone, so a row never moves under a finger.
 */
fun LazyItemScope.arrives(): Modifier = Modifier.animateItem(fadeInSpec = ARRIVE, placementSpec = null, fadeOutSpec = null)

fun LazyGridItemScope.arrives(): Modifier = Modifier.animateItem(fadeInSpec = ARRIVE, placementSpec = null, fadeOutSpec = null)

/** A heart beats once for its own press, never for a saved list arriving. */
object HeartBeat {
    /** How long after a press a change of the heart counts as that press's answer: a sheet may ask first. */
    const val WINDOW_MS = 60_000L

    fun beats(pressedAt: Long?, now: Long): Boolean = pressedAt != null && now - pressedAt in 0..WINDOW_MS
}

/**
 * A heart's glyph growing and springing back when it fills or empties after
 * the shopper pressed it (the web's `[data-pop]`, the iPhone's `HeartBeat`).
 * A heart that changes because the saved list arrived holds still.
 */
fun Modifier.beatsWhenPressed(hearted: Boolean, pressedAt: Long?): Modifier = composed {
    val scale = remember { Animatable(1f) }
    var was by remember { mutableStateOf(hearted) }
    val pressed by rememberUpdatedState(pressedAt)
    LaunchedEffect(hearted) {
        if (hearted == was) return@LaunchedEffect
        was = hearted
        if (!HeartBeat.beats(pressed, System.currentTimeMillis())) return@LaunchedEffect
        scale.animateTo(1.3f, tween(110, easing = FastOutSlowInEasing))
        scale.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 600f))
    }
    graphicsLayer { scaleX = scale.value; scaleY = scale.value }
}

/**
 * A count that rolls to its new digits: up as it grows, down as it shrinks
 * (the iPhone's `.numericText()`), for the steppers. The old and the new are
 * drawn together only while they pass.
 */
@Composable
fun RollingCount(value: Int, style: TextStyle, modifier: Modifier = Modifier) {
    AnimatedContent(
        targetState = value,
        modifier = modifier,
        contentAlignment = Alignment.Center,
        transitionSpec = {
            val up = targetState > initialState
            (slideInVertically(tween(220, easing = PageMotion.Emphasized)) { if (up) it / 2 else -it / 2 } + fadeIn(tween(160)))
                .togetherWith(slideOutVertically(tween(220, easing = PageMotion.Emphasized)) { if (up) -it / 2 else it / 2 } + fadeOut(tween(120)))
                .using(SizeTransform(clip = true))
        },
        label = "count",
    ) { shown ->
        Text("$shown", style = style, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

/**
 * A tile's whole press — it gives under the finger, clipped to its shape, with
 * the ripple it always had. In place of `.clip(shape).clickable(…)`.
 */
fun Modifier.tilePress(shape: Shape, role: Role? = null, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    givesUnderFinger(source).clip(shape).clickable(interactionSource = source, indication = LocalIndication.current, role = role, onClick = onClick)
}
