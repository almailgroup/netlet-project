package com.netlet.marketplace.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The size guide on `Shared/commerce/sizeGuide.test.ts`'s own cases. */
class SizeGuideTest {
    private fun row(size: String, chest: List<Double>, waist: List<Double>? = null) =
        SizeChart.Row(size, buildMap { put("chest", chest); waist?.let { put("waist", it) } })

    private val shirts = SizeChart(
        axis = "Size",
        measures = listOf("chest", "waist"),
        rows = listOf(
            row("S", listOf(86.0, 91.0), listOf(71.0, 76.0)),
            row("M", listOf(92.0, 97.0), listOf(77.0, 82.0)),
            row("L", listOf(98.0, 103.0), listOf(83.0, 88.0)),
            row("XL", listOf(104.0, 109.0), listOf(89.0, 94.0)),
        ),
    )

    private fun recommend(vararg given: Pair<String, Double>) = SizeAnswer.recommend(shirts, given.toMap())

    @Test fun theSizeHoldingEveryMeasurementFitsWithItsComparison() {
        val answer = recommend("chest" to 95.0, "waist" to 80.0)
        assertTrue(answer is SizeAnswer.Fits)
        assertEquals("M", answer.size)
        assertEquals(listOf(SizeAnswer.Verdict.WITHIN, SizeAnswer.Verdict.WITHIN), (answer as SizeAnswer.Fits).comparisons.map { it.verdict })
    }

    @Test fun oneMeasurementIsEnough() {
        val answer = recommend("chest" to 100.0)
        assertTrue(answer is SizeAnswer.Fits)
        assertEquals("L", answer.size)
    }

    @Test fun betweenSizesTheOneHoldingTheMostWinsLargerOnATie() {
        val answer = recommend("chest" to 100.0, "waist" to 80.0)
        assertTrue(answer is SizeAnswer.Closest)
        assertEquals("L", answer.size)
    }

    @Test fun aGapGoesToTheNearestSize() {
        val gappy = SizeChart("Size", listOf("chest"), listOf(row("M", listOf(92.0, 96.0)), row("L", listOf(100.0, 104.0)), row("XL", listOf(106.0, 110.0))))
        assertEquals("M", SizeAnswer.recommend(gappy, mapOf("chest" to 97.0)).size)
        assertEquals("L", SizeAnswer.recommend(gappy, mapOf("chest" to 99.0)).size)
        assertTrue(SizeAnswer.recommend(gappy, mapOf("chest" to 99.0)) is SizeAnswer.Closest)
    }

    @Test fun offTheChartIsSaidRatherThanRounded() {
        assertEquals(SizeAnswer.BelowChart, recommend("chest" to 70.0, "waist" to 60.0))
        assertEquals(SizeAnswer.AboveChart, recommend("chest" to 130.0, "waist" to 120.0))
    }

    @Test fun nothingToSayWithoutAMeasurementTheChartUses() {
        assertEquals(SizeAnswer.NothingToCompare, recommend())
        assertEquals(SizeAnswer.NothingToCompare, recommend("footLength" to 27.0))
        assertEquals(SizeAnswer.NothingToCompare, recommend("chest" to Double.NaN))
    }

    @Test fun returnsSayNothingOnTooFewOrASplitVote() {
        assertNull(FitFeedback(2, 0).tendency)
        assertNull(FitFeedback(3, 3).tendency)
        assertEquals(FitFeedback.Tendency.RUNS_SMALL, FitFeedback(4, 1).tendency)
        assertEquals(FitFeedback.Tendency.RUNS_LARGE, FitFeedback(0, 3).tendency)
    }

    @Test fun aRunsSmallProductMovesTheTopOfASizeUpAndLeavesTheMiddle() {
        val small = FitFeedback.Tendency.RUNS_SMALL
        val large = FitFeedback.Tendency.RUNS_LARGE
        assertEquals("L", FitFeedback.advise(shirts, recommend("chest" to 96.0), small))
        assertNull(FitFeedback.advise(shirts, recommend("chest" to 93.0), small))
        assertEquals("S", FitFeedback.advise(shirts, recommend("chest" to 93.0), large))
        assertEquals("XL", FitFeedback.advise(shirts, recommend("chest" to 100.0, "waist" to 80.0), small))
    }

    @Test fun nowhereToMovePastEitherEnd() {
        assertNull(FitFeedback.advise(shirts, recommend("chest" to 108.0), FitFeedback.Tendency.RUNS_SMALL))
        assertNull(FitFeedback.advise(shirts, recommend("chest" to 87.0), FitFeedback.Tendency.RUNS_LARGE))
        assertNull(FitFeedback.advise(shirts, recommend("chest" to 96.0), null))
    }

    @Test fun theSizeIsReadOutOfAVariantsTitleWholeAndWithoutCase() {
        assertEquals("M", shirts.sizeNamed("M"))
        assertEquals("XL", shirts.sizeNamed("Navy / xl"))
        assertNull(shirts.sizeNamed("Large"))
        assertNull(shirts.sizeNamed(null))
    }

    @Test fun pastPurchasesSuggestTheSizeKeptWithTheCounts() {
        assertEquals(
            PurchaseSuggestion("M", kept = 2, tooSmall = 0, tooLarge = 0),
            PurchaseSuggestion.from(shirts, listOf(
                PastSizeLine("M", "kept", "2026-05-01"),
                PastSizeLine("White / M", "kept", "2026-07-01"),
                PastSizeLine("L", "kept", "2026-02-01"),
            )),
        )
    }

    @Test fun tooSmallMovesUpAndTooLargeDown() {
        assertEquals(PurchaseSuggestion("M", 0, 1, 0), PurchaseSuggestion.from(shirts, listOf(PastSizeLine("S", "tooSmall", "2026-05-01"))))
        assertEquals(PurchaseSuggestion("L", 0, 0, 1), PurchaseSuggestion.from(shirts, listOf(PastSizeLine("XL", "tooLarge", "2026-05-01"))))
        // Nothing above the largest: no vote, rather than a guess.
        assertNull(PurchaseSuggestion.from(shirts, listOf(PastSizeLine("XL", "tooSmall", "2026-05-01"))))
    }

    @Test fun aTieGoesToTheMostRecentAndSizesTheChartLacksSayNothing() {
        assertEquals("L", PurchaseSuggestion.from(shirts, listOf(PastSizeLine("M", "kept", "2026-01-01"), PastSizeLine("L", "kept", "2026-09-01")))?.size)
        // The server writes `at` as an instant; a day and an instant are read alike.
        assertEquals("L", PurchaseSuggestion.from(shirts, listOf(PastSizeLine("M", "kept", "2026-01-01T09:00:00.000Z"), PastSizeLine("L", "kept", "2026-09-01T09:00:00.000Z")))?.size)
        assertNull(PurchaseSuggestion.from(shirts, listOf(PastSizeLine("42", "kept", "2026-01-01"))))
        assertNull(PurchaseSuggestion.from(shirts, emptyList()))
    }

    @Test fun aMeasurementIsWrittenWholeOrToOnePlace() {
        assertEquals("92", measureNumber(92.0))
        assertEquals("92.5", measureNumber(92.5))
    }

    @Test fun aMeasurementTypedOnAnArabicKeyboardIsReadAsDigits() {
        assertEquals("95.5", com.netlet.marketplace.ui.product.typedMeasure("٩٥٫٥"))
        assertEquals("80", com.netlet.marketplace.ui.product.typedMeasure("80 cm"))
        assertEquals("1.25", com.netlet.marketplace.ui.product.typedMeasure("1.2.5"))
    }
}
