package com.netlet.marketplace.model

import com.netlet.marketplace.core.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The product editor's rules, on the shared functions' own cases
 * (`productDraft.test.ts`, `stockMoves.test.ts`, `units.test.ts`,
 * `membership.test.ts`, `variantOptions.test.ts`), so the Android editor
 * refuses exactly what the server would.
 */
class ListingChecksTest {
    private val rules = EditorRules(
        sellUnits = listOf("each", "g", "kg", "ml", "l"),
        basePerUnit = mapOf("each" to 1, "g" to 1, "kg" to 1000, "ml" to 1, "l" to 1000),
        dimensionOf = mapOf("each" to "count", "g" to "mass", "kg" to "mass", "ml" to "volume", "l" to "volume"),
        canonical = mapOf("count" to "each", "mass" to "kg", "volume" to "l"),
    )

    @Test fun aGallerysProblemsAreSaidRowByRow() {
        val rows = listOf(
            EditableProduct.Image("https://example.test/a.jpg"),
            EditableProduct.Image("ftp://example.test/b.jpg"),
            EditableProduct.Image("  "),
            EditableProduct.Image("/media/abcdefghijklmnop.webp", kind = "video", posterUrl = "javascript:alert(1)"),
        )
        val found = ListingChecks.galleryProblems(rows, maxPhotos = 12)
        assertEquals(listOf(null, "admin.newPhotoUrl", null, null), found.url)
        assertEquals(listOf(null, null, null, "admin.newPhotoUrl"), found.poster)
        assertFalse(found.tooMany)
        val many = (0..12).map { EditableProduct.Image("https://example.test/$it.jpg") }
        assertTrue(ListingChecks.galleryProblems(many, 12).tooMany)
        // A blank row is left out by the save, so it does not count.
        assertFalse(ListingChecks.galleryProblems(many.take(12) + EditableProduct.Image(""), 12).tooMany)
    }

    @Test fun aTagTooLongOrTooManyTagsIsSaid() {
        assertEquals(listOf("lamp", "brass"), ListingChecks.tags(" lamp, ,brass ,"))
        assertNull(ListingChecks.tagsProblem("lamp, brass"))
        assertNull(ListingChecks.tagsProblem("x".repeat(ListingChecks.MAX_TAG)))
        assertEquals("admin.tagTooLong", ListingChecks.tagsProblem("x".repeat(ListingChecks.MAX_TAG + 1))?.first)
        assertNull(ListingChecks.tagsProblem((0 until ListingChecks.MAX_TAGS).joinToString(",") { "t$it" }))
        assertEquals("admin.tooManyTags", ListingChecks.tagsProblem((0..ListingChecks.MAX_TAGS).joinToString(",") { "t$it" })?.first)
    }

    /** `draftProblems` (productDraft.ts), on its own cases. */
    @Test fun theNewProductFormSaysWhatCreateWouldRefuse() {
        val base = ProductDraft(title = "Walnut tray", titleAr = "صينية جوز", price = "9.750")
        fun found(draft: ProductDraft, department: String? = null) = ListingChecks.draftProblems(draft, department)
        assertEquals(emptyMap<String, String>(), found(base))
        assertEquals(mapOf("title" to "admin.newTitleRequired", "price" to "admin.newPriceRequired"), found(base.copy(title = "  ", price = "")))
        assertEquals("admin.newTitleArRequired", found(base.copy(titleAr = " "))["titleAr"])
        assertEquals("admin.newWarrantyRequired", found(base, "electronics")["warranty"])
        assertNull(found(base.copy(warranty = "No warranty"), "electronics")["warranty"])
        assertNull(found(base, "home-and-kitchen")["warranty"])
        assertEquals("admin.newPriceShape", found(base.copy(price = "9.7505"))["price"])
        assertEquals("admin.newPriceShape", found(base.copy(price = "-1"))["price"])
        assertEquals("admin.newPriceShape", found(base.copy(price = "1,5"))["price"])
        assertEquals("admin.newPricePositive", found(base.copy(price = "0.000"))["price"])
        assertEquals("admin.newWasHigher", found(base.copy(compareAtPrice = "9.750"))["compareAtPrice"])
        assertEquals("admin.newWasHigher", found(base.copy(compareAtPrice = "5"))["compareAtPrice"])
        assertNull(found(base.copy(compareAtPrice = "12.000"))["compareAtPrice"])
        assertNull(found(base.copy(compareAtPrice = ""))["compareAtPrice"])
        assertEquals("admin.newStockShape", found(base.copy(stock = "2.5"))["stock"])
        assertEquals("admin.newStockShape", found(base.copy(stock = "1000001"))["stock"])
        assertNull(found(base.copy(stock = "12"))["stock"])
        assertEquals("the form's order", listOf("title", "titleAr", "price"), found(ProductDraft()).keys.toList())
    }

    @Test fun aVariantsProblemsAreTheServersRefusals() {
        fun found(title: String = "Black", sku: String = "LMP-1", price: String = "12.500", compareAt: String = "", preorder: String = "0", held: Boolean = false) =
            ListingChecks.variantProblems(title, sku, price, compareAt, preorder, held)
        assertEquals(emptyMap<String, String>(), found())
        assertEquals("admin.variantNeedName", found(title = "  ")["title"])
        assertEquals("admin.newTooLong", found(sku = "x".repeat(121))["sku"])
        assertEquals("admin.newPriceRequired", found(price = "")["price"])
        assertEquals("admin.newPriceShape", found(price = "12,5")["price"])
        // Zero is a draft's price and is allowed; publishing refuses it.
        assertNull(found(price = "0.000")["price"])
        assertEquals("admin.newPriceShape", found(compareAt = "abc")["compareAtPrice"])
        assertEquals("admin.newStockShape", found(preorder = "1.5")["preorderStock"])
        assertEquals("admin.newStockShape", found(preorder = "")["preorderStock"])
        assertEquals("fulfilment.noPreorder", found(preorder = "3", held = true)["preorderStock"])
    }

