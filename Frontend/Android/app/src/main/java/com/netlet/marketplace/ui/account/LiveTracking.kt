package com.netlet.marketplace.ui.account

import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.Canvas as DrawCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.model.Pin
import com.netlet.marketplace.model.TrackedParcel
import com.netlet.marketplace.model.TrackingWords
import com.netlet.marketplace.net.AfterSalesApi
import com.netlet.marketplace.ui.checkout.mapsReady
import com.netlet.marketplace.ui.checkout.underTest
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import java.time.Instant

/** How often the panel asks again while it is shown: what makes the estimate move. */
private const val ASK_AGAIN_MS = 20_000L

/**
 * Where the parcels on the road are — the iPhone's `TrackingPanel`, the web's
 * `TrackParcels`: which company, the sellers and the door, and while the
 * driver chooses to share it, how far away they are and both on a map. A
 * driver not sharing is said, never drawn as nothing. Asked again every 20
 * seconds while shown; nothing is drawn while no parcel is on the road.
 */
@Composable
fun TrackingPanel(reference: String, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    var parcels by remember(reference) { mutableStateOf<List<TrackedParcel>>(emptyList()) }
    LaunchedEffect(reference) {
        while (true) {
            try {
                parcels = app.client.call(AfterSalesApi.tracking, AfterSalesApi.Reference(reference))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // A read that failed leaves what was shown; the next asks again.
            }
            delay(ASK_AGAIN_MS)
        }
    }
    if (parcels.isEmpty()) return
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        parcels.forEach { ParcelOnTheRoad(it) }
    }
}

private fun words(app: AppModel): (String, Map<String, Any>) -> String =
    { key, params -> app.t(key, *params.map { it.key to it.value }.toTypedArray()) }

@Composable
private fun ParcelOnTheRoad(parcel: TrackedParcel) {
    val app = LocalApp.current
    val t = words(app)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brand.surface)
            .border(1.dp, Brand.cardLine, RoundedCornerShape(18.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            VanMark()
            Text(TrackingWords.heading(parcel, t), style = inter(15.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        }
        val where = (listOf(parcel.sellers.joinToString(" · ")) + listOfNotNull(parcel.doorLabel)).filter { it.isNotBlank() }
        if (where.isNotEmpty()) Text(where.joinToString(" · "), style = inter(13.sp, 400, Brand.muted))
        val driver = parcel.driver
        if (driver != null) {
            Text(
                TrackingWords.eta(parcel, t), style = inter(15.sp, 600, Brand.ink),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            Text(TrackingWords.updated(parcel, Instant.now(), t), style = inter(12.sp, 400, Brand.muted))
            TrackMap(driver, parcel.door, Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(12.dp))
                .semantics { contentDescription = app.t("tracking.mapLabel") })
        } else {
            Text(app.t("tracking.notSharing"), style = inter(13.sp, 400, Brand.body))
        }
    }
}

/** A small van in the navy, the parcel's mark. */
@Composable
private fun VanMark() {
    val flip = LocalLayoutDirection.current == LayoutDirection.Rtl
    DrawCanvas(Modifier.size(22.dp).clearAndSetSemantics { }) {
        val u = size.width / 24f
        val x = { v: Float -> if (flip) size.width - v * u else v * u }
        val body = androidx.compose.ui.graphics.Path().apply {
            moveTo(x(2f), 7f * u); lineTo(x(14f), 7f * u); lineTo(x(14f), 17f * u); lineTo(x(2f), 17f * u); close()
            moveTo(x(14f), 10f * u); lineTo(x(18.5f), 10f * u); lineTo(x(22f), 13.5f * u); lineTo(x(22f), 17f * u); lineTo(x(14f), 17f * u); close()
        }
        drawPath(body, Brand.deepNavy)
        listOf(6.5f, 17.5f).forEach { cx ->
            drawCircle(androidx.compose.ui.graphics.Color.White, radius = 2.9f * u, center = Offset(x(cx), 18f * u))
            drawCircle(Brand.deepNavy, radius = 2f * u, center = Offset(x(cx), 18f * u))
        }
    }
}

/**
 * The driver and the door on one map, framed to show both — OpenStreetMap,
 * as the address map is, its credit on it. A map is a picture of the ground,
 * so it is laid out left to right on either page.
 */
@Composable
private fun TrackMap(driver: Pin, door: Pin?, modifier: Modifier) {
    val navy = Brand.deepNavy.toArgb()
    val orange = Brand.orange.toArgb()
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(modifier.background(Brand.tint)) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    mapsReady(context)
                    MapView(context).apply {
                        setTileSource(TileSourceFactory.MAPNIK)
                        setUseDataConnection(!underTest)
                        overlays.add(org.osmdroid.views.overlay.CopyrightOverlay(context))
                        zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
                        isTilesScaledToDpi = true
                        setMultiTouchControls(true)
                    }
                },
                update = { map ->
                    map.overlays.removeAll { it is Spot }
                    door?.let { map.overlays.add(Spot(GeoPoint(it.lat, it.lng), orange)) }
                    map.overlays.add(Spot(GeoPoint(driver.lat, driver.lng), navy))
                    frame(map, driver, door)
                    map.invalidate()
                },
            )
        }
    }
}

/** Both points in view with room round them; the driver alone at street level. */
private fun frame(map: MapView, driver: Pin, door: Pin?) {
    if (door == null) {
        map.controller.setZoom(15.0)
        map.controller.setCenter(GeoPoint(driver.lat, driver.lng))
        return
    }
    val pad = 0.004
    val box = BoundingBox(
        maxOf(driver.lat, door.lat) + pad, maxOf(driver.lng, door.lng) + pad,
        minOf(driver.lat, door.lat) - pad, minOf(driver.lng, door.lng) - pad,
    )
    map.controller.setCenter(box.centerWithDateLine)
    // The map lays itself out after this; framing then keeps both in view at the size it is drawn.
    map.addOnFirstLayoutListener { _, _, _, _, _ -> map.zoomToBoundingBox(box, false, 48) }
    map.controller.setZoom(13.0)
}

/** A point on the map: a filled circle in its colour with a white ring. */
private class Spot(private val at: GeoPoint, private val colour: Int) : Overlay() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colour }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }

    override fun draw(canvas: Canvas, map: MapView, shadow: Boolean) {
        if (shadow) return
        val point = map.projection.toPixels(at, null)
        val density = map.resources.displayMetrics.density
        canvas.drawCircle(point.x.toFloat(), point.y.toFloat(), 11f * density, ring)
        canvas.drawCircle(point.x.toFloat(), point.y.toFloat(), 8f * density, fill)
    }
}
