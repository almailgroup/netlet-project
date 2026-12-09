package com.netlet.marketplace.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A store's rules, on `Shared/inventory/storeProfile.test.ts`'s own cases and the iPhone's. */
class StoreRulesTest {
    @Test fun aStoreNameIsAWebAddressOrNothing() {
        assertEquals("al-mail-group", StoreRules.slug("Al Mail Group"))
        assertEquals("home-and-kitchen-co", StoreRules.slug("Home & Kitchen Co."))
        assertEquals("fahad-s-lighting-and-co", StoreRules.slug("Fahad's Lighting & Co."))
        assertEquals("a name with nothing to spell an address with gives none", "", StoreRules.slug("متجر"))
        assertEquals("", StoreRules.slug("   "))
        assertEquals("bright-store", StoreRules.slug("  --Bright Store--  "))
    }

    @Test fun anIbanIsCheckedByItsDigitsAndAKuwaitiBankCodeIsLetters() {
        assertTrue(StoreRules.isValidIban("KW81CBKU0000000000001234560101"))
        assertTrue(StoreRules.isValidIban("kw81 cbku 0000 0000 0000 1234 5601 01"))
        assertFalse("a transposed pair is caught", StoreRules.isValidIban("KW81CBKU0000000000001234565001"))
        assertFalse(StoreRules.isValidIban(""))
        assertFalse(StoreRules.isValidIban("1234567890"))
        assertFalse(StoreRules.isValidIban("KW81"))
        assertTrue("a 0 in the bank code is its O", StoreRules.isValidIban("KW09 NB0K 0000 0000 0000 1234 5678 90"))
        assertTrue(StoreRules.isValidIban("KW57KFH00000000000009876543210"))
        assertFalse(StoreRules.isValidIban("KW09NB0K0000000000001234567809"))
        assertEquals("KW09NBOK0000000000001234567890", StoreRules.normaliseIban("kw09 nb0k 0000-0000 0000 1234 5678 90"))
        assertEquals("KW57KFHO0000000000009876543210", StoreRules.normaliseIban("KW57 KFH0 0000 0000 0000 9876 5432 10"))
        assertEquals("DE89370400440532013000", StoreRules.normaliseIban("DE89 3704 0044 0532 0130 00"))
        assertEquals("KW8", StoreRules.normaliseIban("KW8"))
        assertEquals("KW09NBOK0000000000001234567890", StoreRules.ibanReadAs("KW09 NB0K 0000 0000 0000 1234 5678 90"))
        assertNull("spaces and case are how people type one", StoreRules.ibanReadAs("kw09 nbok 0000 0000 0000 1234 5678 90"))
        assertNull(StoreRules.ibanReadAs(""))
    }

    @Test fun aKuwaitiPhoneIsEightDigits() {
        assertTrue(StoreRules.isValidKuwaitPhone("55123456"))
        assertTrue(StoreRules.isValidKuwaitPhone("+965 5512 3456"))
        assertTrue(StoreRules.isValidKuwaitPhone("965-55123456"))
        assertFalse(StoreRules.isValidKuwaitPhone("5512345"))
        assertFalse(StoreRules.isValidKuwaitPhone("551234567"))
    }

    @Test fun whatAStoreLacksIsNamedInTheFormsOrder() {
        assertEquals(
            listOf("admin.contactEmail", "admin.contactPhone", "admin.governorate", "admin.addressLine", "admin.licenceNumber", "admin.payoutIban"),
            StoreRules.missing(null, null, null, null, null, null),
        )
        assertTrue("admin.contactEmail" in StoreRules.missing("   ", "1", "2", "3", "4", "5"))
        assertEquals(emptyList<String>(), StoreRules.missing("shop@example.com", "55123456", "hawalli", "Block 4", "0012345", "KW81CBKU0000000000001234560101"))
    }

    @Test fun aLogoIsAWebAddressOrAnUpload() {
        assertNull(StoreRules.logoUrlProblem(""))
        assertNull(StoreRules.logoUrlProblem("https://example.test/logo.png"))
        assertNull(StoreRules.logoUrlProblem("/media/abcdefghijklmnop.webp"))
        assertEquals("admin.logoUrlShape", StoreRules.logoUrlProblem("javascript:alert(1)"))
        assertEquals("admin.logoUrlShape", StoreRules.logoUrlProblem("not a url"))
    }

    @Test fun anEmailIsCheckedOnlyWhereOneIsTyped() {
        assertNull(StoreRules.optionalEmailProblem(""))
        assertEquals("auth.emailInvalid", StoreRules.optionalEmailProblem("shop@"))
        assertEquals("admin.formNeedEmail", StoreRules.requiredEmailProblem(" "))
        assertNull(StoreRules.requiredEmailProblem("owner@shop.test"))
    }
}
