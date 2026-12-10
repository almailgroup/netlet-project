package com.netlet.marketplace.core

import android.content.Context
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec

/** The Keystore's stand-in under the tests: ordinary P-256 keys in memory, signing with no prompt. */
class SoftBiometricKeys(var current: BiometricState = BiometricState.READY) : BiometricKeys {
    val pairs = mutableMapOf<String, KeyPair>()
    /** Set to make `signer` answer as a phone whose enrolled fingerprints or faces changed. */
    var changed = false

    override fun state() = current
    override fun hasKey(keyId: String) = keyId in pairs
    override fun makeKey(keyId: String): String {
        val pair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        pairs[keyId] = pair
        return BiometricWire.publicKey(pair.public as ECPublicKey)
    }
    override fun signer(keyId: String): Signature {
        if (changed) throw BiometricFailure.Changed
        val pair = pairs[keyId] ?: throw BiometricFailure.Changed
        return Signature.getInstance("SHA256withECDSA").apply { initSign(pair.private) }
    }
    override fun deleteKey(keyId: String) {
        pairs.remove(keyId)
    }
}

@RunWith(RobolectricTestRunner::class)
class BiometricsTest {
    private lateinit var keys: SoftBiometricKeys
    private lateinit var model: BiometricModel
    private val asker = BiometricAsker { _, _, signature -> signature }

    @Before fun setUp() {
        val prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("biometric-test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        keys = SoftBiometricKeys()
        model = BiometricModel(keys, prefs)
    }

    /** The server's own reading of a public half (`publicKeyFrom`): 65 bytes, 0x04, then X and Y. */
    private fun serverKey(base64: String): ECPublicKey {
        val bytes = Base64.decode(base64, Base64.DEFAULT)
        assertEquals(65, bytes.size)
        assertEquals(0x04.toByte(), bytes[0])
        val params = (KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair().public as ECPublicKey).params
        val point = ECPoint(BigInteger(1, bytes.copyOfRange(1, 33)), BigInteger(1, bytes.copyOfRange(33, 65)))
        return KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(point, params)) as ECPublicKey
    }

    /** The server's own check (`signatureValid`): SHA-256 ECDSA over `netlet-face-id:<challenge>`, DER, base64. */
    private fun serverVerifies(publicKey: String, challenge: String, signature: String): Boolean =
        Signature.getInstance("SHA256withECDSA").apply {
            initVerify(serverKey(publicKey))
            update("netlet-face-id:$challenge".toByteArray(Charsets.UTF_8))
        }.verify(Base64.decode(signature, Base64.DEFAULT))

    @Test fun aPublicHalfIsSixtyFiveBytesWhateverItsCoordinates() {
        // A coordinate whose top byte is zero comes out of `toByteArray` short; one with its top bit set, a byte long.
        var short = 0
        var long = 0
        repeat(1500) {
            val pair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
            val key = pair.public as ECPublicKey
            if (key.w.affineX.toByteArray().size < 32 || key.w.affineY.toByteArray().size < 32) short++
            if (key.w.affineX.toByteArray().size > 32 || key.w.affineY.toByteArray().size > 32) long++
            val read = serverKey(BiometricWire.publicKey(key))
            assertEquals(key.w, read.w)
        }
        assertTrue("no key had a short coordinate, so the padding went untried", short > 0)
        assertTrue("no key had a long coordinate", long > 0)
    }

    @Test fun aKeyIdIsTheServersShape() {
        repeat(200) { assertTrue(Regex("^[A-Za-z0-9_-]{22,64}$").matches(BiometricWire.newKeyId())) }
    }

