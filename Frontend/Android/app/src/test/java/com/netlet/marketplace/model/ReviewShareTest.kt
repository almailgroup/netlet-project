package com.netlet.marketplace.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** `distributionPercent`'s cases in `Shared/commerce/reviews.test.ts`: whole percentages that add up to a hundred. */
class ReviewShareTest {
    private fun summary(vararg ratings: Int) = ProductReviewsPage.Summary(
        count = ratings.size,
        average = ratings.average(),
        distribution = (1..5).associate { star -> "$star" to ratings.count { it == star } },
    )

    @Test fun twoFivesAndAFourAddUpToAHundred() {
        assertEquals(mapOf(1 to 0, 2 to 0, 3 to 0, 4 to 33, 5 to 67), distributionPercent(summary(5, 5, 4)))
    }

    @Test fun aStarNobodyChoseIsNothingHoweverTheRestRound() {
        val percent = distributionPercent(summary(5, 4, 3))
        assertEquals(100, percent.values.sum())
        assertEquals(0, percent[1])
        assertEquals(0, percent[2])
        assertEquals("a tie goes to the higher star", 34, percent[5])
    }

    @Test fun oneRatingIsAllOfIt() {
        assertEquals(mapOf(1 to 0, 2 to 100, 3 to 0, 4 to 0, 5 to 0), distributionPercent(summary(2)))
    }

    @Test fun noRatingsIsNothing() {
        assertEquals(0, distributionPercent(summary()).values.sum())
    }
}
