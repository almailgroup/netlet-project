package com.netlet.marketplace.ui

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.netlet.marketplace.app.LocalApp
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * When a press on the Deals tab plays the unwrap, the iPhone's rule: the first
 * press after the app is opened, and then every twentieth after that — the
 * 21st, the 41st — so it stays a treat and is never the price of using the
 * tab. Half an hour away from the app is the app opened again.
 */
object DealsUnwrapRule {
    const val EVERY = 20
    const val AWAY_MS = 30 * 60 * 1000L

    fun plays(press: Int): Boolean = press >= 1 && (press - 1) % EVERY == 0

    fun opensAfresh(awayMs: Long): Boolean = awayMs >= AWAY_MS
}

/** When things happen in the film, in seconds since the press, and how the page moves with it: the iPhone's `DealsFilm`. */
object DealsFilm {
    /** The bow slips open, on the sound's chord. */
    const val OPENS = 1.415
    /** The ribbon is off the screen. */
    const val LENGTH = 2.0
    /** The deals begin to rise as the bow opens, each row a little after the one above. */
    const val RISES = 1.42
    const val RISE_STEP = 0.055
    const val RISE_MS = 550
    /** A row waiting to rise: faint, a little lower and a little smaller. */
    const val WAITING_ALPHA = 0.32f
    const val WAITING_DROP = 26f
    const val WAITING_SCALE = 0.965f

    /** How dark the page is behind the ribbon. */
    fun dim(time: Double): Double = 0.17 * smooth(-0.02, 0.45, time) * (1 - smooth(1.35, 1.85, time))

    /** How long until the row in this place starts to rise, or null once its moment has gone. */
    fun riseDelay(order: Int, since: Double): Double? =
        (RISES + RISE_STEP * order - since).takeIf { since >= 0 && it > 0 }

    fun smooth(from: Double, to: Double, value: Double): Double {
        val x = ((value - from) / (to - from)).coerceIn(0.0, 1.0)
        return x * x * (3 - 2 * x)
    }
}

/**
 * The film's file, the iPhone's `deals-unwrap.clip` read from its folder:
 * every frame's two pictures, the ribbon and its soft shadow, as WebP with a
 * clear background, and where each sits in the frame. The shadow is kept at a
 * quarter of the size, being nothing but soft, and drawn up to its box.
 */
class DealsClip private constructor(private val bytes: ByteArray, val rate: Int, val width: Int, val height: Int, val frames: List<Frame>) {
    data class Part(val x: Int, val y: Int, val width: Int, val height: Int, val start: Int, val length: Int)
    /** Null where there is nothing to draw. */
    data class Frame(val shadow: Part?, val ribbon: Part?)

    /** The frame showing this many seconds in. */
    fun index(time: Double): Int = (time * rate).toInt().coerceIn(0, frames.size - 1)

    /** One picture, decoded here and now: called off the main thread. [halved] is a phone with little memory. */
    fun picture(part: Part, halved: Boolean = false): Bitmap? = runCatching {
        BitmapFactory.decodeByteArray(bytes, part.start, part.length, BitmapFactory.Options().apply { if (halved) inSampleSize = 2 })
    }.getOrNull()

    /** Where the film sits on a screen of this size, filling it and centred: its scale, and its corner. */
    fun placed(screenWidth: Float, screenHeight: Float): Triple<Float, Float, Float> {
        val scale = max(screenWidth / width, screenHeight / height)
        return Triple(scale, (screenWidth - width * scale) / 2, (screenHeight - height * scale) / 2)
    }

    companion object {
        const val FILE = "deals-unwrap.clip"

        fun open(context: Context): DealsClip? = runCatching { context.assets.open(FILE).use { it.readBytes() } }.getOrNull()?.let(::read)

        /** "NLC1", then the rate, the size and the count, then a row per picture: its box, where its bytes start and how many. */
        fun read(bytes: ByteArray): DealsClip? {
            if (bytes.size < 12 || String(bytes, 0, 4, Charsets.US_ASCII) != "NLC1") return null
            val file = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            fun word(at: Int) = file.getShort(at).toInt() and 0xffff
            val rate = word(4)
            val count = word(10)
            if (rate == 0 || count == 0 || bytes.size < 12 + count * 32) return null
            fun part(at: Int): Part? {
                val start = file.getInt(at + 8)
                val length = file.getInt(at + 12)
                if (length <= 0 || start < 0 || start.toLong() + length > bytes.size) return null
                return Part(word(at), word(at + 2), word(at + 4), word(at + 6), start, length)
            }
            return DealsClip(bytes, rate, word(6), word(8), List(count) { Frame(part(12 + it * 32), part(28 + it * 32)) })
        }
    }
}

