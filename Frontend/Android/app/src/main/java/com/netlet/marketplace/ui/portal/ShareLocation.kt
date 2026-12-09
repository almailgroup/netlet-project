package com.netlet.marketplace.ui.portal

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.location.LocationRequestCompat
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.net.DispatchApi
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** How often a driver's position is handed over: at most one in fifteen seconds, the web's and the iPhone's. */
object ShareRule {
    const val GAP_MS = 15_000L

    fun due(lastSentAt: Long?, now: Long): Boolean = lastSentAt == null || now - lastSentAt >= GAP_MS
}

/**
 * The phone's position while a driver shares it — the iPhone's
 * `PositionSharer`: started by a press, never on its own, handed over at most
 * every fifteen seconds, and stopped when the board is left.
 */
class PositionSharer(
    private val context: Context,
    private val scope: CoroutineScope,
    private val send: suspend (Location) -> Boolean,
    private val now: () -> Long = System::currentTimeMillis,
) {
    var on by mutableStateOf(false)
        private set
    /** A message key: finding, sharing, refused or not found. */
    var status by mutableStateOf<String?>(null)
        private set
    var problem by mutableStateOf(false)
        private set
    var lastSent by mutableStateOf<Long?>(null)
        private set

    private var sentAt: Long? = null
    private var sending = false
    private val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val listener = LocationListenerCompat { arrived(it) }

    /** Starts listening; the permission is the card's to ask for first. */
    fun begin() {
        problem = false
        val provider = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && manager.isProviderEnabled(LocationManager.FUSED_PROVIDER) -> LocationManager.FUSED_PROVIDER
            manager.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            else -> null
        }
        if (provider == null) { fail("tracking.unavailable"); return }
        on = true
        status = "tracking.locating"
        try {
            val request = LocationRequestCompat.Builder(5_000).setQuality(LocationRequestCompat.QUALITY_HIGH_ACCURACY).build()
            LocationManagerCompat.requestLocationUpdates(manager, provider, request, ContextCompat.getMainExecutor(context), listener)
        } catch (refused: SecurityException) {
            fail("ios.tracking.denied")
        }
    }

    fun stop() {
        LocationManagerCompat.removeUpdates(manager, listener)
        on = false
        status = null
    }

    fun fail(key: String) {
        stop()
        status = key
        problem = true
    }

    private fun arrived(location: Location) {
        if (!on || sending || !ShareRule.due(sentAt, now())) return
        sentAt = now()
        sending = true
        scope.launch {
            val kept = try { send(location) } finally { sending = false }
            if (kept) {
                lastSent = now()
                status = "tracking.sharing"
            } else {
                stop()
            }
        }
    }
}

/**
 * A driver choosing, every time, to share where they are while carrying
 * parcels — the web's `ShareLocation`, the iPhone's `ShareLocationCard`: off
 * whenever the board opens, a point at most every fifteen seconds, and
 * stopping takes the position off the server. A refused stop is said, and the
 * last position is then still shown to shoppers, so it can be asked again.
 */
@Composable
fun ShareLocationCard() {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var stillVisible by remember { mutableStateOf(false) }
    val sharer = remember {
        PositionSharer(context, scope, send = { at ->
            try {
                app.client.call(DispatchApi.sharePosition, DispatchApi.Position(at.latitude, at.longitude, at.accuracy.toDouble().takeIf { at.hasAccuracy() }))
                stillVisible = true
                true
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
                val key = (failure as? ApiError)?.sayKey
                app.toast(app.t(if (key == null || key == "error.serverProblem") "tracking.unavailable" else key))
                false
            }
        })
    }
    LaunchedEffect(Unit) {
        stillVisible = try { app.client.call(DispatchApi.mySharing).sharing } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            false
        }
    }
    DisposableEffect(Unit) { onDispose { sharer.stop() } }
    fun granted() = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        .any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
        if (answers.values.any { it }) sharer.begin() else sharer.fail("ios.tracking.denied")
    }
    fun start() {
        if (granted()) sharer.begin()
        else ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    fun stop() {
        sharer.stop()
        scope.launch {
            stillVisible = try {
                app.client.call(DispatchApi.stopSharing)
                false
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
                app.toast(app.t("admin.saveFailed"))
                true
            }
        }
    }
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(app.t("tracking.shareTitle"), style = inter(16.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        Text(app.t("tracking.shareNote"), style = inter(13.sp, 400, Brand.body))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (sharer.on) {
                OutlineButton(app.t("tracking.stop"), Modifier.weight(1f)) { stop() }
            } else {
                NavyButton(app.t("tracking.start"), Modifier.weight(1f)) { start() }
                if (stillVisible) OutlineButton(app.t("tracking.clear"), Modifier.weight(1f)) { stop() }
            }
        }
        val status = sharer.status
        when {
            status != null -> {
                val sent = sharer.lastSent?.takeIf { sharer.on }?.let { " · " + app.t("tracking.lastSent", "time" to kuwaitTime(it, app.language.isRightToLeft)) } ?: ""
                Text(app.t(status) + sent, style = inter(12.sp, 500, if (sharer.problem) Brand.danger else Brand.muted), modifier = Modifier.fillMaxWidth())
            }
            stillVisible -> Text(app.t("tracking.stillVisible"), style = inter(12.sp, 400, Brand.muted))
        }
    }
}

/** A time of day on Kuwait's clock, in Latin digits, as the board writes one. */
private fun kuwaitTime(at: Long, arabic: Boolean): String =
    DateTimeFormatter.ofPattern("HH:mm").withLocale(if (arabic) Locale.forLanguageTag("ar-KW-u-nu-latn") else Locale.UK)
        .format(Instant.ofEpochMilli(at).atOffset(ZoneOffset.ofHours(3)))
