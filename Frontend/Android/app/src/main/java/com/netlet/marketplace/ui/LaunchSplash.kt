package com.netlet.marketplace.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.netlet.marketplace.ui.components.RoofMark
import com.netlet.marketplace.ui.theme.Brand
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The app opening, the iPhone's `LaunchSplash`: the app icon's orange roof on
 * the launch's navy, and then the shop seen *through* the roof as it rushes at
 * the viewer — the roof is a window onto the app, and it grows until the
 * window is the screen. One clock, three beats, nothing that glows:
 * - **0.00** — the navy, and the roof springs up into its place, a little past
 *   its size and back; the sound starts with a soft rising pop.
 * - **0.30** — it lands: the chime's first bell and a light tap together.
 * - **0.62** — a breath in, then the zoom: the orange fades out of the roof as
 *   it grows into the apex, slow to start and fast at the end, until the screen
 *   is all window. The shop settles from a little large to its own size behind
 *   it (`revealing`).
 *
 * The curtain is one path, the screen with the roof cut out of it (even-odd,
 * so the roof's own holes are navy again inside the window, as on the icon).
 * A cold launch only (`MainActivity`), never under a screen test. With the
 * phone's animations off the roof fades in and the curtain fades away, with
 * the same sound. Takes no touches until the roof opens, and is nothing to
 * TalkBack.
 */
@Composable
fun LaunchSplash(revealing: () -> Unit, done: () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val width = with(density) { WIDTH_DP.dp.toPx() }
    val spare = with(density) { 60.dp.toPx() }
    val still = remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    val zoom = remember { Animatable(if (still) 1f else 0.7f) }
    /** The roof's orange: shown, then faded out as it becomes a window. */
    val orange = remember { Animatable(0f) }
    /** The curtain itself, faded away only when the phone's animations are off. */
    val curtain = remember { Animatable(1f) }
    var open by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(androidx.compose.ui.geometry.Size.Zero) }

    LaunchedEffect(Unit) {
        LaunchChime.play(context)
        if (still) {
            launch { orange.animateTo(1f, tween(350, easing = LinearOutSlowInEasing)) }
            delay(LANDING_MS)
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            delay(600)
            open = true
            revealing()
            orange.snapTo(0f)
            curtain.animateTo(0f, tween(350, easing = LinearOutSlowInEasing))
            done()
            return@LaunchedEffect
        }
        // Up into its place, a little past its size and back: the iPhone's spring (0.42s, damped 0.66).
        launch { orange.animateTo(1f, spring(dampingRatio = 1f, stiffness = 224f)) }
        launch { zoom.animateTo(1f, spring(dampingRatio = 0.66f, stiffness = 224f)) }
        delay(LANDING_MS)
        // The landing: the first bell and a tap together.
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        delay(320)
        // A breath in before it moves.
        zoom.animateTo(0.9f, tween(160, easing = FastOutSlowInEasing))
        // The roof becomes a window and rushes at the viewer: slow to start, fast at the end.
        open = true
        revealing()
        launch { orange.animateTo(0f, tween(140, easing = CubicBezierEasing(0.42f, 0f, 1f, 1f))) }
        val cover = RoofMark.zoomToCover(size.width, size.height, width, spare)
        zoom.animateTo(cover, tween(620, easing = CubicBezierEasing(0.7f, 0f, 0.84f, 0f)))
        done()
    }

    Canvas(
        Modifier.fillMaxSize()
            .onSizeChanged { size = androidx.compose.ui.geometry.Size(it.width.toFloat(), it.height.toFloat()) }
            .clearAndSetSemantics {}
            // Takes every touch until the roof opens, so a press on the navy reaches nothing under it.
            .then(if (open) Modifier else Modifier.pointerInput(Unit) { awaitEachGesture { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }),
    ) {
        val placed = RoofMark.placed(this.size.width, this.size.height, width, zoom.value)
        if (curtain.value > 0f) {
            val sheet = android.graphics.Path().apply {
                fillType = android.graphics.Path.FillType.EVEN_ODD
                addRect(0f, 0f, this@Canvas.size.width, this@Canvas.size.height, android.graphics.Path.Direction.CW)
                if (open) addPath(placed)
            }
            drawPath(sheet.asComposePath(), Brand.navy, alpha = curtain.value, style = Fill)
        }
        if (orange.value > 0f) drawPath(placed.asComposePath(), Brand.orange, alpha = orange.value.coerceIn(0f, 1f))
    }
}

/** Where the sound's landing is, and so where the roof's is. */
private const val LANDING_MS = 300L
/** The roof's width at rest, in dp. */
private const val WIDTH_DP = 150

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
