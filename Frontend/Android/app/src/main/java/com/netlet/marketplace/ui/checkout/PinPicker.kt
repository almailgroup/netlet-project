package com.netlet.marketplace.ui.checkout

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.model.Pin
import com.netlet.marketplace.model.PlaceAnswer
import com.netlet.marketplace.model.line
import com.netlet.marketplace.model.problem
import com.netlet.marketplace.model.rounded
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.PinGlyph
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import java.io.File
import kotlin.coroutines.resume

/**
 * The map under an address: OpenStreetMap through osmdroid, which needs no
 * account — the web's fallback map and the one an Android phone can draw
 * without a key restricted to this app. The map is a picture of the ground,
 * so it is laid out left to right on either page while what is round it
 * follows the page.
 *
 * Its tiles are fetched only on a phone: under the screen tests nothing goes
 * to OpenStreetMap's servers, whose terms ask for real use only, and the map
 * is the grey of a map with no tiles.
 */
internal val underTest: Boolean get() = Build.FINGERPRINT == "robolectric"

internal fun mapsReady(context: Context) {
    val settings = Configuration.getInstance()
    if (settings.userAgentValue == context.packageName) return
    settings.userAgentValue = context.packageName
    val base = File(context.cacheDir, "osmdroid")
    settings.osmdroidBasePath = base
    settings.osmdroidTileCache = File(base, "tiles")
}

/** Whether the phone asked for less motion: the pin then neither lifts nor bounces. */
private fun lessMotion(context: Context): Boolean =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

/**
 * An osmdroid map at a place. `interactive` maps move under a finger, say when
 * a move starts (`onMove`) and when they have rested for `REST_MS` (`onRest`),
 * and bring a tapped spot to the middle; a still one takes no touch.
 */
@Composable
private fun OsmMap(
    centre: Pin,
    zoom: Double,
    modifier: Modifier = Modifier,
    interactive: Boolean = false,
    moveTo: Pin? = null,
    onMove: () -> Unit = {},
    onRest: (Pin) -> Unit = {},
) {
    val context = LocalContext.current
    val move by rememberUpdatedState(onMove)
    val rest by rememberUpdatedState(onRest)
    val scope = rememberCoroutineScope()
    val holder = remember { arrayOfNulls<MapView>(1) }
    androidx.compose.runtime.CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        AndroidView(
            modifier = modifier,
            factory = { ctx ->
                mapsReady(ctx)
                MapView(ctx).apply {
                    setTileSource(TileSourceFactory.MAPNIK)
                    setUseDataConnection(!underTest)
                    // OpenStreetMap's tiles carry its credit on the map, as its terms ask.
                    overlays.add(org.osmdroid.views.overlay.CopyrightOverlay(ctx))
                    zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
                    isTilesScaledToDpi = true
                    minZoomLevel = 7.0
                    maxZoomLevel = 19.0
                    controller.setZoom(zoom)
                    controller.setCenter(GeoPoint(centre.lat, centre.lng))
                    if (interactive) {
                        setMultiTouchControls(true)
                        var resting: Job? = null
                        var ready = false
                        addMapListener(object : MapListener {
                            private fun changed(): Boolean {
                                if (!ready) return true
                                move()
                                resting?.cancel()
                                resting = scope.launch {
                                    delay(REST_MS)
                                    val here = mapCenter
                                    rest(Pin(here.latitude, here.longitude))
                                }
                                return true
                            }
                            override fun onScroll(event: ScrollEvent?) = changed()
                            override fun onZoom(event: ZoomEvent?) = changed()
                        })
                        overlays.add(MapEventsOverlay(object : org.osmdroid.events.MapEventsReceiver {
                            override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                                p?.let { controller.animateTo(it) }
                                return true
                            }
                            override fun longPressHelper(p: GeoPoint?) = false
                        }))
                        // The first layout scrolls the map to its centre; that is not a move.
                        post { ready = true; rest(Pin(mapCenter.latitude, mapCenter.longitude)) }
                    } else {
                        setOnTouchListener { _, _ -> true }
                    }
                    holder[0] = this
                }
            },
            update = { map ->
                if (moveTo != null) {
                    val here = map.mapCenter
                    if (here.latitude != moveTo.lat || here.longitude != moveTo.lng) {
                        map.controller.animateTo(GeoPoint(moveTo.lat, moveTo.lng), 17.0, 600L)
                    }
                }
            },
            onRelease = { map -> map.onDetach() },
        )
    }
    DisposableEffect(Unit) {
        holder[0]?.onResume()
        onDispose { holder[0]?.onPause() }
    }
}

