package com.netlet.marketplace.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import android.content.Context
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.NetLetApplication
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.core.Language
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The tab bar marks the tab a page belongs to: the website's `aria-current`
 * on the tab the address names, and its grey pill under it.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class TabBarTest {
    @get:Rule val compose = createComposeRule(effectContext = kotlinx.coroutines.test.StandardTestDispatcher())

    private fun open(start: String, waitFor: String): AppModel {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("netlet.demo", Context.MODE_PRIVATE)
        prefs.edit().clear().putString(AppModel.LANGUAGE_KEY, Language.EN.code).apply()
        val app = NetLetApplication.makeModel(context, demo = true)
        compose.setContent { NetLetApp(app, start) }
        compose.waitUntilAtLeastOneExists(hasText(app.t(waitFor), substring = true), timeoutMillis = 20_000)
        compose.waitForIdle()
        return app
    }

    private fun assertOnly(app: AppModel, tab: Tab) {
        for (each in Tab.entries) {
            val node = compose.onNodeWithContentDescription(app.t(each.label), useUnmergedTree = true)
            if (each == tab) node.assertIsSelected() else node.assertIsNotSelected()
        }
    }

    @Test fun homeMarksHome() = assertOnly(open("home", "home.shopByCategory"), Tab.HOME)

    @Test fun categoriesMarksCategories() = assertOnly(open("categories", "nav.categories"), Tab.CATEGORIES)

    @Test fun dealsMarksDeals() = assertOnly(open("deals", "nav.deals"), Tab.DEALS)

    @Test fun aDepartmentMarksCategories() = assertOnly(open("department/electronics", "category.electronics"), Tab.CATEGORIES)

    @Test fun theCartMarksTheCart() = assertOnly(open("cart", "cart.empty"), Tab.CART)

    /**
     * Home leaves a page opened from the home page, on a fresh launch too.
     * Restoring Home put back the very page being left: popping up to the
     * start destination with its state saved files that page under Home when
     * nothing is filed there yet, so the Home tab did nothing until another
     * tab had been pressed first.
     */
    @Test fun homeLeavesAPageOpenedFromTheHomePage() {
        val app = open("home", "home.shopByCategory")
        compose.onNodeWithTag("hero-tile-newArrivals").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("browse.allProducts")), timeoutMillis = 10_000)
        compose.onNodeWithContentDescription(app.t(Tab.HOME.label)).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasTestTag("hero-tile-newArrivals"), timeoutMillis = 10_000)
        compose.waitForIdle()
        assertOnly(app, Tab.HOME)
    }
}
