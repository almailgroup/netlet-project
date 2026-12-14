package com.netlet.marketplace.ui.checkout

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.model.PlacedOrder
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The order placed's moment, the iPhone's `OrderPlacedView` and the web's
 * `OrderPlaced`, as a pure function of the seconds since it was shown: a
 * navy disc springs in, an orange ring spreads from it and fades, the tick
 * draws itself and fourteen pieces in the brand's colours fly out and fall
 * away, the words rising after. One clock rather than a handful of
 * animations, so a test can ask where everything is at any moment.
 */
object OrderPlacedScene {
    /** When the ring and the pieces leave, and how long they take. */
    const val BURST_AT = 0.2
    const val BURST_FOR = 1.0
    /** When the tick starts drawing, and how long it takes. */
    const val TICK_AT = 0.26
    const val TICK_FOR = 0.42
    /** Each line of words rises this long after the disc, a little later each. */
    val RISE_AT = listOf(0.38, 0.46, 0.54, 0.62)
    const val RISE_FOR = 0.46
    /** Everything is still from here on. */
    val END = max(BURST_AT + BURST_FOR, RISE_AT.last() + RISE_FOR)

    private val burstCurve = CubicBezierEasing(0.12f, 0.75f, 0.3f, 1f)
    private val tickCurve = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)
    private val riseCurve = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)

    private fun clamp(value: Double) = min(1.0, max(0.0, value))

    /**
     * The disc's spring, the iPhone's `.spring(response: 0.5, dampingFraction: 0.55)`:
     * past one and back, settling at one.
     */
    fun spring(time: Double): Double {
        if (time <= 0) return 0.0
        val zeta = 0.55
        val omega = 2 * PI / 0.5
        val damped = omega * sqrt(1 - zeta * zeta)
        return 1 - exp(-zeta * omega * time) * (cos(damped * time) + zeta / sqrt(1 - zeta * zeta) * sin(damped * time))
    }

    fun burst(time: Double): Double = burstCurve.transform(clamp((time - BURST_AT) / BURST_FOR).toFloat()).toDouble()

    fun tick(time: Double): Double = tickCurve.transform(clamp((time - TICK_AT) / TICK_FOR).toFloat()).toDouble()

    /** How far a line of words has risen: nothing before its turn, whole after. */
    fun rise(time: Double, line: Int): Double = riseCurve.transform(clamp((time - RISE_AT[line]) / RISE_FOR).toFloat()).toDouble()

    /** A piece: which way it flies in degrees, how far in dp, how far it turns, a bar or a square, which colour. */
    data class Bit(val angle: Double, val reach: Double, val turn: Double, val bar: Boolean, val tone: Int)

    /** Fixed rather than random, the web's and the iPhone's own list, so every order looks the same. Tones: 0 orange, 1 navy, 2 amber, 3 sky. */
    val bits = listOf(
        Bit(-90.0, 96.0, 160.0, true, 0), Bit(-62.0, 84.0, -120.0, false, 1), Bit(-35.0, 104.0, 200.0, true, 2),
        Bit(-8.0, 88.0, -180.0, false, 0), Bit(18.0, 100.0, 140.0, true, 3), Bit(44.0, 86.0, -150.0, false, 1),
        Bit(70.0, 98.0, 220.0, true, 0), Bit(96.0, 82.0, -100.0, false, 2), Bit(122.0, 102.0, 180.0, true, 1),
        Bit(148.0, 88.0, -210.0, false, 3), Bit(174.0, 100.0, 130.0, true, 0), Bit(200.0, 84.0, -160.0, false, 1),
        Bit(226.0, 104.0, 190.0, true, 2), Bit(252.0, 90.0, -140.0, false, 0),
    )

    /** Where a piece is, in dp from the disc's middle, once the burst is `burst` of the way. */
    fun bitAt(bit: Bit, burst: Double): Offset {
        val radians = bit.angle * PI / 180
        return Offset((cos(radians) * bit.reach * burst).toFloat(), (sin(radians) * bit.reach * burst + 26 * burst).toFloat())
    }

    /** The tick, in a 24 grid — the web's own path. */
    val tickPoints = listOf(Offset(6.5f, 12.5f), Offset(10.5f, 16.5f), Offset(17.5f, 8.5f))
}

