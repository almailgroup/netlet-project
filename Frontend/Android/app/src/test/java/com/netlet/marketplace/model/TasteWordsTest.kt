package com.netlet.marketplace.model

import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.core.Reference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * "Picked for you" says what it learnt from in the page's language: a
 * department or an occasion by its own name, a seller's own tag as typed —
 * the cases of `Shared/commerce/tasteWords.test.ts`, on the app's own
 * departments and occasions.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TasteWordsTest {
    private val reference = Reference.read(ApplicationProvider.getApplicationContext<android.content.Context>().assets)
    private fun key(term: String) = TasteWords.key(term, reference.departments, reference.occasions)

    @Test
    fun aDepartmentIsNamedByItsOwnNameWhateverItsCase() {
        assertEquals("category.homeKitchen", key("home & kitchen"))
        assertEquals("category.electronics", key("Electronics"))
    }

    @Test
    fun anOccasionATagMeansIsNamedByItsOwnName() {
        assertEquals("occasion.backToSchool", key("back to school"))
        assertEquals("occasion.backToSchool", key("العودة إلى المدارس"))
    }

    @Test
    fun aWordTwoOccasionsShareAndASellersOwnTagStayAsTyped() {
        assertNull(key("eid"))
        assertNull(key("handmade"))
        assertNull(key("أكمي للمنزل"))
    }

    /** Each card's own reason: "Tools & Home Improvement" stood in English on the Arabic page. */
    @Test
    fun aCardsReasonIsNamedTheSameWayAndAStoresNameIsLeftAlone() {
        fun reason(key: String, value: String?) = TasteWords.reasonKey(Recommendations.Reason(key, value), reference.departments, reference.occasions)
        assertEquals("category.tools", reason("taste.becauseType", "Tools & Home Improvement"))
        assertNull(reason("taste.becauseVendor", "Baby"))
        assertNull(reason("taste.becausePrice", null))
    }
}
