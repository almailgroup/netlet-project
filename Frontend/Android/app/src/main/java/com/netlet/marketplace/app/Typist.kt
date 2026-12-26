package com.netlet.marketplace.app

import com.netlet.marketplace.model.Typewriter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The clock that types an answer out (`lib/typist.ts`, the iPhone's `Typist`):
 * given words as they arrive, it shows as much of them as has been typed. All
 * of it is called on the main thread; only the wait between letters is off it.
 */
class Typist(
    private val scope: CoroutineScope,
    /** The words as they land: for somebody who turned animations off, or is being read to. */
    private val instant: Boolean,
    private val now: () -> Double = { System.nanoTime() / 1e9 },
    private val wait: suspend () -> Unit = { withContext(Dispatchers.Default) { delay(TICK_MS) } },
    private val show: (String) -> Unit,
) {
    private var text = ""
    private var shown = 0
    private var owed = 0.0
    private var last = 0.0
    private var clock: Job? = null
    private var settled: CompletableDeferred<Unit>? = null

    /** The whole answer is here, only not all typed out yet. */
    var arrived = false
        private set

    /** More words have arrived. */
    fun write(more: String) {
        if (more.isEmpty()) return
        text += more
        start()
    }

    /** Everything has arrived; returns once it is all on the page. */
    suspend fun finish() {
        arrived = true
        val done = CompletableDeferred<Unit>()
        settled = done
        start()
        done.await()
    }

    /** Puts down whatever has arrived at once: Stop, or an answer that broke off. */
    fun flush() {
        arrived = true
        put(text.length)
        rest()
    }

    private fun start() {
        if (instant) {
            put(Typewriter.on(text, shown, text.length, !arrived))
            if (arrived) put(text.length)
            rest()
            return
        }
        if (shown >= text.length) return rest()
        if (clock != null) return
        last = now()
        owed = maxOf(owed, 1.0)
        // Kept before it runs: started on the main thread it may be done at once.
        val ticking = scope.launch(start = CoroutineStart.LAZY) { while (step()) wait() }
        clock = ticking
        ticking.start()
    }

    /** Puts down what is due, and says whether there is more to come. */
    private fun step(): Boolean {
        val time = now()
        owed += (time - last) * Typewriter.rate(text.length - shown)
        last = time
        val due = owed.toInt()
        owed -= due
        put(Typewriter.on(text, shown, due, !arrived))
        // Nothing more to type until more arrives: the clock stops with it.
        if (shown >= text.length || Typewriter.on(text, shown, 1, !arrived) == shown) {
            rest()
            return false
        }
        return true
    }

    private fun put(to: Int) {
        if (to <= shown) return
        shown = to
        show(text.substring(0, to))
    }

    private fun rest() {
        val stopped = clock
        clock = null
        stopped?.cancel()
        owed = 0.0
        if (!arrived) return
        settled?.complete(Unit)
        settled = null
    }

    companion object {
        /** How often letters are put down. */
        const val TICK_MS = 32L
    }
}
