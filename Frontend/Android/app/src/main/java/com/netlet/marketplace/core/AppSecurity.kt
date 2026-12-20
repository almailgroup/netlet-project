package com.netlet.marketplace.core

import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.os.PersistableBundle
import android.view.WindowManager
import java.net.URI

/**
 * What the captcha box may load and what it may hand the app — the iPhone's
 * `CaptchaRules`, on the same cases (`AppSecurityTest`, the iPhone's `AppSecurityTests`).
 */
object CaptchaRules {
    /** Google's hosts the widget's frames come from. */
    val googleHosts = listOf("google.com", "gstatic.com", "recaptcha.net")

    /**
     * The page itself (its own address, or the blank document a web view
     * starts on) in the top frame; in a frame inside it, https on one of
     * Google's hosts or a blank document. Nothing else ever loads.
     */
    fun allows(url: String?, mainFrame: Boolean, origin: String): Boolean {
        if (url == null) return false
        if (url == "about:blank" || url == "about:srcdoc") return true
        val asked = runCatching { URI(url) }.getOrNull() ?: return false
        val scheme = asked.scheme?.lowercase() ?: return false
        val host = asked.host?.lowercase()?.takeIf(String::isNotEmpty) ?: return false
        if (mainFrame) {
            val own = runCatching { URI(origin) }.getOrNull() ?: return false
            val path = asked.rawPath.orEmpty()
            return scheme == own.scheme?.lowercase() && host == own.host?.lowercase() &&
                (path.isEmpty() || path == "/" || path == own.rawPath.orEmpty())
        }
        return scheme == "https" && googleHosts.any { host == it || host.endsWith(".$it") }
    }

    /** A token as reCAPTCHA writes one, or null: letters, digits, `-`, `_` and `.`, no longer than the server takes (4,000). */
    fun token(text: String?): String? {
        if (text.isNullOrEmpty() || text.length > 4000) return null
        return text.takeIf { value -> value.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' || it == '_' || it == '.' } }
    }
}

/** The activity a context belongs to, through any wrapper round it. */
tailrec fun Context.hostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.hostActivity()
    else -> null
}

/**
 * Copying a secret — a driver's password as it is handed over. The clip is
 * marked sensitive, so from Android 13 the phone's paste preview shows dots
 * rather than the password and a keyboard does not keep it in its history.
 */
fun copySecret(context: Context, label: String, text: String) {
    val clip = ClipData.newPlainText(label, text)
    clip.description.extras = PersistableBundle().apply {
        putBoolean(if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE", true)
    }
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
}

/** Whether a window is kept out of screenshots, screen recordings and the recent apps. */
fun Activity.isSecure(): Boolean = window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0
