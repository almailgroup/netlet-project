package com.netlet.marketplace.ui.assistant

import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos

private val Glow = Color(0xFFFFD9C6)

@Composable
private fun rememberStill(): Boolean {
    val context = LocalContext.current
    return remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
}

/** A turn from 0 to 1 over and over, read only as the picture is drawn. */
@Composable
private fun rememberTurn(millis: Int): State<Float> =
    rememberInfiniteTransition(label = "thinking").animateFloat(0f, 1f, infiniteRepeatable(tween(millis, easing = LinearEasing), RepeatMode.Restart), label = "turn$millis")

/**
 * The assistant at work, on the owner's word ("a circular animation played
 * when thinking to give response"), after their own recording — the web's and
 * the iPhone's `ThinkingBall`: a small glowing ball with a light running round
 * it, or, while a shelf it suggested is looked up, three dots going round it.
 * Still with the phone's animations off.
 */
@Composable
internal fun ThinkingBall(size: Dp = 28.dp, searching: Boolean = false, modifier: Modifier = Modifier) {
    val still = rememberStill()
    val turn = rememberTurn(if (searching) 1500 else 1100)
    val breathing = rememberTurn(1800)
    val dots = Brand.navy
    Canvas(modifier.size(size).clearAndSetSemantics { }) {
        val side = this.size.minDimension
        val centre = Offset(this.size.width / 2, this.size.height / 2)
        val breath = if (still) 0.5f else ((1 - cos(breathing.value * 2 * PI)) / 2).toFloat()
        val glow = side * 0.44f * (0.95f + 0.4f * breath)
        drawCircle(Brush.radialGradient(listOf(Brand.orange.copy(alpha = 0.5f), Brand.orange.copy(alpha = 0f)), centre, glow), glow, centre, alpha = 0.45f + 0.55f * breath)
        val ball = side * 0.26f * (0.9f + 0.2f * breath)
        drawCircle(
            Brush.radialGradient(
                0f to Color(0xFFFFF3EA), 0.28f to Color(0xFFFFB48F), 0.6f to Brand.orange, 1f to Color(0xFF8A3F3E),
                center = Offset(centre.x - ball * 0.32f, centre.y - ball * 0.4f), radius = ball * 1.55f,
            ),
            ball, centre,
        )
        val at = if (still) 0f else turn.value * 360f
        if (searching) {
            repeat(3) { dot -> rotate(at + dot * 120f, centre) { drawCircle(dots, side * 0.085f, Offset(centre.x, centre.y - side * 0.42f)) } }
        } else {
            runningLight(at, 2.5.dp.toPx(), dots)
        }
    }
}

/** The same light on its own, round the button that stops the answer. */
@Composable
internal fun ThinkingRing(size: Dp, modifier: Modifier = Modifier) {
    val still = rememberStill()
    val turn = rememberTurn(1100)
    val tail = Brand.navy
    Canvas(modifier.size(size).clearAndSetSemantics { }) { runningLight(if (still) 0f else turn.value * 360f, 2.5.dp.toPx(), tail) }
}

private fun DrawScope.runningLight(degrees: Float, width: Float, tail: Color) {
    val radius = (size.minDimension - width) / 2
    rotate(degrees) {
        drawCircle(
            Brush.sweepGradient(
                0f to tail.copy(alpha = 0f), 0.3f to tail.copy(alpha = 0f), 0.62f to tail.copy(alpha = 0.55f),
                0.88f to Brand.orange, 0.97f to Glow, 1f to Glow.copy(alpha = 0f),
                center = center,
            ),
            radius, center, style = Stroke(width),
        )
    }
}

/**
 * The word beside the ball: there after a moment, so an answer that comes at
 * once never flashes a word nobody could read; a sheen passing over it; and
 * after four seconds, how long it has been.
 */
@Composable
internal fun ThinkingWord(word: String, after: Long = 700, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val still = rememberStill()
    var shown by remember { mutableStateOf(still) }
    var seconds by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        if (!still) delay(after)
        shown = true
        while (true) { delay(1000); seconds += 1 }
    }
    val drawn by animateFloatAsState(if (shown) 1f else 0f, tween(500), label = "word")
    val sweep = rememberTurn(2200)
    val style = inter(14.sp, 600, Brand.body)
    val ink = Brand.body
    val light = Brand.accentInk
    Row(
        modifier.graphicsLayer { alpha = drawn; translationY = (1 - drawn) * 3.dp.toPx() }
            .semantics(mergeDescendants = true) { contentDescription = word; liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(word, style = if (still) style else style.sheen(ink, light, sweep.value, app.language.isRightToLeft))
        if (seconds >= 4) Text(app.t("shopChat.seconds", "count" to "$seconds"), style = inter(12.sp, 500, Brand.body), modifier = Modifier.clearAndSetSemantics { })
    }
}