/** How long the map must hold still before the address there is asked for. */
private const val REST_MS = 350L

/** Lucide's map pin, in its 24 grid: the pin it always was. */
private val PIN_OUTLINE = PathParser().parsePathString("M20 10c0 4.993-5.539 10.193-7.399 11.799a1 1 0 0 1-1.202 0C9.539 20.193 4 14.993 4 10a8 8 0 0 1 16 0").toPath()

/**
 * The pin itself, its point on the middle of whatever holds it: the orange
 * map pin it always was with the navy line, a shadow at the point, and a ring
 * where it lands. **It lifts while the map moves and drops back with a squash
 * and a bounce when the map rests** — the web's `PinMark` — and neither under
 * less motion.
 */
@Composable
fun PinMark(lifted: Boolean = false, drops: Int = 0, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val still = remember { lessMotion(context) }
    val lift by animateDpAsState(if (lifted && !still) 14.dp else 0.dp, if (lifted) tween(160) else spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow), label = "pin-lift")
    val squash = remember { Animatable(1f) }
    val ring = remember { Animatable(0f) }
    LaunchedEffect(drops) {
        if (drops == 0 || still) return@LaunchedEffect
        launch {
            squash.snapTo(0.8f)
            squash.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = Spring.StiffnessMedium))
        }
        ring.snapTo(0.001f)
        ring.animateTo(1f, tween(700))
        ring.snapTo(0f)
    }
    Box(modifier.size(width = 64.dp, height = 120.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(64.dp, 120.dp)) {
            val foot = Offset(size.width / 2, size.height / 2)
            // The ring where it landed, and the shadow at the point.
            if (ring.value > 0f) {
                val grow = 0.2f + 1.2f * ring.value
                drawCircle(Brand.orange.copy(alpha = 0.75f * (1f - ring.value)), radius = 18.dp.toPx() * grow, center = foot, style = Stroke(2.dp.toPx()))
            }
            val shade = (1f - lift.toPx() / 28.dp.toPx()).coerceIn(0.4f, 1f)
            drawOval(Color.Black.copy(alpha = 0.22f * shade), topLeft = Offset(foot.x - 7.dp.toPx() * shade, foot.y - 2.dp.toPx()), size = androidx.compose.ui.geometry.Size(14.dp.toPx() * shade, 4.dp.toPx()))
            val unit = 40.dp.toPx() / 24f
            translate(left = foot.x - 12f * unit, top = foot.y - 22f * unit - lift.toPx()) {
                scale(scaleX = 2f - squash.value, scaleY = squash.value, pivot = Offset(12f * unit, 22f * unit)) {
                    scale(unit, pivot = Offset.Zero) {
                        drawPath(PIN_OUTLINE, Brand.orange)
                        drawPath(PIN_OUTLINE, Brand.deepNavy, style = Stroke(1.6f))
                        drawCircle(Color.White, radius = 3f, center = Offset(12f, 10f))
                        drawCircle(Brand.deepNavy, radius = 3f, center = Offset(12f, 10f), style = Stroke(1.6f))
                    }
                }
            }
        }
    }
}

/** A saved pin on a map that does not move, the pin in its middle. */
@Composable
fun StillPinMap(pin: Pin, modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(16.dp)).background(Brand.tint).border(1.dp, Brand.cardLine, RoundedCornerShape(16.dp)).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        OsmMap(pin, 17.0, Modifier.fillMaxSize())
        PinMark()
    }
}

/**
 * The pin card at the top of an address form — the web's `PinPicker`, the
 * iPhone's `PinField`: drop one and the area, block and street fill
 * themselves, move it, or take it away.
 */
