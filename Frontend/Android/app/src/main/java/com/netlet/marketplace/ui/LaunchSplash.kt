package com.netlet.marketplace.ui

import android.app.Activity
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.ui.components.LogoMark
import com.netlet.marketplace.ui.components.assetBitmap
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The app opening, the iPhone's `LaunchSplash`, with the new logo on the
 * owner's word ("remove the old logo completely and keep the new logo"): the
 * launch white, the logo — the navy name under its orange roof — springing
 * into place, and then the shop seen *through* the roof as it rushes at the
 * viewer. The roof is a window onto the app, and it grows until the window is
 * the screen. One clock, three beats, nothing that glows:
 * - **0.00** — the white, and the logo springs up into its place, a little
 *   past its size and back; the sound starts with a soft rising pop.
 * - **0.30** — it lands: the chime's first bell and a light tap together.
 * - **0.62** — a breath in, then the zoom: the letters and the orange fade out
 *   as the roof grows into the apex by an even share of its size a frame, a
 *   little faster toward the end (`LaunchMotion`), until the screen is all
 *   window at 1.46. The shop settles from a little large to its own
 *   size behind it (`revealing`).
 *
 * The logo is the owner's file (`brand-logo.png`) and the window is drawn
 * (`LogoMark`, fitted to the file): one path, the screen with the roof cut out
 * of it, and the roof's two navy dots drawn over the window, as on the logo.
 * A cold launch only (`MainActivity`), never under a screen test. With the
 * phone's animations off the logo fades in and the curtain fades away, with
 * the same sound. Takes no touches until the roof opens, and is nothing to
 * TalkBack.
 */
@Composable
fun LaunchSplash(revealing: () -> Unit, done: () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val app = LocalApp.current
    val logo = assetBitmap(app.reference.assets.logo)
    val width = with(density) { WIDTH_DP.dp.toPx() }
    val spare = with(density) { 24.dp.toPx() }
    val still = remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    /** The one clock, in seconds: where everything is follows from it (`LaunchMotion`), so a late frame is late and never out of step. */
    val clock = remember { Animatable(0f) }
    /** The logo itself, with the phone's animations off. */
    val face = remember { Animatable(0f) }
    /** The curtain itself, faded away only when the phone's animations are off. */
    val curtain = remember { Animatable(1f) }
    var open by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        LaunchChime.play(context)
        if (still) {
            launch { face.animateTo(1f, tween(350, easing = LinearOutSlowInEasing)) }
            delay(LANDING_MS)
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            delay(600)
            open = true
            revealing()
            face.snapTo(0f)
            curtain.animateTo(0f, tween(350, easing = LinearOutSlowInEasing))
            done()
            return@LaunchedEffect
        }
        launch {
            clock.animateTo(LaunchMotion.ENDS, tween((LaunchMotion.ENDS * 1000).roundToInt(), easing = LinearEasing))
            done()
        }
        delay(LANDING_MS)
        // The landing: the sound and a tap together.
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        delay(((LaunchMotion.OPENS - LaunchMotion.LANDING) * 1000).toLong())
        // The roof becomes a window and rushes at the viewer.
        open = true
        revealing()
    }
    FastestFrames()

    Canvas(
        Modifier.fillMaxSize()
            .clearAndSetSemantics {}
            // Takes every touch until the roof opens, so a press on the white reaches nothing under it.
            .then(if (open) Modifier else Modifier.pointerInput(Unit) { awaitEachGesture { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }),
    ) {
        val w = this.size.width
        val h = this.size.height
        val now = clock.value
        val cover = LogoMark.zoomToCover(w, h, width, spare)
        val zoom = if (still) 1f else LaunchMotion.zoom(now, cover)
        val window = if (still) open else now >= LaunchMotion.OPENS
        if (curtain.value > 0f) {
            val sheet = android.graphics.Path().apply {
                fillType = android.graphics.Path.FillType.EVEN_ODD
                addRect(0f, 0f, w, h, android.graphics.Path.Direction.CW)
                if (window && !still) addPath(LogoMark.placedRoof(w, h, width, zoom))
            }
            drawPath(sheet.asComposePath(), Color.White, alpha = curtain.value, style = Fill)
            if (window && !still) drawPath(LogoMark.placedDots(w, h, width, zoom).asComposePath(), Color(LogoMark.NAVY), alpha = curtain.value)
        }
        val alpha = (if (still) face.value else LaunchMotion.face(now)).coerceIn(0f, 1f)
        if (alpha > 0f && logo != null) {
            val at = LogoMark.placedPicture(w, h, width, zoom)
            drawImage(
                logo,
                dstOffset = IntOffset(at.left.roundToInt(), at.top.roundToInt()),
                dstSize = IntSize(at.width().roundToInt(), at.height().roundToInt()),
                alpha = alpha,
                filterQuality = FilterQuality.High,
            )
        }
    }
}

