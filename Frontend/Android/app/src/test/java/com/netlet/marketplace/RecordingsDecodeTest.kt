package com.netlet.marketplace

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.net.AccountApi
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.net.MoreAccountApi
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Reference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import com.netlet.marketplace.net.HttpResponse
import com.netlet.marketplace.net.Procedure
import com.netlet.marketplace.net.TrpcClient
import com.netlet.marketplace.net.DemoTransport
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Every recording off a real NetLet server that the Android app reads,
 * decoded by the app's own models — the contract test the iPhone app's
 * `FixtureDecodingTests` is: a model written from memory rather than from
 * what the server sends fails here, not on a phone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RecordingsDecodeTest {
    private val client = TrpcClient("https://netlet.net", DemoTransport(ApplicationProvider.getApplicationContext<Context>().assets))

    private fun <O> decode(procedure: Procedure<*, O>, file: String = "demo.${procedure.path}.json"): O {
        val body = ApplicationProvider.getApplicationContext<Context>().assets.open(file).bufferedReader().use { it.readText() }
        return client.decode(HttpResponse(200, body), procedure.output)
    }

    /** What to do first: the next step is the first neither done nor waiting, and every page a step opens is one the app draws. */
    @Test fun whatToDoFirstDecodes() {
        val store = decode(com.netlet.marketplace.net.PortalApi.launchList, "demo.inventory.launch.fresh.json")
        assertEquals("store", store.audience)
        assertEquals(listOf("addProduct", "goLive", "documents"), store.steps.map { it.key })
        assertEquals("a product waiting on NetLet is not asked for again", "documents", store.next?.key)
        val netlet = decode(com.netlet.marketplace.net.PortalApi.launchList, "demo.inventory.launch.opening.json")
        assertEquals("firstProduct", netlet.next?.key)
        assertEquals(2, netlet.doneCount)
        assertTrue("email is set up outside NetLet", !netlet.steps.last().opens)
        for (step in store.steps + netlet.steps) if (step.href != null) assertTrue("${step.key} opens ${step.href}, which the app does not draw", step.opens)
        val done = store.copy(steps = store.steps.map { it.copy(done = true) })
        assertTrue(!done.isLeft && done.next == null)
    }

    @Test fun theShopsRecordingsDecode() {
        val products = decode(Api.productList)
        assertTrue("products", products.isNotEmpty())
        decode(Api.productList, "demo.commerce.products.list.soldout.json")
        decode(Api.productList, "demo.commerce.products.list.refurbished.json")
        assertTrue("product", decode(Api.product) != null)
        val related = decode(Api.related)
        assertEquals("a product's related ones are the server's own answer", listOf("342", "341", "348", "346"), related.map { it.id })
        assertTrue(related.all { it.subcategory == "phones" })
        assertTrue("counts", decode(Api.departmentCounts).isNotEmpty())
        decode(Api.subcategoryCounts)
        assertTrue("stores", decode(Api.stores).isNotEmpty())
        assertTrue("stores selling", decode(Api.storesSelling).isNotEmpty())
        val store = decode(Api.store)!!
        assertTrue("a store's page", store.products.isNotEmpty() && store.reviews.isNotEmpty() && store.store.delivery.fee != null)
        val search = decode(Api.search)
        assertTrue("search", search.products.isNotEmpty() && search.stores.orEmpty().isNotEmpty())
        assertTrue("cart", decode(Api.cart)?.items?.isNotEmpty() == true)
        decode(Api.createCart)
        decode(Api.addToCart)
        decode(Api.updateCart)
        decode(Api.cart, "demo.commerce.cart.get.taxed.json")
    }

    @Test fun aParcelOnTheRoadDecodes() {
        assertTrue("nothing on the road", decode(com.netlet.marketplace.net.AfterSalesApi.tracking).isEmpty())
        val parcel = decode(com.netlet.marketplace.net.AfterSalesApi.tracking, "demo.orders.tracking.ontheway.json").single()
        assertTrue(parcel.courierName == "Swift Delivery" && parcel.driver != null && parcel.door != null)
        assertTrue(parcel.eta?.kind == "band" && parcel.eta?.low == 15 && parcel.eta?.high == 20)
    }

    /** Where the account is signed in, recorded off the local server: this phone first, and ending one and the rest. */
    @Test fun whereTheAccountIsSignedInDecodes() {
        val list = decode(AccountApi.sessions)
        assertTrue(list.ready)
        assertEquals(3, list.sessions.size)
        assertTrue(list.sessions[0].current)
        assertEquals(1, list.sessions.count { it.current })
        assertEquals("NetLet app on iPhone", list.sessions[0].device)
        assertTrue(list.sessions.any { it.device == "Chrome on Windows" })
        assertTrue(com.netlet.marketplace.ui.account.onPhone("Safari on iPhone"))
        assertTrue(!com.netlet.marketplace.ui.account.onPhone("Chrome on Windows"))
        assertTrue(!com.netlet.marketplace.ui.account.onPhone(null))
        val ended = decode(AccountApi.endSession)
        assertTrue(ended.ended && !ended.signedOut)
        assertEquals(1, decode(AccountApi.endOtherSessions).ended)
    }

    @Test fun theAccountsRecordingsDecode() {
        assertTrue("guest", decode(AccountApi.me) == null)
        assertTrue("shopper", decode(AccountApi.me, "demo.auth.me.shopper.json")?.email != null)
        decode(AccountApi.me, "demo.auth.me.phone.json")
        decode(AccountApi.signupOptions)
        // A pin's address, and an address saved with its pin.
        val place = decode(Api.placeAt)!!
        assertEquals("hawalli", place.governorate)
        assertEquals("Rumaithiya", place.parts.area)
        assertTrue("pin kept", decode(AccountApi.addAddress).pin != null)
        decode(AccountApi.signIn)
        decode(AccountApi.register)
        decode(AccountApi.verifyEmail)
        decode(AccountApi.codeStart)
        decode(AccountApi.codeSignIn)
        decode(AccountApi.updateProfile)
        assertTrue("addresses", decode(AccountApi.addresses).isNotEmpty())
        assertTrue("orders", decode(AccountApi.orders).rows.isNotEmpty())
        for (variant in listOf("", ".pending", ".ontheway", ".payable", ".claimed", ".taxed")) {
            assertTrue("order$variant", decode(AccountApi.order, "demo.orders.get$variant.json")?.lines?.isNotEmpty() == true)
        }
        decode(AccountApi.placeOrder)
    }

    @Test fun theRestOfTheAccountsRecordingsDecode() {
        assertTrue("saved", decode(MoreAccountApi.saved).isNotEmpty())
        assertTrue("by ids", decode(MoreAccountApi.productsByIds).isNotEmpty())
        val notices = decode(MoreAccountApi.notices)
        assertTrue("notices", notices.entries.isNotEmpty())
        // A param with an Arabic twin reads it on the Arabic page, and the twin is never a param of its own.
        val offer = notices.entries.first { it.messageKey == "notice.offerAnswered" }
        assertEquals("Acme Electronics", offer.params(Language.EN)["store"])
        assertEquals("أكمي للإلكترونيات", offer.params(Language.AR)["store"])
        assertTrue("no twin", "storeAr" !in offer.params(Language.AR))
        decode(MoreAccountApi.markRead)
        assertEquals(2, decode(MoreAccountApi.unread))
        decode(MoreAccountApi.updateName)
        decode(MoreAccountApi.details, "demo.customer.details.get.shopper.json")
        decode(MoreAccountApi.details, "demo.customer.details.get.phone.json")
        decode(MoreAccountApi.saveDetails)
    }

    @Test fun theWishlistsPointsAndSwitchesRecordingsDecode() {
        assertTrue("lists", decode(com.netlet.marketplace.net.WishApi.mine).isNotEmpty())
        assertTrue("list", decode(com.netlet.marketplace.net.WishApi.get).items.isNotEmpty())
        assertTrue("wished", decode(com.netlet.marketplace.net.WishApi.wishedIds).isNotEmpty())
        val points = decode(com.netlet.marketplace.net.WishApi.rewards)
        assertEquals(7200, points.balance)
        assertTrue("entries", points.entries.isNotEmpty())
        decode(com.netlet.marketplace.net.WishApi.noticeSwitches, "demo.customer.notifications.list.json")
        decode(com.netlet.marketplace.net.WishApi.channels)
        decode(com.netlet.marketplace.net.WishApi.email)
    }

    /** Every points reason is said in words the dictionary has, in both languages. */
    @Test fun everyPointsReasonHasItsWords() {
        val assets = ApplicationProvider.getApplicationContext<Context>().assets
        val book = com.netlet.marketplace.core.Phrasebook.read(
            assets.open("dictionary.json").bufferedReader().use { it.readText() },
            assets.open("plurals.json").bufferedReader().use { it.readText() },
        )
        for ((reason, key) in com.netlet.marketplace.ui.account.REASON_LABEL) {
            for (language in Language.entries) assertTrue("$reason in ${language.code}", book.text(key, language) != key)
        }
    }

    @Test fun theAfterSalesRecordingsDecode() {
        val pending = decode(AccountApi.order, "demo.orders.get.pending.json")!!
        assertEquals(true, pending.cancel?.cancellable)
        assertTrue("steps", pending.steps?.parcels?.isNotEmpty() == true)
        val delivered = decode(AccountApi.order)!!
        assertEquals(false, delivered.cancel?.cancellable)
        assertEquals(true, delivered.lines.first().returnState?.returnable)
        assertTrue("returns", decode(com.netlet.marketplace.net.AfterSalesApi.myReturns).isNotEmpty())
        assertEquals(2, decode(com.netlet.marketplace.net.AfterSalesApi.buyAgain).added)
    }

    /** An order line says whether it may be rated, and carries the shopper's own review whole, so editing starts from it. */
    @Test fun theReviewFieldsDecode() {
        val delivered = decode(AccountApi.order)!!
        assertTrue("may rate", delivered.lines.first().mayRate)
        val reviewed = decode(AccountApi.order, "demo.orders.get.claimed.json")!!
        val line = reviewed.lines.first()
        val review = line.review!!
        assertEquals(5, review.rating)
        assertEquals("published", review.state)
        assertEquals(1, review.photos.size)
        assertEquals(false, line.mayRate)
    }

    /** A review always sends its photos, an empty set included: on an edit, leaving them out would mean "no change". */
    @Test fun aReviewAlwaysSendsItsPhotos() {
        val request = client.request(com.netlet.marketplace.net.ReviewApi.edit, com.netlet.marketplace.net.ReviewApi.Edit(5, 4, null, null, emptyList()))
        assertTrue(request.body.orEmpty(), request.body.orEmpty().contains("\"photos\":[]"))
        assertTrue(request.body.orEmpty(), !request.body.orEmpty().contains("title"))
    }

    /** Frequently bought's list and suggestions decode, and each item's state is read from today's product. */
    @Test fun theFrequentRecordingsDecode() {
        val list = decode(com.netlet.marketplace.net.FrequentApi.list)
        assertTrue("ready", list.ready)
        val first = list.items.first()
        assertEquals(com.netlet.marketplace.model.FrequentRules.State.READY, com.netlet.marketplace.model.FrequentRules.state(first.product, first.variantId))
        assertEquals(com.netlet.marketplace.model.FrequentRules.State.GONE, com.netlet.marketplace.model.FrequentRules.state(first.product, "999999"))
        assertEquals(com.netlet.marketplace.model.FrequentRules.State.GONE, com.netlet.marketplace.model.FrequentRules.state(null, first.variantId))
        val soldOut = decode(com.netlet.marketplace.net.Api.productList, "demo.commerce.products.list.soldout.json").flatMap { product -> product.variants.filter { !it.availableForSale }.map { product to it } }.first()
        assertEquals(com.netlet.marketplace.model.FrequentRules.State.SOLD_OUT, com.netlet.marketplace.model.FrequentRules.state(soldOut.first, soldOut.second.id))
        assertTrue("suggestions", decode(com.netlet.marketplace.net.FrequentApi.suggestions).isNotEmpty())
    }

    /** A product's reviews decode with their summary, and every one is a verified purchase. */
    @Test fun theProfileSecurityRecordingsDecode() {
        assertTrue(decode(com.netlet.marketplace.net.SecurityApi.ways).password)
        assertTrue(decode(com.netlet.marketplace.net.SecurityApi.ways, "demo.auth.myProviders.phone.json").noPassword)
        assertEquals(1250, decode(com.netlet.marketplace.net.SecurityApi.deletionCheck).points)
        decode(com.netlet.marketplace.net.SecurityApi.resetWithCode)
        // A code typed on an Arabic keyboard is the same six digits.
        assertEquals("123456", com.netlet.marketplace.net.SecurityApi.codeDigits("١٢٣ ٤٥٦"))
        assertEquals("123456", com.netlet.marketplace.net.SecurityApi.codeDigits("12-34-56"))
    }

    @Test fun theFollowRecordingsDecode() {
        assertEquals(listOf("216"), decode(com.netlet.marketplace.net.FollowApi.list).filter { it.backInStock }.map { it.productId })
        decode(com.netlet.marketplace.net.FollowApi.reach)
        assertEquals(0, decode(com.netlet.marketplace.net.FollowApi.demand))
        assertTrue(decode(com.netlet.marketplace.net.FrequentProductApi.forProduct).ready)
    }

    @Test fun theSubscribeAndSaveRecordingsDecode() {
        val mine = decode(com.netlet.marketplace.net.SubscriptionsApi.mine, "demo.subscriptions.mine.subscribing.json")
        assertEquals(listOf("paused", "active"), mine.map { it.status })
        assertTrue(mine.first().priceRose)
        assertEquals(listOf("acceptPrice", "cancel"), mine.first().actions)
        assertTrue(Regex("^\\d{4}-\\d{2}-\\d{2}").containsMatchIn(decode(com.netlet.marketplace.net.SubscriptionsApi.create, "demo.subscriptions.create.subscribing.json").nextRunOn))
        val product = decode(com.netlet.marketplace.net.Api.product, "demo.commerce.products.byHandle.subscribing.json")
        assertEquals(10.0, product?.subscription?.savingPercent ?: 0.0, 0.0)
        assertEquals(true, decode(com.netlet.marketplace.net.FeaturesApi.states, "demo.features.states.subscribing.json")["subscriptions"])
        // The change goes as the server's discriminated union.
        assertEquals("""{"id":2,"change":{"action":"acceptPrice","price":"27.900"}}""", com.netlet.marketplace.net.SubscriptionsApi.changeInput(2, "acceptPrice", "27.900").toString())
    }

    /** A weekly plan whose second run left the eggs out at a higher price, and a paused one-off, recorded off a local server. */
    @Test fun theAutoPurchaseRecordingsDecode() {
        val mine = decode(com.netlet.marketplace.net.AutoPurchaseApi.mine)
        assertTrue(mine.ready)
        assertEquals("cod", mine.payment)
        assertEquals(2, mine.plans.size)
        val weekly = mine.plans.first { it.cadence == "weekly" }
        assertEquals("Weekly groceries", weekly.name)
        assertEquals("active", weekly.status)
        assertEquals(9, weekly.runHour)
        assertTrue(weekly.nextRunAt != null)
        assertEquals(3, weekly.items.size)
        val eggs = weekly.items.first { it.leftOut != null }
        assertEquals("priceRose", eggs.leftOut)
        assertTrue(eggs.priceNow!! > eggs.priceCeiling)
        assertTrue(weekly.runs.any { it.outcome == "partial" && it.skipped.firstOrNull()?.reason == "priceRose" && it.orderReference != null })
        assertEquals("بيض بلدي ٣٠ حبة", weekly.leftOutTitle(weekly.runs.first().skipped.first(), arabic = true))
        val once = mine.plans.first { it.cadence == "once" }
        assertEquals(null, once.name)
        assertEquals("paused", once.status)
        assertEquals("byShopper", once.pausedReason)
        assertEquals("تمر مجدول ١ كغ", once.items.first().shownTitle(arabic = true))
        assertTrue(decode(com.netlet.marketplace.net.AutoPurchaseApi.create).id > 0)
        assertTrue(decode(com.netlet.marketplace.net.AutoPurchaseApi.add).added)
        assertEquals(8, decode(com.netlet.marketplace.net.AutoPurchaseApi.defaults).addressId)
    }

    /** A change goes as the server's discriminated union: the repeat under its server name, a cleared name as null. */
    @Test fun anAutoPurchaseChangeIsSentAsTheServerReadsIt() {
        val api = com.netlet.marketplace.net.AutoPurchaseApi
        fun body(request: com.netlet.marketplace.net.HttpRequest) = kotlinx.serialization.json.Json.parseToJsonElement(request.body!!).toString()
        assertEquals(
            """{"json":{"id":4,"change":{"action":"schedule","repeat":"weekly","day":"2026-12-17","hour":8}}}""",
            body(client.request(api.change, api.planInput(4, com.netlet.marketplace.net.AutoPurchaseApi.PlanChange.Schedule("weekly", "2026-12-17", 8)))),
        )
        assertEquals(
            """{"json":{"id":4,"change":{"action":"rename","name":null}}}""",
            body(client.request(api.change, api.planInput(4, com.netlet.marketplace.net.AutoPurchaseApi.PlanChange.Rename(null)))),
        )
        assertEquals(
            """{"json":{"id":9,"change":{"action":"acceptPrice","price":"2.250"}}}""",
            body(client.request(api.changeItem, api.itemInput(9, com.netlet.marketplace.net.AutoPurchaseApi.ItemChange.AcceptPrice("2.250")))),
        )
        val made = body(client.request(api.create, com.netlet.marketplace.net.AutoPurchaseApi.Create(cadence = "monthly", day = "2026-12-31", hour = 9, addressId = 2, items = listOf(com.netlet.marketplace.net.AutoPurchaseApi.Item(35, 1, "0.450")))))
        assertTrue(made, made.contains("\"repeat\":\"monthly\""))
        assertTrue(made, !made.contains("cadence"))
        assertTrue("no name is left out, the server's way to have none", !made.contains("\"name\""))
    }

    /** The affiliate programme: a member's page with its sales, the products paying extra, and somebody not yet in. */
    @Test fun theAffiliateRecordingsDecode() {
        val api = com.netlet.marketplace.net.AffiliateApi
        val member = decode(api.mine)!!
        assertEquals("active", member.status)
        assertEquals("NLAAAC", member.code)
        assertTrue(member.sales.isNotEmpty())
        assertEquals(member.earnedPoints - member.reversedPoints, member.netEarned)
        assertEquals(com.netlet.marketplace.model.MemberCode("NLAAAC", true), decode(api.code))
        val recorded = decode(api.mine, "demo.affiliates.mine.member.json")!!
        assertTrue(recorded.code.startsWith("NL"))
        val extra = decode(api.products, "demo.affiliates.products.member.json")!!
        assertEquals(1, extra.rows.size)
        assertEquals("laptop-stand", extra.rows.first().handle)
        assertEquals("2.00", extra.rows.first().percent)
        assertEquals(null, decode(api.mine, "demo.affiliates.mine.joining.json"))
        assertEquals(com.netlet.marketplace.model.MemberCode(null, false), decode(api.code, "demo.affiliates.code.joining.json"))
        assertEquals(true, decode(com.netlet.marketplace.net.FeaturesApi.states, "demo.features.states.joining.json")["affiliates"])
    }

    /** A member's Share carries their code; anybody else's is the plain address. */
    @Test fun aProductLinkCarriesTheMembersCode() {
        assertEquals("/products/smart-watch?ref=NLAAAC", com.netlet.marketplace.model.ReferralLink.productPath("smart-watch", "NLAAAC"))
        assertEquals("/products/smart-watch", com.netlet.marketplace.model.ReferralLink.productPath("smart-watch", null))
        assertEquals("/products/smart-watch", com.netlet.marketplace.model.ReferralLink.productPath("smart-watch", ""))
        assertEquals("/products/a%20b%2Fc?ref=NLAAAC", com.netlet.marketplace.model.ReferralLink.productPath("a b/c", "NLAAAC"))
    }

    @Test fun thePriceRequestRecordingsDecode() {
        val asked = decode(com.netlet.marketplace.net.OffersApi.list)
        assertTrue(asked.isNotEmpty())
        val first = asked.first()
        assertEquals("offered", first.state)
        assertEquals(8_000L, first.offeredPrice?.fils)
        assertEquals(null, first.variantLabel)
        assertEquals(1, decode(com.netlet.marketplace.net.OffersApi.mine)?.id)
        assertEquals(listOf(2), decode(com.netlet.marketplace.net.OffersApi.openOn))
        assertTrue(decode(com.netlet.marketplace.net.FeaturesApi.states)["priceOffers"] == true)
    }

    /** The history reads back in the phone's own order, newest first, and leaves out what the shop no longer answers for. */
    @Test fun theHistoryReadsBackInThePhonesOrder() {
        val found = decode(com.netlet.marketplace.net.MoreAccountApi.productsByIds)
        val shown = com.netlet.marketplace.ui.account.historyInOrder(listOf("8", "gone", "216", "10"), found)
        assertEquals(listOf("8", "216", "10"), shown.map { it.id })
    }

    @Test fun theProductReviewsRecordingDecodes() {
        val page = decode(com.netlet.marketplace.net.ReviewApi.forProduct)
        assertEquals(1, page.total)
        assertEquals(1, page.summary?.count)
        assertEquals(1, page.summary?.distribution?.get("5"))
        assertTrue(page.items.first().verifiedPurchase)
    }

    /** Buy again's cart is nullable, not optional: a shopper with no bag yet sends `"cartId":null`, which the server needs. */
    @Test fun buyAgainSendsANullCart() {
        val request = client.request(com.netlet.marketplace.net.AfterSalesApi.buyAgain, com.netlet.marketplace.net.AfterSalesApi.buyAgainInput("NL-1", null))
        assertTrue(request.body.orEmpty(), request.body.orEmpty().contains("\"cartId\":null"))
    }

    /** Every return reason and status is said in words the dictionary has, in both languages. */
    @Test fun everyReturnReasonAndStatusHasItsWords() {
        val assets = ApplicationProvider.getApplicationContext<Context>().assets
        val book = com.netlet.marketplace.core.Phrasebook.read(
            assets.open("dictionary.json").bufferedReader().use { it.readText() },
            assets.open("plurals.json").bufferedReader().use { it.readText() },
        )
        val keys = com.netlet.marketplace.net.AfterSalesApi.REASONS.map { "returns.reason" + it.replaceFirstChar { c -> c.uppercase() } } +
            listOf("requested", "review", "approved", "declined", "collected", "refunded", "exchanged", "cancelled").map { "returns.status" + it.replaceFirstChar { c -> c.uppercase() } }
        for (key in keys) for (language in Language.entries) assertTrue("$key in ${language.code}", book.text(key, language) != key)
    }

    @Test fun theSupportRecordingsDecode() {
        assertTrue("conversations", decode(com.netlet.marketplace.net.SupportApi.mine).isNotEmpty())
        val thread = decode(com.netlet.marketplace.net.SupportApi.thread)
        val automatic = thread.messages.first { it.author == "automatic" }
        assertEquals("NL-20261002-3WQ6P", automatic.answer!!.first().words["reference"])
        assertEquals("96550808606", decode(com.netlet.marketplace.net.SupportApi.channels).phone)
    }

    /** The returns desk, the iPhone's recording of finished requests and Android's of open ones. */
    /**
     * The orders desk's rows say what is in each order: the first items by
     * the names the order froze, with how many past one, and the name it
     * goes to. A row from a server before the preview is the reference alone.
     */
    @Test fun aDeskRowSaysWhatIsInTheOrder() {
        val page = decode(com.netlet.marketplace.net.PortalApi.deskOrders)
        val first = page.rows.first()
        assertEquals("NL-20261020-8BG3E", first.reference)
        assertEquals(listOf("Linen shirt", "Wireless earbuds"), first.preview?.map { it.title })
        assertEquals(listOf(1, 1), first.preview?.map { it.quantity })
        assertEquals(0, first.moreItems)
        assertEquals(2, first.units)
        assertEquals("Fahad", first.deliverTo)
        assertEquals(1, first.morePictured)
        val line = first.itemsLine(more = { "+$it more" }, join = { it.joinToString(", ") })
        assertEquals("\u2068Linen shirt\u2069, \u2068Wireless earbuds\u2069", line)

        val last = page.rows.last()
        assertNull("a row with no preview draws no items line", last.preview)
        assertNull(last.itemsLine(more = { "+$it more" }, join = { it.joinToString(", ") }))
        assertEquals(0, last.morePictured)

        // A count past one is said, left to right, and the rest as "+N more".
        val many = first.copy(
            preview = listOf(
                com.netlet.marketplace.model.DeskOrder.Item("قميص كتان", 3),
                com.netlet.marketplace.model.DeskOrder.Item("Wireless earbuds", 1),
            ),
            moreItems = 4,
        )
        assertEquals(
            "\u2068قميص كتان\u2069 \u2066×3\u2069, \u2068Wireless earbuds\u2069, +4 more",
            many.itemsLine(more = { "+$it more" }, join = { it.joinToString(", ") }),
        )
        assertEquals(5, many.morePictured)
    }

    @Test fun theReturnsDesksRecordingsDecode() {
        val desk = com.netlet.marketplace.net.DeskApi
        assertTrue(decode(desk.returns).all { it.actions.isEmpty() })
        val open = decode(desk.returns, "demo.returns.list.shopper.json")
        assertEquals(listOf("requested", "approved", "collected", "refunded"), open.map { it.status })
        assertEquals(listOf("approve", "decline"), open.first().actions)
        assertTrue(open.first().aiSummary != null)
        assertEquals(0, decode(desk.returnsWaiting))
        assertEquals(false, decode(desk.returnReadAvailable))
    }

    /** The review queue: four listings waiting, what the checks found in each, and a decision's answer. */
    @Test fun theReviewQueuesRecordingsDecode() {
        val waiting = decode(com.netlet.marketplace.net.PortalApi.products, "demo.inventory.products.list.review.json")
        assertEquals(4, waiting.total)
        assertEquals(listOf(24, 4, 21, 9), waiting.rows.map { it.id })
        assertTrue(waiting.rows.all { it.status == "pending_review" && it.updatedAt != null })
        val flags = decode(com.netlet.marketplace.net.ListingReviewApi.flags, "demo.inventory.products.flags.admin.json")
        assertEquals(listOf("noCategory", "thinDescription"), flags.first { it.productId == 24 }.flags.map { it.finding })
        assertTrue(decode(com.netlet.marketplace.net.ListingReviewApi.modelAvailable).available)
        decode(com.netlet.marketplace.net.ListingReviewApi.decide)
    }

    /** The commission desk: one proposal waiting against what the store is charged now, every store's rate, and both answers. */
    @Test fun theCommissionDesksRecordingsDecode() {
        val desk = com.netlet.marketplace.net.CommissionDeskApi
        val waiting = decode(desk.proposals).rows.single()
        assertEquals("Acme Electronics", waiting.vendorName)
        assertEquals("8.00", waiting.percent)
        assertEquals("10.00", waiting.current.percent)
        assertEquals("1.000", waiting.current.fixed)
        val stores = decode(desk.stores).rows
        assertEquals("أكمي للإلكترونيات", stores.first().nameAr)
        assertEquals(null, stores.first { it.name == "Dar Home" }.commissionFixed)
        val declined = decode(desk.decide)
        assertEquals("declined", declined.status)
        assertTrue(declined.decisionNote!!.isNotBlank())
        decode(desk.setStoreRate)
    }

    /** NetLet's help desk: the inbox, a conversation with its automatic answer as keys, and the answers to its acts. */
    @Test fun theHelpDesksRecordingsDecode() {
        val desk = com.netlet.marketplace.net.HelpDeskApi
        val inbox = decode(desk.inbox)
        assertTrue(inbox.rows.first().unread)
        assertEquals("NL-20261002-3WQ6P", inbox.rows.first { it.id == 5 }.orderReference)
        val thread = decode(desk.thread)
        assertEquals("Noura Al-Sabah", thread.shopperName)
        assertEquals(listOf("shopper", "automatic", "staff", "shopper"), thread.messages.map { it.author })
        assertEquals("support.answerOrderStatus", thread.messages[1].answer!!.first().key)
        assertEquals(false, decode(desk.draftAvailable))
        assertEquals("unavailable", decode(desk.draft).kind)
        decode(desk.reply)
        decode(desk.resolve)
        assertEquals(12, decode(desk.waiting, "demo.support.waiting.json"))
        val counts = com.netlet.marketplace.net.DeskApi
        assertEquals(1, decode(counts.warrantyWaiting))
        assertEquals(0, decode(counts.claimsOpen))
        assertEquals(1, decode(counts.bundlesWaiting).count)
        assertEquals(1, decode(com.netlet.marketplace.net.CommissionDeskApi.waiting))
    }

    /**
     * Invoices: the document with its sellers, lines and check code, a taxed
     * one with each line's tax, NetLet's list with its credit notes, the
     * public check, the order's documents — and the data file written from it.
     */
    @Test fun theInvoicesRecordingsDecode() {
        val api = com.netlet.marketplace.net.InvoiceApi
        val record = decode(api.get)
        assertEquals("INV-2026-000002", record.document.number)
        assertEquals("NJXXRZ7GE8", record.verifyCode)
        assertTrue("its seller and lines", record.document.sellers.firstOrNull()?.lines?.isNotEmpty() == true)
        val taxed = decode(api.get, "demo.invoices.get.taxed.json")
        assertTrue("the taxed one says its tax", taxed.document.tax != null && taxed.document.sellers.flatMap { it.lines }.all { it.tax != null })
        val list = decode(api.list)
        assertTrue("invoices and credit notes", list.rows.any { it.isCredit } && list.rows.any { !it.isCredit })
        assertEquals(list.rows.size, list.total)
        assertTrue("checked", decode(api.verify)?.number == "INV-2026-000002")
        assertEquals("the order's invoice", "INV-2026-000002", decode(AccountApi.order)?.documents?.singleOrNull()?.number)
        val verify = com.netlet.marketplace.model.InvoiceWording.verifyUrl("https://netlet.net", record.document.number, record.verifyCode)
        val data = kotlinx.serialization.json.Json.parseToJsonElement(com.netlet.marketplace.ui.account.InvoiceData.json(record, verify)) as kotlinx.serialization.json.JsonObject
        assertEquals("\"INV-2026-000002\"", data["number"].toString())
        assertEquals("\"NJXXRZ7GE8\"", (data["verification"] as kotlinx.serialization.json.JsonObject)["code"].toString())
        assertEquals("\"26.250\"", data["total"].toString())
    }

    /** The audit trail: a page of acts with its count, a guide's status that moved, and what the sellers changed. */
    @Test fun theAuditTrailsRecordingsDecode() {
        val api = com.netlet.marketplace.net.AuditApi
        val page = decode(api.page)
        assertTrue("acts", page.rows.isNotEmpty() && page.total >= page.rows.size)
        assertEquals("a guide's status that moved", "status", page.rows.first { it.action == "guide.setStatus" }.change?.first)
        val changes = decode(api.sellerChanges)
        assertEquals(1, changes.unseen)
        assertEquals("owner", changes.rows.single().actorRole)
        decode(api.markSeen)
    }

    /** The switchboard: every switch with why one that is on may show nothing, the numbers set without a deploy, and both answers. */
    @Test fun theSwitchboardsRecordingsDecode() {
        val api = com.netlet.marketplace.net.FeatureApi
        val switches = decode(api.list)
        assertTrue("switches", switches.size > 10 && switches.any { it.why != null })
        val settings = decode(api.settings)
        assertEquals("14", settings.first { it.key == "returns.windowDays" }.value)
        assertTrue("a window in days", settings.first { it.key == "returns.windowDays" }.isDays)
        decode(api.set)
        decode(api.setSetting)
    }

    /** The standing orders desk: Subscribe & Save's counts and run, Auto purchase's with when the scheduler last called. */
    @Test fun theStandingOrdersDesksRecordingsDecode() {
        val api = com.netlet.marketplace.net.StandingDeskApi
        assertEquals(false, decode(api.subscriptions).scheduled)
        decode(api.runSubscriptions)
        val auto = decode(api.autoPurchases)
        assertTrue("open, with a tick", auto.ready && auto.lastTick != null)
        decode(api.runAutoPurchases)
    }

    /** People: five accounts, the store's owner a member of it, and the four presses' answers. */
    @Test fun thePeopleDesksRecordingsDecode() {
        val api = com.netlet.marketplace.net.PeopleApi
        val page = decode(api.list)
        assertEquals(5, page.total)
        assertEquals("Noura Al-Sabah", page.rows.first { it.id == 2 }.shownName)
        assertEquals("owner", page.rows.first { it.email == "vendor@acme.test" }.vendors.single().role)
        assertEquals("admin", page.rows.first { it.id == 1 }.role)
        decode(api.setAdmin)
        decode(api.addToStore)
        decode(api.removeFromStore)
        decode(api.setGrant)
    }

    /** Membership: the report, the terms with a price in points, NetLet's grants with one to end, and the four presses' answers. */
    @Test fun theMembershipDesksRecordingsDecode() {
        val api = com.netlet.marketplace.net.MembershipDeskApi
        assertEquals(0L, decode(api.report).waived.fils)
        assertEquals(2500, decode(api.terms, "demo.membership.terms.points.json").pointsPerMonth)
        val grants = decode(api.list, "demo.membership.list.admin.json")
        assertEquals(2, grants.counts?.all)
        assertEquals("ended", grants.rows.first { it.id == 1 }.state())
        assertTrue("one can be ended", grants.rows.any { it.endable() })
        assertEquals("2027-03-09T09:00:00.000Z", decode(api.grant).endsAt)
        decode(api.end)
        decode(api.setTerms)
        assertEquals(2500, decode(api.setPointsPrice).pointsPerMonth)
    }

    /** Affiliates: three members, one waiting from before joining was instant, the states counted, and an update's answer. */
    @Test fun theAffiliatesDesksRecordingsDecode() {
        val api = com.netlet.marketplace.net.AffiliateDeskApi
        val page = decode(api.list)
        assertEquals(3, page.total)
        assertEquals(mapOf("pending" to 1, "active" to 2, "suspended" to 0), page.counts)
        assertEquals("pending", page.rows.first { it.code == "NLAAAF" }.status)
        assertEquals(750L, page.rows.first { it.code == "NLAAAD" }.earned.fils)
        assertEquals(listOf("", "active", "suspended", "pending"), com.netlet.marketplace.model.AffiliateDeskWords.views(page.counts, ""))
        assertEquals(listOf("", "active", "suspended"), com.netlet.marketplace.model.AffiliateDeskWords.views(mapOf("pending" to 0), ""))
        assertEquals("20", com.netlet.marketplace.model.AffiliateDeskWords.ceiling(20.0))
        assertEquals("12.5", com.netlet.marketplace.model.AffiliateDeskWords.ceiling(12.5))
        decode(api.update)
    }

    /** Fraud watch: a review waiting with its photo, the newest reviews judged, no referrals yet, each order's risk, and the two presses' answers. */
    @Test fun theFraudDesksRecordingsDecode() {
        val api = com.netlet.marketplace.net.FraudApi
        val waiting = decode(api.waiting)
        assertEquals("photos", waiting.items.single().reason)
        assertEquals(1, decode(api.waitingCount))
        val reviews = decode(api.reviewWatch)
        assertEquals("newAccountReview", reviews.single().flags.single().signal)
        assertTrue(decode(api.referralWatch).isEmpty())
        val risk = decode(api.orderRisk)
        assertEquals("watch", risk.first { it.orderId == 41 }.risk)
        assertEquals("268.750", com.netlet.marketplace.model.FraudWords.written(risk.first { it.orderId == 41 }.flags.single().detail.getValue("total")))
        decode(api.seen)
        decode(api.setHidden)
    }

    /** The applications desk: the iPhone's one application and NetLet's own with papers waiting, and each answer. */
    @Test fun theApplicationsDesksRecordingsDecode() {
        val api = com.netlet.marketplace.net.ApplicationsApi
        assertEquals("submitted", decode(api.list).rows.single().status)
        val page = decode(api.list, "demo.inventory.applications.list.admin.json")
        val row = page.rows.single()
        assertEquals(2, row.documentsWaiting)
        assertEquals("8.00", row.proposedCommissionPercent)
        assertEquals(1, page.counts?.get("submitted"))
        assertTrue(decode(api.documents).isNotEmpty())
        val documents = decode(api.documents, "demo.inventory.applications.documents.admin.json")
        val licence = com.netlet.marketplace.model.ApplicationDesk.current("trade_licence", documents)!!
        assertEquals("pending", licence.latest.status)
        assertEquals("accepted", licence.replacing?.status)
        assertEquals(1, decode(api.waiting, "demo.inventory.applications.waiting.admin.json"))
        assertEquals("accepted", decode(api.reviewDocument))
        decode(api.requestMore)
        decode(api.reject)
    }

    /** The help centre: answers to an issue (one asking which item), a return and a conversation handed to a person, an order found by its number, a change's quote. */
    @Test fun theHelpCentresRecordingsDecode() {
        val api = com.netlet.marketplace.net.SelfHelpApi
        val damaged = decode(api.selfHelp)
        assertEquals("return", damaged.offers.single().kind)
        assertEquals(listOf("refund", "exchange"), damaged.offers.single().returnKinds)
        val picking = decode(api.selfHelp, "demo.support.selfHelp.picking.json")
        assertTrue("asks which item first", picking.picksItem)
        val late = decode(api.selfHelp, "demo.support.selfHelp.late.json")
        assertEquals(listOf("open", "cancelOrder"), late.offers.map { it.kind })
        assertEquals("help.late.onTime", late.say.first().key)
        assertEquals("Thu 10 Dec", late.say.first().words["date"])
        assertEquals("approved", decode(com.netlet.marketplace.net.AfterSalesApi.requestReturn).status)
        assertTrue(decode(api.open).id > 0)
        val found = decode(api.lookupOrder)!!
        assertEquals("NL-20261019-GNVRV", found.reference)
        assertTrue(found.lines.isNotEmpty())
        val quote = decode(api.changeQuote)
        assertTrue("less is owed once an item comes out", quote.owedAfter < quote.owedBefore)
        decode(api.change)
        val help = Reference.read(ApplicationProvider.getApplicationContext<Context>().assets).help
        assertEquals(listOf("orders", "delivery", "returns", "account", "selling"), help.groups.map { it.id })
        assertEquals("/returns", help.groups.flatMap { it.entries }.first { it.id == "returns" }.link?.href)
    }

    /** The applicant's side: an application handed back for more papers, its papers and the contract, and each answer. */
    @Test fun theApplicantsRecordingsDecode() {
        val api = com.netlet.marketplace.net.ApplicationsApi
        val mine = decode(api.mine, "demo.inventory.applications.mine.applicant.json")!!
        assertEquals("more_needed", mine.status)
        assertEquals("Souq Spices", mine.storeName)
        val papers = decode(api.myDocuments, "demo.inventory.applications.myDocuments.applicant.json")
        assertTrue("NetLet's contract is among them", papers.any { it.kind == "contract" })
        assertEquals("pending", com.netlet.marketplace.model.ApplicationDesk.current("trade_licence", papers)?.latest?.status)
        decode(api.save)
        decode(api.removeDocument)
        val body = ApplicationProvider.getApplicationContext<Context>().assets.open("demo.applications.documents.json").bufferedReader().use { it.readText() }
        val uploaded = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
            .decodeFromString(com.netlet.marketplace.model.ApplicationDocument.serializer(), body)
        assertEquals("trade_licence", uploaded.kind)
        assertTrue(decode(com.netlet.marketplace.net.Api.returnPolicy).returnWindowDays > 0)
        decode(com.netlet.marketplace.net.Api.mapProviders)
    }

    /** The stores desk: the list with its counts, one store's page with its figures, its warnings and the delivery companies. */
    @Test fun theStoresDesksRecordingsDecode() {
        val list = decode(com.netlet.marketplace.net.StoresApi.list)
        assertEquals(6, list.counts["all"])
        assertTrue(list.rows.any { it.slug == "acme" && (it.productCount ?: 0) > 0 })
        val store = decode(com.netlet.marketplace.net.StoreApi.get)!!
        assertEquals("acme", store.slug)
        assertEquals(99, store.stats.products)
        assertTrue(store.missing.isEmpty() || store.missing.all { it.startsWith("admin.") })
        val warnings = decode(com.netlet.marketplace.net.StoreApi.warnings)
        assertEquals("Bluetooth speaker", warnings.rows.first().productTitle)
        assertTrue(decode(com.netlet.marketplace.net.StoreApi.deliveryCompanies).isNotEmpty())
    }

    /** Fulfilled by NetLet: the centre, what can be sent, what is held, the shipments, the pick list and the charges. */
    @Test fun theFulfilmentDesksRecordingsDecode() {
        val api = com.netlet.marketplace.net.FulfilmentApi
        assertTrue(decode(api.open))
        assertEquals("0.250", decode(api.centres).single().packFeePerUnit)
        assertTrue(decode(api.sendable).any { it.preorderStock > 0 })
        assertEquals(35, decode(api.held).rows.single().stock)
        val shipments = decode(api.shipments)
        assertTrue(shipments.rows.any { it.status == "announced" && it.lines.isNotEmpty() })
        assertEquals("NL-20261004-YF4QB", decode(api.pickList).orders.first().reference)
        assertTrue(decode(api.charges).rows.isEmpty())
    }

    /** Paid placements: the bookings (a banner among them, with its permit) and the calendar a store books from. */
    @Test fun thePlacementsDesksRecordingsDecode() {
        val api = com.netlet.marketplace.net.PlacementsApi
        val bookings = decode(api.list)
        assertTrue(bookings.rows.isNotEmpty())
        val banner = bookings.rows.first { it.slot == "home_banner" }.banner
        assertEquals("valid", banner?.permit)
        assertTrue(banner?.imageUrl?.startsWith("/media/") == true)
        val calendar = decode(api.calendar)
        assertEquals("2026-10-26", calendar.today)
        assertEquals(4, calendar.capacity)
        assertTrue(calendar.days.size > 60)
    }

    /** Sponsored products: each side's requests, their steps and buttons, the quote and what waits. */
    @Test fun theSponsoredDesksRecordingsDecode() {
        val api = com.netlet.marketplace.net.SponsorApi
        val store = decode(api.list)
        assertTrue(store.ready)
        assertEquals(store.counts.all, store.rows.size)
        assertEquals("SP-17", store.rows.first().transferReference)
        assertTrue(store.rows.any { it.state == "payment" && it.actions.sendTransfer })
        assertTrue(store.transfer?.iban?.startsWith("KW") == true)
        val netlet = decode(api.list, "demo.sponsor.list.admin.json")
        assertTrue(netlet.rows.any { it.state == "review" && it.actions.approve })
        assertTrue(netlet.rows.any { it.state == "sent" && it.actions.confirmPayment })
        assertTrue(decode(api.quote).cost.isNotEmpty())
        decode(api.waiting)
    }

    /** The subcategories' pictures: what is kept, and whether a model can draw. */
    @Test fun theSubcategoryPicturesRecordingsDecode() {
        assertEquals(emptyMap<String, String>(), decode(com.netlet.marketplace.net.SubcategoryPictureApi.list))
        assertFalse(decode(com.netlet.marketplace.net.SubcategoryPictureApi.drawable))
    }

    /** A shopper's own membership, on sale for points, and months bought with them. */
    @Test fun aShoppersMembershipDecodes() {
        val mine = decode(com.netlet.marketplace.net.ShopperMembershipApi.mine, "demo.membership.mine.points.json")
        assertFalse(mine.member)
        assertEquals(2500, mine.pointsPerMonth)
        assertEquals(9400, mine.points)
        assertNull(com.netlet.marketplace.model.MembershipRules.buyProblem(mine.pointsPerMonth!!, 3, mine.points!!))
        val bought = decode(com.netlet.marketplace.net.ShopperMembershipApi.buy, "demo.membership.buy.points.json")
        assertEquals(7500, bought.points)
        assertTrue(decode(com.netlet.marketplace.net.ShopperMembershipApi.mine, "demo.membership.mine.member.json").member)
    }

    /** NetLet's own occasions running today, and an occasion's page, as the home page and the page read them. */
    @Test fun theOccasionsDecode() {
        val live = decode(com.netlet.marketplace.net.Api.liveOccasions, "demo.occasions.live.curated.json")
        assertTrue(live.ready)
        assertEquals(listOf("winter", "white-friday"), live.occasions.map { it.slug })
        assertEquals(listOf("winter", "halloween"), live.replaced)
        assertEquals(4, live.occasions[1].products.size)
        assertEquals(emptyList<String>(), decode(com.netlet.marketplace.net.Api.liveOccasions, "demo.occasions.live.json").occasions.map { it.slug })
        val page = decode(com.netlet.marketplace.net.Api.occasionPage, "demo.occasions.bySlug.curated.json")
        assertEquals("White Friday", page.occasion?.title)
        assertEquals(4, page.products.size)
        assertEquals(null, decode(com.netlet.marketplace.net.Api.occasionPage, "demo.occasions.bySlug.json").occasion)
    }

    /** An order with a warranty claim on one item and another item a claim may be filed on, and the two answers. */
    @Test fun anOrdersWarrantyClaimsDecode() {
        val claimed = decode(com.netlet.marketplace.net.AccountApi.order, "demo.orders.get.claimed.json")!!
        assertEquals(1, claimed.warranty.size)
        assertEquals(7, claimed.warranty[0].orderItemId)
        assertEquals("waiting", claimed.warranty[0].stage)
        assertTrue(claimed.warranty[0].mayWithdraw)
        assertFalse(claimed.lines.first { it.id == 7 }.mayClaimWarranty)
        assertTrue(claimed.lines.first { it.id == 8 }.mayClaimWarranty)
        assertTrue(decode(com.netlet.marketplace.net.AccountApi.order, "demo.orders.get.json")!!.lines[0].mayClaimWarranty)
        decode(com.netlet.marketplace.net.AfterSalesApi.fileWarranty, "demo.warranty.file.json")
        decode(com.netlet.marketplace.net.AfterSalesApi.withdrawWarranty, "demo.warranty.withdraw.json")
    }

    /** The shop's published guides and one of them, step by step, as the guides pages read them. */
    @Test fun theShopsGuidesDecode() {
        val cards = decode(com.netlet.marketplace.net.ShopGuidesApi.published, "demo.guides.published.json")
        assertEquals(listOf("how-to-add-your-first-product", "how-to-return-an-item"), cards.map { it.slug })
        assertEquals(listOf("seller", "shopper"), cards.map { it.audience })
        assertEquals(3, cards[1].stepCount)
        val guide = decode(com.netlet.marketplace.net.ShopGuidesApi.bySlug, "demo.guides.bySlug.json")!!
        assertEquals("how-to-return-an-item", guide.slug)
        assertEquals(3, guide.steps.size)
        assertEquals("افتح طلباتك", guide.steps[0].titleAr)
    }

    /** A product's catalogues for its page: two, named in both languages, one large enough to travel in parts. */
    @Test fun aProductsCataloguesDecode() {
        val cards = decode(com.netlet.marketplace.net.CatalogueApi.forProduct)
        assertEquals(listOf("User manual", "Spec sheet"), cards.map { it.name(com.netlet.marketplace.core.Language.EN) })
        assertEquals("ورقة المواصفات", cards[1].name(com.netlet.marketplace.core.Language.AR))
        assertEquals(2, com.netlet.marketplace.core.CatalogueLimits().paths(cards[1].id, cards[1].sizeBytes).size)
    }

    /** The delivery companies with every detail, and one company's drivers. */
    @Test fun theCouriersRecordingsDecode() {
        val list = decode(com.netlet.marketplace.net.CourierApi.details)
        assertTrue(list.ready)
        val fast = list.companies.single { it.name == "Fast Riders" }
        assertEquals(listOf("capital", "hawalli", "farwaniya"), fast.areas)
        assertEquals("09:00:00", fast.worksFrom)
        assertEquals(1, fast.drivers)
        assertEquals(emptyMap<com.netlet.marketplace.model.CourierRules.Field, String>(), com.netlet.marketplace.model.CourierRules.problems(com.netlet.marketplace.model.CourierRules.draftOf(fast)))
        assertFalse(list.companies.single { it.name == "Desert Express" }.active)
        val members = decode(com.netlet.marketplace.net.CourierApi.members)
        assertEquals("rider@courier.test", members.single().contact)
    }

    /** NetLet's guides: the list a page at a time, one guide with its steps, and whether a model can draft. */
    @Test fun theGuidesRecordingsDecode() {
        val list = decode(com.netlet.marketplace.net.GuideApi.list)
        assertEquals(3, list.total)
        assertEquals(listOf("draft", "published", "published"), list.rows.map { it.status })
        assertEquals("seller", list.rows.single { it.id == 2 }.audience)
        val guide = decode(com.netlet.marketplace.net.GuideApi.get)
        assertEquals(3, guide.steps.size)
        assertEquals(emptyList<String>(), com.netlet.marketplace.model.GuideRules.problems(guide.content))
        assertFalse(decode(com.netlet.marketplace.net.GuideApi.aiAvailable))
    }

    /** NetLet's occasions desk and one occasion's editor, as an administrator reads them. */
    @Test fun theOccasionsRecordingsDecode() {
        val desk = decode(com.netlet.marketplace.net.OccasionApi.desk, "demo.occasions.list.admin.json")
        assertTrue(desk.ready)
        assertEquals(listOf("hidden", "published", "published"), desk.rows.map { it.status })
        assertEquals(10, desk.calendar.size)
        assertEquals("published", desk.calendar.single { it.slug == "winter" }.row?.status)
        val friday = desk.rows.single { it.slug == "white-friday" }
        assertEquals(4, friday.has)
        val detail = decode(com.netlet.marketplace.net.OccasionApi.get, "demo.occasions.get.admin.json")
        assertEquals("white-friday", detail.slug)
        assertEquals(detail.products.map { it.id }, detail.draft.productIds)
        assertTrue(detail.products.all { it.live })
    }

    /** NetLet's team: the roles and who holds them, as a full administrator and as HR reads them. */
    @Test fun theTeamDesksRecordingsDecode() {
        val full = decode(com.netlet.marketplace.net.TeamApi.desk, "demo.team.desk.admin.json")
        assertTrue(full.ready && full.mayEditRoles && full.mayMakeFull)
        assertEquals("Night shift", full.roles.last().name)
        assertTrue(full.roles.last().deletable)
        assertTrue(full.members.single { it.owner }.you)
        // The two-step switch and who may be edited: never the owner or yourself.
        assertEquals(com.netlet.marketplace.model.TeamTwoStep(ready = true, teamRequired = true, mayChange = true), full.twoStep)
        assertFalse(full.members.single { it.you }.mayEdit)
        assertTrue(full.members.filterNot { it.you }.all { it.mayEdit })
        assertTrue(full.members.all { it.twoStepOn != null })
        val hr = decode(com.netlet.marketplace.net.TeamApi.desk, "demo.team.desk.hr.json")
        assertFalse(hr.mayEditRoles)
        assertEquals(false, hr.twoStep?.mayChange)
        assertTrue(hr.members.none { it.mayEdit })
    }

    /** The owner's Devices page: each device by its state, the sign-ins, and the count waiting. */
    @Test fun theDevicesRecordingsDecode() {
        val desk = decode(com.netlet.marketplace.net.DeviceApi.desk)
        assertTrue(desk.ready)
        assertEquals(1, desk.waiting.size)
        assertEquals(listOf("accountBlocked"), desk.waiting.single().warnings)
        assertEquals(2, desk.authorised.size)
        assertTrue(desk.othersToRemove)
        assertEquals(1, desk.blocked.size)
        assertEquals(4, desk.signIns.size)
        assertEquals(null, desk.signInsClearedAt)
        decode(com.netlet.marketplace.net.DeviceApi.waiting)
        // Clearing hides the sign-ins from the list alone; the desk then says when.
        assertEquals(4, decode(com.netlet.marketplace.net.DeviceApi.clearSignIns).hidden)
        val cleared = decode(com.netlet.marketplace.net.DeviceApi.desk, "demo.devices.desk.cleared.json")
        assertTrue(cleared.signIns.isEmpty())
        assertEquals("2026-12-20T09:14:03.000Z", cleared.signInsClearedAt)
    }

    /** The dispatch board: each side's parcels, the check at the door, and the ratings. */
    @Test fun theDispatchBoardsRecordingsDecode() {
        val api = com.netlet.marketplace.net.DispatchApi
        val netlet = decode(api.board, "demo.dispatch.board.admin.json")
        assertTrue(netlet.parcels.isNotEmpty())
        assertEquals("NL-20261112-FQ3FX", netlet.parcels.first().reference)
        assertEquals("66.250", netlet.parcels.first().orderTotal)
        decode(api.board)
        val answer = decode(api.handover)
        assertEquals("online", answer.payment.kind)
        assertTrue(answer.done)
        decode(api.scores)
    }

    /** The finance panel: the report's three figures adding up, each seller's weeks, a cash-out waiting and its answer. */
    @Test fun theFinancePanelsRecordingsDecode() {
        val desk = com.netlet.marketplace.net.FinanceApi
        val report = decode(desk.report)
        assertEquals(report.totals.net.fils, report.totals.commission.fils + report.totals.vendorNet.fils)
        assertEquals(report.totals.gross.fils - report.totals.refunded.fils, report.totals.net.fils)
        assertEquals("Acme Electronics", report.vendors.first().vendorName)
        assertTrue(report.months.all { it.month != null })
        val weekly = decode(desk.weekly)
        assertEquals("2026-09-27", weekly.vendors.first().weeks.first().weekStart)
        val waiting = decode(desk.pendingCashOuts).single()
        assertEquals("points", waiting.pot)
        assertEquals(120L, waiting.value.fils)
        assertTrue(decode(desk.settleCashOut).settled)
    }

    /** Damage claims: a store's two open ones, NetLet's with the company's account, the ledger and a decision. */
    @Test fun theClaimsDesksRecordingsDecode() {
        val desk = com.netlet.marketplace.net.DeskApi
        assertTrue("the iPhone's recording is empty", decode(desk.damageClaims).isEmpty())
        val store = decode(desk.damageClaims, "demo.dispatch.claims.list.shopper.json")
        assertEquals(listOf("seller", "shopper"), store.map { it.filedAs })
        assertEquals("Acme Electronics", store.first().vendorName)
        assertEquals("Building blocks", store.first().lines.single().productTitle)
        assertEquals(11_000L, store.first().claimedAmount.fils)
        val admin = decode(desk.damageClaims, "demo.dispatch.claims.list.admin.json")
        assertTrue(admin.first().courierResponse!!.startsWith("The parcel left our van"))
        assertEquals(null, admin.last().courierResponse)
        val ledger = decode(desk.claimLedger, "demo.dispatch.claims.ledger.admin.json").single()
        assertEquals("Swift Delivery", ledger.courierName)
        assertEquals(2, ledger.open)
        decode(desk.decideClaim)
    }

    /** The warranty desk: one claim waiting, the store's to accept or decline; the answers to both acts. */
    @Test fun theWarrantyDesksRecordingsDecode() {
        val desk = com.netlet.marketplace.net.DeskApi
        val claim = decode(desk.warrantyDesk).single()
        assertEquals("4K monitor", claim.productTitle)
        assertEquals("waiting", claim.stage)
        assertEquals(listOf("accept", "decline"), claim.actions)
        assertEquals("Noura", claim.shopper)
        decode(desk.decideWarranty)
        decode(desk.completeWarranty)
    }

    /** Price requests and the carts tab: the iPhone's recordings and Android's of open requests. */
    @Test fun thePriceRequestDesksRecordingsDecode() {
        val desk = com.netlet.marketplace.net.DeskApi
        assertEquals("offered", decode(desk.askInbox).rows.single().state)
        val open = decode(desk.askInbox, "demo.offers.inbox.shopper.json")
        assertEquals(listOf("pending", "pending"), open.rows.map { it.state })
        assertEquals(2, open.counts?.open)
        val carts = decode(desk.cartInterest)
        assertEquals(listOf("held", "send"), carts.rows.map { it.action })
        assertEquals(null, carts.rows.last().variantLabel)
        assertEquals(true, decode(desk.storeTakesAsks))
        assertEquals(0, decode(desk.asksWaiting))
        decode(desk.sendCartPrice)
    }

    /** The payouts page's recordings, as NetLet recorded them. */
    @Test fun thePayoutsRecordingsDecode() {
        val desk = com.netlet.marketplace.net.DeskApi
        val batch = decode(desk.payoutBatches).single()
        assertTrue(batch.payable)
        assertEquals("fee", batch.lines.last().kind)
        assertEquals("payouts.noDebtorName", decode(desk.payoutFiles).pain001)
        assertEquals(0, decode(desk.preparedPayouts).unfiled)
        assertTrue(decode(desk.payoutHistory).rows.all { it.status == "sent" })
        assertEquals("unpaid", decode(desk.payoutsDue).first().due.state)
    }

    /** The codes desk's recording: a code from before 0074 reads as the whole order's, NetLet's to pay. */
    @Test fun theCodesRecordingDecodes() {
        val vouchers = decode(com.netlet.marketplace.net.DeskApi.vouchers)
        val code = vouchers.codes.single()
        assertEquals("WELCOME10", code.code)
        assertEquals("order", code.scope)
        assertEquals("netlet", code.fundedBy)
        assertEquals(2, vouchers.cards.size)
        assertEquals("2026-12-31", com.netlet.marketplace.model.CodeRules.kuwaitDay(code.endsAt!!))
    }

    /** The store team's recordings: a phone-only member is named by its name and reached by its number. */
    @Test fun theStoreTeamRecordingsDecode() {
        val desk = com.netlet.marketplace.net.DeskApi
        assertEquals(listOf("owner"), decode(desk.storeMembers).map { it.role })
        val team = decode(desk.storeMembers, "demo.inventory.vendors.members.shopper.json")
        val phoneOnly = team.single { it.email == null }
        assertEquals("Dalal Al-Ali", phoneOnly.shownName)
        assertEquals("\u2066+965 6611 2233\u2069", phoneOnly.contact)
        assertEquals("#7", com.netlet.marketplace.model.StoreMember(id = 1, userId = 7, role = "staff").shownName)
        assertEquals(2, decode(desk.removeMember).let { it as kotlinx.serialization.json.JsonArray }.size)
    }

    /** A store's ways to pay, its own and NetLet's view of another store's. */
    @Test fun theWaysToPayRecordingsDecode() {
        val desk = com.netlet.marketplace.net.DeskApi
        val own = decode(desk.storePayments)
        assertEquals(listOf("knet", "card"), own.online)
        assertEquals("250.000", own.codCeiling)
        decode(desk.storePayments, "demo.storePayments.get.admin.json")
        decode(desk.setStorePayments, "demo.storePayments.set.json")
    }

    /** A store's documents, its own list and NetLet's. */
    @Test fun theStoreDocumentsRecordingsDecode() {
        val desk = com.netlet.marketplace.net.DeskApi
        val own = decode(desk.storeDocuments)
        assertTrue(own.ready && !own.netlet)
        assertTrue(own.documents.any { it.expiry.kind == "expired" && it.needsAttention })
        assertTrue(decode(desk.storeDocuments, "demo.storeDocuments.list.admin.json").netlet)
        decode(desk.removeStoreDocument, "demo.storeDocuments.remove.json")
    }

    /** A store's own set, a set another store asked of it, and NetLet's list across stores. */
    @Test fun theBundlesRecordingsDecode() {
        val desk = com.netlet.marketplace.net.DeskApi
        val own = decode(desk.bundles, "demo.inventory.bundles.list.shopper.json").single()
        assertEquals("recorded off the local server, named as the demo's own store", 2, own.vendorId)
        assertTrue("the shop quotes the sum of the shares, never over the figure typed", own.bundlePrice.fils <= 25_000 && own.bundlePrice.fils > 24_990)
        assertTrue(own.separately.fils > own.bundlePrice.fils)
        val asked = decode(desk.bundlesAsked, "demo.inventory.bundles.asked.shopper.json").single()
        assertEquals("waiting", asked.myState)
        assertTrue(asked.members.any { it.vendorId == 2 && it.bundleUnitPrice != null })
        assertEquals(listOf(2), asked.agreement?.asked?.map { it.vendorId })
        assertTrue(decode(desk.bundles, "demo.inventory.bundles.list.admin.json").any { it.crossVendor })
        decode(desk.answerBundle, "demo.inventory.bundles.answer.json")
        decode(desk.setBundleActive, "demo.inventory.bundles.setActive.json")
        decode(desk.saveBundle, "demo.inventory.bundles.save.json")
    }

    /** A product's size chart, whether it runs small or large, and the shopper's own past sizes. */
    /**
     * A bag of two stores, read off the local server: Acme Home still short of free delivery,
     * Gadget Hub over it. The stores keep the order their first lines were added in, each with
     * its own parcel, and the way to free delivery is the server's own figures.
     */
    @Test fun aBagOfTwoStoresIsDrawnByStore() {
        val cart = decode(Api.cart, "demo.commerce.cart.get.full.json")!!
        val groups = com.netlet.marketplace.model.BagGroup.groups(cart)!!
        assertEquals(listOf("acme", "gadget-hub"), groups.map { it.store.slug })
        assertEquals(listOf(1, 1), groups.map { it.items.size })
        val acme = groups[0].delivery.single()
        assertFalse(acme.free)
        assertEquals(10_500L, acme.toFree?.fils)
        // 9.500 of a 20.000 threshold.
        assertEquals(0.475f, com.netlet.marketplace.model.BagGroup.freeProgress(acme)!!, 0.0001f)
        val hub = groups[1].delivery.single()
        assertTrue(hub.free)
        assertNull(com.netlet.marketplace.model.BagGroup.freeProgress(hub))
        // Nothing lowered a price here, so the bag saves nothing.
        assertEquals(0L, cart.savings.fils)
    }

    /**
     * Each store's delivery (0085): the full bag's stores with their days, the
     * door the order's own, and the server's answer to Acme's evening on the
     * first day it offers — kept, and said once in the cart and at checkout.
     */
    @Test fun aStoresDeliveryAndItsChosenDayDecode() {
        val cart = decode(Api.cart, "demo.commerce.cart.get.full.json")!!
        assertEquals(true, cart.slotsReady)
        val acme = cart.store(34)!!
        assertEquals("regular", acme.choice)
        assertEquals(3_000L, acme.fast?.fee?.fils)
        assertEquals(20_000L, acme.standard.freeOver?.fils)
        assertEquals(com.netlet.marketplace.model.CartStoreDelivery.Door.Order, acme.door)
        assertEquals(listOf("morning", "afternoon", "evening"), acme.days.first().windows)
        assertNull(cart.store(35)?.fast)
        assertFalse(cart.slotGone)
        assertEquals("next_day", cart.items.first().deliverySpeed)
        val chosen = decode(Api.setStoreDelivery, "demo.commerce.cart.setStoreDelivery.full.json")!!
        val kept = chosen.store(34)!!
        assertEquals("kept", kept.slotState)
        assertEquals(com.netlet.marketplace.model.DeliverySlot(kept.days.first().date, "evening"), kept.slot)
        assertEquals("unset", chosen.store(35)!!.slotState)
        assertEquals(cart.id, chosen.id)
        assertEquals(cart.items.map { it.lineId }, chosen.items.map { it.lineId })
    }

    /** A store's door: a saved address by its number, "mixed" for more than one, the order's own otherwise. */
    @Test fun aStoresDoorIsReadFromItsAddress() {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        fun door(address: String) = json.decodeFromString(com.netlet.marketplace.model.CartStoreDelivery.serializer(), """{"vendorId":34,"addressId":$address}""").door
        assertEquals(com.netlet.marketplace.model.CartStoreDelivery.Door.Saved(12), door("12"))
        assertEquals(com.netlet.marketplace.model.CartStoreDelivery.Door.Mixed, door("\"mixed\""))
        assertEquals(com.netlet.marketplace.model.CartStoreDelivery.Door.Order, door("null"))
    }

    /**
     * What a press in the sheet sends: each part only when it changes. An
     * address of null is the order's own and a slot of null is "Any day",
     * both different from leaving them out.
     */
    @Test fun aStoreDeliveryChangeSendsOnlyWhatChanged() {
        fun change(choice: String? = null, door: com.netlet.marketplace.model.StoreDeliveryChange.Door? = null, setsSlot: Boolean = false, slot: com.netlet.marketplace.model.DeliverySlot? = null) =
            com.netlet.marketplace.model.StoreDeliveryChange(choice, door, setsSlot, slot)
        fun sent(it: com.netlet.marketplace.model.StoreDeliveryChange) = Api.storeDeliveryInput("bag", 34, it).toString()
        assertEquals("""{"cartId":"bag","vendorId":34,"choice":"fast"}""", sent(change(choice = "fast")))
        assertEquals("""{"cartId":"bag","vendorId":34,"addressId":null}""", sent(change(door = com.netlet.marketplace.model.StoreDeliveryChange.Door.Order)))
        assertEquals("""{"cartId":"bag","vendorId":34,"addressId":7}""", sent(change(door = com.netlet.marketplace.model.StoreDeliveryChange.Door.Saved(7))))
        assertEquals("""{"cartId":"bag","vendorId":34,"slot":null}""", sent(change(setsSlot = true)))
        assertEquals(
            """{"cartId":"bag","vendorId":34,"slot":{"date":"2026-12-13","window":"evening"}}""",
            sent(change(setsSlot = true, slot = com.netlet.marketplace.model.DeliverySlot("2026-12-13", "evening"))),
        )
        // Drawn ahead of the bag's answer: a later press lies over an earlier one.
        val both = change(setsSlot = true, slot = null).over(change(choice = "fast"))
        assertEquals("fast", both.choice)
        assertTrue(both.setsSlot)
        assertNull(both.slot)
    }

    /** A line sent back where the order goes says so with null, never by leaving the address out. */
    @Test fun aLinesDoorIsSentAsNullForTheOrdersOwn() {
        assertEquals("""{"cartId":"bag","lineId":"149","addressId":null}""", Api.lineDestinationInput("bag", "149", null).toString())
        assertEquals("""{"cartId":"bag","lineId":"149","addressId":7}""", Api.lineDestinationInput("bag", "149", 7).toString())
        val answered = decode(Api.setLineDestination, "demo.commerce.cart.setDestination.full.json")!!
        assertEquals(listOf("149", "150"), answered.items.map { it.lineId })
        assertNull(answered.items.first().destination)
    }

    /** The slowest of a store's bands is when its parcel is complete; a band nobody stated counts for nothing. */
    @Test fun theSlowestBandIsTheParcels() {
        val words = com.netlet.marketplace.ui.cart.SlotWords
        assertEquals("two_to_four", words.slowest(listOf("next_day", null, "two_to_four", "same_day")))
        assertEquals(null, words.slowest(listOf(null, "somewhen")))
    }

    @Test fun aSizeChartAndItsTwoReadsDecode() {
        val shirt = decode(Api.product, "demo.commerce.products.byHandle.sizes.json")!!
        val chart = shirt.sizeChart!!
        assertEquals("Size", chart.axis)
        assertEquals(listOf("chest", "waist"), chart.measures)
        assertEquals(listOf("S", "M", "L", "XL"), chart.rows.map { it.size })
        // The chart's sizes are the shirt's own options, so Choose finds the variant.
        assertEquals(chart.rows.map { it.size }, shirt.variants.mapNotNull { it.value(chart.axis) })
        val fit = decode(com.netlet.marketplace.net.SizeGuideApi.fit)
        assertEquals(com.netlet.marketplace.model.FitFeedback.Tendency.RUNS_SMALL, fit.tendency)
        val past = decode(com.netlet.marketplace.net.SizeGuideApi.mySizes)
        assertEquals("L", com.netlet.marketplace.model.PurchaseSuggestion.from(chart, past)?.size)
    }

    /** The brands are counted by the app's own reading of a product's Brand row, as the server counts them. */
    @Test fun theBrandsAreCountedAsTheServerCountsThem() {
        val brands = decode(Api.brands)
        assertTrue("brands", brands.size >= 2)
        val products = decode(Api.productList, "demo.commerce.products.list.brands.json")
        val counted = products.mapNotNull { it.brand }.groupingBy { it }.eachCount()
        for (brand in brands) assertEquals(brand.name, brand.count, counted[brand.name])
        val summary = decode(Api.refurbishedSummary)
        val refurbished = decode(Api.productList, "demo.commerce.products.list.refurbished.json")
        assertEquals(summary.total, refurbished.size)
        assertTrue("every one refurbished", refurbished.all { it.isRefurbished })
    }

    @Test fun theGiftListRecordingsDecode() {
        val list = decode(com.netlet.marketplace.net.GiftApi.byToken)!!
        assertTrue("a list by its link", list.items.isNotEmpty() && list.namesOpen == true)
        assertTrue("found by number", decode(com.netlet.marketplace.net.GiftApi.byPhone).isNotEmpty())
        assertTrue("found by name", decode(com.netlet.marketplace.net.GiftApi.byName).isNotEmpty())
        decode(com.netlet.marketplace.net.GiftApi.claim)
    }

    @Test fun theProductViewsRecordingsDecode() {
        val desk = com.netlet.marketplace.net.DeskApi
        val own = decode(desk.productViews)
        assertTrue(own.ready && own.totals.views.current > 0)
        assertEquals("every channel is listed", com.netlet.marketplace.model.ViewsWords.CHANNELS, own.channels.map { it.channel })
        assertTrue("a product nobody opened is in the list", own.products.any { it.views == 0 && it.demand == "unseen" })
        assertTrue("its channel split adds up", own.products.filter { it.views > 0 }.all { it.channels.app + it.channels.webPhone + it.channels.webComputer == it.views })
        val all = decode(desk.productViews, "demo.inventory.views.admin.json")
        assertTrue("NetLet's list names each product's store", all.products.any { it.vendorName != null })
    }

    /** A file goes up with what it is in headers, and the route's own refusal is said; a fetched file's refusal too. */
    @Test fun aFileRouteSendsItsHeadersAndSaysItsRefusal() = kotlinx.coroutines.runBlocking {
        var sent: Map<String, String> = emptyMap()
        val stored = object : com.netlet.marketplace.net.Transport {
            override suspend fun send(request: com.netlet.marketplace.net.HttpRequest) = error("not asked")
            override suspend fun upload(url: String, contentType: String, bytes: ByteArray, headers: Map<String, String>): HttpResponse {
                sent = headers
                return HttpResponse(201, """{"id":9,"kind":"trade_licence","fileName":"a.pdf","contentType":"application/pdf","byteSize":4,"createdAt":"2026-12-09T10:00:00.000Z"}""")
            }
            override suspend fun download(url: String, headers: Map<String, String>) = com.netlet.marketplace.net.HttpBytes(404, """{"error":"storeDocs.notFound"}""".toByteArray(), "application/json")
        }
        val client = TrpcClient("https://netlet.net", stored)
        val document = client.postFile("/api/vendors/2/documents", "application/pdf", ByteArray(4),
            com.netlet.marketplace.net.DeskApi.documentHeaders("trade_licence", "a.pdf", null, null, false), "documents.failed",
            com.netlet.marketplace.model.StoreDocument.serializer())
        assertEquals(9, document.id)
        assertEquals("trade_licence", sent["X-NetLet-Document-Kind"])
        try {
            client.fetchFile("/api/vendors/documents/9", "documents.failed")
            org.junit.Assert.fail("a refused file was taken as fetched")
        } catch (refusal: com.netlet.marketplace.net.ApiError) {
            assertEquals("storeDocs.notFound", refusal.sayKey)
        }
    }

    /** A message is said wrong with the press: empty, or past what the server takes. */
    @Test fun aMessageIsHeldToTheServersRule() {
        val rule = com.netlet.marketplace.net.SupportApi
        assertEquals("support.empty", rule.messageProblem("   "))
        assertEquals("support.tooLong", rule.messageProblem("a".repeat(rule.MAX_MESSAGE + 1)))
        assertEquals(null, rule.messageProblem("When does it arrive?"))
        assertEquals("\u2066+965 5080 8606\u2069", com.netlet.marketplace.ui.account.displayNumber("96550808606"))
    }

    private fun appIn(language: Language): com.netlet.marketplace.app.AppModel {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("netlet.demo", Context.MODE_PRIVATE).edit().clear()
            .putString(com.netlet.marketplace.app.AppModel.LANGUAGE_KEY, language.code).apply()
        return NetLetApplication.makeModel(context, demo = true)
    }

    @Test fun aTaxedOrdersReceiptIsTheSumItFroze() {
        val taxed = decode(AccountApi.order, "demo.orders.get.taxed.json")!!
        assertEquals("2.069", taxed.tax?.amount?.amount)
        assertEquals("43.444", taxed.owedNow?.amount)
        val rows = com.netlet.marketplace.model.ReceiptRules.rows(taxed.order.receiptFigures, taxed.tax)
        assertEquals(listOf("SUBTOTAL", "DELIVERY", "TAX", "TOTAL"), rows.map { it.kind.name })
        assertTrue("delivery is said as free", rows[1].free)

        val app = appIn(Language.EN)
        val words = com.netlet.marketplace.ui.account.OrderReceiptPdf.words(app, taxed, java.time.Instant.parse("2026-12-09T09:00:00Z"))
        assertEquals("NetLet-receipt-NL-20261117-EJQNE.pdf", words.fileName)
        assertEquals(listOf("Subtotal", "Delivery", "Tax (5%)", "Total"), words.sums.map { it.label })
        assertEquals("Free", words.sums[1].amount)
        assertEquals("Paid", words.dueLabel)
        assertEquals("Items (2)", words.itemsHeading)
        assertTrue(words.items[0].lines.contains("Sold by Acme Electronics"))
        val each = com.netlet.marketplace.core.Money.parse("8.500")!!.formatted(Language.EN)
        assertTrue(words.items[1].lines.toString(), words.items[1].lines.contains("2 × $each"))
        // Where it goes names the governorate, in the page's language.
        assertTrue(words.facts.last().second.toString(), words.facts.last().second.contains("Hawalli"))
        assertTrue(words.footer.first().startsWith("Thank you"))
    }

    /**
     * A shopper's number is written as it is read out, a Kuwaiti one with or
     * without its country code, and any other number that starts with "+"
     * keeps its "+" at its start on the Arabic page: the order page, the
     * address book and checkout drew it raw, "96550000000+" in Arabic.
     */
    @Test fun aShoppersNumberIsWrittenTheWayItIsReadOut() {
        val ltr = { s: String -> "\u2066$s\u2069" }
        assertEquals(ltr("+965 5551 2345"), com.netlet.marketplace.ui.account.displayNumber("+96555512345"))
        assertEquals(ltr("+965 9988 7766"), com.netlet.marketplace.ui.account.displayNumber("99887766"))
        assertEquals(ltr("+447700900123"), com.netlet.marketplace.ui.account.displayNumber("+447700900123"))
        assertEquals("12345", com.netlet.marketplace.ui.account.displayNumber("12345"))
        // The receipt names who it goes to with the number read out, each isolated.
        val taxed = decode(AccountApi.order, "demo.orders.get.taxed.json")!!
        val words = com.netlet.marketplace.ui.account.OrderReceiptPdf.words(appIn(Language.AR), taxed)
        assertTrue(words.facts.toString(), words.facts.any { fact -> fact.second.any { it.contains(ltr("+965 9988 7766")) } })
    }

    @Test fun aCashOrdersReceiptSaysWhatIsLeftToPayAtTheDoor() {
        val payable = decode(AccountApi.order, "demo.orders.get.payable.json")!!
        val app = appIn(Language.AR)
        val words = com.netlet.marketplace.ui.account.OrderReceiptPdf.words(app, payable)
        assertEquals(app.t("receipt.toPay"), words.dueLabel)
        assertEquals(com.netlet.marketplace.core.Money.parse("66.250")!!.formatted(Language.AR), words.dueAmount)
        assertNull(words.dueNote)
        assertEquals(app.t("receipt.methodCod"), words.facts[2].second.single())
        assertEquals(app.t("orders.progressReceived"), words.facts[1].second.single())
    }

    @Test fun aProductsExtrasDecodeAndALineCarriesThem() {
        val product = decode(Api.product, "demo.commerce.products.byHandle.extras.json")!!
        assertEquals(listOf("installation", "warranty", "warranty"), product.addons.map { it.kind })
        assertEquals(listOf(null, 12, 24), product.addons.map { it.warrantyMonths })
        assertEquals("Gold care, 2 years", product.addons[2].label)
        val bag = decode(Api.createCart, "demo.commerce.cart.create.extras.json")
        assertEquals(2, bag.items.single().addons?.size)
        assertEquals("32.000", bag.items.single().lineTotal.amount)
        // The extras' ids go with the line, in order; a plain line sends none.
        val withExtras = client.request(Api.createCart, Api.CartCreate(listOf(Api.CartLine("7", 1, listOf("3", "1").sorted())))).body.orEmpty()
        assertTrue(withExtras, withExtras.contains("\"addonIds\":[\"1\",\"3\"]"))
        val plain = client.request(Api.createCart, Api.CartCreate(listOf(Api.CartLine("7", 1)))).body.orEmpty()
        assertFalse(plain, plain.contains("addonIds"))
    }
    /** A cash order may still be paid online, and one on its way carries the QR the driver scans and its code. */
    @Test fun anOrdersPaymentAndItsDoorCodeDecode() {
        val payable = decode(AccountApi.order, "demo.orders.get.payable.json")!!
        assertTrue(payable.paymentChange.open)
        assertTrue(payable.paymentChange.live)
        assertNull(payable.paymentChange.paidOnline)
        assertNull(payable.handover)
        val onTheWay = decode(AccountApi.order, "demo.orders.get.ontheway.json")!!
        assertEquals("knet", onTheWay.paymentChange.paidOnline?.method)
        assertEquals("33.875", onTheWay.paymentChange.paidOnline?.amount?.amount)
        assertTrue(onTheWay.paymentChange.paidOnline!!.test)
        val handover = onTheWay.handover!!
        assertEquals("99VM CR2R", handover.spacedCode)
        assertEquals(handover.url, handover.qrText)
        // The QR the order draws reads back, through the driver's reader, as the order's own token.
        val modules = com.netlet.marketplace.ui.account.QrModules.of(handover.qrText)
        val cell = 6
        val edge = modules.size * cell + 40
        val frame = ByteArray(edge * edge) { 245.toByte() }
        for (y in modules.indices) for (x in modules.indices) if (modules[y][x]) {
            for (dy in 0 until cell) for (dx in 0 until cell) frame[(20 + y * cell + dy) * edge + 20 + x * cell + dx] = 10
        }
        val read = com.netlet.marketplace.core.QrDecoder.decode(frame, edge, edge)!!
        assertEquals(handover.token, com.netlet.marketplace.model.DispatchWords.tokenFromScan(read))
        assertEquals(15, decode(AccountApi.paymentStart, "demo.orders.paymentStart.json").paymentId)
        assertEquals("paid", decode(AccountApi.paymentTest, "demo.orders.paymentTest.json").status)
    }
}