@Composable
fun PinCard(pin: Pin?, place: PlaceAnswer?, governorate: String?, onPick: (Pin, PlaceAnswer?) -> Unit, onRemove: () -> Unit) {
    val app = LocalApp.current
    var picking by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.surface).border(1.dp, Brand.line, RoundedCornerShape(16.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (pin != null) {
            // The saved pin on a still map; a press on it opens the map at the pin.
            // "Move the pin" below is the same act for TalkBack, so the map is not a second element to it.
            Box(Modifier.fillMaxWidth().height(180.dp).clickable { picking = true }.clearAndSetSemantics { }) {
                StillPinMap(pin, Modifier.fillMaxSize())
                Text(
                    app.t("pin.tapToMove"), style = inter(12.sp, 700, Brand.navy),
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp).shadow(4.dp, CircleShape)
                        .background(Brand.surface, CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
            val line = place?.parts?.line(app.language, app.kuwait).orEmpty()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size(18.dp)) {
                    drawCircle(Brand.successSolid)
                    val u = size.width / 24f
                    drawPath(
                        androidx.compose.ui.graphics.Path().apply { moveTo(7f * u, 12.5f * u); lineTo(10.5f * u, 16f * u); lineTo(17f * u, 8.5f * u) },
                        Color.White, style = Stroke(2.4f * u, cap = androidx.compose.ui.graphics.StrokeCap.Round),
                    )
                }
                Text(
                    if (line.isEmpty()) app.t("pin.pinned") else app.t("pin.pinnedAt", "place" to "⁨$line⁩"),
                    style = inter(14.sp, 600, Brand.navy),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlineButton(app.t("pin.move"), Modifier.weight(1f)) { picking = true }
                OutlineButton(app.t("pin.remove"), Modifier.weight(1f)) { onRemove() }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(44.dp).background(Brand.accentWash, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) { PinGlyph(20.dp) }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(app.t("pin.findTitle"), style = inter(15.sp, 700, Brand.navy))
                    Text(app.t("pin.findNote"), style = inter(13.sp, 400, Brand.muted))
                }
            }
            NavyButton(app.t("pin.drop"), Modifier.fillMaxWidth()) { picking = true }
        }
    }
    if (picking) {
        val reference = app.kuwait
        val start = pin ?: governorate?.let { reference.governorateCentres[it] } ?: reference.centre
        PinPicker(start = start, zoomedIn = pin != null, onClose = { picking = false }) { picked, read ->
            picking = false
            onPick(picked, read)
        }
    }
}

/** What the address at the resting pin is, as it is asked. */
private sealed interface Reading {
    data object Asking : Reading
    data class Read(val place: PlaceAnswer?) : Reading
    data class Failed(val key: String) : Reading
}

/**
 * The whole screen to place a pin: the map moves under a still pin, the
 * address at the resting pin in a bubble over it (`maps.placeAt`), and "Pin it
 * here". A new pin starts where the shopper is — the phone's question comes
 * with the map — and a pin being moved opens on itself and asks nothing.
 */