/** Where the sound's landing is, and so where the logo's is. */
private const val LANDING_MS = 300L
/** The logo's width at rest, in dp. */
private const val WIDTH_DP = 230

/**
 * Where the logo is at any moment of the opening, from the seconds since it
 * began: the iPhone's `LaunchMotion`, on the same numbers. The zoom grows by
 * the same share of its size from frame to frame, a little faster toward the
 * end, on the owner's word ("increase the frames of the swoop animation"): on
 * an ordinary ease a window that ends a hundred and twenty times its size
 * stands still for a third of the time and then crosses the screen in a few
 * frames.
 */
object LaunchMotion {
    const val LANDING = 0.30f
    /** The breath in before it moves. */
    const val BREATH = 0.62f
    /** The roof becomes a window. */
    const val OPENS = 0.78f
    const val ZOOM_LASTS = 0.68f
    const val ENDS = OPENS + ZOOM_LASTS
    /** How small the breath draws it, and where the zoom starts. */
    const val DRAWN_BACK = 0.9f

    /** The logo's scale: 1 is its size at rest, `cover` all window. */
    fun zoom(time: Float, cover: Float): Float {
        if (time <= 0f) return 0.7f
        if (time < BREATH) return 0.7f + 0.3f * spring(time)
        if (time < OPENS) {
            val from = 0.7f + 0.3f * spring(BREATH)
            val p = (time - BREATH) / (OPENS - BREATH)
            return from + (DRAWN_BACK - from) * p * p * (3 - 2 * p)
        }
        val p = ((time - OPENS) / ZOOM_LASTS).coerceAtMost(1f)
        return DRAWN_BACK * (cover / DRAWN_BACK).pow(p.pow(1.25f))
    }

    /** How much of the logo's own picture shows: in as it springs up, out as its letters and orange give way to the window. */
    fun face(time: Float): Float =
        if (time < OPENS) (time / 0.16f).coerceIn(0f, 1f) else (1 - (time - OPENS) / 0.14f).coerceAtLeast(0f)

    /** Up into its place, a little past its size and back: the iPhone's spring of response 0.42 and damping 0.66. */
    private fun spring(time: Float): Float {
        val natural = 2 * PI.toFloat() / 0.42f
        val damping = 0.66f
        val turning = natural * sqrt(1 - damping * damping)
        return 1 - exp(-damping * natural * time) * (cos(turning * time) + damping * natural / turning * sin(turning * time))
    }
}

/**
 * The phone's fastest screen mode at the size it is showing, for as long as
 * the opening is up: a phone that can draw 120 frames a second often runs an
 * app at 60 until it asks. Handed back to the phone afterwards.
 */
@Composable
private fun FastestFrames() {
    val activity = LocalContext.current as? Activity
    DisposableEffect(activity) {
        val window = activity?.window
        runCatching {
            @Suppress("DEPRECATION")
            val screen = activity?.windowManager?.defaultDisplay
            val now = screen?.mode
            val fastest = screen?.supportedModes
                ?.filter { it.physicalWidth == now?.physicalWidth && it.physicalHeight == now.physicalHeight }
                ?.maxByOrNull { it.refreshRate }
            if (window != null && fastest != null && fastest.modeId != now?.modeId) {
                window.attributes = window.attributes.apply { preferredDisplayModeId = fastest.modeId }
            }
        }
        onDispose {
            if (window != null && window.attributes.preferredDisplayModeId != 0) {
                window.attributes = window.attributes.apply { preferredDisplayModeId = 0 }
            }
        }
    }
}

/**
 * The opening's sound, `launch-chime.wav`, made for the iPhone's opening beat
 * for beat and played with it. Held apart from the splash, which leaves as the
 * shop appears and would cut the whoosh's end off. A sound nobody needs, so it
 * plays only while the phone's ringer is on (the iPhone's silent switch), as
 * a sonification that mixes under whatever else is playing.
 */
object LaunchChime {
    private var player: MediaPlayer? = null

    fun play(context: Context) {
        if (player != null) return
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        runCatching {
            context.assets.openFd("launch-chime.wav").use { file ->
                val sound = MediaPlayer()
                sound.setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
                )
                sound.setDataSource(file.fileDescriptor, file.startOffset, file.length)
                sound.setVolume(0.85f, 0.85f)
                sound.setOnCompletionListener { it.release(); player = null }
                sound.setOnPreparedListener { it.start() }
                sound.prepareAsync()
                player = sound
            }
        }
    }
}
