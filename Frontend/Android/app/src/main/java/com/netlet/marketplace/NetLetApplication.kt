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
import java.util.Locale

/** Makes the app's one model as the process starts: the network, or the recordings for a demo build. */
class NetLetApplication : Application() {
    lateinit var model: AppModel
        private set

    override fun onCreate() {
        super.onCreate()
        model = makeModel(this, demo = BuildConfig.DEBUG && BuildConfig.DEMO)
    }

    companion object {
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
