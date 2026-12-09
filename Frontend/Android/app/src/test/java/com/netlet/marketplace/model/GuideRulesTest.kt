package com.netlet.marketplace.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a guide needs before it is published, `Shared/commerce/guides.test.ts`'s own cases. */
class GuideRulesTest {
    private val step = GuideStep(title = "Open your orders", titleAr = "افتح طلباتك", body = "Tap Profile, then Orders and returns.", bodyAr = "اضغط حسابي ثم الطلبات والإرجاع.")
    private val guide = GuideContent(audience = "shopper", title = "How to return an item", titleAr = "كيف تُرجع منتجاً", steps = listOf(step))

    @Test fun aGuideWrittenInBothLanguagesPasses() {
        assertEquals(emptyList<String>(), GuideRules.problems(guide))
    }

    @Test fun aTitleAndStepsInBothLanguagesAreNeeded() {
        assertEquals(listOf("guides.needTitle"), GuideRules.problems(guide.copy(titleAr = " ")))
        assertEquals(listOf("guides.needSteps"), GuideRules.problems(guide.copy(steps = emptyList())))
        assertEquals(listOf("guides.stepIncomplete"), GuideRules.problems(guide.copy(steps = listOf(step.copy(bodyAr = "")))))
    }

    @Test fun aPictureFromSomebodyElsesServerAndContactDetailsAnywhereAreRefused() {
        assertEquals(listOf("guides.badPicture"), GuideRules.problems(guide.copy(steps = listOf(step.copy(imageUrl = "https://example.com/a.png")))))
        assertEquals(emptyList<String>(), GuideRules.problems(guide.copy(steps = listOf(step.copy(imageUrl = "/media/abcdefghijklmnop1234.webp")))))
        assertEquals(listOf("guides.contactDetails"), GuideRules.problems(guide.copy(summary = "Call us on 99887766")))
        assertEquals(listOf("guides.contactDetails"), GuideRules.problems(guide.copy(steps = listOf(step.copy(bodyAr = "راسلنا على noura@example.com")))))
    }

    @Test fun onlyNetLetsOwnUploadsAreAPicture() {
        assertTrue(GuideRules.acceptableImage(null))
        assertTrue(GuideRules.acceptableImage("/media/abcdefghijklmnop.jpg"))
        assertFalse(GuideRules.acceptableImage("/media/short.webp"))
        assertFalse(GuideRules.acceptableImage("/media/abcdefghijklmnop.png"))
    }

    @Test fun aGuideIsNamedInThePagesLanguageThenTheOther() {
        assertEquals("كيف تُرجع منتجاً", GuideRules.title(guide.title, guide.titleAr, arabic = true))
        assertEquals("How to return an item", GuideRules.title(guide.title, "", arabic = true))
        assertNull(GuideRules.title("", "", arabic = false))
    }

    @Test fun aDraftReplacesWhatIsTypedOnlyAfterAsking() {
        assertFalse("a new guide holds nothing to replace", GuideContent().hasWords)
        assertTrue(GuideContent(steps = listOf(GuideStep(imageUrl = "/media/abcdefghijklmnop.jpg"))).hasWords)
    }
}