@Composable
fun PinPicker(start: Pin, zoomedIn: Boolean, onClose: () -> Unit, onPick: (Pin, PlaceAnswer?) -> Unit) {
    val app = LocalApp.current
    val view = LocalView.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var settled by remember { mutableStateOf(start) }
    var lifted by remember { mutableStateOf(false) }
    var drops by remember { mutableIntStateOf(0) }
    val readings = remember { mutableStateOf<Pair<String, Reading>?>(null) }
    var lookup by remember { mutableStateOf<Job?>(null) }
    var pinning by remember { mutableStateOf(false) }
    var moveTo by remember { mutableStateOf<Pin?>(null) }
    var locating by remember { mutableStateOf(false) }
    var locationProblem by remember { mutableStateOf<String?>(null) }

    fun keyOf(pin: Pin) = pin.rounded().let { "%.5f,%.5f".format(java.util.Locale.ROOT, it.lat, it.lng) }

    suspend fun fetch(pin: Pin): Reading {
        val kept = pin.rounded()
        return try {
            Reading.Read(app.client.call(Api.placeAt, Api.PlaceQuery(kept.lat, kept.lng, app.language.code)))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            Reading.Failed(if ((failure as? ApiError)?.sayKey == "pin.lookupTooMany") "pin.lookupTooMany" else "pin.lookupFailed")
        }
    }

    fun read(pin: Pin) {
        lookup?.cancel()
        val key = keyOf(pin)
        val known = readings.value
        if (known?.first == key && known.second is Reading.Read) return
        readings.value = key to Reading.Asking
        lookup = scope.launch {
            val answer = fetch(pin)
            readings.value = key to answer
            if (answer is Reading.Read) answer.place?.parts?.line(app.language, app.kuwait)?.takeIf { it.isNotEmpty() }?.let { view.announceForAccessibility(it) }
        }
    }

    val finder = rememberLocationFinder(
        onFound = { found ->
            locating = false
            if (found.problem(app.kuwait) != null) locationProblem = "address.pinOutsideKuwait" else moveTo = found
        },
        onProblem = { key -> locating = false; locationProblem = key },
    )
    fun locate() { locationProblem = null; locating = true; finder() }
    LaunchedEffect(Unit) { if (!zoomedIn && !underTest) locate() }

    val current = readings.value?.takeIf { it.first == keyOf(settled) }?.second
    val found = (current as? Reading.Read)?.place
    val pinProblem = settled.problem(app.kuwait)

    fun finish(pin: Pin, place: PlaceAnswer?) { lookup?.cancel(); onPick(pin, place) }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(Brand.ground)) {
            Row(
                Modifier.fillMaxWidth().background(Brand.surface).statusBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    app.t("common.close"), style = inter(15.sp, 600, Brand.navy),
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClose)
                        .semantics { role = Role.Button; contentDescription = app.t("pin.cancel") }
                        .heightIn(min = 44.dp).padding(horizontal = 10.dp, vertical = 12.dp),
                )
                Text(app.t("pin.drop"), style = inter(16.sp, 700, Brand.ink), textAlign = TextAlign.Center, modifier = Modifier.weight(1f).semantics { heading() })
                Spacer(Modifier.widthIn(min = 72.dp))
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                OsmMap(
                    start, if (zoomedIn) 17.0 else 14.0, Modifier.fillMaxSize().semantics { contentDescription = app.t("pin.mapLabel") },
                    interactive = true,
                    moveTo = moveTo,
                    onMove = { if (!lifted) { lookup?.cancel(); lifted = true } },
                    onRest = { here ->
                        settled = here
                        if (lifted) {
                            lifted = false
                            drops += 1
                            if (app.hapticsOn) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        }
                        read(here)
                    },
                )
                PinMark(lifted, drops)
                if (!lifted) {
                    val line = found?.parts?.line(app.language, app.kuwait).orEmpty()
                    val (words, muted) = when (current) {
                        null, Reading.Asking -> app.t("pin.finding") to false
                        is Reading.Failed -> app.t(current.key) to true
                        is Reading.Read -> if (line.isEmpty()) app.t("pin.nothingHere") to true else line to false
                    }
                    Text(
                        words,
                        style = inter(13.sp, if (muted) 600 else 700, if (muted) Brand.muted else Brand.navy),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        modifier = Modifier.offset(y = (-86).dp).widthIn(max = 300.dp).shadow(6.dp, RoundedCornerShape(14.dp))
                            .background(Brand.surface, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 8.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
            Column(
                Modifier.fillMaxWidth().background(Brand.surface).navigationBarsPadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(app.t("pin.howTo"), style = inter(13.sp, 400, Brand.body))
                if (found != null) Text(app.t(if (found.source == "apple") "pin.fromApple" else "pin.fromOsm"), style = inter(12.sp, 400, Brand.muted))
                locationProblem?.let { Text(app.t(it), style = inter(13.sp, 500, Brand.danger)) }
                pinProblem?.let { Text(app.t(it), style = inter(13.sp, 500, Brand.danger)) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlineButton(app.t(if (locating) "pin.locating" else "pin.useLocation"), Modifier.weight(1f), enabled = !locating) { locate() }
                    NavyButton(app.t(if (pinning) "pin.pinning" else "pin.confirm"), Modifier.weight(1f), enabled = pinProblem == null && !pinning && !lifted) {
                        val pin = settled.rounded()
                        when (current) {
                            is Reading.Read -> finish(pin, current.place)
                            is Reading.Failed -> finish(pin, null)
                            else -> {
                                pinning = true
                                scope.launch {
                                    val answer = withTimeoutOrNull(4_000) { fetch(pin) }
                                    pinning = false
                                    finish(pin, (answer as? Reading.Read)?.place)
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
 * Where the phone is, asked once: the permission first if it has not been
 * given, then the current fix (`LocationManagerCompat.getCurrentLocation`),
 * given up after ten seconds.
 */
@Composable
private fun rememberLocationFinder(onFound: (Pin) -> Unit, onProblem: (String) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val found by rememberUpdatedState(onFound)
    val problem by rememberUpdatedState(onProblem)
    fun granted() = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        .any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
    fun fix() {
        scope.launch {
            val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val provider = when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && manager.isProviderEnabled(LocationManager.FUSED_PROVIDER) -> LocationManager.FUSED_PROVIDER
                manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
                manager.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
                else -> null
            }
            if (provider == null) { problem("pin.notFound"); return@launch }
            val location = try {
                withTimeoutOrNull(10_000) {
                    suspendCancellableCoroutine<android.location.Location?> { going ->
                        val signal = androidx.core.os.CancellationSignal()
                        going.invokeOnCancellation { signal.cancel() }
                        @Suppress("MissingPermission")
                        LocationManagerCompat.getCurrentLocation(manager, provider, signal, ContextCompat.getMainExecutor(context)) { going.resume(it) }
                    }
                }
            } catch (refused: SecurityException) {
                problem("pin.denied"); return@launch
            }
            if (location == null) problem("pin.notFound") else found(Pin(location.latitude, location.longitude))
        }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
        if (answers.values.any { it }) fix() else problem("pin.denied")
    }
    return {
        if (granted()) fix()
        else ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
}
