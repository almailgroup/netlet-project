package com.netlet.marketplace.net

import com.netlet.marketplace.core.AiRules
import com.netlet.marketplace.model.DraftSpec
import com.netlet.marketplace.model.ProductDraft
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * "Generate with AI" on the phone — the iPhone's `AIGateway.catalog`: a
 * token signed for the store, the catalogue route asked with the notes, the
 * department (null said as null) and the photos, its one JSON answer read
 * whole, the token asked for again once when the gateway refuses it, and a
 * refusal said by its code.
 */
class CatalogGatewayTest {
    /** The server: `ai.catalogSession` answers a fresh token each time, and remembers which store it was for. */
    private class Server : Transport {
        val asked = mutableListOf<String>()
        override suspend fun send(request: HttpRequest): HttpResponse {
            check(request.url.contains("ai.catalogSession")) { request.url }
            asked += request.body.orEmpty()
            return HttpResponse(200, """{"result":{"data":{"json":{"available":true,"url":"https://ai.netlet.test","token":"c${asked.size}","expiresAt":4102444800000}}}}""")
        }
    }

    private class Lines(private val replies: List<Pair<Int, String>>) : ChatLines {
        val posts = mutableListOf<Triple<String, String, String>>()
        override suspend fun post(url: String, token: String, json: String, onLine: suspend (String) -> Unit): ChatReply {
            val (status, text) = replies[posts.size.coerceAtMost(replies.size - 1)]
            posts += Triple(url, token, json)
            if (status != 200) return ChatReply(status, text)
            text.lines().forEach { onLine(it) }
            return ChatReply(200, null)
        }
    }

    /** A draft as the gateway answers it, written over several lines as a server may. */
    private val answer = """
        {
          "ok": true,
          "data": {
            "title": { "en": "Samsung Galaxy A55", "ar": "سامسونج جالكسي A55" },
            "description": { "en": "A phone with a bright screen.", "ar": "هاتف بشاشة ساطعة." },
            "department": "electronics",
            "tags": ["phone", "samsung"],
            "attributes": [{ "key": "storage", "value": "256" }, { "key": "warranty", "value": "One year" }],
            "missing": ["battery"],
            "seo": { "title": "Samsung Galaxy A55", "description": "Bright screen" }
          }
        }
    """.trimIndent()

    private fun gateway(server: Server, lines: Lines) = AIGateway(
        TrpcClient("https://netlet.net", server), { AiRules() }, lines,
        mint = { TrpcClient("https://netlet.net", server).call(AIApi.catalogSession, AIApi.CatalogScope(7)) },
    )

    @Test fun asksTheCatalogueRouteAndReadsItsDraftWhole() = runBlocking {
        val server = Server()
        val lines = Lines(listOf(200 to answer))
        val draft = gateway(server, lines).catalog(CatalogAssistBody("en", "Galaxy A55, 256 GB", null, listOf(CatalogImage("image/jpeg", "QUJD"))))
        assertEquals("Samsung Galaxy A55", draft.title.en)
        assertEquals("electronics", draft.department)
        assertEquals(listOf("storage", "warranty"), draft.attributes.map { it.key })
        assertEquals(listOf("battery"), draft.missing)
        val (url, token, sent) = lines.posts.single()
        assertEquals("https://ai.netlet.test/api/ai/catalog-assist", url)
        assertEquals("c1", token)
        // The department is said as null rather than left out, as the web does.
        val body = Json.parseToJsonElement(sent).jsonObject
        assertTrue(sent, body.containsKey("department") && body["department"].toString() == "null")
        assertEquals("QUJD", body["images"]!!.jsonArray.single().jsonObject["data"]!!.jsonPrimitive.content)
        // The token was signed for the store the form is creating in.
        assertTrue(server.asked.single(), server.asked.single().contains("\"vendorId\":7"))
    }

    @Test fun asksForAFreshTokenOnceWhenTheGatewayRefusesIt() = runBlocking {
        val server = Server()
        val lines = Lines(listOf(401 to """{"ok":false,"error":{"code":"unauthorised"}}""", 200 to answer))
        gateway(server, lines).catalog(CatalogAssistBody("ar", "notes", "electronics", emptyList()))
        assertEquals(listOf("c1", "c2"), lines.posts.map { it.second })
    }

    @Test fun aRefusalIsSaidByItsCode() = runBlocking {
        for ((status, text, code) in listOf(
            Triple(429, """{"ok":false,"error":{"code":"rate_limited"}}""", "rate_limited"),
            Triple(200, """{"ok":false,"error":{"code":"model_refused"}}""", "model_refused"),
            Triple(502, "Bad gateway", "model_unavailable"),
            Triple(200, """{"ok":true}""", "model_unavailable"),
        )) {
            try {
                gateway(Server(), Lines(listOf(status to text))).catalog(CatalogAssistBody("en", "notes", null, emptyList()))
                fail("$status $text should be refused")
            } catch (refusal: GatewayRefusal) {
                assertEquals(text, code, refusal.code)
            }
        }
    }

    @Test fun theCreateCallCarriesTheDraftedRowsAndNotTheBlankOnes() {
        val input = PortalApi.createInput(
            3, ProductDraft(title = "Phone", price = "120.000"), "", 1, emptyList(), emptyList(), refurbished = false,
            specs = listOf(DraftSpec("storage", " 256 "), DraftSpec("ram", " ")),
        ).jsonObject
        val rows = input["specs"]!!.jsonArray.map { it.jsonObject["key"]!!.jsonPrimitive.content to it.jsonObject["value"]!!.jsonPrimitive.content }
        assertEquals(listOf("storage" to "256"), rows)
        assertFalse(PortalApi.createInput(3, ProductDraft(title = "Phone", price = "1"), "", null, emptyList(), emptyList(), false).jsonObject.containsKey("specs"))
    }
}
