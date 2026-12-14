package com.netlet.marketplace.ui

import android.content.Context
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.netlet.marketplace.NetLetApplication
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.model.SearchExamples
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The empty search field offers the shop's own examples in turn — a
 * department, a brand, a kind of product — rather than one word that may not
 * be true of the shop; the field's name for TalkBack stays "Search NetLet".
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class SearchExampleTest {
    @get:Rule val compose = createComposeRule(effectContext = kotlinx.coroutines.test.StandardTestDispatcher())

    private fun turns(language: Language) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("netlet.demo", Context.MODE_PRIVATE)
        prefs.edit().clear().putString(AppModel.LANGUAGE_KEY, language.code).apply()
        val app = NetLetApplication.makeModel(context, demo = true)
        compose.setContent { NetLetApp(app, "home") }
        compose.waitUntil(20_000) { app.home.counts != null && app.home.brands.isNotEmpty() && app.searchExamples.size >= 2 }
        val examples = app.searchExamples
        assertTrue("a department comes first", app.reference.shopDepartments.any { app.t(it.label).equals(examples[0], ignoreCase = true) })
        showing(examples[0])
        compose.waitUntilAtLeastOneExists(hasContentDescription(app.t("header.searchAria")), timeoutMillis = 10_000)
        compose.onRoot().captureRoboImage("build/shots/227-search-example-${language.code}.png")
        // After its 2.6 seconds the next one rolls up in its place.
        compose.mainClock.advanceTimeBy(SearchExamples.STAY_MS + 800)
        showing(examples[1])
    }

    /** The example showing, read from the field's unmerged tree: the field merges its words into its own name. */
    private fun showing(example: String) = compose.waitUntil(10_000) {
        compose.onAllNodes(hasTestTag("search-example:$example"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }

    @Test fun theFieldTurnsThroughTheShopsExamplesEn() = turns(Language.EN)

    @Test fun theFieldTurnsThroughTheShopsExamplesAr() = turns(Language.AR)
}
