package com.netlet.marketplace.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.core.Reference
import com.netlet.marketplace.model.PortalMenuBadges.Queue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What waits behind each menu page, on the cases the website's
 * `menuBadges.test.ts` and the iPhone's `PortalMenuBadgesTests` hold.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PortalMenuBadgesTest {
    /** Every page of the web's menu, as `portal.json` exports it. */
    private val pages = Reference.read(ApplicationProvider.getApplicationContext<Context>().assets).portal
        .menu.flatMap { group -> group.links.map { it.href } }

    @Test fun aLinksPageHasNoViewAndNoPlace() {
        assertEquals("/admin/orders", PortalMenuBadges.pageOf("/admin/orders?view=toDo"))
        assertEquals("/admin/review", PortalMenuBadges.pageOf("/admin/review#catalogues"))
        assertEquals("/admin/fraud", PortalMenuBadges.pageOf("/admin/fraud?view=waiting#top"))
        assertEquals("/admin/stock", PortalMenuBadges.pageOf("/admin/stock/"))
        assertEquals("/admin", PortalMenuBadges.pageOf("/admin"))
    }

    @Test fun oneStoresPageIsUnderVendorsAndNeverAPageUnderTheOverview() {
        assertTrue("the exported menu has its pages", "/admin/orders" in pages && "/admin/vendors" in pages)
        assertEquals("/admin/vendors", PortalMenuBadges.menuPageFor("/admin/vendors/3", pages))
        assertEquals("/admin/vendors", PortalMenuBadges.menuPageFor("/admin/vendors", pages))
        // `/admin` is a link too; a page under another link must not fall to it.
        assertEquals("/admin/orders", PortalMenuBadges.menuPageFor("/admin/orders", pages))
        assertNull(PortalMenuBadges.menuPageFor("/admin/no-such-page", listOf("/admin/orders")))
        assertNull(PortalMenuBadges.menuPageFor("/admin/devices", listOf("/admin", "/admin/orders")))
        assertEquals("/admin", PortalMenuBadges.menuPageFor("/admin", listOf("/admin", "/admin/orders")))
    }

    @Test fun theQueuesOfOnePageAreAddedTogether() {
        val badges = PortalMenuBadges.badgesFor(
            listOf(
                Queue("/admin/orders?view=toDo", 5),
                Queue("/admin/orders?view=toCollect", 2),
                Queue("/admin/orders", 1),
                Queue("/admin/review", 4),
                Queue("/admin/review#catalogues", 3),
                Queue("/admin/vendors/3", 1),
                Queue("/admin/vendors", 2),
            ),
            pages,
        )
        assertEquals(8, badges["/admin/orders"])
        assertEquals(7, badges["/admin/review"])
        assertEquals(3, badges["/admin/vendors"])
    }

    @Test fun aStandingLevelAnEmptyQueueAndAPageNotInTheMenuAreLeftOut() {
        val badges = PortalMenuBadges.badgesFor(
            listOf(
                Queue("/admin/stock", 40, menu = false),
                Queue("/admin/returns", 0),
                Queue("/admin/devices", 2),
            ),
            pages.filter { it != "/admin/devices" },
        )
        assertTrue("nothing is badged: $badges", badges.isEmpty())
    }

    @Test fun aBadgeStaysABadge() {
        assertEquals("7", PortalMenuBadges.text(7))
        assertEquals("99", PortalMenuBadges.text(99))
        assertEquals("99+", PortalMenuBadges.text(100))
        assertEquals("99+", PortalMenuBadges.text(4210))
    }

    @Test fun theFoldedGroupsAreKeptAsThePhoneStoredThem() {
        assertTrue(PortalMenuBadges.parseFolded(null).isEmpty())
        assertTrue(PortalMenuBadges.parseFolded("").isEmpty())
        val folded = PortalMenuBadges.parseFolded("admin.navMoney, admin.navPlatform,")
        assertEquals(setOf("admin.navMoney", "admin.navPlatform"), folded)
        assertEquals("admin.navMoney,admin.navPlatform", PortalMenuBadges.serialiseFolded(folded))
        assertEquals(folded, PortalMenuBadges.parseFolded(PortalMenuBadges.serialiseFolded(folded)))
    }
}
