package com.netlet.marketplace.ui

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.netlet.marketplace.NetLetApplication
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.CartModel
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.ui.theme.Appearance
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.netletColors
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.max
import kotlin.math.min

/**
 * Dark mode, the iPhone's: Light, Dark or the phone's own, chosen in
 * Preferences (`netlet.appearance`) and starting Light. Every word on its
 * ground keeps its contrast in both, Material's own parts take NetLet's
 * colours, and the main screens are drawn dark in both languages for the
 * pictures that decide when "Same as the phone" becomes the default.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class DarkModeTest {
    @get:Rule val compose = createComposeRule(effectContext = kotlinx.coroutines.test.StandardTestDispatcher())

    /** `Brand.dark` is one switch for the whole process; every test leaves it light. */
    @After fun light() { Brand.dark = false }

    private fun contrast(a: Color, b: Color): Double {
        val x = a.luminance() + 0.05
        val y = b.luminance() + 0.05
        return max(x, y) / min(x, y)
    }

    /** The pairs words are drawn in, each held to 4.5:1 in both schemes. */
    private fun wordsOnGrounds(): List<Triple<String, Color, Color>> = listOf(
        Triple("ink on surface", Brand.ink, Brand.surface),
        Triple("ink on ground", Brand.ink, Brand.ground),
        Triple("body on surface", Brand.body, Brand.surface),
        Triple("muted on surface", Brand.muted, Brand.surface),
        Triple("muted on ground", Brand.muted, Brand.ground),
        Triple("navy on surface", Brand.navy, Brand.surface),
        Triple("navy on ground", Brand.navy, Brand.ground),
        Triple("navy on tint", Brand.navy, Brand.tint),
        Triple("navy on well", Brand.navy, Brand.well),
        Triple("white on navy fill", Color.White, Brand.navyFill),
        Triple("white on control", Color.White, Brand.control),
        Triple("deep navy on orange", Brand.deepNavy, Brand.orange),
        Triple("photo ink on photo frame", Brand.photoInk, Brand.photoFrame),
        Triple("deep navy on photo frame", Brand.deepNavy, Brand.photoFrame),
        Triple("danger on surface", Brand.danger, Brand.surface),
        Triple("danger on danger wash", Brand.danger, Brand.dangerWash),
        Triple("success on surface", Brand.success, Brand.surface),
        Triple("success on its fill", Brand.success, Brand.successFill),
        Triple("accent ink on surface", Brand.accentInk, Brand.surface),
        Triple("accent ink on accent wash", Brand.accentInk, Brand.accentWash),
        Triple("warning ink on warning wash", Brand.warningInk, Brand.warningWash),
        Triple("grocery ink on surface", Brand.groceryInk, Brand.surface),
        Triple("renewed on renewed fill", Brand.renewed, Brand.renewedFill),
        Triple("test ink on test wash", Brand.testInk, Brand.testWash),
        Triple("from-pin ink on from-pin", Brand.fromPinInk, Brand.fromPin),
    )

    @Test fun everyWordKeepsItsContrastInBothSchemes() {
        for (dark in listOf(false, true)) {
            Brand.dark = dark
            for ((name, words, ground) in wordsOnGrounds()) {
                val ratio = contrast(words, ground)
                assertTrue("$name is ${"%.2f".format(ratio)}:1 ${if (dark) "dark" else "light"}", ratio >= 4.5)
            }
        }
    }

    @Test fun navyWordsAreWhiteInTheDarkAndNavyInTheLight() {
        Brand.dark = false
        assertEquals(Color(0xFF0A285A), Brand.navy)
        assertEquals(Brand.navy, Brand.navyFill)
        Brand.dark = true
        assertEquals(Color.White, Brand.navy)
        assertTrue("a fill under white words stays a blue in the dark", Brand.navyFill.toArgb() != Color.White.toArgb() && contrast(Color.White, Brand.navyFill) >= 4.5)
        assertEquals("words on the orange never change", Color(0xFF0A285A), Brand.deepNavy)
        assertEquals("a photo's frame stays white", Color.White, Brand.photoFrame)
    }

    @Test fun materialsPartsTakeNetLetsColoursInBoth() {
        Brand.dark = false
        val light = netletColors(dark = false)
        assertEquals(Brand.surface, light.surface)
        assertEquals(Brand.control, light.primary)
        Brand.dark = true
        val dark = netletColors(dark = true)
        assertEquals(Brand.surface, dark.surface)
        assertEquals(Brand.surface, dark.surfaceContainerHigh)
        assertEquals(Brand.ink, dark.onSurface)
        assertTrue("a sheet is dark in the dark", dark.surfaceContainerLow.luminance() < 0.1f)
        assertTrue("its words are light", dark.onSurface.luminance() > 0.7f)
    }

    @Test fun theChoiceIsKeptAndStartsLight() {
        assertEquals(Appearance.LIGHT, Appearance.from(null))
        assertEquals(Appearance.LIGHT, Appearance.from("nonsense"))
        assertEquals(Appearance.DARK, Appearance.from("dark"))
        assertFalse(Appearance.SYSTEM.isDark(phoneIsDark = false))
        assertTrue(Appearance.SYSTEM.isDark(phoneIsDark = true))
        assertFalse("Light holds on a dark phone", Appearance.LIGHT.isDark(phoneIsDark = true))
        val app = model(Language.EN, appearance = null)
        assertEquals(Appearance.LIGHT, app.appearance)
        assertFalse(Brand.dark)
        app.chooseAppearance(Appearance.DARK)
        assertTrue(Brand.dark)
        val prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("netlet.demo", Context.MODE_PRIVATE)
        assertEquals("dark", prefs.getString(Appearance.KEY, null))
        app.chooseAppearance(Appearance.SYSTEM)
        assertFalse("the phone is light", Brand.dark)
        app.phoneIsDark = true
        assertTrue("and follows it to dark", Brand.dark)
    }

    private fun model(language: Language, appearance: String? = "dark", withBag: Boolean = false, variant: String? = null): AppModel {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("netlet.demo", Context.MODE_PRIVATE)
        prefs.edit().clear().putString(AppModel.LANGUAGE_KEY, language.code).apply()
        appearance?.let { prefs.edit().putString(Appearance.KEY, it).apply() }
        if (withBag) prefs.edit().putString(CartModel.KEY, "demo-bag").apply()
        return NetLetApplication.makeModel(context, demo = true, variant = variant)
    }

    private fun shoot(name: String, language: Language, start: String, waitFor: String, withBag: Boolean = false, variant: String? = null) {
        val app = model(language, withBag = withBag, variant = variant)
        assertTrue(Brand.dark)
        compose.setContent { NetLetApp(app, start) }
        compose.waitUntilAtLeastOneExists(hasText(app.t(waitFor), substring = true), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/dark-$name-${language.code}.png")
    }

    @Test fun homeEn() = shoot("01-home", Language.EN, "home", "home.shopByCategory")
    @Test fun homeAr() = shoot("01-home", Language.AR, "home", "home.shopByCategory")
    @Test fun categoriesEn() = shoot("02-categories", Language.EN, "categories", "nav.categories")
    @Test fun dealsEn() = shoot("04-deals", Language.EN, "deals", "nav.deals")
    @Test fun productEn() = shoot("05-product", Language.EN, "product/wireless-earbuds", "product.quantity")
    @Test fun productAr() = shoot("05-product", Language.AR, "product/wireless-earbuds", "product.quantity")
    @Test fun cartEn() = shoot("06-cart", Language.EN, "cart", "cart.subtotal", withBag = true)
    @Test fun cartAr() = shoot("06-cart", Language.AR, "cart", "cart.subtotal", withBag = true)
    @Test fun searchEn() = shoot("08-search", Language.EN, "search?q=watch", "browse.countOne")
    @Test fun signInEn() = shoot("09-sign-in", Language.EN, "profile", "auth.welcome")
    @Test fun signInAr() = shoot("09-sign-in", Language.AR, "profile", "auth.welcome")
    @Test fun accountEn() = shoot("10-account", Language.EN, "profile", "account.myOrders", variant = "shopper")
    @Test fun accountAr() = shoot("10-account", Language.AR, "profile", "account.myOrders", variant = "shopper")
    @Test fun ordersEn() = shoot("11-orders", Language.EN, "orders", "orders.track", variant = "shopper")
    @Test fun orderEn() = shoot("12-order", Language.EN, "order/NL-20261019-GNVRV", "cart.subtotal", variant = "shopper")
    @Test fun checkoutEn() = shoot("13-checkout", Language.EN, "checkout", "checkout.payCod", withBag = true, variant = "shopper")
    @Test fun checkoutAr() = shoot("13-checkout", Language.AR, "checkout", "checkout.payCod", withBag = true, variant = "shopper")
    @Test fun walletEn() = shoot("18-wallet", Language.EN, "wallet", "rewards.ledger", variant = "shopper")
    @Test fun invoiceEn() = shoot("83-invoice", Language.EN, "invoice/INV-2026-000002", "invoice.verifyCode", variant = "shopper")
    @Test fun portalHomeEn() = shoot("44-portal-home", Language.EN, "portal?path=/admin", "dashboard.sales", variant = "shopper")
    @Test fun portalProductsEn() = shoot("46-portal-products", Language.EN, "portal?path=/admin/products", "admin.bulkActions", variant = "shopper")

    /** Preferences opens on the choice, and a press on Light draws the app light again at once. */
    private fun preferences(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "preferences") }
        val light = app.t(Appearance.LIGHT.titleKey)
        compose.waitUntilAtLeastOneExists(hasText(app.t("ios.appearance.title")), timeoutMillis = 20_000)
        compose.onNodeWithText(app.t("ios.appearance.title")).performScrollTo()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/dark-19-preferences-${language.code}.png")
        compose.onNodeWithText(light).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        assertFalse("Light draws the app light", Brand.dark)
        assertEquals(Appearance.LIGHT, app.appearance)
        compose.onRoot().captureRoboImage("build/shots/dark-19-preferences-light-${language.code}.png")
    }

    @Test fun preferencesEn() = preferences(Language.EN)
    @Test fun preferencesAr() = preferences(Language.AR)
}
