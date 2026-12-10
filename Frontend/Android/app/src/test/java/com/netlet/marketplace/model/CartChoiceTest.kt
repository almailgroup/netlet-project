package com.netlet.marketplace.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** `Shared/commerce/cartChoice.test.ts`'s own cases, as the iPhone's `CartChoiceTests` runs them. */
class CartChoiceTest {
    private val bag = listOf(
        CartChoice.Line("1"),
        CartChoice.Line("2", null),
        CartChoice.Line("3", "9"),
        CartChoice.Line("4", "9"),
    )

    @Test
    fun choosesEverythingUntilSomethingIsLeftOut() {
        assertEquals(listOf("1", "2", "3", "4"), CartChoice.chosenIds(bag, emptyList()))
        assertEquals(CartChoice.State.ALL, CartChoice.state(bag, emptyList()))
    }

    @Test
    fun leavesALineOutAndASetWhole() {
        assertEquals(listOf("1", "3", "4"), CartChoice.chosenIds(bag, listOf("2")))
        assertEquals(listOf("3", "4"), CartChoice.skipped(bag, listOf("3")).sorted())
        assertFalse("4" in CartChoice.chosenIds(bag, listOf("3")))
    }

    @Test
    fun togglesALineASetByEitherMemberAndPutsThemBack() {
        val off = CartChoice.choose(bag, emptyList(), listOf("1"), false)
        assertEquals(listOf("1"), off)
        val setOff = CartChoice.choose(bag, off, listOf("4"), false)
        assertEquals(listOf("1", "3", "4"), setOff)
        assertEquals(listOf("1"), CartChoice.choose(bag, setOff, listOf("3"), true))
        assertEquals(emptyList<String>(), CartChoice.choose(bag, setOff, listOf("1", "2", "3", "4"), true))
    }

    @Test
    fun saysAllNoneOrSome() {
        assertEquals(CartChoice.State.SOME, CartChoice.state(bag, listOf("1"), listOf("1", "2")))
        assertEquals(CartChoice.State.NONE, CartChoice.state(bag, listOf("1", "2"), listOf("1", "2")))
        assertEquals(CartChoice.State.SOME, CartChoice.state(bag, listOf("1")))
        assertEquals(CartChoice.State.NONE, CartChoice.state(bag, listOf("1", "2", "3")))
        assertEquals(CartChoice.State.NONE, CartChoice.state(emptyList(), emptyList()))
    }

    @Test
    fun choosesOneLineAloneForBuyNow() {
        assertEquals(listOf("1", "3", "4"), CartChoice.only(bag, listOf("2")))
        assertEquals(listOf("1", "2", "3", "4"), CartChoice.only(bag, emptyList()))
        // A set member asked for alone brings its set with it.
        assertEquals(listOf("1", "2"), CartChoice.only(bag, listOf("3")))
    }

    @Test
    fun forgetsIdsTheBagNoLongerHasAndKeepsASetWhole() {
        assertEquals(listOf("1"), CartChoice.prune(bag, listOf("1", "77")))
        assertEquals(listOf("3", "4"), CartChoice.prune(bag, listOf("4")))
        assertEquals(emptyList<String>(), CartChoice.prune(emptyList(), listOf("1")))
    }

    private val merged = listOf(CartChoice.MergedLine("1", "10"), CartChoice.MergedLine("2", "2"))
    private val all = listOf("2", "10", "11")

    @Test
    fun aGuestsBagJoiningTheAccountsKeepsTheChoice() {
        assertEquals(emptyList<String>(), CartChoice.afterMerge(merged, all, emptyList(), false))
        assertEquals(listOf("11"), CartChoice.afterMerge(merged, all, emptyList(), true))
        assertEquals(listOf("2", "11"), CartChoice.afterMerge(merged, all, listOf("2"), false))
        assertEquals(listOf("2", "11"), CartChoice.afterMerge(merged, all, listOf("2"), true))
        assertEquals(listOf("10", "11"), CartChoice.afterMerge(merged, all, listOf("1"), false))
        assertEquals(emptyList<String>(), CartChoice.afterMerge(listOf(CartChoice.MergedLine("5", "5")), listOf("5"), emptyList(), true))
    }
}
