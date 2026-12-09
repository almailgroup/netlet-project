package com.netlet.marketplace.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The shop's one search rule in Kotlin, on the cases the iPhone's
 * `SearchRankTests` and the web's `search.test.ts` hold it to, over the
 * folding table and synonyms the shared code exports (`search.json`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SearchRankTest {
    private val reference = Reference.read(ApplicationProvider.getApplicationContext<Context>().assets)
    private val rank = reference.search

    @Test fun aTermIsCutToWhatTheServerTakes() {
        val link = "https://www.example.com/dp/B0CXXXXXXX/ref=sr_1_1_sspa?crid=2ABCDEFGHIJKL&keywords=lamp&qid=1700000000&sprefix=lamp%2Caps%2C200"
        assertTrue(link.length > 120)
        val term = rank.clean(link)
        assertEquals(120, term.length)
        assertTrue(link.startsWith(term))
        assertEquals("desk lamp", rank.clean("  desk lamp "))
        // A control character reads as a space; the API refuses one whole.
        assertEquals("", rank.clean("\u0000"))
        assertEquals("desk lamp", rank.clean("desk\u0000lamp\n"))
        // Never through a character.
        val faces = rank.clean("😀".repeat(100))
        assertTrue(faces.length <= 120)
        assertTrue(faces.isNotEmpty())
        assertEquals("", faces.replace("😀", ""))
    }

    @Test fun aPagesOwnSearchMatchesAsTheShopsSearchDoes() {
        assertTrue(rank.textsMatch(listOf("Mobile phones", "الهواتف"), "phone"))
        assertTrue(rank.textsMatch(listOf("Mobile phones"), "mob pho"))
        assertTrue(rank.textsMatch(listOf("Wallet", "NetLet points"), "points wallet"))
        assertFalse(rank.textsMatch(listOf("Mobile phones"), "phone case"))
        assertTrue(rank.textsMatch(listOf("Sofa"), "قنفة"))
        assertTrue(rank.textsMatch(listOf("ساعة ذكية"), "الساعات"))
        assertTrue(rank.textsMatch(listOf("ساعة ذكية"), "ساعه"))
        assertTrue(rank.textsMatch(listOf(null, "Smart watch", null), "watches"))
        assertTrue(rank.textsMatch(listOf("إلكترونيات"), "الكترونيات"))
        assertTrue(rank.textsMatch(listOf("Anything"), "   "))
        assertFalse(rank.textsMatch(emptyList(), "phone"))
    }

    @Test fun aSubcategoryIsFoundByWhatItsProductsAreCalled() {
        val wearables = reference.department("electronics")!!.subcategories.first { it.slug == "wearables" }
        assertTrue(wearables.words.isNotEmpty())
        val texts = listOf(wearables.name, wearables.nameAr) + wearables.words
        assertTrue(rank.textsMatch(texts, "smartwatch"))
        assertTrue(rank.textsMatch(texts, "ساعة"))
        assertFalse(rank.textsMatch(texts, "sofa"))
    }

    @Test fun foldsWhatKeyboardsAndSpellersDisagreeOn() {
        assertEquals("اااا", rank.fold("أإآٱ"))
        assertEquals("ساعه", rank.fold("ساعة"))
        assertEquals("مستشفي", rank.fold("مستشفى"))
        assertEquals("مكيف", rank.fold("مُكيّف"))
        assertEquals("مكيف", rank.fold("مـــكيف"))
        assertEquals("s26 12", rank.fold("S٢٦ ۱۲"))
    }

    @Test fun takesOffTheArticleAndThePlural() {
        assertEquals(listOf("ساعه"), rank.words("الساعة"))
        assertEquals(listOf("هواتف", "بيع"), rank.words("والهواتف للبيع"))
        assertEquals("ساع", rank.stem("ساعات"))
        assertEquals("ال", rank.stem("ال"))
        assertEquals(
            listOf("watch", "batteri", "batteri", "cooki", "cooki", "phon", "glass"),
            rank.words("watches batteries battery cookies cookie phones glasses"),
        )
        assertEquals(listOf("bus", "65w", "s26"), rank.words("bus 65W S26"))
    }

    @Test fun findsAProductWhicheverWayItIsSpelt() {
        val watch = SearchRank.Doc(title = "ساعة ذكية", department = "Electronics")
        for (term in listOf("ساعه", "الساعة", "ساعات", "الساعات")) {
            assertTrue(term, rank.score(watch, rank.queryWords(term)) > 0)
        }
        assertTrue(rank.score(SearchRank.Doc(title = "Three-seat sofas"), rank.queryWords("sofa")) > 0)
        // The department counts in either language.
        assertTrue(rank.score(SearchRank.Doc(title = "Galaxy S26", department = "Electronics"), rank.queryWords("إلكترونيات")) > 0)
    }

    @Test fun findsTheSellersWordThroughASynonym() {
        val phone = SearchRank.Doc(title = "Galaxy phone")
        assertTrue(rank.score(phone, rank.queryWords("جوال")) > 0)
        assertTrue(rank.score(phone, rank.queryWords("mobile")) > 0)
        assertTrue(rank.score(SearchRank.Doc(title = "Basmati rice 5kg"), rank.queryWords("عيش")) > 0)
        assertEquals("a fragment is never expanded", emptyList<String>(), rank.queryWords("ph").first().synonyms)
    }

    @Test fun ranksTheWordTypedAboveASynonymAndNeedsEveryWord() {
        val words = rank.queryWords("mobile holder")
        assertTrue(rank.score(SearchRank.Doc(title = "Mobile holder"), words) > rank.score(SearchRank.Doc(title = "Phone holder"), words))
        assertEquals("every word, somewhere", 0.0, rank.score(SearchRank.Doc(title = "Mobile case"), words), 0.0)
        val title = SearchRank.Doc(title = "Brass lamp")
        val described = SearchRank.Doc(title = "Desk light", description = "A brass lamp for reading")
        assertTrue(rank.score(title, rank.queryWords("lamp")) > rank.score(described, rank.queryWords("lamp")))
    }
}
