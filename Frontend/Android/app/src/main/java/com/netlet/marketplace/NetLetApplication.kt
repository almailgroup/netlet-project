package com.netlet.marketplace

import android.app.Application
import android.content.Context
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.core.AdminDeviceSecret
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Phrasebook
import com.netlet.marketplace.core.Reference
import com.netlet.marketplace.net.DemoTransport
import com.netlet.marketplace.net.OkHttpTransport
import com.netlet.marketplace.net.TrpcClient
import com.netlet.marketplace.widget.DealsWidget
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Holds the app's one model: the network, or the recordings for a demo build.
 *
 * It is made the first time the screen asks for it (`MainActivity` does, as it is created), never in
 * `onCreate`: the model starts reading from netlet.net as it is made, and under Robolectric every test
 * starts the application afresh, so a model made there opened live connections in every test, which
 * OkHttp keeps for five minutes with the model behind them. The tests make demo models of their own.
 */
class NetLetApplication : Application() {
    private val made = lazy {
        makeModel(this, demo = BuildConfig.DEBUG && BuildConfig.DEMO).also { model ->
            if (!model.demo) {
                /* The order widget shows what the app leaves it; the deals widget reads the catalogue itself. */
                model.widgetFeed = com.netlet.marketplace.app.WidgetFeed(
                    model, getSharedPreferences("netlet", Context.MODE_PRIVATE),
                    redraw = { languageMoved -> refreshWidgets(this, deals = languageMoved) },
                )
                /* The widgets read the app's language, so a new one draws them again. */
                /* Orders on their way on the lock screen, kept in the app's own preferences with its switch. */
                val prefs = getSharedPreferences("netlet", Context.MODE_PRIVATE)
                model.liveOrders = com.netlet.marketplace.app.LiveOrders(model, prefs, com.netlet.marketplace.app.SystemOrderNotifier(this, prefs))
                model.languageChosen = { refreshWidgets(this, deals = true); model.refreshWidgets(force = true); model.refreshLive() }
            }
        }
    }

    val model: AppModel by made

    /** Whether the model has been made yet. */
    internal val modelMade: Boolean get() = made.isInitialized()

    companion object {
        private val widgets = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        /** Draws the home screen widgets again, as their own update would — the deals one only when asked; a failure leaves them as they were. */
        fun refreshWidgets(context: Context, deals: Boolean = true) {
            val app = context.applicationContext
            widgets.launch {
                runCatching { com.netlet.marketplace.widget.OrderWidget().updateAll(app) }
                if (deals) runCatching { DealsWidget().updateAll(app) }
            }
        }

        fun makeModel(
            context: Context,
            demo: Boolean,
            variant: String? = null,
            /** The phone's fingerprint and face keys: the Keystore's, but none in a demo; a test hands its own. */
            biometricKeys: com.netlet.marketplace.core.BiometricKeys? = null,
        ): AppModel {
            val assets = context.assets
            val book = Phrasebook.read(
                assets.open("dictionary.json").bufferedReader().use { it.readText() },
                assets.open("plurals.json").bufferedReader().use { it.readText() },
            )
            val transport = if (demo) DemoTransport(assets, variant) else OkHttpTransport(context)
            /* The install's device secret: never in a demo, which answers from recordings. */
            val device = if (demo) null else AdminDeviceSecret(context.getSharedPreferences(AdminDeviceSecret.PREFS, Context.MODE_PRIVATE))
            val client = TrpcClient(BuildConfig.API_BASE_URL, transport, device = { device?.header() })
            val prefs = context.getSharedPreferences(if (demo) "netlet.demo" else "netlet", Context.MODE_PRIVATE)
            val keys = biometricKeys ?: if (demo) com.netlet.marketplace.core.NoBiometrics else com.netlet.marketplace.core.KeystoreBiometricKeys(context)
            return AppModel(client, Reference.read(assets), book, prefs, Language.preferred(Locale.getDefault().toLanguageTag()), demo, device, keys).also { model ->
                model.showsAnswersAtOnce = {
                    android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f ||
                        (context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? android.view.accessibility.AccessibilityManager)?.isTouchExplorationEnabled == true
                }
            }
        }
    }
}
