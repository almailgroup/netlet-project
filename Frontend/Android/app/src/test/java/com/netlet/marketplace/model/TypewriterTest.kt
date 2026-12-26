package com.netlet.marketplace.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** `Shared/ai/typewriter.test.ts`, case for case. */
class TypewriterTest {
    private fun typed(text: String, shown: Int, letters: Int, arriving: Boolean = true) = text.substring(0, Typewriter.on(text, shown, letters, arriving))

    @Test fun typesTheLettersItIsOwedAndNoMore() {
        assertEquals("", typed("Hello there", 0, 0))
        assertEquals("Hel", typed("Hello there", 0, 3))
        assertEquals("Hello", typed("Hello there", 3, 2))
        assertEquals("Hello", typed("Hello", 0, 50))
    }

    @Test fun aSpaceOrALineBreakComesWithTheLetterAfterIt() {
        assertEquals("Hello t", typed("Hello there", 5, 1))
        assertEquals("One.\n\nT", typed("One.\n\nTwo.", 4, 1))
        assertEquals("One.", typed("One.\n\n", 4, 5))
        assertEquals("One.\n\n", typed("One.\n\n", 4, 5, arriving = false))
    }

    @Test fun aWholeMarkerIsSteppedOverAndOneArrivingWaitedFor() {
        val whole = "Try these. [[search: wireless earbuds]] They last."
        assertEquals("Try these. [[search: wireless earbuds]]", typed(whole, 10, 0))
        assertEquals("Try these. [[search: wireless earbuds]] T", typed(whole, 10, 1))
        assertEquals("Try these.", typed("Try these. [[search: wire", 10, 20))
        assertEquals("Try these.", typed("Try these. [", 10, 20))
        assertEquals("Try these. [[search: wire", typed("Try these. [[search: wire", 10, 99, arriving = false))
    }

    @Test fun aListsDashIsNeverShownAlone() {
        assertEquals("Look for:", typed("Look for:\n- battery", 9, 0))
        assertEquals("Look for:\n- b", typed("Look for:\n- battery", 9, 1))
        assertEquals("Look for:", typed("Look for:\n-", 9, 5))
        assertEquals("Look for:", typed("Look for:\n- ", 9, 5))
        assertEquals("- b", typed("- battery", 0, 1))
        assertEquals("a well-m", typed("a well-made one", 6, 2))
    }

    @Test fun aLetterIsKeptWhole() {
        assertEquals("كُ", typed("كُتُب", 0, 1))
        assertEquals("👍🏽", typed("👍🏽 yes", 0, 1))
        assertEquals("👨‍👩‍👧", typed("👨‍👩‍👧 family", 0, 1))
        assertEquals("🇰🇼", typed("🇰🇼 Kuwait", 0, 1))
        assertEquals("e\u0301", typed("e\u0301t", 0, 1))
    }

    @Test fun itHurriesWhenALotIsWaiting() {
        assertEquals(Typewriter.RATE, Typewriter.rate(0), 0.001)
        assertEquals(Typewriter.RATE, Typewriter.rate(40), 0.001)
        assertEquals(300.0, Typewriter.rate(720), 0.001)
    }

    @Test fun itReachesTheEndOfAnyAnswer() {
        val answer = "Look for:\n- battery life\n- a case\n\n[[search: earbuds]]\n[[ask: Are they waterproof?]]"
        var shown = 0
        var steps = 0
        while (shown < answer.length && steps < 500) { shown = Typewriter.on(answer, shown, 1, arriving = false); steps += 1 }
        assertEquals(answer.length, shown)
    }
}