/**
 * An order just placed, drawn over checkout so the shopper leaves by their
 * own press: the moment above with a success tap and `order-placed.wav`, the
 * order's number and what the driver collects, View your order and Continue
 * shopping. Back views the order, the web's Escape. With the phone's
 * animations off it is drawn finished.
 */
@Composable
fun OrderPlacedScreen(order: PlacedOrder, onView: () -> Unit, onShop: () -> Unit) {
    val app = LocalApp.current
    val context = LocalContext.current
    val view = LocalView.current
    val still = remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    var time by remember { mutableFloatStateOf(if (still) OrderPlacedScene.END.toFloat() else 0f) }
    LaunchedEffect(Unit) {
        if (app.hapticsOn) view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS)
        OrderChime.play(context)
        if (still) return@LaunchedEffect
        val start = withFrameNanos { it }
        while (time < OrderPlacedScene.END) {
            time = ((withFrameNanos { it } - start) / 1e9).toFloat().coerceAtMost(OrderPlacedScene.END.toFloat())
        }
    }
    BackHandler { onView() }
    val t = time.toDouble()
    fun Modifier.rising(line: Int): Modifier = graphicsLayer {
        val risen = OrderPlacedScene.rise(t, line).toFloat()
        alpha = risen
        translationY = (1 - risen) * 10.dp.toPx()
    }
    Column(
        Modifier.fillMaxSize().background(Brand.ground).verticalScroll(rememberScrollState())
            .statusBarsPadding().navigationBarsPadding().padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 440.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            PlacedMark(t, Modifier.padding(top = 56.dp))
            Text(
                app.t("checkout.doneTitle"),
                style = inter(26.sp, 800, Brand.navy),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 28.dp).rising(0).semantics { heading(); liveRegion = LiveRegionMode.Polite },
            )
            Text(app.t("checkout.doneBody"), style = inter(15.sp, 400, Brand.body), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp).rising(1))
            Column(
                Modifier.padding(top = 20.dp).rising(2).fillMaxWidth().background(Brand.surface, RoundedCornerShape(16.dp))
                    .border(1.dp, Brand.cardLine, RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(app.t("checkout.doneNumber"), style = inter(12.sp, 600, Brand.muted))
                // A reference reads left to right on either page.
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(order.reference, style = inter(20.sp, 800, Brand.navy).copy(letterSpacing = 0.6.sp))
                }
                HorizontalDivider(Modifier.padding(vertical = 6.dp), color = Brand.cardLine)
                Text(app.t("checkout.donePay", "amount" to app.money(order.total)), style = inter(14.sp, 400, Brand.body), textAlign = TextAlign.Center)
            }
            Column(Modifier.padding(top = 24.dp).rising(3).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                NavyButton(app.t("checkout.doneView"), Modifier.fillMaxWidth(), onClick = onView)
                OutlineButton(app.t("header.continueShopping"), Modifier.fillMaxWidth(), onClick = onShop)
            }
        }
    }
}

