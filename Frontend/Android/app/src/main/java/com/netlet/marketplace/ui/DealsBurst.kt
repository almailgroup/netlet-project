package com.netlet.marketplace.ui

import android.content.Context
import android.graphics.BlurMaskFilter
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotateRad
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.core.TabPathPart
import com.netlet.marketplace.ui.components.TabPaths
import com.netlet.marketplace.ui.theme.Brand
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * When a press on the Deals tab plays the burst, the iPhone's rule: the first
 * press after the app is opened, and then every twentieth after that — the
 * 21st, the 41st — so it stays a treat and is never the price of using the
 * tab. Half an hour away from the app is the app opened again.
 */
object DealsBurstRule {
    const val EVERY = 20
    const val AWAY_MS = 30 * 60 * 1000L

    fun plays(press: Int): Boolean = press >= 1 && (press - 1) % EVERY == 0

    fun opensAfresh(awayMs: Long): Boolean = awayMs >= AWAY_MS
}

/** A point on the screen, in dp from its top left. */
data class Pt(val x: Double, val y: Double)

/**
 * The burst's drawing, the iPhone's `DealsBurstScene` line for line: a pure
 * function of the seconds since the press, in dp, so one frame can be drawn
 * for a picture and a test can ask where things are. The tab's red bag leaps
 * out of the bar turning over once, three fainter bags behind it; lands in the
 * middle with a crouch as a sunburst opens behind it; springs and throws its
 * deals — percent chips, price tags, coins and streamers, in two throws a beat
 * apart — while rings spread and sparkles twinkle; then hops home into the tab
 * it came from.
 */
object DealsBurstScene {
    const val LANDING = 0.42
    const val POP = 0.52
    const val SECOND = 0.70
    const val LEAVING = 1.28
    const val HOME = 1.66
    const val LENGTH = 1.95
    /** The bag's side at rest, in dp. */
    const val BAG_SIDE = 132.0
    /** The tab icon's own side, which the bag leaves at and comes home to. */
    const val TAB_SIDE = 38.0
    /** How long a piece is drawn after it leaves. */
    const val PIECE_LIFE = 1.1

    /** kind: 0 a percent chip, 1 a price tag, 2 a coin, 3 a streamer. */
    data class Piece(val kind: Int, val angle: Double, val speed: Double, val spin: Double, val flip: Double, val size: Double, val delay: Double, val wave: Int, val colour: Int)

    /** Fixed rather than random, so every burst is the same burst: the iPhone's own seed and steps. */
    val pieces: List<Piece> = run {
        var seed: ULong = 0x2545F4914F6CDD1DuL
        fun next(): Double {
            seed = seed * 6364136223846793005uL + 1442695040888963407uL
            return ((seed shr 33) % 10_000uL).toDouble() / 10_000
        }
        val first = 28
        val later = 18
        (0 until first + later).map { index ->
            val wave = if (index < first) 0 else 1
            val slot = if (wave == 0) index else index - first
            val count = if (wave == 0) first else later
            val along = (slot + next() * 0.8) / count
            val angle = -PI * (0.08 + 0.84 * along)
            val kind = if (index % 5 == 0) 2 else if (index % 3 == 0) 1 else if (index % 2 == 0) 0 else 3
            val base = if (wave == 0) 560.0 else 380.0
            val more = if (wave == 0) 560.0 else 420.0
            val speed = base + next() * more
            val spin = (next() - 0.5) * 14
            val flip = 6 + next() * 9
            val least = if (wave == 0) 0.85 else 0.62
            val size = least + next() * 0.5
            val wait = if (wave == 0) 0.0 else SECOND - POP
            val delay = wait + next() * 0.09
            Piece(kind, angle, speed, spin, flip, size, delay, wave, index)
        }
    }

    /** A sparkle beside the bag: where, in bag sides from its middle; when, after the pop; how large; which colour. */
    data class Sparkle(val x: Double, val y: Double, val begin: Double, val size: Double, val tone: Int)

    val sparkles = listOf(
        Sparkle(-0.86, -0.52, 0.02, 1.0, 0),
        Sparkle(0.92, -0.38, 0.10, 0.8, 1),
        Sparkle(-0.62, 0.38, 0.18, 0.7, 1),
        Sparkle(0.70, 0.46, 0.26, 0.9, 0),
        Sparkle(-1.06, -0.02, 0.34, 0.6, 2),
        Sparkle(0.30, -0.98, 0.14, 0.75, 2),
        Sparkle(-0.26, -1.02, 0.40, 0.6, 0),
        Sparkle(1.08, 0.06, 0.46, 0.65, 1),
    )

