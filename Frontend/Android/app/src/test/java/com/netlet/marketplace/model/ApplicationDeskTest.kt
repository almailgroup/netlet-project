package com.netlet.marketplace.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The applications desk's rules, the iPhone's `PendingApplication` and `currentByKind` on their own cases. */
class ApplicationDeskTest {
    private val whole = PendingApplication(
        id = 1, storeName = "Bahar Fabrics", contactEmail = "hello@bahar.test", contactPhone = "+965 6612 3456",
        governorate = "capital", addressLine = "Block 3", licenceNumber = "CL-1", payoutIban = "KW81CBKU0000000000001234560101",
        agreementVersion = "2026-10-26", status = "submitted", createdAt = "2026-12-07T16:12:09.458Z",
    )

    @Test fun approvingNeedsEveryDetailAndThisAgreement() {
        assertTrue(whole.missing("2026-10-26").isEmpty())
        assertEquals(listOf("sell.fieldAgreement"), whole.missing("2026-11-01"))
        assertEquals(listOf("sell.fieldPhone", "sell.fieldIban"), whole.copy(contactPhone = " ", payoutIban = null).missing("2026-10-26"))
        assertEquals("no licence number is asked of a store under NetLet's", emptyList<String>(), whole.copy(licenceNumber = null, underPlatformLicence = true).missing("2026-10-26"))
        assertEquals(listOf("sell.fieldLicence"), whole.copy(licenceNumber = "").missing("2026-10-26"))
    }

    private fun doc(id: Int, kind: String, status: String, at: String) =
        ApplicationDocument(id = id, kind = kind, fileName = "$id.pdf", status = status, createdAt = at)

    @Test fun theNewestOfAKindIsShownWithTheAcceptedOneItWouldReplace() {
        val docs = listOf(
            doc(1, "trade_licence", "accepted", "2026-12-01T10:00:00Z"),
            doc(2, "trade_licence", "pending", "2026-12-05T10:00:00Z"),
            doc(3, "signatory_id", "accepted", "2026-12-02T10:00:00Z"),
        )
        val licence = ApplicationDesk.current("trade_licence", docs)!!
        assertEquals(2, licence.latest.id)
        assertEquals(1, licence.replacing?.id)
        val identity = ApplicationDesk.current("signatory_id", docs)!!
        assertEquals(3, identity.latest.id)
        assertNull("an accepted newest replaces nothing", identity.replacing)
        assertNull(ApplicationDesk.current("iban_letter", docs))
        // Two sent in one moment: the later id is the newer.
        val tied = listOf(doc(4, "other", "pending", "2026-12-05T10:00:00Z"), doc(5, "other", "rejected", "2026-12-05T10:00:00Z"))
        assertEquals(5, ApplicationDesk.current("other", tied)!!.latest.id)
    }

    @Test fun aRateIsWrittenAsPeopleWriteIt() {
        assertEquals("10", ApplicationDesk.trimmedRate("10.00"))
        assertEquals("7.5", ApplicationDesk.trimmedRate("7.50"))
        assertEquals("12", ApplicationDesk.trimmedRate("12"))
        assertEquals("100", ApplicationDesk.trimmedRate("100.00"))
    }

    @Test fun aPaperGivenAsALinkOpensOnlyAsAWebAddress() {
        assertEquals("https://example.test/licence.pdf", ApplicationDesk.webAddress("https://example.test/licence.pdf"))
        assertNull(ApplicationDesk.webAddress("javascript:alert(1)"))
        assertNull(ApplicationDesk.webAddress("https://example.test/a b"))
        assertNull(ApplicationDesk.webAddress(null))
    }
}
