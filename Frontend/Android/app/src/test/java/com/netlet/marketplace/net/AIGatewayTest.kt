package com.netlet.marketplace.net

import com.netlet.marketplace.core.AiRules
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * The phone's side of the AI gateway: the stream read a line at a time
 * (`parseChatEvent`'s cases), the token asked for again once when the gateway
 * refuses it, a refusal said by its code, and no gateway said as one.
 */
class AIGatewayTest {
    /** The server: `ai.chatSession` answers a fresh token each time it is asked. */
    private class Server(private val available: Boolean = true) : Transport {
        var minted = 0
        override suspend fun send(request: HttpRequest): HttpResponse {
            check(request.url.contains("ai.chatSession")) { request.url }
            minted++
            val json = if (available) """{"available":true,"url":"https://ai.netlet.test/","token":"t$minted","expiresAt":4102444800000}"""
            else """{"available":false}"""
            return HttpResponse(200, """{"result":{"data":{"json":$json}}}""")
        }
    }

    private class Lines(private val replies: List<Pair<Int, String?>>, private val stream: List<String> = emptyList()) : ChatLines {
        val posts = mutableListOf<Pair<String, String>>()
        override suspend fun post(url: String, token: String, json: String, onLine: suspend (String) -> Unit): ChatReply {
            val (status, body) = replies[posts.size.coerceAtMost(replies.size - 1)]
            posts += url to token
            if (status == 200) stream.forEach { onLine(it) }
            return ChatReply(status, body)
        }
    }

    private val body = ChatRequestBody("en", listOf(ChatTurn("user", "Hello")), null)

    private fun gateway(server: Server, lines: Lines) = AIGateway(TrpcClient("https://netlet.net", server), { AiRules() }, lines)

    @Test fun parsesTheStreamsLines() {
        assertEquals(ChatEvent.Delta("Hi"), ChatEvent.parse("""data: {"type":"delta","text":"Hi"}"""))
        assertEquals(ChatEvent.Done("stop"), ChatEvent.parse("""data: {"type":"done","finish":"stop"}"""))
        assertEquals(ChatEvent.Done("blocked"), ChatEvent.parse("""data:{"type":"done","finish":"blocked"}"""))
        assertEquals(ChatEvent.Failed("rate_limited"), ChatEvent.parse("""data: {"type":"error","code":"rate_limited"}"""))
        assertNull(ChatEvent.parse(": keep-alive"))
        assertNull(ChatEvent.parse("""data: {"type":"done","finish":"maybe"}"""))
        assertNull(ChatEvent.parse("data: not json"))
        assertNull(ChatEvent.parse("""data: {"type":"delta","text":3}"""))
    }

    @Test fun streamsAnAnswerFromTheChatRoute() = runBlocking {
        val server = Server()
        val lines = Lines(listOf(200 to null), listOf("""data: {"type":"delta","text":"Hel"}""", """data: {"type":"delta","text":"lo"}""", """data: {"type":"done","finish":"stop"}"""))
        val seen = mutableListOf<ChatEvent>()
        gateway(server, lines).chat(body) { seen += it }
        assertEquals(listOf(ChatEvent.Delta("Hel"), ChatEvent.Delta("lo"), ChatEvent.Done("stop")), seen)
        assertEquals("https://ai.netlet.test/api/ai/chat" to "t1", lines.posts.single())
    }

    @Test fun keepsItsTokenUntilItIsAboutToLapse() = runBlocking {
        val server = Server()
        val lines = Lines(listOf(200 to null))
        val gateway = gateway(server, lines)
        gateway.chat(body) {}
        gateway.chat(body) {}
        assertEquals(1, server.minted)
    }

    @Test fun asksForAFreshTokenOnceWhenTheGatewayRefusesIt() = runBlocking {
        val server = Server()
        val lines = Lines(listOf(401 to """{"error":{"code":"unauthorised"}}""", 200 to null))
        gateway(server, lines).chat(body) {}
        assertEquals(listOf("t1", "t2"), lines.posts.map { it.second })
    }

    @Test fun aSecondRefusedTokenIsARefusalNotALoop() = runBlocking {
        val server = Server()
        val lines = Lines(listOf(401 to """{"error":{"code":"unauthorised"}}"""))
        try {
            gateway(server, lines).chat(body) {}
            fail("expected a refusal")
        } catch (refusal: GatewayRefusal) {
            assertEquals("unauthorised", refusal.code)
        }
        assertEquals(2, lines.posts.size)
    }

    @Test fun aRefusalIsSaidByItsCode() = runBlocking {
        val lines = Lines(listOf(429 to """{"error":{"code":"rate_limited"}}"""))
        try {
            gateway(Server(), lines).chat(body) {}
            fail("expected a refusal")
        } catch (refusal: GatewayRefusal) {
            assertEquals("rate_limited", refusal.code)
            assertEquals("ai.error.tooMany", refusal.messageKey)
        }
        assertEquals("ai.error.unavailable", GatewayRefusal("model_unavailable").messageKey)
        assertEquals("ai.error.contact", GatewayRefusal("contact_details").messageKey)
    }

    @Test fun noGatewayIsSaidAsOneAndNothingIsPosted() = runBlocking {
        val lines = Lines(listOf(200 to null))
        try {
            gateway(Server(available = false), lines).chat(body) {}
            fail("expected a refusal")
        } catch (refusal: GatewayRefusal) {
            assertEquals("not_configured", refusal.code)
            assertEquals("ai.error.unavailable", refusal.messageKey)
        }
        assertTrue(lines.posts.isEmpty())
    }

    @Test fun sendsTheProductAsNullRatherThanLeavingItOut() {
        val json = kotlinx.serialization.json.Json { encodeDefaults = true; explicitNulls = true }
        val text = json.encodeToString(ChatRequestBody.serializer(), body)
        assertTrue(text, text.contains("\"product\":null"))
    }
}
