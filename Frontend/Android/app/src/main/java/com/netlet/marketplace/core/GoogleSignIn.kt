package com.netlet.marketplace.core

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * Asks Google for an identity token issued to [serverClientId] and carrying
 * [hashedNonce] — the phone's own account picker, through Credential
 * Manager. Null when the shopper closed it; [GoogleFailure] otherwise.
 */
fun interface GoogleAsker {
    suspend fun ask(serverClientId: String, hashedNonce: String): String?
}

/** Why Google gave no token: nothing on this phone can sign in with Google, or Google refused. */
sealed class GoogleFailure : Exception() {
    data object Unavailable : GoogleFailure() { private fun readResolve(): Any = Unavailable }
    data object Failed : GoogleFailure() { private fun readResolve(): Any = Failed }
}

/**
 * The nonce, the website's and the iPhone's rule: Google is handed its
 * SHA-256 and the server the nonce itself, and Supabase checks the token's
 * nonce is the hash of the one it is sent — so a token lifted from another
 * sign-in is refused.
 */
object GoogleNonce {
    /** 32 random bytes in base64url, 43 characters (the server takes 16 to 200). */
    fun make(random: SecureRandom = SecureRandom()): String {
        val bytes = ByteArray(32).also(random::nextBytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    /** The nonce's SHA-256 as lower-case hex, what Google writes into the token. */
    fun hashed(nonce: String): String =
        MessageDigest.getInstance("SHA-256").digest(nonce.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}
