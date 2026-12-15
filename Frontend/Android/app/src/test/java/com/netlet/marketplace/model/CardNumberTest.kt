package com.netlet.marketplace.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Add a payment method" recognises a card as it is typed, on `Shared/commerce/cardNumber.test.ts`'s own cases (the iPhone's `CardNumberTests`). */
class CardNumberTest {
    @Test fun itKeepsTheDigitsArabicIndicOnesReadAsDigits() {
        assertEquals("4242424242424242", CardNumber.digits("4242 4242-4242 4242"))
        assertEquals("42424242", CardNumber.digits("٤٢٤٢ ٤٢٤٢"))
        assertEquals(19, CardNumber.digits("1".repeat(25)).length)
    }

    @Test fun itKnowsTheNetworkFromTheFirstDigits() {
        val cases = listOf(
            "4" to CardBrand.VISA, "4111111111111111" to CardBrand.VISA,
            "51" to CardBrand.MASTERCARD, "5555555555554444" to CardBrand.MASTERCARD, "2221" to CardBrand.MASTERCARD,
            "2720" to CardBrand.MASTERCARD, "2223003122003222" to CardBrand.MASTERCARD,
            "34" to CardBrand.AMEX, "378282246310005" to CardBrand.AMEX,
            "5" to null, "22" to null, "2220" to null, "2721" to null, "3" to null, "36" to null, "6011" to null, "" to null,
        )
        for ((digits, brand) in cases) assertEquals(digits, brand, CardNumber.brand(digits))
    }

    @Test fun itSaysANumberIsNoneOfTheThreeAsSoonAsItCannotBecomeOne() {
        val cases = listOf(
            "" to false, "4" to false, "5" to false, "50" to true, "56" to true, "2" to false, "27" to false, "272" to false,
            "2721" to true, "28" to true, "20" to true, "3" to false, "35" to true, "6" to true, "1" to true,
        )
        for ((digits, unsupported) in cases) assertEquals(digits, unsupported, CardNumber.unsupported(digits))
    }

    @Test fun itGroupsTheDigitsAsTheCardPrintsThem() {
        assertEquals("4242 4242 4242 4242", CardNumber.formatted("4242424242424242"))
        assertEquals("4242 42", CardNumber.formatted("424242"))
        assertEquals("3782 822463 10005", CardNumber.formatted("378282246310005"))
        assertEquals("3782 822463 10005", CardNumber.formatted("3782822463100059"))
        assertEquals("4242 4242 4242 4242 424", CardNumber.formatted("4242424242424242424"))
        assertEquals(15, CardNumber.maxDigits(CardBrand.AMEX))
        assertEquals(16, CardNumber.maxDigits(CardBrand.MASTERCARD))
        assertEquals(19, CardNumber.maxDigits(CardBrand.VISA))
    }

    @Test fun theFaceShowsWhatWasTypedAndDotsForTheRest() {
        assertEquals("•••• •••• •••• ••••", CardNumber.face("", null))
        assertEquals("4242 42•• •••• ••••", CardNumber.face("424242", CardBrand.VISA))
        assertEquals("3782 •••••• •••••", CardNumber.face("3782", CardBrand.AMEX))
        assertEquals("4242 4242 4242 4242 424", CardNumber.face("4242424242424242424", CardBrand.VISA))
    }

    @Test fun itChecksTheCheckDigit() {
        assertTrue(CardNumber.luhnValid("4242424242424242"))
        assertFalse(CardNumber.luhnValid("4242424242424241"))
        assertTrue(CardNumber.luhnValid("378282246310005"))
        assertTrue(CardNumber.luhnValid("5555555555554444"))
        assertFalse(CardNumber.luhnValid(""))
    }

    @Test fun itSaysWhatIsWrongOnlyWhenItIs() {
        val invalid = CardNumber.NumberProblem.INVALID
        val unsupported = CardNumber.NumberProblem.UNSUPPORTED
        val cases = listOf(
            "" to null, "4242" to null, "4242424242424242" to null, "4242424242424241" to invalid,
            "378282246310005" to null, "378282246310006" to invalid, "5555555555554444" to null, "5555555555554445" to invalid,
            "6011" to unsupported, "99" to unsupported,
        )
        for ((digits, problem) in cases) assertEquals(digits, problem, CardNumber.problem(digits))
    }

    @Test fun itAsksFourSecurityDigitsOfAnAmericanExpressAndThreeOfTheRest() {
        assertEquals(4, CardNumber.cvcLength(CardBrand.AMEX))
        assertEquals(3, CardNumber.cvcLength(CardBrand.VISA))
        assertEquals(3, CardNumber.cvcLength(null))
        assertEquals("1234", CardNumber.cvcDigits("12345", CardBrand.AMEX))
        assertEquals("123", CardNumber.cvcDigits("1a2٣4", CardBrand.VISA))
    }

    @Test fun itWritesTheExpiryAsMonthAndYear() {
        val cases = listOf(
            "" to "", "1" to "1", "4" to "04", "12" to "12", "12/" to "12/", "123" to "12/3",
            "1229" to "12/29", "12/29" to "12/29", "١٢٢٩" to "12/29", "122930" to "12/29",
        )
        for ((typed, written) in cases) assertEquals(typed, written, CardNumber.formatExpiry(typed))
    }

    @Test fun itSaysAMonthThatIsNotOneAndACardThatHasExpired() {
        val month = CardNumber.ExpiryProblem.MONTH
        val past = CardNumber.ExpiryProblem.PAST
        val cases = listOf(
            "" to null, "1" to null, "13" to month, "00" to month, "12/2" to null, "12/26" to null,
            "11/26" to past, "01/27" to null, "06/25" to past,
        )
        for ((expiry, problem) in cases) assertEquals(expiry, problem, CardNumber.expiryProblem(expiry, 2026, 12))
    }
}
