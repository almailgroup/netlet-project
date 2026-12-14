package com.netlet.marketplace.ui.account

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.SingletonImageLoader
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * NetLet's own taps, on or off for the whole app — the iPhone's `Haptics`
 * switch, kept on this phone under its key. Handed to every screen as
 * `LocalHapticFeedback` (`NetLetApp`), so each tap asks the switch as it is
 * played and none has to remember to; what the phone itself buzzes for — the
 * keyboard, a system switch — is the phone's own setting.
 */
class SwitchedHaptics(private val inner: HapticFeedback, private val on: () -> Boolean) : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
        if (on()) inner.performHapticFeedback(hapticFeedbackType)
    }
}

/**
 * What NetLet keeps in this phone's cache, and Clear cache — the iPhone's
 * `StorageModel`: the pictures (Coil's memory and disk copies), the map's
 * tiles, the catalogues kept for the next look and files handed to the share
 * sheet, all of it in the app's cache folder. Never the session, the bag,
 * the language, the hearts or the browsing history, which are the shopper's
 * and live elsewhere with their own controls.
 */
class DeviceStorage(private val context: Context) {
    /** The bytes in the cache folder, every file counted once. */
    suspend fun used(): Long = withContext(Dispatchers.IO) {
        context.cacheDir.walkBottomUp().filter { it.isFile }.sumOf { it.length() }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        val loader = SingletonImageLoader.get(context)
        loader.memoryCache?.clear()
        // Coil's own folder is emptied by Coil, which keeps a journal of what is in it.
        val pictures = loader.diskCache?.let { cache -> cache.clear(); File(cache.directory.toString()).absoluteFile }
        context.cacheDir.listFiles()?.forEach { child ->
            if (pictures == null || child.absoluteFile != pictures) child.deleteRecursively()
        }
    }
}

/**
 * The "On this device" settings that are the phone's alone, the iPhone's
 * `HapticsCard` and `StorageCard`: haptic feedback on or off (a press turned
 * back on taps once, so the shopper feels what they turned on), and how much
 * NetLet keeps in the phone's cache with Clear cache. The size is the phone's
 * own way of writing it.
 */
@Composable
fun DeviceSettingsCard(modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val storage = remember(context) { DeviceStorage(context.applicationContext) }
    var used by remember { mutableStateOf<Long?>(null) }
    var clearing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { used = runCatching { storage.used() }.getOrNull() }
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brand.surface).border(1.dp, Brand.cardLine, RoundedCornerShape(18.dp))
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        AppearanceRow()
        Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
        val title = app.t("haptics.title")
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp)
                .clickable { app.setHaptics(!app.hapticsOn); if (app.hapticsOn) haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
                .semantics {
                    role = Role.Switch
                    toggleableState = if (app.hapticsOn) ToggleableState.On else ToggleableState.Off
                }
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = inter(15.sp, 600, Brand.ink))
                Text(app.t("haptics.switch"), style = inter(13.sp, 400, Brand.body))
            }
            Spacer(Modifier.width(12.dp))
            Switch(checked = app.hapticsOn, onCheckedChange = null, colors = SwitchDefaults.colors(checkedTrackColor = Brand.control))
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
        // Orders on their way on the lock screen (the iPhone's `LiveTrackingCard`), where the app follows them.
        if (app.liveOrders != null) {
            LiveOrdersRow()
            Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(app.t("storage.title"), style = inter(15.sp, 600, Brand.ink))
                used?.let { bytes ->
                    // The size is the phone's own Latin "3.4 MB", isolated so an Arabic sentence keeps its order.
                    Text(app.t("storage.used", "size" to "\u2066" + android.text.format.Formatter.formatShortFileSize(context, bytes) + "\u2069"), style = inter(13.sp, 400, Brand.body))
                }
            }
            Spacer(Modifier.width(12.dp))
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(Brand.surface).border(1.dp, Brand.line, RoundedCornerShape(50))
                    .clickable(enabled = !clearing) {
                        clearing = true
                        scope.launch {
                            runCatching { storage.clear() }
                            used = runCatching { storage.used() }.getOrNull()
                            clearing = false
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            app.toast(app.t("storage.cleared"))
                        }
                    }
                    .semantics { if (clearing) stateDescription = app.t("storage.clearing") }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
            ) {
                Text(app.t(if (clearing) "storage.clearing" else "storage.clear"), style = inter(13.sp, 600, Brand.navy), maxLines = 1)
            }
        }
    }
}

/**
 * Light, Dark or the phone's own setting — the iPhone's `AppearanceCard`, kept
 * on the phone (`netlet.appearance`). Three choices in a row, one chosen,
 * and the app redrawn in it at once.
 */
@Composable
private fun AppearanceRow() {
    val app = LocalApp.current
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(app.t("ios.appearance.title"), style = inter(15.sp, 600, Brand.ink), modifier = Modifier.semantics { heading() })
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Brand.well).padding(4.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (choice in com.netlet.marketplace.ui.theme.Appearance.entries) {
                val on = app.appearance == choice
                Box(
                    Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(50))
                        .background(if (on) Brand.navyFill else Color.Transparent)
                        .selectable(selected = on, role = Role.RadioButton) { app.chooseAppearance(choice) }
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(app.t(choice.titleKey), style = inter(13.sp, 600, if (on) Color.White else Brand.navy), maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
    }
}
