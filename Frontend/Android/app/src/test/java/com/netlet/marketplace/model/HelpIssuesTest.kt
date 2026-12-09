package com.netlet.marketplace.model

import com.netlet.marketplace.net.SelfHelpApi
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The help centre's small rules, the iPhone's `HelpIssues` and `Validation.emailProblem` case for case. */
class HelpIssuesTest {
    @Test fun anIssueIsFiledWhereNetLetsDeskLooksForIt() {
        assertEquals("order", HelpIssues.topic(null))
        assertEquals("delivery", HelpIssues.topic("late"))
        assertEquals("payment", HelpIssues.topic("payment"))
        assertEquals("account", HelpIssues.topic("account"))
        for (issue in listOf("damaged", "wrong", "return", "exchange", "warranty")) assertEquals(issue, "return", HelpIssues.topic(issue))
    }

    @Test fun aPanelAndAPageAreCalledWhatTheOrderCallsThem() {
        assertEquals("orders.trackItem", HelpIssues.panelLabel("track", item = true))
        assertEquals("orders.track", HelpIssues.panelLabel("track", item = false))
        assertEquals("help.offer.otherReason", HelpIssues.panelLabel("returnForm", item = true))
        assertEquals("orders.rateItems", HelpIssues.panelLabel("rate", item = true))
        assertEquals(AppLink.Profile to "help.page.profile", HelpIssues.page("security"))
        assertEquals(AppLink.Profile to "help.page.profile", HelpIssues.page("profile"))
        assertEquals(AppLink.Preferences to "help.page.notifications", HelpIssues.page("notifications"))
        assertEquals(AppLink.Returns to "help.page.returns", HelpIssues.page("returns"))
    }

    @Test fun aReturnsAnswerIsReportedToAPersonByWhatHappened() {
        assertEquals("returnApproved", HelpIssues.doneForReturn("refund", "approved"))
        assertEquals("exchangeDeclined", HelpIssues.doneForReturn("exchange", "declined"))
        assertEquals("returnWaiting", HelpIssues.doneForReturn("refund", "requested"))
    }

    @Test fun anOrderFoundByItsNumberSaysHowItIsPaidAndWhereEachLineIs() {
        assertEquals("orders.statusPaid", HelpIssues.payment("paid"))
        assertEquals("orders.payOnDelivery", HelpIssues.payment("pending_payment"))
        assertEquals("orders.lineShipped", HelpIssues.line("shipped"))
        assertEquals("orders.linePending", HelpIssues.line("pending"))
    }

    @Test fun theLookupsEmailIsThereAndOne() {
        assertEquals("auth.emailRequired", HelpIssues.emailProblem("  "))
        assertEquals("auth.emailInvalid", HelpIssues.emailProblem("noura"))
        assertEquals("auth.emailInvalid", HelpIssues.emailProblem("noura@example"))
        assertEquals("auth.emailInvalid", HelpIssues.emailProblem("noura @example.com"))
        assertEquals("auth.emailInvalid", HelpIssues.emailProblem("noura@.com"))
        assertNull(HelpIssues.emailProblem(" noura@example.com "))
    }

    @Test fun anAnswerThatAsksWhichItemSaysSoFirst() {
        val item = SelfHelpAnswer.Item(id = 1, title = "Lamp", fulfilment = "delivered")
        assertTrue(SelfHelpAnswer(say = listOf(SupportThread.Part("help.pickItem")), items = listOf(item)).picksItem)
        assertFalse("no items, nothing to pick", SelfHelpAnswer(say = listOf(SupportThread.Part("help.pickItem"))).picksItem)
        assertFalse(SelfHelpAnswer(say = listOf(SupportThread.Part("help.damaged.return")), items = listOf(item)).picksItem)
        assertTrue(HelpOffer("return").isAct)
        assertFalse(HelpOffer("open", panel = "track").isAct)
        assertFalse(HelpOffer("page", to = "profile").isAct)
    }

    /** The handover's issue and line are nullable, not optional: a null is written, never left out. */
    @Test fun aHandoverWritesItsNulls() {
        val sent = SelfHelpApi.openInput("order", null, "", issue = null, lineId = null, done = listOf(HelpIssues.Done("cancelOrder", null)))
        assertNull("no order, no reference", sent["orderReference"])
        val handover = sent.getValue("handover").jsonObject
        assertEquals(JsonNull, handover["issue"])
        assertEquals(JsonNull, handover["lineId"])
        val done = handover.getValue("done").jsonArray.single().jsonObject
        assertEquals("cancelOrder", done.getValue("act").jsonPrimitive.content)
        assertEquals(JsonNull, done["lineId"])
        val many = SelfHelpApi.openInput("return", "NL-1", "Damaged", "damaged", 3, List(14) { HelpIssues.Done("failed", it) })
        assertEquals("at most what the server takes", SelfHelpApi.MAX_DONE, many.getValue("handover").jsonObject.getValue("done").jsonArray.size)
        assertEquals("3", many.getValue("handover").jsonObject.getValue("lineId").jsonPrimitive.content)
    }
}
