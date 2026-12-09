package com.netlet.marketplace.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Reference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The terms, the privacy policy and the seller agreement as the shared code writes them, read the iPhone's way. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LegalTextTest {
    private val legal = Reference.read(ApplicationProvider.getApplicationContext<Context>().assets).legal

    @Test fun theThreeDocumentsAreExported() {
        assertEquals(LegalText.documents.toSet(), legal.documents.keys)
        LegalText.documents.forEach { name ->
            val document = legal.documents.getValue(name)
            assertTrue("$name has sections", document.sections.isNotEmpty())
            assertTrue("$name's sections have words", document.sections.all { it.body.isNotEmpty() })
        }
        assertTrue("the day it last changed", Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(legal.updated))
    }

    @Test fun theReturnWindowIsTheShopsAndTheVersionIsADay() {
        val figures = LegalText.figures(legal, 21) { "the day $it" }
        assertEquals("21", figures["days"])
        assertEquals("the day ${legal.figures.getValue("version").content}", figures["version"])
        assertEquals("unchanged when the shop has not answered", legal.figures.getValue("days").content, LegalText.figures(legal, null) { it }["days"])
        assertEquals(legal.figures.getValue("commission").content, figures["commission"])
    }

    @Test fun aParagraphAboutAServiceIsShownOnlyWhileTheShopRunsIt() {
        val email = LegalParagraph("privacy.who.email", only = "email")
        assertFalse(LegalText.shown(email, emptySet()))
        assertTrue(LegalText.shown(email, setOf("email")))
        assertTrue(LegalText.shown(LegalParagraph("privacy.who.stores"), emptySet()))
        val conditional = legal.documents.getValue("privacy").sections.flatMap { it.body }.mapNotNull { it.only }.toSet()
        assertEquals(setOf("email", "tryOn", "drivingTimes", "analytics"), conditional)
    }

    @Test fun theOperatorsNameLeavesItsFullStopToTheSentence() {
        val company = ShopContact.Company(name = "Example Co. ", nameAr = "شركة المثال.")
        assertEquals("Example Co", LegalText.operatorName(company, Language.EN))
        assertEquals("شركة المثال", LegalText.operatorName(company, Language.AR))
        assertEquals("an Arabic page with no Arabic name reads the English one", "Example Co", LegalText.operatorName(company.copy(nameAr = " "), Language.AR))
    }
}
