package com.netlet.marketplace.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** Which words a guide shows, and how the shop groups its guides (the iPhone's `pickGuideText` and `GuidesView`). */
class ShopGuidesTest {
    @Test fun aGuideSaysThePagesLanguageAndFallsBackWhenThatIsBlank() {
        assertEquals("كيف تُرجع منتجاً", GuideText.pick(true, "How to return an item", "كيف تُرجع منتجاً"))
        assertEquals("How to return an item", GuideText.pick(false, "How to return an item", "كيف تُرجع منتجاً"))
        assertEquals("How to return an item", GuideText.pick(true, "How to return an item", "  "))
        assertEquals("كيف تُرجع منتجاً", GuideText.pick(false, "", "كيف تُرجع منتجاً"))
    }

    @Test fun shoppingComesFirstAndAGroupWithNoGuideIsLeftOut() {
        val seller = ShopGuideCard(slug = "add-a-product", audience = "seller")
        val shopper = ShopGuideCard(slug = "return-an-item", audience = "shopper")
        assertEquals(listOf("guides.shoppingTitle", "guides.sellingTitle"), GuideText.groups(listOf(seller, shopper)).map { it.first })
        assertEquals(listOf("guides.sellingTitle"), GuideText.groups(listOf(seller)).map { it.first })
        assertEquals(emptyList<String>(), GuideText.groups(emptyList()).map { it.first })
    }

    @Test fun aStepsWordsAreTheParagraphsItsWriterTyped() {
        assertEquals(listOf("Open the order.", "Say why."), GuideText.paragraphs("Open the order.\n\n  Say why.  \n"))
        assertEquals(emptyList<String>(), GuideText.paragraphs(" \n "))
    }
}
