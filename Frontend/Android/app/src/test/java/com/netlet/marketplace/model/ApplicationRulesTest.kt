package com.netlet.marketplace.model

import com.netlet.marketplace.net.ApplicationsApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The applicant's rules on `Shared/inventory/sellerApplication.test.ts`'s own
 * cases: what is still missing, the proposal's problems, and what is sent.
 */
class ApplicationRulesTest {
    private val version = "2026-10-26"

    private fun complete(change: ApplicationForm.() -> ApplicationForm = { this }) = ApplicationForm(
        storeName = "Harbour Lighting",
        contactEmail = "hello@harbour.example",
        contactPhone = "99887766",
        governorate = "hawalli",
        addressLine = "Salmiya, Block 5",
        licenceNumber = "123456",
        payoutIban = "KW81CBKU0000000000001234560101",
        agreed = true,
    ).change()

    @Test fun aCompleteApplicationIsMissingNothing() {
        assertEquals(emptyList<String>(), ApplicationRules.missing(complete()))
    }

    @Test fun aNameAloneIsMissingEverythingAnAdministratorNeeds() {
        assertEquals(
            listOf("sell.fieldEmail", "sell.fieldPhone", "sell.fieldGovernorate", "sell.fieldAddress", "sell.fieldIban", "sell.fieldLicence"),
            ApplicationRules.missing(ApplicationForm(storeName = "Harbour", agreed = true)),
        )
    }

    @Test fun sellingUnderNetLetsLicenceNeedsNoLicenceNumber() {
        assertEquals(emptyList<String>(), ApplicationRules.missing(complete { copy(licenceNumber = "", underPlatformLicence = true) }))
        assertEquals(listOf("sell.fieldLicence"), ApplicationRules.missing(complete { copy(licenceNumber = "  ") }))
    }

    @Test fun theAgreementIsMissingUntilThisVersionIsAgreed() {
        assertEquals(listOf("sell.fieldAgreement"), ApplicationRules.missing(complete { copy(agreed = false) }))
        val row = StoreApplication(id = 1, storeName = "Harbour", status = "draft", agreementVersion = "2019-01-01")
        assertFalse("an older version is not this one", ApplicationForm.of(row, version).agreed)
        assertTrue(ApplicationForm.of(row.copy(agreementVersion = version), version).agreed)
    }

    @Test fun aProposedPercentageIsARateBelowTheStandardOne() {
        assertNull(ApplicationRules.proposalProblem("", "10.00"))
        assertNull(ApplicationRules.proposalProblem("8.5", "10.00"))
        assertEquals("application.badCommission", ApplicationRules.proposalProblem("abc", "10.00"))
        assertEquals("application.badCommission", ApplicationRules.proposalProblem("101", "10.00"))
        assertEquals("application.badCommission", ApplicationRules.proposalProblem("1.234", "10.00"))
        assertEquals("application.commissionNotLower", ApplicationRules.proposalProblem("10", "10.00"))
        assertEquals("application.commissionNotLower", ApplicationRules.proposalProblem("12", "10.00"))
    }

    @Test fun aProposedFixedAmountIsAnAmountInDinars() {
        assertNull(ApplicationRules.fixedProposalProblem(""))
        assertNull(ApplicationRules.fixedProposalProblem("0.750"))
        assertNull(ApplicationRules.fixedProposalProblem("2"))
        assertEquals("application.badCommission", ApplicationRules.fixedProposalProblem("0.7500"))
        assertEquals("application.badCommission", ApplicationRules.fixedProposalProblem("one dinar"))
    }

    @Test fun theFormsProblemIsTheKindItProposesAndArabicDigitsCount() {
        assertNull("nothing proposed is no problem", ApplicationRules.formProblem(complete { copy(proposedCommission = "abc") }, "10.00"))
        assertNull(ApplicationRules.formProblem(complete { copy(proposing = true, proposedCommission = "٨٫٥") }, "10.00"))
        assertEquals("application.commissionNotLower", ApplicationRules.formProblem(complete { copy(proposing = true, proposedCommission = "١٢") }, "10.00"))
        assertEquals(
            "a fixed proposal is read as an amount, the percentage box left alone",
            null,
            ApplicationRules.formProblem(complete { copy(proposing = true, proposingFixed = true, proposedCommission = "abc", proposedFixed = "٠٫٧٥٠") }, "10.00"),
        )
    }

    @Test fun onlyADraftOrAnApplicationHandedBackCanChange() {
        assertTrue(ApplicationRules.editable(null))
        assertTrue(ApplicationRules.editable("draft"))
        assertTrue(ApplicationRules.editable("rejected"))
        assertTrue(ApplicationRules.editable("more_needed"))
        assertFalse(ApplicationRules.editable("submitted"))
        assertFalse(ApplicationRules.editable("approved"))
    }

    @Test fun aLinkIsAWebAddressOrNothing() {
        assertFalse(ApplicationRules.badLink(""))
        assertFalse(ApplicationRules.badLink("https://example.com/licence.pdf"))
        assertTrue(ApplicationRules.badLink("javascript:alert(1)"))
        assertTrue(ApplicationRules.badLink("licence.pdf"))
    }

    @Test fun whatIsSentLeavesBlanksOutAndCarriesOneProposal() {
        val sent = ApplicationsApi.input(complete { copy(storeNameAr = "  ", contactPhone = " 99887766 ") }, version)
        assertEquals("Harbour Lighting", sent.storeName)
        assertNull("a blank box is not sent", sent.storeNameAr)
        assertEquals("99887766", sent.contactPhone)
        assertEquals(version, sent.agreementVersion)
        assertNull(sent.proposedCommissionPercent)
        assertNull(sent.proposedCommissionFixed)

        val percent = ApplicationsApi.input(complete { copy(proposing = true, proposedCommission = "٨٫٥", proposedFixed = "1", commissionNote = "We sell in volume") }, version)
        assertEquals("8.5", percent.proposedCommissionPercent)
        assertNull(percent.proposedCommissionFixed)
        assertEquals("We sell in volume", percent.commissionNote)

        val fixed = ApplicationsApi.input(complete { copy(proposing = true, proposingFixed = true, proposedCommission = "8", proposedFixed = "0.750") }, version)
        assertNull(fixed.proposedCommissionPercent)
        assertEquals("0.750", fixed.proposedCommissionFixed)

        val unagreed = ApplicationsApi.input(complete { copy(agreed = false, commissionNote = "kept out") }, version)
        assertNull(unagreed.agreementVersion)
        assertNull("no proposal, no note", unagreed.commissionNote)
    }

    @Test fun anApplicationIsReadBackIntoItsForm() {
        val row = StoreApplication(
            id = 2, storeName = "Souq Spices", status = "more_needed", contactPhone = "99887766",
            proposedCommissionPercent = "7.50", commissionNote = "Small store",
        )
        val form = ApplicationForm.of(row, version)
        assertEquals("Souq Spices", form.storeName)
        assertEquals("99887766", form.contactPhone)
        assertTrue(form.proposing)
        assertFalse(form.proposingFixed)
        assertEquals("a rate as people write it", "7.5", form.proposedCommission)
        assertEquals("Small store", form.commissionNote)
        val fixed = ApplicationForm.of(row.copy(proposedCommissionPercent = null, proposedCommissionFixed = "0.750"), version)
        assertTrue(fixed.proposingFixed)
        assertEquals("0.750", fixed.proposedFixed)
    }
}