    @Test fun stockMovesTheWayItsReasonSays() {
        assertNull(ListingChecks.stockMoveProblem(12, "received"))
        assertNull(ListingChecks.stockMoveProblem(1, "returned"))
        assertNull(ListingChecks.stockMoveProblem(-2, "sold"))
        assertNull(ListingChecks.stockMoveProblem(-1, "damaged"))
        assertEquals("stock.wrongDirection", ListingChecks.stockMoveProblem(-1, "received"))
        assertEquals("stock.wrongDirection", ListingChecks.stockMoveProblem(5, "damaged"))
        assertEquals("stock.wrongDirection", ListingChecks.stockMoveProblem(3, "sold"))
        assertNull(ListingChecks.stockMoveProblem(-4, "correction"))
        assertNull(ListingChecks.stockMoveProblem(4, "correction"))
        assertEquals("stock.zeroChange", ListingChecks.stockMoveProblem(0, "correction"))
    }

    @Test fun aPricePerKiloOrLitreIsWorkedInFils() {
        fun per(price: String, unit: String, step: Double) = ListingChecks.unitPrice(rules, Money.parse(price)!!, unit, step)?.let { it.first.amount to it.second }
        assertNull("a counted product's price is just the price", per("24.375", "each", 1.0))
        assertEquals("2.400" to "kg", per("1.200", "g", 500.0))
        assertEquals("4.000" to "l", per("3.000", "ml", 750.0))
        assertEquals("2.400" to "kg", per("0.600", "g", 250.0))
        assertEquals("24.375" to "kg", per("24.375", "kg", 1.0))
        assertEquals("3.333" to "kg", per("1.000", "g", 300.0))
        assertEquals("1.667" to "kg", per("1.000", "g", 600.0))
        assertEquals("1.500" to "kg", per("3.000", "kg", 2.0))
        assertFalse(ListingChecks.isValidMeasure(rules, "g", 0.0))
        assertFalse(ListingChecks.isValidMeasure(rules, "g", -250.0))
        assertFalse(ListingChecks.isValidMeasure(rules, "g", 0.5))
        assertTrue("250 g, whole", ListingChecks.isValidMeasure(rules, "kg", 0.25))
        assertFalse("a tenth of a gram", ListingChecks.isValidMeasure(rules, "kg", 0.0001))
        assertEquals("1.5", ListingChecks.stepText(1.5))
        assertEquals("500", ListingChecks.stepText(500.0))
    }

    @Test fun aMemberPriceIsBelowTheShelfAndAboveNothing() {
        val list = Money.parse("20.000")
        assertEquals("membership.priceNotBelow", ListingChecks.memberPriceProblem(list, "20.000"))
        assertEquals("membership.priceZero", ListingChecks.memberPriceProblem(list, "0.000"))
        assertNull(ListingChecks.memberPriceProblem(list, "18.500"))
        assertNull(ListingChecks.memberPriceProblem(list, ""))
    }

    @Test fun optionsAreHalfFilledDuplicatedOrDistinguishing() {
        assertEquals("admin.optionHalf", ListingChecks.optionProblem(listOf(OptionPair("Colour", ""))))
        assertEquals("admin.optionHalf", ListingChecks.optionProblem(listOf(OptionPair("", "Black"))))
        assertEquals("admin.optionDuplicate", ListingChecks.optionProblem(listOf(OptionPair("Colour", "Black"), OptionPair("colour", "Red"))))
        assertEquals("admin.optionTooLong", ListingChecks.optionProblem(listOf(OptionPair("C".repeat(61), "x"))))
        assertNull(ListingChecks.optionProblem(listOf(OptionPair("", ""), OptionPair("Colour", "Black"))))
        val phones = listOf(
            mapOf("Colour" to "Black", "Storage" to "128 GB"),
            mapOf("Colour" to "Black", "Storage" to "256 GB"),
            mapOf("Colour" to "Blue", "Storage" to "128 GB"),
        )
        assertEquals(listOf("Colour", "Storage"), ListingChecks.varyingOptionNames(phones))
        assertTrue(ListingChecks.optionsDistinguish(phones))
        // A shared fact is not a choice.
        assertEquals(listOf("Colour"), ListingChecks.varyingOptionNames(listOf(mapOf("Material" to "Steel", "Colour" to "Black"), mapOf("Material" to "Steel", "Colour" to "Red"))))
        assertFalse(ListingChecks.optionsDistinguish(listOf(mapOf("Colour" to "Black"), mapOf("Colour" to "Red"), emptyMap())))
        assertFalse(ListingChecks.optionsDistinguish(listOf(mapOf("Colour" to "Black"), mapOf("Colour" to "Black"), mapOf("Colour" to "Red"))))
        assertFalse(ListingChecks.optionsDistinguish(listOf(mapOf("Colour" to "Black"))))
        assertFalse(ListingChecks.optionsDistinguish(listOf(emptyMap(), emptyMap())))
        assertEquals("Arabic-Indic digits are read as digits", "12.5", ListingChecks.fold("١٢٫٥"))
    }
}
