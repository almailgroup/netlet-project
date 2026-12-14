package com.netlet.marketplace.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.core.Reference
import com.netlet.marketplace.ui.portal.PortalSearchWords
import com.netlet.marketplace.ui.portal.searchPages
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The portal's search on Android: the rule `Shared/inventory/portalSearch.ts`
 * reads what was typed by, the kinds each person's search finds (read from the
 * exported `portal.json`, the answers the shared rule gives for the same
 * people), the menu's pages narrowed by the words, and the recorded answers.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PortalSearchTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val reference = Reference.read(context.assets)
    private val rules = reference.portal
    private val owner = SellerIdentity(kind = "vendor", userId = 5, vendorId = 2, role = "owner")
    private val staff = SellerIdentity(kind = "vendor", userId = 6, vendorId = 2, role = "staff")
    private val admin = SellerIdentity(kind = "admin", userId = 1)
    private val hr = admin.copy(team = TeamSeat(roleId = 3, slug = "hr", areas = listOf("team")))
    private val courier = SellerIdentity(kind = "courier", userId = 7, courierId = 1)

    @Test fun whatWasTypedIsReadAsTheSharedRuleReadsIt() {
        assertEquals("baby stroller", PortalSearchRules.term("  baby   stroller ", rules.searchMax))
        assertFalse(PortalSearchRules.asksServer("b", rules.searchMin, rules.searchMax))
        assertTrue(PortalSearchRules.asksServer("ba", rules.searchMin, rules.searchMax))
        assertFalse("spaces are not letters", PortalSearchRules.asksServer(" a ", rules.searchMin, rules.searchMax))
        assertTrue(PortalSearchRules.asksServer("عر", rules.searchMin, rules.searchMax))
        assertEquals("cut to the desks' length", rules.searchMax, PortalSearchRules.term("x".repeat(400), rules.searchMax).length)
    }

    @Test fun eachPersonSearchesTheKindsTheirRoleOpens() {
        assertEquals(listOf("product", "order", "return", "code"), rules.searchableKinds(owner))
        assertEquals(listOf("product", "order"), rules.searchableKinds(staff))
        assertEquals(listOf("product", "order", "store", "person", "return", "code"), rules.searchableKinds(admin))
        assertEquals(listOf("person"), rules.searchableKinds(hr))
        assertEquals(emptyList<String>(), rules.searchableKinds(courier))
    }

    @Test fun thePagesAreTheMenusNarrowedByEveryWordTyped() {
        val book = com.netlet.marketplace.core.Phrasebook.read(
            context.assets.open("dictionary.json").bufferedReader().readText(),
            context.assets.open("plurals.json").bufferedReader().readText(),
        )
        fun words(key: String) = book.text(key, com.netlet.marketplace.core.Language.EN)
        val fold = { text: String -> reference.search.fold(text) }
        val all = searchPages(owner, rules, "", ::words, fold)
        assertEquals("nothing typed is every page", rules.menu(owner).sumOf { it.links.size }, all.size)
        val stock = searchPages(owner, rules, "STOCK", ::words, fold).map { it.href }
        assertTrue("$stock", "/admin/stock" in stock)
        assertTrue("$stock", stock.all { words(rules.menu(owner).flatMap { it.links }.first { link -> link.href == it }.label).lowercase().contains("stock") })
        assertTrue("a page beyond this person's rank is never offered", searchPages(owner, rules, "stores", ::words, fold).none { it.href == "/admin/vendors" })
        assertTrue(searchPages(owner, rules, "zzqq", ::words, fold).isEmpty())
    }

    @Test fun theRecordedAnswersDecodeAndTheirStatusesHaveWords() {
        val json = Json { ignoreUnknownKeys = true }
        for (name in listOf("demo.portal.search.json", "demo.portal.search.admin.json")) {
            val text = context.assets.open(name).bufferedReader().readText()
            val data = json.parseToJsonElement(text).jsonObject["result"]!!.jsonObject["data"]!!.jsonObject["json"]!!
            val answer = json.decodeFromJsonElement(PortalSearchAnswer.serializer(), data)
            assertTrue(name, answer.sections.isNotEmpty())
            answer.sections.flatMap { it.hits }.forEach { hit ->
                assertTrue("${hit.path} opens a page the app draws", PortalPage.parse(hit.path) != null)
                if (hit.status != null) assertTrue("${hit.kind} ${hit.status} has words", PortalSearchWords.status(hit) != null)
            }
            answer.sections.forEach { assertTrue("${it.seeAll} opens a desk", PortalPage.parse(it.seeAll) != null) }
        }
    }
}
