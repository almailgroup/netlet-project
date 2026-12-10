package com.netlet.marketplace.core

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.KeyGenParameterSpec
import android.util.Base64
import androidx.biometric.BiometricManager
import org.json.JSONObject
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec

/**
 * Signing in with a fingerprint or a face, the iPhone's Face ID on Android
 * (`FaceID.swift`). NetLet never sees either: the phone makes a P-256 key in
 * its Keystore that signs only after the phone has recognised its owner
 * (`setUserAuthenticationRequired`, and invalidated when a fingerprint or a
 * face is added), and hands NetLet its public half under a random id. To sign
 * in, the server's challenge is signed — which is the prompt — and the server
 * checks it against the public half (`biometricMessage`, `signatureValid`).
 */
enum class BiometricState { READY, NOT_ENROLLED, NONE }

/** Why a sign-in or a set-up did not happen: the prompt closed, the enrolled set changed, or the phone cannot. */
sealed class BiometricFailure : Exception() {
    object Cancelled : BiometricFailure() { private fun readResolve(): Any = Cancelled }
    object Changed : BiometricFailure() { private fun readResolve(): Any = Changed }
    object Unavailable : BiometricFailure() { private fun readResolve(): Any = Unavailable }
    /** Too many tries: the phone shut the prompt and said so itself. */
    object Failed : BiometricFailure() { private fun readResolve(): Any = Failed }
}

/** The keys this phone keeps, the Keystore's on a phone and a stand-in under the tests. */
interface BiometricKeys {
    fun state(): BiometricState
    fun hasKey(keyId: String): Boolean
    /** A new key under `keyId` (replacing one already there); answers its public half, base64 of 0x04 || X || Y. */
    fun makeKey(keyId: String): String
    /** A signature ready for the key, which the prompt then unlocks; `Changed` when the enrolled set changed under it. */
    fun signer(keyId: String): Signature
    fun deleteKey(keyId: String)
}

/** Shows the phone's own prompt; answers the signature it unlocked (null when none was given to it). */
fun interface BiometricAsker {
    suspend fun ask(title: String, cancel: String, signature: Signature?): Signature?
}

/** A phone with nothing to sign with: nothing is offered. The demo and the tests' default. */
object NoBiometrics : BiometricKeys {
    override fun state() = BiometricState.NONE
    override fun hasKey(keyId: String) = false
    override fun makeKey(keyId: String): String = throw BiometricFailure.Unavailable
    override fun signer(keyId: String): Signature = throw BiometricFailure.Unavailable
    override fun deleteKey(keyId: String) = Unit
}

/** The Android Keystore's keys, each signing only after a strong biometric. */
class KeystoreBiometricKeys(private val context: Context) : BiometricKeys {
    /**
     * Android 9 and up only: below it AndroidX draws its own fingerprint
     * dialog, which needs an AppCompat theme this app does not wear.
     */
    override fun state(): BiometricState = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) BiometricState.NONE else when (BiometricManager.from(context).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)) {
        BiometricManager.BIOMETRIC_SUCCESS -> BiometricState.READY
        BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricState.NOT_ENROLLED
        else -> BiometricState.NONE
    }

    private fun store(): KeyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }

    override fun hasKey(keyId: String): Boolean = runCatching { store().containsAlias(alias(keyId)) }.getOrDefault(false)

    override fun makeKey(keyId: String): String {
        try {
            deleteKey(keyId)
            val spec = KeyGenParameterSpec.Builder(alias(keyId), KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setUserAuthenticationRequired(true)
                .setInvalidatedByBiometricEnrollment(true)
                .apply {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                    else @Suppress("DEPRECATION") setUserAuthenticationValidityDurationSeconds(-1)
                }
                .build()
            val pair = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, PROVIDER).apply { initialize(spec) }.generateKeyPair()
            return BiometricWire.publicKey(pair.public as ECPublicKey)
        } catch (failure: BiometricFailure) {
            throw failure
        } catch (failure: Exception) {
            throw BiometricFailure.Unavailable
        }
    }

    override fun signer(keyId: String): Signature {
        val key = runCatching { store().getKey(alias(keyId), null) as? PrivateKey }.getOrNull() ?: throw BiometricFailure.Changed
        return try {
            Signature.getInstance("SHA256withECDSA").apply { initSign(key) }
        } catch (failure: KeyPermanentlyInvalidatedException) {
            throw BiometricFailure.Changed
        } catch (failure: Exception) {
            throw BiometricFailure.Unavailable
        }
    }

    override fun deleteKey(keyId: String) {
        runCatching { store().deleteEntry(alias(keyId)) }
    }

    private fun alias(keyId: String) = "netlet.biometric.$keyId"

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
    }
}

/** What goes over the wire, the server's own format (`publicKeyFrom`, `signatureValid`). */
object BiometricWire {
    /** What the phone signs: `biometricMessage` in `Shared/auth/biometricKey.ts`. */
    fun message(challenge: String): ByteArray = "netlet-face-id:$challenge".toByteArray(Charsets.UTF_8)

