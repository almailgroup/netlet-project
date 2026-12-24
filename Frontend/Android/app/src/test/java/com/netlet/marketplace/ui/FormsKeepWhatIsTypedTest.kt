package com.netlet.marketplace.ui

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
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
 * A long page is a lazy list, which lets go of what is well off the screen:
 * a product's new name typed in the editor was the old one again once the
 * seller had gone down to a size and back.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class FormsKeepWhatIsTypedTest {
    @get:Rule val compose = createComposeRule(effectContext = kotlinx.coroutines.test.StandardTestDispatcher())

    @Test fun aNameTypedInTheEditorIsThereAfterALookFurtherDown() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("netlet.demo", Context.MODE_PRIVATE)
        prefs.edit().clear().putString(AppModel.LANGUAGE_KEY, Language.EN.code).apply()
        val app = NetLetApplication.makeModel(context, demo = true, variant = "shopper")
        compose.setContent { NetLetApp(app, "portal?path=/admin/products/10") }
        val name = app.t("admin.fieldTitle")
        compose.waitUntilAtLeastOneExists(hasContentDescription(name), timeoutMillis = 20_000)
        compose.onAllNodesWithContentDescription(name)[0].performTextReplacement("Linen shirt, washed")

        fun scrollTo(key: String, until: SemanticsMatcher) {
            compose.onAllNodes(hasScrollToKeyAction())[0].performScrollToKey(key)
            compose.waitUntilAtLeastOneExists(until, timeoutMillis = 10_000)
            compose.waitForIdle()
        }
        // Down to the sizes, and a price typed there: the name's box no longer has the keyboard, so nothing holds it.
        scrollTo("variants", hasText(app.t("admin.variants")))
        compose.onAllNodesWithText(app.t("admin.variants"))[0].performSemanticsAction(SemanticsActions.OnClick)
        val price = app.t("admin.variantPrice")
        compose.waitUntilAtLeastOneExists(hasContentDescription(price, substring = true), timeoutMillis = 10_000)
        compose.onAllNodesWithContentDescription(price, substring = true)[0].performTextReplacement("9.500")
        scrollTo("delete", hasText(app.t("admin.deleteProduct"), substring = true))
        scrollTo("details", hasContentDescription(name))
        compose.onAllNodesWithContentDescription(name)[0].assertTextContains("Linen shirt, washed")
        scrollTo("variants", hasContentDescription(price, substring = true))
        compose.onAllNodesWithContentDescription(price, substring = true)[0].assertTextContains("9.500")
    }
}
