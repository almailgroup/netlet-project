package com.netlet.marketplace.core

import com.netlet.marketplace.net.Api
import com.netlet.marketplace.net.HttpRequest
import com.netlet.marketplace.net.HttpResponse
import com.netlet.marketplace.net.Transport
import com.netlet.marketplace.net.TrpcClient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The web's `lib/productViews.ts` and the iPhone's `ViewCounting`, on their cases. */
class ViewCountingTest {
    @Test fun aProductIsCountedAsNewOnceADay() {
        val (first, list) = ViewCounting.countToday(null, "12", "2026-12-09")
        assertTrue(first)
        assertEquals(listOf("12"), list.ids)
        val (again, same) = ViewCounting.countToday(list, "12", "2026-12-09")
        assertFalse("the same product the same day is a view, not a visitor", again)
        assertEquals(list, same)
        val (tomorrow, fresh) = ViewCounting.countToday(list, "12", "2026-12-10")
        assertTrue("a new day forgets the old list", tomorrow)
        assertEquals(ViewCounting.Counted("2026-12-10", listOf("12")), fresh)
    }

    @Test fun theListKeepsTheNewestWhenFull() {
        val full = ViewCounting.Counted("2026-12-09", (1..ViewCounting.MOST_KEPT).map(Int::toString))
        val (_, next) = ViewCounting.countToday(full, "new", "2026-12-09")
        assertEquals(ViewCounting.MOST_KEPT, next.ids.size)
        assertEquals("2", next.ids.first())
        assertEquals("new", next.ids.last())
    }

    @Test fun theDayIsKuwaits() {
        // 21:30 UTC on the 9th is half past midnight on the 10th in Kuwait.
        assertEquals("2026-12-10", ViewCounting.kuwaitDay(java.time.Instant.parse("2026-12-09T21:30:00Z").toEpochMilli()))
        assertEquals("2026-12-09", ViewCounting.kuwaitDay(java.time.Instant.parse("2026-12-09T20:59:00Z").toEpochMilli()))
    }

    @Test fun theSourceIsThePageUnderneath() {
        assertEquals("home", ViewCounting.sourceOf("home"))
        assertEquals("search", ViewCounting.sourceOf("search?q={q}"))
        assertEquals("browse", ViewCounting.sourceOf("department/{slug}?sub={sub}"))
        assertEquals("browse", ViewCounting.sourceOf("deals"))
        assertEquals("browse", ViewCounting.sourceOf("brand/{name}"))
        assertEquals("browse", ViewCounting.sourceOf("refurbished?dept={dept}"))
        assertEquals("browse", ViewCounting.sourceOf("occasion/{slug}"))
        assertEquals("product", ViewCounting.sourceOf("product/{handle}"))
        assertEquals("account", ViewCounting.sourceOf("saved"))
        assertEquals("account", ViewCounting.sourceOf("order/{reference}"))
        assertEquals("other", ViewCounting.sourceOf("help"))
        assertEquals("nothing under it", "other", ViewCounting.sourceOf(null))
    }

    /** The server needs the channel said: the client leaves a default value out of what it sends. */
    @Test fun aViewSaysItsChannel() = kotlinx.coroutines.runBlocking {
        var body = ""
        val transport = object : Transport {
            override suspend fun send(request: HttpRequest): HttpResponse {
                body = request.body.orEmpty()
                return HttpResponse(200, """{"result":{"data":{"json":{"counted":true}}}}""")
            }
        }
        TrpcClient("https://netlet.net", transport).call(Api.recordView, Api.ViewRecord(productId = 12, channel = "app", source = "home", firstToday = true))
        val sent = Json.parseToJsonElement(body).jsonObject["json"]!!.jsonObject
        assertEquals("app", sent["channel"]?.jsonPrimitive?.content)
        assertEquals("home", sent["source"]?.jsonPrimitive?.content)
        assertEquals("true", sent["firstToday"]?.jsonPrimitive?.content)
    }
}
