package com.netlet.marketplace.ui

import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.net.ApiError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** A read asked again and again: what a failure, a changed question and two at once do to the page. */
class AnswerTest {
    private val offline = java.io.IOException("offline")

    @Test fun aRefreshThatFailsLeavesThePageAsItWas() = runBlocking {
        val answer = Answer<String>()
        assertEquals(LoadState.Loading, answer.value)
        answer.ask { "drawn" }
        answer.ask { throw offline }
        assertEquals(LoadState.Loaded("drawn"), answer.value)
    }

    @Test fun aFirstReadThatFailsSaysSo() = runBlocking {
        val answer = Answer<String>()
        answer.ask { throw offline }
        assertTrue((answer.value as LoadState.Failed).error is ApiError.Offline)
        answer.ask { "drawn" }
        assertEquals(LoadState.Loaded("drawn"), answer.value)
    }

    /** The old filter's rows under the new filter's name would be a claim about the shop. */
    @Test fun aFailedReadOfAnotherQuestionIsNotAnsweredByTheLast() = runBlocking {
        val answer = Answer<String>()
        answer.ask("toDo") { "to do" }
        answer.ask("done") { throw offline }
        assertTrue(answer.value is LoadState.Failed)
    }

    @Test fun twoReadsAtOnceAreAnsweredByTheLater() = runBlocking {
        val answer = Answer<String>()
        val slow = CompletableDeferred<String>()
        val first = launch { answer.ask("a") { slow.await() } }
        yield()
        answer.ask("b") { "later" }
        slow.complete("earlier")
        first.join()
        assertEquals(LoadState.Loaded("later"), answer.value)
    }

    @Test fun aCancelledReadWritesNothing() = runBlocking {
        val answer = Answer<String>()
        answer.ask { "drawn" }
        try {
            answer.ask("next") { throw CancellationException("the page went") }
            fail("a cancellation is not an answer")
        } catch (_: CancellationException) {
        }
        assertEquals(LoadState.Loaded("drawn"), answer.value)
    }
}
