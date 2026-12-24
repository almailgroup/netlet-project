package com.netlet.marketplace.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** A long list read again from its first page keeps the older pages already under it. */
class FirstPageTest {
    private fun merged(held: List<Int>, first: List<Int>) = withFirstPage(held, first) { it }

    @Test fun theOlderPagesStay() {
        assertEquals(listOf(9, 8, 7, 6, 5, 4), merged(listOf(9, 8, 7, 6, 5, 4), listOf(9, 8, 7)))
    }

    @Test fun aNewRowJoinsTheTopAndNoneIsDrawnTwice() {
        assertEquals(listOf(10, 9, 8, 7, 6, 5), merged(listOf(9, 8, 7, 6, 5), listOf(10, 9, 8)))
    }

    @Test fun aRowThatLeftTheListGoes() {
        // 8 was taken off the list: the first page closes up over it.
        assertEquals(listOf(9, 7, 6, 5), merged(listOf(9, 8, 7, 6, 5), listOf(9, 7, 6)))
    }

    @Test fun whenTheTwoNoLongerMeetTheListStartsAgain() {
        assertEquals(listOf(20, 19, 18), merged(listOf(9, 8, 7, 6), listOf(20, 19, 18)))
        assertEquals(emptyList<Int>(), merged(listOf(9, 8), emptyList()))
        assertEquals(listOf(3, 2), merged(emptyList(), listOf(3, 2)))
    }
}
