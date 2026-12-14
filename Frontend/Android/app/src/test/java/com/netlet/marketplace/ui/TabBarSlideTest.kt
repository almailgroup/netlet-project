package com.netlet.marketplace.ui

import android.content.Context
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.netlet.marketplace.NetLetApplication
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.core.Language
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The tab bar slides away on a scroll down and comes back on a scroll up,
 * the grocery button goes with it, and "Need help?" folds to its mark and rides down with it — read off the
 * home page itself, through the nested scrolling every page already does.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class TabBarSlideTest {
    @get:Rule val compose = createComposeRule(effectContext = kotlinx.coroutines.test.StandardTestDispatcher())

    private fun open(language: Language): AppModel {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("netlet.demo", Context.MODE_PRIVATE)
        prefs.edit().clear().putString(AppModel.LANGUAGE_KEY, language.code).apply()
        val app = NetLetApplication.makeModel(context, demo = true)
        compose.setContent { NetLetApp(app, "home") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("home.shopByCategory"), substring = true), timeoutMillis = 20_000)
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("shopChat.needHelpName")), timeoutMillis = 20_000)
        compose.waitForIdle()
        return app
    }

    /** The Home tab's top, unclipped, against the screen's height. */
    private fun tabTop(app: AppModel): Float =
        compose.onNodeWithContentDescription(app.t(Tab.HOME.label)).fetchSemanticsNode().positionInRoot.y

    /** "Need help?"'s width: its words are no node of their own, so the pill's width says whether they are drawn. */
    private fun assistantWidth(app: AppModel): Int =
        compose.onAllNodesWithContentDescription(app.t("shopChat.needHelpName"))[0].fetchSemanticsNode().size.width

    private fun screen(): Float = compose.onRoot().fetchSemanticsNode().size.height.toFloat()

    private fun slides(language: Language) {
        val app = open(language)
        val height = screen()
        val shownAt = tabTop(app)
        assertTrue("the bar starts on the screen", shownAt < height)
        assertFalse(app.tabBarAway)
        val open = assistantWidth(app)
        val grocery = hasContentDescription(app.t("ios.groceries.title"))
        assertEquals("the grocery button starts on the page", 1, compose.onAllNodes(grocery).fetchSemanticsNodes().size)
        // A scroll down the page: away, the words of "Need help?" gone, and the grocery button with the bar.
        compose.onRoot().performTouchInput { swipeUp(startY = height * 0.75f, endY = height * 0.35f) }
        compose.waitForIdle()
        assertTrue("a scroll down sends the bar away", app.tabBarAway)
        compose.waitUntil(5_000) { compose.onAllNodes(grocery).fetchSemanticsNodes().isEmpty() }
        assertTrue("the bar has left the screen", tabTop(app) >= height)
        val mark = assistantWidth(app)
        assertTrue("\"Need help?\" folds to its mark ($open → $mark)", mark < open - 60)
        compose.onRoot().captureRoboImage("build/shots/226-tab-bar-away-${language.code}.png")
        // A scroll back up brings it back where it was.
        compose.onRoot().performTouchInput { swipeDown(startY = height * 0.4f, endY = height * 0.55f) }
        compose.waitForIdle()
        assertFalse("a scroll up brings the bar back", app.tabBarAway)
        compose.waitUntil(5_000) { compose.onAllNodes(grocery).fetchSemanticsNodes().size == 1 }
        assertEquals(shownAt, tabTop(app), 1f)
        assertEquals("and opens again", open, assistantWidth(app))
    }

    @Test fun theBarSlidesAwayAndBackEn() = slides(Language.EN)

    @Test fun theBarSlidesAwayAndBackAr() = slides(Language.AR)

    /** A new page starts with the bar shown, whatever the last one left it as. */
    @Test fun aNewPageStartsWithTheBarShown() {
        val app = open(Language.EN)
        val height = screen()
        compose.onRoot().performTouchInput { swipeUp(startY = height * 0.75f, endY = height * 0.35f) }
        compose.waitForIdle()
        assertTrue(app.tabBarAway)
        compose.onNodeWithContentDescription(app.t(Tab.CATEGORIES.label)).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntilAtLeastOneExists(hasText(app.t("nav.categories")), timeoutMillis = 10_000)
        compose.waitForIdle()
        assertFalse(app.tabBarAway)
        assertTrue(tabTop(app) < height)
    }
}
