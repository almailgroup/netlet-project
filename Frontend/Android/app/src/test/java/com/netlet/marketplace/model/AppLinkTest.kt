package com.netlet.marketplace.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The page a link names, the iPhone's `Route.from(link:)` case for case. */
class AppLinkTest {
    private fun parse(link: String) = AppLink.parse(link) { it == "grocery" }

    @Test fun theTabsFirstScreens() {
        assertEquals(AppLink.Tab("home"), parse("/"))
        assertEquals(AppLink.Tab("cart"), parse("/cart"))
        assertEquals(AppLink.Tab("categories"), parse("/categories"))
        assertEquals(AppLink.Tab("profile"), parse("/account"))
        assertEquals(AppLink.Tab("deals"), parse("/category/all?offer=1"))
    }

    @Test fun theShopsPages() {
        assertEquals(AppLink.Product("smart-watch"), parse("/products/smart-watch"))
        assertEquals(AppLink.Department("electronics"), parse("/category/electronics"))
        assertEquals(AppLink.Department("electronics", "mobile-phones"), parse("/category/electronics?sub=mobile-phones"))
        assertEquals(AppLink.Department(null), parse("/category/all"))
        assertEquals(AppLink.Search("lamp"), parse("/category/electronics?q=lamp"))
        assertEquals(AppLink.Search("brass lamp"), parse("/search?q=brass%20lamp"))
        assertEquals(AppLink.Guides, parse("/guides"))
        assertEquals(AppLink.Guide("how-to-return-an-item"), parse("/guides/how-to-return-an-item"))
        assertEquals(AppLink.Saved(wishlists = true), parse("/saved?tab=wishlists"))
        assertEquals(AppLink.Saved(), parse("/saved"))
        assertEquals(AppLink.Saved(wishlists = true), parse("/account/wishlists"))
        assertEquals(AppLink.Brands, parse("/brands"))
        // The web's brand tile: everything of one brand, the name read back from its spelling in the address.
        assertEquals(AppLink.Brand("Acme Home"), parse("/category/all?brand=Acme%20Home"))
        assertEquals(AppLink.Department("electronics"), parse("/category/electronics?brand=Acme"))
        assertEquals(AppLink.Refurbished(), parse("/refurbished"))
        assertEquals(AppLink.Refurbished("electronics"), parse("https://netlet.net/refurbished/electronics"))
        assertEquals(AppLink.Refurbished(), AppLink.parse("/refurbished/grocery") { it == "grocery" })
        assertEquals(AppLink.Gifts, parse("/gifts"))
        assertEquals(AppLink.Gift("3Uw_z-D7MEV5zRx9dULTA3MyjvZLZnm9"), parse("https://netlet.net/gifts/3Uw_z-D7MEV5zRx9dULTA3MyjvZLZnm9"))
        assertEquals(AppLink.Occasion("back-to-school"), parse("/category/all?occasion=back-to-school"))
        assertEquals(AppLink.Stores, parse("/stores"))
        assertEquals(AppLink.Store("gadget-hub"), parse("/stores/gadget-hub"))
        assertEquals(AppLink.Store("acme"), parse("https://netlet.net/stores/acme?dept=Electronics"))
    }

    @Test fun aDepartmentTheShopDoesNotShowIsTheWholeShop() {
        assertEquals(AppLink.Department(null), parse("/category/grocery"))
    }

    @Test fun theAccountsPagesAndTheirOldAddresses() {
        assertEquals(AppLink.Order("NL-20261019-GNVRV"), parse("/account/orders?order=NL-20261019-GNVRV"))
        assertEquals(AppLink.Orders, parse("/account/orders"))
        assertEquals(AppLink.Returns, parse("/account/orders?view=returns"))
        assertEquals(AppLink.Profile, parse("/account/security"))
        assertEquals(AppLink.Wallet, parse("/account/rewards"))
        assertEquals(AppLink.PriceRequests, parse("/account/offers"))
        assertEquals(AppLink.Help, parse("/account/help"))
        assertEquals(AppLink.Notices, parse("/account/notifications"))
        assertEquals(AppLink.Portal("/admin"), parse("/account/selling"))
    }

    @Test fun theLegalPagesTheReturnsPolicyAndSelling() {
        assertEquals(AppLink.Legal("terms"), parse("/terms"))
        assertEquals(AppLink.Legal("privacy"), parse("/privacy"))
        assertEquals(AppLink.Legal("sellers"), parse("/seller-agreement"))
        assertEquals(AppLink.ReturnsPolicy, parse("/returns"))
        assertEquals(AppLink.Sell, parse("/sell"))
        assertEquals("the help centre is the web's /help", AppLink.HelpCentre, parse("/help"))
        assertEquals("Help from NetLet stays the account's", AppLink.Help, parse("/account/help"))
        assertEquals("the account's returns are still the shopper's list", AppLink.Returns, parse("/account/returns"))
    }

    @Test fun aLinkIsReadHoweverItIsWritten() {
        assertEquals(AppLink.Order("NL-20261019-GNVRV"), parse("netlet:///account/orders?order=NL-20261019-GNVRV"))
        assertEquals(AppLink.Guide("how-to-return-an-item"), parse("https://netlet.net/guides/how-to-return-an-item#top"))
        assertEquals(AppLink.Product("café"), parse("/products/caf%C3%A9"))
        assertEquals(AppLink.Search("a+b"), parse("/search?q=a+b"))
    }

    @Test fun thePortalKeepsItsAddressAndQuery() {
        assertEquals(AppLink.Portal("/admin/orders?view=toDo"), parse("/admin/orders?view=toDo"))
        assertEquals(AppLink.Portal("/admin"), parse("/admin/"))
    }

    @Test fun invoices() {
        assertEquals(AppLink.Invoice("INV-2026-000001"), parse("/invoices/INV-2026-000001"))
        assertEquals(AppLink.VerifyInvoice("INV-2026-000001", "AB12"), parse("/invoices/verify/INV-2026-000001?code=AB12"))
    }

    @Test fun paymentMethods() {
        assertEquals(AppLink.Payments, parse("/account/payments"))
    }

    @Test fun aLinkTheAppHasNoPageForGoesNowhere() {
        assertNull(parse("/stores/acme/reviews"))
        assertNull(parse("/account/unknown"))
        assertNull(parse("mailto:help@netlet.net"))
        assertNull(parse(""))
    }
}