    /** Base64 of 0x04 || X || Y, each coordinate exactly 32 bytes. */
    fun publicKey(key: ECPublicKey): String {
        val bytes = ByteArray(65)
        bytes[0] = 0x04
        fixed(key.w.affineX).copyInto(bytes, 1)
        fixed(key.w.affineY).copyInto(bytes, 33)
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    /** The DER signature Java's ECDSA makes, in base64. */
    fun signature(signed: ByteArray): String = Base64.encodeToString(signed, Base64.NO_WRAP)

    /** A random, URL-safe id of 32 characters (`BIOMETRIC_KEY_ID`). */
    fun newKeyId(random: SecureRandom = SecureRandom()): String {
        val bytes = ByteArray(24).also(random::nextBytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    /** A coordinate as exactly 32 bytes: `toByteArray` may add a sign byte, or give fewer. */
    private fun fixed(value: BigInteger): ByteArray {
        val raw = value.toByteArray()
        return when {
            raw.size == 32 -> raw
            raw.size > 32 -> raw.copyOfRange(raw.size - 32, raw.size)
            else -> ByteArray(32 - raw.size) + raw
        }
    }
}

/**
 * Which account each key on this phone signs in to, the offer's "Not now",
 * and setting up, signing and turning off — the iPhone's `FaceIDModel`. The
 * map is email → key id in the app's preferences: an id is no secret (the
 * private half never leaves the Keystore), and the form shows the way only for
 * an address this phone holds a key for, so nobody learns from it whether an
 * address has an account.
 */
class BiometricModel(private val keys: BiometricKeys, private val prefs: SharedPreferences) {
    val state: BiometricState get() = keys.state()

    /** The key this phone holds for `email`, while it can still sign. */
    fun keyId(email: String): String? = storedId(email)?.takeIf(keys::hasKey)

    fun isOn(email: String?): Boolean = email != null && keyId(email) != null

    /** The key id this phone keeps for `email`, whether or not it can still sign. */
    fun storedId(email: String): String? = map().optString(fold(email)).ifEmpty { null }

    /**
     * A new key for `email` under the id it had before, so the server replaces its
     * public half rather than keeping a stale one. The prompt is asked first; the
     * public half is registered by `register`, and the key goes again if that fails.
     */
    suspend fun turnOn(email: String, asker: BiometricAsker, title: String, cancel: String, register: suspend (keyId: String, publicKey: String) -> Unit) {
        if (keys.state() != BiometricState.READY) throw BiometricFailure.Unavailable
        asker.ask(title, cancel, null)
        val id = storedId(email) ?: BiometricWire.newKeyId()
        val publicKey = keys.makeKey(id)
        try {
            register(id, publicKey)
        } catch (failure: Throwable) {
            keys.deleteKey(id)
            throw failure
        }
        store(id, email)
        undecline(email)
    }

    /** Signs the server's challenge with `email`'s key, which is the prompt. */
    suspend fun sign(email: String, challenge: String, asker: BiometricAsker, title: String, cancel: String): String {
        val id = keyId(email) ?: throw BiometricFailure.Changed
        val signature = keys.signer(id)
        val unlocked = asker.ask(title, cancel, signature) ?: signature
        return try {
            unlocked.update(BiometricWire.message(challenge))
            BiometricWire.signature(unlocked.sign())
        } catch (failure: Exception) {
            throw BiometricFailure.Unavailable
        }
    }

    /** The enrolled set changed since the key was made: it goes, and its id is kept for the next set-up. */
    fun retire(email: String) {
        storedId(email)?.let(keys::deleteKey)
    }

    /** NetLet no longer holds the key (turned off elsewhere, or the account deleted): forgotten whole. */
    fun forget(email: String) {
        storedId(email)?.let(keys::deleteKey)
        val map = map().apply { remove(fold(email)) }
        prefs.edit().putString(MAP_KEY, map.toString()).apply()
    }

    /** "Not now" on the offer after signing in, kept so it is not asked again for this address. */
    fun decline(email: String) {
        prefs.edit().putStringSet(DECLINED_KEY, declinedSet() + fold(email)).apply()
    }

    fun declined(email: String): Boolean = fold(email) in declinedSet()

    private fun map(): JSONObject = runCatching { JSONObject(prefs.getString(MAP_KEY, null) ?: "{}") }.getOrElse { JSONObject() }

    private fun store(id: String, email: String) {
        prefs.edit().putString(MAP_KEY, map().put(fold(email), id).toString()).apply()
    }

    private fun undecline(email: String) {
        prefs.edit().putStringSet(DECLINED_KEY, declinedSet() - fold(email)).apply()
    }

    private fun declinedSet(): Set<String> = prefs.getStringSet(DECLINED_KEY, emptySet()).orEmpty().toSet()

    companion object {
        const val MAP_KEY = "netlet.faceIdKeys"
        const val DECLINED_KEY = "netlet.faceIdDeclined"
        /** The sign-in method chosen last, the iPhone's and the web's: "password", "code" or "biometric". */
        const val METHOD_KEY = "netlet.signInMethod"

        fun fold(email: String) = email.trim().lowercase()
    }
}