/** The disc, its ring, the tick and the pieces, hidden from TalkBack: the title says what happened. */
@Composable
private fun PlacedMark(time: Double, modifier: Modifier) {
    val spring = OrderPlacedScene.spring(time)
    val burst = OrderPlacedScene.burst(time)
    val tick = OrderPlacedScene.tick(time)
    val amber = Color(0xFFF5B83D)
    val sky = Color(0xFF9DB3D6)
    val tones = listOf(Brand.orange, Brand.navy, amber, sky)
    val tickPath = remember {
        Path().apply {
            val points = OrderPlacedScene.tickPoints
            moveTo(points[0].x, points[0].y)
            for (point in points.drop(1)) lineTo(point.x, point.y)
        }
    }
    val measure = remember { PathMeasure().apply { setPath(tickPath, false) } }
    // A shape is never mirrored: a tick drawn backwards reads as a chevron.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(modifier.size(112.dp).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(112.dp)) {
                val middle = Offset(size.width / 2, size.height / 2)
                val shown = min(1.0, max(0.0, spring)).toFloat()
                // The pieces, under the disc until they fly.
                if (burst < 1) {
                    for (bit in OrderPlacedScene.bits) {
                        val at = OrderPlacedScene.bitAt(bit, burst)
                        val w = if (bit.bar) 6.dp.toPx() else 8.dp.toPx()
                        val h = if (bit.bar) 12.dp.toPx() else 8.dp.toPx()
                        val r = if (bit.bar) 2.dp.toPx() else 4.dp.toPx()
                        val grown = (0.4 + 0.6 * burst).toFloat()
                        translate(middle.x + at.x * density, middle.y + at.y * density) {
                            rotate((bit.turn * burst).toFloat(), pivot = Offset.Zero) {
                                scale(grown, grown, pivot = Offset.Zero) {
                                    drawRoundRect(tones[bit.tone], Offset(-w / 2, -h / 2), Size(w, h), CornerRadius(r), alpha = ((1 - burst) * shown).toFloat())
                                }
                            }
                        }
                    }
                }
                // The ring, spreading as it fades.
                val ringScale = (0.75 + (1.9 - 0.75) * burst).toFloat()
                val ringAlpha = (0.6 * (1 - burst) * shown).toFloat()
                if (ringAlpha > 0.01f) {
                    val line = 3.dp.toPx()
                    drawCircle(Brand.orange, radius = (56.dp.toPx() - line / 2) * ringScale, center = middle, alpha = ringAlpha, style = Stroke(line * ringScale))
                }
                // The disc, springing in.
                val discScale = (0.3 + 0.7 * spring).toFloat()
                if (shown > 0f) {
                    scale(discScale, discScale, pivot = middle) {
                        // A soft shadow under it, the iPhone's: blurred, a little below.
                        drawIntoCanvas { canvas ->
                            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                                color = Brand.shadow.copy(alpha = 0.3f * shown).toArgb()
                                maskFilter = android.graphics.BlurMaskFilter(14.dp.toPx(), android.graphics.BlurMaskFilter.Blur.NORMAL)
                            }
                            canvas.nativeCanvas.drawCircle(middle.x, middle.y + 10.dp.toPx(), 44.dp.toPx(), paint)
                        }
                        drawCircle(Brand.navyFill, radius = 48.dp.toPx(), center = middle, alpha = shown)
                        if (tick > 0) {
                            val drawn = Path()
                            measure.getSegment(0f, measure.length * tick.toFloat(), drawn, true)
                            val unit = 48.dp.toPx() / 24f
                            translate(middle.x - 24.dp.toPx(), middle.y - 24.dp.toPx()) {
                                scale(unit, unit, pivot = Offset.Zero) {
                                    // 5.2 dp in a 48 dp box is 2.6 of the grid's 24.
                                    drawPath(drawn, Color.White, alpha = shown, style = Stroke(2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The sound an order makes when it is placed: the iPhone's and the web's
 * `order-placed.wav` — a soft thump as the disc springs in, a rising bell
 * arpeggio as the tick draws, a chord that rings out. Made ready as "Confirm
 * your order" opens, so it strikes with the disc; only while the ringer is
 * on, as a sonification that mixes under whatever is playing; let go once it
 * has played.
 */
object OrderChime {
    private var player: MediaPlayer? = null
    private var ready = false

    fun prepare(context: Context) {
        if (player != null) return
        runCatching {
            context.assets.openFd("order-placed.wav").use { file ->
                val sound = MediaPlayer()
                sound.setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
                )
                sound.setDataSource(file.fileDescriptor, file.startOffset, file.length)
                sound.setVolume(0.85f, 0.85f)
                sound.setOnPreparedListener { ready = true }
                sound.setOnCompletionListener { it.release(); if (player === it) { player = null; ready = false } }
                sound.prepareAsync()
                player = sound
            }
        }
    }

    fun play(context: Context) {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        prepare(context)
        val sound = player ?: return
        if (!ready) { sound.setOnPreparedListener { ready = true; it.start() }; return }
        runCatching { sound.seekTo(0); sound.start() }
    }
}
