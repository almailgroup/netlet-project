package com.netlet.marketplace.app

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.core.Phrasebook
import com.netlet.marketplace.core.Reference
import com.netlet.marketplace.net.TrpcClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Everything the screens share, made once: the client, the shop's words and
 * reference data, the language, the bag and the home page's shelves. The
 * iPhone app's `AppModel`; screens read it through `LocalApp`.
 */
class AppModel(
    val client: TrpcClient,
    val reference: Reference,
    private val book: Phrasebook,
    private val prefs: SharedPreferences,
    deviceLanguage: Language,
    /** Answering from recordings: nothing is remembered between launches. */
    val demo: Boolean = false,
) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    var language by mutableStateOf(Language.from(prefs.getString(LANGUAGE_KEY, null)) ?: deviceLanguage)
        private set

    val cart = CartModel(client, prefs, scope)
    val home = HomeModel(client)
    val saved = SavedModel(client, prefs)
    /** What this phone opened lately: Previously viewed and the browsing history. */
    val viewed = ViewedModel(prefs)
    val reminders = RemindersModel(client)
    val session = SessionModel(client, cart, saved, reminders) { settleReminder() }
    val kuwait: com.netlet.marketplace.model.Kuwait = reference.kuwait
    /** The password floor, the server's own rule. */
    val passwords = com.netlet.marketplace.core.PasswordRules(reference.rules.minPasswordLength, reference.rules.commonPasswords)

    /** A word in the shop's language, its `{placeholders}` filled. */
    fun t(key: String, vararg params: Pair<String, Any>): String =
        book.text(key, language, params.associate { (name, value) -> name to value.toString() })

    /** A word whose params arrived as a map: a notice's. */
    fun said(key: String, params: Map<String, String>): String = book.text(key, language, params)

    fun money(value: Money): String = value.formatted(language)

    /** The toast at the top of the screen, under the header (the website's rule): one at a time, gone after a moment. */
    var toastText by mutableStateOf<String?>(null)
        private set
    private var toastJob: kotlinx.coroutines.Job? = null

    fun toast(text: String) {
        toastJob?.cancel()
        toastText = text
        toastJob = scope.launch {
            kotlinx.coroutines.delay(TOAST_MS)
            toastText = null
        }
    }

    /** A guest's Notify me, set once they have signed in, and said. */
    private suspend fun settleReminder() {
        val pending = reminders.afterSignIn ?: return
        reminders.afterSignIn = null
        setReminder(pending.productId, pending.title, on = true)
    }

    /** Sets or clears a reminder and says how it will arrive; a refusal is said too. */
    suspend fun setReminder(productId: String, title: String, on: Boolean) {
        reminders.load()
        try {
            reminders.set(productId, on)
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            toast(t("follow.failed"))
            return
        }
        val key = if (!on) "remind.off" else if (reminders.byEmail) "remind.setEmail" else "remind.setInbox"
        toast(t(key, "name" to "\u2068$title\u2069"))
    }

    fun choose(next: Language) {
        if (next == language) return
        language = next
        prefs.edit().putString(LANGUAGE_KEY, next.code).apply()
    }

    companion object {
        const val LANGUAGE_KEY = "netlet.language"
        const val TOAST_MS = 3200L
    }
}

val LocalApp = staticCompositionLocalOf<AppModel> { error("No AppModel") }
