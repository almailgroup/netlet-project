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
            /* The widgets read the app's language, so a new one draws them again. */
            if (!model.demo) model.languageChosen = { refreshWidgets(this) }
        }
    }

    val model: AppModel by made

    /** Whether the model has been made yet. */
    internal val modelMade: Boolean get() = made.isInitialized()

    companion object {
        private val widgets = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        /** Draws every home screen widget again, as their own update would; a failure leaves them as they were. */
        fun refreshWidgets(context: Context) {
            val app = context.applicationContext
            widgets.launch { runCatching { DealsWidget().updateAll(app) } }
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
            return AppModel(client, Reference.read(assets), book, prefs, Language.preferred(Locale.getDefault().toLanguageTag()), demo, device, keys)
        }
    }
}
