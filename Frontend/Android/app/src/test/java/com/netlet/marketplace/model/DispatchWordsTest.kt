package com.netlet.marketplace.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The dispatch board's rules, on `Shared/commerce/onlinePayment.test.ts`'s own cases for the code at the door. */
class DispatchWordsTest {
    @Test fun aTypedCodeIsItsEightCharacters() {
        assertEquals("ABCDEFGH", DispatchWords.normalise(" abcd-efgh "))
        assertEquals("ABCD2346", DispatchWords.normalise("ab cd ٢٣٤٦"))
        // A letter the alphabet left out is not guessed at.
        assertNull(DispatchWords.normalise("ABCDEFG0"))
        assertNull(DispatchWords.normalise("ABCDEFG"))
    }

    @Test fun theQrsTokenNamesTheOrderAndTheSignatureAndNothingElse() {
        val signature = "AbCdEfGhIjKlMnOpQrStUvWx"
        assertEquals(true, DispatchWords.isToken("h1.42.$signature"))
        assertEquals(false, DispatchWords.isToken("h1.0.$signature"))
        assertEquals(false, DispatchWords.isToken("h1.99999999999.$signature"))
        assertEquals(false, DispatchWords.isToken("h1.42.short"))
        assertEquals(false, DispatchWords.isToken("h2.42.$signature"))
    }

    @Test fun aScannedQrGivesItsTokenOutOfAnAddressOrAlone() {
        val token = "h1.42.AbCdEfGhIjKlMnOpQrStUvWx"
        assertEquals(token, DispatchWords.tokenFromScan("https://vendor.netlet.net/dispatch/scan#h=$token"))
        assertEquals(token, DispatchWords.tokenFromScan("https://delivery.netlet.net/dispatch/scan#h=$token"))
        assertEquals(token, DispatchWords.tokenFromScan(token))
        assertEquals(token, DispatchWords.tokenFromScan("  $token\n"))
        assertNull(DispatchWords.tokenFromScan("https://example.com/"))
        assertNull(DispatchWords.tokenFromScan("https://delivery.netlet.net/dispatch/scan#h=h1.0.AbCdEfGhIjKlMnOpQrStUvWx"))
    }

    @Test fun aParcelMovesOneStepAtATime() {
        fun parcel(state: String) = BoardParcel(key = "v2|dorder", orderId = 3, reference = "NL-1", state = state)
        assertEquals(listOf("shipped"), parcel("preparing").courierMoves)
        assertEquals(listOf("delivered"), parcel("shipped").courierMoves)
        assertEquals(emptyList<String>(), parcel("delivered").courierMoves)
    }

    @Test fun anAddressIsOneLineOfWhatItHas() {
        val address = BoardParcel.Address(contactName = "Noura", contactPhone = "+96550001122", addressLine = "Salmiya, Block 5")
        assertEquals("\u2068Salmiya, Block 5\u2069 · \u2068Noura\u2069 · \u2066+965 5000 1122\u2069", address.line)
        assertEquals("", BoardParcel.Address().line)
    }
}
