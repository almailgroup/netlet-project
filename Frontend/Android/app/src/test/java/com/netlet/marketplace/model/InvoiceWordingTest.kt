package com.netlet.marketplace.model

import com.netlet.marketplace.core.Language
import com.netlet.marketplace.ui.account.QrModules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The invoice's words, on the iPhone's own cases (`testAnInvoiceIsCheckableAndDatedInBothCalendars`,
 * `TaxTests`): the number's shape, the check's address, both calendars on
 * Kuwait's day, a tax rate as it is printed, and a QR code there is something in.
 */
class InvoiceWordingTest {
    @Test fun aNumberIsTheRoutersShape() {
        assertTrue(InvoiceWording.isNumber("INV-2026-000002"))
        assertTrue(InvoiceWording.isNumber("CRN-2026-000010"))
        assertFalse(InvoiceWording.isNumber("INV-26-2"))
        assertFalse(InvoiceWording.isNumber("INV-2026-000002 "))
        assertFalse(InvoiceWording.isNumber("ABC-2026-000002"))
    }

    @Test fun theCheckIsOnThePublicPage() {
        assertEquals(
            "https://netlet.example/invoices/verify/INV-2026-000002?code=ABC123",
            InvoiceWording.verifyUrl("https://netlet.example/", "INV-2026-000002", "ABC123"),
        )
        assertEquals(
            "https://netlet.net/invoices/verify/INV-2026-000002?code=A%2BB",
            InvoiceWording.verifyUrl("https://netlet.net", "INV-2026-000002", "A+B"),
        )
    }

    @Test fun itIsDatedInBothCalendars() {
        // October 2026 falls in 1448 by Umm al-Qura.
        val issued = "2026-10-02T11:49:17.598Z"
        assertTrue(InvoiceWording.gregorian(issued, Language.EN), InvoiceWording.gregorian(issued, Language.EN).contains("2026"))
        assertTrue(InvoiceWording.hijri(issued, Language.EN), InvoiceWording.hijri(issued, Language.EN).contains("1448"))
        val arabic = InvoiceWording.hijri(issued, Language.AR)
        assertTrue(arabic, arabic.contains("1448"))
        assertFalse("Latin digits on the Arabic page, as the web writes them: $arabic", arabic.any { it in '٠'..'٩' })
    }

    @Test fun kuwaitsDayIsTheDayIssued() {
        // 22:30 in London on the 1st is half past one on the 2nd in Kuwait.
        assertTrue(InvoiceWording.gregorian("2026-10-01T22:30:00.000Z", Language.EN).startsWith("2 "))
    }

    @Test fun aTaxRateIsPrintedAsTheIPhonePrintsIt() {
        assertEquals("5%", InvoiceWording.rateLabel("5.00"))
        assertEquals("2.5%", InvoiceWording.rateLabel("2.50"))
        assertEquals("2.25%", InvoiceWording.rateLabel("2.25"))
        assertEquals("15%", InvoiceWording.rateLabel("15"))
        assertEquals("0%", InvoiceWording.rateLabel("nothing"))
        assertEquals("0%", InvoiceWording.rateLabel("0"))
    }

    @Test fun theCheckHasAQrCode() {
        val modules = QrModules.of("https://netlet.net/invoices/verify/INV-2026-000002?code=NJXXRZ7GE8")
        assertTrue("there is something to draw", modules.isNotEmpty() && modules.any { row -> row.any { it } })
        assertTrue("square", modules.all { it.size == modules.size })
    }
}