    val red = Color(0xFFD6201F)
    val deepRed = Color(0xFFA3181B)
    val amber = Color(0xFFF5B83D)
    val amberRim = Color(0xFFC98C18)
    val sky = Color(0xFF9DB3D6)

    // Curves.
    fun clamp(value: Double) = min(1.0, max(0.0, value))
    fun easeOut(value: Double) = 1 - (1 - clamp(value)).pow(3)
    fun easeIn(value: Double) = clamp(value).pow(3)
    /** Slow at both ends. */
    fun smooth(value: Double): Double { val x = clamp(value); return x * x * (3 - 2 * x) }
    /** Up to one at the middle and back to nothing: a crouch, a pulse. */
    fun bump(value: Double) = sin(PI * clamp(value))
    /** Past its end and back: the leap's overshoot. */
    fun overshoot(value: Double): Double {
        val x = clamp(value) - 1
        val c = 1.70158
        return 1 + (c + 1) * x * x * x + c * x * x
    }

    /** Where the bag's middle is, how large it is, how it is squashed, turned and faded. */
    data class BagState(val centre: Pt, val scale: Double, val stretchW: Double, val stretchH: Double, val turn: Double, val opacity: Double)

    /**
     * Where the tab's icon is: the middle of the floating bar — the third of
     * five, on either page — its bottom padding, its own padding and half a
     * tab above the screen's foot (`TabBar`).
     */
    fun origin(width: Double, height: Double, bottomInset: Double): Pt = Pt(width / 2, height - bottomInset - 42)

    /** Where the bag rests: the middle of the screen, a little above centre. */
    fun rest(width: Double, height: Double): Pt = Pt(width / 2, height * 0.42)

    fun bagState(time: Double, from: Pt, to: Pt): BagState {
        val small = TAB_SIDE / BAG_SIDE
        var cx: Double
        var cy: Double
        var scale: Double
        var turn: Double
        if (time <= LEAVING) {
            // The leap: past where it rests and back, turning over once, with a little sway.
            val leap = time / LANDING
            val along = overshoot(leap)
            val sway = 26 * bump(leap)
            cx = from.x + (to.x - from.x) * along - sway
            cy = from.y + (to.y - from.y) * along
            scale = small + (1 - small) * easeOut(leap)
            turn = (1 - easeOut(leap)) * -2 * PI
        } else {
            // The hop home: up a little first, then down into the tab, shrinking and turning the other way.
            val hop = (time - LEAVING) / (HOME - LEAVING)
            val along = smooth(hop) * smooth(hop) * 0.35 + easeIn(hop) * 0.65
            val sway = 26 * bump(hop)
            val lift = 54 * bump(hop) * (1 - clamp(hop))
            cx = to.x + (from.x - to.x) * along + sway
            cy = to.y + (from.y - to.y) * along - lift
            scale = 1 - (1 - small) * smooth(hop)
            turn = smooth(hop) * 2 * PI
        }
        val crouch = bump((time - LANDING) / 0.16)
        val spring = bump((time - POP) / 0.24)
        val ready = bump((time - (LEAVING - 0.12)) / 0.16)
        val stretchW = 1 + 0.18 * crouch - 0.09 * spring + 0.10 * ready
        val stretchH = 1 - 0.15 * crouch + 0.15 * spring - 0.09 * ready
        if (time > LANDING && time <= LEAVING) {
            val since = time - LANDING
            cy += sin(since * 7) * 4 * exp(-since * 2.4)
            cy -= 16 * bump((time - POP) / 0.28)
        }
        if (time > POP && time <= LEAVING) {
            val since = time - POP
            turn += 0.12 * sin(since * 20) * exp(-since * 6)
        }
        scale *= 1 + 0.09 * bump((time - SECOND) / 0.2)
        val opacity = 1 - clamp((time - HOME) / 0.1)
        return BagState(Pt(cx, cy), scale, stretchW, stretchH, turn, opacity)
    }

    /** Where a piece is `age` seconds after it left: thrown, slowing, falling. */
    fun flight(piece: Piece, age: Double): Pt {
        val thrown = piece.speed * (1 - exp(-2.8 * age)) / 2.8
        return Pt(cos(piece.angle) * thrown, sin(piece.angle) * thrown + 0.5 * 560 * age * age)
    }

    // Drawing, in dp: the caller scales the canvas by the density.

