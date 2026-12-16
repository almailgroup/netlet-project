package com.netlet.marketplace.ui

import android.content.Context
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.NetLetApplication
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.core.Language
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The pages move quickly and the toast leaves gently: a move between two tabs
 * is over in a third of a second (it was the library's 700ms cross-fade, which
 * read as the app hesitating), and a toast keeps its words while it fades.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class MotionScreensTest {
    @get:Rule val compose = createComposeRule(effectContext = kotlinx.coroutines.test.StandardTestDispatcher())

    private fun open(): AppModel {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("netlet.demo", Context.MODE_PRIVATE)
        prefs.edit().clear().putString(AppModel.LANGUAGE_KEY, Language.EN.code).apply()
        val app = NetLetApplication.makeModel(context, demo = true)
        compose.setContent { NetLetApp(app, "home") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("home.shopByCategory"), substring = true), timeoutMillis = 20_000)
        compose.waitForIdle()
        return app
    }

    private fun count(text: String) = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().size

    @Test fun aMoveBetweenTwoTabsIsOverInAThirdOfASecond() {
        val app = open()
        val home = app.t("home.shopByCategory")
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription(app.t(Tab.CATEGORIES.label)).performSemanticsAction(SemanticsActions.OnClick)
        // The home page is still leaving a moment after the press...
        compose.mainClock.advanceTimeBy(48)
        assertTrue("the old page is drawn as it leaves", count(home) > 0)
        // ...and gone well before the old 700ms cross-fade would have let it go.
        compose.mainClock.advanceTimeBy(400)
        assertEquals("the move is over by 450ms", 0, count(home))
        compose.mainClock.autoAdvance = true
    }

    @Test fun aToastKeepsItsWordsWhileItLeaves() {
        val app = open()
        compose.runOnIdle { app.toast("Moved to Saved items") {} }
        compose.waitUntilAtLeastOneExists(hasText("Moved to Saved items"), timeoutMillis = 5_000)
        compose.mainClock.autoAdvance = false
        // Undo takes it down at once, as a press does.
        compose.runOnIdle { app.undoToast() }
        compose.mainClock.advanceTimeBy(48)
        assertTrue("its words stay while it fades", count("Moved to Saved items") > 0)
        compose.mainClock.advanceTimeBy(500)
        assertEquals("and it is gone once it has", 0, count("Moved to Saved items"))
        compose.mainClock.autoAdvance = true
    }
}
