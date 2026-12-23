package com.netlet.marketplace.net

import android.content.Context
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import javax.crypto.KeyGenerator

/**
 * The session cookie is kept sealed (`CookieSeal`): the preferences file holds
 * nothing that signs anybody in, a cookie kept before sealing is read once and
 * written back sealed, and a value that will not open is dropped. Robolectric
 * has no Android Keystore, so a software key stands in for its key.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CookieSealTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val url = "https://netlet.net/api/trpc/auth.me".toHttpUrl()
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val seal = AesCookieSeal { key }
    private val secret = "eyJhbGciOiJIUzI1NiJ9.session-token-value"
    private val store get() = context.getSharedPreferences("netlet.cookies", Context.MODE_PRIVATE)

    private fun session(value: String = secret) = Cookie.Builder()
        .name("netlet_session").value(value).domain("netlet.net").path("/")
        .expiresAt(System.currentTimeMillis() + 86_400_000).httpOnly().secure().build()

    @Before fun empty() = store.edit().clear().commit().let { }

    @Test fun aSealedCookieOpensAndNothingInItIsReadable() {
        val sealed = seal.seal(session().toString())
        assertTrue(sealed.startsWith(CookieSeal.PREFIX))
        assertFalse(sealed.contains(secret))
        assertEquals(session().toString(), seal.open(sealed))
        // A fresh nonce each time, so two seals of one cookie never match.
        assertNotEquals(sealed, seal.seal(session().toString()))
    }

    @Test fun aValueTamperedWithOrUnderAnotherKeyWillNotOpen() {
        val sealed = seal.seal(session().toString())
        // One bit of the nonce, of the words or of the tag, turned in the bytes
        // and never in the letters: a base64 value's last letter can carry two
        // spare bits, so an A swapped for a B there was the same bytes spelled
        // another way, and this test failed once in sixteen runs.
        val body = Base64.decode(sealed.removePrefix(CookieSeal.PREFIX), Base64.NO_WRAP)
        for (place in body.indices) {
            val turned = body.copyOf().also { it[place] = (it[place].toInt() xor 1).toByte() }
            assertNull("byte $place", seal.open(CookieSeal.PREFIX + Base64.encodeToString(turned, Base64.NO_WRAP)))
        }
        val other = AesCookieSeal { KeyGenerator.getInstance("AES").apply { init(256) }.generateKey() }
        assertNull(other.open(sealed))
        assertNull(seal.open("v1:not-base64-!!"))
        assertNull(seal.open(session().toString()))
    }

    @Test fun theJarKeepsOnlySealedValuesAndReadsThemBack() {
        val jar = KeptCookies(context) { seal }
        jar.saveFromResponse(url, listOf(session()))
        val kept = store.getStringSet(url.host, emptySet()).orEmpty()
        assertEquals(1, kept.size)
        assertTrue(kept.all { CookieSeal.isSealed(it) })
        assertFalse(kept.any { it.contains(secret) })
        assertEquals(secret, KeptCookies(context) { seal }.loadForRequest(url).single().value)
        assertTrue(keptSession(context))
    }

    @Test fun aCookieKeptBeforeSealingIsReadOnceAndWrittenBackSealed() {
        store.edit().putStringSet(url.host, setOf(session().toString())).commit()
        val read = KeptCookies(context) { seal }.loadForRequest(url)
        assertEquals(secret, read.single().value)
        val kept = store.getStringSet(url.host, emptySet()).orEmpty()
        assertTrue(kept.single().let { CookieSeal.isSealed(it) && !it.contains(secret) })
    }

    @Test fun aValueThatWillNotOpenIsDroppedSoThePhoneIsSignedOut() {
        val other = AesCookieSeal { KeyGenerator.getInstance("AES").apply { init(256) }.generateKey() }
        store.edit().putStringSet(url.host, setOf(other.seal(session().toString()))).commit()
        assertTrue(KeptCookies(context) { seal }.loadForRequest(url).isEmpty())
        assertTrue(store.getStringSet(url.host, emptySet()).orEmpty().isEmpty())
    }

    @Test fun withNoKeystoreTheCookieIsKeptAsBefore() {
        val jar = KeptCookies(context) { null }
        jar.saveFromResponse(url, listOf(session()))
        assertEquals(secret, KeptCookies(context) { null }.loadForRequest(url).single().value)
        // Robolectric has no Keystore, which is what the app is given there.
        assertNull(KeystoreCookieSeal.orNull())
    }
}
