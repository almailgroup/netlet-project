package com.netlet.marketplace.app

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The clock under an answer, each wait a tenth of a second of a clock the test owns. */
class TypistTest {
    private class Clock {
        var time = 0.0
        private var waiting: CompletableDeferred<Unit>? = null
        val idle get() = waiting == null
        suspend fun wait() { CompletableDeferred<Unit>().also { waiting = it }.await() }
        fun tick(seconds: Double) { time += seconds; val due = waiting; waiting = null; due?.complete(Unit) }
    }

    private val clock = Clock()
    private val seen = mutableListOf<String>()
    private fun typist(instant: Boolean = false) =
        Typist(CoroutineScope(Dispatchers.Unconfined), instant, now = { clock.time }, wait = clock::wait) { seen += it }

    @Test fun wordsAreLetOutALittleAtATimeAndTheEndWaitsForTheLast() = runBlocking {
        val typist = typist()
        typist.write("Good morning to you")
        assertEquals("G", seen.last())
        clock.tick(0.11)
        assertTrue(seen.last(), seen.last().length in 5..9)
        val ended = async(Dispatchers.Unconfined) { typist.finish() }
        assertFalse(ended.isCompleted)
        repeat(10) { clock.tick(0.11) }
        ended.await()
        assertEquals("Good morning to you", seen.last())
        assertTrue(clock.idle)
    }

    @Test fun aPauseInTheAnswerStopsTheClockAndTheNextWordsStartItAgain() {
        val typist = typist()
        typist.write("Hi")
        clock.tick(0.11)
        assertEquals("Hi", seen.last())
        assertTrue("nothing is typed, so nothing ticks", clock.idle)
        clock.tick(60.0)
        typist.write(" there, welcome to the shop")
        assertTrue("the minute's silence is not owed: ${seen.last()}", seen.last().length < 6)
        assertFalse(clock.idle)
    }

    @Test fun aSingleLetterDoesNotJamIt() {
        val typist = typist()
        typist.write("A")
        assertEquals("A", seen.last())
        typist.write(" b")
        assertEquals("A b", seen.last())
    }

    @Test fun stoppingPutsDownWhatHasArrived() = runBlocking {
        val typist = typist()
        typist.write("Everything that came")
        typist.flush()
        assertEquals("Everything that came", seen.last())
        typist.finish()
        assertTrue(typist.arrived)
    }

    @Test fun withLessMotionTheWordsAreDrawnAsTheyLand() = runBlocking {
        val typist = typist(instant = true)
        typist.write("Try these. [[search: ear")
        assertEquals("Try these.", seen.last())
        typist.write("buds]]")
        typist.finish()
        assertEquals("Try these. [[search: earbuds]]", seen.last())
        assertTrue(clock.idle)
    }
}
