package com.netlet.marketplace.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.model.CopilotAnswer
import com.netlet.marketplace.model.CopilotBrief
import com.netlet.marketplace.model.CopilotRules
import com.netlet.marketplace.model.PortalRules
import com.netlet.marketplace.model.SellerIdentity
import com.netlet.marketplace.net.DemoTransport
import com.netlet.marketplace.net.HttpRequest
import com.netlet.marketplace.net.HttpResponse
import com.netlet.marketplace.net.PortalApi
import com.netlet.marketplace.net.Transport
import com.netlet.marketplace.net.TrpcClient
import com.netlet.marketplace.ui.portal.copilotFor
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The portal's co-pilot, the iPhone's `CopilotSheet`: what a question may
 * hold before it is sent, what is sent with it, what each answer is said as,
 * and who is offered the co-pilot at all.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CopilotChatTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    /** A server that answers `inventory.copilot.ask` with `answer` (or fails), once `gate` is open, keeping what it was sent. */
    private class Copilot(private val answer: String? = null, private val gate: kotlinx.coroutines.CompletableDeferred<Unit>? = null) : Transport {
        val sent = mutableListOf<HttpRequest>()
        override suspend fun send(request: HttpRequest): HttpResponse {
            sent += request
            gate?.await()
            answer ?: throw java.io.IOException("offline")
            return HttpResponse(200, """{"result":{"data":{"json":$answer}}}""")
        }
    }

    private fun client(transport: Transport) = TrpcClient("https://netlet.net", transport)

    private fun turnsSent(request: HttpRequest) =
        Json.parseToJsonElement(request.body.orEmpty()).jsonObject["json"]!!.jsonObject["turns"]!!.jsonArray
            .map { it.jsonObject["role"]!!.jsonPrimitive.content to it.jsonObject["text"]!!.jsonPrimitive.content }

    @Test fun aQuestionIsHeldToTheServersRuleBeforeItIsSent() {
        assertEquals("copilot.empty", CopilotRules.problem("   "))
        assertEquals("copilot.tooLong", CopilotRules.problem("a".repeat(CopilotRules.MAX_QUESTION + 1)))
        assertNull(CopilotRules.problem("a".repeat(CopilotRules.MAX_QUESTION)))
        assertEquals("copilot.contact", CopilotRules.problem("Call me on 99887766"))
        assertEquals("copilot.contact", CopilotRules.problem("write to noura@example.com"))
        assertNull(CopilotRules.problem("What should I restock first?"))
    }

    @Test fun theInquiriesAreOfferedOnlyWhileSomeWait() {
        assertEquals(4, CopilotRules.suggestions(CopilotBrief(inquiries = 0)).size)
        assertEquals("copilot.suggest.inquiries", CopilotRules.suggestions(CopilotBrief(inquiries = 2)).last())
    }

    @Test fun eachAnswerIsSaidByItsOwnKey() {
        assertNull(CopilotRules.failureKey(CopilotAnswer("answer", text = "Fine")))
        assertEquals("copilot.tooMany", CopilotRules.failureKey(CopilotAnswer("tooMany")))
        assertEquals("copilot.contact", CopilotRules.failureKey(CopilotAnswer("refused", reason = "copilot.contact")))
        assertEquals("copilot.unavailable", CopilotRules.failureKey(CopilotAnswer("refused")))
        assertEquals("copilot.unavailable", CopilotRules.failureKey(CopilotAnswer("unavailable")))
    }

    @Test fun anAnswerKeepsAtMostTwoProposalsAndALaterQuestionCarriesTheConversation() = runBlocking {
        val server = Copilot(
            """{"kind":"answer","text":"Restock the watch.","actions":[{"kind":"open","page":"/admin/stock"},""" +
                """{"kind":"reorder","variantId":3,"level":6,"product":"Smart watch"},{"kind":"open","page":"/admin/orders"}]}""",
        )
        val chat = CopilotChat(client(server))
        assertTrue(chat.send("  What should I restock?  ", "en"))
        assertEquals(listOf("admin" to "What should I restock?"), turnsSent(server.sent.single()))
        val reply = chat.turns.last()
        assertEquals("Restock the watch.", reply.text)
        assertEquals(2, reply.actions.size)
        assertEquals("reorder", reply.actions[1].kind)
        assertTrue(chat.send("And next week?", "ar"))
        assertEquals(
            listOf("admin" to "What should I restock?", "copilot" to "Restock the watch.", "admin" to "And next week?"),
            turnsSent(server.sent.last()),
        )
        assertTrue(server.sent.last().body.orEmpty().contains("\"locale\":\"ar\""))
    }

    @Test fun aQuestionTheRuleRefusesIsNotSent() = runBlocking {
        val server = Copilot("""{"kind":"answer","text":"x"}""")
        val chat = CopilotChat(client(server))
        assertFalse(chat.send("ring 99887766", "en"))
        assertEquals("copilot.contact", chat.problem)
        assertTrue(server.sent.isEmpty())
        assertTrue(chat.turns.isEmpty())
    }

    @Test fun aFailedAnswerIsShownAndNeverSentAgain() = runBlocking {
        val chat = CopilotChat(client(Copilot(null)))
        assertTrue(chat.send("How did sales go?", "en"))
        assertEquals("copilot.unavailable", chat.turns.last().failedKey)
        val server = Copilot("""{"kind":"tooMany"}""")
        val again = CopilotChat(client(server))
        again.turns += chat.turns
        assertTrue(again.send("Try again", "en"))
        assertEquals(listOf("admin" to "How did sales go?", "admin" to "Try again"), turnsSent(server.sent.single()))
        assertEquals("copilot.tooMany", again.turns.last().failedKey)
        assertFalse(again.asking)
    }

    @Test fun atMostSixteenTurnsGoWithAQuestion() = runBlocking {
        val server = Copilot("""{"kind":"answer","text":"ok"}""")
        val chat = CopilotChat(client(server))
        repeat(10) { chat.send("Question $it", "en") }
        val sent = turnsSent(server.sent.last())
        assertEquals(CopilotRules.MAX_TURNS, sent.size)
        assertEquals("admin" to "Question 9", sent.last())
        chat.clear()
        assertTrue(chat.turns.isEmpty())
    }

    /** Typed out a letter at a time, its proposals only once it is all there, and no second question meanwhile. */
    @Test fun anAnswerIsTypedOutBeforeItsProposals() = runBlocking {
        val words = "Restock the smart watch first, then the lamps."
        val chat = CopilotChat(client(Copilot("""{"kind":"answer","text":"$words","actions":[{"kind":"open","page":"/admin/stock"}]}"""))) { false }
        val asking = async { chat.send("What first?", "en") }
        while (chat.turns.lastOrNull()?.text?.length !in 5 until words.length) kotlinx.coroutines.delay(5)
        assertTrue(chat.turns.last().writing)
        assertFalse(chat.send("And then?", "en"))
        assertTrue(asking.await())
        assertEquals(words, chat.turns.last().text)
        assertFalse(chat.busy)
        assertEquals(1, chat.turns.last().actions.size)
    }

    /** A new conversation leaves an answer still being typed behind. */
    @Test fun aNewConversationIsNotWrittenOver() = runBlocking {
        val chat = CopilotChat(client(Copilot("""{"kind":"answer","text":"${"Restock the lamps. ".repeat(12)}"}"""))) { false }
        val asking = async { chat.send("What first?", "en") }
        while (chat.turns.lastOrNull()?.writing != true) kotlinx.coroutines.delay(5)
        chat.clear()
        asking.await()
        assertTrue(chat.turns.isEmpty())
    }

    /** Nor does an answer still on its way land in the new one, or hold it up. */
    @Test fun anAnswerToTheOldConversationIsLeftBehind() = runBlocking {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val slow = Copilot("""{"kind":"answer","text":"Restock the lamps."}""", gate)
        val chat = CopilotChat(client(slow))
        val asking = async { chat.send("What first?", "en") }
        while (slow.sent.isEmpty()) kotlinx.coroutines.delay(5)
        chat.clear()
        assertFalse(chat.busy)
        gate.complete(Unit)
        asking.await()
        assertTrue(chat.turns.isEmpty())
        assertTrue(chat.send("And sales?", "en"))
        assertEquals(listOf("admin" to "And sales?"), turnsSent(slow.sent.last()))
        assertEquals(2, chat.turns.size)
    }

    @Test fun bothBriefsDecode() = runBlocking {
        val store = TrpcClient("https://netlet.net", DemoTransport(context.assets)).call(PortalApi.copilotBrief)
        assertTrue(store.ask)
        assertEquals(5, store.insights.size)
        assertEquals("critical", store.insights.first().tone)
        assertEquals("/admin/stock", store.insights.first().action?.page)
        val reorder = store.insights[1].action!!
        assertEquals("reorder" to 3, reorder.kind to reorder.variantId)
        assertEquals(6, reorder.level)
        assertEquals("1110.877", store.insights.first { it.key == "copilot.insight.forecast" }.params["amount"]?.content)
        assertEquals("category.electronics", store.insights.last().words?.get("department"))
        val netlet = TrpcClient("https://netlet.net", DemoTransport(context.assets, "admin")).call(PortalApi.copilotBrief)
        assertTrue(netlet.insights.isNotEmpty())
    }

    @Test fun theCopilotIsForWhoReadsTheShelfAndNeverADriver() = runBlocking {
        val rules = PortalRules.read(context.assets.open("portal.json").bufferedReader().readText())
        fun me(variant: String?): SellerIdentity = runBlocking { TrpcClient("https://netlet.net", DemoTransport(context.assets, variant)).call(PortalApi.me) }
        val can: (SellerIdentity, String, Int?) -> Boolean = { actor, capability, vendor -> rules.can(actor, capability, vendor) }
        assertTrue("a store's owner", copilotFor(me("shopper"), can))
        assertTrue("NetLet", copilotFor(me("admin"), can))
        assertFalse("a driver", copilotFor(me("courier"), can))
        assertFalse("nobody", copilotFor(null, can))
    }
}
