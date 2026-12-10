package com.netlet.marketplace.ui.account

import android.content.Context
import android.content.ContextWrapper
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.netlet.marketplace.core.BiometricAsker
import com.netlet.marketplace.core.BiometricFailure
import kotlinx.coroutines.suspendCancellableCoroutine
import java.security.Signature
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** The phone's own prompt; a screen test hands over a stand-in, the prompt needing a real activity. */
val LocalBiometricAsker = staticCompositionLocalOf<BiometricAsker?> { null }

@Composable
fun rememberBiometricAsker(): BiometricAsker {
    LocalBiometricAsker.current?.let { return it }
    val context = LocalContext.current
    return remember(context) {
        BiometricAsker { title, cancel, signature ->
            val activity = context.fragmentActivity() ?: throw BiometricFailure.Unavailable
            PromptAsker(activity).ask(title, cancel, signature)
        }
    }
}

private tailrec fun Context.fragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.fragmentActivity()
    else -> null
}

/**
 * AndroidX's `BiometricPrompt`, strong biometrics only: a fingerprint, or a
 * face where the phone's face unlock is strong enough to unlock a key. A
 * finger not recognised keeps the prompt up; closing it is `Cancelled`, too
 * many tries `Failed` (the phone says why itself).
 */
private class PromptAsker(private val activity: FragmentActivity) : BiometricAsker {
    override suspend fun ask(title: String, cancel: String, signature: Signature?): Signature? = suspendCancellableCoroutine { continuation ->
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                if (continuation.isActive) continuation.resume(result.cryptoObject?.signature)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (!continuation.isActive) return
                continuation.resumeWithException(
                    when (errorCode) {
                        BiometricPrompt.ERROR_USER_CANCELED, BiometricPrompt.ERROR_NEGATIVE_BUTTON, BiometricPrompt.ERROR_CANCELED -> BiometricFailure.Cancelled
                        BiometricPrompt.ERROR_LOCKOUT, BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> BiometricFailure.Failed
                        else -> BiometricFailure.Unavailable
                    },
                )
            }
        })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setNegativeButtonText(cancel)
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build()
        if (signature != null) prompt.authenticate(info, BiometricPrompt.CryptoObject(signature)) else prompt.authenticate(info)
        continuation.invokeOnCancellation { prompt.cancelAuthentication() }
    }
}
