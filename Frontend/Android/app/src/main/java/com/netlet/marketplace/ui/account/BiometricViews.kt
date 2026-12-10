package com.netlet.marketplace.ui.account

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.core.BiometricState
import com.netlet.marketplace.net.AccountApi
import com.netlet.marketplace.ui.components.FingerprintGlyph
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.portal.AskFirst
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/** The fingerprint on a pale circle, the iPhone's Face ID mark on Android. */
@Composable
internal fun FingerprintMark(size: Int = 44) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(Brand.tint), contentAlignment = Alignment.Center) {
        FingerprintGlyph((size * 0.5f).dp, Brand.navy)
    }
}

/**
 * "Sign in faster with your fingerprint or face?", asked once an account
 * has signed in on this phone some other way, only where the phone has one
 * set up and NetLet can keep a key (`ready`). "Not now" is remembered for the
 * address, so it is asked once (the iPhone's `FaceIDOfferSheet`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BiometricOfferSheet(email: String) {
    val app = LocalApp.current
    val asker = rememberBiometricAsker()
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = { if (!working) app.biometricOffer = null }, sheetState = sheet, containerColor = Brand.surface) {
        Column(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            FingerprintMark(72)
            Text(app.t("android.biometric.offerTitle"), style = inter(21.sp, 800, Brand.navy), textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
            Text(app.t("android.biometric.offerBody"), style = inter(15.sp, 400, Brand.muted), textAlign = TextAlign.Center)
            NavyButton(app.t("android.biometric.offerYes"), Modifier.fillMaxWidth(), enabled = !working) {
                working = true
                scope.launch {
                    val on = app.turnOnBiometric(email, asker)
                    working = false
                    if (on) app.biometricOffer = null
                }
            }
            OutlineButton(app.t("ios.biometric.offerNo"), Modifier.fillMaxWidth(), enabled = !working) {
                app.biometrics.decline(email)
                app.biometricOffer = null
            }
        }
    }
}

/**
 * Fingerprint or face on "Your profile": on or off for this phone, "Set up
 * again" for one added since (in the phone's Settings, which an app cannot
 * do), and the other phones the account has it on, each with Remove. Drawn
 * only where the server can keep a key (`ready`, after migration 0078) and the
 * phone has a strong fingerprint or face; a phone with nothing enrolled is
 * told to add one in Settings first (the iPhone's `FaceIDCard`).
 */
@Composable
fun BiometricCard(email: String) {
    val app = LocalApp.current
    val asker = rememberBiometricAsker()
    val scope = rememberCoroutineScope()
    var keys by remember { mutableStateOf<AccountApi.BiometricKeyList?>(null) }
    var working by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<AccountApi.BiometricKey?>(null) }
    /** Moves on with every change on this phone, so whether it is on is read again. */
    var revision by remember { mutableIntStateOf(0) }
    suspend fun load() {
        keys = try { app.client.call(AccountApi.biometricKeys) } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            keys
        }
    }
    LaunchedEffect(email) { load() }
    val lockAsker = rememberLockAsker()
    val lockOffered = app.lock.enabled || lockAsker.canAsk()
    val list = keys ?: return
    val state = app.biometrics.state
    if (!list.ready || state == BiometricState.NONE) {
        // Signing in with a fingerprint is not offered here (the server is not ready, or the phone has none), but opening NetLet with the phone's own lock still is.
        if (lockOffered) Column(Card) { AppLockRow() }
        return
    }
    val enrolled = state == BiometricState.READY
    val on = revision >= 0 && app.biometrics.isOn(email)
    val thisPhone = app.biometrics.storedId(email)
    val others = list.keys.filter { it.keyId != thisPhone }

    fun deviceName(key: AccountApi.BiometricKey) = key.deviceName?.let { "⁨$it⁩" } ?: app.t("android.biometric.thisPhone")

    Column(Card, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FingerprintMark()
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(app.t("android.biometric.name"), style = inter(17.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
                Text(
                    app.t(if (!enrolled) "android.biometric.notEnrolled" else if (on) "android.biometric.cardOn" else "android.biometric.cardOff"),
                    style = inter(14.sp, 400, Brand.muted),
                )
            }
        }
        if (enrolled) {
            if (on) {
                OutlineButton(app.t("ios.biometric.setUpAgain"), Modifier.fillMaxWidth(), enabled = !working) {
                    working = true
                    scope.launch {
                        app.turnOnBiometric(email, asker)
                        revision++
                        load()
                        working = false
                    }
                }
                Text(app.t("android.biometric.setUpAgainNote"), style = inter(13.sp, 400, Brand.muted))
                Text(
                    app.t("ios.biometric.turnOff"),
                    style = inter(14.sp, 700, Brand.danger),
                    modifier = Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = !working, role = Role.Button) {
                            working = true
                            scope.launch {
                                try {
                                    thisPhone?.let { app.client.call(AccountApi.biometricRemove, AccountApi.BiometricKeyInput(it)) }
                                    app.biometrics.forget(email)
                                    app.toast(app.t("android.biometric.turnedOff"))
                                } catch (failure: Throwable) {
                                    if (failure is kotlinx.coroutines.CancellationException) throw failure
                                    app.toast(app.t(com.netlet.marketplace.app.AppModel.biometricSayKey(failure.asApiError().sayKey)))
                                }
                                revision++
                                load()
                                working = false
                            }
                        }
                        .padding(vertical = 12.dp, horizontal = 2.dp),
                )
            } else {
                NavyButton(app.t("ios.biometric.turnOn"), Modifier.fillMaxWidth(), enabled = !working) {
                    working = true
                    scope.launch {
                        app.turnOnBiometric(email, asker)
                        revision++
                        load()
                        working = false
                    }
                }
            }
        }
        if (others.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(app.t("android.biometric.otherDevices"), style = inter(14.sp, 700, Brand.ink))
                for (key in others) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(deviceName(key), style = inter(15.sp, 600, Brand.ink), maxLines = 1)
                            Text(
                                key.lastUsedAt?.let { app.t("ios.biometric.lastUsed", "date" to shopDate(it, app.language)) } ?: app.t("ios.biometric.neverUsed"),
                                style = inter(13.sp, 400, Brand.muted),
                            )
                        }
                        Text(
                            app.t("ios.biometric.remove"),
                            style = inter(14.sp, 700, Brand.danger),
                            modifier = Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp))
                                .clickable(role = Role.Button, onClickLabel = app.t("android.biometric.removeName", "device" to deviceName(key))) { removing = key }
                                .padding(vertical = 12.dp, horizontal = 6.dp),
                        )
                    }
                }
            }
        }
        if (lockOffered) {
            HorizontalDivider(color = Brand.cardLine)
            AppLockRow()
        }
    }
    removing?.let { key ->
        AskFirst(
            title = app.t("android.biometric.removeName", "device" to deviceName(key)),
            body = null,
            confirm = app.t("ios.biometric.remove"),
            danger = true,
            onDismiss = { removing = null },
        ) {
            removing = null
            scope.launch {
                try {
                    app.client.call(AccountApi.biometricRemove, AccountApi.BiometricKeyInput(key.keyId))
                } catch (failure: Throwable) {
                    if (failure is kotlinx.coroutines.CancellationException) throw failure
                    app.toast(app.t(failure.asApiError().sayKey))
                }
                load()
            }
        }
    }
}
