package com.netlet.marketplace.model

import com.netlet.marketplace.core.CatalogueLimits
import com.netlet.marketplace.core.Language
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A catalogue's name and the addresses it is read from — the iPhone's `CatalogueCard.name` and `downloadCatalogue`. */
class ProductCataloguesTest {
    private val limits = CatalogueLimits()

    @Test fun aSmallFileIsReadWholeAndALargeOneInParts() {
        assertEquals(listOf("/api/catalogues/7"), limits.paths(7, 91_329))
        assertEquals(listOf("/api/catalogues/7"), limits.paths(7, 4_000_000))
        assertEquals(listOf("/api/catalogues/9?part=0", "/api/catalogues/9?part=1"), limits.paths(9, 4_563_754))
        assertEquals(2, limits.parts(5 * 1024 * 1024))
    }

    @Test fun aCatalogueIsNamedInThePagesLanguageThenTheOtherThenByItsFile() {
        val card = CatalogueCard(id = 1, title = "User manual", titleAr = "دليل الاستخدام", fileName = "manual.pdf", sizeBytes = 1)
        assertEquals("دليل الاستخدام", card.name(Language.AR))
        assertEquals("User manual", card.copy(titleAr = " ").name(Language.AR))
        assertEquals("manual", card.copy(title = null, titleAr = null).name(Language.EN))
        assertEquals("Brass lamp spec sheet", card.copy(title = "", titleAr = "", fileName = "Brass lamp spec sheet.PDF").name(Language.EN))
    }

    @Test fun onlyAFileThatStartsAsAPdfIsShownAsOne() {
        assertTrue(CataloguePdf.isPdf("%PDF-1.7\n".toByteArray()))
        assertFalse(CataloguePdf.isPdf("<html>".toByteArray()))
        assertFalse(CataloguePdf.isPdf(ByteArray(0)))
    }
}
