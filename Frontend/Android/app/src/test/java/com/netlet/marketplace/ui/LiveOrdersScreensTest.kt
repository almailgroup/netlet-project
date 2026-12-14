package com.netlet.marketplace.ui

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.netlet.marketplace.NetLetApplication
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LiveOrders
import com.netlet.marketplace.app.OrderChannel
import com.netlet.marketplace.app.OrderNotifier
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.widget.OrderCard
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Orders on the lock screen, as the shopper meets them: Preferences' switch
 * with the line saying the phone keeps NetLet's notifications out and the way
 * to let them through, and the card on an opened order on its way offering to
 * follow it there, which "Not now" puts away for good.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class LiveOrdersScreensTest {
    @get:Rule val compose = createComposeRule(effectContext = kotlinx.coroutines.test.StandardTestDispatcher())

    /** The phone keeps NetLet's notifications out until a test lets them through. */
    private class Shut : OrderNotifier {
        override var allowed = false
        override fun showing() = emptyList<String>()
        override fun show(reference: String, card: OrderCard, readAt: Long, channel: OrderChannel) = Unit
        override fun end(reference: String, last: OrderCard?, readAt: Long, channel: OrderChannel) = Unit
        override fun endAll() = Unit
    }

    private fun model(language: Language, variant: String): Pair<AppModel, LiveOrders> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("netlet.demo", Context.MODE_PRIVATE)
        prefs.edit().clear().putString(AppModel.LANGUAGE_KEY, language.code).apply()
        // The ask's "Not now" and the system's question are kept in the app's own preferences.
        context.getSharedPreferences("netlet", Context.MODE_PRIVATE).edit().clear().commit()
        val app = NetLetApplication.makeModel(context, demo = true, variant = variant)
        val live = LiveOrders(app, context.getSharedPreferences("netlet.livescreens", Context.MODE_PRIVATE).also { it.edit().clear().commit() }, Shut())
        app.liveOrders = live
        return app to live
    }

    private fun bringUp(matcher: SemanticsMatcher) {
        var last = Float.NaN
        repeat(20) {
            val nodes = compose.onAllNodes(matcher).fetchSemanticsNodes()
            val height = compose.onRoot().fetchSemanticsNode().size.height
            val top = nodes.firstOrNull()?.positionInRoot?.y
            if (top != null && top >= 0f && top < height * 0.45f) return
            if (top != null && top == last) return
            last = top ?: Float.NaN
            compose.onRoot().performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.4f) }
            compose.waitForIdle()
            repeat(8) { compose.mainClock.advanceTimeBy(250); compose.waitForIdle() }
        }
    }

    private fun preferences(language: Language) {
        val (app, live) = model(language, "shopper")
        compose.setContent { NetLetApp(app, "preferences") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("notify.cat.orders.title")), timeoutMillis = 20_000)
        bringUp(hasText(app.t("android.live.switch")))
        compose.waitForIdle()
        assertTrue(live.switchedOn)
        // On, and the phone keeps them out: said, with the way to let them through.
        compose.waitUntilAtLeastOneExists(hasText(app.t("android.live.systemOff")), timeoutMillis = 10_000)
        assertTrue(
            compose.onAllNodes(hasText(app.t("android.live.allow")) or hasText(app.t("android.live.openSettings"))).fetchSemanticsNodes().isNotEmpty(),
        )
        compose.onRoot().captureRoboImage("build/shots/228-lock-screen-switch-${language.code}.png")
        // Turned off: the line goes, and the switch is kept.
        compose.onAllNodes(hasText(app.t("android.live.switch")) and hasClickAction())[0].performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(10_000) { compose.onAllNodes(hasText(app.t("android.live.systemOff"))).fetchSemanticsNodes().isEmpty() }
        assertFalse(live.switchedOn)
    }

    @Test fun preferencesEn() = preferences(Language.EN)
    @Test fun preferencesAr() = preferences(Language.AR)

    private fun orderAsk(language: Language) {
        val (app, _) = model(language, "ontheway")
        compose.setContent { NetLetApp(app, "order/NL-20261104-HMGQQ") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("orders.handoverTitle")), timeoutMillis = 20_000)
        bringUp(hasText(app.t("android.live.askTitle")))
        compose.waitUntilAtLeastOneExists(hasText(app.t("android.live.askTitle")), timeoutMillis = 10_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/229-lock-screen-ask-${language.code}.png")
        // "Not now" puts it away, and it is not offered again on the next order opened.
        compose.onAllNodes(hasText(app.t("android.live.notNow")) and hasClickAction())[0].performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(10_000) { compose.onAllNodes(hasText(app.t("android.live.askTitle"))).fetchSemanticsNodes().isEmpty() }
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertTrue(context.getSharedPreferences("netlet", Context.MODE_PRIVATE).getBoolean("netlet.liveAskDeclined", false))
    }

    @Test fun orderAskEn() = orderAsk(Language.EN)
    @Test fun orderAskAr() = orderAsk(Language.AR)

    /** Where the shopper turned the switch off, the order asks nothing. */
    @Test fun noAskWhereTheSwitchIsOff() {
        val (app, live) = model(Language.EN, "ontheway")
        kotlinx.coroutines.runBlocking { live.setSwitchedOn(false) }
        compose.setContent { NetLetApp(app, "order/NL-20261104-HMGQQ") }
        compose.waitUntilAtLeastOneExists(hasText(app.t("orders.handoverTitle")), timeoutMillis = 20_000)
        bringUp(hasText(app.t("orders.handoverTitle")))
        repeat(6) {
            compose.onRoot().performTouchInput { swipeUp() }
            compose.waitForIdle()
        }
        assertTrue(compose.onAllNodes(hasText(app.t("android.live.askTitle"))).fetchSemanticsNodes().isEmpty())
        compose.onRoot().performTouchInput { swipeDown() }
    }
}
