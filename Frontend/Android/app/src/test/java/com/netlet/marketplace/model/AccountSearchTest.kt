package com.netlet.marketplace.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.core.Phrasebook
import com.netlet.marketplace.core.Reference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The account's own search, on `Shared/commerce/accountSearch.test.ts`'s own
 * cases (the iPhone's `AccountSearchTests`), over the exported places and the
 * dictionary's words in both languages.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AccountSearchTest {
    private val assets = ApplicationProvider.getApplicationContext<Context>().assets
    private val reference = Reference.read(assets)
    private val words = Phrasebook.read(
        assets.open("dictionary.json").bufferedReader().use { it.readText() },
        assets.open("plurals.json").bufferedReader().use { it.readText() },
    )
    private val places = reference.rules.account.accountPlaces

    private fun ids(term: String, has: (String) -> Boolean = { true }) =
        AccountSearch.matching(reference.search, term, places, has) { key, language -> words.text(key, language) }.map { it.id }

    @Test fun theExportedPlacesArrive() {
        assertTrue(places.size >= 30)
        assertEquals(places.size, places.map { it.id }.toSet().size)
    }

    /* The password first, then Your profile, whose hint mentions it. */
    @Test fun aRowOfYourProfileIsFoundByItsOwnNameInEitherLanguage() {
        assertEquals(listOf("password", "profile"), ids("password"))
        assertEquals("password", ids("كلمة المرور").first())
        assertEquals(listOf("about"), ids("birthday"))
    }

    @Test fun whatAPageHoldsIsFoundByThePagesNameToo() {
        assertTrue(ids("profile").containsAll(listOf("profile", "name", "email", "phone", "password", "about", "photo", "deleteAccount")))
        assertEquals(listOf("wallet", "points"), ids("wallet"))
        assertEquals("cards", ids("payment methods").first())
        assertTrue("cards" in ids("saved cards"))
    }

    @Test fun aSectionIsFoundByTheWordsOfItsHint() {
        assertTrue("orders" in ids("track"))
        assertTrue("returns" in ids("refund"))
        assertEquals(emptyList<String>(), ids("reviews"))
        assertTrue("returns" in ids("returns"))
    }

    @Test fun aPartIsOfferedOnlyToAnAccountThatHasIt() {
        assertEquals(listOf("offers"), ids("price requests"))
        assertEquals(emptyList<String>(), ids("price requests") { it != "offers" })
        assertEquals(emptyList<String>(), ids("haptic") { it != "haptics" })
    }

    /* A cart line answers by its name in either language, its option, its set and its store — the web's `matches`. */
    @Test fun aCartLineAnswersByItsNamesItsOptionAndItsStore() {
        val line = CartItem(
            lineId = "1", variantId = "2", productHandle = "cushion-set", productTitle = "Cushion set", productTitleAr = "طقم وسائد",
            variantTitle = "Blue", unitPrice = com.netlet.marketplace.core.Money(4_000), quantity = 1, lineTotal = com.netlet.marketplace.core.Money(4_000),
            vendor = CartStore(1, "Acme Home", "أكمي هوم", "acme-home"),
        )
        for (term in listOf("cushion", "وسائد", "blue", "acme")) {
            assertTrue(term, com.netlet.marketplace.ui.cart.cartLineMatches(reference.search, line, term))
        }
        assertTrue(!com.netlet.marketplace.ui.cart.cartLineMatches(reference.search, line, "kettle"))
    }
}
