package com.netlet.marketplace.ui

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.NetLetApplication
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Phrasebook
import com.netlet.marketplace.core.Reference
import com.netlet.marketplace.net.DemoTransport
import com.netlet.marketplace.net.HttpRequest
import com.netlet.marketplace.net.Transport
import com.netlet.marketplace.net.TrpcClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A page opened from a list, and Back: the list is as it was left. A page
 * is taken off the screen while another is over it, and what it kept in a
 * plain `remember` went with it — a department narrowed to one store and
 * sorted by price came back whole and in the shop's order.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class BackKeepsThePageTest {
    @get:Rule val compose = createComposeRule(effectContext = kotlinx.coroutines.test.StandardTestDispatcher())

    private fun open(start: String): AppModel {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("netlet.demo", Context.MODE_PRIVATE)
        prefs.edit().clear().putString(AppModel.LANGUAGE_KEY, Language.EN.code).apply()
        val app = NetLetApplication.makeModel(context, demo = true)
        compose.setContent { NetLetApp(app, start) }
        return app
    }

    private val aCard = SemanticsMatcher("a product card") { node ->
        node.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("card-") == true
    }

    /** Sorts by price, opens the first product, comes back, and finds the page still sorted. */
    private fun sortedStaysSorted(start: String) {
        val app = open(start)
        compose.waitUntilAtLeastOneExists(aCard, timeoutMillis = 20_000)
        val chosen = app.t("browse.sortBy") + ": " + app.t("browse.sort.priceLow")
        compose.onNodeWithContentDescription(app.t("browse.sortBy") + ": " + app.t("browse.sort.relevance")).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("browse.sort.priceLow")), timeoutMillis = 5_000)
        compose.onNodeWithText(app.t("browse.sort.priceLow")).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasContentDescription(chosen), timeoutMillis = 5_000)
        compose.waitForIdle()

        compose.onAllNodes(aCard)[0].performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("product.addToCart")), timeoutMillis = 20_000)
        compose.waitUntil(5_000) { compose.onAllNodesWithContentDescription(chosen).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithContentDescription(app.t("nav.back")).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasTestTag("sort-filter"), timeoutMillis = 10_000)
        compose.waitForIdle()
        compose.onNodeWithContentDescription(chosen).assertExists("Back lost the order the shopper chose")
    }

    @Test fun aDepartmentComesBackSorted() = sortedStaysSorted("department/electronics")

    @Test fun aSearchComesBackSorted() = sortedStaysSorted("search?q=watch")

    /** The recordings, with every address asked for kept. */
    private class Counted(private val demo: DemoTransport) : Transport by demo {
        val asked = java.util.concurrent.CopyOnWriteArrayList<String>()
        override suspend fun send(request: HttpRequest) = demo.send(request).also { asked += request.url }
        fun lists() = asked.filter { it.contains("inventory.products.list") }
    }

    /**
     * A portal desk asked for its list twice as it opened, once for the page
     * and once for a search nobody had typed; and a product opened from a
     * searched list, then Back, found every product again on page one.
     */
    @Test fun aDeskAsksOnceAndComesBackSearched() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("netlet.demo", Context.MODE_PRIVATE)
        prefs.edit().clear().putString(AppModel.LANGUAGE_KEY, Language.EN.code).apply()
        val shop = Counted(DemoTransport(context.assets, "shopper"))
        val book = Phrasebook.read(
            context.assets.open("dictionary.json").bufferedReader().use { it.readText() },
            context.assets.open("plurals.json").bufferedReader().use { it.readText() },
        )
        val app = AppModel(TrpcClient("https://netlet.net", shop), Reference.read(context.assets), book, prefs, Language.EN, demo = true)
        compose.setContent { NetLetApp(app, "portal?path=/admin/products") }
        compose.waitUntilAtLeastOneExists(hasText("Bluetooth speaker", substring = true), timeoutMillis = 20_000)
        // Past the pause a typed word waits for.
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        assertEquals("the list was asked for once as the page opened", 1, shop.lists().size)

        val box = app.t("admin.searchProducts")
        compose.onNodeWithContentDescription(box).performTextInput("speaker")
        compose.waitUntil(10_000) { shop.lists().any { it.contains("speaker") } }
        compose.waitForIdle()
        val before = shop.lists().size
        compose.onAllNodes(hasText("Bluetooth speaker", substring = true))[0].performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("admin.sectionDetails")), timeoutMillis = 20_000)
        compose.waitForIdle()
        compose.onAllNodes(hasContentDescription(app.t("nav.back")))[0].performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasContentDescription(box), timeoutMillis = 10_000)
        compose.waitForIdle()
        compose.onNodeWithContentDescription(box).assertTextContains("speaker")
        compose.waitUntil(10_000) { shop.lists().size > before }
        assertTrue("what is asked again on Back is the search, not the whole list", shop.lists().drop(before).all { it.contains("speaker") })
    }
}
