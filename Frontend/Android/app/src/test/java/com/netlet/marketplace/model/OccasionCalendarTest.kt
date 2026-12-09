package com.netlet.marketplace.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.app.Shelves
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.core.Reference
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Which seasons are on and which products are for them, `Shared/commerce/occasions.test.ts`'s own cases. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OccasionCalendarTest {
    private val calendar = Reference.read(ApplicationProvider.getApplicationContext<Context>().assets).occasions
    private fun on(iso: String) = calendar.filter { it.isOn(Instant.parse(iso)) }.map { it.slug }
    private val school get() = calendar.first { it.slug == "back-to-school" }

    @Test fun theCalendarIsRead() {
        assertEquals(10, calendar.size)
        assertTrue(calendar.all { it.window != null })
    }

    @Test fun itReadsTheUmmAlQuraCalendar() {
        assertEquals(9, OccasionCalendar.monthDay(Instant.parse("2026-03-01T09:00:00Z"), hijri = true)?.first)
        assertEquals(10, OccasionCalendar.monthDay(Instant.parse("2026-03-22T09:00:00Z"), hijri = true)?.first)
        assertEquals(12, OccasionCalendar.monthDay(Instant.parse("2026-05-24T09:00:00Z"), hijri = true)?.first)
    }

    @Test fun itIsOnForTheFixedDatesAndWrapsTheYearsEnd() {
        assertEquals(listOf("back-to-school"), on("2026-08-20T09:00:00Z"))
        assertEquals(listOf("summer"), on("2026-07-01T09:00:00Z"))
        assertEquals(listOf("halloween"), on("2026-10-20T09:00:00Z"))
        assertEquals(listOf("winter", "new-year"), on("2026-12-25T09:00:00Z"))
        assertEquals(listOf("winter", "new-year"), on("2026-01-05T09:00:00Z"))
        assertEquals(listOf("winter"), on("2026-01-20T09:00:00Z"))
        assertTrue("mothers-day" in on("2026-03-10T09:00:00Z"))
        assertEquals(emptyList<String>(), on("2026-11-02T09:00:00Z"))
        assertTrue(OccasionCalendar.inWindow(12, 20, listOf(12, 15), listOf(1, 7)))
        assertFalse(OccasionCalendar.inWindow(1, 8, listOf(12, 15), listOf(1, 7)))
    }

    @Test fun itMovesWithTheHijriCalendarForRamadanAndTheEids() {
        assertEquals(listOf("ramadan", "national-day"), on("2026-02-20T09:00:00Z"))
        assertEquals(listOf("ramadan"), on("2026-03-01T09:00:00Z"))
        assertEquals(listOf("eid-al-fitr"), on("2026-03-22T09:00:00Z"))
        assertEquals(listOf("eid-al-adha"), on("2026-05-24T09:00:00Z"))
    }

    @Test fun itCountsTheDayInKuwait() {
        assertEquals(8 to 11, OccasionCalendar.monthDay(Instant.parse("2026-08-10T22:00:00Z"), hijri = false))
        assertEquals(listOf("back-to-school"), on("2026-08-10T22:00:00Z"))
        assertEquals(listOf("summer"), on("2026-08-10T20:00:00Z"))
    }

    @Test fun aProductIsTaggedWithAnyOfItsWordsHoweverTheyAreTyped() {
        for (tag in listOf("Back to School", "back-to-school", "BACK_TO_SCHOOL", "school", "العودة إلى المدارس", "العودة الى المدارس", "مدرسة", "المدرسه")) {
            assertTrue(tag, school.matches(listOf("sale", tag)))
        }
        assertFalse(school.matches(listOf("summer", "sale")))
        assertFalse(school.matches(emptyList()))
    }

    private fun product(id: String, vararg tags: String) = Product(
        id = id, handle = "p$id", title = "Product $id", tags = tags.toList(),
        priceRange = PriceRange(Money(1_000), Money(1_000)),
        variants = listOf(ProductVariant(id = "v$id", title = "Default", price = Money(1_000), availableForSale = true)),
    )

    @Test fun theHomePageDrawsTheCalendarsOccasionFromFourTaggedProductsOnceNetLetHasAnswered() {
        val catalogue = (1..5).map { product("$it", "school") } + product("9", "winter")
        val august = Instant.parse("2026-08-20T09:00:00Z")
        assertEquals("nothing until NetLet's own have been asked", emptyList<String>(), Shelves.home(catalogue, emptyList(), emptyList(), august, calendar, null).occasions.map { it.slug })
        val shelves = Shelves.home(catalogue, emptyList(), emptyList(), august, calendar, LiveOccasions.EMPTY)
        assertEquals(listOf("back-to-school"), shelves.occasions.map { it.slug })
        assertEquals(5, shelves.occasions[0].products.size)
        assertEquals("one NetLet switched off is not drawn", emptyList<String>(), Shelves.home(catalogue, emptyList(), emptyList(), august, calendar, LiveOccasions(true, emptyList(), listOf("back-to-school"))).occasions.map { it.slug })
        assertEquals("under four tagged is no shelf", emptyList<String>(), Shelves.home(catalogue.take(3), emptyList(), emptyList(), august, calendar, LiveOccasions.EMPTY).occasions.map { it.slug })
    }

    @Test fun netLetsOwnLeadsWithWhatItChoseThenWhatTheStoresTagged() {
        val catalogue = listOf(product("1", "white friday"), product("2"), product("3"), product("4", "الجمعة البيضاء"))
        val chosen = listOf(product("3"), product("2"))
        val curated = CuratedOccasion("white-friday", "White Friday", "الجمعة البيضاء", null, includeTagged = true)
        assertEquals(listOf("3", "2", "1", "4"), curated.products(chosen, catalogue, calendar).map { it.id })
        assertEquals(listOf("3", "2"), curated.copy(includeTagged = false).products(chosen, catalogue, calendar).map { it.id })
    }
}
