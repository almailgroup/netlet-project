package com.netlet.marketplace.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The gift lookup and who a gift is from, on `Shared/commerce/wishlist.test.ts`'s own cases. */
class GiftListsTest {
    @Test fun putsEverySpellingOfOneNumberUnderOneKey() {
        for (spelling in listOf("50123456", "5012 3456", "5012-3456", "+965 5012 3456", "+96550123456", "0096550123456", "965 5012 3456", "(+965) 5012-3456")) {
            assertEquals(spelling, "+96550123456", GiftLookup.normalisePhone(spelling))
        }
    }

    @Test fun readsArabicIndicDigitsAsTheSameNumber() {
        assertEquals("+96550123456", GiftLookup.normalisePhone("٥٠١٢٣٤٥٦"))
        assertEquals("+96550123456", GiftLookup.normalisePhone("+٩٦٥ ٥٠١٢ ٣٤٥٦"))
        assertEquals("+96550123456", GiftLookup.normalisePhone("۵۰۱۲۳۴۵۶"))
    }

    @Test fun refusesWhatIsNotAKuwaitNumber() {
        for (junk in listOf("", "5012345", "501234567", "not a number", "+44 20 7946 0958", "--------", "+965")) assertNull(junk, GiftLookup.normalisePhone(junk))
        assertNull(GiftLookup.normalisePhone(null))
    }

    @Test fun readsAKuwaitiNumberFirstInAnyDigits() {
        assertEquals(GiftLookup.Phone("5012 3456"), GiftLookup.read("5012 3456"))
        assertEquals(GiftLookup.Phone("+965 5012 3456"), GiftLookup.read("+965 5012 3456"))
        assertEquals(GiftLookup.Phone("٥٠١٢٣٤٥٦"), GiftLookup.read("٥٠١٢٣٤٥٦"))
    }

    @Test fun readsAnythingElseWithALetterAsANameItsSpacesTidied() {
        assertEquals(GiftLookup.Name("Noura Al-Sabah"), GiftLookup.read("  Noura   Al-Sabah "))
        assertEquals(GiftLookup.Name("نورة"), GiftLookup.read("نورة"))
        assertEquals(GiftLookup.Name("Noura2024"), GiftLookup.read("Noura2024"))
    }

    @Test fun refusesASingleLetterAShortNumberAndNothing() {
        for (typed in listOf("N", "1234", "--", "", "a".repeat(GiftLookup.NAME_MAX + 1))) assertNull(typed, GiftLookup.read(typed))
        assertNull(GiftLookup.read(null))
    }

    @Test fun keepsAGiversNameAsTypedItsSpacesTidied() {
        assertEquals("Aunt Mona", GiverName.clean("  Aunt   Mona "))
        assertNull(GiverName.problem("Aunt Mona"))
        assertNull(GiverName.problem("خالتك منى"))
        assertNull(GiverName.problem("The Al-Sabah family"))
    }

    @Test fun needsANameToShowOne() {
        assertEquals("giverNameNeeded", GiverName.problem(""))
        assertEquals("giverNameNeeded", GiverName.problem("   "))
        assertEquals("giverNameNeeded", GiverName.problem(null))
    }

    @Test fun countsWhatAPersonSees() {
        assertNull(GiverName.problem("م".repeat(60)))
        assertEquals("giverNameTooLong", GiverName.problem("م".repeat(61)))
    }

    @Test fun refusesAWayToReachSomebodyOffTheShop() {
        for (name in listOf("Mona 99887766", "mona@example.com", "٩٩٨٨٧٧٦٦", "insta @mona.k")) assertEquals(name, "giverNameContact", GiverName.problem(name))
    }

    @Test fun startsTheBoxAtTheAccountsFirstNameNeverMore() {
        assertEquals("Noura", GiverName.suggested("Noura Al-Sabah"))
        assertEquals("منى", GiverName.suggested("  منى   الكندري "))
        assertEquals("", GiverName.suggested(null))
        assertEquals("", GiverName.suggested(""))
    }
}
