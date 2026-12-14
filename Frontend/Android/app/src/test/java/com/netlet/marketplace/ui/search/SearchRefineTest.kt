package com.netlet.marketplace.ui.search

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.net.DemoTransport
import com.netlet.marketplace.net.HttpRequest
import com.netlet.marketplace.net.HttpResponse
import com.netlet.marketplace.net.Transport
import com.netlet.marketplace.net.TrpcClient
import com.netlet.marketplace.ui.product.SimilarDestination
import com.netlet.marketplace.ui.product.similarDestination
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * "Refine with NetLet AI" and "Find similar", the iPhone's `askRefined` and
 * `findSimilar`: what is sent to the server, what its answer lands on, and
 * what is said when the model does not answer.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SearchRefineTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    /** A server that answers `search.refine` with `reply`, or refuses with `refusal`, keeping what it was sent. */
    private class Refiner(private val reply: String? = null, private val refusal: String? = null) : Transport {
        val sent = mutableListOf<HttpRequest>()
        override suspend fun send(request: HttpRequest): HttpResponse {
            sent += request
            refusal?.let {
                return HttpResponse(429, """{"error":{"json":{"message":"$it","code":-32029,"data":{"code":"TOO_MANY_REQUESTS","httpStatus":429}}}}""")
            }
            return HttpResponse(200, """{"result":{"data":{"json":{"query":${Json.encodeToString(kotlinx.serialization.serializer<String>(), reply ?: "")},"terms":[]}}}}""")
        }
    }

    private fun shelf(): List<Product> = runBlocking {
        TrpcClient("https://netlet.net", DemoTransport(context.assets)).call(Api.search, Api.Search(q = "a", locale = "en", limit = 60)).products
    }

    @Test fun theTitlesAreTheShelfsOwnDistinctAndAtMostTwentyFour() {
        val products = shelf()
        assertTrue("the recording holds something to choose among", products.isNotEmpty())
        val titles = refineTitles(products + products)
        assertEquals("each title once", titles.distinct(), titles)
        assertTrue(titles.size <= 24)
        assertTrue(titles.all { it.length <= 160 })
        assertEquals(products.first().title.trim().take(160), titles.first())
    }

    @Test fun theModelsWordsAreSearchedAndWhatWasSentIsTheWordsAndTheTitles() = runBlocking {
        val server = Refiner(reply = "  Smart watch  ")
        val outcome = refineSearch(TrpcClient("https://netlet.net", server), "a watch for running", shelf())
        assertEquals(RefineOutcome.Search("Smart watch"), outcome)
        val body = Json.parseToJsonElement(server.sent.single().body!!).jsonObject["json"]!!.jsonObject
        assertEquals("a watch for running", body["query"]!!.jsonPrimitive.content)
        assertTrue(body["catalogTitles"]!!.jsonArray.isNotEmpty())
        assertTrue(server.sent.single().url.contains("search.refine"))
    }

    @Test fun aBlankAnswerSearchesTheWordsAsTyped() = runBlocking {
        assertEquals(RefineOutcome.Search("lamp"), refineSearch(TrpcClient("https://netlet.net", Refiner(reply = " ")), "lamp", shelf()))
    }

    @Test fun theHourlyCeilingHasItsOwnWordsAndAnythingElseIsNotAvailable() = runBlocking {
        val ceiling = refineSearch(TrpcClient("https://netlet.net", Refiner(refusal = "search.refineTooMany")), "lamp", shelf())
        assertEquals(RefineOutcome.Note("search.refineTooMany"), ceiling)
        // The demo has no recording for it: the server's own "not found", as a phone with no model would hear "not configured".
        val missing = refineSearch(TrpcClient("https://netlet.net", DemoTransport(context.assets)), "lamp", shelf())
        assertEquals(RefineOutcome.Note("header.aiUnavailable"), missing)
        assertEquals("header.aiUnavailable", refineNoteFor(ApiError.Offline(null)))
    }

    @Test fun nothingToChooseAmongSendsNothing() = runBlocking {
        val server = Refiner(reply = "lamp")
        assertEquals(RefineOutcome.Note("header.aiUnavailable"), refineSearch(TrpcClient("https://netlet.net", server), "lamp", emptyList()))
        assertTrue(server.sent.isEmpty())
    }

    @Test fun findSimilarLandsOnASearchInTheDepartmentOrTheDepartment() = runBlocking {
        assertEquals(SimilarDestination.Search("running shoes", "style"), similarDestination(Api.SimilarReply("query", " running shoes ", "style")))
        assertEquals(SimilarDestination.Search("running shoes", null), similarDestination(Api.SimilarReply("query", "running shoes", null)))
        assertEquals("a query with no words is the department", SimilarDestination.Department("style"), similarDestination(Api.SimilarReply("query", "  ", "style")))
        assertEquals("no department is the whole shop", SimilarDestination.Department("all"), similarDestination(Api.SimilarReply("department", null, null)))
        // The recording, made with no model to read the photo: the department alone.
        val recorded = TrpcClient("https://netlet.net", DemoTransport(context.assets)).call(Api.findSimilar, Api.SimilarInput("216", "en"))
        assertEquals(SimilarDestination.Department("style"), similarDestination(recorded))
    }
}
