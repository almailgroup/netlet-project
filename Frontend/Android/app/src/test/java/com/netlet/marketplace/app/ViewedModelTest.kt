package com.netlet.marketplace.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.app.ViewedModel.Entry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Previously viewed, on the web's own cases (`recentlyViewed.test.ts`). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ViewedModelTest {
    private val day = 24L * 60 * 60 * 1000

    @Test fun putsTheLatestFirstOnce() {
        val list = ViewedModel.with(listOf(Entry("1", 10), Entry("2", 5)), "2", 20)
        assertEquals(listOf("2", "1"), list.map { it.id })
        assertEquals(20L, list[0].at)
    }

    @Test fun keepsOnlyTheLastTwoDozen() {
        var list = emptyList<Entry>()
        for (index in 0 until ViewedModel.MOST + 5) list = ViewedModel.with(list, "$index", index.toLong())
        assertEquals(ViewedModel.MOST, list.size)
        assertEquals("${ViewedModel.MOST + 4}", list[0].id)
        assertEquals(false, list.any { it.id == "0" })
    }

    @Test fun ignoresAnEmptyIdAndAnOverlongOne() {
        val list = listOf(Entry("1", 1))
        assertEquals(list, ViewedModel.with(list, "", 2))
        assertEquals(list, ViewedModel.with(list, "x".repeat(300), 2))
    }

    @Test fun readsBackOnlyWellFormedEntriesInsideTheWindowNewestFirst() {
        val now = 1_000 * day
        val list = ViewedModel.fresh(
            listOf(
                Entry("old", now - (ViewedModel.DAYS + 1) * day),
                Entry("a", now - 2 * day),
                Entry("b", now - day),
                Entry("a", now - 3 * day),
                Entry("", now),
            ),
            now,
        )
        assertEquals(listOf("b", "a"), list.map { it.id })
    }

    @Test fun takesOutOneOrEveryOneChosenAndKeepsTheRestInOrder() {
        val list = listOf(Entry("a", 3), Entry("b", 2), Entry("c", 1))
        assertEquals(listOf("a", "c"), ViewedModel.without(list, listOf("b")).map { it.id })
        assertEquals(listOf("b"), ViewedModel.without(list, listOf("a", "c")).map { it.id })
        assertEquals(emptyList<Entry>(), ViewedModel.without(list, listOf("a", "b", "c")))
        assertEquals(list, ViewedModel.without(list, listOf("gone")))
        assertEquals(list, ViewedModel.without(list, emptyList()))
    }

    /** What the phone keeps is read back on the next launch, and a list that is not one is read as none. */
    @Test fun keepsTheHistoryOnThePhoneAndReadsJunkAsNone() {
        val prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("viewed-test", Context.MODE_PRIVATE)
        prefs.edit().clear().apply()
        var clock = 1_000 * day
        val first = ViewedModel(prefs) { clock }
        first.remember("10")
        clock += 1000
        first.remember("216")
        assertEquals(listOf("216", "10"), ViewedModel(prefs) { clock }.ids)
        first.forget(listOf("216"))
        assertEquals(listOf("10"), ViewedModel(prefs) { clock }.ids)
        first.clear()
        assertEquals(false, prefs.contains(ViewedModel.KEY))
        prefs.edit().putString(ViewedModel.KEY, "junk").apply()
        assertEquals(emptyList<String>(), ViewedModel(prefs) { clock }.ids)
    }
}
