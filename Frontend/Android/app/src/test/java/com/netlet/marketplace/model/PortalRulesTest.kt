package com.netlet.marketplace.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.core.Reference
import com.netlet.marketplace.ui.portal.waitingTiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The portal's permissions and menu, read from the exported `portal.json`
 * (`Shared/inventory/permissions.ts` and the web's `ADMIN_MENU`), so the app
 * offers a person exactly the pages the website does.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PortalRulesTest {
    private val rules = Reference.read(ApplicationProvider.getApplicationContext<Context>().assets).portal
    private val owner = SellerIdentity(kind = "vendor", userId = 5, vendorId = 2, role = "owner")
    private val staff = SellerIdentity(kind = "vendor", userId = 6, vendorId = 2, role = "staff")
    private val admin = SellerIdentity(kind = "admin", userId = 1)
    private val shopper = SellerIdentity(kind = "customer", userId = 9)

    @Test fun theRulesAreRead() {
        assertTrue("the menu has groups", rules.menu.size >= 4)
        assertEquals(listOf("preparing", "shipped", "delivered", "cancelled"), rules.nextStates("pending"))
        assertEquals(emptyList<String>(), rules.nextStates("returned"))
    }

    @Test fun aStoresPeopleReachTheirOwnStoreAtTheirRank() {
        assertTrue(rules.can(owner, "orders.manage", 2))
        assertFalse("another store is not theirs", rules.can(owner, "orders.manage", 3))
        assertFalse("NetLet's own pages are not a store's", rules.can(owner, "stores.view"))
        assertTrue(rules.can(staff, "orders.view", 2))
        assertFalse("staff move stock, not the catalogue", rules.can(staff, "product.edit", 2))
        assertFalse(rules.can(shopper, "orders.view"))
    }

    @Test fun anAdministratorReachesEverythingAndATeamMemberTheirAreas() {
        assertTrue(rules.can(admin, "stores.view"))
        assertTrue(rules.can(admin, "orders.manage", 99))
        val hr = admin.copy(team = TeamSeat(roleId = 3, slug = "hr", areas = listOf("team")))
        assertFalse("HR's role opens no orders", rules.can(hr, "orders.view"))
        assertFalse("devices are the owner's alone", rules.can(admin, "platform.devices"))
        assertTrue(rules.can(admin.copy(owner = true), "platform.devices"))
    }

    @Test fun theMenuOffersOnlyWhatThisPersonMayOpenAndTheAppDraws() {
        val hrefs = rules.menu(owner).flatMap { group -> group.links.map { it.href } }
        assertTrue("$hrefs", "/admin/orders" in hrefs)
        assertFalse("a page the app does not draw yet is not offered: $hrefs", "/admin/vendors" in hrefs)
        assertTrue("a shopper is offered nothing", rules.menu(shopper).isEmpty())
    }

    @Test fun aPortalAddressIsReadAsThePageItNames() {
        assertEquals(PortalPage.Home, PortalPage.parse("/admin"))
        assertEquals(PortalPage.Orders(view = "toDo", query = "NL 1", open = 43), PortalPage.parse("/admin/orders?view=toDo&q=NL+1&open=43"))
        assertEquals("a stage the desk has not got opens on every order", PortalPage.Orders(), PortalPage.parse("/admin/orders?view=bogus"))
        assertNull("a page the app does not draw yet", PortalPage.parse("/admin/payouts"))
    }

    @Test fun anOrderThatCameToNothingSaysWhatItWasPlacedAtStruck() {
        assertEquals(Money(31_000) to false, DeskStages.total(Money(31_000), Money(31_000)))
        assertEquals(Money(12_500) to true, DeskStages.total(Money(0), Money(12_500)))
        assertEquals("an order placed at nothing says nothing", Money(0) to false, DeskStages.total(Money(0), Money(0)))
    }

    @Test fun theShoppersNumberIsDialledAndReadOutAsAPhoneDoes() {
        assertEquals("96550001234", DeskStages.dialable("5000 1234"))
        assertEquals("+965 5000 1234", DeskStages.shown("96550001234"))
        assertNull(DeskStages.dialable("123"))
        assertNull(DeskStages.dialable(null))
    }

    @Test fun nothingWaitingIsNeverDrawn() {
        val tiles = waitingTiles(owner, PortalCounts(outOfStock = 0, lowStock = 2), mapOf("toDo" to 17, "toCollect" to 0), rules)
        assertEquals(listOf("admin.deskToDoTile", "admin.countLowStock"), tiles.map { it.label })
        assertEquals("/admin/orders?view=toDo", tiles.first().href)
    }
}
