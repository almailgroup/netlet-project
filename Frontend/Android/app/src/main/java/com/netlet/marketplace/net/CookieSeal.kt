package com.netlet.marketplace.net

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * How the session cookie is kept on the phone: sealed with AES-256-GCM under
 * a key that lives in the Android Keystore and never leaves it, so the app's
 * preferences file — read straight off a rooted or seized phone — holds
 * nothing that signs anybody in. The iPhone keeps its cookie in the system's
 * own store; this is Android's equal.
 *
 * A sealed value is `v1:` and base64 of the 12-byte nonce and the cipher text.
 * Anything else is a cookie kept before sealing, which is read once and
 * written back sealed (`KeptCookies`). A value that will not open — the key
 * gone with a restore, or a value tampered with — is dropped, which signs
 * that phone out rather than trusting it.
 */
interface CookieSeal {
    fun seal(plain: String): String
    /** The cookie, or null when it will not open. */
    fun open(sealed: String): String?

    companion object {
        const val PREFIX = "v1:"
        fun isSealed(value: String) = value.startsWith(PREFIX)
    }
}

/** AES-256-GCM over a key the caller holds; the Keystore's key, or a test's. */
open class AesCookieSeal(private val key: () -> SecretKey) : CookieSeal {
    override fun seal(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val body = cipher.iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return CookieSeal.PREFIX + Base64.encodeToString(body, Base64.NO_WRAP)
    }

    override fun open(sealed: String): String? {
        if (!CookieSeal.isSealed(sealed)) return null
        return runCatching {
            val body = Base64.decode(sealed.removePrefix(CookieSeal.PREFIX), Base64.NO_WRAP)
            require(body.size > NONCE_BYTES + TAG_BYTES)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BYTES * 8, body, 0, NONCE_BYTES))
            String(cipher.doFinal(body, NONCE_BYTES, body.size - NONCE_BYTES), Charsets.UTF_8)
        }.getOrNull()
    }

    companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val NONCE_BYTES = 12
        const val TAG_BYTES = 16
    }
}

/** The Keystore's own key, made the first time it is asked for. */
object KeystoreCookieSeal {
    private const val ALIAS = "netlet.cookies"

    /** The seal, or null on a phone whose Keystore cannot be used. */
    fun orNull(): CookieSeal? = runCatching {
        val key = keystoreKey()
        // Seal and open once, so a Keystore that answers but cannot encrypt is found now.
        val seal = AesCookieSeal { key }
        check(seal.open(seal.seal("probe")) == "probe")
        seal
    }.getOrNull()

    private fun keystoreKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }
}
