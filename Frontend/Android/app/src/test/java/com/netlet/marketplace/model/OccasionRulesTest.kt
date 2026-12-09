package com.netlet.marketplace.model

import com.netlet.marketplace.model.OccasionRules.Field
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The occasions desk's rules, `Shared/commerce/occasionDesk.test.ts`'s own cases. */
class OccasionRulesTest {
    private val calendar = listOf(
        CalendarOccasion("winter", "occasion.winter", listOf("winter", "الشتاء")),
        CalendarOccasion("ramadan", "occasion.ramadan", listOf("ramadan", "رمضان", "رمضان كريم")),
    )

    private val content = OccasionDraft(slug = "white-friday", title = "White Friday", titleAr = "الجمعة البيضاء", startsOn = "2026-11-20", endsOn = "2026-11-30")

    private fun problems(draft: OccasionDraft) = OccasionRules.problems(draft, calendar)

    @Test fun anAddressIsLowerCaseLettersDigitsAndSingleHyphens() {
        for (good in listOf("white-friday", "eid2027", "a", "back-to-school")) assertTrue(good, OccasionRules.isSlug(good))
        for (bad in listOf("", "White-Friday", "white friday", "-white", "white-", "white--friday", "عيد", "a".repeat(41))) assertFalse(bad, OccasionRules.isSlug(bad))
    }

    @Test fun anAddressIsMadeFromTheEnglishName() {
        assertEquals("white-friday-2026", OccasionRules.slug("White Friday 2026!"))
        assertEquals("mother-s-day", OccasionRules.slug("  Mother's   Day "))
        assertEquals("occasion", OccasionRules.slug("الجمعة البيضاء"))
        assertTrue(OccasionRules.isSlug(OccasionRules.slug("A very long name for an occasion that goes on and on and on")))
    }

    @Test fun anOccasionWrittenWholeHasNothingWrong() {
        assertEquals(emptyMap<Field, String>(), problems(content))
        assertNull(OccasionRules.first(emptyMap()))
    }

    @Test fun eachProblemNamesItsBoxAndTheFirstIsTheFormsFirst() {
        val found = problems(content.copy(title = " ", titleAr = "", slug = "White Friday", imageUrl = "https://example.com/a.jpg", startsOn = "2026-11-30", endsOn = "2026-11-20"))
        assertEquals(
            mapOf(
                Field.TITLE to "occasions.needTitle",
                Field.TITLE_AR to "occasions.needTitleAr",
                Field.SLUG to "occasions.badSlug",
                Field.IMAGE_URL to "occasions.badPicture",
                Field.ENDS_ON to "occasions.endsBeforeStart",
            ),
            found,
        )
        assertEquals(Field.TITLE to "occasions.needTitle", OccasionRules.first(found))
    }

    @Test fun aNameIsHeldToTheColumnAndTheContactRule() {
        assertEquals("occasions.titleTooLong", problems(content.copy(title = "x".repeat(81)))[Field.TITLE])
        assertEquals("occasions.contactDetails", problems(content.copy(titleAr = "اتصل 99887766"))[Field.TITLE_AR])
    }

    @Test fun oneOfNetLetsOwnNeedsBothDaysAndACalendarOccasionMayKeepTheCalendars() {
        assertEquals(mapOf(Field.STARTS_ON to "occasions.needDates"), problems(content.copy(startsOn = null, endsOn = null)))
        assertEquals(emptyMap<Field, String>(), problems(content.copy(slug = "winter", startsOn = null, endsOn = null)))
        assertEquals(mapOf(Field.ENDS_ON to "occasions.needBothDates"), problems(content.copy(endsOn = null)))
        assertEquals(mapOf(Field.STARTS_ON to "occasions.needBothDates"), problems(content.copy(startsOn = "")))
    }

    @Test fun aDayThatIsNotOneAndARunLongerThanAYearAreRefused() {
        assertEquals("occasions.badDate", problems(content.copy(startsOn = "2026-02-30"))[Field.STARTS_ON])
        assertEquals("occasions.badDate", problems(content.copy(endsOn = "soon"))[Field.ENDS_ON])
        assertEquals(emptyMap<Field, String>(), problems(content.copy(startsOn = "2026-01-01", endsOn = "2027-01-01")))
        assertEquals("occasions.tooLong", problems(content.copy(startsOn = "2026-01-01", endsOn = "2027-01-02"))[Field.ENDS_ON])
        assertEquals(emptyMap<Field, String>(), problems(content.copy(startsOn = "2026-11-20", endsOn = "2026-11-20")))
    }

    @Test fun onlyOneOfNetLetsOwnUploadsIsAPicture() {
        assertEquals(emptyMap<Field, String>(), problems(content.copy(imageUrl = "/media/abcdefghijklmnop.webp")))
        assertEquals("occasions.badPicture", problems(content.copy(imageUrl = "/media/short.webp"))[Field.IMAGE_URL])
    }

    @Test fun aStatusHasItsNameAndTone() {
        assertEquals("occasions.status.published" to "good", OccasionRules.statusKey("published") to OccasionRules.statusTone("published"))
        assertEquals("occasions.status.hidden" to "warning", OccasionRules.statusKey("hidden") to OccasionRules.statusTone("hidden"))
        assertEquals("occasions.status.draft" to "neutral", OccasionRules.statusKey("draft") to OccasionRules.statusTone("draft"))
    }

    @Test fun aTagIsFoldedAsTheShopComparesIt() {
        assertEquals("backtoschool", OccasionRules.fold("Back to School"))
        assertEquals(OccasionRules.fold("العودة الى المدارس"), OccasionRules.fold("العودة إلى المدارس"))
        assertEquals(OccasionRules.fold("رمضان"), OccasionRules.fold("رَمَضان"))
    }

    @Test fun theTagWordsAreEachSaidOnceHoweverTheyAreSpelled() {
        val words = OccasionRules.tagWords(OccasionDraft(slug = "winter", title = "Winter", titleAr = "الشتاء"), calendar)
        assertEquals(listOf("Winter", "الشتاء"), words)
        assertEquals(listOf("White Friday", "الجمعة البيضاء"), OccasionRules.tagWords(content, calendar))
    }
}
