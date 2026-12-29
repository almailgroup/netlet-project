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
        assertFalse("a page beyond this person's rank is not offered: $hrefs", "/admin/vendors" in hrefs)
        assertTrue("a shopper is offered nothing", rules.menu(shopper).isEmpty())
    }

    /** Every page the web's portal menu offers is drawn on Android now, so an administrator is offered all of it. */
    @Test fun everyPageOfThePortalsMenuIsDrawn() {
        val all = rules.menu.flatMap { group -> group.links.map { it.href } }
        assertTrue("the menu was read: $all", all.size >= 40)
        assertEquals("not drawn yet", emptyList<String>(), all.filter { PortalPage.parse(it) == null })
    }

    @Test fun aPortalAddressIsReadAsThePageItNames() {
        assertEquals(PortalPage.Home, PortalPage.parse("/admin"))
        assertEquals(PortalPage.Orders(view = "toDo", query = "NL 1", open = 43), PortalPage.parse("/admin/orders?view=toDo&q=NL+1&open=43"))
        assertEquals("a stage the desk has not got opens on every order", PortalPage.Orders(), PortalPage.parse("/admin/orders?view=bogus"))
        assertEquals(PortalPage.Couriers, PortalPage.parse("/admin/couriers"))
        assertNull("nor an address that names nothing", PortalPage.parse("/admin/nothing-here"))
        assertEquals(PortalPage.Products(vendorId = 2, query = "lamp"), PortalPage.parse("/admin/products?vendor=2&q=lamp"))
        assertEquals(PortalPage.Stock, PortalPage.parse("/admin/stock"))
        assertEquals(PortalPage.Editor(10), PortalPage.parse("/admin/products/10"))
        assertEquals(PortalPage.NewProduct(), PortalPage.parse("/admin/products/new"))
        assertEquals("in the store an administrator came from", PortalPage.NewProduct(vendorId = 2), PortalPage.parse("/admin/products/new?vendor=2"))
        assertNull("an id that cannot be one names nothing", PortalPage.parse("/admin/products/99999999999"))
        assertEquals(PortalPage.Returns(), PortalPage.parse("/admin/returns"))
        assertEquals("a search the portal's search pointed at", PortalPage.Returns(query = "NL-1"), PortalPage.parse("/admin/returns?q=NL-1"))
        assertEquals(PortalPage.Offers(), PortalPage.parse("/admin/offers"))
        assertEquals(PortalPage.Payouts, PortalPage.parse("/admin/payouts"))
        assertEquals("a notice about a cart opens on the carts", PortalPage.Offers(inCarts = true), PortalPage.parse("/admin/offers?view=carts"))
        assertEquals(PortalPage.Promotions(), PortalPage.parse("/admin/promotions"))
        assertEquals("a code the portal's search found", PortalPage.Promotions(query = "WELCOME"), PortalPage.parse("/admin/promotions?q=WELCOME"))
        assertEquals(PortalPage.Team, PortalPage.parse("/admin/team"))
        assertEquals(PortalPage.PaymentMethods, PortalPage.parse("/admin/payment-methods"))
        assertEquals(PortalPage.StoreDocuments, PortalPage.parse("/admin/store-documents"))
        assertEquals(PortalPage.Views, PortalPage.parse("/admin/views"))
        assertEquals(PortalPage.Bundles, PortalPage.parse("/admin/bundles"))
        assertEquals(PortalPage.FrontBanner, PortalPage.parse("/admin/home-banner"))
    }

    @Test fun theProductsAndStockPagesAreOfferedToAStoresOwner() {
        val hrefs = rules.menu(owner).flatMap { group -> group.links.map { it.href } }
        assertTrue("$hrefs", "/admin/products" in hrefs && "/admin/stock" in hrefs)
    }

    /** `stockState` in `Shared/commerce/dashboard.ts`, on its own cases. */
    @Test fun aShelfsStateIsTheServersRule() {
        assertEquals(ShelfState.OUT, ShelfState.of(stock = 0, reorderAt = 5, preorderStock = 0))
        assertEquals(ShelfState.PREORDER, ShelfState.of(stock = -1, reorderAt = null, preorderStock = 4))
        assertEquals(ShelfState.LOW, ShelfState.of(stock = 5, reorderAt = 5, preorderStock = 0))
        assertEquals(ShelfState.HEALTHY, ShelfState.of(stock = 6, reorderAt = 5, preorderStock = 0))
        assertEquals(ShelfState.HEALTHY, ShelfState.of(stock = 1, reorderAt = null, preorderStock = 0))
        assertEquals(listOf("out", "preorder", "low"), ShelfState.attention.map { it.key })
    }

    /** `daysOfCover` (dashboard.ts) and `reorderFor` (copilot.ts), on their own cases. */
    @Test fun aShelfsPaceAndSuggestedReorderAreTheServersArithmetic() {
        assertEquals(10, StockRules.daysOfCover(10, 28))
        assertEquals(3, StockRules.daysOfCover(3, 28))
        assertNull(StockRules.daysOfCover(10, 0))
        assertNull(StockRules.daysOfCover(0, 50))
        assertEquals(14, StockRules.reorderFor(28))
        assertEquals(1, StockRules.reorderFor(1))
        assertNull(StockRules.reorderFor(0))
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
        val withReturns = waitingTiles(owner, null, emptyMap(), rules, mapOf("returns" to 3))
        assertEquals(listOf(WaitingTileView("admin.returnsWaiting", 3, "/admin/returns")), withReturns.map { WaitingTileView(it.label, it.value, it.href) })
        assertEquals("no returns waiting, no tile", emptyList<String>(), waitingTiles(owner, null, emptyMap(), rules, mapOf("returns" to 0)).map { it.label })
    }

    /** Every desk Android draws that something can wait on has its tile, in the iPhone's order, and each opens its page. */
    @Test fun eachDeskThatCanWaitHasItsTileAndOpensIt() {
        val waiting = mapOf("offers" to 1, "claims" to 2, "returns" to 3, "warranty" to 4, "proposals" to 5, "bundlesAsked" to 6, "support" to 7)
        val tiles = waitingTiles(owner, null, emptyMap(), rules, waiting)
        assertEquals(
            listOf("admin.offersWaiting", "admin.claimsOpenTile", "admin.returnsWaiting", "warranty.waitingTile", "commission.waitingTile", "admin.bundlesAskedTile", "support.waitingTile"),
            tiles.map { it.label },
        )
        assertEquals(listOf(1, 2, 3, 4, 5, 6, 7), tiles.map { it.value })
        assertTrue("every tile opens a page the app draws", tiles.all { PortalPage.parse(it.href) != null })
    }

    private data class WaitingTileView(val label: String, val value: Int, val href: String)

    @Test fun theReturnsDeskIsOfferedToWhoeverHandlesReturns() {
        assertEquals(100, rules.returnDeskPage)
        assertTrue(rules.menu(owner).flatMap { it.links }.any { it.href == "/admin/returns" })
        assertFalse("a store's staff do not handle returns", rules.menu(staff).flatMap { it.links }.any { it.href == "/admin/returns" })
    }

    /** A store's price for a cart is below the listed one and above nothing, in whole fils (`acceptableStorePrice`). */
    @Test fun aStoresPriceForACartIsHeldToTheServersRule() {
        val listed = Money(8_750)
        assertTrue(CartInterestRules.acceptable("7.500", listed))
        assertTrue("Arabic-Indic digits are a price", CartInterestRules.acceptable("٧٫٥", listed))
        assertFalse("the listed price is not a special one", CartInterestRules.acceptable("8.750", listed))
        assertFalse(CartInterestRules.acceptable("9", listed))
        assertFalse(CartInterestRules.acceptable("0", listed))
        assertFalse("no more than three decimals", CartInterestRules.acceptable("7.5001", listed))
        assertFalse(CartInterestRules.acceptable("", listed))
        val waiting = waitingTiles(owner, null, emptyMap(), rules, mapOf("offers" to 2, "returns" to 1))
        assertEquals(listOf("admin.offersWaiting", "admin.returnsWaiting"), waiting.map { it.label })
    }

    /** When an order's money comes, said as the schedule reads it (`PayoutsDue`); no figure before the money exists. */
    @Test fun anOrdersPayoutIsSaidAsTheScheduleReadsIt() {
        fun due(state: String, owed: Long = 10_000, paid: Long = 0, sending: Long = 0, from: String = "2026-12-10", to: String = from, overdue: Boolean? = null) = PayoutDue(
            orderId = 1, reference = "NL-1", vendorId = 2, vendorName = "Acme", owed = Money(owed), paid = Money(paid), sending = Money(sending),
            due = PayoutDue.Due(state, PayoutDue.Window(from, to), overdue),
        )
        val day: (String) -> String = { it }
        assertEquals("admin.payoutSent", PayoutWords.dueState(due("due", paid = 10_000), day).key)
        assertEquals("admin.payoutBeingSent", PayoutWords.dueState(due("due", sending = 10_000), day).key)
        assertEquals("admin.payoutRefunded", PayoutWords.dueState(due("refunded"), day).key)
        assertEquals("a due order whose every line came back owes nothing", "admin.payoutNothingOwed", PayoutWords.dueState(due("due", owed = 0), day).key)
        assertEquals("admin.payoutUnpaid", PayoutWords.dueState(due("unpaid", owed = 0), day).key)
        assertFalse("no figure before the money exists", PayoutWords.owedIsKnown(due("unpaid", owed = 0)))
        assertEquals("admin.payoutHeld", PayoutWords.dueState(due("held"), day).key)
        assertEquals("admin.payoutDueOn", PayoutWords.dueState(due("due"), day).key)
        val between = PayoutWords.dueState(due("due", to = "2026-12-12"), day)
        assertEquals("admin.payoutDueBetween", between.key)
        assertEquals(mapOf("from" to "2026-12-10", "to" to "2026-12-12"), between.params)
        val late = PayoutWords.dueState(due("due", overdue = true), day)
        assertTrue(late.overdue && late.loud)
        assertEquals("danger", late.tone)
        assertEquals(14, rules.settlementCod)
        assertEquals(80, rules.maxBankReference)
    }

    /** `sellerProposal` and where a return is collected from, the server's own rules. */
    @Test fun aReturnsProposalAndCollectionAreReadAsTheServerMeansThem() {
        fun case(status: String, decline: String? = null, destination: String? = null) = ReturnCase(
            id = 1, reference = "NL-1", productTitle = "Lamp", lineTotal = Money(12_500), kind = "refund", reason = "other",
            status = status, declineReason = decline, createdAt = "2026-12-08T10:00:00.000Z",
            contactName = "Fahad", contactPhone = "+96555512345", addressLine = "Block 2, Street 5",
            destination = destination?.let { ReturnCase.Destination(it) },
        )
        assertEquals("approve", case("review").proposal)
        assertEquals("decline", case("review", decline = "Used").proposal)
        assertNull("only a request in review carries a proposal", case("declined", decline = "Used").proposal)
        assertEquals("\u2068Fahad\u2069 · \u2066+965 5551 2345\u2069 · \u2068Block 2, Street 5\u2069", case("approved").collectFrom)
        assertEquals("a line sent elsewhere is collected from there", "\u2068Fahad\u2069 · \u2066+965 5551 2345\u2069 · \u2068Office, Salmiya\u2069", case("approved", destination = "Office, Salmiya").collectFrom)
        assertEquals("returns.statusRequested", ReturnWords.status("requested"))
        assertEquals("warning", ReturnWords.tone("review"))
        assertEquals("returns.reasonOther", ReturnWords.reason("somethingNew"))
    }

    /** A return's money and what went back to the gift card and points are two figures; an answer from before the split is all money. */
    @Test fun aRefundSaysWhatWentBackWhere() {
        assertEquals(RefundSaid(Money(8_000), null), RefundSaid.of(Money(8_000), Money(0)))
        assertEquals(RefundSaid(null, Money(8_000)), RefundSaid.of(Money(0), Money(8_000)))
        assertEquals(RefundSaid(Money(3_000), Money(5_000)), RefundSaid.of(Money(3_000), Money(5_000)))
        assertEquals(RefundSaid(Money(10_000), null), RefundSaid.of(Money(10_000), null))
        fun notes(cash: Long, stored: Long) = ReturnBack(Money(cash), Money(stored)).deskNotes(Money(10_000)).map { it.first }
        assertEquals(emptyList<String>(), notes(10_000, 0))
        assertEquals(listOf("admin.returnsLessCode"), notes(8_000, 0))
        assertEquals(listOf("admin.returnsAllStored"), notes(0, 10_000))
        assertEquals(listOf("admin.returnsLessCode", "admin.returnsSplit"), notes(3_000, 5_000))
        assertEquals("rewards.reasonItemReturned", com.netlet.marketplace.ui.account.reasonKey("item_returned"))
    }

    /** `codeValueProblem` and `codeLimitProblem` in `Shared/commerce/vouchers.ts`, on their own cases. */
    @Test fun aCodesBoxesAreTheServersRules() {
        assertNull(CodeRules.valueProblem("percent", "10"))
        assertNull(CodeRules.valueProblem("percent", "100"))
        assertNull(CodeRules.valueProblem("percent", "12.5"))
        assertEquals("admin.codePercentTooHigh", CodeRules.valueProblem("percent", "150"))
        assertNull(CodeRules.valueProblem("fixed", "150"))
        assertEquals("admin.codeNeedValue", CodeRules.valueProblem("fixed", "0.000"))
        assertEquals("admin.codeNeedValue", CodeRules.valueProblem("fixed", "abc"))
        assertNull("Arabic-Indic digits are digits", CodeRules.valueProblem("percent", "\u0661\u0660"))
        assertNull(CodeRules.limitProblem("", CodeRules.MAX_CODE_REDEMPTIONS, optional = true))
        assertEquals("admin.codeLimitRange", CodeRules.limitProblem("", CodeRules.MAX_PER_SHOPPER, optional = false))
        assertEquals("admin.codeLimitRange", CodeRules.limitProblem("0", CodeRules.MAX_CODE_REDEMPTIONS, optional = true))
        assertEquals("admin.codeLimitRange", CodeRules.limitProblem((CodeRules.MAX_CODE_REDEMPTIONS + 1).toString(), CodeRules.MAX_CODE_REDEMPTIONS, optional = true))
        assertEquals("admin.codeLimitRange", CodeRules.limitProblem("500", CodeRules.MAX_PER_SHOPPER, optional = false))
        assertNull(CodeRules.limitProblem("5", CodeRules.MAX_PER_SHOPPER, optional = false))
        assertEquals("admin.codeNeedCode", CodeRules.codeProblem(" a "))
        assertEquals("admin.codeNeedMinSpend", CodeRules.minSpendProblem("five"))
        assertNull(CodeRules.minSpendProblem(""))
    }

    /** What a code covers is complete before it is sent: a store's code is never the whole order's, and products need a store and products. */
    @Test fun aCodesShapeIsComplete() {
        assertNull(CodeRules.shapeProblem("order", netlet = true, store = null, products = emptyList()))
        assertEquals("promotion.orderIsNetlet", CodeRules.shapeProblem("order", netlet = false, store = 2, products = emptyList()))
        assertEquals("promotion.needsStore", CodeRules.shapeProblem("store", netlet = true, store = null, products = emptyList()))
        assertEquals("promotion.needsProducts", CodeRules.shapeProblem("products", netlet = false, store = 2, products = emptyList()))
        assertNull(CodeRules.shapeProblem("products", netlet = false, store = 2, products = listOf(10)))
        assertEquals("10", CodeRules.trimmedRate("10.00"))
        assertEquals("12.5", CodeRules.trimmedRate("12.50"))
        assertEquals("the last moment of a Kuwaiti day is that day", "2026-12-31", CodeRules.kuwaitDay("2026-12-31T20:59:59.999Z"))
    }

    /** `cleanOnline` and `storeMethodsProblem` in `Shared/commerce/storePayments.ts`, on their own cases. */
    @Test fun aStoresWaysToPayAreTheServersRule() {
        assertEquals(listOf("knet", "card"), StorePay.clean(listOf("card", "cod", "card", "paypal", "knet")))
        assertEquals("storePay.needOne", StorePay.problem(false, emptyList()))
        assertEquals("storePay.needOne", StorePay.problem(false, listOf("bitcoin")))
        assertNull(StorePay.problem(true, emptyList()))
        assertNull(StorePay.problem(false, listOf("knet")))
        assertEquals(listOf("storePay.method.cod", "storePay.method.knet", "storePay.method.card", "storePay.method.apple_pay"), listOf("cod", "knet", "card", "apple_pay").map(StorePay::key))
        assertNull("no limit is allowed", StorePay.ceilingProblem(true, ""))
        assertNull("an Arabic keyboard's digits are digits", StorePay.ceilingProblem(true, "\u0662\u0665\u0660"))
        assertEquals("storePay.badCeiling", StorePay.ceilingProblem(true, "a lot"))
        assertNull("a limit is not asked about while cash is off", StorePay.ceilingProblem(false, "a lot"))
    }

    /** A file's size as people read one, the iPhone's `DocumentWords.size`. */
    @Test fun aFilesSizeIsSaidAsPeopleReadOne() {
        assertEquals("documents.sizeMb" to "1.3", FileSize.key(1_260_015))
        assertEquals("documents.sizeKb" to "934", FileSize.key(934_004))
        assertEquals("never nothing", "documents.sizeKb" to "1", FileSize.key(12))
    }

    /** What rides with a store's document: its words percent-encoded, so an Arabic name never rides raw in a header. */
    @Test fun aDocumentsHeadersCarryItsWordsSafely() {
        val desk = com.netlet.marketplace.net.DeskApi
        val headers = desk.documentHeaders("trade_licence", "رخصة 2026.pdf", " رخصة ", "2027-07-09", netletOnly = false)
        assertEquals("trade_licence", headers["X-NetLet-Document-Kind"])
        assertTrue(headers.getValue("X-NetLet-File-Name").all { it.code < 128 })
        assertEquals("رخصة 2026.pdf", java.net.URLDecoder.decode(headers.getValue("X-NetLet-File-Name"), "UTF-8"))
        assertEquals("%D8%B1%D8%AE%D8%B5%D8%A9", headers["X-NetLet-Document-Title"])
        assertEquals("2027-07-09", headers["X-NetLet-Document-Expires"])
        assertNull("a store never asks to keep a file from itself", headers["X-NetLet-Only"])
        assertEquals("1", desk.documentHeaders("other", "a.pdf", null, null, netletOnly = true)["X-NetLet-Only"])
        assertNull("a blank name is no name", desk.documentHeaders("other", "a.pdf", "  ", null, false)["X-NetLet-Document-Title"])
    }

    private fun viewsRow(id: Int, views: Int, demand: String, orders: Int = 0, units: Int = 0, title: String = "Lamp $id") =
        ViewsReport.ProductRow(productId = id, title = title, handle = "p-$id", views = views, visitors = views, orders = orders, units = units, demand = demand)

    /** `shareLabel`, `views.ts`'s figures and the iPhone's `ViewsFigures`, on their own cases. */
    @Test fun aViewsReportIsSaidAsTheWebSaysIt() {
        assertEquals("a part holding something is never 0%", "<1%", ViewsWords.share(0, some = true))
        assertEquals("0%", ViewsWords.share(0, some = false))
        assertEquals("42%", ViewsWords.share(42, some = true))
        assertEquals("12.5", ViewsWords.decimal(12.46))
        assertEquals("a whole one has no decimal", "12", ViewsWords.decimal(12.04))
        assertEquals("warning", ViewsWords.tone("notBuying"))
        assertEquals("neutral", ViewsWords.tone("unseen"))
        assertEquals("views.channelPhone", ViewsWords.channel("web_phone"))
        assertEquals("views.sourceOther", ViewsWords.source("guide"))
    }

    @Test fun aViewsReportsProductsAreOrderedAsChosen() {
        val rows = listOf(viewsRow(1, 500, "some", orders = 3), viewsRow(2, 90, "notBuying"), viewsRow(3, 300, "notBuying"), viewsRow(4, 0, "unseen"), viewsRow(5, 80, "strong", orders = 3, units = 6))
        assertEquals("as the server sent them", listOf(1, 2, 3, 4, 5), ViewsWords.sorted(rows, "views").map { it.productId })
        assertEquals("orders, then units, then views", listOf(5, 1, 3, 2, 4), ViewsWords.sorted(rows, "orders").map { it.productId })
        assertEquals("looked at and not bought first, most looked at first", listOf(3, 2, 1, 5, 4), ViewsWords.sorted(rows, "attention").map { it.productId })
    }

    @Test fun aViewsReportsSearchFindsEveryWordInEitherName() {
        val row = viewsRow(1, 10, "few", title = "Brass desk lamp").copy(titleAr = "مصباح نحاسي", vendorName = "Acme Home")
        assertTrue(ViewsWords.matches(row, "lamp BRASS"))
        assertTrue("its store's name", ViewsWords.matches(row, "acme"))
        assertTrue("its Arabic name", ViewsWords.matches(row, "مصباح"))
        assertFalse("every word must be found", ViewsWords.matches(row, "lamp chair"))
        assertTrue("nothing typed is everything", ViewsWords.matches(row, "  "))
    }

    /** The rate the period before is worked out as the server rounds it; nothing before means nothing to compare. */
    @Test fun aViewsReportsConversionChangeIsAgainstThePeriodBefore() {
        fun report(conversion: Double?, visitorsBefore: Int, ordersBefore: Int) = ViewsReport(
            totals = ViewsReport.Totals(
                views = ViewsReport.CountChange(100, 100), visitors = ViewsReport.CountChange(100, visitorsBefore), orders = ViewsReport.CountChange(3, ordersBefore),
            ),
            conversion = conversion,
        )
        assertEquals(50.0, ViewsWords.conversionChange(report(3.0, 100, 2))!!, 0.0001)
        assertNull("no visitors before", ViewsWords.conversionChange(report(3.0, 0, 0)))
        assertNull("no orders before", ViewsWords.conversionChange(report(3.0, 100, 0)))
        assertNull("no rate now", ViewsWords.conversionChange(report(null, 100, 2)))
    }

    /** A set's boxes, the server's own refusals (`saveBundle`), said in the order they are drawn. */
    @Test fun aSetsBoxesAreTheServersRules() {
        val separately = BundleRules.separately(listOf(com.netlet.marketplace.core.Money(22_000) to 1, com.netlet.marketplace.core.Money(6_250) to 2))
        assertEquals(34_500L, separately)
        assertEquals(listOf("name", "price", "items"), BundleRules.problems("", "", 0, 0).keys.toList())
        assertEquals("bundle.tooFew", BundleRules.problems("Set", "10.000", 1, 22_000)["items"])
        assertEquals("a set saves something or it is refused", "bundle.noSaving", BundleRules.problems("Set", "34.500", 2, separately)["price"])
        assertTrue(BundleRules.problems("Set", "30.000", 2, separately).isEmpty())
        assertTrue("an Arabic keyboard's figure", BundleRules.problems("Set", "٣٠٫٥", 2, separately).isEmpty())
        assertEquals("admin.bundleNeedPrice", BundleRules.problems("Set", "30.0001", 2, separately)["price"])
    }

    /** `bundleAnswerProblem`: a decline needs the store's words, and words have a length. */
    @Test fun aSetsAnswerIsTheServersRule() {
        assertNull(BundleRules.answerProblem("agreed", null, 500))
        assertEquals("bundle.declineNeedsNote", BundleRules.answerProblem("declined", "  ", 500))
        assertNull(BundleRules.answerProblem("declined", "The price is too low", 500))
        assertEquals("bundle.noteTooLong", BundleRules.answerProblem("agreed", "x".repeat(501), 500))
        assertEquals("the limit is portal.json's", 500, rules.bundleNoteMax)
    }

    /** `responseIssue`, rule for rule: a decline says why, a reply has a length once its spaces are folded, and carries no contact details. */
    @Test fun aWarrantyReplyIsTheServersRule() {
        assertEquals("warranty.needsReason", WarrantyWords.responseProblem(declining = true, words = " \n "))
        assertNull("accepting needs no words", WarrantyWords.responseProblem(declining = false, words = ""))
        assertNull(WarrantyWords.responseProblem(declining = true, words = "Water damage is not covered"))
        assertEquals("warranty.responseTooLong", WarrantyWords.responseProblem(declining = false, words = "a".repeat(601)))
        assertNull("spaces are folded before counting", WarrantyWords.responseProblem(declining = false, words = "a" + " ".repeat(800) + "b"))
        assertEquals("warranty.contactDetails", WarrantyWords.responseProblem(declining = false, words = "Call us on 9988 7766"))
        assertEquals("warranty.stageWaiting", WarrantyWords.stage("waiting"))
        assertEquals("navy", WarrantyWords.tone("returning"))
        assertEquals("warranty.deskReplace", WarrantyWords.remedy("replace"))
    }

    /** The warranty desk opens from the portal's search with its words. */
    @Test fun theWarrantyDeskIsAPortalPage() {
        assertEquals(PortalPage.Warranty(null), PortalPage.parse("/admin/warranty"))
        assertEquals(PortalPage.Warranty("NL-1"), PortalPage.parse("/admin/warranty?q=NL-1"))
    }

    /** `amountRefusal`, rule for rule: blank awards what was claimed; an award is an amount above nothing and at most the claim. */
    @Test fun aClaimsAwardIsTheServersAmountRule() {
        val claimed = Money(11_000)
        assertEquals(null to null, ClaimWords.award("  ", claimed))
        assertEquals("10.500" to null, ClaimWords.award("10.500", claimed))
        assertEquals("an Arabic keyboard's figure", "5" to null, ClaimWords.award("٥", claimed))
        assertEquals(null to "claims.badAmount", ClaimWords.award("ten", claimed))
        assertEquals(null to "claims.badAmount", ClaimWords.award("0", claimed))
        assertEquals("three decimals at most", null to "claims.badAmount", ClaimWords.award("1.0001", claimed))
        assertEquals(null to "claims.overValue", ClaimWords.award("11.001", claimed))
        assertEquals("admin.claimsFiledBy.seller", ClaimWords.filedBy("seller"))
        assertEquals("admin.claimsTabRejected", ClaimWords.status("rejected"))
        assertEquals("warning", ClaimWords.tone("open"))
    }

    /** The damage desk's address, and its limits read from portal.json. */
    @Test fun theClaimsDeskIsAPortalPage() {
        assertEquals(PortalPage.Claims, PortalPage.parse("/admin/claims"))
        assertEquals(100, rules.claimPage)
        assertEquals(2000, rules.maxClaimResponse)
        assertEquals("rules.json's window", 7, Reference.read(ApplicationProvider.getApplicationContext<Context>().assets).rules.orders.claimWindowDays)
    }

    /** The review queue's address, and each finding's words (the iPhone's `ReviewFlag.label`). */
    @Test fun theReviewQueueIsAPortalPage() {
        assertEquals(PortalPage.Review, PortalPage.parse("/admin/review"))
        assertEquals("admin.flagNoCategory", ReviewFlag("noCategory").label)
        assertEquals("admin.flagContactInText", ReviewFlag("contactInText", "serious").label)
        assertTrue(ReviewFlag("contactInText", "serious").serious)
        assertEquals("anything the rules do not name is a model's concern", "admin.flagModelConcern", ReviewFlag("misleading").label)
    }

    /** The commission desk's address, and a rate held to the server's `percentSchema` and `moneySchema`. */
    @Test fun theCommissionDeskIsAPortalPageAndItsRatesAreTheServers() {
        assertEquals(PortalPage.Commission, PortalPage.parse("/admin/commission"))
        assertEquals(null, CommissionWords.percentProblem(""))
        assertEquals(null, CommissionWords.percentProblem("8"))
        assertEquals(null, CommissionWords.percentProblem("7.5"))
        assertEquals(null, CommissionWords.percentProblem("100"))
        assertEquals("an Arabic keyboard's figure", null, CommissionWords.percentProblem("١٢٫٥"))
        assertEquals("commission.badPercent", CommissionWords.percentProblem("100.01"))
        assertEquals("commission.badPercent", CommissionWords.percentProblem("150"))
        assertEquals("two decimals at most", "commission.badPercent", CommissionWords.percentProblem("1.234"))
        assertEquals("commission.badPercent", CommissionWords.percentProblem("ten"))
        assertEquals(null, CommissionWords.fixedProblem(""))
        assertEquals(null, CommissionWords.fixedProblem("1.000"))
        assertEquals("commission.badFixed", CommissionWords.fixedProblem("1.0001"))
        assertEquals("commission.badFixed", CommissionWords.fixedProblem("-1"))
        assertEquals("8", CommissionWords.trimmedNumber("8.00"))
        assertEquals("7.5", CommissionWords.trimmedNumber("7.50"))
        assertEquals("commission.statusDeclined", CommissionWords.status("declined"))
        assertEquals("danger", CommissionWords.tone("declined"))
    }

    /** The help inbox's address and a conversation's, never a number that names nothing. */
    @Test fun theHelpInboxAndAConversationArePortalPages() {
        assertEquals(PortalPage.Support, PortalPage.parse("/admin/support"))
        assertEquals(PortalPage.SupportThread(12), PortalPage.parse("/admin/support/12"))
        assertEquals(null, PortalPage.parse("/admin/support/0"))
        assertEquals(null, PortalPage.parse("/admin/support/abc"))
        assertEquals(listOf("open", "waiting", "resolved", "all"), HelpDeskRules.filters)
    }

    /** The finance panel's address, and NetLet's cut as a share of the net, to one decimal, the iPhone's `takeRate`. */
    @Test fun theFinancePanelIsAPortalPageAndSaysItsTakeRate() {
        assertEquals(PortalPage.Finance, PortalPage.parse("/admin/finance"))
        fun totals(net: Long, commission: Long) = FinanceTotals(Money(net), Money(0), Money(net), Money(commission), Money(net - commission))
        assertEquals("11.9", totals(723_650, 86_312).takeRate)
        assertEquals("10", totals(100_000, 10_000).takeRate)
        assertEquals("nothing net, no rate", null, totals(0, 0).takeRate)
    }
}
