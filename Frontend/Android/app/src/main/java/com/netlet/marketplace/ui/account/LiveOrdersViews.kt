package com.netlet.marketplace.ui.account

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.netlet.marketplace.app.LiveOrders
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asksForNotifications
import com.netlet.marketplace.model.OrderDetail
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/** The phone was asked for leave to post notifications at least once. */
private const val ASKED_KEY = "netlet.liveAsked"
/** "Not now" on an order's card: it is not offered again. */
private const val DECLINED_KEY = "netlet.liveAskDeclined"

private fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

/**
 * How the phone is asked to let NetLet's notifications through: Android 13
 * and up asks the shopper (the system's own question, at most twice before
 * it stops asking); otherwise, or once it stops, the phone's settings for
 * NetLet open, where notifications are turned on.
 */
private class NotificationAsk(val canAsk: Boolean, val run: () -> Unit)

@Composable
private fun rememberNotificationAsk(answered: () -> Unit): NotificationAsk {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("netlet", Context.MODE_PRIVATE) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { answered() }
    val granted = asksForNotifications &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    val asked = prefs.getBoolean(ASKED_KEY, false)
    val rationale = asksForNotifications && context.activity()?.let {
        ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.POST_NOTIFICATIONS)
    } == true
    // Never asked, or turned down once: the system will ask. Turned down for good, or allowed and switched off: the settings.
    val canAsk = asksForNotifications && !granted && (!asked || rationale)
    return NotificationAsk(canAsk) {
        if (canAsk) {
            prefs.edit().putBoolean(ASKED_KEY, true).apply()
            request.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            val settings = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(settings) }
        }
    }
}

/** Whether the phone lets NetLet show anything, read again whenever the screen comes back (from the settings, say). */
@Composable
private fun rememberAllows(live: LiveOrders): Pair<Boolean, () -> Unit> {
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    val allows = remember(tick) { live.systemAllows }
    return allows to { tick++ }
}

/**
 * Preferences' row for orders on the lock screen — the iPhone's
 * `LiveTrackingCard`: the shopper's own switch, on until turned off, and
 * while it is on and the phone keeps NetLet's notifications out, a line
 * saying so with the way to let them through. Drawn only where the app
 * follows orders at all (never in the recorded demo).
 */
@Composable
fun LiveOrdersRow() {
    val app = LocalApp.current
    val live = app.liveOrders ?: return
    val scope = rememberCoroutineScope()
    val (allows, readAgain) = rememberAllows(live)
    val ask = rememberNotificationAsk { readAgain(); app.refreshLive() }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp)
                .clickable {
                    val on = !live.switchedOn
                    scope.launch { live.setSwitchedOn(on) }
                    if (on && !allows) ask.run()
                }
                .semantics {
                    role = Role.Switch
                    toggleableState = if (live.switchedOn) ToggleableState.On else ToggleableState.Off
                }
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(app.t("android.live.switch"), style = inter(15.sp, 600, Brand.ink))
                Text(app.t("android.live.note"), style = inter(13.sp, 400, Brand.body))
            }
            Spacer(Modifier.width(12.dp))
            Switch(checked = live.switchedOn, onCheckedChange = null, colors = SwitchDefaults.colors(checkedTrackColor = Brand.control))
        }
        if (live.switchedOn && !allows) {
            Column(
                Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(12.dp)).background(Brand.warningWash).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(app.t("android.live.systemOff"), style = inter(13.sp, 500, Brand.warningInk))
                Pill(app.t(if (ask.canAsk) "android.live.allow" else "android.live.openSettings"), onClick = ask.run)
            }
        }
    }
}

/**
 * On an opened order on its way, while the phone keeps NetLet's
 * notifications out: a card offering to follow it on the lock screen, with
 * the system's own question behind Turn on (or the phone's settings once it
 * stops asking). "Not now" is remembered and the card is not offered again;
 * the switch in Preferences still is. Never where the shopper turned the
 * switch off, nor in the recorded demo.
 */
@Composable
fun LiveOrderAsk(detail: OrderDetail) {
    val app = LocalApp.current
    val live = app.liveOrders ?: return
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("netlet", Context.MODE_PRIVATE) }
    var declined by remember { mutableStateOf(prefs.getBoolean(DECLINED_KEY, false)) }
    val (allows, readAgain) = rememberAllows(live)
    val ask = rememberNotificationAsk { readAgain(); app.refreshLive() }
    val onTheWay = detail.lines.any { it.fulfilment == "shipped" }
    if (!onTheWay || declined || !live.switchedOn || allows) return
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.surface)
            .border(1.dp, Brand.line, RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Brand.wash), contentAlignment = Alignment.Center) {
                LockScreenMark()
            }
            Text(app.t("android.live.askTitle"), style = inter(15.sp, 700, Brand.navy), modifier = Modifier.weight(1f).semantics { heading() })
        }
        Text(app.t("android.live.askBody"), style = inter(13.sp, 400, Brand.body))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Pill(app.t(if (ask.canAsk) "android.live.allow" else "android.live.openSettings"), filled = true, onClick = ask.run)
            Pill(app.t("android.live.notNow")) {
                prefs.edit().putBoolean(DECLINED_KEY, true).apply()
                declined = true
            }
        }
    }
}

@Composable
private fun Pill(text: String, filled: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(50))
            .background(if (filled) Brand.navyFill else Brand.surface)
            .border(1.dp, if (filled) Brand.navyFill else Brand.line, RoundedCornerShape(50))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = inter(14.sp, 600, if (filled) androidx.compose.ui.graphics.Color.White else Brand.navy), maxLines = 1)
    }
}

/** A phone with a notification on its lock screen, drawn in navy. */
@Composable
private fun LockScreenMark() {
    val ink = Brand.navy
    Canvas(Modifier.size(22.dp)) {
        val w = size.width
        val stroke = Stroke(width = w * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val body = Path().apply {
            addRoundRect(androidx.compose.ui.geometry.RoundRect(w * 0.22f, w * 0.06f, w * 0.78f, w * 0.94f, w * 0.12f, w * 0.12f))
        }
        drawPath(body, ink, style = stroke)
        drawRoundRect(ink, topLeft = Offset(w * 0.32f, w * 0.3f), size = androidx.compose.ui.geometry.Size(w * 0.36f, w * 0.14f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.05f))
        drawLine(ink, Offset(w * 0.42f, w * 0.82f), Offset(w * 0.58f, w * 0.82f), strokeWidth = w * 0.08f, cap = StrokeCap.Round)
    }
}