    fun DrawScope.drawScene(widthDp: Double, heightDp: Double, time: Double, bottomInset: Double, bag: List<Pair<TabPathPart, Path>>) {
        if (time < 0 || time > LENGTH) return
        val from = origin(widthDp, heightDp, bottomInset)
        val to = rest(widthDp, heightDp)
        val state = bagState(time, from, to)
        rays(to, time)
        flash(Pt(to.x, to.y - BAG_SIDE * 0.12), time)
        rings(to, time)
        pieces(Pt(to.x, to.y - BAG_SIDE * 0.18), time, widthDp)
        sparkles(to, time)
        shadow(to, state, time)
        if (time < LANDING || (time > LEAVING && time < HOME)) {
            for (step in listOf(3, 2, 1)) {
                val before = time - step * 0.028
                if (before < 0 || (time > LEAVING && before < LEAVING)) continue
                drawBag(bagState(before, from, to), 0.2 / step, bag)
            }
        }
        drawBag(state, 1.0, bag)
        homeRing(from, time)
    }

    private fun o(p: Pt) = Offset(p.x.toFloat(), p.y.toFloat())

    private fun point(centre: Pt, angle: Double, radius: Double) = Offset((centre.x + cos(angle) * radius).toFloat(), (centre.y + sin(angle) * radius).toFloat())

    /** A sunburst behind the bag from the landing: twelve flat rays in amber and orange, turning slowly, gone before it leaves. */
    private fun DrawScope.rays(centre: Pt, time: Double) {
        val age = time - LANDING
        if (age <= 0 || time >= LEAVING) return
        val fade = 1 - clamp((time - (LEAVING - 0.3)) / 0.3)
        val inner = 58.0
        val outer = 58 + 150 * overshoot(age / 0.3)
        val count = 12
        val pitch = PI * 2 / count
        val half = pitch * 0.21
        val turned = age * 0.7
        for (index in 0 until count) {
            val angle = turned + index * pitch
            val ray = Path().apply {
                val a = point(centre, angle - half * 0.5, inner)
                moveTo(a.x, a.y)
                point(centre, angle - half, outer).let { lineTo(it.x, it.y) }
                point(centre, angle + half, outer).let { lineTo(it.x, it.y) }
                point(centre, angle + half * 0.5, inner).let { lineTo(it.x, it.y) }
                close()
            }
            val even = index % 2 == 0
            drawPath(ray, if (even) amber else Brand.orange, alpha = ((if (even) 0.30 else 0.20) * fade).toFloat())
        }
    }

    private fun DrawScope.flash(centre: Pt, time: Double) {
        val age = (time - POP) / 0.2
        if (age <= 0 || age >= 1) return
        drawCircle(amber, radius = (26 + 84 * easeOut(age)).toFloat(), center = o(centre), alpha = (0.5 * (1 - age)).toFloat())
    }

    private fun DrawScope.rings(centre: Pt, time: Double) {
        listOf(red, Brand.orange).forEachIndexed { index, colour ->
            val age = (time - POP - index * 0.13) / 0.7
            if (age <= 0 || age >= 1) return@forEachIndexed
            drawCircle(colour, radius = (50 + 200 * easeOut(age)).toFloat(), center = o(centre), alpha = (0.5 * (1 - age)).toFloat(), style = Stroke((4 - 3 * age).toFloat()))
        }
    }

    private fun DrawScope.homeRing(tab: Pt, time: Double) {
        val age = (time - HOME) / (LENGTH - HOME)
        if (age <= 0 || age >= 1) return
        drawCircle(red, radius = (16 + 26 * easeOut(age)).toFloat(), center = o(tab), alpha = (0.55 * (1 - age)).toFloat(), style = Stroke((3 - 2 * age).toFloat()))
    }