/**
 * Frames decoded a little ahead of the clock, three at a time, off the main
 * thread. A phone that falls behind drops the frames whose moment has gone
 * rather than slowing the film down, and no more than a few are ever held: a
 * frame's memory is handed back once two newer ones have been drawn.
 */
class DealsReel(private val clip: DealsClip, private val halved: Boolean = false) {
    class Frame(val index: Int, val shadow: Bitmap?, val ribbon: Bitmap?) {
        val shadowImage: ImageBitmap? = shadow?.asImageBitmap()
        val ribbonImage: ImageBitmap? = ribbon?.asImageBitmap()
        fun free() { shadow?.recycle(); ribbon?.recycle() }
    }

    private val ready = sortedMapOf<Int, Frame>()
    private val shown = ArrayDeque<Frame>()
    private val workers = Executors.newFixedThreadPool(3)
    private var asked = 0
    private var now = 0
    private var stopped = false

    /** The newest frame decoded for this moment, null when nothing is newer than what is on screen; and the ones coming up are asked for. */
    @Synchronized fun take(index: Int): Frame? {
        if (stopped) return null
        now = index
        val due = ready.keys.filter { it <= index }
        val frame = due.lastOrNull()?.let { ready[it] }
        for (key in due) ready.remove(key)?.takeIf { it !== frame }?.free()
        if (frame != null) {
            shown.addLast(frame)
            while (shown.size > 3) shown.removeFirst().free()
        }
        for (next in max(asked, index)..min(clip.frames.size - 1, index + AHEAD)) {
            asked = next + 1
            workers.execute { decode(next) }
        }
        return frame
    }

    private fun decode(index: Int) {
        if (late(index)) return
        val parts = clip.frames[index]
        val frame = Frame(index, parts.shadow?.let { clip.picture(it) }, parts.ribbon?.let { clip.picture(it, halved) })
        // On its way to the screen's own memory before its moment comes.
        frame.ribbon?.prepareToDraw()
        synchronized(this) { if (stopped || index < now) frame.free() else ready[index] = frame }
    }

    @Synchronized private fun late(index: Int) = stopped || index < now

    /** The film is over: nothing more is decoded. What was drawn last is left to the collector, since a frame of it may still be on its way. */
    @Synchronized fun stop() {
        stopped = true
        workers.shutdownNow()
        ready.values.forEach { it.free() }
        ready.clear()
        shown.clear()
    }

    companion object { const val AHEAD = 8 }
}

/** The dim behind the ribbon: the shop's deepest navy. */
private val SHADE = Color(0xFF0A1F45)

/**
 * The Deals tab's own moment, the iPhone's `DealsUnwrap`: the page is wrapped
 * like a gift. A satin ribbon glides in already tied, a gold percent tag on
 * its bow, as the page dims a little behind it; one end is pulled, the bow
 * slips open, the ribbon slides away and the deals rise into place
 * (`dealRise`). It is a film, a real ribbon rendered in 3D with a clear
 * background, drawn over the whole app by the clock, so it lays nothing out,
 * and takes no touch — the Deals page under it is usable from the first frame.
 * A press on the tab plays it (`AppModel.pressedDeals`, `DealsUnwrapRule`); the
 * app's own moves to the tab never do. With the phone's animations off nothing
 * plays, sound included, and TalkBack is told nothing, since nothing it says
 * has changed. It is a picture, so it is never mirrored.
 */
