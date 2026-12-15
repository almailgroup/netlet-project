package com.netlet.marketplace.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.core.Reference
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The portal's dashboard on Android: the small rules `Shared/commerce/dashboard.ts`
 * holds (shares that add up to a hundred, "<1%"), how a change reads, who is
 * shown the dashboard, and the recorded answers a store and NetLet get.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DashboardTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val rules = Reference.read(context.assets).portal

    @Test fun sharesAddUpToAHundredAsTheSharedRuleSplitsThem() {
        // The shared test's own cases.
        assertEquals(listOf(34, 33, 33), DashboardRules.wholePercents(listOf(1L, 1L, 1L)))
        assertEquals(listOf(0, 0), DashboardRules.wholePercents(listOf(0L, 0L)))
        assertEquals(100, DashboardRules.wholePercents(listOf(2L, 1L)).sum())
        // The largest remainder takes the spare point, an earlier part a tie.
        assertEquals(listOf(67, 33), DashboardRules.wholePercents(listOf(2L, 1L)))
        assertEquals(listOf(50, 25, 25), DashboardRules.wholePercents(listOf(2L, 1L, 1L)))
        assertEquals(listOf(70, 20, 10, 0), DashboardRules.wholePercents(listOf(7L, 2L, 1L, 0L)))
        // Fils as big as a year's takings do not overflow.
        assertEquals(100, DashboardRules.wholePercents(listOf(4_651_500_000L, 1_000L, 3L)).sum())
    }

    @Test fun aPartThatHoldsSomethingIsNeverSaidAsNothing() {
        assertEquals("<1%", DashboardRules.shareLabel(0, some = true))
        assertEquals("0%", DashboardRules.shareLabel(0, some = false))
        assertEquals("12%", DashboardRules.shareLabel(12, some = true))
    }

    @Test fun aChangeReadsToOneDecimalAndAWholeNumberWithoutOne() {
        assertEquals("15.4", DashboardRules.changeShown(15.4))
        assertEquals("12", DashboardRules.changeShown(-12.0))
        assertEquals("3.5", DashboardRules.changeShown(3.46))
        assertEquals("0", DashboardRules.changeShown(0.04))
    }

    @Test fun onlyARankThatReadsTheMoneyIsShownTheDashboard() {
        val owner = SellerIdentity(kind = "vendor", userId = 5, vendorId = 2, role = "owner")
        val staff = owner.copy(role = "staff")
        val admin = SellerIdentity(kind = "admin", userId = 1)
        val hr = admin.copy(team = TeamSeat(roleId = 3, slug = "hr", areas = listOf("team")))
        val courier = SellerIdentity(kind = "courier", userId = 7, courierId = 1)
        assertTrue(rules.can(owner, "payouts.view", owner.ownVendor))
        assertTrue(rules.can(admin, "payouts.view", admin.ownVendor))
        assertFalse("a store's staff reads the shelf, not the money", rules.can(staff, "payouts.view", staff.ownVendor))
        assertFalse(rules.can(hr, "payouts.view", hr.ownVendor))
        assertFalse(rules.can(courier, "payouts.view", courier.ownVendor))
    }

    @Test fun theRecordedDashboardsDecode() {
        val json = Json { ignoreUnknownKeys = true }
        fun read(name: String): PortalDashboard {
            val text = context.assets.open(name).bufferedReader().readText()
            val data = json.parseToJsonElement(text).jsonObject["result"]!!.jsonObject["data"]!!.jsonObject["json"]!!
            return json.decodeFromJsonElement(PortalDashboard.serializer(), data)
        }
        val store = read("demo.inventory.dashboard.json")
        assertEquals(30, store.range)
        assertEquals(30, store.days.size)
        assertEquals(30, store.previousDays.size)
        assertEquals(7, store.forecast.size)
        assertEquals(4_651_500L, store.totals.sales.current.fils)
        assertEquals(15.4, store.totals.sales.change!!, 0.0001)
        assertEquals(149, store.totals.orders.current)
        assertEquals("a store is not shown who joined NetLet", null, store.newAccounts)
        assertEquals(10, store.stock.total)
        assertEquals("Smart watch", store.top.first().title)
        assertEquals(51.1, store.top.first().percent, 0.0001)
        assertEquals(100, store.departments.sumOf { it.percent })

        val netlet = read("demo.inventory.dashboard.admin.json")
        assertNotNull(netlet.newAccounts)
        assertTrue(netlet.newAccounts!!.isNotEmpty())
        assertEquals(14, netlet.stock.total)
        assertFalse(netlet.truncated)
        // Each department the recording names is one the app has words for, or none.
        val departments = Reference.read(context.assets).departments.map { it.slug }
        netlet.departments.forEach { entry -> assertTrue("${entry.slug}", entry.other == true || entry.slug == null || entry.slug in departments) }
        assertNull(netlet.departments.firstOrNull { it.other == true })
    }
}
