package com.netlet.marketplace

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.foundation.layout.width
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertAll
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.isRoot
import com.netlet.marketplace.model.line
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.isDialog
import com.netlet.marketplace.ui.Tab
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performFirstLinkClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.launch
import com.github.takahirom.roborazzi.captureRoboImage
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.CartModel
import com.netlet.marketplace.app.ViewedModel
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.ui.NetLetApp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Every shop screen drawn from the iPhone app's recordings, in English and
 * Arabic, at a 390-wide phone — what CI keeps as pictures. A screen that
 * does not reach its words in time fails the test, so a page that cannot
 * draw its recorded answer is caught here and not on a phone.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class ShopScreensTest {
    /**
     * The screens' effects resume on the test's own thread, as on a phone
     * (the recomposer's main-thread dispatcher there): a queued test
     * dispatcher, which the test clock runs. Left to the default, an
     * unconfined one, a read resumed on the background thread that answered
     * it and wrote its result there, and about one run in four that write was
     * never drawn — the address book sat on its outline after its addresses
     * had arrived.
     */
    @get:Rule(order = 0) val compose = createComposeRule(effectContext = kotlinx.coroutines.test.StandardTestDispatcher())

    /**
     * Any screen test that fails keeps a picture of what it showed, inside the
     * compose rule so the screen is still there: a failure on CI is otherwise
     * a timeout with nothing to look at (the payouts test once waited 20s on
     * GitHub and passed everywhere else). With a dialog up there are two
     * roots and no picture.
     */
    @get:Rule(order = 1) val pictureOnFailure = object : org.junit.rules.TestWatcher() {
        override fun failed(e: Throwable, description: org.junit.runner.Description) {
            runCatching { compose.onRoot().captureRoboImage("build/shots/failed-${description.methodName}.png") }
        }
    }

    private fun model(language: Language, withBag: Boolean = false, variant: String? = null, viewed: List<String> = emptyList(), currency: String? = null, biometricKeys: com.netlet.marketplace.core.BiometricKeys? = null, lockOn: Boolean = false): AppModel {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("netlet.demo", Context.MODE_PRIVATE)
        prefs.edit().clear().putString(AppModel.LANGUAGE_KEY, language.code).apply()
        if (withBag) prefs.edit().putString(CartModel.KEY, "demo-bag").apply()
        currency?.let { prefs.edit().putString(AppModel.CURRENCY_KEY, it).apply() }
        if (lockOn) prefs.edit().putBoolean(com.netlet.marketplace.core.AppLockModel.ENABLED_KEY, true).apply()
        if (viewed.isNotEmpty()) {
            val now = System.currentTimeMillis()
            prefs.edit().putString(ViewedModel.KEY, viewed.mapIndexed { index, id -> "{\"id\":\"$id\",\"at\":${now - index * 60_000}}" }.joinToString(",", "[", "]")).apply()
        }
        return NetLetApplication.makeModel(context, demo = true, variant = variant, biometricKeys = biometricKeys)
    }

    private fun shoot(name: String, language: Language, start: String, waitFor: String, withBag: Boolean = false, variant: String? = null, viewed: List<String> = emptyList(), currency: String? = null, waitText: ((AppModel) -> String)? = null) {
        val app = model(language, withBag, variant, viewed, currency)
        compose.setContent { NetLetApp(app, start) }
        try {
            compose.waitUntilAtLeastOneExists(hasText(waitText?.invoke(app) ?: app.t(waitFor), substring = true), timeoutMillis = 20_000)
        } catch (failure: androidx.compose.ui.test.ComposeTimeoutException) {
            // What the screen showed instead, so a failure says more than its timeout.
            compose.onRoot().captureRoboImage("build/shots/timeout-${name}-${language.code}.png")
            throw failure
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/${name}-${language.code}.png")
    }

    @Test fun homeEn() = shoot("01-home", Language.EN, "home", "home.shopByCategory")

    @Test fun homeAr() = shoot("01-home", Language.AR, "home", "home.shopByCategory")

    /**
     * The front door is the website's grid of three tiles, on the owner's
     * word: a large one at 16:10 (All departments, the shop's story) and a row
     * of two under it (New arrivals, Deals), each named by its pill, the
     * Arabic page mirroring it; each opens where the website's does.
     */
    private fun homeHero(language: Language) {
        val app = model(language)
        compose.setContent { NetLetApp(app, "home") }
        compose.waitUntilAtLeastOneExists(hasTestTag("hero-tile-departments"), timeoutMillis = 20_000)
        compose.waitForIdle()
        fun tile(tag: String) = compose.onNodeWithTag("hero-tile-$tag").fetchSemanticsNode().boundsInRoot
        // The large tile carries no words, on the owner's word; it is named to TalkBack alone.
        compose.onNode(hasTestTag("hero-tile-departments") and hasContentDescription(app.t("category.all"))).assertExists()
        compose.onNode(hasTestTag("hero-tile-departments") and hasText(app.t("category.all"))).assertDoesNotExist()
        compose.onNode(hasTestTag("hero-tile-newArrivals") and hasText(app.t("footer.newArrivals"))).assertExists()
        compose.onNode(hasTestTag("hero-tile-deals") and hasText(app.t("nav.deals"))).assertExists()
        val large = tile("departments")
        val newest = tile("newArrivals")
        val deals = tile("deals")
        assertEquals("The large tile is not 16:10", 1.6f, large.width / large.height, 0.02f)
        assertTrue("The small tiles are not under the large one", newest.top >= large.bottom)
        assertEquals("The small tiles are not one row", newest.top, deals.top, 1f)
        assertEquals("A small tile is not 16:10", 1.6f, newest.width / newest.height, 0.02f)
        if (language == Language.AR) {
            assertTrue("New arrivals is not at the start (the right) in Arabic", newest.left > deals.left)
        } else {
            assertTrue("New arrivals is not at the start (the left)", newest.left < deals.left)
        }
        compose.onRoot().captureRoboImage("build/shots/198-home-hero-${language.code}.png")
        if (language != Language.EN) return

        fun press(tag: String) = compose.onNodeWithTag("hero-tile-$tag").performSemanticsAction(SemanticsActions.OnClick)
        fun home() {
            compose.onNodeWithContentDescription(app.t(Tab.HOME.label)).performSemanticsAction(SemanticsActions.OnClick)
            compose.waitUntilAtLeastOneExists(hasTestTag("hero-tile-departments"), timeoutMillis = 10_000)
        }
        fun marks(tab: Tab) = compose.onNodeWithContentDescription(app.t(tab.label), useUnmergedTree = true).assertIsSelected()

        press("deals")
        compose.waitUntilDoesNotExist(hasTestTag("hero-tile-deals"), timeoutMillis = 10_000)
        marks(Tab.DEALS)
        home()
        press("newArrivals")
        compose.waitUntilAtLeastOneExists(hasText(app.t("browse.allProducts")), timeoutMillis = 10_000)
        marks(Tab.CATEGORIES)
        home()
        press("departments")
        compose.waitUntilDoesNotExist(hasTestTag("hero-tile-departments"), timeoutMillis = 10_000)
        marks(Tab.CATEGORIES)
    }

    @Test fun homeHeroEn() = homeHero(Language.EN)

    @Test fun homeHeroAr() = homeHero(Language.AR)

    /**
     * With pictures uploaded on the portal's Home banner, the large tile is
     * theirs: no words on it, the first picture's name said to TalkBack, and
     * a press opening the page it was given.
     */
    private fun homeHeroUploaded(language: Language) {
        val app = model(language, variant = "banner")
        compose.setContent { NetLetApp(app, "home") }
        val name = if (language == Language.AR) "هواتف هذا الأسبوع" else "Phones this week"
        compose.waitUntilAtLeastOneExists(hasTestTag("hero-tile-departments") and hasContentDescription(name), timeoutMillis = 20_000)
        compose.onNode(hasTestTag("hero-tile-departments") and hasText(app.t("category.all"))).assertDoesNotExist()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/198-home-hero-uploaded-${language.code}.png")
        if (language != Language.EN) return
        compose.onNodeWithTag("hero-tile-departments").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntilDoesNotExist(hasTestTag("hero-tile-departments"), timeoutMillis = 10_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("category.electronics")), timeoutMillis = 10_000)
    }

    @Test fun homeHeroUploadedEn() = homeHeroUploaded(Language.EN)

    @Test fun homeHeroUploadedAr() = homeHeroUploaded(Language.AR)

    /**
     * The home page's paid shelves and Picked for you, as the iPhone draws
     * them, off answers recorded from the local server (`paid`): the products
     * stores sponsored under their own heading, every card "Sponsored · the
     * store"; the banners as a carousel that moves only when asked, a count
     * under it; "Deals picked for you" absent with two deals (under a full
     * row), "Picked for you" with what it learnt in the page's language — a
     * department and an occasion by their own names (`TasteWords`).
     */
    private fun homePaid(language: Language) {
        val app = model(language, variant = "paid")
        compose.setContent { NetLetApp(app, "home") }
        compose.waitUntil(20_000) { app.home.catalogue is com.netlet.marketplace.app.LoadState.Loaded }
        compose.waitUntilAtLeastOneExists(hasTestTag("sponsored-home"), timeoutMillis = 20_000)
        swipeUntilNearTop(hasTestTag("sponsored-home"))
        compose.onNode(hasText(app.t("ads.homeTitle"))).assertExists()
        compose.onAllNodes(hasText(app.t("ads.sponsored") + " · Gadget Hub"), useUnmergedTree = true).onFirst().assertExists()
        compose.onRoot().captureRoboImage("build/shots/199-home-paid-${language.code}.png")

        swipeUntilNearTop(hasTestTag("home-banners"))
        val first = app.t("ads.slideOf", "index" to 1, "total" to 2)
        compose.onNode(hasText(first)).assertExists()
        compose.onNodeWithContentDescription(app.t("ads.previousBanner")).assertDoesNotExist()
        compose.onNodeWithContentDescription(app.t("ads.nextBanner")).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("ads.slideOf", "index" to 2, "total" to 2)), timeoutMillis = 10_000)
        compose.onNodeWithContentDescription(app.t("ads.nextBanner")).assertDoesNotExist()
        compose.onNodeWithContentDescription(app.t("ads.previousBanner")).assertExists()

        compose.onNodeWithTag("rail-deals-for-me").assertDoesNotExist()
        swipeUntilNearTop(hasTestTag("rail-for-me"))
        compose.onNode(hasText(app.t("taste.railPersonal"))).assertExists()
        val style = app.t("category.style")
        val school = app.t("occasion.backToSchool")
        compose.onNode(hasText(style, substring = true) and hasText(school, substring = true)).assertExists()
        compose.onRoot().captureRoboImage("build/shots/200-home-for-me-${language.code}.png")
    }

    @Test fun homePaidEn() = homePaid(Language.EN)

    @Test fun homePaidAr() = homePaid(Language.AR)

    /** A department's own page leads with its paid placements; its subcategory has none. */
    @Test
    fun departmentSponsoredStrip() {
        val app = model(Language.EN, variant = "paid")
        compose.setContent { NetLetApp(app, "department/beauty") }
        compose.waitUntilAtLeastOneExists(hasTestTag("sponsored-department"), timeoutMillis = 20_000)
        compose.onAllNodes(hasText(app.t("ads.sponsored") + " · Gadget Hub"), useUnmergedTree = true).onFirst().assertExists()
        compose.onRoot().captureRoboImage("build/shots/201-department-sponsored-en.png")
    }

    /** Under Saved, Picked for you is the page's one shelf: a grid of four once it is personal. */
    @Test
    fun savedPickedForYou() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = model(Language.EN, variant = "paid")
        context.getSharedPreferences("netlet.demo", Context.MODE_PRIVATE).edit().putStringSet(com.netlet.marketplace.app.SavedModel.KEY, setOf("216")).apply()
        val seeded = NetLetApplication.makeModel(context, demo = true, variant = "paid")
        compose.setContent { NetLetApp(seeded, "saved") }
        compose.waitUntilAtLeastOneExists(hasText("Wireless earbuds"), timeoutMillis = 20_000)
        swipeUntilNearTop(hasTestTag("rail-for-me"))
        compose.onNode(hasText(app.t("taste.railPersonal"))).assertExists()
        val cards = compose.onAllNodes(hasTestTagPrefix("card-") and hasAnyAncestor(hasTestTag("rail-for-me"))).fetchSemanticsNodes()
        assertEquals("Saved's Picked for you is not a grid of four", 4, cards.size)
    }

    @Test fun categoriesEn() = shoot("02-categories", Language.EN, "categories", "nav.categories")

    @Test fun categoriesAr() = shoot("02-categories", Language.AR, "categories", "nav.categories")

    @Test fun departmentEn() = shoot("03-department", Language.EN, "department/electronics", "category.electronics")

    @Test fun departmentAr() = shoot("03-department", Language.AR, "department/electronics", "category.electronics")

    /**
     * The subcategories at the top of a department carry their pictures, on
     * the owner's word ("icons shown in the subcategories at the top"): a
     * white disc at each chip's start, its name after it, All the
     * department's own art.
     */
    private fun subcategoryChipPictures(language: Language) {
        val app = model(language)
        compose.setContent { NetLetApp(app, "department/electronics") }
        compose.waitUntilAtLeastOneExists(hasTestTag("sub-chip-all"), timeoutMillis = 20_000)
        val electronics = app.reference.departments.first { it.slug == "electronics" }
        for (slug in listOf("all", electronics.subcategories.first().slug)) {
            val picture = compose.onNode(hasTestTag("sub-chip-picture-$slug"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val chip = compose.onNode(hasTestTag("sub-chip-$slug"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertTrue("The $slug chip's picture is not inside its chip", picture.left >= chip.left - 1 && picture.right <= chip.right + 1)
            val atStart = if (language == Language.AR) chip.right - picture.right < picture.left - chip.left else picture.left - chip.left < chip.right - picture.right
            assertTrue("The $slug chip's picture is not at its start", atStart)
            assertTrue("The $slug chip's picture is not a 26dp disc", picture.width > 20f)
        }
        compose.onRoot().captureRoboImage("build/shots/260-subcategory-chips-${language.code}.png")
    }

    @Test fun subcategoryChipPicturesEn() = subcategoryChipPictures(Language.EN)

    @Test fun subcategoryChipPicturesAr() = subcategoryChipPictures(Language.AR)

    @Test fun dealsEn() = shoot("04-deals", Language.EN, "deals", "nav.deals")

    @Test fun dealsAr() = shoot("04-deals", Language.AR, "deals", "nav.deals")

    @Test fun productEn() = shoot("05-product", Language.EN, "product/wireless-earbuds", "product.quantity")

    @Test fun productAr() = shoot("05-product", Language.AR, "product/wireless-earbuds", "product.quantity")

    @Test fun cartEn() = shoot("06-cart", Language.EN, "cart", "cart.subtotal", withBag = true)

    @Test fun cartAr() = shoot("06-cart", Language.AR, "cart", "cart.subtotal", withBag = true)

    /** Read in dollars, the cart converts and still says what is paid in dinars. */
    @Test fun cartInDollarsEn() = shoot("06b-cart-usd", Language.EN, "cart", "", withBag = true, currency = "USD") { it.t("currency.paidInDinars", "amount" to "").trim() }

    @Test fun cartInDollarsAr() = shoot("06b-cart-usd", Language.AR, "cart", "", withBag = true, currency = "USD") { it.t("currency.paidInDinars", "amount" to "").trim() }

    @Test fun emptyCartEn() = shoot("07-cart-empty", Language.EN, "cart", "cart.empty")

    @Test fun emptyCartAr() = shoot("07-cart-empty", Language.AR, "cart", "cart.empty")

    @Test fun searchEn() = shoot("08-search", Language.EN, "search?q=watch", "browse.countOne")

    @Test fun searchAr() = shoot("08-search", Language.AR, "search?q=watch", "browse.countOne")

    @Test fun signInEn() = shoot("09-sign-in", Language.EN, "profile", "auth.welcome")

    @Test fun signInAr() = shoot("09-sign-in", Language.AR, "profile", "auth.welcome")

    /**
     * Continue with Google, once the server says Android can: under an "or",
     * Google's white button with its G; a press hands Google the nonce's
     * SHA-256 and signs in with the token it answers.
     */
    private fun googleSignIn(language: Language) {
        val app = model(language, variant = "google")
        val handed = mutableListOf<Pair<String, String>>()
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(
                com.netlet.marketplace.ui.account.LocalGoogleAsker provides com.netlet.marketplace.core.GoogleAsker { server, hashed ->
                    handed += server to hashed
                    "a-google-identity-token-for-the-test"
                },
            ) { NetLetApp(app, "profile") }
        }
        val button = hasContentDescription(app.t("auth.continueWithGoogle"))
        compose.waitUntilAtLeastOneExists(button, timeoutMillis = 20_000)
        compose.onNodeWithText(app.t("auth.or")).assertExists()
        swipeUntilNearTop(button)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/232-google-sign-in-${language.code}.png")
        compose.onNode(button).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(20_000) { app.session.user != null }
        assertEquals(1, handed.size)
        // The web client's id, which the token must name, and a SHA-256 in hex.
        assertEquals("000000000000-netletweb.apps.googleusercontent.com", handed[0].first)
        assertTrue(handed[0].second.matches(Regex("[0-9a-f]{64}")))
    }

    @Test fun googleSignInEn() = googleSignIn(Language.EN)

    @Test fun googleSignInAr() = googleSignIn(Language.AR)

    /** Until the server says Android is set up for Google, the form offers no Google button. */
    @Test fun noGoogleButtonUntilAndroidIsSetUp() {
        val app = model(Language.EN)
        compose.setContent { NetLetApp(app, "profile") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("auth.welcome")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onAllNodes(hasContentDescription(app.t("auth.continueWithGoogle"))).assertCountEquals(0)
    }

    /** Closing Google's picker says nothing; a phone with no way to sign in with Google says so. */
    @Test fun aClosedGooglePickerSaysNothingAndNoGoogleSaysSo() {
        val app = model(Language.EN, variant = "google")
        var answer: () -> String? = { null }
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(
                com.netlet.marketplace.ui.account.LocalGoogleAsker provides com.netlet.marketplace.core.GoogleAsker { _, _ -> answer() },
            ) { NetLetApp(app, "profile") }
        }
        val button = hasContentDescription(app.t("auth.continueWithGoogle"))
        compose.waitUntilAtLeastOneExists(button, timeoutMillis = 20_000)
        compose.onNode(button).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
        compose.onAllNodesWithText(app.t("auth.googleUnavailable")).assertCountEquals(0)
        assertEquals(null, app.session.user)
        answer = { throw com.netlet.marketplace.core.GoogleFailure.Unavailable }
        compose.onNode(button).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("auth.googleUnavailable")), timeoutMillis = 10_000)
        assertEquals(null, app.session.user)
    }

    @Test fun accountEn() = shoot("10-account", Language.EN, "profile", "account.myOrders", variant = "shopper", waitText = { "+965 5500 1122" })

    @Test fun accountAr() = shoot("10-account", Language.AR, "profile", "account.myOrders", variant = "shopper", waitText = { "+965 5500 1122" })

    /**
     * The account home is the iPhone's: the bell counts what is unread and opens
     * the notices, the name's card opens Your profile, the four tiles open their
     * pages, and Quick settings offers Kuwait alone, the rest of the Gulf coming.
     */
    private fun accountHome(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "profile") }
        compose.waitUntilAtLeastOneExists(hasText("+965 5500 1122", substring = true), timeoutMillis = 20_000)
        // The bell says how many are unread to a screen reader, and opens the notices.
        val bell = hasContentDescription(app.t("notices.menu"), substring = true)
        compose.waitUntilAtLeastOneExists(bell and hasContentDescription(app.t("header.unreadCount", "count" to 2), substring = true), timeoutMillis = 20_000)
        // The four tiles, the wallet's balance among them.
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("rewards.balance", "points" to "7,200"), substring = true), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("account.myOrders"))[0].assertExists()
        compose.onAllNodesWithText(app.t("saved.andWishlists"))[0].assertExists()
        compose.onAllNodesWithText(app.t("frequent.section"))[0].assertExists()
        // The country is Kuwait; the menu names the rest of the Gulf as coming and chooses none of them.
        swipeUntilNearTop(app.t("quick.settingsTitle"))
        compose.onNodeWithContentDescription(app.t("quick.country")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        val coming = hasText(app.t("quick.comingSoon"), substring = true)
        compose.waitUntilAtLeastOneExists(coming, timeoutMillis = 10_000)
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/230-account-country-${language.code}.png")
        compose.onAllNodes(coming)[0].assertIsNotEnabled()
        androidx.test.espresso.Espresso.pressBack()
        compose.waitUntil(10_000) { compose.onAllNodes(coming).fetchSemanticsNodes().isEmpty() }
        // The bell opens the notices.
        swipeUntilNearTop(app.t("account.yourWay"))
        compose.onAllNodes(bell)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("notices.title")), timeoutMillis = 20_000)
    }

    @Test fun accountHomeEn() = accountHome(Language.EN)

    @Test fun accountHomeAr() = accountHome(Language.AR)

    /** The name's card is one press to Your profile. */
    @Test fun theProfileCardOpensYourProfile() {
        val app = model(Language.EN, variant = "shopper")
        compose.setContent { NetLetApp(app, "profile") }
        compose.waitUntilAtLeastOneExists(hasText("+965 5500 1122", substring = true), timeoutMillis = 20_000)
        compose.onNodeWithContentDescription(app.t("account.editDetails")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("profile.nameTitle")), timeoutMillis = 20_000)
    }

    /** Payment methods: the saved cards and a way to add one, coming, and never a card number kept. */
    @Test fun paymentMethodsEn() = shoot("231-payment-methods", Language.EN, "payments", "payments.neverStored")

    @Test fun paymentMethodsAr() = shoot("231-payment-methods", Language.AR, "payments", "payments.neverStored")

    /**
     * "Add a payment method": a card alone (never KNET, Apple Pay or PayPal,
     * on the owner's word), the card's network recognised as its number is
     * typed, its official mark in the box and on the face, a wrong check digit
     * said under the box, and Save off while it is a preview.
     */
    private fun addPayment(language: Language, typed: String, written: String, brand: String) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "payments") }
        compose.waitUntilAtLeastOneExists(hasTestTag("add-payment-open"), timeoutMillis = 20_000)
        compose.onNodeWithTag("add-payment-open").assertIsEnabled().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasTestTag("add-payment-method"), timeoutMillis = 20_000)
        compose.onNodeWithTag("add-payment-preview", useUnmergedTree = true).assertExists()
        compose.waitUntilAtLeastOneExists(hasText(app.t("payments.add.preview")), timeoutMillis = 5_000)
        for (way in listOf("card", "paypal", "knet", "apple")) {
            assertEquals("the sheet still offers a choice ($way)", 0, compose.onAllNodesWithTag("add-payment-way-$way").fetchSemanticsNodes().size)
        }
        assertEquals("PayPal is still offered", 0, compose.onAllNodesWithTag("add-payment-paypal").fetchSemanticsNodes().size)
        compose.onNodeWithTag("add-payment-save").assertIsNotEnabled()
        compose.onNodeWithTag("add-payment-face-none", useUnmergedTree = true).assertExists()

        compose.onNodeWithTag("add-payment-number").assertIsEnabled().performTextInput(typed)
        compose.waitForIdle()
        compose.onNodeWithTag("add-payment-number").assert(hasText(written))
        compose.onNodeWithTag("add-payment-brand-$brand", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("add-payment-face-$brand", useUnmergedTree = true).assertExists()
        assertEquals("a good number is said to be wrong", 0, compose.onAllNodesWithTag("add-payment-number-problem", useUnmergedTree = true).fetchSemanticsNodes().size)
        compose.onNodeWithTag("add-payment-expiry").performTextInput("1229")
        compose.onNodeWithTag("add-payment-expiry").assert(hasText("12/29"))
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/258-add-payment-card-${language.code}.png")

        compose.onNodeWithTag("add-payment-number").performTextClearance()
        compose.onNodeWithTag("add-payment-number").performTextInput("4242424242424241")
        compose.waitUntilAtLeastOneExists(hasTestTag("add-payment-number-problem"), timeoutMillis = 5_000)
        compose.onNodeWithTag("add-payment-number-problem", useUnmergedTree = true).assert(hasText(app.t("payments.add.invalidNumber")))

        compose.onNodeWithTag("add-payment-close").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilDoesNotExist(hasTestTag("add-payment-method"), timeoutMillis = 10_000)
        compose.onNodeWithTag("add-payment-open").assertExists()
    }

    @Test fun addPaymentEn() = addPayment(Language.EN, "4242424242424242", "4242 4242 4242 4242", "visa")

    @Test fun addPaymentAr() = addPayment(Language.AR, "378282246310005", "3782 822463 10005", "amex")

    /** The account's Payment methods row opens the page. */
    @Test fun theAccountOpensPaymentMethods() {
        val app = model(Language.EN, variant = "shopper")
        compose.setContent { NetLetApp(app, "profile") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("account.paymentMethods")), timeoutMillis = 20_000)
        swipeUntilNearTop(app.t("account.paymentMethods"))
        compose.onAllNodesWithText(app.t("account.paymentMethods"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("payments.noCards")), timeoutMillis = 20_000)
    }

    @Test fun ordersEn() = shoot("11-orders", Language.EN, "orders", "orders.track", variant = "shopper")

    @Test fun ordersAr() = shoot("11-orders", Language.AR, "orders", "orders.track", variant = "shopper")

    @Test fun orderEn() = shoot("12-order", Language.EN, "order/NL-20261019-GNVRV", "cart.subtotal", variant = "shopper")

    @Test fun orderAr() = shoot("12-order", Language.AR, "order/NL-20261019-GNVRV", "cart.subtotal", variant = "shopper")

    @Test fun checkoutEn() = shoot("13-checkout", Language.EN, "checkout", "checkout.payCod", withBag = true, variant = "shopper")

    @Test fun checkoutAr() = shoot("13-checkout", Language.AR, "checkout", "checkout.payCod", withBag = true, variant = "shopper")

    @Test fun savedEn() = shoot("14-saved", Language.EN, "saved", "footer.savedItems", variant = "shopper", waitText = { "Wireless earbuds" })

    @Test fun savedAr() = shoot("14-saved", Language.AR, "saved", "footer.savedItems", variant = "shopper", waitText = { "Wireless earbuds" })

    @Test fun addressesEn() = shoot("15-addresses", Language.EN, "addresses", "address.add", variant = "shopper")

    @Test fun addressesAr() = shoot("15-addresses", Language.AR, "addresses", "address.add", variant = "shopper")

    @Test fun noticesEn() = shoot("16-notices", Language.EN, "notices", "notices.new", variant = "shopper")

    @Test fun noticesAr() = shoot("16-notices", Language.AR, "notices", "notices.new", variant = "shopper")

    /** The foot of a product's page: others of its kind, the server's own choice over the whole shop. */
    private fun relatedProducts(language: Language) {
        val app = model(language)
        compose.setContent { NetLetApp(app, "product/wireless-earbuds") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("product.relatedTitle")), timeoutMillis = 20_000)
        swipeUntilNearTop(app.t("product.relatedTitle"))
        compose.waitForIdle()
        for (id in listOf("342", "341", "348", "346")) compose.onNodeWithTag("card-$id").assertExists()
        compose.onRoot().captureRoboImage("build/shots/276-related-products-${language.code}.png")
    }

    @Test fun relatedProductsEn() = relatedProducts(Language.EN)

    @Test fun relatedProductsAr() = relatedProducts(Language.AR)

    @Test fun profileEn() = shoot("17-profile", Language.EN, "profile-details", "profile.phoneTitle", variant = "shopper")

    @Test fun profileAr() = shoot("17-profile", Language.AR, "profile-details", "profile.phoneTitle", variant = "shopper")

    @Test fun walletEn() = shoot("18-wallet", Language.EN, "wallet", "rewards.ledger", variant = "shopper")

    @Test fun walletAr() = shoot("18-wallet", Language.AR, "wallet", "rewards.ledger", variant = "shopper")

    @Test fun preferencesEn() = shoot("19-preferences", Language.EN, "preferences", "notify.cat.orders.title", variant = "shopper")

    @Test fun preferencesAr() = shoot("19-preferences", Language.AR, "preferences", "notify.cat.orders.title", variant = "shopper")

    @Test fun wishlistEn() = shoot("20-wishlist", Language.EN, "wishlist/24", "", variant = "shopper", waitText = { "Noura's birthday" })

    @Test fun wishlistAr() = shoot("20-wishlist", Language.AR, "wishlist/24", "", variant = "shopper", waitText = { "Noura's birthday" })

    @Test fun pendingOrderEn() = shoot("21-order-pending", Language.EN, "order/NL-20261103-PEND", "orders.editOrder", variant = "pending")

    @Test fun pendingOrderAr() = shoot("21-order-pending", Language.AR, "order/NL-20261103-PEND", "orders.editOrder", variant = "pending")

    @Test fun returnsEn() = shoot("22-returns", Language.EN, "returns", "returns.statusApproved", variant = "shopper")

    @Test fun returnsAr() = shoot("22-returns", Language.AR, "returns", "returns.statusApproved", variant = "shopper")

    @Test fun helpEn() = shoot("23-help", Language.EN, "help", "support.statusResolved", variant = "shopper")

    @Test fun helpAr() = shoot("23-help", Language.AR, "help", "support.statusResolved", variant = "shopper")

    @Test fun threadEn() = shoot("24-support-thread", Language.EN, "support/1", "support.automatic", variant = "shopper")

    /** An item already rated says its stars, where the review stands and "Edit your review". */
    @Test fun reviewedOrderEn() = shoot("25-order-reviewed", Language.EN, "order/NL-WALK-001", "review.edit", variant = "claimed")

    @Test fun reviewedOrderAr() = shoot("25-order-reviewed", Language.AR, "order/NL-WALK-001", "review.edit", variant = "claimed")

    /** Rate on the item's band opens the review; Publish with no stars says so under the stars, and nothing is sent. */
    private fun rateWithoutStars(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "order/NL-20261001-J7MWY") }
        // The item's band says Rate, and the whole band is the press.
        val band = hasContentDescription(app.t("review.dialogTitle", "name" to "USB-C charger 65W"), substring = true)
        compose.waitUntilAtLeastOneExists(band, timeoutMillis = 20_000)
        swipeUntilNearTop(band)
        compose.onNode(band).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("review.submit")), timeoutMillis = 20_000)
        compose.onNodeWithText(app.t("review.submit")).performScrollTo().performClick()
        compose.waitUntilAtLeastOneExists(hasText(app.t("review.ratingRequired")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/26-review-sheet-${language.code}.png")
    }

    @Test fun reviewSheetEn() = rateWithoutStars(Language.EN)

    @Test fun reviewSheetAr() = rateWithoutStars(Language.AR)

    /**
     * Editing a review starts from its photos: each with a ✕ that asks first,
     * Cancel keeping it and Remove taking it off, and Add a photo while there is room.
     */
    private fun editAReviewsPhotos(language: Language) {
        val app = model(language, variant = "claimed")
        compose.setContent { NetLetApp(app, "order/NL-WALK-001") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("review.edit")), timeoutMillis = 20_000)
        // The first item is the one whose review carries a photo.
        swipeUntilNearTop(hasText(app.t("review.edit")))
        compose.onAllNodesWithText(app.t("review.edit"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        val remove = hasContentDescription(app.t("review.removePhoto", "index" to 1))
        compose.waitUntilAtLeastOneExists(remove, timeoutMillis = 20_000)
        compose.onNode(hasText(app.t("review.addPhoto"))).assertExists()
        compose.onNode(remove).performScrollTo()
        compose.waitForIdle()
        // The strip, before the question: Roborazzi stacks a dialog under the sheet it was opened
        // over, which a phone, putting the later window on top, does not.
        compose.onRoot().captureRoboImage("build/shots/43-review-photos-${language.code}.png")
        compose.onNode(remove).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("remove.photoTitle")), timeoutMillis = 20_000)
        compose.onNodeWithText(app.t("common.cancel")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilDoesNotExist(hasText(app.t("remove.photoTitle")), timeoutMillis = 20_000)
        compose.onNode(remove).assertExists()
        compose.onNode(remove).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("remove.photoTitle")), timeoutMillis = 20_000)
        compose.onNodeWithText(app.t("admin.remove")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilDoesNotExist(remove, timeoutMillis = 20_000)
    }

    /** The seller portal's front page: what waits on a store's owner, the shelf at a glance, and the menu. */
    @Test fun portalHomeEn() = shoot("44-portal-home", Language.EN, "portal?path=/admin", "dashboard.sales", variant = "shopper")

    @Test fun portalHomeAr() = shoot("44-portal-home", Language.AR, "portal?path=/admin", "dashboard.sales", variant = "shopper")

    /**
     * The portal's front page is the dashboard for a rank that reads payouts:
     * the four figures, the sales line (a tap says that day; "Show as a table"
     * lists every one), then what waits, the shelf and the best sellers, whose
     * press opens the product's editor.
     */
    private fun dashboard(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "portal?path=/admin") }
        compose.waitUntilAtLeastOneExists(hasTestTag("dashboard-figures"), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("dashboard.orders"))[0].assertExists()
        compose.onAllNodesWithText("149")[0].assertExists()
        compose.onAllNodesWithText(app.t("dashboard.customers"))[0].assertExists()
        swipeUntilNearTop(hasTestTag("dashboard-trend"))
        compose.onNodeWithTag("dashboard-trend").performTouchInput { click(center) }
        compose.waitUntilAtLeastOneExists(hasTestTag("dashboard-picked"), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/236-portal-dashboard-trend-${language.code}.png")
        compose.onAllNodesWithText(app.t("dashboard.showTable"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasTestTag("dashboard-table"), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("dashboard.columnBefore"))[0].assertExists()
        compose.onAllNodesWithText(app.t("dashboard.showChart"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(20_000) { compose.onAllNodes(hasTestTag("dashboard-table")).fetchSemanticsNodes().isEmpty() }
        swipeUntilComposed(app.t("admin.needsYou"))
        swipeUntilComposed(app.t("dashboard.stockTitle"))
        swipeUntilComposed(app.t("dashboard.departmentsTitle"))
        swipeUntilComposed("Smart watch")
        swipeUntilNearTop(app.t("dashboard.topTitle"))
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/237-portal-dashboard-top-${language.code}.png")
        compose.onAllNodesWithText("Smart watch")[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.sectionDetails")), timeoutMillis = 20_000)
    }

    @Test fun portalDashboardEn() = dashboard(Language.EN)

    @Test fun portalDashboardAr() = dashboard(Language.AR)

    /**
     * The co-pilot from the portal's title row: the brief, which needs no
     * model; a reorder point set only after Confirm; a question carrying a
     * phone number refused under the box and not sent; and a question the
     * model could not answer said as that.
     */
    private fun copilot(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "portal?path=/admin") }
        compose.waitUntilAtLeastOneExists(hasTestTag("portal-copilot-button"), timeoutMillis = 20_000)
        compose.onNodeWithTag("portal-copilot-button").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        val reorder = app.t("copilot.actionReorder", "product" to "Smart watch", "level" to "\u2066" + "6" + "\u2069")
        compose.waitUntilAtLeastOneExists(hasText(reorder), timeoutMillis = 20_000)
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/239-portal-copilot-${language.code}.png")
        compose.onAllNodesWithText(reorder)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("copilot.confirm")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("copilot.confirm"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("copilot.reorderDone", "product" to "Smart watch", "level" to "\u2066" + "6" + "\u2069"), substring = true), timeoutMillis = 20_000)
        compose.onNodeWithTag("copilot-box").performTextInput("Call 99887766")
        compose.onNodeWithTag("copilot-send").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("copilot.contact")), timeoutMillis = 20_000)
        compose.onNodeWithTag("copilot-box").performTextClearance()
        compose.onNodeWithTag("copilot-box").performTextInput("How did sales go?")
        compose.onNodeWithTag("copilot-send").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("copilot.unavailable")), timeoutMillis = 20_000)
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/240-portal-copilot-asked-${language.code}.png")
        compose.onAllNodesWithText(app.t("copilot.newChat"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(20_000) { compose.onAllNodesWithText(app.t("copilot.unavailable")).fetchSemanticsNodes().isEmpty() }
    }

    @Test fun portalCopilotEn() = copilot(Language.EN)

    @Test fun portalCopilotAr() = copilot(Language.AR)

    /** NetLet's dashboard counts the accounts opened beside the customers who bought. */
    @Test fun portalDashboardNetletCountsAccounts() {
        val app = model(Language.EN, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin") }
        compose.waitUntilAtLeastOneExists(hasTestTag("dashboard-figures"), timeoutMillis = 20_000)
        swipeUntilComposed(app.t("dashboard.activityAccounts"))
        swipeUntilNearTop(app.t("dashboard.activityTitle"))
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/238-portal-dashboard-activity-en.png")
    }

    /** A rank that reads no money (HR on NetLet's team) is shown what waits and no figures. */
    @Test fun portalDashboardIsNotForARankWithoutMoney() {
        val app = model(Language.EN, variant = "hr")
        compose.setContent { NetLetApp(app, "portal?path=/admin") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.overviewIntro")), timeoutMillis = 20_000)
        compose.waitForIdle()
        assertEquals(0, compose.onAllNodes(hasTestTag("dashboard-figures")).fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText(app.t("dashboard.sales")).fetchSemanticsNodes().size)
    }

    /** The account names the store and opens its portal. */
    @Test fun theAccountOpensTheSellerPortal() {
        val app = model(Language.EN, variant = "shopper")
        compose.setContent { NetLetApp(app, "profile") }
        compose.waitUntilAtLeastOneExists(hasText("Acme Electronics", substring = true), timeoutMillis = 20_000)
        swipeUntilNearTop(app.t("seller.open"))
        compose.onNodeWithText(app.t("seller.open")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("dashboard.sales")), timeoutMillis = 20_000)
    }

    /**
     * The orders desk: the stages with their counts, an order opened in place
     * with where it goes and its lines, and a line moved along by its own button.
     */
    private fun deskOrder(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "portal?path=/admin/orders?view=toDo") }
        compose.waitUntilAtLeastOneExists(hasText("NL-20261020-8BG3E", substring = true), timeoutMillis = 20_000)
        // The row says what is in the order and who it goes to, before anybody opens it.
        compose.onNode(hasTestTag("desk-items") and hasText("Linen shirt", substring = true) and hasText("Wireless earbuds", substring = true), useUnmergedTree = true).assertExists()
        compose.onNode(hasTestTag("desk-goes-to") and hasText("Fahad", substring = true), useUnmergedTree = true).assertExists()
        compose.onAllNodesWithText("NL-20261020-8BG3E", substring = true)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.orderLines")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/45-portal-orders-${language.code}.png")
        // The opened order is one item of the list, composed whole, so its line's button is pressed where it is.
        compose.onAllNodesWithText(app.t("admin.moveToPreparing"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.fulfilmentSaved")), timeoutMillis = 20_000)
    }

    /**
     * The portal's menu says what waits behind each page and its groups fold:
     * Orders carries the desk's count in its name, Stock (a standing figure)
     * none; a folded group keeps the sum of what waits inside it, and the
     * choice is kept on the phone.
     */
    private fun portalMenu(language: Language) {
        val app = model(language, variant = "shopper")
        ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("netlet", Context.MODE_PRIVATE)
            .edit().remove(com.netlet.marketplace.model.PortalMenuBadges.FOLDED_KEY).apply()
        compose.setContent { NetLetApp(app, "portal?path=/admin") }
        compose.waitUntilAtLeastOneExists(hasTestTag("dashboard-figures"), timeoutMillis = 20_000)
        val group = hasTestTag("portal-menu-group-admin.navOrders")
        val orders = hasTestTag("portal-menu-/admin/orders")
        // The menu is the front page's last item, composed whole once it nears the screen.
        for (attempt in 1..25) {
            if (compose.onAllNodes(group).fetchSemanticsNodes().isNotEmpty()) break
            val height = compose.onRoot().fetchSemanticsNode().size.height
            compose.onRoot().performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.3f, durationMillis = 200) }
            compose.waitForIdle()
        }
        swipeUntilNearTop(group)
        compose.waitUntilAtLeastOneExists(orders, timeoutMillis = 20_000)
        fun said(matcher: androidx.compose.ui.test.SemanticsMatcher) =
            compose.onAllNodes(matcher)[0].fetchSemanticsNode().config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)?.joinToString(" ").orEmpty()
        val waiting = app.t("shell.waitingCount", "count" to 17)
        assertTrue("Orders says what waits: ${said(orders)}", said(orders).contains(waiting))
        assertTrue(said(orders).startsWith(app.t("admin.orders")))
        // A standing figure is not a queue: Stock carries no count.
        assertEquals("", said(hasTestTag("portal-menu-/admin/stock")))
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/267-portal-menu-${language.code}.png")

        // Folded, the group's rows go and its heading says the sum of what waits inside it.
        val inside = app.reference.portal.menu.first { it.label == "admin.navOrders" }.links.sumOf { link ->
            compose.onAllNodes(hasTestTag("portal-menu-${link.href}")).fetchSemanticsNodes().firstOrNull()
                ?.config?.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)?.joinToString(" ").orEmpty()
                .filter { it.isDigit() }.toIntOrNull() ?: 0
        }
        assertTrue("the group holds the orders to pack and more: $inside", inside >= 17)
        assertFalse(said(group).contains(app.t("shell.waitingCount", "count" to inside)))
        compose.onNode(group).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(20_000) { compose.onAllNodes(orders).fetchSemanticsNodes().isEmpty() }
        assertTrue("the folded group says what waits inside: ${said(group)}", said(group).contains(app.t("shell.waitingCount", "count" to inside)))
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/268-portal-menu-folded-${language.code}.png")
        val kept = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("netlet", Context.MODE_PRIVATE)
            .getString(com.netlet.marketplace.model.PortalMenuBadges.FOLDED_KEY, null)
        assertEquals("the choice is kept on the phone", setOf("admin.navOrders"), com.netlet.marketplace.model.PortalMenuBadges.parseFolded(kept.orEmpty()))

        // And opens again on a second press.
        compose.onNode(group).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(orders, timeoutMillis = 20_000)
        assertEquals("open, the heading is the group's name alone", app.t("admin.navOrders"), said(group))
    }

    @Test fun portalMenuEn() = portalMenu(Language.EN)

    @Test fun portalMenuAr() = portalMenu(Language.AR)

    /**
     * The bell in the portal's bar counts the unread notices and opens them:
     * each in the page's language, the unread ones tagged New, and Close
     * puts the list away.
     */
    private fun portalBell(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "portal?path=/admin/orders") }
        compose.waitUntilAtLeastOneExists(hasTestTag("portal-bell"), timeoutMillis = 20_000)
        val unread = app.t("notices.unread", "count" to 2)
        compose.waitUntil(20_000) {
            compose.onAllNodes(hasTestTag("portal-bell")).fetchSemanticsNodes().firstOrNull()
                ?.config?.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)?.joinToString(" ").orEmpty().contains(unread)
        }
        compose.onNodeWithTag("portal-bell").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasTestTag("portal-notices"), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasTestTag("portal-notice"), timeoutMillis = 20_000)
        assertEquals(3, compose.onAllNodes(hasTestTag("portal-notice")).fetchSemanticsNodes().size)
        compose.onAllNodesWithText(app.t("notices.new"))[0].assertExists()
        compose.onAllNodesWithText(app.t("notice.supportAnswered"), substring = true)[0].assertExists()
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/269-portal-notices-${language.code}.png")
        compose.onAllNodes(hasContentDescription(app.t("common.close")))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(20_000) { compose.onAllNodes(hasTestTag("portal-notices")).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithTag("portal-bell").assertExists()
    }

    @Test fun portalBellEn() = portalBell(Language.EN)

    @Test fun portalBellAr() = portalBell(Language.AR)

    /**
     * The products list: each product with its photo, status, price and stock,
     * how many there are, and — for an owner, once who is asking is known — the
     * way to choose several at once.
     */
    @Test fun portalProductsEn() = shoot("46-portal-products", Language.EN, "portal?path=/admin/products", "admin.bulkActions", variant = "shopper")

    @Test fun portalProductsAr() = shoot("46-portal-products", Language.AR, "portal?path=/admin/products", "admin.bulkActions", variant = "shopper")

    /**
     * The stock page: the shelf's states counted, what is low with its pace, and
     * a delivery received where the shelf stands.
     */
    private fun stockPage(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "portal?path=/admin/stock") }
        compose.waitUntilAtLeastOneExists(hasText("USB-C charger 65W", substring = true), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/47-portal-stock-${language.code}.png")
        val box = app.t("stock.receiveFor", "name" to "USB-C charger 65W")
        // The box is drawn for whoever may move stock, so it comes once who is asking has been read.
        compose.waitUntilAtLeastOneExists(hasContentDescription(box, substring = true), timeoutMillis = 20_000)
        compose.onAllNodesWithContentDescription(box, substring = true)[0].performTextInput("6")
        compose.onAllNodesWithText(app.t("stock.receive"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("stock.receivedNow", "count" to 6)), timeoutMillis = 20_000)
    }

    @Test fun portalStockEn() = stockPage(Language.EN)

    @Test fun portalStockAr() = stockPage(Language.AR)

    /**
     * The portal's search: the magnifier on a portal page opens it, and once
     * typing pauses the words find the store's own products and orders under
     * their kinds; a press opens the thing itself — here the product's editor.
     */
    private fun portalSearch(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "portal?path=/admin") }
        compose.waitUntilAtLeastOneExists(hasTestTag("portal-search-button"), timeoutMillis = 20_000)
        compose.onNodeWithTag("portal-search-button").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasTestTag("portal-search-field"), timeoutMillis = 20_000)
        compose.onNodeWithTag("portal-search-field").performTextInput("baby")
        val stroller = if (language == Language.AR) "عربة أطفال" else "Baby stroller"
        compose.waitUntilAtLeastOneExists(hasText(stroller, substring = true), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText("NL-20261129-GDW82", substring = true), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("portalSearch.section.order")), timeoutMillis = 20_000)
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/235-portal-search-${language.code}.png")
        compose.onNode(hasTestTag("portal-search-hit") and hasText(stroller, substring = true)).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.sectionDetails")), timeoutMillis = 20_000)
        assertEquals("the search put itself away", 0, compose.onAllNodes(hasTestTag("portal-search-field")).fetchSemanticsNodes().size)
    }

    @Test fun portalSearchEn() = portalSearch(Language.EN)

    @Test fun portalSearchAr() = portalSearch(Language.AR)

    /**
     * The product editor: a product pressed in the list opens it; a details
     * Save with the name emptied says why under the box and sends nothing,
     * and with the name back it saves; a variant's Save goes through.
     */
    private fun productEditor(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "portal?path=/admin/products") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.bulkActions")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(if (language == Language.AR) "سماعة بلوتوث" else "Bluetooth speaker", substring = true)[0]
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.sectionDetails")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/48-portal-editor-${language.code}.png")
        val name = compose.onAllNodesWithContentDescription(app.t("admin.fieldTitle"))[0]
        name.performTextClearance()
        compose.onAllNodesWithText(app.t("admin.save"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.newTitleRequired")), timeoutMillis = 20_000)
        name.performTextInput("Linen shirt")
        compose.onAllNodesWithText(app.t("admin.save"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.saved")), timeoutMillis = 20_000)
        assertEquals("the sentence leaves with the fix", 0, compose.onAllNodesWithText(app.t("admin.newTitleRequired")).fetchSemanticsNodes().size)
    }

    @Test fun portalEditorEn() = productEditor(Language.EN)

    @Test fun portalEditorAr() = productEditor(Language.AR)

    /** A variant opened in the editor: its prices, options and stock, saved and moved. */
    @Test fun portalEditorVariants() {
        val app = model(Language.EN, variant = "shopper")
        compose.setContent { NetLetApp(app, "portal?path=/admin/products/10") }
        // The details start open and fill the screen; folded, the sections under them are in reach.
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.sectionDetails")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("admin.sectionDetails"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        // The views card sits above the photos and the variants: they are a swipe away.
        swipeUntilComposed(app.t("admin.variants"))
        compose.onAllNodesWithText(app.t("admin.variants"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        swipeUntilComposed(app.t("admin.adjustStock"))
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/49-portal-variants-en.png")
        compose.onAllNodesWithText(app.t("admin.adjustStock"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.stockUpdated", "count" to 6)), timeoutMillis = 20_000)
    }

    /**
     * Warranty and installation in the editor: Save with a row left half done
     * says what is missing under each box and sends nothing; one installation
     * fee only; with a price and a length it saves.
     */
    private fun editorExtras(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "portal?path=/admin/products/10") }
        fun press(text: String) = compose.onAllNodesWithText(text)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.sectionDetails")), timeoutMillis = 20_000)
        press(app.t("admin.sectionDetails"))
        swipeUntilComposed(app.t("admin.addons"))
        press(app.t("admin.addons"))
        val addInstall = "+ " + app.t("admin.installAdd")
        swipeUntilComposed(addInstall)
        press(addInstall)
        compose.waitForIdle()
        assertEquals("one installation fee only", 0, compose.onAllNodesWithText(addInstall).fetchSemanticsNodes().size)
        press("+ " + app.t("admin.warrantyAdd"))
        // Half done: a free installation, and a plan with a price and no length. A row left blank would not be sent at all.
        compose.onAllNodesWithContentDescription(app.t("admin.addonPrice"))[0].performTextInput("0")
        compose.onAllNodesWithContentDescription(app.t("admin.addonPrice"))[1].performTextInput("4.500")
        swipeUntilComposed(app.t("admin.save"))
        press(app.t("admin.save"))
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.warrantyLengthProblem")), timeoutMillis = 20_000)
        assertEquals("the free installation is refused", 1, compose.onAllNodesWithText(app.t("admin.addonPriceProblem")).fetchSemanticsNodes().size)
        assertEquals("nothing was saved", 0, compose.onAllNodesWithText(app.t("admin.saved")).fetchSemanticsNodes().size)
        compose.onAllNodesWithContentDescription(app.t("admin.addonPrice"))[0].performTextReplacement("3.000")
        compose.onAllNodesWithContentDescription("${app.t("admin.warrantyLength")}: ${app.t("admin.warrantyLengthChoose")}")[0]
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        val year = app.addonRules.lengthWords(12, language)
        compose.waitUntilAtLeastOneExists(hasText(year), timeoutMillis = 20_000)
        compose.onAllNodesWithText(year).onLast().performClick()
        compose.waitUntilAtLeastOneExists(hasContentDescription("${app.t("admin.warrantyLength")}: $year"), timeoutMillis = 20_000)
        compose.waitUntil(20_000) { compose.onAllNodesWithText(app.t("admin.warrantyLengthProblem")).fetchSemanticsNodes().isEmpty() }
        swipeBackUntilComposed(app.t("admin.warrantyTitle"))
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/149-portal-extras-${language.code}.png")
        swipeUntilComposed(app.t("admin.save"))
        press(app.t("admin.save"))
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.saved")), timeoutMillis = 20_000)
        assertEquals("the sentences leave with the fix", 0, compose.onAllNodesWithText(app.t("admin.addonPriceProblem")).fetchSemanticsNodes().size)
    }

    @Test fun portalEditorExtrasEn() = editorExtras(Language.EN)

    @Test fun portalEditorExtrasAr() = editorExtras(Language.AR)

    /**
     * Delivery and the specification rows on a recorded handbag in Style:
     * its band, size and asks shown as saved, the bag's own rows after the
     * department's once its Type names Bags, a row the schema does not know
     * kept and said, and Save sending the rows; New or refurbished saves as
     * it is chosen.
     */
    private fun editorShipping(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "portal?path=/admin/products/12") }
        fun press(text: String) = compose.onAllNodesWithText(text)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.sectionDetails")), timeoutMillis = 20_000)
        press(app.t("admin.sectionDetails"))
        compose.waitUntilAtLeastOneExists(hasText(app.t("refurbished.conditionRefurbished")), timeoutMillis = 20_000)
        press(app.t("refurbished.conditionRefurbished"))
        compose.waitUntilAtLeastOneExists(hasText(app.t("refurbished.movedToRefurbished")), timeoutMillis = 20_000)
        swipeUntilComposed(app.t("admin.sectionShipping"))
        press(app.t("admin.sectionShipping"))
        compose.waitUntilAtLeastOneExists(hasContentDescription("${app.t("admin.fieldDeliverySpeedProduct")}: ${app.t("speed.two_to_four")}"), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasContentDescription("${app.t("admin.fieldSizeClass")}: ${app.t("size.small")}"), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.needsVehicle", "vehicle" to app.t("vehicle.bike"))), timeoutMillis = 20_000)
        val style = app.reference.editor.attributeSchema["style"]!!
        val type = style.first { it.key == "type" }
        compose.waitUntilAtLeastOneExists(hasContentDescription("${type.shown(language)}: ${type.shownOption("Bags", language)}"), timeoutMillis = 20_000)
        // The bag's own rows follow the department's: its colour is asked, already filled.
        val colour = app.reference.editor.subcategorySchema["style"]!!["bags"]!!.first { it.key == "colour" }
        compose.waitUntilAtLeastOneExists(hasContentDescription(colour.shown(language)), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.specificationsKept", "rows" to app.list(listOf("\u2068Strap\u2069")))), timeoutMillis = 20_000)
        swipeUntilNearTop(app.t("admin.specifications"))
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/241-portal-editor-shipping-${language.code}.png")
        val material = style.first { it.key == "material" }
        compose.onAllNodesWithContentDescription(material.shown(language))[0].performTextReplacement("Suede")
        swipeUntilComposed(app.t("admin.save"))
        compose.onAllNodesWithText(app.t("admin.save"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.saved")), timeoutMillis = 20_000)
    }

    @Test fun portalEditorShippingEn() = editorShipping(Language.EN)

    @Test fun portalEditorShippingAr() = editorShipping(Language.AR)

    /**
     * A size chart started on a product with no sizes: Save with the size
     * unnamed says so under the chart and saves nothing; with a size and its
     * range typed it saves.
     */
    private fun editorSizeChart(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "portal?path=/admin/products/12") }
        fun press(text: String) = compose.onAllNodesWithText(text)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.sectionDetails")), timeoutMillis = 20_000)
        press(app.t("admin.sectionDetails"))
        swipeUntilComposed(app.t("admin.sectionSizes"))
        press(app.t("admin.sectionSizes"))
        val add = "+ " + app.t("sizeGuide.add")
        compose.waitUntilAtLeastOneExists(hasText(add), timeoutMillis = 20_000)
        press(add)
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("sizeGuide.size")), timeoutMillis = 20_000)
        swipeUntilComposed(app.t("admin.save"))
        press(app.t("admin.save"))
        compose.waitUntilAtLeastOneExists(hasText(app.t("sizeGuide.badSize")), timeoutMillis = 20_000)
        assertEquals("nothing was saved", 0, compose.onAllNodesWithText(app.t("sizeGuide.saved")).fetchSemanticsNodes().size)
        compose.onAllNodesWithContentDescription(app.t("sizeGuide.size"))[0].performTextInput("M")
        val chest = app.t(com.netlet.marketplace.model.measureLabelKey("chest"))
        compose.onAllNodesWithContentDescription(app.t("sizeGuide.from", "measure" to chest, "size" to "M"))[0].performTextInput("92")
        compose.onAllNodesWithContentDescription(app.t("sizeGuide.to", "measure" to chest, "size" to "M"))[0].performTextInput("97")
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/242-portal-editor-sizes-${language.code}.png")
        press(app.t("admin.save"))
        compose.waitUntilAtLeastOneExists(hasText(app.t("sizeGuide.saved")), timeoutMillis = 20_000)
    }

    @Test fun portalEditorSizeChartEn() = editorSizeChart(Language.EN)

    @Test fun portalEditorSizeChartAr() = editorSizeChart(Language.AR)

    /**
     * As a store's owner: tax is said and left to NetLet; the product offered
     * to affiliates at a rate; a proposal NetLet declined said with its note, a
     * figure of nothing refused under its box, then a proposal sent; and
     * deleting, which says what goes with it and wants the product's name.
     */
    private fun editorStoreMoney(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "portal?path=/admin/products/12") }
        fun press(text: String) = compose.onAllNodesWithText(text)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.sectionDetails")), timeoutMillis = 20_000)
        press(app.t("admin.sectionDetails"))
        swipeUntilComposed(app.t("tax.editorTitle"))
        press(app.t("tax.editorTitle"))
        compose.waitUntilAtLeastOneExists(hasText(app.t("tax.editorNetLetOnly")), timeoutMillis = 20_000)
        assertEquals(0, compose.onAllNodesWithText(app.t("admin.productCommission")).fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText(app.t("admin.sectionStore")).fetchSemanticsNodes().size)
        swipeUntilComposed(app.t("admin.productAffiliates"))
        press(app.t("admin.productAffiliates"))
        swipeUntilComposed(app.t("admin.affiliateOffer"))
        press(app.t("admin.affiliateOffer"))
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("admin.affiliateStoreRate")), timeoutMillis = 20_000)
        compose.onAllNodesWithContentDescription(app.t("admin.affiliateStoreRate"))[0].performTextReplacement("25")
        compose.waitUntilAtLeastOneExists(hasText(app.t("affiliate.badRate")), timeoutMillis = 20_000)
        compose.onAllNodesWithContentDescription(app.t("admin.affiliateStoreRate"))[0].performTextReplacement("٥")
        compose.waitUntilDoesNotExist(hasText(app.t("affiliate.badRate")), timeoutMillis = 20_000)
        press(app.t("admin.save"))
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.affiliateOffered")), timeoutMillis = 20_000)
        swipeUntilComposed(app.t("commission.proposeTitle"))
        press(app.t("commission.proposeTitle"))
        compose.waitUntilAtLeastOneExists(hasText(app.t("commission.lastDeclined", "figure" to app.t("commission.figurePercent", "rate" to "8")), substring = true), timeoutMillis = 20_000)
        swipeUntilComposed(app.t("commission.send"))
        press(app.t("commission.send"))
        compose.waitUntilAtLeastOneExists(hasText(app.t("commission.oneFigure")), timeoutMillis = 20_000)
        compose.onAllNodesWithContentDescription(app.t("sell.commissionRate"))[0].performTextReplacement("8")
        compose.onAllNodesWithContentDescription(app.t("sell.commissionWhy"))[0].performTextReplacement("We sell a lot of these bags.")
        swipeUntilNearTop(app.t("commission.proposeTitle"))
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/243-portal-editor-propose-${language.code}.png")
        press(app.t("commission.send"))
        compose.waitUntilAtLeastOneExists(hasText(app.t("commission.proposed")), timeoutMillis = 20_000)
        swipeUntilComposed(app.t("admin.deleteSectionNote"))
        compose.onAllNodesWithText(app.t("admin.deleteProduct")).fetchSemanticsNodes().let { assertTrue(it.size >= 2) }
        compose.onAllNodesWithText(app.t("admin.deleteProduct"))[1].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.deleteGoesWith")), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.deleteOpenOrders", "count" to "1")), timeoutMillis = 20_000)
        swipeUntilComposed(app.t("admin.deleteConfirm"))
        compose.onAllNodesWithContentDescription(app.t("admin.deleteTypeName"))[0].performTextReplacement("Leather bag")
        press(app.t("admin.deleteConfirm"))
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.deleteTypeName")), timeoutMillis = 20_000)
        assertEquals(0, compose.onAllNodesWithText(app.t("admin.deleted", "title" to "\u2068Leather handbag\u2069")).fetchSemanticsNodes().size)
        swipeUntilNearTop(app.t("admin.deleteGoesWith"))
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/244-portal-editor-delete-${language.code}.png")
        compose.onAllNodesWithContentDescription(app.t("admin.deleteTypeName"))[0].performTextReplacement(" leather HANDBAG ")
        swipeUntilComposed(app.t("admin.deleteConfirm"))
        press(app.t("admin.deleteConfirm"))
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.deleted", "title" to "\u2068Leather handbag\u2069")), timeoutMillis = 20_000)
    }

    @Test fun portalEditorStoreMoneyEn() = editorStoreMoney(Language.EN)

    @Test fun portalEditorStoreMoneyAr() = editorStoreMoney(Language.AR)

    /**
     * As NetLet: the tax marked not taxed, the product's own rate refused over
     * a hundred and saved at 12.5, and the product handed to another store
     * after the question saying what goes with it.
     */
    private fun editorNetLetMoney(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/products/12") }
        fun press(text: String) = compose.onAllNodesWithText(text)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.sectionDetails")), timeoutMillis = 20_000)
        press(app.t("admin.sectionDetails"))
        swipeUntilComposed(app.t("tax.editorTitle"))
        press(app.t("tax.editorTitle"))
        compose.waitUntilAtLeastOneExists(hasText(app.t("tax.choiceLabel")), timeoutMillis = 20_000)
        press(app.t("tax.choiceExempt"))
        swipeUntilComposed(app.t("tax.choiceFollow"))
        compose.onAllNodesWithText(app.t("admin.save"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("tax.saved")), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("tax.editorMarked")), timeoutMillis = 20_000)
        assertEquals(0, compose.onAllNodesWithText(app.t("commission.proposeTitle")).fetchSemanticsNodes().size)
        swipeUntilComposed(app.t("admin.productCommission"))
        press(app.t("admin.productCommission"))
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("admin.commissionPercent")), timeoutMillis = 20_000)
        compose.onAllNodesWithContentDescription(app.t("admin.commissionPercent"))[0].performTextReplacement("150")
        swipeUntilComposed(app.t("admin.commissionPercentHint"))
        val saves = compose.onAllNodesWithText(app.t("admin.save")).fetchSemanticsNodes().size
        compose.onAllNodesWithText(app.t("admin.save"))[saves - 1].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.commissionPercentInvalid")), timeoutMillis = 20_000)
        compose.onAllNodesWithContentDescription(app.t("admin.commissionPercent"))[0].performTextReplacement("١٢٫٥")
        compose.onAllNodesWithText(app.t("admin.save"))[compose.onAllNodesWithText(app.t("admin.save")).fetchSemanticsNodes().size - 1]
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.saved")), timeoutMillis = 20_000)
        swipeUntilComposed(app.t("admin.sectionStore"))
        press(app.t("admin.sectionStore"))
        val dar = "\u2068" + (if (language == Language.AR) "دار البيت" else "Dar Home") + "\u2069"
        compose.waitUntilAtLeastOneExists(hasContentDescription("${app.t("admin.moveTo")}: —"), timeoutMillis = 20_000)
        compose.onAllNodes(hasContentDescription("${app.t("admin.moveTo")}: —"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(dar), timeoutMillis = 20_000)
        compose.onAllNodesWithText(dar)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        swipeUntilNearTop(app.t("admin.sectionStore"))
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/245-portal-editor-store-${language.code}.png")
        compose.onAllNodesWithText(app.t("admin.moveButton"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.moveTitle", "title" to "\u2068Leather handbag\u2069", "store" to dar)), timeoutMillis = 20_000)
        val moves = compose.onAllNodesWithText(app.t("admin.moveButton")).fetchSemanticsNodes().size
        compose.onAllNodesWithText(app.t("admin.moveButton"))[moves - 1].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.moved", "store" to "\u2068Dar Home\u2069")), timeoutMillis = 20_000)
    }

    /**
     * The editor's views card and its catalogues, as the store: the
     * handbag's views over the month; its four catalogues with where each
     * stands and NetLet's reason for the one turned down; Upload with
     * nothing chosen says so, a file that is not a PDF is refused as it is
     * chosen, a title with a phone number is said under its box, and a PDF
     * goes up and waits for NetLet; Remove asks first.
     */
    private fun editorCatalogues(language: Language) {
        val app = model(language, variant = "shopper")
        val pdf = ApplicationProvider.getApplicationContext<Context>().assets.open("demo.catalogue.pdf").use { it.readBytes() }
        var picks = 0
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(
                com.netlet.marketplace.ui.portal.LocalCataloguePick provides {
                    picks += 1
                    if (picks == 1) com.netlet.marketplace.ui.portal.ChosenFile("notes.pdf", "application/pdf", "hello".toByteArray())
                    else com.netlet.marketplace.ui.portal.ChosenFile("Care guide.pdf", "application/pdf", pdf)
                },
            ) { NetLetApp(app, "portal?path=/admin/products/12") }
        }
        fun press(text: String) = compose.onAllNodesWithText(text)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        // The details open as the editor does; folded, the views card is in reach.
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.sectionDetails")), timeoutMillis = 20_000)
        press(app.t("admin.sectionDetails"))
        swipeUntilComposed(app.t("views.cardTitle"))
        compose.waitUntilAtLeastOneExists(hasText("270"), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("views.demandNotBuying")), timeoutMillis = 20_000)
        swipeUntilNearTop(app.t("views.cardTitle"))
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/247-portal-editor-views-${language.code}.png")
        swipeUntilComposed(app.t("catalogue.heading"))
        press(app.t("catalogue.heading"))
        compose.waitUntilAtLeastOneExists(hasText(app.t("catalogue.waitsForReview")), timeoutMillis = 20_000)
        val manual = if (language == Language.AR) "دليل الاستخدام" else "User manual"
        compose.waitUntilAtLeastOneExists(hasText(manual, substring = true), timeoutMillis = 20_000)
        swipeUntilComposed(app.t("catalogue.upload"))
        press(app.t("catalogue.upload"))
        compose.waitUntilAtLeastOneExists(hasText(app.t("catalogue.chooseFirst"), substring = true), timeoutMillis = 20_000)
        val choose = hasContentDescription("${app.t("catalogue.fileLabel")}: ${app.t("storeDocs.chooseFile")}")
        compose.onAllNodes(choose)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("catalogue.notPdf"), substring = true), timeoutMillis = 20_000)
        compose.onAllNodes(choose)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText("Care guide.pdf", substring = true), timeoutMillis = 20_000)
        compose.onAllNodesWithContentDescription(app.t("catalogue.titleLabel"))[0].performTextReplacement("Call 99887766")
        press(app.t("catalogue.upload"))
        compose.waitUntilAtLeastOneExists(hasText(app.t("catalogue.offPlatform")), timeoutMillis = 20_000)
        compose.onAllNodesWithContentDescription(app.t("catalogue.titleLabel"))[0].performTextReplacement("Care and cleaning")
        swipeUntilNearTop(app.t("catalogue.fileLabel"))
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/246-portal-editor-catalogues-${language.code}.png")
        press(app.t("catalogue.upload"))
        compose.waitUntil(20_000) { app.toastText == app.t("catalogue.uploadedPending") }
        swipeUntilComposed(app.t("catalogue.remove"))
        press(app.t("catalogue.remove"))
        compose.waitUntilAtLeastOneExists(hasText(app.t("catalogue.removeTitle")), timeoutMillis = 20_000)
        press(app.t("catalogue.removeConfirm"))
        compose.waitUntil(20_000) { app.toastText == app.t("catalogue.removed") }
    }

    @Test fun portalEditorCataloguesEn() = editorCatalogues(Language.EN)

    @Test fun portalEditorCataloguesAr() = editorCatalogues(Language.AR)

    /**
     * NetLet's review queue ends on the catalogues stores put under their
     * products: declining one with no reason says why under its box and
     * sends nothing, then a reason turns it down.
     */
    private fun reviewCatalogues(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/review") }
        compose.waitUntilAtLeastOneExists(hasText("Laptop stand", substring = true), timeoutMillis = 20_000)
        swipeUntilComposed(app.t("catalogue.waitingHeading"))
        val care = if (language == Language.AR) "العناية والتنظيف" else "Care and cleaning"
        compose.waitUntilAtLeastOneExists(hasText(care, substring = true), timeoutMillis = 20_000)
        swipeUntilComposed(app.t("catalogue.approve"))
        val decline = app.t("catalogue.decline")
        val last = { compose.onAllNodesWithText(decline).fetchSemanticsNodes().size - 1 }
        compose.onAllNodesWithText(decline)[last()].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("catalogue.needNote")), timeoutMillis = 20_000)
        compose.onAllNodesWithContentDescription(app.t("catalogue.noteLabel"))[0].performTextReplacement("The brochure names another shop.")
        compose.waitUntilDoesNotExist(hasText(app.t("catalogue.needNote")), timeoutMillis = 20_000)
        swipeUntilNearTop(app.t("catalogue.waitingHeading"))
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/248-portal-review-catalogues-${language.code}.png")
        compose.onAllNodesWithText(decline)[last()].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(20_000) { app.toastText == app.t("catalogue.declined") }
    }

    @Test fun portalReviewCataloguesEn() = reviewCatalogues(Language.EN)

    @Test fun portalReviewCataloguesAr() = reviewCatalogues(Language.AR)

    @Test fun portalEditorNetLetMoneyEn() = editorNetLetMoney(Language.EN)

    @Test fun portalEditorNetLetMoneyAr() = editorNetLetMoney(Language.AR)

    /**
     * A maker's images into the editor's photos (3.1.10, 3.3.4): Find with no
     * address says why under the box and reads nothing; "Find it for me"
     * lists the pages a search read, and one pressed lists the images the
     * page declares, each previewed through NetLet; one chosen opens "Which
     * version should go on the product?" with the photo as found, fixed
     * (trimmed and squared on its own sheet) and NetLet AI's square copy,
     * chosen when it comes; Fixed says what was done; Add stores it.
     */
    private fun editorMakerPhotos(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "portal?path=/admin/products/10") }
        fun press(text: String) = compose.onAllNodesWithText(text)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.sectionDetails")), timeoutMillis = 20_000)
        press(app.t("admin.sectionDetails"))
        swipeUntilComposed(app.t("admin.images"))
        press(app.t("admin.images"))
        swipeUntilComposed(app.t("manufacturer.open"))
        press(app.t("manufacturer.open"))
        compose.waitUntilAtLeastOneExists(hasTestTag("maker-images"), timeoutMillis = 20_000)
        press(app.t("manufacturer.find"))
        compose.waitUntilAtLeastOneExists(hasText(app.t("manufacturer.needUrl")), timeoutMillis = 10_000)
        assertEquals("nothing was read", 0, compose.onAllNodesWithTag("maker-candidate").fetchSemanticsNodes().size)
        compose.waitUntilAtLeastOneExists(hasText(app.t("manufacturer.search")), timeoutMillis = 10_000)
        press(app.t("manufacturer.search"))
        compose.waitUntilAtLeastOneExists(hasText(app.t("manufacturer.searchResults")), timeoutMillis = 10_000)
        press("Brass desk lamp — Maker Example")
        compose.waitUntilAtLeastOneExists(hasText(app.t("manufacturer.foundSome", "count" to 3)), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("manufacturer.previewAlt", "n" to 1)), timeoutMillis = 20_000)
        assertEquals("the address the search found is in the box", 1,
            compose.onAllNodes(hasText("https://maker.example/products/desk-lamp", substring = true)).fetchSemanticsNodes().size.coerceAtMost(1))
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/256-maker-images-${language.code}.png")
        compose.onAllNodesWithText(app.t("manufacturer.use"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasTestTag("photo-choice"), timeoutMillis = 20_000)
        // NetLet AI's square copy is asked for at once and chosen when it comes.
        compose.waitUntilAtLeastOneExists(hasText(app.t("media.useAi")), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("media.aiNote")), timeoutMillis = 20_000)
        compose.onNodeWithText(app.t("media.useOriginal")).assertExists()
        compose.onNodeWithText(app.t("media.useFixed")).assertExists()
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/257-photo-choice-${language.code}.png")
        press(app.t("media.useFixed"))
        compose.waitUntilAtLeastOneExists(hasText(app.t("media.fixTrimmed"), substring = true), timeoutMillis = 10_000)
        compose.onNode(hasText(app.t("media.fixSquared"), substring = true)).assertExists()
        compose.onNodeWithTag("photo-choice-add").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("media.uploaded")), timeoutMillis = 20_000)
        compose.waitUntil(20_000) { compose.onAllNodesWithTag("photo-choice").fetchSemanticsNodes().isEmpty() }
    }

    /**
     * A sheet opened from a section of the editor stays open however the page
     * behind it moves. The views card loading late once pushed Photos off the
     * screen while the maker's sheet was up, and the lazy list let the section
     * go, the sheet with it. The page is jumped to its end here, as that did.
     */
    @Test fun aSheetOpenedFromTheEditorStaysOpenWhenThePageMoves() {
        val app = model(Language.EN, variant = "shopper")
        compose.setContent { NetLetApp(app, "portal?path=/admin/products/10") }
        fun press(text: String) = compose.onAllNodesWithText(text)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.sectionDetails")), timeoutMillis = 20_000)
        press(app.t("admin.sectionDetails"))
        swipeUntilComposed(app.t("admin.images"))
        press(app.t("admin.images"))
        swipeUntilComposed(app.t("manufacturer.open"))
        press(app.t("manufacturer.open"))
        compose.waitUntilAtLeastOneExists(hasTestTag("maker-images"), timeoutMillis = 20_000)
        // Back to the top, where the views card above it leaves Photos below the
        // screen: where the late answer's growth had left it.
        compose.onAllNodes(androidx.compose.ui.test.hasScrollToKeyAction())[0].performScrollToKey("details")
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        assertEquals("the maker's sheet is still open", 1, compose.onAllNodesWithTag("maker-images").fetchSemanticsNodes().size)
    }

    @Test fun portalEditorMakerPhotosEn() = editorMakerPhotos(Language.EN)

    @Test fun portalEditorMakerPhotosAr() = editorMakerPhotos(Language.AR)

    /** Swipes up until a node with these words is composed: a lazy list draws only what is near the screen. */
    /** The other way: toward the page's top, until [text] is drawn. */
    private fun swipeBackUntilComposed(text: String) {
        repeat(25) {
            if (compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()) return
            val height = compose.onRoot().fetchSemanticsNode().size.height
            compose.onRoot().performTouchInput { swipeDown(startY = height * 0.3f, endY = height * 0.75f) }
            compose.waitForIdle()
        }
        compose.waitUntilAtLeastOneExists(hasText(text), timeoutMillis = 5_000)
    }

    /** Swipe up until something a matcher finds is composed: a member's button named by its words, say. */
    private fun swipeUntilFound(matcher: androidx.compose.ui.test.SemanticsMatcher) {
        repeat(25) {
            if (compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()) return
            val height = compose.onRoot().fetchSemanticsNode().size.height
            compose.onRoot().performTouchInput { swipeUp(startY = height * 0.75f, endY = height * 0.3f) }
            compose.waitForIdle()
        }
    }

    private fun swipeUntilComposed(text: String) {
        repeat(25) {
            if (compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()) return
            val height = compose.onRoot().fetchSemanticsNode().size.height
            compose.onRoot().performTouchInput { swipeUp(startY = height * 0.75f, endY = height * 0.3f) }
            compose.waitForIdle()
        }
    }

    /**
     * Adding a product: Create with nothing typed says what is missing under
     * each box and sends nothing; with a name in both languages and a price
     * it creates a draft, says so, and opens the editor on it.
     */
    private fun newProduct(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "portal?path=/admin/products/new") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.newStepBasics")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/50-portal-new-product-${language.code}.png")
        swipeUntilComposed(app.t("admin.newCreateDraft"))
        compose.onAllNodesWithText(app.t("admin.newCreateDraft"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.newFixMany", "count" to 3)), timeoutMillis = 20_000)
        // Back to the top, where the boxes are.
        repeat(25) {
            if (compose.onAllNodesWithContentDescription(app.t("admin.newTitle")).fetchSemanticsNodes().isNotEmpty()) return@repeat
            val height = compose.onRoot().fetchSemanticsNode().size.height
            compose.onRoot().performTouchInput { swipeDown(startY = height * 0.3f, endY = height * 0.75f) }
            compose.waitForIdle()
        }
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.newTitleRequired")), timeoutMillis = 20_000)
        compose.onAllNodesWithContentDescription(app.t("admin.newTitle"))[0].performTextInput("Brass table lamp")
        compose.onAllNodesWithContentDescription(app.t("admin.newTitleAr"))[0].performTextInput("مصباح طاولة نحاسي")
        swipeUntilComposed(app.t("admin.newPrice"))
        compose.onAllNodesWithContentDescription(app.t("admin.newPrice"))[0].performTextInput("12.500")
        swipeUntilComposed(app.t("admin.newCreateDraft"))
        compose.onAllNodesWithText(app.t("admin.newCreateDraft"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        // Made: the editor opens on it.
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.sectionDetails")), timeoutMillis = 20_000)
    }

    @Test fun portalNewProductEn() = newProduct(Language.EN)

    @Test fun portalNewProductAr() = newProduct(Language.AR)

    /** The catalogue route's answer, written over several lines as a server may. */
    private val catalogAnswer = """
        {
          "ok": true,
          "data": {
            "title": { "en": "Galaxy A55 phone", "ar": "هاتف جالكسي A55" },
            "description": { "en": "A phone with a bright screen.", "ar": "هاتف بشاشة ساطعة." },
            "department": "electronics",
            "tags": ["phone", "samsung"],
            "attributes": [{ "key": "storage", "value": "256" }, { "key": "warranty", "value": "One year" }],
            "missing": ["ram"],
            "seo": { "title": "Galaxy A55", "description": "A bright screen" }
          }
        }
    """.trimIndent().lines()

    /**
     * "Generate with AI" on the new-product form: Generate with nothing to go
     * on says so and asks nothing; with notes it asks the gateway with a token
     * for the store, shows the draft whole and labelled, and "Use this draft"
     * fills the names, the warranty and the rows; "Draft with AI" beside the
     * Arabic name fills it from its own answer.
     */
    private fun newProductGenerate(language: Language) {
        val app = model(language, variant = "generate")
        val gateway = StandInGateway(catalogAnswer)
        app.chatLines = gateway
        compose.setContent { NetLetApp(app, "portal?path=/admin/products/new") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.genHeading")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onAllNodesWithText(app.t("admin.genGenerate"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.genNeedInput")), timeoutMillis = 20_000)
        assertTrue("nothing was asked", gateway.asked.isEmpty())
        compose.onAllNodesWithContentDescription(app.t("admin.genNotes"))[0].performTextInput("Samsung Galaxy A55, 256 GB, one-year warranty")
        compose.onAllNodesWithText(app.t("admin.genGenerate"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.genDraftHeading")), timeoutMillis = 20_000)
        val asked = gateway.asked.single()
        assertTrue(asked, asked.contains("Samsung Galaxy A55, 256 GB") && asked.contains("\"department\":null") && asked.contains("\"locale\":\"${language.code}\""))
        compose.onAllNodesWithText(app.t("admin.genDraftNote"))[0].assertExists()
        compose.onAllNodesWithText("Galaxy A55 phone")[0].assertExists()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/252-new-product-generated-${language.code}.png")
        swipeUntilComposed(app.t("admin.genUse"))
        compose.onAllNodesWithText(app.t("admin.genUse"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.genApplied")), timeoutMillis = 20_000)
        // The boxes hold the draft now: the names and the warranty.
        swipeUntilComposed(app.t("admin.newStepBasics"))
        compose.waitUntilAtLeastOneExists(hasText("Galaxy A55 phone"), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText("One year"), timeoutMillis = 20_000)
        // The Arabic name's own draft replaces it.
        compose.onAllNodesWithText(app.t("admin.arabicDraft"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText("مصباح طاولة نحاسي"), timeoutMillis = 20_000)
        // The drafted row is under the description, the warranty not among them.
        swipeUntilComposed(app.t("admin.newSpecs"))
        val storage = app.reference.editor.attributeSchema["electronics"]!!.first { it.key == "storage" }.shown(language)
        compose.waitUntilAtLeastOneExists(hasText(storage, substring = true), timeoutMillis = 20_000)
        compose.onAllNodesWithText("256")[0].assertExists()
        swipeUntilNearTop(app.t("admin.newSpecs"))
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/253-new-product-rows-${language.code}.png")
    }

    @Test fun newProductGenerateEn() = newProductGenerate(Language.EN)

    @Test fun newProductGenerateAr() = newProductGenerate(Language.AR)

    /** With no model the form is the form: no card, no Arabic draft. */
    @Test fun newProductWithoutAModelHasNoDraftCard() {
        val app = model(Language.EN, variant = "shopper")
        compose.setContent { NetLetApp(app, "portal?path=/admin/products/new") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.newStepBasics")), timeoutMillis = 20_000)
        compose.waitForIdle()
        assertEquals(0, compose.onAllNodesWithText(app.t("admin.genHeading")).fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText(app.t("admin.arabicDraft")).fetchSemanticsNodes().size)
    }

    /**
     * The returns desk: each request with only the acts the server offers. A
     * decline pressed over an empty reason says why under the box and sends
     * nothing; approving goes to NetLet for a store; Receive asks first.
     */
    private fun returnsDesk(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "portal?path=/admin/returns") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.returnsAiRead"), substring = true), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/51-portal-returns-${language.code}.png")
        val decline = app.t("admin.returnsProposeDecline")
        compose.onAllNodesWithText(decline)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("admin.returnsDeclineWhy")), timeoutMillis = 20_000)
        // The second "decline" is the one under the reason's box.
        compose.onAllNodesWithText(decline)[1].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.returnsNeedReason")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("admin.returnsProposeApprove"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.returnsSentToNetlet")), timeoutMillis = 20_000)
        swipeUntilComposed(app.t("admin.returnsReceiveRefund"))
        compose.onAllNodesWithText(app.t("admin.returnsReceiveRefund"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.returnsConfirmBody"), substring = true), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/52-portal-returns-receive-${language.code}.png")
    }

    @Test fun portalReturnsEn() = returnsDesk(Language.EN)

    @Test fun portalReturnsAr() = returnsDesk(Language.AR)

    /**
     * Price requests: Send pressed over no price says why under the box and
     * sends nothing, then a price answers it; the carts tab refuses a price at
     * or over the listed one under its box, then sends one below it.
     */
    private fun priceRequestsDesk(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "portal?path=/admin/offers") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.offersStoreOpen")), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.offersAnswerPrice")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/53-portal-offers-${language.code}.png")
        val send = app.t("admin.offersSend")
        compose.onAllNodesWithText(send)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.offersNeedPrice")), timeoutMillis = 20_000)
        // An Arabic keyboard's digits are read as the price.
        compose.onAllNodesWithContentDescription(app.t("admin.offersAnswerPrice"))[0].performTextInput("٢٠")
        compose.onAllNodesWithText(send)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.saved")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("admin.offersViewCarts"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.cartsSend")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/54-portal-carts-${language.code}.png")
        val price = compose.onAllNodesWithContentDescription(app.t("admin.cartsPrice"))[0]
        price.performTextInput("8.750")
        compose.onAllNodesWithText(app.t("admin.cartsSend"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("offers.storePriceRange")), timeoutMillis = 20_000)
        price.performTextClearance()
        price.performTextInput("7.500")
        compose.onAllNodesWithText(app.t("admin.cartsSend"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.cartsSent")), timeoutMillis = 20_000)
    }

    @Test fun portalOffersEn() = priceRequestsDesk(Language.EN)

    @Test fun portalOffersAr() = priceRequestsDesk(Language.AR)

    /** Payouts as a store sees them: what is ready, when the rest comes due, and what was sent. */
    @Test fun portalPayoutsEn() = shoot("55-portal-payouts", Language.EN, "portal?path=/admin/payouts", "admin.payoutsDue", variant = "shopper")

    @Test fun portalPayoutsAr() = shoot("55-portal-payouts", Language.AR, "portal?path=/admin/payouts", "admin.payoutsDue", variant = "shopper")

    /**
     * Payouts as NetLet sees them: a transfer waiting to be sent asks for the
     * bank's reference under its box before anything moves, and preparing a
     * store's payout asks first.
     */
    private fun payoutsAsNetLet(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/payouts") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.payoutsWaiting")), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.payoutPrepare")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/56-portal-payouts-netlet-${language.code}.png")
        compose.onAllNodesWithText(app.t("admin.payoutPrepare"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.payoutPrepareBody")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("common.cancel"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
        swipeUntilComposed(app.t("admin.payoutMarkSent"))
        compose.onAllNodesWithText(app.t("admin.payoutMarkSent"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.payoutNeedReference")), timeoutMillis = 20_000)
        assertEquals("nothing is asked before the reference is typed", 0, compose.onAllNodesWithText(app.t("admin.payoutMarkSentBody", "reference" to "")).fetchSemanticsNodes().size)
    }

    @Test fun portalPayoutsNetLetEn() = payoutsAsNetLet(Language.EN)

    @Test fun portalPayoutsNetLetAr() = payoutsAsNetLet(Language.AR)

    /**
     * A store whose payout account just changed: its batch says until when
     * payouts wait, and NetLet is offered no Prepare for it (`payoutHold.ts`).
     */
    private fun payoutHeld(language: Language) {
        val app = model(language, variant = "payoutheld")
        compose.setContent { NetLetApp(app, "portal?path=/admin/payouts") }
        compose.waitUntilAtLeastOneExists(hasTestTag("payout-held"), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/263-payout-held-${language.code}.png")
        assertEquals("a held store is not prepared", 0, compose.onAllNodesWithText(app.t("admin.payoutPrepare")).fetchSemanticsNodes().size)
    }

    @Test fun payoutHeldEn() = payoutHeld(Language.EN)

    @Test fun payoutHeldAr() = payoutHeld(Language.AR)

    /**
     * A new payout account on a store's page asks whoever saves it to say it
     * is them, and Save with nothing typed says so under the box and sends
     * nothing; the old account asks nothing.
     */
    private fun ibanConfirm(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/vendors/2") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.sectionProfile")), timeoutMillis = 20_000)
        compose.waitForIdle()
        swipeUntilComposed(app.t("admin.payoutIban"))
        assertEquals("the store's own account asks nothing", 0, compose.onAllNodesWithTag("store-iban-confirm").fetchSemanticsNodes().size)
        compose.onAllNodesWithContentDescription(app.t("admin.payoutIban"))[0].performTextReplacement("KW05NBOK0000000000001234560202")
        compose.waitUntilAtLeastOneExists(hasTestTag("store-iban-confirm"), timeoutMillis = 20_000)
        compose.waitForIdle()
        // One swipe brings the box under the IBAN into view for the picture.
        val height = compose.onRoot().fetchSemanticsNode().size.height
        compose.onRoot().performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.35f) }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/264-iban-confirm-${language.code}.png")
        val saves = compose.onAllNodesWithText(app.t("admin.save"))
        // The payouts section's Save is the one right after the box.
        // Read unclipped: a node below the screen's foot reads 0 in its clipped bounds.
        val boxTop = compose.onAllNodesWithTag("store-iban-confirm")[0].fetchSemanticsNode().positionInRoot.y
        val payoutsSave = saves.fetchSemanticsNodes().indexOfFirst { node -> node.positionInRoot.y > boxTop }
        saves[payoutsSave].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("payout.confirmNeeded")), timeoutMillis = 20_000)
    }

    @Test fun ibanConfirmEn() = ibanConfirm(Language.EN)

    @Test fun ibanConfirmAr() = ibanConfirm(Language.AR)

    /**
     * The codes desk: Save with nothing typed says what the code and its value
     * need under their boxes, and sends nothing. A store makes codes on its own
     * products; NetLet sees every code and the gift cards too.
     */
    private fun codesDesk(language: Language, variant: String, shot: String) {
        val app = model(language, variant = variant)
        compose.setContent { NetLetApp(app, "portal?path=/admin/promotions") }
        // Who is asking arrives after the page opens: NetLet's title once it is known.
        compose.waitUntilAtLeastOneExists(hasText(app.t(if (variant == "admin") "admin.promotions" else "admin.codeOwnTitle")), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.codeSave")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/$shot-${language.code}.png")
        compose.onAllNodesWithText(app.t("admin.codeSave"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.codeNeedCode")), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.codeNeedValue")), timeoutMillis = 20_000)
        assertEquals("nothing was saved", 0, compose.onAllNodesWithText(app.t("admin.codeSaved")).fetchSemanticsNodes().size)
        swipeUntilComposed("\u2066WELCOME10\u2069")
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/$shot-list-${language.code}.png")
        // Edit puts the code back in the form, its last day said as a day, never as the server's "2026-12-31".
        compose.onAllNodesWithText(app.t("admin.codeEdit"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
        // The form is above the list, which may have scrolled it away: back up to it.
        val lastDay = com.netlet.marketplace.ui.account.shopDay("2026-12-31", language)
        swipeBackUntilComposed(app.t("admin.codeEditing", "code" to "\u2066WELCOME10\u2069"))
        swipeUntilComposed(lastDay)
        assertTrue("the last day said as a day", compose.onAllNodesWithText(lastDay).fetchSemanticsNodes().isNotEmpty())
        assertEquals("never the server's form", 0, compose.onAllNodesWithText("2026-12-31").fetchSemanticsNodes().size)
    }

    @Test fun portalCodesEn() = codesDesk(Language.EN, "shopper", "57-portal-codes")

    @Test fun portalCodesAr() = codesDesk(Language.AR, "shopper", "57-portal-codes")

    @Test fun portalCodesNetLetEn() {
        codesDesk(Language.EN, "admin", "58-portal-codes-netlet")
        swipeUntilComposed("\u2066NL96VWXDAM8MZE4CAF\u2069")
    }

    @Test fun portalCodesNetLetAr() = codesDesk(Language.AR, "admin", "58-portal-codes-netlet")

    /**
     * The store's team: an owner sees each person with their rank to change
     * and a way to remove them, a phone-only account named by its number;
     * removing asks first, and Cancel keeps them.
     */
    private fun storeTeam(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "portal?path=/admin/team") }
        compose.waitUntilAtLeastOneExists(hasText("\u2068Dalal Al-Ali\u2069"), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.you")), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText("\u2066+965 6611 2233\u2069"), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/59-portal-team-${language.code}.png")
        val remove = "${app.t("admin.remove")}: Dalal Al-Ali"
        compose.onAllNodes(androidx.compose.ui.test.hasContentDescription(remove))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.removeMemberBody")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("common.cancel"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
        assertEquals("Cancel keeps them", 0, compose.onAllNodesWithText(app.t("admin.removeMemberBody")).fetchSemanticsNodes().size)
        assertTrue(compose.onAllNodesWithText("\u2068Dalal Al-Ali\u2069").fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun portalTeamEn() = storeTeam(Language.EN)

    @Test fun portalTeamAr() = storeTeam(Language.AR)

    /** An administrator belongs to no store: the page says where each store's people are. */
    @Test fun portalTeamAsNetLet() = shoot("60-portal-team-netlet", Language.EN, "portal?path=/admin/team", "admin.teamAdminNote", variant = "admin")

    /**
     * The store's ways to pay: turning every way off and pressing Save says a
     * store keeps one at least, sends nothing, and warns that with cash off
     * nobody can pay yet.
     */
    private fun storePayments(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "portal?path=/admin/payment-methods") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("storePay.method.knet")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/61-portal-payments-${language.code}.png")
        listOf("cod", "knet", "card").forEach { method ->
            compose.onAllNodesWithText(app.t("storePay.method.$method"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            compose.waitForIdle()
        }
        compose.waitUntilAtLeastOneExists(hasText(app.t("storePay.cashOffWarning")), timeoutMillis = 20_000)
        swipeUntilComposed(app.t("admin.save"))
        compose.onAllNodesWithText(app.t("admin.save"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("storePay.needOne")), timeoutMillis = 20_000)
        assertEquals("nothing was saved", 0, compose.onAllNodesWithText(app.t("storePay.saved")).fetchSemanticsNodes().size)
    }

    @Test fun portalPaymentsEn() = storePayments(Language.EN)

    @Test fun portalPaymentsAr() = storePayments(Language.AR)

    /** An administrator belongs to no store: each store's ways are on its own page. */
    @Test fun portalPaymentsAsNetLet() = shoot("62-portal-payments-netlet", Language.EN, "portal?path=/admin/payment-methods", "storePay.adminElsewhere", variant = "admin")

    /**
     * The store's documents: each paper with where its last day stands (an
     * expired permit said, and the attention line over the list); Upload with
     * nothing chosen says what is missing under each box and sends nothing;
     * Remove asks first, and Cancel keeps the paper.
     */
    private fun storeDocuments(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "portal?path=/admin/store-documents") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("storeDocs.attention")), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText("\u2068Trade licence 2026\u2069"), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/63-portal-documents-${language.code}.png")
        val expired = app.t("storeDocs.expired", "date" to com.netlet.marketplace.ui.account.shopDay("2026-10-30", language))
        swipeUntilComposed(expired)
        val removeName = app.t("storeDocs.removeNamed", "name" to "Trade licence 2026")
        swipeBackUntilComposed("\u2068Trade licence 2026\u2069")
        compose.onAllNodes(androidx.compose.ui.test.hasContentDescription(removeName))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("storeDocs.removeTitle")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("common.cancel"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
        assertEquals("Cancel keeps it", 0, compose.onAllNodesWithText(app.t("storeDocs.removeTitle")).fetchSemanticsNodes().size)
        swipeUntilComposed(app.t("storeDocs.upload"))
        compose.onAllNodesWithText(app.t("storeDocs.upload"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("storeDocs.needFile")), timeoutMillis = 20_000)
        swipeBackUntilComposed(app.t("storeDocs.chooseKind"))
        assertEquals("nothing went up", 0, compose.onAllNodesWithText(app.t("storeDocs.uploaded")).fetchSemanticsNodes().size)
    }

    @Test fun portalDocumentsEn() = storeDocuments(Language.EN)

    @Test fun portalDocumentsAr() = storeDocuments(Language.AR)

    /** An administrator belongs to no store: each store's papers are on its own page. */
    @Test fun portalDocumentsAsNetLet() = shoot("64-portal-documents-netlet", Language.EN, "portal?path=/admin/store-documents", "storeDocs.adminNote", variant = "admin")

    /**
     * How often a store's products were opened: the four figures, the line, the
     * app or the website, where they came from, and every product with its
     * demand; the attention sort puts what is looked at and not bought first.
     */
    private fun productViews(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "portal?path=/admin/views") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("views.trendTitle")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/65-portal-views-${language.code}.png")
        val watch = if (language == Language.AR) "\u2068ساعة ذكية\u2069" else "\u2068Smart watch\u2069"
        swipeUntilComposed(watch)
        compose.onAllNodesWithText(app.t("views.sortAttention"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
        val console = if (language == Language.AR) "\u2068جهاز ألعاب\u2069" else "\u2068Gaming console\u2069"
        swipeBackUntilComposed(console)
        val top = { text: String -> compose.onAllNodesWithText(text)[0].fetchSemanticsNode().positionInRoot.y }
        assertTrue("looked at and not bought comes before the watch", top(console) < top(watch))
        compose.onRoot().captureRoboImage("build/shots/66-portal-views-products-${language.code}.png")
    }

    @Test fun portalViewsEn() = productViews(Language.EN)

    @Test fun portalViewsAr() = productViews(Language.AR)

    /** NetLet sees every store's together, each product naming its store. */
    @Test fun portalViewsAsNetLet() = shoot("67-portal-views-netlet", Language.EN, "portal?path=/admin/views", "views.trendTitle", variant = "admin")

    /**
     * Sets sold together: the builder says what a set still needs only once
     * Save is pressed, and a set another store made with this store's coffee
     * maker waits on its answer — a decline with no words says why under its
     * box and declines nothing.
     */
    private fun bundles(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "portal?path=/admin/bundles") }
        compose.waitUntilAtLeastOneExists(hasText("\u2068Cosy morning set\u2069"), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/68-portal-bundles-${language.code}.png")
        // The store's own item in the other store's set, with its price inside the set.
        val coffee = if (language == Language.AR) "\u2068صانعة قهوة\u2069" else "\u2068Coffee maker\u2069"
        swipeUntilComposed(app.t("admin.bundleWaitingOnYou"))
        assertTrue("its own item is named", compose.onAllNodes(hasText(coffee, substring = true)).fetchSemanticsNodes().isNotEmpty())
        assertTrue("its share is said", compose.onAllNodes(hasText(app.t("admin.bundleYourShare", "price" to app.money(com.netlet.marketplace.core.Money(22_000)), "share" to app.money(com.netlet.marketplace.core.Money(20_253))))).fetchSemanticsNodes().isNotEmpty())
        swipeBackUntilComposed(app.t("admin.bundleSave"))
        compose.onAllNodesWithText(app.t("admin.bundleSave"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.bundleNeedName")), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("bundle.tooFew")), timeoutMillis = 20_000)
        assertEquals("nothing was saved", 0, compose.onAllNodesWithText(app.t("admin.bundleSaved")).fetchSemanticsNodes().size)
        swipeUntilComposed(app.t("admin.bundleWaitingOnYou"))
        compose.onAllNodesWithText(app.t("admin.bundleDecline"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        // The store's words are asked on the card itself.
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.bundleDeclineNote")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("admin.bundleDecline"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("bundle.declineNeedsNote")), timeoutMillis = 20_000)
        assertEquals("nothing was declined", 0, compose.onAllNodesWithText(app.t("admin.bundleYouDeclined")).fetchSemanticsNodes().size)
        compose.onRoot().captureRoboImage("build/shots/69-portal-bundles-decline-${language.code}.png")
    }

    @Test fun portalBundlesEn() = bundles(Language.EN)

    @Test fun portalBundlesAr() = bundles(Language.AR)

    /** NetLet's list across stores: Acme Home's set with Gadget Hub's coffee maker, which Gadget Hub agreed to. */
    @Test fun portalBundlesAsNetLet() = shoot("70-portal-bundles-netlet", Language.EN, "portal?path=/admin/bundles", "admin.bundleAllAgreed", variant = "admin")

    /**
     * A spreadsheet read on the phone: each refused row named with its line,
     * a department filled from the words tagged as a guess, the rows as they
     * will be made, and Create. No system file picker can hand a file to a
     * test, so the page is given one already read.
     */
    private fun importSheet(language: Language) {
        val app = model(language, variant = "shopper")
        val sheet = "Name,Price,Qty,SKU\nBrass lamp,24.500,12,LAMP-01\n,3.000,1,\nKettle,free,1,\nWireless headphones,19.900,4,\n"
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(
                com.netlet.marketplace.app.LocalApp provides app,
                androidx.compose.ui.platform.LocalLayoutDirection provides if (language.isRightToLeft) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr,
            ) {
                val nav = androidx.navigation.compose.rememberNavController()
                val go = androidx.compose.runtime.remember(nav) { com.netlet.marketplace.ui.Go(nav) }
                androidx.compose.runtime.LaunchedEffect(Unit) {
                    app.session.restore()
                    app.refreshSeller()
                }
                com.netlet.marketplace.ui.portal.PortalImport(go, preread = "products.csv" to sheet)
            }
        }
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.importSummary", "rows" to 2, "problems" to 2)), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.importCreate", "count" to 2)), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/71-portal-import-${language.code}.png")
        swipeUntilComposed(app.t("admin.importPreview"))
        assertTrue("a refused row is named by its line", compose.onAllNodes(hasText("${app.t("admin.importLine", "line" to 3)} · ${app.t("bulk.noTitle")}")).fetchSemanticsNodes().isNotEmpty())
        assertTrue("the headphones are filed by their words, as a guess", compose.onAllNodes(hasText(app.t("admin.importGuessTag"), substring = true)).fetchSemanticsNodes().isNotEmpty())
        compose.onRoot().captureRoboImage("build/shots/72-portal-import-check-${language.code}.png")
    }

    @Test fun portalImportEn() = importSheet(Language.EN)

    @Test fun portalImportAr() = importSheet(Language.AR)

    /**
     * The warranty desk: a claim waiting with the shopper's words; Decline
     * pressed with no reason says why under its box and sends nothing, then a
     * reason declines it. Accept offers the remedies and says a replacement
     * becomes a return.
     */
    private fun warrantyDesk(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "portal?path=/admin/warranty") }
        compose.waitUntilAtLeastOneExists(hasText("4K monitor", substring = true), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText("The screen flickers", substring = true), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/73-portal-warranty-${language.code}.png")
        val accept = app.t("warranty.deskAccept")
        compose.onAllNodesWithText(accept)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("warranty.deskReplace")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("warranty.deskReplace"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("warranty.deskBecomesReturn")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/74-portal-warranty-accept-${language.code}.png")
        compose.onAllNodesWithText(app.t("claims.cancel"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        val decline = app.t("warranty.deskDecline")
        compose.waitUntilAtLeastOneExists(hasText(decline), timeoutMillis = 20_000)
        compose.onAllNodesWithText(decline)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("warranty.deskWhy")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(decline)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("warranty.needsReason")), timeoutMillis = 20_000)
        compose.onAllNodesWithContentDescription(app.t("warranty.deskWhy"))[0].performTextInput("Water damage is not covered")
        compose.waitUntilDoesNotExist(hasText(app.t("warranty.needsReason")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(decline)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("warranty.deskSaved")), timeoutMillis = 20_000)
    }

    @Test fun portalWarrantyEn() = warrantyDesk(Language.EN)

    @Test fun portalWarrantyAr() = warrantyDesk(Language.AR)

    /**
     * Damage claims as NetLet: what each company owes, the company's
     * account of the crushed box, an award over the claim said under its box
     * before anything is asked, then a fair one asked once and decided.
     */
    private fun claimsDesk(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/claims") }
        compose.waitUntilAtLeastOneExists(hasText("The box arrived crushed", substring = true), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.claimsLedger")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/75-portal-claims-${language.code}.png")
        val award = compose.onAllNodesWithContentDescription(app.t("admin.claimsAwardLabel"))[0]
        award.performTextClearance()
        award.performTextInput("50")
        val accept = app.t("admin.claimsAccept")
        compose.onAllNodesWithText(accept)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("claims.overValue")), timeoutMillis = 20_000)
        award.performTextClearance()
        award.performTextInput("10")
        compose.onAllNodesWithText(accept)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.claimsConfirmBody")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("admin.claimsAcceptShort"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.claimsDecided")), timeoutMillis = 20_000)
    }

    @Test fun portalClaimsEn() = claimsDesk(Language.EN)

    @Test fun portalClaimsAr() = claimsDesk(Language.AR)

    /** A store's own claims: who filed each and against whom, with nothing to decide. */
    @Test fun portalClaimsAsAStore() = shoot("76-portal-claims-store", Language.EN, "portal?path=/admin/claims", "admin.claimsFiledBy.shopper", variant = "shopper")

    /**
     * The review queue as NetLet: four listings waiting with what the checks
     * found; sending one back with no note says why under its box and sends
     * nothing, then a note sends it back.
     */
    private fun reviewQueue(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/review") }
        compose.waitUntilAtLeastOneExists(hasText("Laptop stand", substring = true), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.flagNoCategory"), substring = true), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.reviewWaiting", "count" to 4)), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/77-portal-review-${language.code}.png")
        val reject = app.t("admin.reject")
        compose.onAllNodesWithText(reject)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.reviewNeedNote")), timeoutMillis = 20_000)
        compose.onAllNodesWithContentDescription(app.t("admin.reviewNote"))[0].performTextInput("Add the stand's height and what it is made of.")
        compose.waitUntilDoesNotExist(hasText(app.t("admin.reviewNeedNote")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(reject)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.saved")), timeoutMillis = 20_000)
    }

    @Test fun portalReviewEn() = reviewQueue(Language.EN)

    @Test fun portalReviewAr() = reviewQueue(Language.AR)

    /**
     * The commission desk as NetLet: a store's proposal against what it is
     * charged now; declining with no reason says why under its box and sends
     * nothing, then a reason declines it. A store's rate over 100% is said
     * under its box with Save and nothing is sent.
     */
    private fun commissionDesk(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/commission") }
        compose.waitUntilAtLeastOneExists(hasText("Our margins on electronics are thin", substring = true), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/78-portal-commission-${language.code}.png")
        val decline = app.t("commission.decline")
        compose.onAllNodesWithText(decline)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("commission.declineBody")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(decline)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("commission.needNote")), timeoutMillis = 20_000)
        compose.onAllNodesWithContentDescription(app.t("commission.declineNote"))[0].performTextInput("Your sales do not cover a lower rate yet.")
        compose.waitUntilDoesNotExist(hasText(app.t("commission.needNote")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(decline)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("commission.declinedDone")), timeoutMillis = 20_000)
        swipeUntilComposed(app.t("commission.storesTitle"))
        swipeUntilNearTop(app.t("commission.storesTitle"))
        val percent = compose.onAllNodesWithContentDescription(app.t("admin.commissionPercent"))[0]
        percent.performTextClearance()
        percent.performTextInput("150")
        compose.onAllNodesWithText(app.t("admin.save"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("commission.badPercent")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/79-portal-commission-rates-${language.code}.png")
        percent.performTextClearance()
        percent.performTextInput("9.5")
        compose.onAllNodesWithText(app.t("admin.save"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.saved")), timeoutMillis = 20_000)
    }

    @Test fun portalCommissionEn() = commissionDesk(Language.EN)

    @Test fun portalCommissionAr() = commissionDesk(Language.AR)

    /**
     * NetLet's help inbox and one conversation: the conversations waiting
     * first, a row opening the conversation with the shopper's words and the
     * automatic answer said from its keys; Send with nothing typed says so
     * under the box and sends nothing, then a reply is sent and the
     * conversation is marked resolved.
     */
    private fun supportDesk(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/support") }
        compose.waitUntilAtLeastOneExists(hasText("NL-20261002-3WQ6P", substring = true), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("support.unreadStaff")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/80-portal-support-${language.code}.png")
        compose.onAllNodes(hasText("NL-20261002-3WQ6P", substring = true))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText("هل يمكن أن يصل طلبي قبل الخميس؟", substring = true), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("support.automaticSent")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/81-portal-support-thread-${language.code}.png")
        swipeUntilComposed(app.t("support.send"))
        swipeUntilNearTop(app.t("support.send"))
        compose.onAllNodesWithText(app.t("support.send"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("support.empty")), timeoutMillis = 20_000)
        compose.onAllNodesWithContentDescription(app.t("support.replyAsNetlet"))[0].performTextInput("Yes, the evening works. We will tell the driver.")
        compose.onAllNodesWithText(app.t("support.send"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("support.sent")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("support.resolve"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("support.resolvedToast")), timeoutMillis = 20_000)
    }

    @Test fun portalSupportEn() = supportDesk(Language.EN)

    @Test fun portalSupportAr() = supportDesk(Language.AR)

    /**
     * The finance panel as NetLet: net, NetLet's cut and what the sellers are
     * owed, by seller and by month; and a cash-out marked paid behind its
     * question.
     */
    private fun financeDesk(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/finance") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.financeBySeller")), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.financeTakeRate", "rate" to "11.9")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/82-portal-finance-${language.code}.png")
        swipeUntilComposed(app.t("admin.markPaid"))
        swipeUntilNearTop(app.t("admin.markPaid"))
        compose.onAllNodesWithText(app.t("admin.markPaid"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.markPaidBody")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("admin.markPaid")).fetchSemanticsNodes().size.let { assertTrue("the question's own button", it >= 2) }
        compose.onAllNodesWithText(app.t("admin.markPaid")).onLast().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.markPaidDone")), timeoutMillis = 20_000)
    }

    @Test fun portalFinanceEn() = financeDesk(Language.EN)

    @Test fun portalFinanceAr() = financeDesk(Language.AR)

    /**
     * The order's invoice opens from its order: the document in both
     * languages, dated in both calendars, with its check's QR code.
     */
    private fun invoiceFromOrder(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "order/NL-20261001-J7MWY") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("cart.subtotal"), substring = true), timeoutMillis = 20_000)
        val row = app.t("invoice.invoiceNumber", "number" to "\u2066INV-2026-000002\u2069")
        swipeUntilComposed(row)
        swipeUntilNearTop(row)
        compose.onNodeWithText(row).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("invoice.verifyCode"), substring = true), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/83-invoice-${language.code}.png")
        assertTrue("dated by Umm al-Qura", compose.onAllNodesWithText("1448", substring = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun invoiceEn() = invoiceFromOrder(Language.EN)

    @Test fun invoiceAr() = invoiceFromOrder(Language.AR)

    /** Anybody holding the paper checks it, signed in or not. */
    @Test fun invoiceVerifyEn() = shoot("84-invoice-verify", Language.EN, "invoice-verify/INV-2026-000002?code=NJXXRZ7GE8", "invoice.verifyYes")

    @Test fun invoiceVerifyAr() = shoot("84-invoice-verify", Language.AR, "invoice-verify/INV-2026-000002?code=NJXXRZ7GE8", "invoice.verifyYes")

    /** NetLet's list of every invoice and credit note, a row opening its document. */
    private fun invoicesDesk(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/invoices") }
        compose.waitUntilAtLeastOneExists(hasText("CRN-2026-000003", substring = true), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/85-portal-invoices-${language.code}.png")
        assertTrue("a credit note is taken away", compose.onAllNodesWithText("−", substring = true).fetchSemanticsNodes().isNotEmpty())
        compose.onAllNodesWithText("INV-2026-000006", substring = true)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("invoice.verifyCode"), substring = true), timeoutMillis = 20_000)
    }

    @Test fun portalInvoicesEn() = invoicesDesk(Language.EN)

    @Test fun portalInvoicesAr() = invoicesDesk(Language.AR)

    /**
     * The invoice as a PDF: one file with pages, made on the phone. Robolectric
     * has no PDF writer behind `PdfDocument` (its first page throws "document is
     * closed!"), so on the JVM this is skipped rather than passed, and the file
     * is first seen on a phone.
     */
    @Test fun theInvoiceIsAPdf() {
        val writes = runCatching { android.graphics.pdf.PdfDocument().run { finishPage(startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(10, 10, 1).create())); close() } }.isSuccess
        org.junit.Assume.assumeTrue("PdfDocument writes nothing under Robolectric", writes)
        val app = model(Language.AR, variant = "shopper")
        val record = kotlinx.coroutines.runBlocking { app.client.call(com.netlet.marketplace.net.InvoiceApi.get, com.netlet.marketplace.net.InvoiceApi.Number("INV-2026-000002")) }
        val bytes = com.netlet.marketplace.ui.account.InvoicePdf.write(app, record, "https://netlet.net/invoices/verify/INV-2026-000002?code=NJXXRZ7GE8")
        assertTrue("a PDF", bytes != null && String(bytes.copyOfRange(0, 5)) == "%PDF-")
    }

    /**
     * The audit trail as NetLet: the acts in the page's words with who did
     * them, and what the sellers changed, marked as read.
     */
    private fun auditTrail(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/audit") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("action.guide.setStatus")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/86-portal-audit-${language.code}.png")
        assertTrue("draft to live, in words", compose.onAllNodesWithText(app.t("status.published"), substring = true).fetchSemanticsNodes().isNotEmpty())
        compose.onAllNodesWithText(app.t("admin.sellerChanges"), substring = true)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText("Desk lamp", substring = true), timeoutMillis = 20_000)
        compose.onNodeWithText(app.t("admin.auditMarkSeen")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
        assertTrue("marking it read did not fail", compose.onAllNodesWithText(app.t("admin.saveFailed")).fetchSemanticsNodes().isEmpty())
    }

    @Test fun portalAuditEn() = auditTrail(Language.EN)

    @Test fun portalAuditAr() = auditTrail(Language.AR)

    /**
     * The switchboard as NetLet: a switch turned off after its question, and
     * the return window held to whole days in its range, then saved.
     */
    private fun switchboard(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/features") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("features.groupSearch")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/87-portal-features-${language.code}.png")
        compose.onNodeWithContentDescription(app.t("features.ai")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("features.confirmTitle", "name" to app.t("features.ai"))), timeoutMillis = 20_000)
        compose.onNodeWithText(app.t("features.turnOff")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("features.turnedOff", "name" to app.t("features.ai"))), timeoutMillis = 20_000)
        val window = app.t("returns.windowDaysLabel")
        swipeUntilComposed(window)
        swipeUntilNearTop(window)
        val box = compose.onAllNodesWithContentDescription(window)[0]
        box.performTextClearance()
        box.performTextInput("200")
        compose.onAllNodesWithText(app.t("admin.save"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("settings.badDays")), timeoutMillis = 20_000)
        box.performTextClearance()
        box.performTextInput("21")
        compose.onAllNodesWithText(app.t("admin.save"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("settings.savedDays")), timeoutMillis = 20_000)
    }

    @Test fun portalFeaturesEn() = switchboard(Language.EN)

    @Test fun portalFeaturesAr() = switchboard(Language.AR)

    /** The standing orders desk: both kinds counted, and Run due now says what it did. */
    private fun standingOrders(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/subscriptions") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("subscriptions.runNow")), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("auto.adminRunNow")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/88-portal-standing-${language.code}.png")
        compose.onNodeWithText(app.t("subscriptions.runNow")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("subscriptions.ran", "placed" to 0, "outOfStock" to 0, "paused" to 0)), timeoutMillis = 20_000)
    }

    @Test fun portalStandingOrdersEn() = standingOrders(Language.EN)

    @Test fun portalStandingOrdersAr() = standingOrders(Language.AR)

    /**
     * People: everybody with an account. Add with nothing typed says what is
     * missing under each box and sends nothing; Make administrator asks first,
     * and saying yes saves it.
     */
    private fun people(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/people") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.peopleCount", "count" to 5)), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.addToVendor")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/89-portal-people-${language.code}.png")
        compose.onAllNodesWithText(app.t("admin.addMember"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.accountRequired")), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.formNeedStore")), timeoutMillis = 20_000)
        assertEquals("nothing was saved", 0, compose.onAllNodesWithText(app.t("admin.saved")).fetchSemanticsNodes().size)
        swipeUntilComposed(app.t("admin.makeAdmin"))
        compose.onAllNodesWithText(app.t("admin.makeAdmin"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.makeAdminBody")), timeoutMillis = 20_000)
        compose.onNode(hasText(app.t("admin.makeAdmin")) and hasAnyAncestor(isDialog())).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.saved")), timeoutMillis = 20_000)
    }

    @Test fun portalPeopleEn() = people(Language.EN)

    @Test fun portalPeopleAr() = people(Language.AR)

    /**
     * Membership: Grant with nothing typed says what is missing and sends
     * nothing; a price that is not whole points is said under its box; End
     * asks first, and saying yes ends it.
     */
    private fun membership(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/membership") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("membership.reportMembers")), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("membership.grantTitle")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/90-portal-membership-${language.code}.png")
        compose.onAllNodesWithText(app.t("membership.grant"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.accountRequired")), timeoutMillis = 20_000)
        swipeUntilComposed(app.t("membership.pointsPriceTitle"))
        compose.onAllNodesWithContentDescription(app.t("membership.pointsPriceLabel"))[0].performTextReplacement("12.5")
        swipeUntilComposed(app.t("membership.pointsPriceHint"))
        compose.onAllNodesWithText(app.t("admin.save")).let { it[it.fetchSemanticsNodes().size - 1] }.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("membership.badPrice")), timeoutMillis = 20_000)
        assertEquals("nothing was saved", 0, compose.onAllNodesWithText(app.t("admin.saved")).fetchSemanticsNodes().size)
        swipeUntilComposed(app.t("membership.end"))
        compose.onAllNodesWithText(app.t("membership.end"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("membership.endBody")), timeoutMillis = 20_000)
        compose.onNode(hasText(app.t("membership.end")) and hasAnyAncestor(isDialog())).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("membership.ended")), timeoutMillis = 20_000)
    }

    @Test fun portalMembershipEn() = membership(Language.EN)

    @Test fun portalMembershipAr() = membership(Language.AR)

    /**
     * Affiliates: every member with the states counted; Members narrows the
     * list, and letting in an application left waiting says it is saved.
     */
    private fun affiliates(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/affiliates") }
        compose.waitUntilAtLeastOneExists(hasText("Noura's picks", substring = true), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText("${app.t("admin.statusAll")} 3"), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/91-portal-affiliates-${language.code}.png")
        compose.onAllNodesWithText("${app.t("affiliate.statusPending")} 1")[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        swipeUntilComposed(app.t("admin.affiliateApprove"))
        compose.onAllNodesWithText(app.t("admin.affiliateApprove"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.affiliateSaved")), timeoutMillis = 20_000)
    }

    @Test fun portalAffiliatesEn() = affiliates(Language.EN)

    @Test fun portalAffiliatesAr() = affiliates(Language.AR)

    /**
     * Fraud watch opens on the review waiting for a person; publishing it says
     * so, and the newest reviews show what was noticed in words, hidden with
     * a reason asked under the review.
     */
    private fun fraudWatch(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/fraud") }
        compose.waitUntilAtLeastOneExists(hasText("Worth it for photo editing", substring = true), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/92-portal-fraud-${language.code}.png")
        compose.onAllNodesWithText(app.t("review.publish"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("review.publishedToast")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("fraud.tabReviews"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("fraud.newAccountReview", "hours" to 47), substring = true), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("fraud.hide"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("fraud.hideBody")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("fraud.hide")).let { it[it.fetchSemanticsNodes().size - 1] }.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("fraud.hiddenDone")), timeoutMillis = 20_000)
    }

    @Test fun portalFraudEn() = fraudWatch(Language.EN)

    @Test fun portalFraudAr() = fraudWatch(Language.AR)

    /**
     * The applications desk: NetLet's waiting application with two papers
     * undecided, so approving waits and says why; Reject over no reason says
     * so under the box; a paper accepted says so.
     */
    private fun applications(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/applications") }
        compose.waitUntilAtLeastOneExists(hasText("Bahar Fabrics", substring = true), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.applicationDocsWaiting", "count" to "2")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/93-portal-applications-${language.code}.png")
        swipeUntilComposed(app.t("admin.applicationReject"))
        // In Arabic a paper's Reject and the application's are one word; the application's is the card's last.
        compose.onAllNodesWithText(app.t("admin.applicationReject")).let { it[it.fetchSemanticsNodes().size - 1] }
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.applicationNeedReason")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("documents.accept"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("documents.accepted")), timeoutMillis = 20_000)
    }

    @Test fun portalApplicationsEn() = applications(Language.EN)

    @Test fun portalApplicationsAr() = applications(Language.AR)

    /**
     * The stores desk: every store with its counts, one opened onto its page
     * with its figures; a section saved with its name emptied says so under
     * the box and saves nothing.
     */
    private fun stores(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/vendors") }
        val name = if (language == Language.AR) "أكمي للإلكترونيات" else "Acme Electronics"
        compose.waitUntilAtLeastOneExists(hasText(name, substring = true), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/94-portal-stores-${language.code}.png")
        compose.onAllNodesWithText(name, substring = true)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.sectionProfile")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/95-portal-store-${language.code}.png")
        compose.onAllNodesWithContentDescription(app.t("admin.storeName"))[0].performTextReplacement("")
        swipeUntilComposed(app.t("admin.save"))
        compose.onAllNodesWithText(app.t("admin.save"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.storeNeedName")), timeoutMillis = 20_000)
    }

    @Test fun portalStoresEn() = stores(Language.EN)

    @Test fun portalStoresAr() = stores(Language.AR)

    /** Opening a store: Create with nothing filled in says what each box needs under it, and opens nothing. */
    @Test fun portalNewStore() {
        val app = model(Language.EN, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/vendors/new") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.newStoreIntro")), timeoutMillis = 20_000)
        swipeUntilComposed(app.t("admin.createStore"))
        compose.onAllNodesWithText(app.t("admin.createStore")).let { it[it.fetchSemanticsNodes().size - 1] }
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.storeNeedName")), timeoutMillis = 20_000)
    }

    /**
     * NetLet's fulfilment desk: the pick list, the shipments to count in and
     * what is held; a count emptied says what it needs under the lines and
     * records nothing.
     */
    private fun fulfilment(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/fulfilment") }
        compose.waitUntilAtLeastOneExists(hasText("NL-20261004-YF4QB", substring = true), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/96-portal-fulfilment-${language.code}.png")
        swipeUntilComposed(app.t("fulfilment.recordCount"))
        compose.onAllNodesWithContentDescription(app.t("fulfilment.countFor", "item" to ""), substring = true)[0].performTextReplacement("")
        compose.onAllNodesWithText(app.t("fulfilment.recordCount"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("fulfilment.needCounts", "max" to com.netlet.marketplace.ui.account.countText(app.reference.portal.inboundMaxUnits))), timeoutMillis = 20_000)
    }

    @Test fun portalFulfilmentEn() = fulfilment(Language.EN)

    @Test fun portalFulfilmentAr() = fulfilment(Language.AR)

    /** A store's side: Send this shipment with nothing on it says so, and sends nothing. */
    @Test fun portalFulfilmentStore() {
        val app = model(Language.EN, variant = "shopper")
        compose.setContent { NetLetApp(app, "portal?path=/admin/fulfilment") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("fulfilment.sendTitle")), timeoutMillis = 20_000)
        // The options a store could send are found before anything is typed; a pre-order says it cannot go.
        compose.waitUntilAtLeastOneExists(hasText(app.t("fulfilment.blockedPreorder"), substring = true), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/97-portal-fulfilment-store-en.png")
        swipeUntilComposed(app.t("fulfilment.announce"))
        compose.onAllNodesWithText(app.t("fulfilment.announce"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("fulfilment.noLines")), timeoutMillis = 20_000)
    }

    /**
     * Paid placements as NetLet: the banner waiting for a look comes first,
     * with the store's permit beside it, and turning it down asks for words
     * the store reads before anything is sent.
     */
    private fun placements(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/ads") }
        compose.waitUntilAtLeastOneExists(hasText("Coffee the way you like it"), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText("Brighter evenings, half the bill"), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/98-portal-placements-${language.code}.png")
        val reject = app.t("ads.bannerReject")
        compose.onAllNodesWithText(reject)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("ads.bannerRejectReason")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(reject)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("ads.bannerNeedsNote")), timeoutMillis = 20_000)
    }

    @Test fun portalPlacementsEn() = placements(Language.EN)

    @Test fun portalPlacementsAr() = placements(Language.AR)

    /** A store's side: a product chosen opens the calendar and the cost, and Book asks first with the total. */
    @Test fun portalPlacementsStore() {
        val app = model(Language.EN, variant = "shopper")
        compose.setContent { NetLetApp(app, "portal?path=/admin/ads") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("ads.bookTitle")), timeoutMillis = 20_000)
        swipeUntilComposed(app.t("ads.calendarPickProduct"))
        compose.onAllNodesWithContentDescription(app.t("ads.product") + ":", substring = true)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText("Bluetooth speaker", substring = true), timeoutMillis = 20_000)
        compose.onAllNodesWithText("Bluetooth speaker", substring = true).let { it[it.fetchSemanticsNodes().size - 1] }
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("ads.calendarTitle")), timeoutMillis = 20_000)
        val total = app.money(com.netlet.marketplace.core.Money.parse("9.000")!!)
        compose.waitUntilAtLeastOneExists(hasText(total, substring = true), timeoutMillis = 20_000)
        // The calendar opens on the month of tomorrow by the real clock, and what it shows was
        // recorded in December 2026: page back to it, as a person would, whatever day the test runs.
        repeat(3) {
            if (compose.onAllNodesWithContentDescription("10 December 2026", substring = true).fetchSemanticsNodes().isEmpty()) {
                compose.onAllNodesWithContentDescription(app.t("catalogue.previousPage"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
                compose.waitForIdle()
            }
        }
        // A run picked on the calendar: the first press is its first day, the second its last.
        compose.onAllNodesWithContentDescription("10 December 2026", substring = true)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("ads.calendarPickEnd")), timeoutMillis = 20_000)
        compose.onAllNodesWithContentDescription("12 December 2026", substring = true)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("ads.quoteLine", "total" to total, "rate" to app.money(com.netlet.marketplace.core.Money.parse("3.000")!!), "days" to "3")), timeoutMillis = 20_000)
        // The form is one item of the list: swipe on until the calendar is in view for the picture.
        repeat(2) {
            val height = compose.onRoot().fetchSemanticsNode().size.height
            compose.onRoot().performTouchInput { swipeUp(startY = height * 0.75f, endY = height * 0.3f) }
            compose.waitForIdle()
        }
        compose.onRoot().captureRoboImage("build/shots/99-portal-placements-store-en.png")
        compose.onAllNodesWithText(app.t("ads.book")).let { it[it.fetchSemanticsNodes().size - 1] }
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("ads.confirmTitle", "total" to total)), timeoutMillis = 20_000)
    }

    /**
     * Sponsored products as NetLet: what waits for it comes first; approving
     * opens its form on the card, a rate the server would refuse is said under
     * its box, and declining asks for words the store reads before anything is sent.
     */
    private fun sponsored(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/sponsored") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("sponsor.approve")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/100-portal-sponsored-${language.code}.png")
        compose.onAllNodesWithText(app.t("sponsor.approve"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("sponsor.dayRate")), timeoutMillis = 20_000)
        compose.onAllNodesWithContentDescription(app.t("sponsor.dayRate"))[0].performTextReplacement("0")
        compose.waitUntilAtLeastOneExists(hasText(app.t("sponsor.rateBad")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("common.cancel")).let { it[it.fetchSemanticsNodes().size - 1] }
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        swipeUntilComposed(app.t("sponsor.decline"))
        compose.onAllNodesWithText(app.t("sponsor.decline"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("sponsor.declineReason")), timeoutMillis = 20_000)
        // The form's own Decline, under the reason.
        compose.onAllNodesWithText(app.t("sponsor.decline")).let { it[it.fetchSemanticsNodes().size - 1] }
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("sponsor.needsReply")), timeoutMillis = 20_000)
    }

    @Test fun portalSponsoredEn() = sponsored(Language.EN)

    @Test fun portalSponsoredAr() = sponsored(Language.AR)

    /** A store's side: paying by transfer shows NetLet's account and the reference, and asks for the bank's own reference. */
    @Test fun portalSponsoredStore() {
        val app = model(Language.EN, variant = "shopper")
        compose.setContent { NetLetApp(app, "portal?path=/admin/sponsored") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("sponsor.howTitle")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/101-portal-sponsored-store-en.png")
        swipeUntilComposed(app.t("sponsor.payTransfer"))
        compose.onAllNodesWithText(app.t("sponsor.payTransfer"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("sponsor.accountIban")), timeoutMillis = 20_000)
        swipeUntilComposed(app.t("sponsor.transferDone"))
        compose.onAllNodesWithText(app.t("sponsor.transferDone"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("sponsor.referenceNeeded")), timeoutMillis = 20_000)
    }

    /**
     * The subcategories' pictures: a card per department with each
     * subcategory's original, Draw drawn off while no model can be asked and
     * the page saying so, Upload always there.
     */
    private fun subcategoryPictures(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/subcategory-pictures") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("subpics.offNote")), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("subpics.original")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/106-portal-subcategory-pictures-${language.code}.png")
        compose.onAllNodesWithText(app.t("subpics.draw"))[0].assertIsNotEnabled()
        compose.onAllNodesWithText(app.t("subpics.upload"))[0].assertIsEnabled()
    }

    @Test fun portalSubcategoryPicturesEn() = subcategoryPictures(Language.EN)

    @Test fun portalSubcategoryPicturesAr() = subcategoryPictures(Language.AR)

    /**
     * The home page's banner on the portal: the pictures uploaded, in their
     * order, each with where it opens and its names; a link that is not a page
     * on the shop is said under its box with Save, and nothing is sent.
     */
    private fun frontBanner(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/home-banner") }
        compose.waitUntilAtLeastOneExists(hasTestTag("home-banner-row"), timeoutMillis = 20_000)
        compose.onNodeWithText(app.t("homeBanner.count", "count" to 2, "max" to 6)).assertExists()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/107-portal-home-banner-${language.code}.png")
        if (language != Language.EN) return
        compose.onAllNodes(hasSetTextAction())[0].performTextReplacement("https://example.com")
        // Save is at the page's foot: swipe down to it, then press it.
        repeat(16) {
            if (compose.onAllNodesWithTag("home-banner-save").fetchSemanticsNodes().isNotEmpty()) return@repeat
            compose.onRoot().performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.3f) }
            compose.waitForIdle()
        }
        compose.onNodeWithTag("home-banner-save").performSemanticsAction(SemanticsActions.OnClick)
        // The page comes back up to the picture whose link is not a page on the shop.
        compose.waitUntilAtLeastOneExists(hasText(app.t("homeBanner.badLink")), timeoutMillis = 10_000)
        compose.onNodeWithText(app.t("homeBanner.saved")).assertDoesNotExist()
    }

    @Test fun portalHomeBannerEn() = frontBanner(Language.EN)

    @Test fun portalHomeBannerAr() = frontBanner(Language.AR)

    /**
     * NetLet's team as a full administrator: the people with their roles, the
     * add form saying what is missing under its box, and a new role refused
     * with no name and nothing it opens.
     */
    private fun staff(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/staff") }
        // The team's two-step switch leads the page, a full administrator's to change.
        compose.waitUntilAtLeastOneExists(hasText(app.t("team.twoStepTitle")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("team.twoStepOptional"))[0].assertExists()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/104-portal-staff-${language.code}.png")
        compose.onAllNodesWithText(app.t("team.addButton"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.accountRequired")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("team.tabRoles"), substring = true)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("team.newRole")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("team.newRole"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("team.saveRole")), timeoutMillis = 20_000)
        swipeUntilComposed(app.t("team.saveRole"))
        compose.onAllNodesWithText(app.t("team.saveRole"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("team.areasNeeded")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("team.nameNeeded"))[0].assertExists()
        compose.onRoot().captureRoboImage("build/shots/105-portal-staff-role-${language.code}.png")
    }

    /**
     * NetLet's occasions: the desk with its own occasions and where each
     * stands, one occasion's editor, and a new one refused with nothing
     * written, each problem under its own box.
     */
    private fun occasions(language: Language) {
        val app = model(language, variant = "admin")
        val friday = if (language == Language.AR) "الجمعة البيضاء" else "White Friday"
        compose.setContent { NetLetApp(app, "portal?path=/admin/occasions") }
        compose.waitUntilAtLeastOneExists(hasText(friday, substring = true), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("occasions.yours"))[0].assertExists()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/107-portal-occasions-${language.code}.png")
    }

    @Test fun portalOccasionsEn() = occasions(Language.EN)

    @Test fun portalOccasionsAr() = occasions(Language.AR)

    private fun occasionEditor(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/occasions/3") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("occasions.names")), timeoutMillis = 20_000)
        compose.onAllNodesWithText("white-friday")[0].assertExists()
        compose.onAllNodesWithText(app.t("occasions.slugLocked"))[0].assertExists()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/108-portal-occasion-${language.code}.png")
    }

    @Test fun portalOccasionEditorEn() = occasionEditor(Language.EN)

    @Test fun portalOccasionEditorAr() = occasionEditor(Language.AR)

    @Test fun aNewOccasionSaysWhatItLacksUnderEachBox() {
        val app = model(Language.EN, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/occasions/new") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("occasions.names")), timeoutMillis = 20_000)
        swipeUntilComposed(app.t("occasions.save"))
        compose.onAllNodesWithText(app.t("occasions.save"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        // Save is at the foot and the names at the top. On a phone the press brings the first problem's
        // card into view; under the test the pressed button keeps the focus that pulls it back down.
        compose.waitForIdle()
        swipeBackUntilComposed(app.t("occasions.needTitle"))
        compose.onAllNodesWithText(app.t("occasions.needTitleAr"))[0].assertExists()
        compose.onAllNodesWithText(app.t("occasions.badSlug"))[0].assertExists()
        compose.onRoot().captureRoboImage("build/shots/109-portal-occasion-new-en.png")
    }

    /** Customising one of the calendar's starts from its address and both its names, following the calendar's days. */
    @Test fun customisingACalendarOccasionStartsFromIt() {
        val app = model(Language.EN, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=" + java.net.URLEncoder.encode("/admin/occasions/new?from=winter", "UTF-8")) }
        compose.waitUntilAtLeastOneExists(hasText(app.t("occasions.names")), timeoutMillis = 20_000)
        compose.onAllNodesWithText("winter")[0].assertExists()
        compose.onAllNodesWithText(app.tIn(Language.AR, "occasion.winter"))[0].assertExists()
        swipeUntilComposed(app.t("occasions.followCalendar"))
        assertTrue("following the calendar asks for no days", compose.onAllNodesWithText(app.t("occasions.chooseDay")).fetchSemanticsNodes().isEmpty())
    }

    /**
     * The membership card on the account: what a month costs in points, three
     * months chosen, the question naming the cost, and the months bought.
     */
    private fun membershipCard(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "profile") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("membership.offerTitle")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("membership.monthsOption", "months" to 3))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("membership.costLine", "cost" to "7,500", "points" to "9,400")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/115-membership-${language.code}.png")
        compose.onAllNodesWithText(app.t("membership.buy"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("membership.buyTitle")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("membership.buyBody", "months" to 3, "cost" to "7,500"))[0].assertExists()
        compose.onAllNodesWithText(app.t("membership.buyConfirm", "cost" to "7,500"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(20_000) { compose.onAllNodesWithText(app.t("membership.buyTitle")).fetchSemanticsNodes().isEmpty() }
    }

    /**
     * NetLet's own occasion on the home page — its name, its banner and what it
     * chose, on the pale orange — and its page from View all.
     */
    private fun homeOccasions(language: Language) {
        val app = model(language, variant = "curated")
        compose.setContent { NetLetApp(app) }
        val name = if (language == Language.AR) "الجمعة البيضاء" else "White Friday"
        swipeUntilComposed(name)
        compose.onAllNodesWithText(app.t("rail.occasion.noteNetLet"))[0].assertExists()
        swipeUntilNearTop(name)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/121-home-occasion-${language.code}.png")
        compose.onAllNodesWithText(name)[0].assertExists()
        // View all beside the occasion's name (the one level with it) opens its page.
        val title = compose.onAllNodesWithText(name)[0].fetchSemanticsNode().boundsInRoot.center.y
        val viewAll = compose.onAllNodesWithText(app.t("home.viewAll"))
        val beside = viewAll.fetchSemanticsNodes().indexOfFirst { kotlin.math.abs(it.boundsInRoot.center.y - title) < 30f }
        assertTrue("a View all beside the occasion's name", beside >= 0)
        viewAll[beside].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        // Only the occasion's page has a way back; the home page has none.
        compose.waitUntilAtLeastOneExists(androidx.compose.ui.test.hasContentDescription(app.t("nav.back")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(name)[0].assertExists()
        compose.onAllNodesWithText("Wireless earbuds", substring = true)[0].assertExists()
        // Sort and Filter at the top of the occasion's page, as on every browse page.
        compose.waitUntilAtLeastOneExists(hasTestTag("sort-filter"), timeoutMillis = 20_000)
        compose.onNodeWithTag("filter-chip-seller").assertExists()
        assertTrue("Sort and Filter are not above the filter chips",
            compose.onNodeWithTag("sort-filter").fetchSemanticsNode().boundsInRoot.bottom <= compose.onNodeWithTag("filter-chip-seller").fetchSemanticsNode().boundsInRoot.top + 1f)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/122-occasion-${language.code}.png")
    }

    @Test fun homeOccasionsEn() = homeOccasions(Language.EN)

    @Test fun homeOccasionsAr() = homeOccasions(Language.AR)

    /** An address naming no occasion is nothing, never everything. */
    @Test fun anOccasionNobodyNamedIsNothing() {
        val app = model(Language.EN, variant = "shopper")
        compose.setContent { NetLetApp(app, "occasion/prom-night") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("browse.countNone")), timeoutMillis = 20_000)
    }

    /** A `netlet://` link handed to the app from outside opens its page once the app is drawn. */
    @Test fun aNetletLinkOpensItsPage() {
        val app = model(Language.EN, variant = "shopper")
        app.pendingLink = "netlet:///account/orders?order=NL-20261001-J7MWY"
        compose.setContent { NetLetApp(app) }
        compose.waitUntilAtLeastOneExists(hasText("USB-C charger 65W"), timeoutMillis = 20_000)
        compose.onAllNodesWithText("NL-20261001-J7MWY")[0].assertExists()
        assertEquals(null, app.pendingLink)
    }

    /** A notice opens the page it names, through the one link reader. */
    @Test fun aNoticeOpensItsPage() {
        val app = model(Language.EN, variant = "shopper")
        compose.setContent { NetLetApp(app, "notices") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("notices.title")), timeoutMillis = 20_000)
        // The store's answer to a price request links to /account/offers, the shopper's price requests.
        val answered = androidx.compose.ui.test.hasClickAction() and hasText("Acme Electronics", substring = true)
        compose.waitUntilAtLeastOneExists(answered, timeoutMillis = 20_000)
        compose.onAllNodes(answered)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("offers.mine")), timeoutMillis = 20_000)
    }

    /**
     * An order's warranty: the claim already filed with where it stands and
     * Withdraw, and Warranty under the item a claim may be filed on, whose
     * sheet says a claim needs more words under its box before anything is
     * sent, then sends it.
     */
    private fun orderWarranty(language: Language) {
        val app = model(language, variant = "claimed")
        compose.setContent { NetLetApp(app, "order/NL-WALK-001") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("warranty.claims")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("warranty.stageWaiting"))[0].assertExists()
        compose.onAllNodesWithText(app.t("warranty.withdraw"))[0].assertExists()
        swipeUntilNearTop(app.t("warranty.claims"))
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/118-order-warranty-${language.code}.png")
        // Warranty is the bar's, once the item is chosen: no button of its own under the item.
        assertEquals(0, compose.onAllNodesWithText(app.t("orders.pickWarranty")).fetchSemanticsNodes().size)
        compose.onAllNodesWithText(app.t("orders.editOrder"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        val board = hasContentDescription(app.t("select.item", "name" to "Bamboo cutting board"))
        compose.waitUntilAtLeastOneExists(board, timeoutMillis = 20_000)
        compose.onAllNodes(board)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("orders.pickWarranty")), timeoutMillis = 20_000)
        assertEquals(1, compose.onAllNodesWithText(app.t("orders.pickWarranty")).fetchSemanticsNodes().size)
        compose.onAllNodesWithText(app.t("orders.pickWarranty"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("warranty.note")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("warranty.send"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("warranty.tooShort")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/119-warranty-sheet-${language.code}.png")
        compose.onAllNodesWithContentDescription(app.t("warranty.problem"))[0].performTextInput("The screen flickers after ten minutes of use.")
        compose.onAllNodesWithText(app.t("warranty.send"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("warranty.sent")), timeoutMillis = 20_000)
        compose.waitUntil(20_000) { compose.onAllNodesWithText(app.t("warranty.note")).fetchSemanticsNodes().isEmpty() }
    }

    /**
     * The receipt's button at the order's top, and the till's sum in its own
     * order with the tax the order froze. Robolectric has no PDF writer behind
     * `PdfDocument`, so a press here meets the failure, which must be said.
     */
    private fun orderReceipt(language: Language) {
        val app = model(language, variant = "taxed")
        compose.setContent { NetLetApp(app, "order/NL-20261117-EJQNE") }
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("receipt.download")), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("receipt.tax", "rate" to "5%")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("receipt.button"))[0].assertExists()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/147-order-receipt-${language.code}.png")
        compose.onAllNodesWithContentDescription(app.t("receipt.download"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("receipt.failed")), timeoutMillis = 20_000)
    }

    /**
     * The opened order's delivery details write the shopper's number as it is
     * read out; drawn raw, the Arabic page put its "+" at the far end.
     */
    private fun orderNumber(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "order/NL-20261019-GNVRV") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("cart.subtotal")), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText("+965 5551 2345", substring = true), timeoutMillis = 10_000)
    }

    @Test fun orderNumberEn() = orderNumber(Language.EN)

    @Test fun orderNumberAr() = orderNumber(Language.AR)

    /**
     * A line's return on its order, as the iPhone draws it: refund, approved and
     * decided automatically, what happens next and the day it was asked — and
     * Withdraw, which sends the request's id and says it was withdrawn.
     */
    private fun returnStatus(language: Language) {
        val app = model(language, variant = "returning")
        compose.setContent { NetLetApp(app, "order/NL-20261129-PACRP") }
        val head = app.t("returns.kindRefund") + " · " + app.t("returns.statusApproved")
        compose.waitUntilAtLeastOneExists(hasText(head, substring = true), timeoutMillis = 20_000)
        compose.onNode(hasText(app.t("returns.decidedAutomatically"), substring = true)).assertExists()
        compose.onNode(hasText(app.t("returns.nextApproved"), substring = true)).assertExists()
        swipeUntilNearTop(app.t("returns.withdraw"))
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/233-return-status-${language.code}.png")
        compose.onNodeWithText(app.t("returns.withdraw")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(10_000) { app.toastText == app.t("returns.toastCancelled") }
    }

    @Test fun returnStatusEn() = returnStatus(Language.EN)

    @Test fun returnStatusAr() = returnStatus(Language.AR)

    @Test fun orderReceiptEn() = orderReceipt(Language.EN)

    @Test fun orderReceiptAr() = orderReceipt(Language.AR)

    /**
     * Warranty and installation on the product page: none chosen to start,
     * a plan chosen alone among the plans, the price for one with the extras
     * said, and Add to cart putting a line with its extras in the bag.
     */
    private fun productExtras(language: Language) {
        val app = model(language, variant = "extras")
        compose.setContent { NetLetApp(app, "product/coffee-maker") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("product.warrantyPlans")), timeoutMillis = 20_000)
        // Nothing is chosen by default: "No extended warranty" is the plan until another is picked.
        compose.onNode(hasText(app.t("product.noWarrantyPlan")) and androidx.compose.ui.test.isSelected()).assertExists()
        compose.onAllNodesWithText("Installation")[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.onAllNodesWithText("1-year extended warranty")[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.onAllNodesWithText("Gold care, 2 years")[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        // One plan at most: the second replaces the first, so one unit is 22 + 3 + 7.
        val each = app.t("product.priceEachExtras", "price" to app.price(com.netlet.marketplace.core.Money.parse("32.000")!!))
        compose.waitUntilAtLeastOneExists(hasText(each), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/148-product-extras-${language.code}.png")
        compose.onAllNodesWithText(app.t("product.addToCart"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(20_000) { app.cart.cart?.items?.singleOrNull()?.addons?.size == 2 }
    }

    @Test fun productExtrasEn() = productExtras(Language.EN)

    @Test fun productExtrasAr() = productExtras(Language.AR)

    @Test fun orderWarrantyEn() = orderWarranty(Language.EN)

    @Test fun orderWarrantyAr() = orderWarranty(Language.AR)

    /** A claim nobody has answered can be withdrawn from the order. */
    @Test fun aWarrantyClaimIsWithdrawn() {
        val app = model(Language.EN, variant = "claimed")
        compose.setContent { NetLetApp(app, "order/NL-WALK-001") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("warranty.withdraw")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("warranty.withdraw"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("warranty.withdrawn")), timeoutMillis = 20_000)
    }

    /**
     * The shop's guides: shopping first, then selling, each a card; a press
     * opens the guide with its steps in order, each numbered; and the help
     * page carries the guides under it.
     */
    private fun shopGuides(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "guides") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("guides.shoppingTitle")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("guides.sellingTitle"))[0].assertExists()
        val title = if (language == Language.AR) "كيف تُرجع منتجاً" else "How to return an item"
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/116-guides-${language.code}.png")
        compose.onAllNodesWithText(title)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        val firstStep = if (language == Language.AR) "افتح طلباتك" else "Open your orders"
        compose.waitUntilAtLeastOneExists(hasText(firstStep), timeoutMillis = 20_000)
        compose.onAllNodes(androidx.compose.ui.test.hasContentDescription(app.t("guides.stepN", "n" to 3)))[0].assertExists()
        compose.onAllNodesWithText(app.t("guides.stillStuck"))[0].assertExists()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/117-guide-${language.code}.png")
    }

    @Test fun shopGuidesEn() = shopGuides(Language.EN)

    @Test fun shopGuidesAr() = shopGuides(Language.AR)

    /** The help page ends on a few guides and the way to all of them. */
    @Test fun theHelpPageCarriesTheGuides() {
        val app = model(Language.EN, variant = "shopper")
        compose.setContent { NetLetApp(app, "help") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("guides.helpTitle")), timeoutMillis = 20_000)
        compose.onAllNodesWithText("How to add your first product")[0].assertExists()
        compose.onAllNodesWithText(app.t("guides.all"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("guides.intro")), timeoutMillis = 20_000)
    }

    @Test fun membershipCardEn() = membershipCard(Language.EN)

    @Test fun membershipCardAr() = membershipCard(Language.AR)

    /**
     * A product's catalogue is shown open under the product: the first one's
     * pages, its name and size, View and Download, and a chip for the other.
     * The demo answers every catalogue with a two-page manual. Robolectric has
     * no PDF drawing behind `PdfRenderer`, so on the JVM the reader says it
     * could not show the file; on a phone it draws the pages.
     */
    private fun catalogues(language: Language) {
        val app = model(language)
        compose.setContent { NetLetApp(app, "product/wireless-earbuds") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("product.quantity")), timeoutMillis = 20_000)
        swipeUntilComposed(app.t("catalogue.heading"))
        compose.waitUntilAtLeastOneExists(hasText(app.t("catalogue.download")), timeoutMillis = 20_000)
        val first = if (language == Language.AR) "دليل الاستخدام" else "User manual"
        val second = if (language == Language.AR) "ورقة المواصفات" else "Spec sheet"
        compose.waitUntil(20_000) {
            compose.onAllNodes(androidx.compose.ui.test.hasContentDescription(app.t("catalogue.pagePicture", "name" to first, "page" to "1", "total" to "2"))).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithText(app.t("catalogue.showFailed")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodesWithText(second)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(20_000) { compose.onAllNodesWithText(second).fetchSemanticsNodes().size >= 2 }
        swipeUntilNearTop(app.t("catalogue.heading"))
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/114-product-catalogue-${language.code}.png")
    }

    @Test fun productCatalogueEn() = catalogues(Language.EN)

    @Test fun productCatalogueAr() = catalogues(Language.AR)

    /** The delivery companies: each with its contact, its facts and its drivers. */
    private fun couriers(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/couriers") }
        compose.waitUntilAtLeastOneExists(hasText("Fast Riders", substring = true), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText("Swift Rider"), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("courier.drivers"))[0].assertExists()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/112-portal-couriers-${language.code}.png")
    }

    @Test fun portalCouriersEn() = couriers(Language.EN)

    @Test fun portalCouriersAr() = couriers(Language.AR)

    /** Editing a company opens every detail it has in place, in both languages. */
    private fun courierEditor(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/couriers") }
        compose.waitUntilAtLeastOneExists(hasText("Fast Riders", substring = true), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("courier.edit"))[1].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("courier.sectionCompany")), timeoutMillis = 20_000)
        compose.onAllNodes(hasText("Yousef Al-Ali")).fetchSemanticsNodes().isNotEmpty().let { assertTrue("the person NetLet deals with is in the form", it) }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/113-portal-courier-edit-${language.code}.png")
    }

    @Test fun portalCourierEditorEn() = courierEditor(Language.EN)

    @Test fun portalCourierEditorAr() = courierEditor(Language.AR)

    /** A new company with no name says so under the box and records nothing. */
    @Test fun aNewDeliveryCompanySaysItsNameIsNeeded() {
        val app = model(Language.EN, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/couriers") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("courier.add")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("courier.add"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("dispatch.newCourier")), timeoutMillis = 20_000)
        swipeUntilComposed(app.t("dispatch.create"))
        compose.onAllNodesWithText(app.t("dispatch.create"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        swipeBackUntilComposed(app.t("courier.problem.nameNeeded"))
        compose.onAllNodesWithText(app.t("courier.problem.nameNeeded"))[0].assertExists()
    }

    /** A driver's login asks for a name, an email and a password, and Suggest a password gives one the floor takes. */
    @Test fun aDriversLoginSaysWhatItNeedsAndSuggestsAPassword() {
        val app = model(Language.EN, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/couriers") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("courier.newDriver")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("courier.newDriver"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("courier.createDriver")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("courier.createDriver"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("courier.driverNameNeeded")), timeoutMillis = 20_000)
        val needPassword = app.t("admin.formNeedPassword", "min" to app.reference.rules.minPasswordLength.toString())
        compose.onAllNodesWithText(needPassword)[0].assertExists()
        compose.onAllNodesWithText(app.t("courier.suggestPassword"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(20_000) { compose.onAllNodesWithText(needPassword).fetchSemanticsNodes().isEmpty() }
    }

    /** NetLet's guides: the list with each guide's state and steps, and a guide's editor. */
    private fun guides(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/guides") }
        val title = if (language == Language.AR) "كيف تُرجع منتجاً" else "How to return an item"
        compose.waitUntilAtLeastOneExists(hasText(title, substring = true), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("guides.forSellers"), substring = true)[0].assertExists()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/110-portal-guides-${language.code}.png")
    }

    @Test fun portalGuidesEn() = guides(Language.EN)

    @Test fun portalGuidesAr() = guides(Language.AR)

    private fun guideEditor(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/guides/1") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("guides.aboutTitle")), timeoutMillis = 20_000)
        compose.onAllNodesWithText("How to return an item")[0].assertExists()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/111-portal-guide-${language.code}.png")
    }

    /** A published guide's editor is one press from the page shoppers read. */
    @Test fun aPublishedGuideOpensOnTheShop() {
        val app = model(Language.EN, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/guides/1") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("guides.viewOnShop")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("guides.viewOnShop"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        // The editor's own step box says "Open your orders" too, so the shop's page is known by what only it draws.
        compose.waitUntilAtLeastOneExists(hasText(app.t("guides.stillStuck")), timeoutMillis = 20_000)
        compose.onAllNodes(androidx.compose.ui.test.hasContentDescription(app.t("guides.stepN", "n" to 1)))[0].assertExists()
    }

    /** A store's own standing warnings are on its portal front page, read only. */
    private fun storeWarningsHome(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "portal?path=/admin") }
        // The dashboard comes first, so the warnings are a few screens down.
        compose.waitUntilAtLeastOneExists(hasTestTag("dashboard-figures"), timeoutMillis = 20_000)
        swipeUntilComposed(app.t("warnings.title"))
        compose.waitUntilAtLeastOneExists(hasText(app.t("warnings.title")), timeoutMillis = 20_000)
        compose.onAllNodesWithText("Listing photos showed a different model from the one shipped", substring = true)[0].assertExists()
        assertEquals(0, compose.onAllNodesWithText(app.t("warnings.issue")).fetchSemanticsNodes().size)
        swipeUntilNearTop(app.t("warnings.title"))
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/120-portal-warnings-${language.code}.png")
    }

    @Test fun storeWarningsHomeEn() = storeWarningsHome(Language.EN)

    @Test fun storeWarningsHomeAr() = storeWarningsHome(Language.AR)

    @Test fun portalGuideEditorEn() = guideEditor(Language.EN)

    @Test fun portalGuideEditorAr() = guideEditor(Language.AR)

    /** A new guide: one empty step, a second added, and taking a step off asks first. */
    @Test fun aNewGuideAddsAndRemovesStepsAndAsksFirst() {
        val app = model(Language.EN, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/guides/new") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("guides.aboutTitle")), timeoutMillis = 20_000)
        swipeUntilComposed(app.t("guides.addStep"))
        compose.onAllNodesWithText(app.t("guides.addStep"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("guides.stepN", "n" to "2"), substring = true), timeoutMillis = 20_000)
        swipeUntilComposed(app.t("guides.saveFirst"))
        compose.onAllNodesWithText(app.t("guides.saveFirst"))[0].assertExists()
        compose.onAllNodesWithText(app.t("guides.removeStep"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("remove.formTitle")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("remove.confirm"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(20_000) { compose.onAllNodesWithText(app.t("guides.stepN", "n" to "2"), substring = true).fetchSemanticsNodes().isEmpty() }
    }

    /**
     * A full administrator changes a member's details where the member is
     * drawn: a new email asks for the administrator's own password or code
     * before anything is sent, said under its box.
     */
    private fun staffDetails(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/staff") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("team.twoStepTitle")), timeoutMillis = 20_000)
        // A full administrator's line is its own sentence, never "Opens: Opens everything".
        swipeUntilComposed(app.t("team.fullAdminNote"))
        compose.onAllNodesWithText(app.t("team.fullAdminNote"))[0].assertExists()
        // A member's details: a new email asks for the administrator's own
        // password before anything is sent.
        val editSara = hasContentDescription(app.t("team.editDetails"), substring = true) and hasContentDescription("Sara", substring = true)
        swipeUntilFound(editSara)
        compose.onAllNodes(editSara)[0]
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        swipeUntilFound(hasContentDescription(app.t("team.email")))
        compose.onAllNodes(hasContentDescription(app.t("team.email")))[0].performTextReplacement("sara.new@netlet.net")
        swipeUntilFound(hasContentDescription(app.t("payout.confirmLabel"), substring = true))
        swipeUntilComposed(app.t("team.saveDetails"))
        compose.onAllNodesWithText(app.t("team.saveDetails"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("team.confirmNeeded")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/104b-portal-staff-details-${language.code}.png")
        compose.onAllNodesWithText(app.t("team.cancel"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(20_000) { compose.onAllNodesWithText(app.t("team.confirmNeeded")).fetchSemanticsNodes().isEmpty() }
    }

    @Test fun portalStaffDetailsEn() = staffDetails(Language.EN)

    @Test fun portalStaffDetailsAr() = staffDetails(Language.AR)

    @Test fun portalStaffEn() = staff(Language.EN)

    @Test fun portalStaffAr() = staff(Language.AR)

    /** HR reads the roles and is told only a full administrator changes them. */
    @Test fun portalStaffHr() {
        val app = model(Language.EN, variant = "hr")
        compose.setContent { NetLetApp(app, "portal?path=/admin/staff") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("team.tabRoles"), substring = true), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("team.tabRoles"), substring = true)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("team.rolesFullOnlyNote")), timeoutMillis = 20_000)
        assertTrue(compose.onAllNodesWithText(app.t("team.newRole")).fetchSemanticsNodes().isEmpty())
        // HR changes neither the team's two-step rule nor anybody's details.
        compose.onAllNodesWithText(app.t("team.tabPeople"), substring = true)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("team.twoStepOnlyFull")), timeoutMillis = 20_000)
        swipeUntilFound(hasText("Yousef", substring = true))
        compose.onAllNodes(hasText("Yousef", substring = true))[0].assertExists()
        assertTrue(compose.onAllNodes(hasContentDescription(app.t("team.editDetails"), substring = true)).fetchSemanticsNodes().isEmpty())
    }

    /**
     * The owner's Devices page: what waits, what is authorised and what is
     * blocked. Declining asks what happens afterwards, its button following
     * the choice; the device being used can be removed but not blocked; and a
     * name left empty is said under its box.
     */
    private fun devices(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/devices") }
        compose.waitUntilAtLeastOneExists(hasText("Chrome on Windows", substring = true), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/103-portal-devices-${language.code}.png")
        compose.onAllNodesWithText(app.t("devices.warnAccount"))[0].assertExists()
        compose.onAllNodesWithText(app.t("devices.deny"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("devices.afterwards")), timeoutMillis = 20_000)
        compose.onAllNodes(hasText(app.t("devices.choiceBlock"), substring = true) and androidx.compose.ui.test.isSelectable())[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("devices.declineAndBlock")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("common.cancel"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(20_000) { compose.onAllNodesWithText(app.t("devices.afterwards")).fetchSemanticsNodes().isEmpty() }
        // This device: removed, never blocked.
        swipeUntilComposed(app.t("devices.thisOne"))
        compose.onAllNodesWithText(app.t("devices.revoke"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("devices.blockCurrentNote")), timeoutMillis = 20_000)
        compose.onAllNodes(hasText(app.t("devices.choiceBlock"), substring = true) and androidx.compose.ui.test.isSelectable())[0].assertIsNotEnabled()
        compose.onAllNodesWithText(app.t("common.cancel"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(20_000) { compose.onAllNodesWithText(app.t("devices.blockCurrentNote")).fetchSemanticsNodes().isEmpty() }
        compose.onAllNodesWithText(app.t("devices.rename"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("devices.nameLabel"), substring = true), timeoutMillis = 20_000)
        compose.onAllNodes(hasContentDescription(app.t("devices.nameLabel"), substring = true))[0].performTextReplacement("  ")
        compose.onAllNodesWithText(app.t("devices.save"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("devices.nameEmpty")), timeoutMillis = 20_000)
        // Clear list asks first, says the audit trail keeps every sign-in, and hides them.
        swipeUntilComposed(app.t("devices.clearSignIns"))
        compose.onAllNodesWithText(app.t("devices.clearSignIns"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("devices.clearSignInsBody")), timeoutMillis = 20_000)
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/103c-portal-devices-clear-${language.code}.png")
        compose.onNode(hasText(app.t("devices.clearSignIns")) and androidx.compose.ui.test.hasAnyAncestor(isDialog()))
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(20_000) { app.toastText == app.t("devices.signInsClearedToast") }
    }

    @Test fun portalDevicesEn() = devices(Language.EN)

    @Test fun portalDevicesAr() = devices(Language.AR)

    /**
     * An administrator on an install the owner has not authorised: the portal
     * draws nothing of itself, only that this device waits for the owner, its
     * name and when it asked, and — the owner's own account — the emailed code
     * that authorises it.
     */
    private fun deviceGate(language: Language) {
        val app = model(language, variant = "newdevice")
        compose.setContent { NetLetApp(app, "portal") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("devices.waitingTitle")), timeoutMillis = 20_000)
        compose.onAllNodesWithText("NetLet app on iPhone", substring = true)[0].assertExists()
        compose.onAllNodesWithText(app.t("devices.emailMeCode"))[0].assertExists()
        // Nothing of the portal is drawn behind it.
        assertEquals(0, compose.onAllNodesWithText(app.t("admin.allClear")).fetchSemanticsNodes().size)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/123-device-gate-${language.code}.png")
    }

    @Test fun deviceGateEn() = deviceGate(Language.EN)

    @Test fun deviceGateAr() = deviceGate(Language.AR)

    /**
     * Sell with us, as an applicant whose application NetLet handed back for
     * more papers: what NetLet said, the papers sent and the contract to sign;
     * a store name taken away is said under its box with Save, and saving with
     * it back says so.
     */
    private fun sellApplication(language: Language) {
        val app = model(language, variant = "applicant")
        compose.setContent { NetLetApp(app, "sell") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("sell.moreNeeded")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/124-sell-${language.code}.png")
        swipeUntilComposed("trade-licence.pdf")
        swipeUntilComposed(app.t("documents.contractTitle"))
        compose.onAllNodesWithText("netlet-contract.pdf", substring = true)[0].assertExists()
        swipeBackUntilComposed(app.t("sell.fieldStoreName"))
        val name = compose.onAllNodesWithContentDescription(app.t("sell.fieldStoreName"))[0]
        name.performTextClearance()
        swipeUntilComposed(app.t("sell.save"))
        compose.onAllNodesWithText(app.t("sell.save"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        swipeBackUntilComposed(app.t("sell.needStoreName"))
        name.performTextInput("Souq Spices")
        swipeUntilComposed(app.t("sell.save"))
        compose.onAllNodesWithText(app.t("sell.save"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("sell.saved")), timeoutMillis = 20_000)
        assertEquals("the sentence leaves with the fix", 0, compose.onAllNodesWithText(app.t("sell.needStoreName")).fetchSemanticsNodes().size)
    }

    @Test fun sellApplicationEn() = sellApplication(Language.EN)

    @Test fun sellApplicationAr() = sellApplication(Language.AR)

    /** The seller agreement as the shared code writes it, the standard rate and the day it changed in its sentences. */
    private fun legalPage(language: Language) {
        val app = model(language)
        compose.setContent { NetLetApp(app, "legal/sellers") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("sellerTerms.title")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/125-legal-${language.code}.png")
        swipeUntilComposed(app.t("footer.terms"))
    }

    @Test fun legalEn() = legalPage(Language.EN)

    @Test fun legalAr() = legalPage(Language.AR)

    /** What happens to a return, decided by the server's own rules, and the way to start one. */
    private fun returnsPolicy(language: Language) {
        val app = model(language)
        compose.setContent { NetLetApp(app, "returns-policy") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("returnsPage.title")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("returnsPage.faultTitle"))[0].assertExists()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/126-returns-policy-${language.code}.png")
    }

    @Test fun returnsPolicyEn() = returnsPolicy(Language.EN)

    @Test fun returnsPolicyAr() = returnsPolicy(Language.AR)

    /**
     * The help centre, signed in: a damaged item answered from the order —
     * the issue, the order, the answer and its act — the return asked for on
     * Confirm, then a person handed what was done.
     */
    private fun helpCentre(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "help-centre") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("help.issuesTitle")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/127-help-centre-${language.code}.png")
        compose.onAllNodesWithText(app.t("help.issue.damaged"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText("NL-20261019-GNVRV", substring = true), timeoutMillis = 20_000)
        compose.onAllNodesWithText("NL-20261019-GNVRV", substring = true)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        val confirm = app.t("help.offer.confirmReturn")
        compose.waitUntilAtLeastOneExists(hasText(confirm), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("help.fromOrder"))[0].assertExists()
        swipeUntilNearTop(app.t("help.fromOrder"))
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/128-help-answer-${language.code}.png")
        compose.onAllNodesWithText(confirm)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("help.result.approved"), substring = true), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("orderHelp.toPerson"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("orderHelp.personWill")), timeoutMillis = 20_000)
    }

    @Test fun helpCentreEn() = helpCentre(Language.EN)

    @Test fun helpCentreAr() = helpCentre(Language.AR)

    /**
     * Signed out: finding an order says each missing box under it with the
     * press, then answers with the order's state; an answer opens on its words
     * and the return window the shop keeps.
     */
    @Test fun helpCentreFindsAnOrderSignedOut() {
        val app = model(Language.EN)
        compose.setContent { NetLetApp(app, "help-centre") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("help.lookupButton")), timeoutMillis = 20_000)
        swipeUntilNearTop(app.t("help.lookupButton"))
        compose.onAllNodesWithText(app.t("help.lookupButton"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("help.lookupReferenceRequired")), timeoutMillis = 10_000)
        compose.onAllNodesWithText(app.t("auth.emailRequired"))[0].assertExists()
        compose.onAllNodesWithContentDescription(app.t("help.lookupReference"))[0].performTextInput("NL-20261019-GNVRV")
        compose.onAllNodesWithContentDescription(app.t("help.lookupEmail"))[0].performTextInput("noura@example.com")
        compose.onAllNodesWithText(app.t("help.lookupButton"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("orders.linePending"), substring = true), timeoutMillis = 20_000)
        assertEquals("the sentences leave with the fix", 0, compose.onAllNodesWithText(app.t("help.lookupReferenceRequired")).fetchSemanticsNodes().size)
        swipeUntilComposed(app.t("help.q.returns"))
        compose.onAllNodesWithText(app.t("help.q.returns"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("returnsPage.title"), substring = true), timeoutMillis = 10_000)
    }

    /** Creating an account says a code comes next and what continuing agrees to; the terms open over the form. */
    @Test fun signUpSaysWhatItAgreesToAndOpensTheTerms() {
        val app = model(Language.EN)
        compose.setContent { NetLetApp(app, Tab.PROFILE.route) }
        compose.waitUntilAtLeastOneExists(hasText(app.t("auth.modeRegister")), timeoutMillis = 20_000)
        compose.onNodeWithText(app.t("auth.modeRegister")).performClick()
        compose.waitForIdle()
        swipeUntilComposed(app.t("auth.codeWillBeSent"))
        // The agreement line names both documents; the Help and information rows under the form name one each.
        val line = hasText(app.t("footer.terms"), substring = true) and hasText(app.t("footer.privacy"), substring = true)
        assertEquals("one agreement line", 1, compose.onAllNodes(line).fetchSemanticsNodes().size)
        compose.onNode(line).performFirstLinkClick()
        compose.waitUntilAtLeastOneExists(hasText(app.t("terms.title")), timeoutMillis = 20_000)
    }

    /**
     * The dispatch board as NetLet: the parcels on their way with how each is
     * paid, and the check at the door — a code too short is said under its
     * box, the right one answers how the order was paid and hands it over.
     */
    private fun dispatch(language: Language) {
        val app = model(language, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/dispatch") }
        compose.waitUntilAtLeastOneExists(hasText("NL-20261112-FQ3FX", substring = true), timeoutMillis = 20_000)
        // Who is asking arrives after the board can: the company menu and the
        // check at the door are NetLet's, drawn once it is read.
        compose.waitUntilAtLeastOneExists(hasText(app.t("dispatch.scanAtDoor")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/102-portal-dispatch-${language.code}.png")
        compose.onAllNodesWithText(app.t("dispatch.scanAtDoor"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        swipeBackUntilComposed(app.t("dispatch.scanCheck"))
        compose.onAllNodesWithText(app.t("dispatch.scanCheck"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("dispatch.scanCodeLength")), timeoutMillis = 20_000)
        compose.onAllNodesWithContentDescription(app.t("dispatch.scanCode"))[0].performTextReplacement("abcd efgh")
        compose.onAllNodesWithText(app.t("dispatch.scanCheck"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("dispatch.scanHandedOver")), timeoutMillis = 20_000)
    }

    @Test fun portalDispatchEn() = dispatch(Language.EN)

    @Test fun portalDispatchAr() = dispatch(Language.AR)

    /** NetLet's orders desk marks an order fraud watch judged, and says what it noticed when the order is opened. */
    @Test fun portalOrdersRisk() {
        val app = model(Language.EN, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/orders") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.riskWatch")), timeoutMillis = 20_000)
        compose.onAllNodesWithText("NL-20261019-GNVRV", substring = true)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        val total = app.money(com.netlet.marketplace.core.Money.parse("268.750")!!)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.riskCash", "total" to total), substring = true), timeoutMillis = 20_000)
    }

    @Test fun portalOrdersEn() = deskOrder(Language.EN)

    @Test fun portalOrdersAr() = deskOrder(Language.AR)

    @Test fun reviewPhotosEn() = editAReviewsPhotos(Language.EN)

    @Test fun reviewPhotosAr() = editAReviewsPhotos(Language.AR)

    @Test fun frequentEn() = shoot("27-frequent", Language.EN, "frequent", "frequent.suggestTitle", variant = "shopper")

    @Test fun frequentAr() = shoot("27-frequent", Language.AR, "frequent", "frequent.suggestTitle", variant = "shopper")

    /** A sold-out product's card offers Notify me where the bag would be. */
    @Test fun notifyMeEn() = shoot("31-notify-me", Language.EN, "department/all", "remind.short", variant = "soldout")

    @Test fun notifyMeAr() = shoot("31-notify-me", Language.AR, "department/all", "remind.short", variant = "soldout")

    /** Every card in a grid's row is the row's height: Notify me under one never leaves its neighbour short. */
    @Test fun aGridRowsCardsShareItsHeight() {
        val app = model(Language.EN, variant = "soldout")
        compose.setContent { NetLetApp(app, "department/all") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("remind.short")), timeoutMillis = 20_000)
        compose.waitForIdle()
        val dates = compose.onNodeWithTag("card-227").fetchSemanticsNode().size.height
        val rice = compose.onNodeWithTag("card-228").fetchSemanticsNode().size.height
        assertEquals("the dates beside the sold-out rice", rice, dates)
    }

    /**
     * Creating an account refuses a common shape by the server's own rule: the
     * old sign-up matched its list against the whole password, so it took
     * "Password123!" and the server refused it after the press.
     */
    @Test fun signUpRefusesACommonShapeBeforeThePress() {
        val app = model(Language.EN)
        compose.setContent { NetLetApp(app, Tab.PROFILE.route) }
        compose.waitUntilAtLeastOneExists(hasText(app.t("auth.modeRegister")), timeoutMillis = 20_000)
        compose.onNodeWithText(app.t("auth.modeRegister")).performClick()
        compose.waitForIdle()
        val boxes = compose.onAllNodes(hasSetTextAction())
        boxes[1].performTextInput("noura@example.com")
        boxes[2].performTextInput("Password123!")
        compose.onNodeWithText(app.t("auth.continue")).performClick()
        compose.waitUntilAtLeastOneExists(hasText(app.t("auth.passwordTooWeak")), timeoutMillis = 5_000)
    }

    /** Waits for the seller's own words on the recorded request, so the picture is the list and not its outline. */
    @Test fun priceRequestsEn() = shoot("35-price-requests", Language.EN, "price-requests", "", variant = "shopper") { "8.000 each is the best" }

    @Test fun priceRequestsAr() = shoot("35-price-requests", Language.AR, "price-requests", "", variant = "shopper") { "8.000 each is the best" }

    @Test fun standingOrdersEn() = shoot("37-standing-orders", Language.EN, "subscriptions", "subscriptions.pausedPrice", variant = "subscribing")

    @Test fun standingOrdersAr() = shoot("37-standing-orders", Language.AR, "subscriptions", "subscriptions.pausedPrice", variant = "subscribing")

    /** A store offering standing orders at 10% off: the panel opens on how often, the first delivery and where, and Subscribe says when the first is ordered. */
    @Test fun subscribingEn() = subscribing(Language.EN)

    @Test fun subscribingAr() = subscribing(Language.AR)

    private fun subscribing(language: Language) {
        val app = model(language, variant = "subscribing")
        compose.setContent { NetLetApp(app, "product/cushion-set") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("subscribe.start")), timeoutMillis = 20_000)
        swipeUntilNearTop(app.t("subscribe.start"))
        compose.onNodeWithText(app.t("subscribe.start")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("subscribe.deliverTo")), timeoutMillis = 10_000)
        swipeUntilNearTop(app.t("subscribe.every"))
        compose.onRoot().captureRoboImage("build/shots/38-subscribe-${language.code}.png")
        swipeUntilNearTop(app.t("subscribe.confirm"))
        compose.onNodeWithText(app.t("subscribe.confirm")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        val done = app.t("subscribe.done", "date" to "").substringBefore("  ").trim().take(12)
        compose.waitUntilAtLeastOneExists(hasText(done, substring = true), timeoutMillis = 10_000)
    }

    /** Auto purchase: a weekly plan whose eggs were left out at a higher price, and a paused one-off. */
    @Test fun autoPurchasesEn() = shoot("39-auto-purchase", Language.EN, "auto-purchase", "auto.why.priceRose")

    @Test fun autoPurchasesAr() = shoot("39-auto-purchase", Language.AR, "auto-purchase", "auto.why.priceRose")

    /** Delete asks first, and Cancel keeps the plan. */
    @Test fun deletingAnAutoPurchaseAsksFirst() {
        val app = model(Language.EN)
        compose.setContent { NetLetApp(app, "auto-purchase") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("auto.why.priceRose")), timeoutMillis = 20_000)
        val delete = compose.onAllNodes(hasText(app.t("auto.delete")))
        swipeUntilNearTop(app.t("auto.estimate", "total" to app.price(com.netlet.marketplace.core.Money(4_500))))
        delete[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("auto.deleteBody")), timeoutMillis = 5_000)
        compose.onNodeWithText(app.t("common.cancel")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilDoesNotExist(hasText(app.t("auto.deleteBody")), timeoutMillis = 5_000)
    }

    /** Setting one up from a product: a name over the limit is said under its box with the press and nothing is sent; fixed, it is made. */
    @Test fun settingUpAnAutoPurchaseEn() = settingUpAnAutoPurchase(Language.EN)

    @Test fun settingUpAnAutoPurchaseAr() = settingUpAnAutoPurchase(Language.AR)

    private fun settingUpAnAutoPurchase(language: Language) {
        val app = model(language, variant = "automatic")
        compose.setContent { NetLetApp(app, "product/wireless-earbuds") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("auto.setUp")), timeoutMillis = 20_000)
        swipeUntilNearTop(app.t("auto.setUp"))
        compose.onNodeWithText(app.t("auto.setUp")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("auto.deliverTo")), timeoutMillis = 10_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("auto.newPlan")), timeoutMillis = 10_000)
        swipeUntilNearTop(app.t("auto.addTo"))
        compose.onRoot().captureRoboImage("build/shots/40-auto-setup-${language.code}.png")
        // The plan's name box by its own name: the page has other boxes under it (the product's assistant).
        val name = compose.onAllNodes(hasSetTextAction() and hasContentDescription(app.t("auto.name")))[0]
        name.performTextInput("x".repeat(81))
        swipeUntilNearTop(app.t("auto.create"))
        compose.onNodeWithText(app.t("auto.create")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("auto.nameTooLong")), timeoutMillis = 5_000)
        name.performTextReplacement("Weekly earbuds")
        compose.waitUntilDoesNotExist(hasText(app.t("auto.nameTooLong")), timeoutMillis = 5_000)
        compose.onNodeWithText(app.t("auto.create")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        val done = app.t("auto.done", "when" to "").trim().take(10)
        compose.waitUntilAtLeastOneExists(hasText(done, substring = true), timeoutMillis = 10_000)
    }

    /** A member's page: their code, how their links are doing, the points, a product paying extra and their sales. */
    @Test fun affiliateMemberEn() = shoot("41-affiliate", Language.EN, "affiliate", "affiliate.yourCode", variant = "member", waitText = { it.t("affiliate.productRate", "rate" to "2.00") })

    @Test fun affiliateMemberAr() = shoot("41-affiliate", Language.AR, "affiliate", "affiliate.yourCode", variant = "member", waitText = { it.t("affiliate.productRate", "rate" to "2.00") })

    /** Somebody not in: the join card, the name prefilled; Join without agreeing says so, and with it joins. */
    @Test fun joiningAffiliatesEn() = joiningAffiliates(Language.EN)

    @Test fun joiningAffiliatesAr() = joiningAffiliates(Language.AR)

    private fun joiningAffiliates(language: Language) {
        val app = model(language, variant = "joining")
        compose.setContent { NetLetApp(app, "affiliate") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("affiliate.joinNow")), timeoutMillis = 20_000)
        // The products paying extra are their own read; under the whole suite's load ten seconds once ran out.
        compose.waitUntilAtLeastOneExists(hasText("Gadget"), timeoutMillis = 20_000)
        compose.onRoot().captureRoboImage("build/shots/42-affiliate-join-${language.code}.png")
        swipeUntilNearTop(app.t("affiliate.displayName"))
        compose.onNodeWithText(app.t("affiliate.joinNow")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("affiliate.disclosureRequired")), timeoutMillis = 5_000)
        compose.onNodeWithContentDescription(app.t("affiliate.disclosure")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilDoesNotExist(hasText(app.t("affiliate.disclosureRequired")), timeoutMillis = 5_000)
        compose.onNodeWithText(app.t("affiliate.joinNow")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("affiliate.joined")), timeoutMillis = 10_000)
    }

    /** A member's Share and earn carries their code in the link; a guest's share disc is the plain address. */
    @Test fun aMembersShareCarriesTheirCode() {
        val app = model(Language.EN, variant = "member")
        compose.setContent { NetLetApp(app, "product/wireless-earbuds") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("affiliate.shareAndEarn")), timeoutMillis = 20_000)
        compose.onNodeWithText(app.t("affiliate.shareAndEarn")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        val sent = sharedText()
        assertTrue(sent, sent.endsWith("/products/wireless-earbuds?ref=" + app.memberCode?.code))
        assertTrue(sent, app.memberCode?.code?.startsWith("NL") == true)
    }

    @Test fun aGuestsShareIsThePlainAddress() {
        val app = model(Language.EN)
        compose.setContent { NetLetApp(app, "product/wireless-earbuds") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("product.quantity")), timeoutMillis = 20_000)
        assertTrue(compose.onAllNodes(hasText(app.t("affiliate.shareAndEarn"))).fetchSemanticsNodes().isEmpty())
        val name = compose.onAllNodes(androidx.compose.ui.test.hasContentDescription(app.t("product.share", "name" to ""), substring = true))
        name[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        val sent = sharedText()
        assertTrue(sent, sent.endsWith("/products/wireless-earbuds"))
    }

    /** What the last share sheet was handed. */
    private fun sharedText(): String {
        val started = org.robolectric.Shadows.shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>()).nextStartedActivity
            ?: error("no share sheet was opened")
        assertEquals(android.content.Intent.ACTION_CHOOSER, started.action)
        @Suppress("DEPRECATION")
        val inner = started.getParcelableExtra<android.content.Intent>(android.content.Intent.EXTRA_INTENT) ?: error("no intent in the sheet")
        return inner.getStringExtra(android.content.Intent.EXTRA_TEXT).orEmpty()
    }

    /** The account's affiliate card: Open for a member. */
    @Test fun aMembersAccountOffersTheirProgramme() {
        val app = model(Language.EN, variant = "member")
        compose.setContent { NetLetApp(app, Tab.PROFILE.route) }
        compose.waitUntilAtLeastOneExists(hasText(app.t("affiliate.promoOpen")), timeoutMillis = 20_000)
        compose.onNodeWithText(app.t("affiliate.promoOpen")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("affiliate.yourCode")), timeoutMillis = 20_000)
    }

    /** A product whose seller takes requests: the panel opens, and Send with no price says so under the box. */
    @Test fun askingForAPriceSaysAMissingPriceEn() = askingForAPrice(Language.EN)

    @Test fun askingForAPriceSaysAMissingPriceAr() = askingForAPrice(Language.AR)

    private fun askingForAPrice(language: Language) {
        val app = model(language, variant = "asking")
        compose.setContent { NetLetApp(app, "product/wireless-earbuds") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("offers.heading")), timeoutMillis = 20_000)
        swipeUntilNearTop(app.t("offers.heading"))
        compose.onNodeWithText(app.t("offers.heading")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("offers.send")), timeoutMillis = 5_000)
        swipeUntilNearTop(app.t("offers.yourPrice"))
        compose.onNodeWithText(app.t("offers.send")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("offers.priceNeeded")), timeoutMillis = 5_000)
        swipeUntilNearTop(app.t("offers.heading"))
        compose.onRoot().captureRoboImage("build/shots/36-price-ask-${language.code}.png")
    }

    /** Preferences' currency: the row opens the list with the feed's credit, and a choice is the shop's at once. */
    @Test fun aCurrencyIsChosenFromPreferences() {
        val app = model(Language.EN, variant = "shopper")
        compose.setContent { NetLetApp(app, "preferences") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("currency.title")), timeoutMillis = 20_000)
        swipeUntilNearTop(app.t("currency.title"))
        compose.onNodeWithContentDescription(app.t("currency.title"), substring = true).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("currency.source")), timeoutMillis = 5_000)
        compose.onNodeWithText("Euro (EUR)").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
        org.junit.Assert.assertEquals("EUR", app.currency)
        org.junit.Assert.assertTrue(app.price(com.netlet.marketplace.core.Money(10_000)).startsWith("≈ "))
    }

    /** "Your profile"'s password: Change opens the three boxes and the meter; Change password says what is missing under each. */
    @Test fun profilePasswordEn() = profilePassword(Language.EN)

    @Test fun profilePasswordAr() = profilePassword(Language.AR)

    private fun profilePassword(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "profile-details") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("profile.change")), timeoutMillis = 20_000)
        // Brought up from under the tab bar first, as a thumb would.
        swipeUntilNearTop(app.t("account.password"))
        compose.onNodeWithText(app.t("profile.change")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("account.currentPassword")), timeoutMillis = 5_000)
        swipeUntilNearTop(app.t("account.currentPassword"))
        val boxes = compose.onAllNodes(hasSetTextAction())
        val count = boxes.fetchSemanticsNodes().size
        boxes[count - 2].performTextInput("short")
        compose.onNodeWithText(app.t("account.changePassword")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("account.currentPasswordRequired")), timeoutMillis = 5_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("auth.passwordNeedsRules")), timeoutMillis = 5_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/33-profile-password-${language.code}.png")
    }

    /**
     * The profile photo on "Your profile": the default avatar is offered to
     * be changed on the picture itself; a saved photo is drawn there and on
     * the account's card, and Remove asks first and brings the default back.
     */
    private fun profilePhoto(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "profile-details") }
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("profilePhoto.add")), timeoutMillis = 20_000)
        compose.waitForIdle()
        // A photo saved through the recorded upload, as the picker's choice would be.
        val jpeg = ApplicationProvider.getApplicationContext<Context>().assets.open("demo.profile.photo.jpg").use { it.readBytes() }
        app.scope.launch { app.profilePhoto.save(jpeg, com.netlet.marketplace.app.ProfilePhotoModel.decode(jpeg)!!) }
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("profilePhoto.change")), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("profilePhoto.remove")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/150-profile-photo-${language.code}.png")
        compose.onAllNodesWithText(app.t("profilePhoto.remove"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("profilePhoto.removeBody")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("profilePhoto.remove")).onLast().performClick()
        compose.waitUntilAtLeastOneExists(hasText(app.t("profilePhoto.removed")), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("profilePhoto.add")), timeoutMillis = 20_000)
        org.junit.Assert.assertNull(app.profilePhoto.image)
    }

    /**
     * "Where you're signed in" on Your profile, from the recorded answers:
     * this phone first and marked, each device by the server's name, and a
     * device signed out only behind its question.
     */
    private fun signedInDevices(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "profile-details") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("profile.change")), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("sessions.title")), timeoutMillis = 20_000)
        swipeUntilNearTop(app.t("sessions.title"))
        compose.waitUntilAtLeastOneExists(hasText(app.t("sessions.thisDevice")), timeoutMillis = 5_000)
        compose.waitUntilAtLeastOneExists(hasText("Chrome on Windows", substring = true), timeoutMillis = 5_000)
        compose.waitUntilAtLeastOneExists(hasTestTag("sessions-sign-out-others"), timeoutMillis = 5_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/265-signed-in-devices-${language.code}.png")
        // Chrome on Windows is the last row; "Sign out" alone is that row's press, never "Sign out here".
        compose.onAllNodesWithText(app.t("sessions.signOut")).onLast().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("sessions.endTitle")), timeoutMillis = 5_000)
        compose.onAllNodesWithText(app.t("sessions.signOut")).onLast().performClick()
        compose.waitUntilAtLeastOneExists(hasText(app.t("sessions.ended")), timeoutMillis = 20_000)
    }

    @Test fun signedInDevicesEn() = signedInDevices(Language.EN)

    @Test fun signedInDevicesAr() = signedInDevices(Language.AR)

    @Test fun profilePhotoEn() = profilePhoto(Language.EN)

    @Test fun profilePhotoAr() = profilePhoto(Language.AR)

    /** The account's card draws the default avatar, never an initial. */
    @Test fun accountAvatarEn() {
        val app = model(Language.EN, variant = "shopper")
        compose.setContent { NetLetApp(app, "profile") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("account.myOrders")), timeoutMillis = 20_000)
        val name = app.session.user?.name
        org.junit.Assert.assertNotNull(name)
        // The name's card holds no initial (the points coin's own "N" further down is NetLet's mark).
        compose.waitUntilAtLeastOneExists(hasText(name!!), timeoutMillis = 20_000)
        assertEquals("no initial in place of a photo", 0, compose.onAllNodes(hasText(name.take(1).uppercase()) and hasText(name)).fetchSemanticsNodes().size)
        val jpeg = ApplicationProvider.getApplicationContext<Context>().assets.open("demo.profile.photo.jpg").use { it.readBytes() }
        app.scope.launch { app.profilePhoto.save(jpeg, com.netlet.marketplace.app.ProfilePhotoModel.decode(jpeg)!!) }
        // Reading the screen's nodes lets the main looper run the save's last step;
        // reading the model alone does not, and the save never finished.
        compose.waitUntil(20_000) { compose.onAllNodes(isRoot()).fetchSemanticsNodes().isNotEmpty() && app.profilePhoto.image != null }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/151-account-photo-en.png")
    }

    /**
     * The address book as the iPhone's: the account's default marked and rimmed,
     * "Set as default" on the other writing it up, and the pencil opening the
     * address as saved, a renamed one saved without asking "Is this your address?".
     */
    private fun addressBookDefaults(language: Language) {
        val app = model(language, variant = "book")
        compose.setContent { NetLetApp(app, "addresses") }
        compose.waitUntilAtLeastOneExists(hasText("Office"), timeoutMillis = 20_000)
        compose.waitUntil(10_000) { app.delivery.accountDefaults?.addressId == 7 }
        compose.onNode(hasText(app.t("address.default"))).assertExists()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/234-address-book-${language.code}.png")
        compose.onNode(hasContentDescription(app.t("address.makeDefault") + " — Office")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(10_000) { app.toastText == app.t("defaults.addressSaved", "label" to "\u2068Office\u2069") }
        compose.waitUntil(10_000) { app.delivery.inUse?.id == 8 && app.delivery.accountDefaults?.addressId == 8 }
        compose.onNode(hasContentDescription(app.t("address.makeDefault") + " — Home")).assertExists()
        // The pencil opens Office as saved.
        compose.onNode(hasContentDescription(app.t("address.editTitle") + " — Office")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("address.editTitle")), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText("Ahmad Al-Jaber") and hasContentDescription(app.t("address.street")), timeoutMillis = 10_000)
        compose.onNode(hasContentDescription(app.t("address.label"))).performTextClearance()
        compose.onNode(hasContentDescription(app.t("address.label"))).performTextInput("Work")
        compose.onAllNodesWithText(app.t("address.save")).onLast().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        // Only its name changed: saved at once, never asked "Is this your address?".
        compose.waitUntil(10_000) { app.toastText == app.t("address.saved") }
        compose.onAllNodes(hasText(app.t("address.confirmTitle"))).assertCountEquals(0)
        compose.waitUntilAtLeastOneExists(hasText(app.t("address.add")), timeoutMillis = 20_000)
    }

    @Test fun addressBookDefaultsEn() = addressBookDefaults(Language.EN)

    @Test fun addressBookDefaultsAr() = addressBookDefaults(Language.AR)

    /** The address book's "Add an address" opens the form: it was drawn inside a second scrolling page and could not be measured. */
    @Test fun addressBookOpensTheFormEn() {
        val app = model(Language.EN, variant = "shopper")
        compose.setContent { NetLetApp(app, "addresses") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("address.add")), timeoutMillis = 20_000)
        compose.onNodeWithText(app.t("address.add")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("address.addTitle")), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("pin.findTitle")), timeoutMillis = 20_000)
    }

    /**
     * A new address with a pin: the map opens under a still pin and reads the
     * address there, "Pin it here" fills the empty boxes pale orange, and Save
     * asks "Is this your address?" before anything is saved.
     */
    private fun addressPin(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "addresses") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("address.add")), timeoutMillis = 20_000)
        compose.onNodeWithText(app.t("address.add")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("pin.drop")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("pin.drop"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        // The recorded answer for any pin: Rumaithiya, block 5, street 52, house 6A.
        val shown = com.netlet.marketplace.model.AddressParts(area = "Rumaithiya", block = "5", street = "52", building = "6A").line(language, app.kuwait)
        compose.waitUntilAtLeastOneExists(hasText(shown), timeoutMillis = 20_000)
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/152-pin-picker-${language.code}.png")
        compose.onAllNodesWithText(app.t("pin.confirm")).onLast().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("pin.filled")), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("pin.pinnedAt", "place" to "\u2068$shown\u2069")), timeoutMillis = 20_000)
        // The boxes the pin filled hold its answer.
        compose.waitUntilAtLeastOneExists(hasText("52") and hasContentDescription(app.t("address.street")), timeoutMillis = 20_000)
        compose.onNode(hasContentDescription(app.t("address.label"))).performTextInput(if (language == Language.AR) "البيت" else "Home")
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/153-pin-filled-${language.code}.png")
        compose.onAllNodesWithText(app.t("address.save")).onLast().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("address.confirmTitle")), timeoutMillis = 20_000)
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/154-address-confirm-${language.code}.png")
        // Edit goes back to the form as it was, and Yes saves.
        compose.onAllNodesWithText(app.t("address.confirmEdit")).onLast().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(20_000) { compose.onAllNodes(hasText(app.t("address.confirmTitle"))).fetchSemanticsNodes().isEmpty() }
        compose.onAllNodesWithText(app.t("address.save")).onLast().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("address.confirmYes")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("address.confirmYes")).onLast().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("address.add")), timeoutMillis = 20_000)
    }

    @Test fun addressPinEn() = addressPin(Language.EN)

    @Test fun addressPinAr() = addressPin(Language.AR)

    /** An account made with a phone has no password: the card offers to set one. */
    @Test fun profileNoPasswordEn() = shoot("33-profile-no-password", Language.EN, "profile-details", "account.setPassword", variant = "phone")

    /** Deleting the account: what goes, the points, and the press that asks for the password. */
    @Test fun deleteAccountEn() = deleteAccount(Language.EN)

    @Test fun deleteAccountAr() = deleteAccount(Language.AR)

    private fun deleteAccount(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "profile-details") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("account.deleteTitle")), timeoutMillis = 20_000)
        swipeUntilNearTop(app.t("account.deleteTitle"))
        compose.onNodeWithText(app.t("account.deleteTitle")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("account.deleteStart")), timeoutMillis = 10_000)
        swipeUntilNearTop(app.t("account.deleteTitle"))
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/34-delete-account-${language.code}.png")
        // Pressed with no password: said under the press, and nothing is asked.
        compose.onNodeWithText(app.t("account.deleteStart")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("account.currentPasswordRequired")), timeoutMillis = 5_000)
        val boxes = compose.onAllNodes(hasSetTextAction())
        boxes[boxes.fetchSemanticsNodes().size - 1].performTextInput("a long enough password")
        compose.onNodeWithText(app.t("account.deleteStart")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("account.deleteConfirmTitle")), timeoutMillis = 5_000)
        compose.onRoot().captureRoboImage("build/shots/34-delete-account-ask-${language.code}.png")
    }

    /** The product page's "Add to Frequently bought", for somebody signed in. */
    @Test fun frequentButtonEn() = frequentButton(Language.EN)

    @Test fun frequentButtonAr() = frequentButton(Language.AR)

    private fun frequentButton(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "product/wireless-earbuds") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("frequent.productAdd"), substring = true), timeoutMillis = 20_000)
        swipeUntilNearTop(app.t("frequent.productNote"))
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/32-frequent-button-${language.code}.png")
    }

    /** The by-id recording's four products, as though this phone had opened them. */
    private val opened = listOf("216", "10", "223", "8")

    @Test fun historyEn() = shoot("29-history", Language.EN, "history", "history.intro", viewed = opened, waitText = { it.t("cart.chooseAll") })

    @Test fun historyAr() = shoot("29-history", Language.AR, "history", "history.intro", viewed = opened, waitText = { it.t("cart.chooseAll") })

    @Test fun historyEmptyEn() = shoot("29-history-empty", Language.EN, "history", "history.empty")

    /** The home page with this phone's history: Previously viewed and its way to manage it. */
    @Test fun previouslyViewedEn() = previouslyViewed(Language.EN)

    @Test fun previouslyViewedAr() = previouslyViewed(Language.AR)

    private fun previouslyViewed(language: Language) {
        val app = model(language, viewed = opened)
        compose.setContent { NetLetApp(app, "home") }
        // The shelf is below the refurbished one, so it is composed only once the page has moved to it.
        compose.waitUntil(20_000) { app.home.catalogue is com.netlet.marketplace.app.LoadState.Loaded }
        swipeUntilComposed(app.t("history.manage"))
        compose.waitUntilAtLeastOneExists(hasText(app.t("history.manage")), timeoutMillis = 20_000)
        swipeUntilNearTop(app.t("history.manage"))
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/30-previously-viewed-${language.code}.png")
    }

    /** A node whose test tag starts with `prefix`, as every product card's (`card-<id>`) does. */
    private fun hasTestTagPrefix(prefix: String) = androidx.compose.ui.test.SemanticsMatcher("test tag starts with $prefix") {
        it.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.TestTag) { null }?.startsWith(prefix) == true
    }

    /**
     * Swipes the page in short steps until the words sit in its top part.
     * Never `performScrollTo` where the page has to move: its animated scroll
     * never settles under the queued test dispatcher, and the test runs out
     * of memory waiting (it did, at the product page's reviews).
     */
    private fun swipeUntilNearTop(text: String) = swipeUntilNearTop(hasText(text))

    /** The same for the first node a matcher finds: a band whose words are its description, say. */
    private fun swipeUntilNearTop(matcher: androidx.compose.ui.test.SemanticsMatcher) {
        var last = Float.NaN
        repeat(20) {
            val node = compose.onAllNodes(matcher)[0].fetchSemanticsNode()
            val height = compose.onRoot().fetchSemanticsNode().size.height
            // Its unclipped place: `boundsInRoot` is cut to what is on screen, so words below it read as 0.
            val top = node.positionInRoot.y
            if (top >= 0f && top < height * 0.35f) return
            // At the page's end a swipe only stretches it, and a press on a page still
            // stretching stops the stretch rather than pressing what is under the finger.
            if (top == last) return
            last = top
            // Above the screen it is brought down; below, up.
            if (top < 0f) compose.onRoot().performTouchInput { swipeDown(startY = height * 0.3f, endY = height * 0.6f) }
            else compose.onRoot().performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.4f) }
            compose.waitForIdle()
            settle(matcher)
        }
    }

    /**
     * Lets the clock run until the page has stopped moving. A swipe that sends
     * the tab bar away starts its slide mid-swipe, and under the test's queued
     * dispatcher the swipe's last movement and its fling can still be waiting
     * when `waitForIdle` returns — a press straight after then lands on a page
     * that goes on scrolling under it.
     */
    private fun settle(matcher: androidx.compose.ui.test.SemanticsMatcher) {
        var last = Float.NaN
        repeat(20) {
            val top = compose.onAllNodes(matcher).fetchSemanticsNodes().firstOrNull()?.positionInRoot?.y ?: return
            if (top == last) return
            last = top
            compose.mainClock.advanceTimeBy(250)
            compose.waitForIdle()
        }
    }

    /** The product page's reviews: the summary, the shares, the order and a review. */
    private fun productReviews(language: Language) {
        val app = model(language)
        compose.setContent { NetLetApp(app, "product/wireless-earbuds") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("review.verifiedNote")), timeoutMillis = 20_000)
        compose.waitForIdle()
        swipeUntilNearTop(app.t("review.heading"))
        compose.onRoot().captureRoboImage("build/shots/28-product-reviews-${language.code}.png")
    }

    @Test fun productReviewsEn() = productReviews(Language.EN)

    @Test fun productReviewsAr() = productReviews(Language.AR)

    /**
     * A store's page: who it is and how it delivers, its shelf narrowed by a
     * department chip and by its own search past a dozen products, and what
     * shoppers said, at the foot.
     */
    private fun storePage(language: Language) {
        val app = model(language)
        compose.setContent { NetLetApp(app, "store/acme") }
        compose.waitUntilAtLeastOneExists(hasText("Acme Home"), timeoutMillis = 20_000)
        compose.waitForIdle()
        val delivery = app.t("stores.deliveryFeeFreeOver", "fee" to app.price(com.netlet.marketplace.core.Money(1500)), "threshold" to app.price(com.netlet.marketplace.core.Money(20000)))
        compose.onAllNodesWithText(delivery)[0].assertExists()
        compose.onAllNodesWithText(app.t("badge.fastShipping"))[0].assertExists()
        compose.onAllNodesWithText(app.t("storePay.payWith"), substring = true)[0].assertExists()
        compose.onRoot().captureRoboImage("build/shots/129-store-${language.code}.png")
        // One department: only its products are left.
        val electronics = app.t("category.electronics") + " · 1"
        swipeUntilComposed(electronics)
        compose.onAllNodesWithText(electronics)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText("iPhone test phone"), timeoutMillis = 10_000)
        compose.waitForIdle()
        assertTrue("the other departments' products are gone", compose.onAllNodesWithText("Cotton shirt").fetchSemanticsNodes().isEmpty())
        // Everything again, then the store's own search.
        compose.onAllNodesWithText(app.t("stores.allDepartments") + " · 21")[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.onAllNodesWithContentDescription(app.t("stores.searchLabel", "name" to "Acme Home"))[0].performTextInput("trainers")
        compose.waitUntilAtLeastOneExists(hasText("Running trainers"), timeoutMillis = 10_000)
        compose.waitForIdle()
        assertTrue("only what the words find", compose.onAllNodesWithText("iPhone test phone").fetchSemanticsNodes().isEmpty())
        compose.onAllNodesWithContentDescription(app.t("stores.searchLabel", "name" to "Acme Home"))[0].performTextReplacement("")
        swipeUntilComposed(app.t("stores.reviewsTitle"))
        swipeUntilNearTop(app.t("stores.reviewsTitle"))
        compose.onAllNodesWithText("Sturdy and easy to fit")[0].assertExists()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/130-store-reviews-${language.code}.png")
    }

    @Test fun storePageEn() = storePage(Language.EN)

    @Test fun storePageAr() = storePage(Language.AR)

    /** Every store as a square; a press opens that store's page. */
    private fun storesList(language: Language) {
        val app = model(language)
        compose.setContent { NetLetApp(app, "stores") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("stores.countMany", "count" to 2)), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/131-stores-${language.code}.png")
        compose.onAllNodesWithContentDescription("Gadget Hub", substring = true)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("stores.products")), timeoutMillis = 20_000)
    }

    @Test fun storesListEn() = storesList(Language.EN)

    @Test fun storesListAr() = storesList(Language.AR)

    /** The stores selling what a search found lead its results; "Sold by" on a product opens its store. */
    @Test fun theStoresLeadASearchAndSoldByOpensTheStore() {
        val app = model(Language.EN)
        compose.setContent { NetLetApp(app, "search?q=watch") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("browse.shopByStore")), timeoutMillis = 20_000)
        compose.onAllNodesWithContentDescription("Gadget Hub", substring = true)[0].assertExists()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/132-search-stores-en.png")
    }

    @Test fun soldByOpensTheStore() {
        val app = model(Language.EN)
        compose.setContent { NetLetApp(app, "product/wireless-earbuds") }
        val soldBy = app.t("browse.soldBy", "name" to "Acme Electronics")
        compose.waitUntilAtLeastOneExists(hasText(soldBy), timeoutMillis = 20_000)
        compose.onAllNodesWithText(soldBy)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("stores.products")), timeoutMillis = 20_000)
        compose.onAllNodesWithText("Acme Home")[0].assertExists()
    }

    /**
     * A list opened by its link, signed in: who the gift is from starts as the
     * account's first name; a present with sizes asks which before it is
     * claimed; a name carrying a phone number is refused under its box and
     * nothing is claimed; a name the owner may see claims it.
     */
    private fun giftList(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "gift/3Uw_z-D7MEV5zRx9dULTA3MyjvZLZnm9") }
        compose.waitUntilAtLeastOneExists(hasText("Noura's birthday"), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText("Linen shirt"), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onAllNodesWithText(app.t("gift.fromTitle"))[0].assertExists()
        val nameBox = compose.onAllNodesWithContentDescription(app.t("gift.fromNameLabel"))[0]
        nameBox.assertTextContains("Noura")
        compose.onRoot().captureRoboImage("build/shots/133-gift-list-${language.code}.png")
        // The shirt has sizes: a press before one is chosen asks which, and claims nothing.
        swipeUntilComposed("Size M please")
        compose.onAllNodesWithText(app.t("gift.claim"))[1].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("gift.chooseFirst")), timeoutMillis = 5_000)
        assertTrue("nothing claimed", app.toastText == null)
        // A name with a phone number in it is refused under its box, and nothing is claimed.
        swipeBackUntilComposed(app.t("gift.fromNameLabel"))
        compose.onAllNodesWithContentDescription(app.t("gift.fromNameLabel"))[0].performTextReplacement("Mona 99887766")
        compose.onAllNodesWithText(app.t("gift.claim"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("wishlist.giverNameContact")), timeoutMillis = 5_000)
        assertTrue("nothing claimed", app.toastText == null)
        // A name the owner may see claims it, puts it in the bag and says so.
        compose.onAllNodesWithContentDescription(app.t("gift.fromNameLabel"))[0].performTextReplacement("Uncle Salem")
        compose.waitForIdle()
        assertTrue("the refusal goes with the fix", compose.onAllNodesWithText(app.t("wishlist.giverNameContact")).fetchSemanticsNodes().isEmpty())
        compose.onAllNodesWithText(app.t("gift.claim"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("gift.yours"), substring = true), timeoutMillis = 10_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/134-gift-claimed-${language.code}.png")
    }

    @Test fun giftListEn() = giftList(Language.EN)

    @Test fun giftListAr() = giftList(Language.AR)

    /**
     * Finding a list signed out: two letters at least, said under the box; a
     * name finds the list, which says a guest stays anonymous; a claim is
     * remembered on the phone, to be sent with the order that buys it.
     */
    private fun giftLookup(language: Language) {
        val app = model(language)
        compose.setContent { NetLetApp(app, "gifts") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("gift.heading")), timeoutMillis = 20_000)
        val box = compose.onAllNodesWithContentDescription(app.t("gift.lookupLabel"))[0]
        box.performTextInput("N")
        compose.onAllNodesWithText(app.t("gift.lookupSubmit"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("gift.lookupInvalid")), timeoutMillis = 5_000)
        compose.onAllNodesWithContentDescription(app.t("gift.lookupLabel"))[0].performTextReplacement("Noura")
        compose.onAllNodesWithText(app.t("gift.lookupSubmit"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText("Noura's birthday"), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText("Wireless earbuds"), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("gift.fromSignedOut"))[0].assertExists()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/135-gift-lookup-${language.code}.png")
        swipeUntilComposed("Wireless earbuds")
        compose.onAllNodesWithText(app.t("gift.claim"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(10_000) { app.heldGifts.holds("3Uw_z-D7MEV5zRx9dULTA3MyjvZLZnm9", "216") }
    }

    @Test fun giftLookupEn() = giftLookup(Language.EN)

    @Test fun giftLookupAr() = giftLookup(Language.AR)

    /**
     * The Wishlists tab of Saved items and wishlists starts with "Buy someone a
     * gift", on the owner's word: at the top, above the Public and Private
     * tiles, and never under the private lists once Private is open.
     */
    @Test fun theWishlistsTabFindsSomebodyElsesList() {
        val app = model(Language.EN, variant = "shopper")
        compose.setContent { NetLetApp(app, "saved-wishlists") }
        compose.waitUntilAtLeastOneExists(hasTestTag("wish-tile-public"), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("gift.heading"))[0].assertExists()
        compose.onAllNodesWithContentDescription(app.t("gift.lookupLabel"))[0].assertExists()
        val finder = compose.onNodeWithTag("gift-finder-card").fetchSemanticsNode().positionInRoot.y
        val tiles = compose.onNodeWithTag("wish-tile-public").fetchSemanticsNode().positionInRoot.y
        assertTrue("the finder is not above the tiles ($finder, $tiles)", finder < tiles)
        compose.onNodeWithTag("wish-tile-private").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
        assertEquals("the finder is drawn twice", 1, compose.onAllNodesWithTag("gift-finder-card").fetchSemanticsNodes().size)
        assertTrue("the finder moved under the private lists",
            compose.onNodeWithTag("gift-finder-card").fetchSemanticsNode().positionInRoot.y < compose.onNodeWithTag("wish-tile-private").fetchSemanticsNode().positionInRoot.y)
    }

    /**
     * The Wishlists tab is two tiles, Public and Private, none open to start
     * with; a press opens that kind's lists, the number family find them by
     * and a new list of that kind, whose Create says what it needs.
     */
    private fun wishlistTiles(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "saved-wishlists") }
        compose.waitUntilAtLeastOneExists(hasTestTag("wish-tile-public"), timeoutMillis = 20_000)
        compose.onNodeWithTag("wish-tile-private").assertExists()
        assertTrue("none open to start with", compose.onAllNodesWithTag("wish-group-public").fetchSemanticsNodes().isEmpty())
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/204-wishlist-tiles-${language.code}.png")
        compose.onNodeWithTag("wish-tile-public").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasTestTag("wish-list-24"), timeoutMillis = 20_000)
        compose.onNodeWithTag("wish-phone").assertExists()
        assertTrue("one kind open at a time", compose.onAllNodesWithTag("wish-group-private").fetchSemanticsNodes().isEmpty())
        val create = hasText(app.t("wish.create")) and hasAnyAncestor(hasTestTag("wish-new-public"))
        swipeUntilNearTop(hasTestTag("wish-new-public"))
        compose.onNode(create).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("wish.newListNameNeeded")), timeoutMillis = 5_000)
        compose.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("wish-new-public"))).performTextInput("Eid")
        assertTrue("the problem goes with the fix", compose.onAllNodesWithText(app.t("wish.newListNameNeeded")).fetchSemanticsNodes().isEmpty())
        compose.onNode(create).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        // Made: the box is emptied for the next one.
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Eid").fetchSemanticsNodes().isEmpty() }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/205-wishlist-public-${language.code}.png")
    }

    @Test fun wishlistTilesEn() = wishlistTiles(Language.EN)

    @Test fun wishlistTilesAr() = wishlistTiles(Language.AR)

    /**
     * A list opened by its owner: each item's note, moved to Saved items with
     * the toast saying where it went, and the bin asking first, Cancel
     * keeping the item.
     */
    private fun wishlistItems(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "wishlist/24") }
        compose.waitUntilAtLeastOneExists(hasTestTag("wish-item-10"), timeoutMillis = 20_000)
        compose.onAllNodesWithText("Size M please")[0].assertExists()
        compose.onNodeWithTag("wish-move-saved-9").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(10_000) { app.toastText == app.t("wish.movedToSaved") }
        repeat(15) {
            if (compose.onAllNodesWithTag("wish-remove-11").fetchSemanticsNodes().isNotEmpty()) return@repeat
            val height = compose.onRoot().fetchSemanticsNode().size.height
            compose.onRoot().performTouchInput { swipeUp(startY = height * 0.75f, endY = height * 0.4f) }
            compose.waitForIdle()
        }
        compose.onNodeWithTag("wish-remove-11").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("wish.removeAsk")), timeoutMillis = 5_000)
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/206-wishlist-remove-${language.code}.png")
        compose.onNode(hasText(app.t("common.cancel"))).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(5_000) { compose.onAllNodesWithText(app.t("wish.removeAsk")).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithTag("wish-item-11").assertExists()
    }

    /**
     * The wishlists, on the owner's word: each list's card shows the photos of
     * what is on it, the number has a pencil that opens its form on it and a
     * bin that asks first, and Cancel keeps the number.
     */
    private fun wishlistNumber(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "saved-wishlists") }
        compose.waitUntilAtLeastOneExists(hasTestTag("wish-tile-public"), timeoutMillis = 20_000)
        compose.onNodeWithTag("wish-tile-public").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasTestTag("wish-phone-edit"), timeoutMillis = 20_000)
        compose.onNodeWithTag("wish-phone-remove").assertExists()
        assertTrue("the bin is a picture, not the words", compose.onAllNodesWithText(app.t("wish.phoneClear")).fetchSemanticsNodes().isEmpty())
        compose.waitUntilAtLeastOneExists(hasTestTag("wish-photos-24"), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/254-wishlist-card-${language.code}.png")

        compose.onNodeWithTag("wish-phone-remove").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("wish.phoneRemoveAsk")), timeoutMillis = 5_000)
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/254-wishlist-number-remove-${language.code}.png")
        compose.onNode(hasText(app.t("common.cancel"))).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(5_000) { compose.onAllNodesWithText(app.t("wish.phoneRemoveAsk")).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithTag("wish-phone-edit").assertExists()

        compose.onNodeWithTag("wish-phone-edit").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasTestTag("wish-phone-cancel"), timeoutMillis = 5_000)
        compose.onAllNodesWithText("5500 1122")[0].assertExists()
        compose.onNodeWithTag("wish-phone-cancel").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasTestTag("wish-phone-edit"), timeoutMillis = 5_000)
    }

    @Test fun wishlistNumberEn() = wishlistNumber(Language.EN)

    @Test fun wishlistNumberAr() = wishlistNumber(Language.AR)

    /** A private list has no name for visitors and no note for whoever buys, on the owner's word: nobody visits it. */
    private fun wishlistPrivate(language: Language) {
        val app = model(language, variant = "privatelist")
        compose.setContent { NetLetApp(app, "wishlist/24") }
        compose.waitUntilAtLeastOneExists(hasTestTag("wish-item-10"), timeoutMillis = 20_000)
        assertTrue("a private list asks for a name for visitors", compose.onAllNodesWithTag("wish-shown-as").fetchSemanticsNodes().isEmpty())
        assertTrue("a private list asks for a note for a buyer", compose.onAllNodesWithTag("wish-note-field").fetchSemanticsNodes().isEmpty())
        assertTrue("a private list shows a note meant for a buyer", compose.onAllNodesWithText("Size M please").fetchSemanticsNodes().isEmpty())
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/255-wishlist-private-${language.code}.png")
    }

    @Test fun wishlistPrivateEn() = wishlistPrivate(Language.EN)

    @Test fun wishlistPrivateAr() = wishlistPrivate(Language.AR)

    /** A public list keeps both. */
    @Test fun wishlistPublicKeepsItsNotes() {
        val app = model(Language.EN, variant = "shopper")
        compose.setContent { NetLetApp(app, "wishlist/24") }
        compose.waitUntilAtLeastOneExists(hasTestTag("wish-item-10"), timeoutMillis = 20_000)
        compose.onNodeWithTag("wish-shown-as").assertExists()
        assertTrue(compose.onAllNodesWithTag("wish-note-field").fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun wishlistItemsEn() = wishlistItems(Language.EN)

    @Test fun wishlistItemsAr() = wishlistItems(Language.AR)

    /** Swipes the page up until a node with this tag is composed: a lazy list composes only what is near the screen. */
    private fun swipeUntilTagComposed(tag: String) {
        repeat(25) {
            if (compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()) return
            val height = compose.onRoot().fetchSemanticsNode().size.height
            compose.onRoot().performTouchInput { swipeUp(startY = height * 0.75f, endY = height * 0.35f) }
            compose.waitForIdle()
        }
    }

    /**
     * An arrived parcel a delivery company carried: rated on its three parts
     * (Save with a part missing says so), then reported for damage, each
     * problem said under its box with Send and the report filed once fixed.
     */
    private fun parcelCare(language: Language) {
        val app = model(language, variant = "carried")
        val key = "v35|dorder"
        val press = androidx.compose.ui.semantics.SemanticsActions.OnClick
        compose.setContent { NetLetApp(app, "order/NL-20261208-4V8PC") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("cart.subtotal")), timeoutMillis = 20_000)
        swipeUntilTagComposed("rate-save-$key")
        swipeUntilNearTop(hasTestTag("parcel-care"))
        compose.onNodeWithTag("rate-save-$key").performSemanticsAction(press)
        compose.waitUntilAtLeastOneExists(hasTestTag("rate-problem"), timeoutMillis = 5_000)
        for ((part, star) in listOf("speed" to 5, "condition" to 4, "conduct" to 5)) compose.onNodeWithTag("rate-$part-$star").performSemanticsAction(press)
        assertTrue("the problem goes with the fix", compose.onAllNodesWithTag("rate-problem").fetchSemanticsNodes().isEmpty())
        compose.onAllNodesWithText(app.t("delivery.overall"))[0].assertExists()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/207-parcel-rate-${language.code}.png")
        compose.onNodeWithTag("rate-save-$key").performSemanticsAction(press)
        compose.waitUntil(10_000) { app.toastText == app.t("delivery.saved", "days" to app.reference.rules.orders.ratingWindowDays) }
        // The damage report: its one item chosen to start with; Send says what is missing.
        swipeUntilTagComposed("claim-report-$key")
        compose.onNodeWithTag("claim-report-$key").performSemanticsAction(press)
        compose.waitUntilAtLeastOneExists(hasTestTag("claim-send-$key"), timeoutMillis = 5_000)
        swipeUntilTagComposed("claim-send-$key")
        compose.onNodeWithTag("claim-send-$key").performSemanticsAction(press)
        compose.waitUntilAtLeastOneExists(hasText(app.t("claims.needsDescription")), timeoutMillis = 5_000)
        val form = hasAnyAncestor(hasTestTag("claim-form-$key"))
        compose.onAllNodes(hasSetTextAction() and form)[1].performTextInput("The box was crushed and the glass cracked.")
        compose.onAllNodes(hasSetTextAction() and form)[2].performTextInput("http://photos.example/box.jpg")
        compose.onNodeWithTag("claim-send-$key").performSemanticsAction(press)
        compose.waitUntilAtLeastOneExists(hasText(app.t("claims.badEvidence")), timeoutMillis = 5_000)
        assertTrue("the description's problem went with its fix", compose.onAllNodesWithText(app.t("claims.needsDescription")).fetchSemanticsNodes().isEmpty())
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/208-parcel-claim-${language.code}.png")
        compose.onAllNodes(hasSetTextAction() and form)[2].performTextReplacement("https://photos.example/box.jpg")
        compose.onNodeWithTag("claim-send-$key").performSemanticsAction(press)
        compose.waitUntil(10_000) { app.toastText == app.t("claims.filed", "days" to app.reference.rules.orders.claimWindowDays) }
    }

    @Test fun parcelCareEn() = parcelCare(Language.EN)

    @Test fun parcelCareAr() = parcelCare(Language.AR)

    /** A parcel already rated and reported: its report under review, its rating open to change until its day. */
    @Test fun parcelCared() {
        val app = model(Language.EN, variant = "cared")
        compose.setContent { NetLetApp(app, "order/NL-20261208-4V8PC") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("cart.subtotal")), timeoutMillis = 20_000)
        swipeUntilTagComposed("claim-state")
        compose.onNode(hasText(app.t("claims.statusOpen"))).assertExists()
        assertTrue("an open report is not offered again", compose.onAllNodesWithTag("claim-report-v35|dorder").fetchSemanticsNodes().isEmpty())
        compose.onAllNodesWithText(app.t("delivery.openUntil", "date" to com.netlet.marketplace.ui.account.shopDate("2027-01-08T07:34:10.140Z", app.language)))[0].assertExists()
    }

    /** Every brand on the shelf, counted; a press opens everything of that brand and nothing of another. */
    private fun brandsPage(language: Language) {
        val app = model(language, variant = "brands")
        compose.setContent { NetLetApp(app, "brands") }
        compose.waitUntilAtLeastOneExists(hasText("Acme"), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("home.brandCountMany", "count" to 9))[0].assertExists()
        compose.onAllNodesWithText(app.t("home.brandCountMany", "count" to 8))[0].assertExists()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/136-brands-${language.code}.png")
        compose.onAllNodesWithContentDescription("Acme", substring = true)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        // The brand's own page: its products, none of another brand's ("9 products" is also the list's own count line).
        // The newest leads: the page drew its shelf the wrong way round, and opened on the oldest, a cushion set.
        compose.waitUntilAtLeastOneExists(hasText("Notebook set"), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onAllNodesWithText(app.t("browse.countMany", "count" to 9))[0].assertExists()
        assertTrue("only Acme's", compose.onAllNodesWithText("Cat food 2kg").fetchSemanticsNodes().isEmpty())
        compose.onRoot().captureRoboImage("build/shots/137-brand-${language.code}.png")
    }

    @Test fun brandsPageEn() = brandsPage(Language.EN)

    @Test fun brandsPageAr() = brandsPage(Language.AR)

    /**
     * Two phones side by side off the recorded comparison: one row in one
     * unit, only what differs on request, a third added from what is offered.
     */
    private fun compareProducts(language: Language) {
        val app = model(language, variant = "compare")
        compose.setContent { NetLetApp(app, "compare?ids=49,50") }
        val memory = if (language == Language.AR) "الذاكرة" else "Memory"
        fun cells(words: String) = compose.onAllNodes(androidx.compose.ui.test.hasContentDescription(words, substring = true)).fetchSemanticsNodes()
        compose.waitUntil(20_000) { cells("$memory: 12 GB").size == 2 }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/276-compare-${language.code}.png")
        compose.onNodeWithTag("compare-only-differs").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(10_000) { cells("$memory: 12 GB").isEmpty() }
        assertTrue("a row they differ in stays", cells(if (language == Language.AR) "الضمان: " else "Warranty: ").size == 2)
        compose.onNodeWithTag("compare-only-differs").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(20_000) { compose.onAllNodes(androidx.compose.ui.test.hasContentDescription(app.t("compare.addName", "name" to ""), substring = true).or(hasText(app.t("compare.add")))).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("compare-add-53").onChildren()[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(10_000) { cells("$memory: 16 GB").size == 1 }
        assertTrue("one in the table is not offered", compose.onAllNodesWithTag("compare-add-53").fetchSemanticsNodes().isEmpty())
        org.junit.Assert.assertEquals("this phone keeps it", listOf("49", "50", "53"), app.comparison.ids)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/277-compare-three-${language.code}.png")
        compose.onNodeWithTag("compare-clear").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("compare.emptyTitle")), timeoutMillis = 10_000)
    }

    @Test fun compareProductsEn() = compareProducts(Language.EN)

    @Test fun compareProductsAr() = compareProducts(Language.AR)

    /** An empty bag offers what this phone looked at, as the website's and the iPhone's do. */
    private fun emptyCartOffersWhatWasViewed(language: Language) {
        val app = model(language, variant = "compare", viewed = listOf("49", "50"))
        compose.setContent { NetLetApp(app, "cart") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("cart.empty")), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("rail.viewed.title")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/278-cart-empty-viewed-${language.code}.png")
    }

    @Test fun emptyCartOffersWhatWasViewedEn() = emptyCartOffersWhatWasViewed(Language.EN)

    @Test fun emptyCartOffersWhatWasViewedAr() = emptyCartOffersWhatWasViewed(Language.AR)

    /** The refurbished section: its own note, its departments counted, its own shelf, each card marked. */
    private fun refurbishedSection(language: Language) {
        val app = model(language)
        compose.setContent { NetLetApp(app, "refurbished") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("refurbished.note")), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText("Tablet 11 inch"), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("categories.allSub") + " · 4"), timeoutMillis = 10_000)
        compose.onAllNodesWithText(app.t("category.electronics") + " · 3")[0].assertExists()
        assertTrue("each card says it is refurbished", compose.onAllNodesWithText(app.t("refurbished.badge")).fetchSemanticsNodes().size >= 2)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/138-refurbished-${language.code}.png")
        // One department of it.
        compose.onAllNodesWithText(app.t("category.electronics") + " · 3")[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("refurbished.inDepartment", "name" to app.t("category.electronics"))), timeoutMillis = 10_000)
    }

    @Test fun refurbishedSectionEn() = refurbishedSection(Language.EN)

    @Test fun refurbishedSectionAr() = refurbishedSection(Language.AR)

    /**
     * Each page searches itself (the iPhone's and the website's): Categories finds a
     * department and the store named for it, and a department found opens the page on it.
     */
    private fun categoriesSearch(language: Language) {
        val app = model(language)
        compose.setContent { NetLetApp(app, "categories") }
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("search.inCategories")), timeoutMillis = 20_000)
        val electronics = app.t("category.electronics")
        compose.onAllNodesWithContentDescription(app.t("search.inCategories"))[0].performTextInput(electronics)
        // The grid's tiles give way to the results (in Arabic the results' heading is the page's own title, "الأقسام").
        compose.waitUntilDoesNotExist(hasContentDescription(app.t("categories.opensSubcategories"), substring = true), timeoutMillis = 10_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("categories.resultsDepartments")), timeoutMillis = 10_000)
        if (language == Language.EN) compose.waitUntilAtLeastOneExists(hasText("Acme Electronics"), timeoutMillis = 10_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/176-categories-search-${language.code}.png")
        // The department found opens the page on it: the search put away and its subcategories unfolded.
        compose.onAllNodes(hasText(electronics) and hasClickAction() and !hasSetTextAction())[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("home.viewAll")), timeoutMillis = 10_000)
        // Words nothing here answers say so, with the whole shop a press away.
        compose.onAllNodesWithContentDescription(app.t("search.inCategories"))[0].performTextInput("zzqx")
        compose.waitUntilAtLeastOneExists(hasText(app.t("search.pageNoMatch", "term" to "zzqx")), timeoutMillis = 10_000)
        compose.onAllNodesWithText(app.t("search.wholeShop", "term" to "zzqx"))[0].assertExists()
    }

    @Test fun categoriesSearchEn() = categoriesSearch(Language.EN)

    @Test fun categoriesSearchAr() = categoriesSearch(Language.AR)

    /** The Deals page narrows its deals by the words, and says how many answer. */
    private fun dealsSearch(language: Language) {
        val app = model(language)
        compose.setContent { NetLetApp(app, "deals") }
        compose.waitUntilAtLeastOneExists(hasText("Medjool dates 1 kg"), timeoutMillis = 20_000)
        val box = compose.onAllNodesWithContentDescription(app.t("search.inDeals"))[0]
        box.performTextInput("medjool")
        compose.waitUntilAtLeastOneExists(hasText(app.t("deals.searchShown", "term" to "\u2068medjool\u2069", "count" to 1)), timeoutMillis = 10_000)
        compose.onAllNodesWithText("Medjool dates 1 kg")[0].assertExists()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/177-deals-search-${language.code}.png")
        box.performTextClearance()
        box.performTextInput("zzqx")
        compose.waitUntilAtLeastOneExists(hasText(app.t("search.pageNoMatch", "term" to "zzqx")), timeoutMillis = 10_000)
        compose.onAllNodesWithText("Medjool dates 1 kg").assertCountEquals(0)
    }

    @Test fun dealsSearchEn() = dealsSearch(Language.EN)

    @Test fun dealsSearchAr() = dealsSearch(Language.AR)

    /** The refurbished section searches itself too. */
    @Test fun refurbishedSearch() {
        val app = model(Language.EN)
        compose.setContent { NetLetApp(app, "refurbished") }
        compose.waitUntilAtLeastOneExists(hasText("Tablet 11 inch"), timeoutMillis = 20_000)
        compose.onAllNodesWithContentDescription(app.t("search.inRefurbished"))[0].performTextInput("zzqx")
        compose.waitUntilAtLeastOneExists(hasText(app.t("search.pageNoMatch", "term" to "zzqx")), timeoutMillis = 10_000)
        compose.onAllNodesWithText("Tablet 11 inch").assertCountEquals(0)
    }

    /**
     * The account searches its own places: the password first, saying it is in
     * Your profile, and a press opens Your profile. Words nothing answers say so,
     * with no shop-wide search — the shop does not sell a password.
     */
    private fun accountSearch(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "profile") }
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("search.inAccount")), timeoutMillis = 20_000)
        compose.onAllNodesWithContentDescription(app.t("search.inAccount"))[0].performTextInput(app.t("account.password"))
        val within = app.t("search.within", "place" to app.t("account.sectionProfile"))
        compose.waitUntilAtLeastOneExists(hasText(within), timeoutMillis = 10_000)
        compose.onAllNodesWithText(app.t("account.myOrders")).assertCountEquals(0)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/178-account-search-${language.code}.png")
        compose.onAllNodes(hasText(app.t("account.password"), substring = true) and hasClickAction() and !hasSetTextAction())[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("profile.nameTitle")), timeoutMillis = 10_000)
    }

    @Test fun accountSearchEn() = accountSearch(Language.EN)

    @Test fun accountSearchAr() = accountSearch(Language.AR)

    @Test fun anAccountSearchThatFindsNothingSaysSoWithNoShopSearch() {
        val app = model(Language.EN, variant = "shopper")
        compose.setContent { NetLetApp(app, "profile") }
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("search.inAccount")), timeoutMillis = 20_000)
        compose.onAllNodesWithContentDescription(app.t("search.inAccount"))[0].performTextInput("zzqx")
        compose.waitUntilAtLeastOneExists(hasText(app.t("search.pageNoMatch", "term" to "zzqx")), timeoutMillis = 10_000)
        compose.onAllNodesWithText(app.t("search.wholeShop", "term" to "zzqx")).assertCountEquals(0)
    }

    /** A bag left for more than a day says so where it is seen, in the page's words. */
    @Test fun forgottenCartEn() = shoot("209-cart-forgotten", Language.EN, "cart", "", withBag = true, variant = "forgotten", waitText = { it.t("cart.recoveryTitle", "count" to 2) })

    @Test fun forgottenCartAr() = shoot("209-cart-forgotten", Language.AR, "cart", "", withBag = true, variant = "forgotten", waitText = { it.t("cart.recoveryTitle", "count" to 2) })

    /** A bag the server does not call forgotten says nothing of it. */
    @Test fun aFreshCartSaysNothingOfBeingForgotten() {
        val app = model(Language.EN, withBag = true, variant = "full")
        compose.setContent { NetLetApp(app, "cart") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("cart.subtotal"), substring = true), timeoutMillis = 20_000)
        compose.onAllNodesWithTag("cart-recovery").assertCountEquals(0)
    }

    /** A forgotten bag's note counts its hours, the server's figure. */
    @Test fun aForgottenCartSaysHowLongAgo() {
        val app = model(Language.EN, withBag = true, variant = "forgotten")
        compose.setContent { NetLetApp(app, "cart") }
        compose.waitUntilAtLeastOneExists(hasTestTag("cart-recovery"), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("cart.recoveryNote", "hours" to 30)).assertCountEquals(1)
    }

    /**
     * "See it on you" beside the size guide, where the server offers it: the
     * sheet says where the photo goes, a photo is chosen, and the drawn picture
     * comes back beside it (recorded off the local server with a stand-in model).
     */
    @Test fun tryOnEn() = tryOn(Language.EN)

    @Test fun tryOnAr() = tryOn(Language.AR)

    private fun tryOn(language: Language) {
        val app = model(language, variant = "tryon")
        val photo = java.io.ByteArrayOutputStream().also {
            android.graphics.Bitmap.createBitmap(600, 800, android.graphics.Bitmap.Config.ARGB_8888)
                .apply { eraseColor(android.graphics.Color.rgb(200, 170, 150)) }
                .compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, it)
        }.toByteArray()
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(com.netlet.marketplace.ui.product.LocalTryOnPick provides { photo }) {
                NetLetApp(app, "product/wireless-earbuds")
            }
        }
        compose.waitUntilAtLeastOneExists(hasText(app.t("product.quantity")), timeoutMillis = 20_000)
        swipeUntilTagComposed("try-on-open")
        compose.onNodeWithTag("try-on-open").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasTestTag("try-on-sheet"), timeoutMillis = 10_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("tryOn.privacy")), timeoutMillis = 10_000)
        compose.onAllNodesWithText(app.t("tryOn.choose"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("tryOn.go")), timeoutMillis = 10_000)
        compose.onAllNodesWithText(app.t("tryOn.another")).assertCountEquals(1)
        compose.onAllNodesWithText(app.t("tryOn.go"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasTestTag("try-on-result"), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("tryOn.madeByAi")).assertCountEquals(1)
        // Tried once, the button to try again goes until another photo is chosen.
        compose.onAllNodesWithText(app.t("tryOn.go")).assertCountEquals(0)
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/210-try-on-${language.code}.png")
    }

    /** Somebody signed out is asked to sign in first, every try being counted per account. */
    @Test fun tryOnAsksAGuestToSignIn() {
        val app = model(Language.EN, variant = "tryonguest")
        compose.setContent { NetLetApp(app, "product/wireless-earbuds") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("product.quantity")), timeoutMillis = 20_000)
        swipeUntilTagComposed("try-on-open")
        compose.onNodeWithTag("try-on-open").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("tryOn.signIn")), timeoutMillis = 10_000)
        compose.onAllNodesWithText(app.t("tryOn.choose")).assertCountEquals(0)
    }

    /** A product the server does not offer for trying on has no link. */
    @Test fun noTryOnWhereNotOffered() {
        val app = model(Language.EN, variant = "shopper")
        compose.setContent { NetLetApp(app, "product/wireless-earbuds") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("product.quantity")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onAllNodesWithTag("try-on-open").assertCountEquals(0)
    }

    /** A short bag is not pushed down by a field with nothing to search. */
    @Test fun aShortCartHasNoSearchField() {
        val app = model(Language.EN, withBag = true, variant = "full")
        compose.setContent { NetLetApp(app, "cart") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("cart.subtotal"), substring = true), timeoutMillis = 20_000)
        compose.onAllNodesWithContentDescription(app.t("search.inCart")).assertCountEquals(0)
    }

    /** Categories leads to the refurbished section while it holds something; the home page has its shelf. */
    @Test fun theRefurbishedSectionIsReachedFromCategoriesAndHome() {
        val app = model(Language.EN)
        compose.setContent { NetLetApp(app, "categories") }
        swipeUntilComposed(app.t("refurbished.entryNote"))
        compose.waitUntilAtLeastOneExists(hasText(app.t("refurbished.entryNote")), timeoutMillis = 20_000)
        compose.onAllNodesWithContentDescription(app.t("refurbished.entryNote"), substring = true)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("refurbished.note")), timeoutMillis = 20_000)
    }

    /**
     * The cart drawn by store: where the order goes, Acme Home's delivery with the way to free
     * delivery, Gadget Hub's free, and Saved for later under Checkout. Nothing leaves the bag
     * without being asked: the bin at one and Remove in a line's menu each ask, and Cancel keeps it.
     */
    @Test fun cartByStoreEn() = cartByStore(Language.EN)

    @Test fun cartByStoreAr() = cartByStore(Language.AR)

    private fun cartByStore(language: Language) {
        val app = model(language, withBag = true, variant = "full")
        compose.setContent { NetLetApp(app, "cart") }
        val toFree = app.t("cart.storeToFree", "amount" to app.price(com.netlet.marketplace.core.Money(10_500)))
        compose.waitUntilAtLeastOneExists(hasText(toFree), timeoutMillis = 20_000)
        // Each store's delivery is one line under its lines: Gadget Hub's is free.
        compose.onAllNodesWithText(app.t("storeDelivery.free"), substring = true)[0].assertExists()
        // Where the order goes: the address in use, read from the account's book.
        compose.waitUntilAtLeastOneExists(hasText(app.t("cart.change")), timeoutMillis = 10_000)
        val cushion = app.cart.cart!!.items.first { it.productHandle == "cushion-set" }.title(language)
        compose.onAllNodesWithText(cushion)[0].assertExists()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/141-cart-by-store-${language.code}.png")
        // The cushion set is one: its minus is a bin, and it asks first. Cancel keeps it.
        compose.onAllNodesWithContentDescription(app.t("cart.removeFromCart"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("remove.cartTitle")), timeoutMillis = 5_000)
        compose.onNodeWithText(app.t("common.cancel")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(5_000) { compose.onAllNodesWithText(app.t("remove.cartTitle")).fetchSemanticsNodes().isEmpty() }
        assertEquals(2, app.cart.cart!!.items.size)
        // The line's menu: save for later, share and remove — no View product, the photo and name open it.
        compose.onNodeWithContentDescription(app.t("cart.lineMenu", "name" to cushion)).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("cart.saveForLater")), timeoutMillis = 5_000)
        compose.onAllNodesWithText(app.t("cart.shareItem"))[0].assertExists()
        assertEquals(0, compose.onAllNodesWithText(app.t("quick.viewFull")).fetchSemanticsNodes().size)
        compose.waitForIdle()
        @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/142-cart-line-menu-${language.code}.png")
        // Remove from cart asks too.
        compose.onNodeWithText(app.t("cart.removeFromCart")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("remove.cartTitle")), timeoutMillis = 5_000)
        compose.onNodeWithText(app.t("common.cancel")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(5_000) { compose.onAllNodesWithText(app.t("remove.cartTitle")).fetchSemanticsNodes().isEmpty() }
        assertEquals(2, app.cart.cart!!.items.size)
        // Saved for later, under Checkout: the account's hearts, read back by id.
        swipeUntilComposed(app.t("cart.savedTitle"))
        compose.waitUntilAtLeastOneExists(hasText(app.t("cart.moveToCart")), timeoutMillis = 10_000)
        compose.onAllNodesWithText(app.t("product.chooseOption"))[0].assertExists()
    }

    /**
     * Each store's delivery under its lines (0085): one line saying where it
     * goes, Standard or Express and the fee, and Change. Its sheet chooses the
     * type, the door, a day and a time of day; Acme's evening on the first day
     * it offers is the server's answer, said under the store's lines after.
     */
    @Test fun storeDeliveryEn() = storeDelivery(Language.EN)

    @Test fun storeDeliveryAr() = storeDelivery(Language.AR)

    private fun storeDelivery(language: Language) {
        val app = model(language, withBag = true, variant = "full")
        compose.setContent { NetLetApp(app, "cart") }
        val acme = app.t("storeDelivery.open", "name" to (if (language == Language.AR) "أكمي للمنزل" else "Acme Home"))
        compose.waitUntilAtLeastOneExists(hasContentDescription(acme), timeoutMillis = 20_000)
        compose.onNodeWithContentDescription(acme).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("storeDelivery.typeHeading")), timeoutMillis = 5_000)
        // Acme keeps a fast fee, so Express is offered beside Standard.
        compose.onAllNodesWithText(app.t("storeDelivery.express"))[0].assertExists()
        assertEquals(0, compose.onAllNodesWithText(app.t("storeDelivery.noExpress")).fetchSemanticsNodes().size)
        val day = "2026-12-13"
        compose.onAllNodesWithText(com.netlet.marketplace.ui.cart.SlotWords.day(app, day))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("storeDelivery.pickTime")), timeoutMillis = 5_000)
        compose.onAllNodesWithText(app.t("slot.evening"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        val slot = com.netlet.marketplace.ui.cart.SlotWords.slot(app, com.netlet.marketplace.model.DeliverySlot(day, "evening"))
        compose.waitUntilAtLeastOneExists(hasText(app.t("storeDelivery.preferred", "slot" to slot)), timeoutMillis = 10_000)
        assertEquals("kept", app.cart.cart!!.store(34)!!.slotState)
        compose.waitForIdle()
        @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/143-store-delivery-${language.code}.png")
        compose.onNodeWithText(app.t("storeDelivery.done")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(5_000) { compose.onAllNodesWithText(app.t("storeDelivery.typeHeading")).fetchSemanticsNodes().isEmpty() }
        // The day chosen is said under the store's lines.
        compose.waitUntilAtLeastOneExists(hasText(slot), timeoutMillis = 5_000)
    }

    /**
     * The total and Checkout float over the tab bar while the page's own
     * Checkout is out of reach, and go once it is in view — scrolled to, the
     * page's button is the one pressed and read.
     */
    /**
     * Checkout's code, gift card and points (the iPhone's `BagSavingsCard`):
     * three circles before the ways to pay, each opening its own box. A
     * discount code takes its amount off the summary and the total, a gift card
     * pays toward what is left, and a code nobody has says "Not applied".
     */
    @Test fun checkoutSavingsEn() = checkoutSavings(Language.EN)

    @Test fun checkoutSavingsAr() = checkoutSavings(Language.AR)

    private fun checkoutSavings(language: Language) {
        val app = model(language, withBag = true, variant = "shopper")
        compose.setContent { NetLetApp(app, "checkout") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("checkout.payCod"), substring = true), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("cart.savingsHeading")), timeoutMillis = 10_000)
        val cart = app.cart.cart!!.forCheckout
        val circle = { name: String -> compose.onAllNodes(hasText(name) and androidx.compose.ui.test.hasClickAction())[0] }
        swipeUntilNearTop(app.t("cart.savingsHeading"))
        // A code nobody has: refused, and the circle says so.
        circle(app.t("cart.discountCode")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("cart.discountCode")), timeoutMillis = 5_000)
        compose.onAllNodes(hasContentDescription(app.t("cart.discountCode")) and androidx.compose.ui.test.hasSetTextAction())[0].performTextInput("WHATEVER")
        compose.onAllNodesWithText(app.t("checkout.voucherApply"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        // The demo bag's product carries its own code, a row of its own already.
        val rows = { compose.onAllNodesWithText(app.t("checkout.discountRow")).fetchSemanticsNodes().size }
        val before = rows()
        compose.waitUntilAtLeastOneExists(hasText(app.t("voucher.unknown")), timeoutMillis = 10_000)
        assertEquals("a refused code takes nothing off", before, rows())
        // The real one: its amount comes off the summary and the total.
        compose.onAllNodes(hasContentDescription(app.t("cart.discountCode")) and androidx.compose.ui.test.hasSetTextAction())[0].performTextReplacement("save10")
        compose.onAllNodesWithText(app.t("checkout.voucherApply"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("cart.codeTakesOff", "amount" to app.money(com.netlet.marketplace.core.Money(950)))), timeoutMillis = 10_000)
        compose.waitUntil(5_000) { rows() == before + 1 }
        val afterCode = cart.total - com.netlet.marketplace.core.Money(950)
        assertEquals(afterCode, app.savings.bill(cart).payable)
        compose.waitForIdle()
        @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/195-checkout-code-${language.code}.png")
        // A gift card pays toward what is left.
        circle(app.t("cart.giftCard")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("cart.giftCard")) and androidx.compose.ui.test.hasSetTextAction(), timeoutMillis = 5_000)
        compose.onAllNodes(hasContentDescription(app.t("cart.giftCard")) and androidx.compose.ui.test.hasSetTextAction())[0].performTextInput("GIFT-5KWD")
        compose.onAllNodesWithText(app.t("checkout.voucherApply"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        // In English the summary's row and the circle are both "Gift card", so wait for what the card pays.
        val paid = if (afterCode.fils < 5_000) afterCode else com.netlet.marketplace.core.Money(5_000)
        compose.waitUntilAtLeastOneExists(hasText("−" + app.money(paid)), timeoutMillis = 10_000)
        assertEquals(afterCode - paid, app.savings.bill(cart).payable)
        compose.onAllNodesWithText(app.money(afterCode - paid))[0].assertExists()
        compose.waitForIdle()
        @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/195-checkout-gift-${language.code}.png")
        // The cross asks first, and Remove takes the card off.
        compose.onNodeWithContentDescription(app.t("cart.removeCode", "code" to "GIFT5KWD")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("remove.giftTitle")), timeoutMillis = 5_000)
        compose.onAllNodes(hasText(app.t("remove.confirm")) and androidx.compose.ui.test.hasAnyAncestor(isDialog()))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
        assertEquals("", app.savings.giftCard)
        assertEquals(afterCode, app.savings.bill(cart).payable)
    }

    /**
     * Each product's own discount code at checkout (0074, the iPhone's
     * `LineCodeRow`): the demo bag's rice carries RICE10, named in the
     * summary; Remove asks first and takes it off; a code nobody has is said
     * under its box and changes nothing; the right one goes on the line, its
     * amount off this product alone.
     */
    @Test fun checkoutLineCodeEn() = checkoutLineCode(Language.EN)

    @Test fun checkoutLineCodeAr() = checkoutLineCode(Language.AR)

    private fun checkoutLineCode(language: Language) {
        val app = model(language, withBag = true, variant = "shopper")
        compose.setContent { NetLetApp(app, "checkout") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("checkout.payCod"), substring = true), timeoutMillis = 20_000)
        val click = androidx.compose.ui.semantics.SemanticsActions.OnClick
        // The summary names the code and the product it is on.
        compose.waitUntilAtLeastOneExists(hasText(app.t("checkout.lineCodeRow") + " ⁦RICE10⁩"), timeoutMillis = 10_000)
        compose.onAllNodesWithText(app.t("checkout.lineCodeOff", "amount" to app.money(com.netlet.marketplace.core.Money(950))))[0].assertExists()
        val remove = app.t("checkout.lineCodeRemoveName", "code" to "RICE10")
        swipeUntilNearTop(hasContentDescription(remove))
        compose.waitForIdle()
        @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/196-checkout-line-code-${language.code}.png")
        // Removing asks first.
        compose.onNodeWithContentDescription(remove).performSemanticsAction(click)
        compose.waitUntilAtLeastOneExists(hasText(app.t("remove.codeTitle")), timeoutMillis = 5_000)
        compose.onAllNodes(hasText(app.t("remove.confirm")) and androidx.compose.ui.test.hasAnyAncestor(isDialog()))[0].performSemanticsAction(click)
        compose.waitUntil(10_000) { app.cart.cart?.items?.none { it.code != null } == true }
        assertEquals(0, compose.onAllNodesWithText(app.t("checkout.lineCodeRow") + " ⁦RICE10⁩").fetchSemanticsNodes().size)
        // Apply on the line opens its box.
        compose.waitUntilAtLeastOneExists(hasText(app.t("checkout.lineCodeAdd")), timeoutMillis = 5_000)
        compose.onAllNodes(hasText(app.t("checkout.lineCodeAdd")) and androidx.compose.ui.test.hasClickAction())[0].performSemanticsAction(click)
        val line = app.cart.cart!!.items[0]
        val box = app.t("checkout.lineCodeLabel", "title" to line.title(language))
        compose.waitUntilAtLeastOneExists(hasContentDescription(box) and androidx.compose.ui.test.hasSetTextAction(), timeoutMillis = 5_000)
        // Empty, it says to type one.
        compose.onAllNodesWithText(app.t("checkout.lineCodeApply"))[0].performSemanticsAction(click)
        compose.waitUntilAtLeastOneExists(hasText(app.t("checkout.lineCodeEmpty")), timeoutMillis = 5_000)
        compose.onAllNodes(hasContentDescription(box) and androidx.compose.ui.test.hasSetTextAction())[0].performTextInput("WHATEVER")
        compose.onAllNodesWithText(app.t("checkout.lineCodeApply"))[0].performSemanticsAction(click)
        compose.waitUntilAtLeastOneExists(hasText(app.t("voucher.unknown")), timeoutMillis = 10_000)
        assertTrue("a refused code leaves the line as it was", app.cart.cart!!.items.none { it.code != null })
        compose.onAllNodes(hasContentDescription(box) and androidx.compose.ui.test.hasSetTextAction())[0].performTextReplacement("cushion10")
        compose.onAllNodesWithText(app.t("checkout.lineCodeApply"))[0].performSemanticsAction(click)
        compose.waitUntilAtLeastOneExists(hasText(app.t("checkout.lineCodeRow") + " ⁦CUSHION10⁩"), timeoutMillis = 10_000)
        compose.onAllNodesWithText(app.t("checkout.lineCodeOff", "amount" to app.money(com.netlet.marketplace.core.Money(950))))[0].assertExists()
        compose.onAllNodesWithText(app.t("checkout.lineBefore", "amount" to app.money(line.lineTotal)))[0].assertExists()
        // The total on Place order is the bag's with the code off.
        compose.onAllNodesWithText(app.t("checkout.placeOrder") + " · " + app.money(app.cart.cart!!.total))[0].assertExists()
        compose.waitForIdle()
        @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/196-checkout-line-code-applied-${language.code}.png")
    }

    /**
     * A product's sets and what shoppers bought with it (the iPhone's
     * `BundlesPanel` and `BoughtTogetherShelf`): the cushion set's page offers
     * the set with the store's oud perfume, its price beside what they come to
     * apart and its saving; adding it puts the set in the bag whole and says
     * so; "Frequently bought together" says "Another seller" under a card from
     * another store.
     */
    @Test fun productSetsEn() = productSets(Language.EN)

    @Test fun productSetsAr() = productSets(Language.AR)

    private fun productSets(language: Language) {
        val app = model(language, variant = "set")
        compose.setContent { NetLetApp(app, "product/cushion-set") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("bundle.heading")), timeoutMillis = 20_000)
        val name = if (language == Language.AR) "طقم المنزل والعطر" else "Home and scent set"
        compose.onAllNodesWithText(name)[0].assertExists()
        compose.onAllNodesWithText(app.t("bundle.saving", "amount" to app.price(com.netlet.marketplace.core.Money(4_500))))[0].assertExists()
        swipeUntilNearTop(app.t("bundle.heading"))
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/197-product-set-${language.code}.png")
        compose.onAllNodesWithText(app.t("bundle.add"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("bundle.added", "name" to name)), timeoutMillis = 10_000)
        assertTrue("the set is in the bag whole", app.cart.cart!!.items.size == 2 && app.cart.cart!!.items.all { it.bundleName != null })
        // What shoppers bought with it, near the foot of the page.
        swipeUntilNearTop(app.t("together.heading"))
        compose.waitUntilAtLeastOneExists(hasText(app.t("together.otherSeller")), timeoutMillis = 10_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/197-product-together-${language.code}.png")
    }

    @Test fun checkoutBarEn() = checkoutBar(Language.EN)

    @Test fun checkoutBarAr() = checkoutBar(Language.AR)

    private fun checkoutBar(language: Language) {
        val app = model(language, withBag = true, variant = "full")
        compose.setContent { NetLetApp(app, "cart") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("cart.change")), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasTestTag("cart-checkout-bar"), timeoutMillis = 10_000)
        compose.onAllNodesWithText(app.price(com.netlet.marketplace.core.Money(36_000)))[0].assertExists()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/146-cart-checkout-bar-${language.code}.png")
        var swipes = 0
        while (compose.onAllNodes(hasTestTag("cart-checkout-bar")).fetchSemanticsNodes().isNotEmpty() && swipes < 12) {
            val height = compose.onRoot().fetchSemanticsNode().size.height
            compose.onRoot().performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.4f) }
            compose.waitForIdle()
            swipes++
        }
        assertEquals("the bar goes once the page's own Checkout is in view", 0, compose.onAllNodes(hasTestTag("cart-checkout-bar")).fetchSemanticsNodes().size)
        compose.onAllNodesWithText(app.t("cart.checkoutCount", "count" to 5))[0].assertIsDisplayed()
    }

    /**
     * A line's own door and a better price (the iPhone's `lineAddressPicker`
     * and `linePricePicker`): rows of its menu, for somebody with an address
     * book and where the seller takes requests. The door sheet starts with the
     * order's main address, ticked; choosing it is the server's answer. The
     * price sheet is the price request, always open.
     */
    @Test fun lineSheetsEn() = lineSheets(Language.EN)

    @Test fun lineSheetsAr() = lineSheets(Language.AR)

    private fun lineSheets(language: Language) {
        val app = model(language, withBag = true, variant = "full")
        compose.setContent { NetLetApp(app, "cart") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("cart.change")), timeoutMillis = 20_000)
        val cushion = app.cart.cart!!.items.first { it.productHandle == "cushion-set" }.title(language)
        val menu = app.t("cart.lineMenu", "name" to cushion)
        compose.onNodeWithContentDescription(menu).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        // Where it goes, for a signed-in shopper; a better price, the seller taking requests on it.
        compose.waitUntilAtLeastOneExists(hasText(app.t("address.lineShort")), timeoutMillis = 5_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("offers.heading")), timeoutMillis = 10_000)
        compose.onNodeWithText(app.t("address.lineShort")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("address.lineIntro")), timeoutMillis = 5_000)
        compose.onAllNodesWithText(app.t("address.orderAddress"))[0].assertExists()
        compose.waitForIdle()
        @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/144-cart-line-door-${language.code}.png")
        compose.onAllNodesWithText(app.t("address.orderAddress"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(5_000) { compose.onAllNodesWithText(app.t("address.lineIntro")).fetchSemanticsNodes().isEmpty() }
        compose.waitForIdle()
        assertEquals("the line went where the order goes", 0, compose.onAllNodesWithText(app.t("cart.updateFailed")).fetchSemanticsNodes().size)
        // A better price, from the same menu.
        compose.onNodeWithContentDescription(menu).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("offers.heading")), timeoutMillis = 10_000)
        compose.onNodeWithText(app.t("offers.heading")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("offers.yourPrice")), timeoutMillis = 10_000)
        compose.onAllNodesWithText(app.t("offers.lineNote", "price" to app.money(com.netlet.marketplace.core.Money(9_500))))[0].assertExists()
        compose.waitForIdle()
        @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/145-cart-line-price-${language.code}.png")
    }

    /**
     * A card's photo stepper at one: its minus is a bin, and it asks before the line leaves the bag.
     * It took the last one out at once, with no question. Cancel keeps it.
     */
    /**
     * Holding a card opens its preview over the page, the iPhone's Quick view:
     * the navy band, the photo, the price, Add to cart that answers with its
     * tick where the finger is, and Buy now, which lands on checkout.
     */
    @Test fun quickViewEn() = quickView(Language.EN)

    @Test fun quickViewAr() = quickView(Language.AR)

    private fun quickView(language: Language) {
        val app = model(language, withBag = true, variant = "shopper")
        compose.setContent { NetLetApp(app, "department/style") }
        compose.waitUntilAtLeastOneExists(hasTestTag("card-226"), timeoutMillis = 20_000)
        compose.waitForIdle()
        // Held, not pressed: the preview, and the page stays under it.
        compose.onNodeWithTag("card-226").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnLongClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("quick.fullDetails")), timeoutMillis = 10_000)
        compose.onAllNodesWithText(app.t("quick.title"))[0].assertExists()
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/180-quick-view-${language.code}.png")
        compose.onAllNodesWithText(app.t("product.addToCart")).onLast().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("ios.product.added"), substring = true), timeoutMillis = 10_000)
        compose.onAllNodesWithText(app.t("product.buyNow")).onLast().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("checkout.payCod")), timeoutMillis = 20_000)
        compose.waitUntil(5_000) { app.previewing == null }
    }

    /** The product page's pair: Add to cart and Buy now side by side, and Buy now opens checkout. */
    @Test fun productBuyNowEn() = productBuyNow(Language.EN)

    @Test fun productBuyNowAr() = productBuyNow(Language.AR)

    private fun productBuyNow(language: Language) {
        val app = model(language, withBag = true, variant = "shopper")
        compose.setContent { NetLetApp(app, "product/wireless-earbuds") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("product.buyNow")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("product.addToCart"))[0].assertExists()
        compose.onNodeWithText(app.t("product.buyNow")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("checkout.payCod")), timeoutMillis = 20_000)
    }

    /**
     * "Find similar" on the product photo, the iPhone's and the website's:
     * the pill's words on the photo, and a press landing where the server
     * says — here the recording, made with no model to read the photo, sends
     * it to its department.
     */
    @Test fun findSimilarEn() = findSimilar(Language.EN)

    @Test fun findSimilarAr() = findSimilar(Language.AR)

    private fun findSimilar(language: Language) {
        val app = model(language)
        compose.setContent { NetLetApp(app, "product/wireless-earbuds") }
        compose.waitUntilAtLeastOneExists(hasTestTag("find-similar"), timeoutMillis = 20_000)
        compose.onNodeWithTag("find-similar").assert(hasText(app.t("product.findSimilar")))
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/202-find-similar-${language.code}.png")
        compose.onNodeWithTag("find-similar").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(20_000) { compose.onAllNodesWithTag("find-similar").fetchSemanticsNodes().isEmpty() }
        compose.waitUntilAtLeastOneExists(hasText(app.t("category.style")), timeoutMillis = 20_000)
    }

    /**
     * "Refine with NetLet AI" under the suggestions, drawn while a model can
     * be asked; the demo has no model behind it, so the press says NetLet AI
     * is not available and the standard results stay.
     */
    @Test fun refineWithAiEn() = refineWithAi(Language.EN)

    @Test fun refineWithAiAr() = refineWithAi(Language.AR)

    private fun refineWithAi(language: Language) {
        val app = model(language)
        compose.setContent { NetLetApp(app, "search") }
        compose.waitUntil(20_000) { app.aiModel }
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("header.searchAria")), timeoutMillis = 20_000)
        compose.onNodeWithContentDescription(app.t("header.searchAria")).performTextInput("lamp")
        compose.waitUntilAtLeastOneExists(hasTestTag("refine-with-ai"), timeoutMillis = 20_000)
        compose.onNodeWithTag("refine-with-ai").assert(hasText(app.t("header.refineWithAi")))
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/203-refine-with-ai-${language.code}.png")
        compose.onNodeWithTag("refine-with-ai").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("header.aiUnavailable")), timeoutMillis = 20_000)
    }

    /** A search narrowed to a department ("Find similar") says which in its heading. */
    /**
     * Sort and Filter are at the top of a browse page, on the owner's word:
     * the navy pill at the end of the count's line, above the filter chips,
     * never floating at the screen's foot. Sort opens the orders and a press
     * sorts and puts it away; a chip opens its own group.
     */
    private fun sortAndFilterAtTheTop(language: Language, start: String, name: String) {
        val app = model(language)
        compose.setContent { NetLetApp(app, start) }
        compose.waitUntilAtLeastOneExists(hasTestTag("sort-filter"), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasTestTag("filter-chip-seller"), timeoutMillis = 20_000)
        // The shelf has arrived, so the count is beside the pill in the picture.
        compose.waitUntilAtLeastOneExists(hasText(app.t("browse.shopByStore")), timeoutMillis = 20_000)
        compose.waitForIdle()
        val pill = compose.onNodeWithTag("sort-filter").fetchSemanticsNode().boundsInRoot
        val chip = compose.onNodeWithTag("filter-chip-seller").fetchSemanticsNode().boundsInRoot
        val screen = compose.onRoot().fetchSemanticsNode().boundsInRoot
        assertTrue("Sort and Filter are not above the filter chips", pill.bottom <= chip.top + 1f)
        assertTrue("Sort and Filter are not in the top half of the screen", pill.bottom < screen.height / 2)
        compose.onRoot().captureRoboImage("build/shots/249-$name-top-${language.code}.png")

        val sortName = app.t("browse.sortBy") + ": " + app.t("browse.sort.relevance")
        compose.onNodeWithContentDescription(sortName).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("browse.sort.priceLow")), timeoutMillis = 5_000)
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/250-$name-sort-${language.code}.png")
        compose.onNodeWithText(app.t("browse.sort.priceLow")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        val sorted = app.t("browse.sortBy") + ": " + app.t("browse.sort.priceLow")
        compose.waitUntilAtLeastOneExists(hasContentDescription(sorted), timeoutMillis = 5_000)

        compose.onNodeWithTag("filter-chip-seller").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("browse.closeFilters")), timeoutMillis = 5_000)
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/251-$name-seller-${language.code}.png")
        compose.onNodeWithContentDescription(app.t("browse.closeFilters")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(5_000) { compose.onAllNodesWithContentDescription(app.t("browse.closeFilters")).fetchSemanticsNodes().isEmpty() }
    }

    @Test fun departmentSortAndFilterEn() = sortAndFilterAtTheTop(Language.EN, "department/electronics", "department")

    @Test fun departmentSortAndFilterAr() = sortAndFilterAtTheTop(Language.AR, "department/electronics", "department")

    @Test fun searchSortAndFilterEn() = sortAndFilterAtTheTop(Language.EN, "search?q=watch", "search")

    @Test fun searchSortAndFilterAr() = sortAndFilterAtTheTop(Language.AR, "search?q=watch", "search")

    /**
     * Mobile phones, narrowed by what a phone is: its own filters in one line
     * over Store, Brand and Price; a size nobody here sells drawn and not to be
     * ticked; and Filter opening every group down the side with the chosen
     * one's answers beside it, on the demo's ten phones. The chip then says
     * what it is narrowed to. The iPhone's `BrowseChipsUITests`.
     */
    private fun phonesFilters(language: Language) {
        val app = model(language)
        fun click(matcher: androidx.compose.ui.test.SemanticsMatcher) =
            compose.onNode(matcher).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        fun close() {
            click(hasContentDescription(app.t("browse.closeFilters")))
            compose.waitUntil(5_000) { compose.onAllNodesWithContentDescription(app.t("browse.closeFilters")).fetchSemanticsNodes().isEmpty() }
        }
        compose.setContent { NetLetApp(app, "department/electronics?sub=phones") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("browse.shopByStore")), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasTestTag("filter-chip-spec:storage"), timeoutMillis = 20_000)
        compose.onNodeWithTag("filter-chip-spec:ram").assertExists()
        for (main in listOf("seller", "brand", "price")) compose.onNodeWithTag("filter-chip-$main").assertExists()
        // Its own filters and none of its siblings: the other subcategories are the department's row.
        compose.onNode(hasTestTag("sub-chip-tablets"), useUnmergedTree = true).assertDoesNotExist()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/270-phones-page-${language.code}.png")

        // A chip opens its own group, every size there and the ones nobody here sells not to be ticked.
        click(hasTestTag("filter-chip-spec:storage"))
        compose.waitUntilAtLeastOneExists(hasTestTag("filter-answer-256"), timeoutMillis = 5_000)
        compose.onNodeWithTag("filter-answer-256").assertIsEnabled()
        compose.onNodeWithTag("filter-answer-64").assertIsNotEnabled()
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/271-phones-storage-${language.code}.png")
        close()

        click(hasContentDescription(app.t("browse.filters")))
        compose.waitUntilAtLeastOneExists(hasTestTag("filter-side-spec:ram"), timeoutMillis = 5_000)
        for (group in listOf("brand", "price")) compose.onNodeWithTag("filter-side-$group").assertExists()
        click(hasTestTag("filter-side-spec:ram"))
        compose.waitUntilAtLeastOneExists(hasTestTag("filter-answer-8"), timeoutMillis = 5_000)
        // Down the start side: the left in English, the right in Arabic.
        val list = compose.onNodeWithTag("filter-side-spec:ram").fetchSemanticsNode().boundsInRoot
        val answer = compose.onNodeWithTag("filter-answer-8").fetchSemanticsNode().boundsInRoot
        assertTrue("the list of filters is not at the page's start", if (language == Language.AR) list.left > answer.left else list.left < answer.left)
        click(hasTestTag("filter-answer-8"))
        compose.waitUntil(5_000) { compose.onAllNodes(androidx.compose.ui.test.isOn() and hasTestTag("filter-answer-8")).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/272-phones-memory-${language.code}.png")
        click(hasTestTag("filter-side-spec:colour"))
        compose.waitUntilAtLeastOneExists(hasTestTag("filter-answer-Black"), timeoutMillis = 5_000)
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/273-phones-colour-${language.code}.png")
        click(hasTestTag("filter-side-price"))
        compose.waitUntilAtLeastOneExists(hasTestTag("filter-answer--75"), timeoutMillis = 5_000)
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/274-phones-price-${language.code}.png")
        close()

        // The chip says what it is narrowed to, rather than "1", and the page is what it said it would leave.
        val memory = app.reference.filters.page("electronics", "phones").first { it.key == "ram" }
        val told = "${memory.shown(language)}: ${app.reference.filters.label(memory, "8", language)}"
        compose.waitUntilAtLeastOneExists(hasTestTag("filter-chip-spec:ram") and hasContentDescription(told), timeoutMillis = 5_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/275-phones-narrowed-${language.code}.png")
    }

    @Test fun phonesFiltersEn() = phonesFilters(Language.EN)

    @Test fun phonesFiltersAr() = phonesFilters(Language.AR)

    /**
     * The search with nothing typed: the quick links at its top, what is
     * trending, then the departments, and the page scrolls to its foot — it
     * was a column that ran on behind the keyboard and the screen's edge.
     */
    @Test fun searchStartEn() = searchStart(Language.EN)

    @Test fun searchStartAr() = searchStart(Language.AR)

    private fun searchStart(language: Language) {
        val app = model(language, variant = "finding")
        compose.setContent { NetLetApp(app, "search") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("rail.trending.title")), timeoutMillis = 20_000)
        compose.waitForIdle()
        fun top(text: String) = compose.onAllNodes(hasText(text)).onFirst().fetchSemanticsNode().positionInRoot.y
        assertTrue("The quick links are not at the top", top(app.t("stores.title")) < top(app.t("rail.trending.title")))
        assertTrue("The departments are not under what is trending", top(app.t("rail.trending.title")) < top(app.t("header.shopByDepartment")))
        compose.onRoot().captureRoboImage("build/shots/276-search-start-${language.code}.png")
        val last = app.t(app.reference.shopDepartments.last().label)
        val height = compose.onRoot().fetchSemanticsNode().boundsInRoot.height
        compose.onNodeWithTag("search-start").performTouchInput { repeat(4) { swipeUp(durationMillis = 300) } }
        compose.waitForIdle()
        assertTrue("The last department is behind the tab bar at the page's foot", top(last) < height - 150 * compose.density.density)
    }

    /**
     * What the letters found: the ways to narrow them in one row, the products
     * under it, and "See all" whole on the page once it is scrolled. A press on
     * the words inside a department searches there.
     */
    @Test fun searchFoundEn() = searchFound(Language.EN)

    @Test fun searchFoundAr() = searchFound(Language.AR)

    private fun searchFound(language: Language) {
        val app = model(language, variant = "finding")
        compose.setContent { NetLetApp(app, "search") }
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("header.searchAria")), timeoutMillis = 20_000)
        compose.onNodeWithContentDescription(app.t("header.searchAria")).performTextInput("ba")
        val inStyle = "\u2068ba\u2069 " + app.t("search.inDepartment", "department" to app.t("category.style"))
        compose.waitUntilAtLeastOneExists(hasText(inStyle), timeoutMillis = 20_000)
        compose.waitForIdle()
        val ways = compose.onNodeWithTag("search-ways").fetchSemanticsNode().boundsInRoot
        val product = compose.onAllNodes(hasText("Leather crossbody bag in tan")).onFirst().fetchSemanticsNode().positionInRoot
        assertTrue("The products are not under one row of ways", ways.bottom <= product.y && ways.height < 90 * compose.density.density)
        compose.onRoot().captureRoboImage("build/shots/277-search-found-${language.code}.png")
        compose.onNodeWithText(inStyle).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        val heading = app.t("browse.searchInTitle", "query" to "ba", "name" to app.t("category.style"))
        compose.waitUntilAtLeastOneExists(hasText(heading), timeoutMillis = 20_000)
    }

    @Test fun searchInADepartment() {
        val app = model(Language.EN)
        compose.setContent { NetLetApp(app, "search?q=watch&dept=electronics") }
        val heading = app.t("browse.searchInTitle", "query" to "watch", "name" to app.t("category.electronics"))
        compose.waitUntilAtLeastOneExists(hasText(heading), timeoutMillis = 20_000)
    }

    @Test fun aCardsMinusAtOneAsksFirst() {
        val app = model(Language.EN, withBag = true, variant = "full")
        val nine = com.netlet.marketplace.core.Money(9_500)
        val product = com.netlet.marketplace.model.Product(
            id = "7", handle = "cushion-set", title = "Cushion set",
            priceRange = com.netlet.marketplace.model.PriceRange(nine, nine),
            variants = listOf(com.netlet.marketplace.model.ProductVariant(id = "8", title = "Default", price = nine, availableForSale = true, maxQuantity = 48)),
        )
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(com.netlet.marketplace.app.LocalApp provides app) {
                androidx.compose.runtime.LaunchedEffect(Unit) { app.cart.restore() }
                com.netlet.marketplace.ui.components.ProductCard(product, androidx.compose.ui.Modifier.width(180.dp)) {}
            }
        }
        val face = app.t("card.changeQuantity", "count" to 1, "name" to "Cushion set")
        compose.waitUntilAtLeastOneExists(hasContentDescription(face), timeoutMillis = 20_000)
        compose.onNodeWithContentDescription(face).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("cart.removeFromCart")), timeoutMillis = 5_000)
        compose.onNodeWithContentDescription(app.t("cart.removeFromCart")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("remove.cartTitle")), timeoutMillis = 5_000)
        assertEquals("the line is still in the bag while the question is up", 1, app.cart.quantityOf("8"))
        compose.onNodeWithText(app.t("common.cancel")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(5_000) { compose.onAllNodesWithText(app.t("remove.cartTitle")).fetchSemanticsNodes().isEmpty() }
        compose.waitForIdle()
        assertEquals("Cancel keeps the line", 1, app.cart.quantityOf("8"))
    }

    /**
     * The size guide: the seller's chart, that the shirt runs small, the size the shopper's past orders
     * suggest, and "Find my size" on the phone. 95 and 80 is a medium, sold out here, so only the size
     * a runs-small shirt advises is offered, and choosing it chooses the L.
     */
    @Test fun sizeGuideEn() = sizeGuide(Language.EN)

    @Test fun sizeGuideAr() = sizeGuide(Language.AR)

    private fun sizeGuide(language: Language) {
        val app = model(language, variant = "sizes")
        compose.setContent { NetLetApp(app, "product/cotton-shirt") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("sizeGuide.open")), timeoutMillis = 20_000)
        swipeUntilNearTop(app.t("sizeGuide.open"))
        compose.onNodeWithText(app.t("sizeGuide.open")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("sizeGuide.findMine")), timeoutMillis = 10_000)
        // The shirt runs small, and two medium shirts that came back too small make the past orders say L.
        compose.waitUntilAtLeastOneExists(hasText(app.t("sizeGuide.fromPurchases", "size" to "L")), timeoutMillis = 10_000)
        compose.onAllNodesWithText(app.t("sizeGuide.runsSmall", "count" to 4, "total" to 4))[0].assertExists()
        compose.onRoot().captureRoboImage("build/shots/139-size-guide-${language.code}.png")
        val chest = app.t("sizeGuide.yourMeasure", "measure" to app.t("sizeGuide.chest"))
        val waist = app.t("sizeGuide.yourMeasure", "measure" to app.t("sizeGuide.waist"))
        compose.onAllNodesWithContentDescription(chest)[0].performTextInput("95")
        compose.onAllNodesWithContentDescription(waist)[0].performTextInput("80")
        compose.onNodeWithText(app.t("sizeGuide.find")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("sizeGuide.fits", "size" to "M")), timeoutMillis = 10_000)
        // Find brings the answer into view: on a phone it comes up below the fields, off the screen.
        compose.waitForIdle()
        compose.onNodeWithText(app.t("sizeGuide.fits", "size" to "M")).assertIsDisplayed()
        compose.onAllNodesWithText(app.t("sizeGuide.adviseUp", "size" to "L"))[0].assertExists()
        // M is sold out: there is no Choose for it, only for the L the returns advise.
        assertEquals(0, compose.onAllNodesWithText(app.t("sizeGuide.choose", "size" to "M")).fetchSemanticsNodes().size)
        // The sheet's picture is of the whole screen, whichever windows are up.
        @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/140-size-guide-answer-${language.code}.png")
        // Choosing L puts the sheet away with L chosen on the page.
        compose.onAllNodesWithText(app.t("sizeGuide.choose", "size" to "L"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(10_000) { compose.onAllNodesWithText(app.t("sizeGuide.findMine")).fetchSemanticsNodes().isEmpty() }
        compose.onNode(hasText("L") and androidx.compose.ui.test.isSelected()).assertExists()
        // Nothing was remembered: Remember was off.
        assertTrue(app.measurements.read().isEmpty())
    }

    @Test fun theHomePageHasARefurbishedShelf() {
        val app = model(Language.EN)
        compose.setContent { NetLetApp(app, "home") }
        compose.waitUntil(20_000) { app.home.catalogue is com.netlet.marketplace.app.LoadState.Loaded && app.home.refurbished.isNotEmpty() }
        swipeUntilComposed(app.t("refurbished.shelfNote"))
        compose.onAllNodesWithText(app.t("refurbished.shelfNote"))[0].assertExists()
    }

    @Test fun threadAr() = shoot("24-support-thread", Language.AR, "support/1", "support.automatic", variant = "shopper")

    /** A stand-in for the AI gateway: every question answered by streaming these lines, and what was asked kept. */
    private class StandInGateway(private val lines: List<String>) : com.netlet.marketplace.net.ChatLines {
        val asked = mutableListOf<String>()
        override suspend fun post(url: String, token: String, json: String, onLine: suspend (String) -> Unit): com.netlet.marketplace.net.ChatReply {
            asked += json
            lines.forEach { onLine(it) }
            return com.netlet.marketplace.net.ChatReply(200, null)
        }
    }

    private val streamedReply = listOf(
        """data: {"type":"delta","text":"These are worth a look.\n\n[[search: watch]]\n"}""",
        """data: {"type":"delta","text":"[[ask: Which one is waterproof?]]"}""",
        """data: {"type":"done","finish":"stop"}""",
    )

    /** Opens the conversation from "Need help?" and waits for its welcome. */
    private fun openAssistant(app: AppModel, start: String) {
        compose.setContent { NetLetApp(app, start) }
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("shopChat.needHelpName")), timeoutMillis = 20_000)
        compose.onAllNodesWithContentDescription(app.t("shopChat.needHelpName"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("shopChat.welcome")), timeoutMillis = 20_000)
    }

    /**
     * "Need help?" above the tab bar opens the conversation; a starter asks
     * the gateway, the answer streams in, its search is drawn as NetLet's own
     * shelf and its follow-up is offered above the box.
     */
    private fun assistantAnswers(language: Language) {
        val app = model(language, variant = "assistant")
        val gateway = StandInGateway(streamedReply)
        app.chatLines = gateway
        compose.setContent { NetLetApp(app, "home") }
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("shopChat.needHelpName")), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("home.shopByCategory"), substring = true), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/155-assistant-button-${language.code}.png")
        compose.onAllNodesWithContentDescription(app.t("shopChat.needHelpName"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("shopChat.welcome")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("shopChat.askFind"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText("These are worth a look.", substring = true), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText("Which one is waterproof?"), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText("Smart watch"), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("shopChat.followUps"))[0].assertExists()
        compose.onAllNodesWithText(app.t("shopChat.generated"))[0].assertExists()
        // The marker is never drawn as words.
        assertEquals(0, compose.onAllNodesWithText("[[", substring = true).fetchSemanticsNodes().size)
        val asked = gateway.asked.single()
        assertTrue(asked, asked.contains("\"locale\":\"${language.code}\"") && asked.contains(app.t("shopChat.askFind")) && asked.contains("\"product\":null"))
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/156-assistant-answer-${language.code}.png")
    }

    /**
     * The wait and the writing: the ball and "Thinking" while nothing has come,
     * then the answer a letter at a time, with nothing under it until its last
     * letter is down; Stop puts down what has arrived.
     */
    private fun assistantThinksThenTypes(language: Language) {
        val app = model(language, variant = "assistant")
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val long = "Look for these three things. ".repeat(40).trim()
        app.chatLines = object : com.netlet.marketplace.net.ChatLines {
            override suspend fun post(url: String, token: String, json: String, onLine: suspend (String) -> Unit): com.netlet.marketplace.net.ChatReply {
                gate.await()
                onLine("""data: {"type":"delta","text":"$long"}""")
                onLine("""data: {"type":"done","finish":"stop"}""")
                return com.netlet.marketplace.net.ChatReply(200, null)
            }
        }
        openAssistant(app, "home")
        compose.onAllNodesWithText(app.t("shopChat.askFind"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("shopChat.thinking")), timeoutMillis = 20_000)
        compose.mainClock.advanceTimeBy(1_600)
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/276-assistant-thinking-${language.code}.png")
        gate.complete(Unit)
        // Asking the screen as well: only that lets the main thread's work on.
        compose.waitUntil(20_000) { compose.waitForIdle(); app.shopChat.messages.last().text.length in 60..long.lastIndex }
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/277-assistant-writing-${language.code}.png")
        assertTrue("still being written", app.shopChat.messages.last().text.length < long.length)
        assertTrue(compose.onAllNodesWithText(app.t("shopChat.generated")).fetchSemanticsNodes().isEmpty())
        compose.onAllNodesWithContentDescription(app.t("assistant.stop"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        // Everything had arrived, so Stop puts it all down rather than losing any.
        compose.waitUntilAtLeastOneExists(hasText(app.t("shopChat.generated")), timeoutMillis = 5_000)
        assertEquals(long, app.shopChat.messages.last().text)
        assertEquals("done", app.shopChat.messages.last().state)
    }

    @Test fun assistantThinksThenTypesEn() = assistantThinksThenTypes(Language.EN)

    @Test fun assistantThinksThenTypesAr() = assistantThinksThenTypes(Language.AR)

    @Test fun assistantAnswersEn() = assistantAnswers(Language.EN)

    @Test fun assistantAnswersAr() = assistantAnswers(Language.AR)

    /**
     * The welcome greets the shopper by the part of their day and offers four
     * cards; an answer has its actions, Try another answer asks again in place,
     * and the last question can be put back in the box, changed and asked
     * again in place of the old one and what followed.
     */
    private fun assistantGreetsAndEdits(language: Language) {
        val app = model(language, variant = "assistant")
        val gateway = StandInGateway(streamedReply)
        app.chatLines = gateway
        openAssistant(app, "home")
        val part = com.netlet.marketplace.model.ChatText.partOfDay(java.time.LocalTime.now().hour)
        val greetingKey = when (part) { "morning" -> "shopChat.goodMorningPlain"; "afternoon" -> "shopChat.goodAfternoonPlain"; else -> "shopChat.goodEveningPlain" }
        compose.onAllNodesWithText(app.t(greetingKey))[0].assertExists()
        for (key in listOf("shopChat.askFind", "shopChat.askDelivery", "shopChat.askReturns", "shopChat.askPay")) {
            compose.onAllNodesWithText(app.t(key))[0].assertExists()
        }
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/260-assistant-welcome-${language.code}.png")
        compose.onAllNodesWithText(app.t("shopChat.askFind"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText("Which one is waterproof?"), timeoutMillis = 20_000)
        // The answer's actions, each named; no voice on the JVM, so no read aloud.
        for (key in listOf("shopChat.share", "shopChat.copy", "shopChat.regenerate")) {
            compose.waitUntilAtLeastOneExists(hasContentDescription(app.t(key)), timeoutMillis = 20_000)
        }
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/261-assistant-actions-${language.code}.png")
        compose.onAllNodesWithContentDescription(app.t("shopChat.regenerate"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(20_000) { gateway.asked.size == 2 }
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("shopChat.regenerate")), timeoutMillis = 20_000)
        // Asked again in place: still one question.
        assertEquals(1, compose.onAllNodesWithContentDescription(app.t("shopChat.you"), substring = true).fetchSemanticsNodes().size)
        compose.onAllNodesWithText(app.t("shopChat.edit"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("shopChat.editing")), timeoutMillis = 20_000)
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/262-assistant-editing-${language.code}.png")
        // Cancel puts it away, and asks nothing.
        compose.onAllNodesWithText(app.t("common.cancel"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(20_000) { compose.onAllNodesWithText(app.t("shopChat.editing")).fetchSemanticsNodes().isEmpty() }
        assertEquals(2, gateway.asked.size)
        // Edited and sent: the new question stands in for the old.
        compose.onAllNodesWithText(app.t("shopChat.edit"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("shopChat.editing")), timeoutMillis = 20_000)
        compose.onAllNodesWithContentDescription(app.t("shopChat.inputLabel"))[0].performTextReplacement("Show me lamps")
        compose.onAllNodesWithContentDescription(app.t("shopChat.send"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(20_000) { gateway.asked.size == 3 }
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("shopChat.regenerate")), timeoutMillis = 20_000)
        val asked = gateway.asked.last()
        assertTrue(asked, asked.contains("Show me lamps") && !asked.contains(app.t("shopChat.askFind")))
        val questions = compose.onAllNodesWithContentDescription(app.t("shopChat.you"), substring = true).fetchSemanticsNodes()
        assertEquals(1, questions.size)
        assertEquals(0, compose.onAllNodesWithText(app.t("shopChat.editing")).fetchSemanticsNodes().size)
    }

    @Test fun assistantGreetsAndEditsEn() = assistantGreetsAndEdits(Language.EN)

    @Test fun assistantGreetsAndEditsAr() = assistantGreetsAndEdits(Language.AR)

    /** With no gateway the question is never lost in silence: what went wrong, and Try again. */
    @Test fun assistantWithoutAGatewaySaysSoEn() {
        val app = model(Language.EN)
        val gateway = StandInGateway(streamedReply)
        app.chatLines = gateway
        openAssistant(app, "home")
        compose.onAllNodesWithText(app.t("shopChat.askFind"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("ai.error.unavailable")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("shopChat.retry"))[0].assertExists()
        assertTrue(gateway.asked.isEmpty())
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/157-assistant-failed-en.png")
    }

    /** A question carrying a phone number is named back and never sent. */
    @Test fun assistantRefusesContactDetailsEn() {
        val app = model(Language.EN, variant = "assistant")
        val gateway = StandInGateway(streamedReply)
        app.chatLines = gateway
        openAssistant(app, "home")
        compose.onAllNodesWithContentDescription(app.t("shopChat.inputLabel"))[0].performTextInput("Call me on 99887766")
        compose.waitUntilAtLeastOneExists(hasText(app.t("ai.error.contact")), timeoutMillis = 20_000)
        compose.onAllNodesWithContentDescription(app.t("shopChat.send"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
        assertTrue(gateway.asked.isEmpty())
        assertEquals(0, compose.onAllNodesWithText(app.t("shopChat.you"), substring = true).fetchSemanticsNodes().size)
    }

    /** On a product's page the button is its mark, and the question is about that product. */
    private fun assistantOnAProduct(language: Language) {
        val app = model(language, variant = "assistant")
        val gateway = StandInGateway(streamedReply)
        app.chatLines = gateway
        openAssistant(app, "product/wireless-earbuds")
        compose.onAllNodesWithText(app.t("shopChat.aboutProduct"))[0].assertExists()
        compose.onAllNodesWithText(app.t("shopChat.askProduct"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText("These are worth a look.", substring = true), timeoutMillis = 20_000)
        val asked = gateway.asked.single()
        assertTrue(asked, asked.contains("\"product\":{\"title\":\"Wireless earbuds\""))
        assertTrue(asked, !asked.contains("\"price") && !asked.contains("\"stock"))
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/158-assistant-product-${language.code}.png")
    }

    @Test fun assistantOnAProductEn() = assistantOnAProduct(Language.EN)

    @Test fun assistantOnAProductAr() = assistantOnAProduct(Language.AR)

    /**
     * A product's own assistant, after everything that buys: questions fitted
     * to the product, the answer from its listing, and the brief it was sent.
     */
    private fun productAssistantAnswers(language: Language) {
        val app = model(language, variant = "assistant")
        val gateway = StandInGateway(streamedReply)
        app.chatLines = gateway
        compose.setContent { NetLetApp(app, "product/wireless-earbuds") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("assistant.heading")), timeoutMillis = 20_000)
        val opener = app.t("assistant.openerWhat")
        swipeUntilNearTop(opener)
        compose.onAllNodesWithText(opener)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText("These are worth a look.", substring = true), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("assistant.generated"))[0].assertExists()
        compose.waitUntilAtLeastOneExists(hasText("Which one is waterproof?"), timeoutMillis = 20_000)
        val asked = gateway.asked.single()
        assertTrue(asked, asked.contains("\"product\":{\"title\":\"Wireless earbuds\"") && asked.contains(opener))
        swipeUntilNearTop(app.t("assistant.heading"))
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/159-product-assistant-${language.code}.png")
    }

    @Test fun productAssistantAnswersEn() = productAssistantAnswers(Language.EN)

    @Test fun productAssistantAnswersAr() = productAssistantAnswers(Language.AR)

    /** The help page's box: one question and one answer, the next question replacing it. */
    @Test fun helpAskBoxAnswersOneQuestionEn() {
        val app = model(Language.EN, variant = "assistant")
        val gateway = StandInGateway(listOf("""data: {"type":"delta","text":"Returns are free within 14 days."}""", """data: {"type":"done","finish":"stop"}"""))
        app.chatLines = gateway
        compose.setContent { NetLetApp(app, "help-centre") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("help.askTitle")), timeoutMillis = 20_000)
        val box = app.t("help.askLabel")
        swipeUntilNearTop(app.t("help.askTitle"))
        compose.onAllNodesWithContentDescription(box)[0].performTextInput("How do returns work?")
        compose.onAllNodesWithContentDescription(app.t("shopChat.send"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText("Returns are free within 14 days."), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("help.askAnswerNote"))[0].assertExists()
        compose.onAllNodesWithContentDescription(box)[0].performTextInput("And exchanges?")
        compose.onAllNodesWithContentDescription(app.t("shopChat.send"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(20_000) { gateway.asked.size == 2 && compose.onAllNodes(isRoot()).fetchSemanticsNodes().isNotEmpty() }
        // One question at a time: nothing said before is sent with the next.
        assertTrue(gateway.asked[1], gateway.asked[1].contains("And exchanges?") && !gateway.asked[1].contains("How do returns work?"))
        compose.waitForIdle()
        // The second answer is typed out in the first one's place.
        compose.waitUntil(20_000) { compose.onAllNodesWithText("Returns are free within 14 days.").fetchSemanticsNodes().size == 1 }
        compose.waitUntilAtLeastOneExists(hasText(app.t("help.askAnswerNote")), timeoutMillis = 20_000)
        compose.onRoot().captureRoboImage("build/shots/160-help-ask-en.png")
    }

    /**
     * A driver's board leads with sharing their location: off until pressed,
     * then a position handed over and the card saying so, and Stop.
     */
    private fun driverSharesLocation(language: Language) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        org.robolectric.Shadows.shadowOf(context as android.app.Application).grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION)
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager
        org.robolectric.Shadows.shadowOf(manager).setProviderEnabled(android.location.LocationManager.FUSED_PROVIDER, false)
        org.robolectric.Shadows.shadowOf(manager).setProviderEnabled(android.location.LocationManager.NETWORK_PROVIDER, false)
        org.robolectric.Shadows.shadowOf(manager).setProviderEnabled(android.location.LocationManager.GPS_PROVIDER, true)
        val app = model(language, variant = "courier")
        compose.setContent { NetLetApp(app, "portal?path=/admin/dispatch") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("tracking.shareTitle")), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasText(app.t("tracking.start")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/161-share-location-${language.code}.png")
        compose.onAllNodesWithText(app.t("tracking.start"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("tracking.locating")), timeoutMillis = 10_000)
        org.robolectric.Shadows.shadowOf(manager).simulateLocation(android.location.Location(android.location.LocationManager.GPS_PROVIDER).apply {
            latitude = 29.3375; longitude = 48.0257; accuracy = 12f; time = System.currentTimeMillis(); elapsedRealtimeNanos = android.os.SystemClock.elapsedRealtimeNanos()
        })
        compose.waitUntilAtLeastOneExists(hasText(app.t("tracking.sharing"), substring = true), timeoutMillis = 10_000)
        compose.onAllNodesWithText(app.t("tracking.stop"))[0].assertExists()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/162-sharing-location-${language.code}.png")
        compose.onAllNodesWithText(app.t("tracking.stop"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("tracking.start")), timeoutMillis = 10_000)
        compose.waitUntil(10_000) { compose.onAllNodesWithText(app.t("tracking.clear")).fetchSemanticsNodes().isEmpty() }
    }

    @Test fun driverSharesLocationEn() = driverSharesLocation(Language.EN)

    @Test fun driverSharesLocationAr() = driverSharesLocation(Language.AR)

    /**
     * The door's QR read through the camera: no camera runs on the JVM, so a
     * stand-in hands over what it "sees" — first a QR that is not NetLet's, which
     * is said and leaves the camera reading, then the shopper's, which is checked
     * and handed over with no code typed.
     */
    private fun scanAtTheDoor(language: Language) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        org.robolectric.Shadows.shadowOf(context as android.app.Application).grantPermissions(android.Manifest.permission.CAMERA)
        org.robolectric.Shadows.shadowOf(context.packageManager).setSystemFeature(android.content.pm.PackageManager.FEATURE_CAMERA_ANY, true)
        val app = model(language, variant = "admin")
        val shopperQr = "https://delivery.netlet.net/dispatch/scan#h=h1.42.AbCdEfGhIjKlMnOpQrStUvWx"
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(
                com.netlet.marketplace.ui.portal.LocalQrCamera provides { modifier, onText, _ ->
                    androidx.compose.foundation.layout.Column(modifier) {
                        androidx.compose.material3.Text("A menu's QR", androidx.compose.ui.Modifier.clickable { onText("https://example.com/menu") })
                        androidx.compose.material3.Text("The shopper's QR", androidx.compose.ui.Modifier.clickable { onText(shopperQr) })
                    }
                },
            ) { NetLetApp(app, "portal?path=/admin/dispatch/scan") }
        }
        compose.waitUntilAtLeastOneExists(hasText(app.t("dispatch.scanOpenCamera")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/163-scan-door-${language.code}.png")
        compose.onAllNodesWithText(app.t("dispatch.scanOpenCamera"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText("A menu's QR"), timeoutMillis = 10_000)
        compose.onAllNodesWithText("A menu's QR")[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("dispatch.scanNotNetLet")), timeoutMillis = 10_000)
        compose.onAllNodesWithText(app.t("dispatch.scanStopCamera"))[0].assertExists()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/164-scan-not-netlet-${language.code}.png")
        compose.onAllNodesWithText("The shopper's QR")[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("dispatch.scanHandedOver")), timeoutMillis = 20_000)
        compose.waitUntil(10_000) { compose.onAllNodesWithText("The shopper's QR").fetchSemanticsNodes().isEmpty() }
    }

    /**
     * Searching by voice and by a photo. No recogniser and no camera run on
     * the JVM, so a stand-in hears nothing and then "a small coffee grinder",
     * and a stand-in picture is chosen: what is heard goes into the field to
     * be read and is never searched by itself, the privacy line says where the
     * sound went, clear brings the microphone and the camera back, and the
     * photo's words go into the field the same way.
     */
    private fun voiceAndPhotoSearch(language: Language) {
        val app = model(language, variant = "phototest")
        var asked = 0
        val heard = mutableListOf<String>()
        val listener = com.netlet.marketplace.ui.search.Listener { spoken, _, answer ->
            heard += spoken
            asked += 1
            answer(if (asked == 1) null else "a small coffee grinder")
        }
        val picture = android.graphics.Bitmap.createBitmap(900, 700, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.rgb(120, 80, 40)) }
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(
                com.netlet.marketplace.ui.search.LocalListener provides listener,
                com.netlet.marketplace.ui.search.LocalPhotoPick provides { picture },
            ) { NetLetApp(app, "search") }
        }
        val mic = hasContentDescription(app.t("search.voice"))
        val camera = hasContentDescription(app.t("search.photo"))
        compose.waitUntilAtLeastOneExists(camera, timeoutMillis = 20_000)
        compose.onAllNodes(mic)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("search.voiceNothing"), substring = true), timeoutMillis = 10_000)
        compose.onAllNodes(mic)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("android.voice.privacy"), substring = true), timeoutMillis = 10_000)
        compose.onAllNodesWithText("a small coffee grinder")[0].assertExists()
        assertEquals(listOf(if (language == Language.AR) "ar-KW" else "en-US"), heard.distinct())
        // Heard words are read before anything is searched: no results yet, and the microphone gives way to clear.
        assertEquals(0, compose.onAllNodes(mic).fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText(app.t("browse.countOne"), substring = true).fetchSemanticsNodes().size)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/181-voice-heard-${language.code}.png")
        compose.onAllNodes(hasContentDescription(app.t("header.searchClear")))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(mic, timeoutMillis = 10_000)
        compose.onAllNodes(camera)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("search.photoChoose")), timeoutMillis = 10_000)
        compose.onAllNodesWithText(app.t("search.photoChoose"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("search.photoUse")), timeoutMillis = 10_000)
        compose.onAllNodesWithText(app.t("search.photoConsent"))[0].assertExists()
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/182-photo-search-${language.code}.png")
        compose.onAllNodesWithText(app.t("search.photoUse"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(20_000) { compose.onAllNodesWithText(app.t("search.photoUse")).fetchSemanticsNodes().isEmpty() }
        compose.waitUntilAtLeastOneExists(hasText("coffee grinder"), timeoutMillis = 10_000)
    }

    @Test fun voiceAndPhotoSearchEn() = voiceAndPhotoSearch(Language.EN)

    @Test fun voiceAndPhotoSearchAr() = voiceAndPhotoSearch(Language.AR)

    /** The recorded "this phone" key (`demo.auth.biometricKeys`), and a stand-in Keystore holding it for the demo shopper. */
    private val DEMO_FACE_KEY = "demo-face-id-key-0000000000"

    private fun keysForNoura(): com.netlet.marketplace.core.SoftBiometricKeys {
        val keys = com.netlet.marketplace.core.SoftBiometricKeys()
        keys.makeKey(DEMO_FACE_KEY)
        return keys
    }

    private fun holdNourasKey() {
        ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("netlet.demo", Context.MODE_PRIVATE).edit()
            .putString(com.netlet.marketplace.core.BiometricModel.MAP_KEY, "{\"noura@shop.test\":\"$DEMO_FACE_KEY\"}").commit()
    }

    /**
     * Signing in with a fingerprint or a face: the third way appears only once
     * an address this phone holds a key for is typed, the password box goes,
     * and the stand-in prompt signs the server's challenge, which signs in.
     */
    private fun biometricSignIn(language: Language) {
        val app = model(language, biometricKeys = keysForNoura())
        holdNourasKey()
        var asked = 0
        val asker = com.netlet.marketplace.core.BiometricAsker { _, _, signature -> asked++; signature }
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(com.netlet.marketplace.ui.account.LocalBiometricAsker provides asker) { NetLetApp(app, "profile") }
        }
        compose.waitUntilAtLeastOneExists(hasText(app.t("auth.welcome")), timeoutMillis = 20_000)
        val tile = hasText(app.t("android.biometric.name"))
        assertEquals(0, compose.onAllNodes(tile).fetchSemanticsNodes().size)
        val email = compose.onAllNodes(hasSetTextAction() and hasContentDescription(app.t("auth.email")))[0]
        email.performTextInput("salem@shop.test")
        compose.waitForIdle()
        assertEquals("no key for this address, so no third way", 0, compose.onAllNodes(tile).fetchSemanticsNodes().size)
        email.performTextClearance()
        email.performTextInput("Noura@shop.test")
        compose.waitUntilAtLeastOneExists(tile, timeoutMillis = 10_000)
        compose.onAllNodes(tile)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("android.biometric.methodNote")), timeoutMillis = 10_000)
        assertEquals(0, compose.onAllNodes(hasSetTextAction() and hasContentDescription(app.t("auth.password"))).fetchSemanticsNodes().size)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/185-biometric-sign-in-${language.code}.png")
        compose.onAllNodesWithText(app.t("android.biometric.signIn"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(20_000) { app.session.user != null }
        assertEquals(1, asked)
        assertEquals("biometric", app.signInMethod())
    }

    @Test fun biometricSignInEn() = biometricSignIn(Language.EN)

    @Test fun biometricSignInAr() = biometricSignIn(Language.AR)

    /**
     * The card on "Your profile": on for this phone, the other phone the
     * account has it on with Remove (asked first), and Set up again.
     */
    private fun biometricCard(language: Language) {
        val app = model(language, variant = "shopper", biometricKeys = keysForNoura())
        holdNourasKey()
        compose.setContent { NetLetApp(app, "profile-details") }
        val title = app.t("android.biometric.name")
        compose.waitUntilAtLeastOneExists(hasText(title), timeoutMillis = 20_000)
        swipeUntilNearTop(title)
        compose.waitUntilAtLeastOneExists(hasText(app.t("android.biometric.cardOn")), timeoutMillis = 10_000)
        compose.onAllNodesWithText("Noura's iPhone 15", substring = true)[0].assertExists()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/186-biometric-card-${language.code}.png")
        compose.onAllNodesWithText(app.t("ios.biometric.remove"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("android.biometric.removeName", "device" to "\u2068Noura's iPhone 15\u2069")), timeoutMillis = 10_000)
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/186-biometric-remove-${language.code}.png")
    }

    @Test fun biometricCardEn() = biometricCard(Language.EN)

    @Test fun biometricCardAr() = biometricCard(Language.AR)

    /** "Sign in faster with your fingerprint or face?": Turn it on keeps a key for the address and puts the question away. */
    private fun biometricOffer(language: Language) {
        val keys = com.netlet.marketplace.core.SoftBiometricKeys()
        val app = model(language, variant = "shopper", biometricKeys = keys)
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(com.netlet.marketplace.ui.account.LocalBiometricAsker provides com.netlet.marketplace.core.BiometricAsker { _, _, signature -> signature }) {
                NetLetApp(app, "profile")
            }
        }
        // Asked once the account's page is up, as it is after a sign-in.
        compose.waitUntilAtLeastOneExists(hasText(app.t("account.myOrders")), timeoutMillis = 20_000)
        compose.runOnIdle { app.biometricOffer = "noura@shop.test" }
        compose.waitUntilAtLeastOneExists(hasText(app.t("android.biometric.offerTitle")), timeoutMillis = 20_000)
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/187-biometric-offer-${language.code}.png")
        compose.onAllNodesWithText(app.t("android.biometric.offerYes"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(20_000) { app.biometricOffer == null }
        assertTrue(app.biometrics.isOn("noura@shop.test"))
        assertEquals(1, keys.pairs.size)
    }

    @Test fun biometricOfferEn() = biometricOffer(Language.EN)

    @Test fun biometricOfferAr() = biometricOffer(Language.AR)

    /**
     * Opening NetLet with a fingerprint or a face: launched with it on, NetLet
     * opens on its lock screen and asks once by itself; closing that prompt
     * keeps it locked, and Unlock asks again and opens the shop.
     */
    private fun appLockScreen(language: Language) {
        val app = model(language, lockOn = true)
        val phone = com.netlet.marketplace.core.StandInLock(com.netlet.marketplace.core.AppLockAnswer.CANCELLED)
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(com.netlet.marketplace.ui.account.LocalLockAsker provides phone) { NetLetApp(app, "home") }
        }
        compose.waitUntilAtLeastOneExists(hasText(app.t("ios.appLock.locked")), timeoutMillis = 20_000)
        compose.waitUntil(10_000) { phone.asked == 1 }
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        assertTrue("a closed prompt keeps it locked", app.lock.locked)
        assertEquals("a closed prompt is not opened again by itself", 1, phone.asked)
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/188-app-lock-${language.code}.png")
        compose.onAllNodesWithText(app.t("ios.appLock.unlockPlain"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(10_000) { !app.lock.locked }
        assertEquals(2, phone.asked)
        compose.waitUntil(10_000) { compose.onAllNodes(hasText(app.t("ios.appLock.locked"))).fetchSemanticsNodes().isEmpty() }
    }

    @Test fun appLockScreenEn() = appLockScreen(Language.EN)

    @Test fun appLockScreenAr() = appLockScreen(Language.AR)

    /**
     * The switch under the fingerprint card: it turns on only once the phone
     * has said yes, then offers when to ask again; the choice is kept.
     */
    private fun appLockRow(language: Language) {
        val app = model(language, variant = "shopper", biometricKeys = keysForNoura())
        holdNourasKey()
        val phone = com.netlet.marketplace.core.StandInLock(com.netlet.marketplace.core.AppLockAnswer.CANCELLED)
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(com.netlet.marketplace.ui.account.LocalLockAsker provides phone) { NetLetApp(app, "profile-details") }
        }
        val title = app.t("android.appLock.title")
        compose.waitUntilAtLeastOneExists(hasText(title), timeoutMillis = 20_000)
        swipeUntilNearTop(title)
        val switch = hasContentDescription(title) and androidx.compose.ui.test.isToggleable()
        compose.onAllNodes(switch)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(10_000) { phone.asked == 1 }
        compose.waitForIdle()
        assertFalse("a closed prompt leaves it off", app.lock.enabled)
        compose.onAllNodes(switch)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(10_000) { app.lock.enabled }
        compose.waitUntilAtLeastOneExists(hasText(app.t("ios.appLock.askAgain")), timeoutMillis = 10_000)
        compose.onAllNodesWithText(app.t("ios.appLock.fifteenMinutes"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
        assertEquals(com.netlet.marketplace.core.AppLockDelay.FIFTEEN_MINUTES, app.lock.delay)
        assertFalse("turning it on does not lock the app at once", app.lock.locked)
        swipeUntilNearTop(app.t("ios.appLock.askAgain"))
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/189-app-lock-row-${language.code}.png")
    }

    @Test fun appLockRowEn() = appLockRow(Language.EN)

    @Test fun appLockRowAr() = appLockRow(Language.AR)

    /**
     * The opening, frame by frame on the test's clock: the logo landed on the
     * white, then mid-zoom with the shop seen through its roof, and gone once
     * it has opened onto the shop.
     */
    @Test fun launchSplash() {
        val app = model(Language.EN)
        app.splashShowing = true
        compose.mainClock.autoAdvance = false
        compose.setContent { NetLetApp(app, "home") }
        compose.mainClock.advanceTimeBy(450)
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/190-launch-landed-en.png")
        compose.mainClock.advanceTimeBy(700)
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/190-launch-zoom-en.png")
        assertTrue("the roof has opened onto the shop", app.splashRevealed)
        compose.mainClock.advanceTimeBy(1_500)
        compose.mainClock.autoAdvance = true
        compose.waitUntil(10_000) { !app.splashShowing }
    }

    /**
     * The Deals tab's ribbon: a press on Deals plays it the first time, over
     * the Deals page, and the next press does not; held for its picture, the
     * bow tied over the page dimmed behind it.
     */
    @Test fun dealsUnwrap() {
        val app = model(Language.EN)
        compose.setContent { NetLetApp(app, "home") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("home.shopByCategory")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onAllNodes(hasContentDescription(app.t(Tab.DEALS.label)))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(10_000) { compose.onAllNodesWithText(app.t("home.shopByCategory")).fetchSemanticsNodes().isEmpty() }
        compose.waitForIdle()
        assertEquals("the first press on Deals plays the ribbon", 1, app.dealsUnwrap)
        compose.onAllNodes(hasContentDescription(app.t(Tab.DEALS.label)))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
        assertEquals("the second press does not", 1, app.dealsUnwrap)
        compose.runOnIdle { app.dealsUnwrapFrozen = 0.9 }
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/191-deals-unwrap-en.png")
        compose.runOnIdle { app.dealsUnwrapFrozen = null }
    }

    /**
     * NetLet Groceries: the grocery button on top of "Need help?" in the home
     * page's end corner (the right in English, the left in Arabic) switches the home tab to the
     * grocery products alone under its green band, an aisle narrows them, its
     * own search narrows them again, and the button, now NetLet's, goes back.
     */
    private fun groceries(language: Language) {
        val app = model(language)
        compose.setContent { NetLetApp(app, "home") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("home.shopByCategory")), timeoutMillis = 20_000)
        compose.waitForIdle()
        val button = compose.onNode(hasContentDescription(app.t("ios.groceries.title")))
        val width = compose.onRoot().fetchSemanticsNode().size.width
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("shopChat.needHelpName")), timeoutMillis = 20_000)
        compose.waitForIdle()
        val place = button.fetchSemanticsNode().boundsInRoot
        val assistant = compose.onAllNodes(hasContentDescription(app.t("shopChat.needHelpName")))[0].fetchSemanticsNode().boundsInRoot
        if (language.isRightToLeft) assertTrue("the button is at the page's end, the left in Arabic", place.right < width / 2)
        else assertTrue("the button is at the page's end, the right in English", place.left > width / 2)
        // Right on top of "Need help?", its end edge level with the pill's (the circle sits 5dp inside its own rim).
        assertTrue("the button is above \"Need help?\" ($place, $assistant)", place.bottom <= assistant.top + 1)
        assertTrue("and just above it ($place, $assistant)", assistant.top - place.bottom < 90)
        val endGap = if (language.isRightToLeft) place.left - assistant.left else assistant.right - place.right
        assertTrue("its end edge is level with the pill's ($endGap)", endGap in 0f..30f)
        // NetLet's logo in green with "Grocery" under it, on the owner's word.
        val logo = compose.onNode(hasTestTag("groceries-green-logo"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val word = compose.onNode(hasText(app.t("ios.groceries.button")), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("\"Grocery\" is under the logo ($logo, $word)", word.top >= logo.bottom - 1 && word.bottom <= place.bottom)
        assertTrue("the button holds its word ($place, $word)", word.left >= place.left && word.right <= place.right)
        compose.onRoot().captureRoboImage("build/shots/194-groceries-button-${language.code}.png")
        button.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText("Fresh chicken 1kg"), timeoutMillis = 20_000)
        compose.waitForIdle()
        assertTrue(app.inGroceries)
        assertTrue("the shop's own shelves are gone", compose.onAllNodesWithText(app.t("home.shopByCategory")).fetchSemanticsNodes().isEmpty())
        assertTrue("the band names NetLet Groceries", compose.onAllNodesWithText(app.t("ios.groceries.title")).fetchSemanticsNodes().isNotEmpty())
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/194-groceries-${language.code}.png")
        // The header's logo has turned its orange green, on the owner's word.
        assertTrue(compose.onAllNodes(hasTestTag("logo-groceries"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodes(hasTestTag("logo-netlet"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())

        // An aisle narrows the page to it.
        val dairy = app.reference.department("grocery")!!.subcategories.first { it.slug == "dairy" }.name(language)
        compose.onNode(hasContentDescription(dairy, substring = true)).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText("Free-range eggs, 30"), timeoutMillis = 10_000)
        compose.waitForIdle()
        assertEquals("dairy", app.groceries.aisle)
        assertTrue("the chicken is not dairy", compose.onAllNodesWithText("Fresh chicken 1kg").fetchSemanticsNodes().isEmpty())

        // Its own search narrows it again, and nothing matching is said.
        compose.runOnIdle { app.groceries.aisle = null; app.groceries.term = "laban" }
        compose.waitUntilAtLeastOneExists(hasText("Fresh laban 1L"), timeoutMillis = 10_000)
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithText("Free-range eggs, 30").fetchSemanticsNodes().isEmpty())
        compose.runOnIdle { app.groceries.term = "zzzz" }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Fresh laban 1L").fetchSemanticsNodes().isEmpty() }
        compose.waitForIdle()
        if (language == Language.EN) com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/194-groceries-missed-en.png")

        // The Categories tab is the grocery categories, none of the shop's
        // departments, and one opens NetLet Groceries narrowed to it.
        fun press(name: String, substring: Boolean = false) =
            compose.onAllNodes(hasContentDescription(name, substring = substring))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        press(app.t(Tab.CATEGORIES.label))
        compose.waitUntilAtLeastOneExists(hasTestTag("grocery-categories"), timeoutMillis = 10_000)
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/194-grocery-categories-${language.code}.png")
        assertTrue(compose.onAllNodesWithText(app.t("category.electronics")).fetchSemanticsNodes().isEmpty())
        for (sub in app.reference.department("grocery")!!.subcategories) {
            assertTrue("${sub.slug} is among them", compose.onAllNodes(hasContentDescription(sub.name(language), substring = true)).fetchSemanticsNodes().isNotEmpty())
        }
        press(dairy, substring = true)
        compose.waitUntilAtLeastOneExists(hasText("Free-range eggs, 30"), timeoutMillis = 10_000)
        compose.waitForIdle()
        assertEquals("dairy", app.groceries.aisle)
        assertEquals("the words typed before are forgotten", "", app.groceries.term)
        assertTrue(compose.onAllNodesWithText("Fresh chicken 1kg").fetchSemanticsNodes().isEmpty())

        // A category with nothing in it stays, and says so with the way to every grocery.
        compose.runOnIdle { app.groceries.aisle = "empty-one" }
        compose.waitUntilAtLeastOneExists(hasText(app.t("ios.groceries.all")), timeoutMillis = 10_000)
        compose.waitForIdle()
        if (language == Language.EN) com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/194-grocery-category-empty-en.png")

        // The button, now NetLet's, goes back, forgetting the words.
        compose.onNode(hasContentDescription(app.t("ios.groceries.back"))).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("home.shopByCategory")), timeoutMillis = 10_000)
        compose.waitForIdle()
        assertFalse(app.inGroceries)
        assertEquals("", app.groceries.term)

        // The button is the home page's alone.
        compose.onAllNodes(hasContentDescription(app.t(Tab.CATEGORIES.label)))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(10_000) { compose.onAllNodesWithText(app.t("home.shopByCategory")).fetchSemanticsNodes().isEmpty() }
        compose.waitForIdle()
        assertTrue("the departments are back on the Categories tab", compose.onAllNodesWithText(app.t("category.electronics")).fetchSemanticsNodes().isNotEmpty())
        assertTrue("no grocery button off the home page", compose.onAllNodes(hasContentDescription(app.t("ios.groceries.title"))).fetchSemanticsNodes().isEmpty())
    }

    /**
     * The shop with nothing on sale yet (recordings made off a shop holding
     * nothing): a department says it is opening soon with a way on, and offers
     * neither Sort and Filter nor a filter chip over nothing; the home page
     * says it under the departments, where it used to end in a blank.
     */
    private fun shopOpening(language: Language) {
        val app = model(language, variant = "empty")
        compose.setContent { NetLetApp(app, "department/electronics") }
        compose.waitUntilAtLeastOneExists(hasTestTag("shop-opening"), timeoutMillis = 20_000)
        compose.onNodeWithText(app.t("footer.sellWithUs")).assertExists()
        compose.onNodeWithText(app.t("opening.home")).assertExists()
        compose.onNodeWithTag("sort-filter").assertDoesNotExist()
        compose.onNodeWithTag("filter-chip-price").assertDoesNotExist()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/280-shop-opening-${language.code}.png")
    }

    @Test fun shopOpeningEn() = shopOpening(Language.EN)
    @Test fun shopOpeningAr() = shopOpening(Language.AR)

    @Test fun homeOpeningEn() {
        val app = model(Language.EN, variant = "empty")
        compose.setContent { NetLetApp(app, "home") }
        swipeUntilComposed(app.t("opening.title"))
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/281-home-opening-en.png")
        compose.onNodeWithText(app.t("opening.join")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("auth.welcome")), timeoutMillis = 20_000)
    }

    /**
     * A new store's first look at its portal: what to do first, above figures
     * that are all noughts, with the next step's button; put away, one line
     * brings it back.
     */
    private fun firstSteps(language: Language) {
        val app = model(language, variant = "fresh")
        compose.setContent { NetLetApp(app, "portal?path=/admin") }
        compose.waitUntilAtLeastOneExists(hasTestTag("launch-title"), timeoutMillis = 20_000)
        compose.onNodeWithText(app.t("launch.titleStore")).assertExists()
        // The product is done and waits on NetLet, so what is next is the documents.
        compose.onNodeWithTag("launch-act-documents").assertExists()
        compose.onNodeWithTag("launch-act-addProduct").assertDoesNotExist()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/282-portal-first-steps-${language.code}.png")
        compose.onNodeWithTag("launch-hide").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasTestTag("launch-show"), timeoutMillis = 20_000)
        compose.onNodeWithTag("launch-title").assertDoesNotExist()
        compose.onNodeWithTag("launch-show").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasTestTag("launch-act-documents"), timeoutMillis = 20_000)
        compose.onNodeWithTag("launch-act-documents").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("storeDocs.title")), timeoutMillis = 20_000)
    }

    @Test fun portalFirstStepsEn() = firstSteps(Language.EN)
    @Test fun portalFirstStepsAr() = firstSteps(Language.AR)

    @Test fun groceriesEn() = groceries(Language.EN)
    @Test fun groceriesAr() = groceries(Language.AR)

    /**
     * An order just placed: the disc springing and the pieces flying, then
     * the whole screen with its number and what the driver collects; View
     * your order goes on.
     */
    private fun orderPlaced(language: Language) {
        val app = model(language)
        var viewed = 0
        compose.mainClock.autoAdvance = false
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(
                com.netlet.marketplace.app.LocalApp provides app,
                androidx.compose.ui.platform.LocalLayoutDirection provides if (language.isRightToLeft) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr,
            ) {
                com.netlet.marketplace.ui.checkout.OrderPlacedScreen(
                    com.netlet.marketplace.model.PlacedOrder("NL-20261214-QRTVW", com.netlet.marketplace.core.Money(9_300)),
                    onView = { viewed += 1 },
                    onShop = {},
                )
            }
        }
        compose.mainClock.advanceTimeBy(380)
        if (language == Language.EN) com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/192-order-placed-moment-en.png")
        compose.mainClock.advanceTimeBy(1_500)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithText("NL-20261214-QRTVW").assertExists()
        compose.onNodeWithText(app.t("checkout.doneTitle")).assertExists()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/192-order-placed-${language.code}.png")
        compose.onNodeWithText(app.t("checkout.doneView")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
        assertEquals("View your order goes on", 1, viewed)
    }

    @Test fun orderPlacedEn() = orderPlaced(Language.EN)

    @Test fun orderPlacedAr() = orderPlaced(Language.AR)

    /**
     * The phone's own settings on Preferences: haptic feedback turned off by
     * a press on its row, and Clear cache emptying the cache with its toast.
     */
    private fun deviceSettings(language: Language) {
        val app = model(language, variant = "shopper")
        val planted = java.io.File(androidx.test.core.app.ApplicationProvider.getApplicationContext<Context>().cacheDir, "osmdroid/probe.png")
            .apply { parentFile!!.mkdirs(); writeBytes(ByteArray(8_192)) }
        compose.setContent { NetLetApp(app, "preferences") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("notify.cat.orders.title")), timeoutMillis = 20_000)
        swipeUntilNearTop(hasText(app.t("storage.title")))
        compose.waitForIdle()
        assertTrue(app.hapticsOn)
        compose.onAllNodes(hasText(app.t("haptics.title")) and hasClickAction())[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
        assertFalse("the row turns haptics off", app.hapticsOn)
        compose.onNodeWithText(app.t("storage.clear")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("storage.cleared")), timeoutMillis = 10_000)
        assertFalse("Clear cache empties the cache", planted.exists())
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/193-device-settings-${language.code}.png")
        app.setHaptics(true)
    }

    @Test fun deviceSettingsEn() = deviceSettings(Language.EN)

    @Test fun deviceSettingsAr() = deviceSettings(Language.AR)

    /**
     * The first launch's tutorial: Skip on its first page puts it away for
     * good, a swipe turns the page, Next walks to the last, and its Create
     * account opens the Profile tab's form already on Create account.
     */
    private fun tutorial(language: Language) {
        val app = model(language)
        app.tutorialShowing = true
        compose.setContent { NetLetApp(app) }
        compose.waitUntilAtLeastOneExists(hasText(app.t("ios.tutorial.welcomeTitle")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/183-tutorial-welcome-${language.code}.png")
        // A swipe toward the page's end turns to the next page, whichever way the language reads.
        compose.onAllNodesWithText(app.t("ios.tutorial.welcomeTitle"))[0].performTouchInput { if (language == Language.AR) swipeRight() else swipeLeft() }
        compose.waitUntilAtLeastOneExists(hasText(app.t("ios.tutorial.accountTitle")), timeoutMillis = 10_000)
        for (title in listOf("ios.tutorial.findTitle", "ios.tutorial.cartTitle", "ios.tutorial.ordersTitle")) {
            compose.onAllNodesWithText(app.t("ios.tutorial.next"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            compose.waitUntilAtLeastOneExists(hasText(app.t(title)), timeoutMillis = 10_000)
        }
        compose.waitUntilAtLeastOneExists(hasText(app.t("auth.modeRegister")), timeoutMillis = 10_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/184-tutorial-last-${language.code}.png")
        compose.onAllNodesWithText(app.t("auth.modeRegister")).fetchSemanticsNodes().let { assertTrue(it.isNotEmpty()) }
        compose.onAllNodes(hasText(app.t("auth.modeRegister")) and hasClickAction())[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(10_000) { compose.onAllNodesWithText(app.t("ios.tutorial.ordersTitle")).fetchSemanticsNodes().isEmpty() }
        // The Profile tab's form, on Create account: it asks for the name.
        compose.waitUntilAtLeastOneExists(hasText(app.t("auth.name")), timeoutMillis = 10_000)
        assertFalse("seen, the tutorial does not open on its own again", app.tutorialAtLaunch(signedIn = false))
    }

    @Test fun tutorialEn() = tutorial(Language.EN)

    @Test fun tutorialAr() = tutorial(Language.AR)

    /** Skip, on any page, puts the tutorial away and leaves the shop as it was. */
    @Test fun tutorialSkips() {
        val app = model(Language.EN)
        app.tutorialShowing = true
        compose.setContent { NetLetApp(app) }
        compose.waitUntilAtLeastOneExists(hasText(app.t("ios.tutorial.skip")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("ios.tutorial.skip"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(10_000) { compose.onAllNodesWithText(app.t("ios.tutorial.welcomeTitle")).fetchSemanticsNodes().isEmpty() }
        assertFalse(app.tutorialShowing)
        assertFalse(app.tutorialAtLaunch(signedIn = false))
    }

    @Test fun scanAtTheDoorEn() = scanAtTheDoor(Language.EN)

    @Test fun scanAtTheDoorAr() = scanAtTheDoor(Language.AR)

    /**
     * A cash order paid online instead, on NetLet's test page: "Change payment
     * method", KNET chosen, the page that says it takes no money, Pay, and the
     * order read again.
     */
    private fun payOnline(language: Language) {
        val app = model(language, variant = "payable")
        compose.setContent { NetLetApp(app, "order/NL-20261112-FQ3FX") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("orders.changePayment")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/165-order-payment-line-${language.code}.png")
        compose.onAllNodesWithText(app.t("orders.changePayment"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("checkout.payKnet")), timeoutMillis = 10_000)
        compose.onAllNodesWithText(app.t("checkout.payKnet"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("orders.payTestNote")), timeoutMillis = 10_000)
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/166-order-payment-sheet-${language.code}.png")
        val amount = app.money(com.netlet.marketplace.core.Money.parse("66.250")!!)
        compose.onAllNodesWithText(app.t("orders.payNow", "amount" to amount))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("pay.testNote")), timeoutMillis = 10_000)
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/167-test-payment-${language.code}.png")
        compose.onAllNodesWithText(app.t("pay.pay", "amount" to amount))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        // Paid, the sheet is put away whole — backing out would go back to the ways to pay instead. The test page is
        // what is on screen until the payment answers, so its going is what is waited for.
        compose.waitUntil(20_000) { compose.waitForIdle(); compose.onAllNodesWithText(app.t("pay.testNote")).fetchSemanticsNodes().isEmpty() }
        assertEquals(0, compose.onAllNodesWithText(app.t("orders.payNowCod", "amount" to amount)).fetchSemanticsNodes().size)
    }

    @Test fun payOnlineEn() = payOnline(Language.EN)

    @Test fun payOnlineAr() = payOnline(Language.AR)

    /** An order on its way: paid online, so the driver collects nothing, and the QR with its code to show at the door. */
    private fun showAtTheDoor(language: Language) {
        val app = model(language, variant = "ontheway")
        compose.setContent { NetLetApp(app, "order/NL-20261104-HMGQQ") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("orders.handoverTitle")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("orders.paidOnlineNothing"))[0].assertExists()
        compose.onAllNodesWithText(app.t("orders.handoverPaid"))[0].assertExists()
        compose.onAllNodesWithText("99VM CR2R", substring = true)[0].assertExists()
        // The code is drawn the box's size, not at no height under its name.
        val qr = compose.onAllNodesWithContentDescription(app.t("orders.handoverQrAlt"))[0].fetchSemanticsNode().size
        assertTrue("the QR is drawn: $qr", qr.height > 300 && qr.width > 300)
        // The parcel is on its way: said so, with its third step the one it is at (it read "Delivered" with the first lit).
        compose.onAllNodesWithContentDescription(app.t("track.stepNow", "step" to app.t("track.onTheWay")))[0].assertExists()
        compose.onAllNodesWithContentDescription(app.t("track.stepDone", "step" to app.t("track.preparing")))[0].assertExists()
        // Paid online, the way to pay no longer changes.
        assertEquals(0, compose.onAllNodesWithText(app.t("orders.changePayment")).fetchSemanticsNodes().size)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/168-order-door-code-${language.code}.png")
    }

    /**
     * The driver followed live (the iPhone's `TrackingPanel`), from an answer recorded
     * off the local server with a driver sharing: the company, the minutes as a band
     * from distance, and the map of the driver and the door.
     */
    private fun followTheDriver(language: Language) {
        val app = model(language, variant = "ontheway")
        compose.setContent { NetLetApp(app, "order/NL-20261104-HMGQQ") }
        val heading = app.t("tracking.onTheWay", "courier" to "Swift Delivery")
        compose.waitUntilAtLeastOneExists(hasText(heading), timeoutMillis = 20_000)
        swipeUntilNearTop(heading)
        compose.onAllNodesWithText(app.t("tracking.band", "low" to 15, "high" to 20))[0].assertExists()
        compose.onAllNodesWithText(app.t("tracking.estimate"), substring = true)[0].assertExists()
        compose.onAllNodesWithContentDescription(app.t("tracking.mapLabel"))[0].assertExists()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/179-follow-the-driver-${language.code}.png")
    }

    @Test fun followTheDriverEn() = followTheDriver(Language.EN)

    @Test fun followTheDriverAr() = followTheDriver(Language.AR)

    @Test fun showAtTheDoorEn() = showAtTheDoor(Language.EN)

    @Test fun showAtTheDoorAr() = showAtTheDoor(Language.AR)

    /** A phone with no camera is told its own camera app opens the QR, and offered none to open. */
    @Test fun scanWithNoCamera() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        org.robolectric.Shadows.shadowOf(context.packageManager).setSystemFeature(android.content.pm.PackageManager.FEATURE_CAMERA_ANY, false)
        val app = model(Language.EN, variant = "admin")
        compose.setContent { NetLetApp(app, "portal?path=/admin/dispatch/scan") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("dispatch.scanPhoneCamera")), timeoutMillis = 20_000)
        assertEquals(0, compose.onAllNodesWithText(app.t("dispatch.scanOpenCamera")).fetchSemanticsNodes().size)
    }

    /**
     * My orders narrowed, the iPhone's `OrderFiltersUITests`: the filter page's
     * status and year applied together as two chips, one taken off by its
     * cross, Clear all, a search that finds nothing saying so with Clear
     * filters, and the returns as one of the page's choices.
     */
    private fun myOrders(language: Language) {
        val app = model(language, variant = "shopper")
        compose.setContent { NetLetApp(app, "orders") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("orders.track")), timeoutMillis = 20_000)
        val press = { node: androidx.compose.ui.test.SemanticsNodeInteraction -> node.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) }
        press(compose.onNodeWithContentDescription(app.t("orders.filters")))
        compose.waitUntilAtLeastOneExists(hasText(app.t("orders.statusTitle")), timeoutMillis = 20_000)
        press(compose.onNodeWithText(app.t("orders.viewDelivered")))
        press(compose.onNodeWithText("2026"))
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/169-order-filters-${language.code}.png")
        press(compose.onNodeWithText(app.t("orders.whenApply")))
        // The two chips, and the button counting both.
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("orders.removeFilter", "name" to app.t("orders.viewDelivered"))), timeoutMillis = 20_000)
        compose.onNodeWithContentDescription(app.t("orders.removeFilter", "name" to "2026")).assertExists()
        compose.onNodeWithContentDescription(app.t("orders.filters") + " (2)").assertExists()
        // The delivered orders the server answered with (recorded off the local server).
        compose.waitUntilAtLeastOneExists(hasText("NL-20261208-7A4TY", substring = true), timeoutMillis = 20_000)
        assertEquals(0, compose.onAllNodesWithText("NL-20261019-GNVRV", substring = true).fetchSemanticsNodes().size)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/170-orders-narrowed-${language.code}.png")
        press(compose.onNodeWithContentDescription(app.t("orders.removeFilter", "name" to "2026")))
        compose.waitForIdle()
        assertEquals(0, compose.onAllNodesWithContentDescription(app.t("orders.removeFilter", "name" to "2026")).fetchSemanticsNodes().size)
        compose.onNodeWithContentDescription(app.t("orders.filters") + " (1)").assertExists()
        press(compose.onNodeWithText(app.t("orders.clearAll")))
        compose.waitForIdle()
        assertEquals(0, compose.onAllNodesWithText(app.t("orders.clearAll")).fetchSemanticsNodes().size)
        compose.onNodeWithContentDescription(app.t("orders.filters")).assertExists()
        // A search that finds nothing says so, and Clear filters brings every order back.
        compose.onNodeWithContentDescription(app.t("orders.searchLabel")).performTextInput("zzqx")
        compose.waitUntilAtLeastOneExists(hasText(app.t("orders.noMatchTitle")), timeoutMillis = 20_000)
        compose.onNodeWithText(app.t("orders.noMatchBody")).assertExists()
        press(compose.onNodeWithText(app.t("orders.clearFilters")))
        compose.waitUntilAtLeastOneExists(hasText(app.t("orders.track")), timeoutMillis = 20_000)
        assertEquals(0, compose.onAllNodesWithText(app.t("orders.noMatchTitle")).fetchSemanticsNodes().size)
        // The returns are one of the filter page's choices.
        press(compose.onNodeWithContentDescription(app.t("orders.filters")))
        compose.waitUntilAtLeastOneExists(hasText(app.t("orders.viewReturns")), timeoutMillis = 20_000)
        press(compose.onNodeWithText(app.t("orders.viewReturns")))
        press(compose.onNodeWithText(app.t("orders.whenApply")))
        compose.waitUntilAtLeastOneExists(hasText(app.t("returns.statusApproved")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/171-orders-returns-${language.code}.png")
    }

    @Test fun myOrdersEn() = myOrders(Language.EN)

    @Test fun myOrdersAr() = myOrders(Language.AR)

    /**
     * Each item's band, the iPhone's `OrderItemJourneyUITests`: a parcel on its
     * way says so with its four steps and Track order, the whole band the
     * press, which opens that item's parcel; an order still being got ready
     * says "Order received" with the first step lit.
     */
    private fun itemBands(language: Language) {
        val app = model(language, variant = "ontheway")
        compose.setContent { NetLetApp(app, "order/NL-20261104-HMGQQ") }
        val track = hasContentDescription(app.t("orders.track") + ": USB-C charger 65W", substring = true)
        compose.waitUntilAtLeastOneExists(track, timeoutMillis = 20_000)
        // Where it is is said first, before the press.
        val spoken = compose.onNode(track).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.ContentDescription].first()
        assertTrue(spoken, spoken.startsWith(app.t("orders.progressOnTheWay")))
        swipeUntilNearTop(track)
        compose.onRoot().captureRoboImage("build/shots/172-item-bands-${language.code}.png")
        compose.onNode(track).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("track.title")), timeoutMillis = 20_000)
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/173-item-track-${language.code}.png")
    }

    @Test fun itemBandsEn() = itemBands(Language.EN)

    @Test fun itemBandsAr() = itemBands(Language.AR)

    /** An order still being got ready: the band says received and offers Track order; an item that arrived and was rated says Edit. */
    @Test fun itemBandWaysOfBeing() {
        val app = model(Language.EN, variant = "payable")
        compose.setContent { NetLetApp(app, "order/NL-20261112-FQ3FX") }
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("orders.track") + ": Smart watch", substring = true), timeoutMillis = 20_000)
        val spoken = compose.onNode(hasContentDescription(app.t("orders.track") + ": Smart watch", substring = true)).fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsProperties.ContentDescription].first()
        assertTrue(spoken, spoken.startsWith(app.t("orders.progressReceived")))
    }

    /**
     * Edit order on an order no driver has yet: no circles and no bar until
     * Edit order; All chooses both items and the bar offers the order's own
     * acts, Cancel order and never Cancel items; one item chosen offers its
     * page, its quantity and cancelling it alone. Change order quotes a lower
     * quantity and confirms it at the figure shown; Change address moves the
     * order to a saved address; Help is this order's own issues, never the
     * account's; Done puts the circles away.
     */
    private fun editOrder(language: Language) {
        val app = model(language, variant = "pending")
        val press = androidx.compose.ui.semantics.SemanticsActions.OnClick
        compose.setContent { NetLetApp(app, "order/NL-20261103-PEND") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("orders.editOrder")), timeoutMillis = 20_000)
        val all = hasContentDescription(app.t("orders.chooseAllItems"))
        val lamp = hasContentDescription(app.t("select.item", "name" to "Harbour Desk Lamp"))
        assertEquals(0, compose.onAllNodes(all).fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodes(lamp).fetchSemanticsNodes().size)
        compose.onAllNodesWithText(app.t("orders.editOrder"))[0].performSemanticsAction(press)
        compose.waitUntilAtLeastOneExists(hasText(app.t("orders.chooseHint")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("orders.editDone"))[0].assertExists()

        // Every item chosen: the order's own acts, and Cancel order standing in for cancelling them all.
        compose.onAllNodes(all)[0].performSemanticsAction(press)
        compose.waitUntilAtLeastOneExists(hasText(app.t("orders.chosenCount", "count" to 2)), timeoutMillis = 20_000)
        for (key in listOf("orders.pickModify", "orders.pickBuyAgain", "orders.pickAddress", "orders.pickHelp", "orders.pickCancelOrder")) {
            compose.onAllNodesWithText(app.t(key))[0].assertExists()
        }
        for (key in listOf("orders.pickCancelItem", "orders.pickCancelItems", "orders.pickQuantity", "orders.pickView")) {
            assertEquals(key, 0, compose.onAllNodesWithText(app.t(key)).fetchSemanticsNodes().size)
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/174-edit-order-${language.code}.png")

        // One item: its page, its quantity and cancelling it alone, never the order.
        compose.onAllNodes(all)[0].performSemanticsAction(press)
        compose.waitUntil(20_000) { compose.onAllNodesWithText(app.t("orders.chooseHint")).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(lamp)[0].performSemanticsAction(press)
        compose.waitUntilAtLeastOneExists(hasText(app.t("orders.chosenCount", "count" to 1)), timeoutMillis = 20_000)
        for (key in listOf("orders.pickView", "orders.pickQuantity", "orders.pickModify", "orders.pickCancelItem")) {
            compose.onAllNodesWithText(app.t(key))[0].assertExists()
        }
        assertEquals(0, compose.onAllNodesWithText(app.t("orders.pickCancelOrder")).fetchSemanticsNodes().size)

        // Change order: a lower quantity, what it costs, then Confirm at the figure shown.
        compose.onAllNodesWithText(app.t("orders.pickModify"))[0].performSemanticsAction(press)
        compose.waitUntilAtLeastOneExists(hasText(app.t("orders.modifyNote")), timeoutMillis = 20_000)
        compose.onAllNodes(hasContentDescription(app.t("orders.modifyLess")))[0].performSemanticsAction(press)
        compose.onAllNodesWithText(app.t("orders.changeReview"))[0].performSemanticsAction(press)
        compose.waitUntilAtLeastOneExists(hasText(app.t("orders.quoteTitle")), timeoutMillis = 20_000)
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/175-change-order-${language.code}.png")
        compose.onAllNodesWithText(app.t("orders.changeConfirm"))[0].performSemanticsAction(press)
        compose.waitUntilAtLeastOneExists(hasText(app.t("orders.changeDone")), timeoutMillis = 20_000)
        compose.waitUntil(20_000) { compose.onAllNodesWithText(app.t("orders.modifyNote")).fetchSemanticsNodes().isEmpty() }
        // What was done takes the choice with it.
        compose.waitUntil(20_000) { compose.onAllNodesWithText(app.t("orders.chooseHint")).fetchSemanticsNodes().isNotEmpty() }

        // Change address: the address book as choices, and Deliver here instead.
        compose.onAllNodes(lamp)[0].performSemanticsAction(press)
        compose.waitUntilAtLeastOneExists(hasText(app.t("orders.pickAddress")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("orders.pickAddress"))[0].performSemanticsAction(press)
        compose.waitUntilAtLeastOneExists(hasText("البيت"), timeoutMillis = 20_000)
        compose.onAllNodesWithText("البيت")[0].performSemanticsAction(press)
        compose.onAllNodesWithText(app.t("orders.addressSend"))[0].performSemanticsAction(press)
        compose.waitUntilAtLeastOneExists(hasText(app.t("orders.addressDone", "amount" to app.money(com.netlet.marketplace.core.Money(60_000)))), timeoutMillis = 20_000)
        compose.waitUntil(20_000) { compose.onAllNodesWithText(app.t("orders.addressSend")).fetchSemanticsNodes().isEmpty() }

        // Help: this order's issues, never the account's.
        compose.waitUntil(20_000) { compose.onAllNodes(lamp).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(lamp)[0].performSemanticsAction(press)
        compose.waitUntilAtLeastOneExists(hasText(app.t("orders.pickHelp")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("orders.pickHelp"))[0].performSemanticsAction(press)
        compose.waitUntilAtLeastOneExists(hasText(app.t("orders.getHelp")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("help.issue.late"))[0].assertExists()
        assertEquals(0, compose.onAllNodesWithText(app.t("help.issue.account")).fetchSemanticsNodes().size)
    }

    @Test fun editOrderEn() = editOrder(Language.EN)

    @Test fun editOrderAr() = editOrder(Language.AR)

    /** Done puts the circles and the bar away, the choice with them. */
    @Test fun doneEndsEditing() {
        val app = model(Language.EN, variant = "pending")
        val press = androidx.compose.ui.semantics.SemanticsActions.OnClick
        compose.setContent { NetLetApp(app, "order/NL-20261103-PEND") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("orders.editOrder")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("orders.editOrder"))[0].performSemanticsAction(press)
        val all = hasContentDescription(app.t("orders.chooseAllItems"))
        compose.waitUntilAtLeastOneExists(all, timeoutMillis = 20_000)
        compose.onAllNodes(all)[0].performSemanticsAction(press)
        compose.waitUntilAtLeastOneExists(hasText(app.t("orders.chosenClear")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("orders.editDone"))[0].performSemanticsAction(press)
        compose.waitUntil(20_000) { compose.onAllNodes(all).fetchSemanticsNodes().isEmpty() }
        assertEquals(0, compose.onAllNodesWithText(app.t("orders.chosenClear")).fetchSemanticsNodes().size)
        compose.onAllNodesWithText(app.t("orders.editOrder"))[0].assertExists()
    }

    /**
     * Two-step sign-in, the website's and the iPhone's: the right password on
     * an account with two-step on signs nobody in and asks for the
     * authenticator app's code; Verify with nothing typed says what is
     * missing; six digits (Arabic-Indic ones read as digits) send themselves
     * and sign in. A backup code is the other way, and a spent one is said.
     */
    private fun twoStepSignIn(language: Language, backup: Boolean) {
        val app = model(language, variant = if (backup) "twostepbackup" else "twostep")
        compose.setContent { NetLetApp(app, Tab.PROFILE.route) }
        compose.waitUntilAtLeastOneExists(hasText(app.t("auth.welcome")), timeoutMillis = 20_000)
        compose.onAllNodes(hasSetTextAction() and hasContentDescription(app.t("auth.email")))[0].performTextInput("noura@shop.test")
        compose.onAllNodes(hasSetTextAction() and hasContentDescription(app.t("auth.password")))[0].performTextInput("a long passphrase")
        // The form's button, the last "Sign in" on the page (the first is the switch's half).
        compose.onAllNodes(hasText(app.t("auth.signInTitle")) and hasClickAction()).let { it[it.fetchSemanticsNodes().size - 1] }
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("twoStep.stepTitle")), timeoutMillis = 10_000)
        assertEquals("nobody is signed in before the code", null, app.session.user)
        assertEquals("the password's form is put away", 0, compose.onAllNodes(hasSetTextAction() and hasContentDescription(app.t("auth.password"))).fetchSemanticsNodes().size)
        compose.onNodeWithTag("second-step-verify").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("twoStep.codeShape")), timeoutMillis = 5_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/261-two-step-${language.code}.png")
        if (backup) {
            compose.onNodeWithTag("second-step-switch").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            compose.waitUntilAtLeastOneExists(hasText(app.t("twoStep.backupBody")), timeoutMillis = 5_000)
            compose.onNodeWithTag("second-step-verify").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            compose.waitUntilAtLeastOneExists(hasText(app.t("twoStep.backupRequired")), timeoutMillis = 5_000)
            compose.onAllNodes(hasSetTextAction() and hasContentDescription(app.t("twoStep.backupLabel")))[0].performTextInput("ABCD-2345")
            compose.onNodeWithTag("second-step-verify").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        } else {
            compose.onAllNodes(hasSetTextAction() and hasContentDescription(app.t("twoStep.codeLabel")))[0].performTextInput("١٢٣٤٥٦")
        }
        compose.waitUntil(20_000) { app.session.user != null }
        assertEquals(2, app.session.user?.id)
        compose.waitUntilDoesNotExist(hasText(app.t("twoStep.stepTitle")), timeoutMillis = 10_000)
        if (backup) compose.waitUntilAtLeastOneExists(hasText(app.t("twoStep.backupUsed")), timeoutMillis = 5_000)
    }

    @Test fun twoStepSignInEn() = twoStepSignIn(Language.EN, backup = false)

    @Test fun twoStepSignInAr() = twoStepSignIn(Language.AR, backup = false)

    @Test fun twoStepBackupCodeEn() = twoStepSignIn(Language.EN, backup = true)

    /**
     * A store's owner two-step is required of and not set up yet: the portal
     * is still their door, and its front page says where to set it up and
     * draws nothing of the portal behind it.
     */
    private fun twoStepHeld(language: Language) {
        val app = model(language, variant = "twostepheld")
        compose.setContent { NetLetApp(app, "portal") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("twoStep.gateTitle")), timeoutMillis = 20_000)
        compose.onAllNodesWithText(app.t("twoStep.gateBodyStore"))[0].assertExists()
        compose.onAllNodesWithText("vendor.netlet.net", substring = true)[0].assertExists()
        assertEquals(0, compose.onAllNodesWithText(app.t("admin.allClear")).fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText(app.t("admin.noAccess")).fetchSemanticsNodes().size)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/262-two-step-held-${language.code}.png")
    }

    @Test fun twoStepHeldEn() = twoStepHeld(Language.EN)

    @Test fun twoStepHeldAr() = twoStepHeld(Language.AR)
}
