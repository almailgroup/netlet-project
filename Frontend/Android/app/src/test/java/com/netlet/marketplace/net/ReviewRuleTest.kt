package com.netlet.marketplace.net

import com.netlet.marketplace.core.AccountRules
import com.netlet.marketplace.ui.account.reviewToastKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What stops a review going, under which box, in the order the form says it; and what the toast says after. */
class ReviewRuleTest {
    private val rules = AccountRules()

    @Test fun noStarsIsSaidFirst() {
        assertEquals(ReviewApi.Problem("rating", "review.ratingRequired"), ReviewApi.problem(0, "", "call me on 99887766", rules))
    }

    @Test fun aLongBoxIsSaidUnderItWithItsMaximum() {
        assertEquals(ReviewApi.Problem("title", "ios.tooLong", 120), ReviewApi.problem(4, "a".repeat(121), "", rules))
        assertEquals(ReviewApi.Problem("body", "ios.tooLong", 2000), ReviewApi.problem(4, "", "a".repeat(2001), rules))
        assertNull("spaces round the words are not counted", ReviewApi.problem(4, " " + "a".repeat(120) + " ", "", rules))
    }

    @Test fun contactDetailsAreRefusedInEitherBox() {
        assertEquals("review.offPlatform", ReviewApi.problem(5, "", "add me on whatsapp", rules)?.key)
        assertEquals("review.offPlatform", ReviewApi.problem(5, "noura@gmail.com", "", rules)?.key)
    }

    @Test fun anOrdinaryReviewGoes() {
        assertNull(ReviewApi.problem(5, "Lovely", "Arrived well packed, 5 stars from me.", rules))
        assertNull("words are optional", ReviewApi.problem(3, "", "", rules))
    }

    @Test fun theToastSaysWhereTheReviewStands() {
        assertEquals("review.saved", reviewToastKey("published", editing = false))
        assertEquals("review.updated", reviewToastKey("published", editing = true))
        assertEquals("review.savedWaiting", reviewToastKey("waiting", editing = false))
        assertEquals("review.savedWaiting", reviewToastKey("waiting", editing = true))
    }
}
