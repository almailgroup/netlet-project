package com.netlet.marketplace.model

import com.netlet.marketplace.net.PortalApi
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The editor's money rules on the shared tests' own cases —
 * `Shared/inventory/commissionProposals.test.ts` and
 * `Shared/commerce/affiliate.test.ts` — and the inputs the sections send.
 */
class EditorMoneyTest {
    @Test fun aProposalIsOneFigureAPercentageUpToAHundredOrAnAmountInDinars() {
        assertNull(EditorMoney.proposalProblem("8", null))
        assertNull(EditorMoney.proposalProblem(null, "0.500"))
        assertEquals("commission.oneFigure", EditorMoney.proposalProblem("8", "1"))
        assertEquals("commission.oneFigure", EditorMoney.proposalProblem(" ", null))
        assertEquals("commission.oneFigure", EditorMoney.proposalProblem(null, null))
        assertEquals("commission.badPercent", EditorMoney.proposalProblem("101", null))
        assertEquals("commission.badPercent", EditorMoney.proposalProblem("8.123", null))
        assertEquals("commission.badFixed", EditorMoney.proposalProblem(null, "1.2345"))
        // An Arabic keyboard's digits are digits.
        assertNull(EditorMoney.proposalProblem("٨٫٥", null))
    }

    @Test fun anAffiliateRateIsAboveNothingAndUpToTheCeiling() {
        assertEquals("3.00", EditorMoney.storeAffiliateRate("3"))
        assertEquals("20.00", EditorMoney.storeAffiliateRate("20"))
        for (value in listOf("0", "20.01", "-1", "1.234", "x", "")) assertNull(value, EditorMoney.storeAffiliateRate(value))
        assertEquals("12.50", EditorMoney.storeAffiliateRate("12.5", ceiling = 15.0))
        assertNull(EditorMoney.storeAffiliateRate("16", ceiling = 15.0))
    }

    @Test fun aProductsOwnRateIsEmptyOrNoughtToAHundredWithTwoDecimals() {
        assertNull(EditorMoney.productPercentProblem(""))
        assertNull(EditorMoney.productPercentProblem("0"))
        assertNull(EditorMoney.productPercentProblem("12.5"))
        assertNull(EditorMoney.productPercentProblem("100"))
        assertEquals("admin.commissionPercentInvalid", EditorMoney.productPercentProblem("100.01"))
        assertEquals("admin.commissionPercentInvalid", EditorMoney.productPercentProblem("8.123"))
        assertEquals("admin.commissionPercentInvalid", EditorMoney.productPercentProblem("-1"))
    }

    @Test fun theCommissionInputSaysNoFixedAmountAndAnEmptyBoxIsNoRate() {
        val empty = PortalApi.commissionInput(12, "  ").jsonObject
        assertEquals(JsonNull, empty["percent"])
        assertEquals(JsonNull, empty["fixed"])
        val typed = PortalApi.commissionInput(12, "١٢٫٥").jsonObject
        assertEquals("12.5", typed["percent"]!!.jsonPrimitive.content)
        assertEquals(12, typed["id"]!!.jsonPrimitive.content.toInt())
    }

    @Test fun aProposalSaysEveryNullTheServerNeeds() {
        val storeWide = PortalApi.proposalInput(2, null, null, "0.500", "  ").jsonObject
        assertEquals(JsonNull, storeWide["productId"])
        assertEquals(JsonNull, storeWide["percent"])
        assertEquals("0.500", storeWide["fixed"]!!.jsonPrimitive.content)
        assertEquals(JsonNull, storeWide["reason"])
        val forProduct = PortalApi.proposalInput(2, 12, "9", null, "Fewer returns").jsonObject
        assertEquals(12, forProduct["productId"]!!.jsonPrimitive.content.toInt())
        assertEquals("Fewer returns", forProduct["reason"]!!.jsonPrimitive.content)
        assertEquals(JsonNull, PortalApi.affiliateInput(12, null).jsonObject["percent"])
    }

    @Test fun deletingWantsTheProductsNameCaseAndOuterSpacesIgnored() {
        assertTrue(ProductDeletionCheck.nameMatches("  leather HANDBAG ", "Leather handbag"))
        assertFalse(ProductDeletionCheck.nameMatches("Leather handbags", "Leather handbag"))
        assertFalse(ProductDeletionCheck.nameMatches("", "Leather handbag"))
        val check = ProductDeletionCheck(id = 1, variants = 2, images = 0, unitsOnHand = 5)
        assertEquals(listOf("admin.deleteCountVariants" to 2, "admin.deleteCountUnits" to 5), check.goesWith)
    }
}