/** The light crosses the word from its start to its end. */
private fun TextStyle.sheen(ink: Color, light: Color, at: Float, mirrored: Boolean): TextStyle {
    val along = at * 2.4f - 0.7f
    val across = if (mirrored) 1 - along else along
    val brush = object : androidx.compose.ui.graphics.ShaderBrush() {
        override fun createShader(size: Size) = androidx.compose.ui.graphics.LinearGradientShader(
            Offset(size.width * (across - 0.35f), 0f), Offset(size.width * (across + 0.35f), 0f), listOf(ink, light, ink),
        )
    }
    return copy(brush = brush)
}

/** The ball and its word in one line. */
@Composable
internal fun ThinkingLine(word: String, modifier: Modifier = Modifier) {
    Row(modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        ThinkingBall(28.dp)
        ThinkingWord(word)
    }
}

/**
 * A run of an answer, with a round dot after its last letter while it is
 * still being written — the pen, for the eye alone.
 */
@Composable
internal fun WrittenText(text: String, writing: Boolean, style: TextStyle, modifier: Modifier = Modifier) {
    if (!writing) {
        Text(text, style = style, modifier = modifier)
        return
    }
    // Held to the last word, so the dot never starts a line alone.
    val words = buildAnnotatedString {
        append(text)
        withStyle(SpanStyle(color = Brand.orange, fontSize = 0.75.em)) { append(if (text.isEmpty()) "●" else "\u00A0●") }
    }
    Text(words, style = style, modifier = modifier.clearAndSetSemantics { contentDescription = text })
}

/**
 * An answer's own piece of glass, the iPhone's `AnswerGlass`: a pale pane with
 * a light pooled along its head, a bright rim and a touch of depth at its
 * foot. Drawn on every phone alike, since only some Androids can blur what is
 * behind a view.
 */
@Composable
internal fun Modifier.answerGlass(radius: Dp = 20.dp): Modifier {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(radius)
    val top = Brand.of(0xFFFFFFFF, 0xFF2B3242)
    val foot = Brand.of(0xFFEFF4FC, 0xFF1D2330)
    val rim = Brand.of(0xFFFFFFFF, 0xFF4A5468)
    val edge = Brand.of(0xFF0A285A, 0xFF000000)
    val head = Brand.of(0xFFFFFFFF, 0xFFFFFFFF)
    val pool = Brand.of(0xFFFFFFFF, 0xFF3A4358)
    val dark = Brand.dark
    return this.shadow(6.dp, shape, ambientColor = Brand.shadow.copy(alpha = 0.25f), spotColor = Brand.shadow.copy(alpha = 0.25f)).drawBehind {
        val corner = radius.toPx().coerceAtMost(size.minDimension / 2)
        val line = 1.dp.toPx()
        drawRoundRect(Brush.verticalGradient(listOf(top, foot)), cornerRadius = CornerRadius(corner))
        drawRoundRect(
            Brush.radialGradient(listOf(pool.copy(alpha = 0.9f), pool.copy(alpha = 0f)), Offset(size.width * 0.2f, 0f), 150.dp.toPx()),
            cornerRadius = CornerRadius(corner),
        )
        fun ring(brush: Brush, inset: Float, width: Float) = drawRoundRect(
            brush, Offset(inset + width / 2, inset + width / 2), Size(size.width - 2 * inset - width, size.height - 2 * inset - width),
            CornerRadius((corner - inset).coerceAtLeast(0f)), style = Stroke(width),
        )
        ring(Brush.verticalGradient(listOf(edge.copy(alpha = 0.09f), edge.copy(alpha = 0.18f))), 0f, line)
        ring(Brush.linearGradient(listOf(rim, rim.copy(alpha = 0.2f), rim)), line, 1.5.dp.toPx())
        if (dark) ring(Brush.verticalGradient(listOf(head.copy(alpha = 0.18f), head.copy(alpha = 0f))), line, line)
    }
}
