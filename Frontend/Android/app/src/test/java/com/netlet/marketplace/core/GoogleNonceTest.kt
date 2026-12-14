package com.netlet.marketplace.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The nonce Android hands Google and the server, the website's and the iPhone's rule. */
class GoogleNonceTest {
    @Test fun aNonceIsLongEnoughAndFreshEachTime() {
        val one = GoogleNonce.make()
        val two = GoogleNonce.make()
        assertEquals(43, one.length)
        assertTrue("url-safe, no padding", one.all { it.isLetterOrDigit() || it == '-' || it == '_' })
        assertNotEquals(one, two)
    }

    @Test fun googleIsHandedTheNoncesSha256InLowerCaseHex() {
        // The SHA-256 of "abc", the standard's own test vector — what Supabase compares the token's nonce with.
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", GoogleNonce.hashed("abc"))
    }
}