@Composable
fun DealsUnwrap() {
    val app = LocalApp.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val still = remember { animationsOff(context) }
    var time by remember { mutableStateOf<Double?>(null) }
    var frame by remember { mutableStateOf<DealsReel.Frame?>(null) }
    var clip by remember { mutableStateOf<DealsClip?>(null) }
    LaunchedEffect(Unit) {
        // The film and its sound made ready once the app has settled, so the first press starts them together.
        delay(3_000)
        if (still) return@LaunchedEffect
        DealsChime.prepare(context)
        if (clip == null) clip = withContext(Dispatchers.IO) { DealsClip.open(context) }
    }
    LaunchedEffect(app.dealsUnwrap) {
        if (app.dealsUnwrap == 0 || still) return@LaunchedEffect
        val film = clip ?: withContext(Dispatchers.IO) { DealsClip.open(context) }?.also { clip = it } ?: return@LaunchedEffect
        val small = (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true
        val reel = DealsReel(film, halved = small)
        try {
            DealsChime.play(context)
            val start = withFrameNanos { it }
            var opened = false
            while (true) {
                val now = (withFrameNanos { it } - start) / 1e9
                if (now >= DealsFilm.LENGTH) break
                // The bow gives, on the chord: felt.
                if (!opened && now >= DealsFilm.OPENS) { opened = true; haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
                reel.take(film.index(now))?.let { frame = it }
                time = now
            }
        } finally {
            time = null
            frame = null
            reel.stop()
        }
    }
    // A screen test's frame of the film, held still.
    val frozen = app.dealsUnwrapFrozen
    LaunchedEffect(frozen) {
        if (frozen == null) { if (time == null) frame = null; return@LaunchedEffect }
        val film = clip ?: DealsClip.open(context)?.also { clip = it } ?: return@LaunchedEffect
        val at = film.index(frozen)
        frame = DealsReel.Frame(at, film.frames[at].shadow?.let { film.picture(it) }, film.frames[at].ribbon?.let { film.picture(it) })
    }
    val shown = frozen ?: time ?: return
    val film = clip ?: return
    Canvas(Modifier.fillMaxSize()) {
        drawRect(SHADE, alpha = DealsFilm.dim(shown).toFloat())
        frame?.let { drawFrame(film, it) }
    }
}

private fun DrawScope.drawFrame(clip: DealsClip, frame: DealsReel.Frame) {
    val (scale, left, top) = clip.placed(size.width, size.height)
    val parts = clip.frames[frame.index]
    for ((image, part) in listOf(frame.shadowImage to parts.shadow, frame.ribbonImage to parts.ribbon)) {
        if (image == null || part == null) continue
        drawImage(
            image,
            dstOffset = IntOffset((left + part.x * scale).roundToInt(), (top + part.y * scale).roundToInt()),
            dstSize = IntSize((part.width * scale).roundToInt(), (part.height * scale).roundToInt()),
            filterQuality = FilterQuality.Low,
        )
    }
}

internal fun animationsOff(context: Context): Boolean =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

/**
 * A row of the Deals page waiting behind the ribbon and rising into place as
 * the bow opens, each a little after the one above: an alpha, an offset and a
 * scale on its own layer, so nothing in the page is laid out again. The page is
 * made by the very press that plays the film, so a row asks as it is made as
 * well as when the count moves. Still with animations off, and on the app's own
 * moves to the tab, which play nothing.
 */
fun Modifier.dealRise(order: Int): Modifier = composed {
    val app = LocalApp.current
    val context = LocalContext.current
    fun waits(): Double? = app.dealsUnwrapAt?.let { DealsFilm.riseDelay(order, (SystemClock.elapsedRealtime() - it) / 1000.0) }
    val still = remember { animationsOff(context) }
    val risen = remember { Animatable(if (!still && waits() != null) 0f else 1f) }
    LaunchedEffect(app.dealsUnwrap) {
        val wait = if (still) null else waits()
        if (wait == null) { risen.snapTo(1f); return@LaunchedEffect }
        risen.snapTo(0f)
        delay((wait * 1000).toLong())
        risen.animateTo(1f, tween(DealsFilm.RISE_MS, easing = RISE))
    }
    graphicsLayer {
        val k = risen.value
        alpha = DealsFilm.WAITING_ALPHA + (1 - DealsFilm.WAITING_ALPHA) * k
        translationY = (1 - k) * DealsFilm.WAITING_DROP * density
        val scale = DealsFilm.WAITING_SCALE + (1 - DealsFilm.WAITING_SCALE) * k
        scaleX = scale
        scaleY = scale
    }
}

private val RISE = CubicBezierEasing(0.3f, 1f, 0.6f, 1f)

/**
 * The film's sound, the iPhone's `deals-unwrap.wav`, made for it: nearly
 * silent as the ribbon glides in and its end is drawn, then one soft, warm
 * chord as the bow opens. Only while the ringer is on, as a sonification that mixes under
 * whatever is playing; kept, since the tab is pressed again and again, and
 * started from its beginning each time.
 */
object DealsChime {
    private var player: MediaPlayer? = null
    private var ready = false

    fun prepare(context: Context) {
        if (player != null) return
        runCatching {
            context.assets.openFd("deals-unwrap.wav").use { file ->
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