    @Test fun turningOnRegistersTheKeyAndSigningIsWhatTheServerChecks() = runBlocking {
        var registered: Pair<String, String>? = null
        model.turnOn("Noura@Shop.test ", asker, "title", "cancel") { id, publicKey -> registered = id to publicKey }
        val (id, publicKey) = registered ?: error("nothing registered")
        assertEquals(id, model.keyId("noura@shop.test"))
        assertTrue(model.isOn("NOURA@shop.test"))
        val signature = model.sign("noura@shop.test", "the-challenge", asker, "title", "cancel")
        assertTrue(serverVerifies(publicKey, "the-challenge", signature))
        assertFalse(serverVerifies(publicKey, "another-challenge", signature))
    }

    @Test fun settingUpAgainKeepsTheIdAndReplacesTheKey() = runBlocking {
        val seen = mutableListOf<Pair<String, String>>()
        model.turnOn("noura@shop.test", asker, "t", "c") { id, key -> seen += id to key }
        model.turnOn("noura@shop.test", asker, "t", "c") { id, key -> seen += id to key }
        assertEquals(seen[0].first, seen[1].first)
        assertTrue(seen[0].second != seen[1].second)
    }

    @Test fun aRefusedRegistrationLeavesNoKey() = runBlocking {
        try {
            model.turnOn("noura@shop.test", asker, "t", "c") { _, _ -> throw IllegalStateException("refused") }
            fail("expected the refusal")
        } catch (expected: IllegalStateException) {
            // Said by the caller.
        }
        assertNull(model.keyId("noura@shop.test"))
        assertTrue(keys.pairs.isEmpty())
    }

    @Test fun aClosedPromptMakesNothing() = runBlocking {
        val closes = BiometricAsker { _, _, _ -> throw BiometricFailure.Cancelled }
        try {
            model.turnOn("noura@shop.test", closes, "t", "c") { _, _ -> fail("registered behind a closed prompt") }
            fail("expected Cancelled")
        } catch (expected: BiometricFailure.Cancelled) {
            // Nothing to say.
        }
        assertTrue(keys.pairs.isEmpty())
        assertFalse(model.isOn("noura@shop.test"))
    }

    @Test fun aPhoneWithNothingEnrolledIsNotSetUp() = runBlocking {
        keys.current = BiometricState.NOT_ENROLLED
        try {
            model.turnOn("noura@shop.test", asker, "t", "c") { _, _ -> fail("registered with nothing enrolled") }
            fail("expected Unavailable")
        } catch (expected: BiometricFailure.Unavailable) {
            // Said by the caller.
        }
    }

    @Test fun aChangedSetRetiresTheKeyButKeepsItsId() = runBlocking {
        model.turnOn("noura@shop.test", asker, "t", "c") { _, _ -> }
        val id = model.storedId("noura@shop.test")
        keys.changed = true
        try {
            model.sign("noura@shop.test", "c", asker, "t", "c")
            fail("expected Changed")
        } catch (expected: BiometricFailure.Changed) {
            model.retire("noura@shop.test")
        }
        assertNull(model.keyId("noura@shop.test"))
        assertEquals(id, model.storedId("noura@shop.test"))
    }

    @Test fun forgettingTakesTheKeyAndTheAddress() = runBlocking {
        model.turnOn("noura@shop.test", asker, "t", "c") { _, _ -> }
        model.forget("noura@shop.test")
        assertNull(model.storedId("noura@shop.test"))
        assertTrue(keys.pairs.isEmpty())
    }

    @Test fun signingWithNoKeyIsChanged() = runBlocking {
        try {
            model.sign("nobody@shop.test", "c", asker, "t", "c")
            fail("expected Changed")
        } catch (expected: BiometricFailure.Changed) {
            assertNotNull(expected)
        }
    }

    @Test fun notNowIsKeptPerAddressAndSettingUpClearsIt() = runBlocking {
        model.decline(" Noura@shop.test")
        assertTrue(model.declined("noura@SHOP.test"))
        assertFalse(model.declined("salem@shop.test"))
        model.turnOn("noura@shop.test", asker, "t", "c") { _, _ -> }
        assertFalse(model.declined("noura@shop.test"))
    }
}
