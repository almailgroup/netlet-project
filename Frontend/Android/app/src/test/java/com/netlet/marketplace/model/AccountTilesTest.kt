package com.netlet.marketplace.model

import com.netlet.marketplace.core.Language
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The account home's tiles and Quick settings, the iPhone's `AccountHome` rules. */
@RunWith(RobolectricTestRunner::class)
class AccountTilesTest {
    @Test fun aTileShowsTheFirstFourPicturesOnceEach() {
        val photos = AccountTiles.firstPhotos(listOf(listOf("a", " ", "b"), listOf("a", "c"), listOf("d", "e")))
        assertEquals(listOf("a", "b", "c", "d"), photos)
        assertEquals(emptyList<String>(), AccountTiles.firstPhotos(listOf(emptyList(), listOf(""))))
    }

    @Test fun aCountryIsItsFlagAndItsNameInThePagesLanguage() {
        assertEquals("🇰🇼", AccountTiles.flag("KW"))
        assertEquals("🇸🇦", AccountTiles.flag("sa"))
        assertEquals("Kuwait", AccountTiles.countryName("KW", Language.EN))
        assertTrue(AccountTiles.countryName("KW", Language.AR).contains("الكويت"))
    }
}
