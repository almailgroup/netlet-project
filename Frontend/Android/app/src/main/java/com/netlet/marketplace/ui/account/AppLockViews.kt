package com.netlet.marketplace.ui.account

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.core.AppLockAnswer
import com.netlet.marketplace.core.AppLockAsker
import com.netlet.marketplace.core.AppLockDelay
import com.netlet.marketplace.ui.components.assetBitmap
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** The phone's own prompt for the lock; a screen test hands over a stand-in. */
val LocalLockAsker = staticCompositionLocalOf<AppLockAsker?> { null }

@Composable
fun rememberLockAsker(): AppLockAsker {
    LocalLockAsker.current?.let { return it }
    val context = LocalContext.current
    return remember(context) { DeviceOwnerAsker(context) }
}

/**
 * A fingerprint or a face, and the phone's PIN, pattern or password when
 * neither will do — the iPhone's `.deviceOwnerAuthentication`. Weak biometrics
 * are enough here, nothing being signed; AndroidX refuses strong ones beside
 * the screen lock on Android 9 and 10.
 */
private class DeviceOwnerAsker(private val context: Context) : AppLockAsker {
    private val allowed = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL

    override fun canAsk(): Boolean = BiometricManager.from(context).canAuthenticate(allowed) == BiometricManager.BIOMETRIC_SUCCESS

    override suspend fun ask(reason: String): AppLockAnswer {
        val activity = context.owner() ?: return AppLockAnswer.UNAVAILABLE
        return suspendCancellableCoroutine { continuation ->
            val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    if (continuation.isActive) continuation.resume(AppLockAnswer.PASSED)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (!continuation.isActive) return
                    // Anything but a close is a retry while the phone can still ask, and the lock's end only when it cannot.
                    continuation.resume(if (canAsk()) AppLockAnswer.CANCELLED else AppLockAnswer.UNAVAILABLE)
                }
            })
            prompt.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(reason).setAllowedAuthenticators(allowed).build())
            continuation.invokeOnCancellation { prompt.cancelAuthentication() }
        }
    }

    private fun Context.owner(): FragmentActivity? = activity() as? FragmentActivity
}

/** The activity behind a context: a dialog's is a wrapper round it. */
private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

/**
 * While the lock is on, the recent apps show no picture of NetLet (Android 13
 * and up), so the account is not seen there either — the iPhone's lock screen
 * drawn as NetLet leaves for the app switcher.
 */
@Composable
fun HideFromRecents(hide: Boolean) {
    val context = LocalContext.current
    LaunchedEffect(hide) {
        if (Build.VERSION.SDK_INT >= 33) context.activity()?.setRecentsScreenshotEnabled(!hide)
    }
}

/**
 * The lock screen: the launch's white, the logo, "NetLet is locked" and
 * Unlock — always light, like the opening it follows. A window of its own over everything — the sheets and dialogs the
 * app has open included — and Back puts NetLet away rather than past it. It
 * asks once by itself as it comes to the front; after a closed prompt only
 * the button asks.
 */
@Composable
fun AppLockScreen() {
    val app = LocalApp.current
    val lock = app.lock
    val asker = rememberLockAsker()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val reason = app.t("ios.appLock.reason")
    LaunchedEffect(lock.arrivals) { lock.arrived(asker, reason) }
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        BackHandler { context.activity()?.moveTaskToBack(true) }
        Box(Modifier.fillMaxSize().background(Color.White).padding(24.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                assetBitmap(app.reference.assets.logo)?.let { Image(it, null, Modifier.width(180.dp)) }
                Spacer(Modifier.height(8.dp))
                Text(app.t("ios.appLock.locked"), style = inter(24.sp, 800, Brand.deepNavy), textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
                Text(app.t("android.appLock.lockedBody"), style = inter(15.sp, 400, Brand.deepNavy.copy(alpha = 0.78f)), textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(50)).background(if (lock.asking) Brand.deepNavy.copy(alpha = 0.6f) else Brand.deepNavy)
                        .selectable(selected = false, enabled = !lock.asking, role = Role.Button) { scope.launch { lock.unlock(asker, reason) } }
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        com.netlet.marketplace.ui.components.FingerprintGlyph(20.dp, Color.White)
                        Text(app.t("ios.appLock.unlockPlain"), style = inter(16.sp, 700, Color.White))
                    }
                }
            }
        }
    }
}

/**
 * "Open NetLet with your fingerprint or face", under a line on the
 * fingerprint card: a switch that turns on only once the phone has answered
 * yes, and while it is on, how soon to ask again on coming back.
 */
@Composable
fun AppLockRow() {
    val app = LocalApp.current
    val lock = app.lock
    val asker = rememberLockAsker()
    val scope = rememberCoroutineScope()
    /** Drawn on while the phone is asked, so it does not snap back under the thumb before the answer. */
    var turningOn by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(app.t("android.appLock.title"), style = inter(15.sp, 700, Brand.ink))
                Text(app.t("android.appLock.note"), style = inter(13.sp, 400, Brand.muted))
            }
            Switch(
                checked = lock.enabled || turningOn,
                enabled = !turningOn,
                onCheckedChange = { on ->
                    if (on) {
                        turningOn = true
                        scope.launch {
                            val done = lock.turnOn(asker, app.t("android.appLock.turnOnReason"))
                            turningOn = false
                            if (done) app.toast(app.t("android.appLock.turnedOn"))
                        }
                    } else {
                        lock.turnOff()
                        app.toast(app.t("android.appLock.turnedOff"))
                    }
                },
                colors = SwitchDefaults.colors(checkedTrackColor = Brand.control),
                modifier = Modifier.semantics { contentDescription = app.t("android.appLock.title") },
            )
        }
        if (lock.enabled) {
            Text(app.t("ios.appLock.askAgain"), style = inter(13.sp, 600, Brand.ink), modifier = Modifier.semantics { heading() })
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Brand.tint).padding(3.dp).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (option in AppLockDelay.entries) {
                    val on = lock.delay == option
                    Box(
                        Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(50)).background(if (on) Brand.navyFill else Color.Transparent)
                            .selectable(selected = on, role = Role.RadioButton) { lock.choose(option) }
                            .padding(horizontal = 4.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(app.t(option.titleKey), style = inter(12.sp, 600, if (on) Color.White else Brand.navy), textAlign = TextAlign.Center, maxLines = 2)
                    }
                }
            }
        }
    }
}