    /** A four-pointed sparkle, 22 dp from its middle to a tip. */
    private val star: Path by lazy { Path().apply {
        for (index in 0 until 8) {
            val angle = index * PI / 4 - PI / 2
            val reach = if (index % 2 == 0) 22.0 else 7.5
            val x = (cos(angle) * reach).toFloat()
            val y = (sin(angle) * reach).toFloat()
            if (index == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    } }

    private fun DrawScope.sparkles(centre: Pt, time: Double) {
        val tones = listOf(amber, Brand.orange, red)
        for (sparkle in sparkles) {
            val age = (time - POP - sparkle.begin) / 0.46
            if (age <= 0 || age >= 1) continue
            val grown = bump(age) * sparkle.size
            if (grown <= 0.01) continue
            withTransform({
                translate((centre.x + sparkle.x * BAG_SIDE).toFloat(), (centre.y + sparkle.y * BAG_SIDE).toFloat())
                rotateRad((age * 1.4).toFloat(), pivot = Offset.Zero)
                scale(grown.toFloat(), grown.toFloat(), pivot = Offset.Zero)
            }) { drawPath(star, tones[sparkle.tone % tones.size]) }
        }
    }

    private fun DrawScope.shadow(rest: Pt, state: BagState, time: Double) {
        val near = clamp(time / LANDING) * (1 - smooth((time - LEAVING) / (HOME - LEAVING)))
        if (near <= 0.05) return
        val width = BAG_SIDE * 0.62 * state.scale
        val oval = Rect((state.centre.x - width / 2).toFloat(), (rest.y + BAG_SIDE * 0.5).toFloat(), (state.centre.x + width / 2).toFloat(), (rest.y + BAG_SIDE * 0.5 + 12).toFloat())
        drawIntoCanvas { canvas ->
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = Brand.navy.copy(alpha = (0.22 * near).toFloat()).toArgb()
                maskFilter = BlurMaskFilter(7f, BlurMaskFilter.Blur.NORMAL)
            }
            canvas.nativeCanvas.drawOval(oval.left, oval.top, oval.right, oval.bottom, paint)
        }
    }

    private fun DrawScope.drawBag(state: BagState, fade: Double, bag: List<Pair<TabPathPart, Path>>) {
        val alpha = (state.opacity * fade).toFloat()
        if (alpha <= 0.01f || state.scale <= 0.01 || bag.isEmpty()) return
        val unit = BAG_SIDE / 24 * state.scale
        val line = Stroke(1.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        withTransform({
            translate(state.centre.x.toFloat(), state.centre.y.toFloat())
            rotateRad(state.turn.toFloat(), pivot = Offset.Zero)
            scale((unit * state.stretchW).toFloat(), (unit * state.stretchH).toFloat(), pivot = Offset.Zero)
            translate(-12f, -12f)
        }) {
            for ((part, path) in bag.filterNot { it.first.knockout }) {
                val paint = if (part.deep) deepRed else red
                if (part.mode == "fill" || part.mode == "both") drawPath(path, paint, alpha = alpha)
                if (part.mode != "fill") drawPath(path, paint, alpha = alpha, style = line)
            }
            // The percent, white on the red, where the tab's icon cuts it clear.
            for ((part, path) in bag.filter { it.first.knockout }) {
                if (part.mode == "fill" || part.mode == "both") drawPath(path, Color.White, alpha = alpha)
                if (part.mode != "fill") drawPath(path, Color.White, alpha = alpha, style = line)
            }
        }
    }

    private fun DrawScope.pieces(mouth: Pt, time: Double, widthDp: Double) {
        // A narrow phone throws them a little less far, so they stay on it.
        val reach = min(1.0, max(0.72, widthDp / 390))
        for (piece in pieces) {
            val age = time - POP - piece.delay
            if (age <= 0 || age >= PIECE_LIFE) continue
            val moved = flight(piece, age)
            val fade = if (age < PIECE_LIFE * 0.55) 1.0 else 1 - (age - PIECE_LIFE * 0.55) / (PIECE_LIFE * 0.45)
            val grown = min(1.0, age / 0.09) * piece.size
            val turned = if (piece.kind == 0) 1.0 else 0.3 + 0.7 * abs(cos(piece.flip * age))
            val alpha = fade.toFloat()
            withTransform({
                translate((mouth.x + moved.x * reach).toFloat(), (mouth.y + moved.y * reach).toFloat())
                rotateRad((piece.spin * age).toFloat(), pivot = Offset.Zero)
                scale((grown * turned).toFloat(), grown.toFloat(), pivot = Offset.Zero)
            }) {
                when (piece.kind) {
                    0 -> percentChip(alpha)
                    1 -> priceTag(if (piece.colour % 2 == 0) Brand.orange else Brand.navy, alpha)
                    2 -> coin(alpha)
                    else -> drawRoundRect(listOf(Brand.navy, sky, red, Brand.orange)[piece.colour % 4], Offset(-3f, -8f), Size(6f, 16f), androidx.compose.ui.geometry.CornerRadius(3f), alpha = alpha)
                }
            }
        }
    }

    /** A red disc with a white percent. */
    private fun DrawScope.percentChip(alpha: Float) {
        val r = 13f
        drawCircle(red, r, Offset.Zero, alpha = alpha)
        val dot = r * 0.2f
        drawCircle(Color.White, dot, Offset(-r * 0.36f, -r * 0.34f), alpha = alpha)
        drawCircle(Color.White, dot, Offset(r * 0.36f, r * 0.34f), alpha = alpha)
        drawLine(Color.White, Offset(-r * 0.36f, r * 0.46f), Offset(r * 0.36f, -r * 0.46f), strokeWidth = r * 0.2f, cap = StrokeCap.Round, alpha = alpha)
    }

    /** A price tag: a rounded label with its string hole. */
    private fun DrawScope.priceTag(colour: Color, alpha: Float) {
        drawRoundRect(colour, Offset(-12f, -8f), Size(24f, 16f), androidx.compose.ui.geometry.CornerRadius(5f), alpha = alpha)
        drawCircle(Color.White, 2.4f, Offset(-6.2f, 0f), alpha = alpha)
        drawLine(Color.White.copy(alpha = 0.85f), Offset(-0.5f, 0f), Offset(7f, 0f), strokeWidth = 2.4f, cap = StrokeCap.Round, alpha = alpha)
    }

    /** A NetLet point: the coin's amber, with its darker rim. */
    private fun DrawScope.coin(alpha: Float) {
        drawCircle(amber, 9f, Offset.Zero, alpha = alpha)
        drawCircle(amberRim, 9f - 2.4f, Offset.Zero, alpha = alpha, style = Stroke(1.4f))
    }
}

/**
 * The Deals tab's own moment, the iPhone's `DealsBurst`: drawn over the whole
 * app in one canvas by the clock, so it lays nothing out, and takes no touch —
 * the Deals page under it is usable from the first frame. A press on the tab
 * plays it (`AppModel.pressedDeals`, `DealsBurstRule`); the app's own moves to
 * the tab never do. With the phone's animations off nothing plays, sound
 * included, and TalkBack is told nothing, since nothing it says has changed.
 * The bag is the tab icon's own drawing, its percent white rather than cut
 * clear, so it reads over whatever the page shows; it is never mirrored.
 */
@Composable
fun DealsBurst() {
    val app = LocalApp.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val still = remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    val bag = remember(app.reference.tabIcons) {
        app.reference.tabIcons.icons["deals"]?.filled.orEmpty().map { it to TabPaths.parse(it.d) }
    }
    var time by remember { mutableFloatStateOf(-1f) }
    LaunchedEffect(Unit) {
        // The sound made ready once the app has settled, so the first press starts it with the leap.
        kotlinx.coroutines.delay(3_000)
        if (!still) DealsChime.prepare(context)
    }
    LaunchedEffect(app.dealsBurst) {
        if (app.dealsBurst == 0 || still) return@LaunchedEffect
        DealsChime.play(context)
        val start = withFrameNanos { it }
        var landed = false
        var homed = false
        while (true) {
            val now = (withFrameNanos { it } - start) / 1e9
            // The bag lands: felt, as a press on a product is; and home in the tab, a lighter tap.
            if (!landed && now >= DealsBurstScene.LANDING) { landed = true; haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
            if (!homed && now >= DealsBurstScene.HOME) { homed = true; haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
            if (now > DealsBurstScene.LENGTH) break
            time = now.toFloat()
        }
        time = -1f
    }
    val shown = app.dealsBurstFrozen ?: time.toDouble()
    if (shown < 0) return
    val inset = WindowInsets.navigationBars.getBottom(density) / density.density
    Canvas(Modifier.fillMaxSize()) {
        val d = density.density
        scale(d, d, pivot = Offset.Zero) {
            with(DealsBurstScene) {
                drawScene((size.width / d).toDouble(), (size.height / d).toDouble(), shown, inset.toDouble(), bag)
            }
        }
    }
}

/**
 * The burst's sound, the iPhone's `deals-burst.wav`, made for it beat for
 * beat: air rising as the bag leaps, a thump as it lands, a bell as it bursts,
 * a higher bell on the second throw with pings like coins, a falling whistle
 * home and a pock in the tab. Only while the ringer is on, as a sonification
 * that mixes under whatever is playing; kept, since the tab is pressed again
 * and again, and started from its beginning each time.
 */
object DealsChime {
    private var player: MediaPlayer? = null
    private var ready = false

    fun prepare(context: Context) {
        if (player != null) return
        runCatching {
            context.assets.openFd("deals-burst.wav").use { file ->
                val sound = MediaPlayer()
                sound.setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
                )
                sound.setDataSource(file.fileDescriptor, file.startOffset, file.length)
                sound.setVolume(0.8f, 0.8f)
                sound.setOnPreparedListener { ready = true }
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
