package com.netlet.marketplace.model

import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Money
import kotlinx.serialization.Serializable

/** Who is signed in (`auth.me`): the iPhone app's `User`. */
@Serializable
data class User(
    val id: Int,
    val email: String? = null,
    val phone: String? = null,
    val name: String? = null,
    val role: String = "user",
) {
    val firstName: String? get() = name?.trim()?.split(' ')?.firstOrNull()?.takeIf { it.isNotEmpty() }
}

/** Creating an account sends a code first and makes nothing (`auth.register`). */
@Serializable
data class RegistrationResult(val status: String, val email: String)

/** How the account signs in (`auth.myProviders`): an Apple, Google or phone account has no password until one is set. */
@Serializable
data class SignInWays(val password: Boolean, val apple: Boolean = false, val google: Boolean? = null, val phone: Boolean? = null) {
    val noPassword: Boolean get() = !password
}

/** A new password from the emailed code: signed in, or a sign-up's own code still to come (`auth.resetWithCode`). */
@Serializable
data class ResetAnswer(val status: String, val email: String? = null, val user: User? = null)

/** What stands in the way of deleting the account, and the points that go with it (`auth.deletionCheck`). */
@Serializable
data class DeletionCheck(val blockers: List<String> = emptyList(), val points: Int = 0)

@Serializable
data class CodeStarted(val sent: Boolean = true, val email: String)

@Serializable
data class SignupOptions(val captchaSiteKey: String? = null)

/** Which other ways in are switched on (`auth.providers`); Android reads Google's alone. */
@Serializable
data class SignInProviders(val google: GoogleClients = GoogleClients())

/** The ids each side hands Google; [android] is the web client's id, sent only once Android's own client exists. */
@Serializable
data class GoogleClients(val web: String? = null, val ios: String? = null, val android: String? = null)

@Serializable
data class ProfileAnswer(val locale: String? = null, val deliveryZoneId: String? = null, val cartId: String? = null, val merged: MergedCart? = null)

/** A guest's bag that joined the account's at sign-in: which line each guest line became, and the bag's lines now. */
@Serializable
data class MergedCart(val cartId: String, val lines: List<CartChoice.MergedLine> = emptyList(), val all: List<String> = emptyList())

/** A Kuwaiti address in its parts, in the order a driver reads them. */
@Serializable
data class AddressParts(
    val area: String? = null,
    val block: String? = null,
    val street: String? = null,
    val avenue: String? = null,
    val building: String? = null,
    val floor: String? = null,
    val apartment: String? = null,
    val paciNumber: String? = null,
)

@Serializable
data class Pin(val lat: Double, val lng: Double)

@Serializable
data class SavedAddress(
    val id: Int,
    val label: String,
    val contactName: String? = null,
    val contactPhone: String? = null,
    val governorate: String? = null,
    val addressLine: String? = null,
    val addressNotes: String? = null,
    val parts: AddressParts? = null,
    val pin: Pin? = null,
)

@Serializable
data class PlacedOrder(val reference: String, val total: Money)

@Serializable
data class OrderProgress(
    val kind: String,
    val preordered: Boolean = false,
    val delivered: Int? = null,
    val of: Int? = null,
    /** When everything arrived, for `delivered`. */
    val at: String? = null,
)

@Serializable
data class OrderSummary(
    val id: Int,
    val reference: String,
    val status: String,
    val grandTotal: Money,
    val paymentMethod: String? = null,
    val placedAt: String,
    val summary: Summary,
) {
    @Serializable
    data class Summary(val lineCount: Int = 0, val first: First? = null, val photos: List<String> = emptyList(), val progress: OrderProgress)

    @Serializable
    data class First(val title: String, val variant: String? = null)
}

@Serializable
data class OrderPage(
    val rows: List<OrderSummary> = emptyList(),
    val total: Int = 0,
    val page: Int = 1,
    val pageSize: Int = 20,
    /** How many orders each view holds under the same search and dates (`filterOrders`). */
    val counts: Map<String, Int>? = null,
    /** Whether the filters read as far back as they may (`ORDER_SCAN_CEILING`). */
    val atCeiling: Boolean? = null,
    /** What there is to choose from over every order: the years ordered in and the first order's day. */
    val facets: OrderFacets? = null,
)

/** The choices My orders' filter page offers (`orders.list`'s `facets`). */
@Serializable
data class OrderFacets(val stores: List<Store> = emptyList(), val years: List<Int> = emptyList(), val firstDay: String? = null) {
    @Serializable
    data class Store(val id: Int, val name: String, val nameAr: String? = null, val count: Int = 0)
}

@Serializable
data class OrderRecord(
    val id: Int,
    val reference: String,
    val status: String,
    val itemsTotal: Money,
    val deliveryTotal: Money,
    val grandTotal: Money,
    val discountValue: Money? = null,
    val paymentMethod: String? = null,
    val contactName: String? = null,
    val contactPhone: String? = null,
    val addressLine: String? = null,
    val placedAt: String,
    /** What the order's code, the points and a gift card took, as it froze them — the receipt's sum. */
    val discountCode: String? = null,
    val pointsSpent: Int = 0,
    val pointsValue: Money? = null,
    val giftCardCode: String? = null,
    val giftCardValue: Money? = null,
    val deliveryZoneId: String? = null,
    val addressNotes: String? = null,
) {
    /** The figures the receipt's sum is made of (`ReceiptOrder`). */
    val receiptFigures: ReceiptRules.Figures
        get() = ReceiptRules.Figures(
            status = status,
            paymentMethod = paymentMethod,
            itemsTotal = itemsTotal,
            deliveryTotal = deliveryTotal,
            grandTotal = grandTotal,
            discountCode = discountCode,
            discountValue = discountValue ?: Money(0),
            pointsSpent = pointsSpent,
            pointsValue = pointsValue ?: Money(0),
            giftCardCode = giftCardCode,
            giftCardValue = giftCardValue ?: Money(0),
        )
}

@Serializable
data class OrderLine(
    val id: Int,
    val vendorName: String? = null,
    val productTitle: String,
    val variantTitle: String? = null,
    val unitPrice: Money,
    val quantity: Int,
    val lineTotal: Money,
    val fulfilment: String = "pending",
    val photo: String? = null,
    val productHandle: String? = null,
    val returnState: ReturnState? = null,
    /** The shopper's own review of this line, and whether it may be rated. */
    val review: MyReview? = null,
    val reviewEligibility: ReviewEligibility? = null,
    /** Whether a warranty claim may be filed on it now (`warrantyEligibility`), and the store's own warranty words, shown as typed. */
    val warrantyEligibility: ReviewEligibility? = null,
    val warrantyTerms: String? = null,
    /** When it arrived, whether it was pre-ordered, and a store's or a product's code on it with what it took. */
    val deliveredAt: String? = null,
    val preordered: Boolean = false,
    val discountCode: String? = null,
    val discountAmount: Money? = null,
    /** The option it was, so Buy again can put it back in the bag; null once the option is gone. */
    val variantId: Int? = null,
    /** Whether this item may still change before a driver has it (`shopperChangeState`'s per-line answer). */
    val changeable: Boolean? = null,
) {
    val variantLabel: String? get() = variantTitle?.takeUnless { it.isBlank() || it == "Default" }

    /** "Rate this item" is offered for a line with no review that may be rated. */
    val mayRate: Boolean get() = review == null && reviewEligibility?.allowed == true

    /** "Warranty" is offered while the server says a claim may be filed. */
    val mayClaimWarranty: Boolean get() = warrantyEligibility?.allowed == true
}

@Serializable
data class OrderDetail(
    val order: OrderRecord,
    val lines: List<OrderLine> = emptyList(),
    /** Whether the shopper may still cancel it, and why not (`shopperCancelState`). */
    val cancel: CancelState? = null,
    /** Each parcel as four steps (`stepsForOrder`). */
    val steps: OrderSteps? = null,
    /** The order's invoice and any credit notes, once the money has been collected. */
    val documents: List<OrderDocument> = emptyList(),
    /** The warranty claims on its items, newest first (migration 0072). */
    val warranty: List<WarrantyClaim> = emptyList(),
    /** The tax the order froze, and what is still to pay at the door. */
    val tax: OrderTax? = null,
    val owedNow: Money? = null,
    /** Whether the order may still be paid online instead of in cash (`paymentChangeState`, 0086). */
    val paymentChange: PaymentChange = PaymentChange(),
    /** The QR the driver scans at the door and the code under it, sent only while a parcel is on its way. */
    val handover: OrderHandover? = null,
    /** Whether its items may still change and its address move before a driver has them (`shopperChangeState`, `addressChangeState`). */
    val change: OrderChangeState = OrderChangeState(),
    val changeAddress: OrderChangeState = OrderChangeState(),
    /** The return requests on its items, so an item already asked about is not offered again (`blocksNewReturn`). */
    val returns: List<OrderReturnRef> = emptyList(),
    /** The return window the shop runs by, in days (an administrator's setting). */
    val windowDays: Int = 14,
    /** Each seller's goods to each door, with its delivery rating and damage report (`parcelsForShopper`). */
    val parcels: List<CaredParcel> = emptyList(),
) {
    /** The items that may still change. */
    val changeableLines: List<OrderLine> get() = lines.filter { it.changeable == true }

    /** Whether the order's change form has anything to offer. */
    val mayModify: Boolean get() = change.changeable && changeableLines.isNotEmpty()

    /**
     * Whether a return may be asked for on this item now: the window open and
     * nothing open, refunded or swapped on it (`mayRequestReturn`).
     */
    fun mayAskReturn(line: OrderLine, openStatuses: List<String>): Boolean {
        if (line.returnState?.returnable != true) return false
        return returns.none { it.orderItemId == line.id && (it.status in openStatuses || it.status == "refunded" || it.status == "exchanged") }
    }

    /** Why the order can no longer be cancelled, said while something of it is still coming. */
    val cancelRefusal: String?
        get() {
            val reason = cancel?.reason ?: return null
            if (cancel.cancellable || reason == "orders.cancelClosed") return null
            val steps = steps ?: return null
            if (steps.cancelled || steps.parcels.none { it.step != "delivered" }) return null
            return reason
        }

    /** Where the whole order is, read off its lines (`orderProgress`). */
    val progress: OrderProgress
        get() = OrderProgressRule.of(order.status, lines.map { OrderProgressRule.Line(it.fulfilment, it.deliveredAt, it.preordered) })
}

/**
 * A warranty claim on one of the order's items, with where it stands — the
 * one word the shopper and the store's desk both read (`claimStage`).
 */
@Serializable
data class WarrantyClaim(
    val id: Int,
    val orderItemId: Int,
    val status: String = "open",
    val problem: String = "",
    val photos: List<String> = emptyList(),
    val remedy: String? = null,
    val response: String? = null,
    val createdAt: String,
    /** waiting, repairing, returning, done, declined or withdrawn. */
    val stage: String = "waiting",
    /** What the shopper may do now: "withdraw" while nobody has answered. */
    val actions: List<String> = emptyList(),
) {
    val mayWithdraw: Boolean get() = "withdraw" in actions
}

/** What a shopper's claim says (`Shared/commerce/warranty.ts`, rule for rule). */
object ClaimWording {
    /** `problemIssue`: enough words for the store to act on, not too many, and no contact details. */
    fun problemIssue(text: String, minProblem: Int = 10, maxProblem: Int = 1000): String? {
        val trimmed = text.replace(Regex("\\s+"), " ").trim()
        if (trimmed.length < minProblem) return "warranty.tooShort"
        if (trimmed.length > maxProblem) return "warranty.tooLong"
        if (com.netlet.marketplace.core.ContactFilter.findings(trimmed).isNotEmpty()) return "warranty.contactDetails"
        return null
    }

    /** What the store chose, as the shopper reads it. */
    fun remedy(remedy: String) = when (remedy) {
        "replace" -> "warranty.remedyReplace"
        "refund" -> "warranty.remedyRefund"
        else -> "warranty.remedyRepair"
    }
}

/**
 * Whether the order may still be paid online instead of in cash — the server's
 * `paymentChangeState`, until it is delivered (0086, on the owner's word).
 * `live` says pressing Pay opens NetLet's test page (the `testPayments` switch,
 * the table pasted); otherwise it is the mockup that draws KNET, a card and
 * Apple Pay as coming. `paidOnline` is what was paid, so the page says the
 * driver collects nothing. `live` and `paidOnline` are absent before 0086.
 */
@Serializable
data class PaymentChange(val open: Boolean = false, val method: String? = null, val live: Boolean = false, val paidOnline: PaidOnline? = null)

/** A payment that went through online: the method, the amount, and whether it was NetLet's test page, which took no money. */
@Serializable
data class PaidOnline(val method: String, val amount: Money, val test: Boolean = false)

/**
 * The QR the driver scans at the door and the code under it (`handover`).
 * `url` is the delivery portal's scan address, so a driver's own camera opens
 * it; null on a server that cannot say where that is, when the token itself is
 * the QR.
 */
@Serializable
data class OrderHandover(val token: String, val code: String, val url: String? = null) {
    /** "ABCD EFGH", as it is drawn and read aloud (`formatHandoverCode`). */
    val spacedCode: String get() = if (code.length == 8) code.take(4) + " " + code.takeLast(4) else code

    /** What the QR holds. */
    val qrText: String get() = url ?: token
}

/** A payment started on NetLet's test page (`orders.paymentStart`). */
@Serializable
data class StartedPayment(val paymentId: Int, val reference: String, val method: String, val amount: Money)

/** One of the shopper's own payments, as the test page draws it: started, paid, failed or refunded. */
@Serializable
data class TestPayment(val paymentId: Int, val reference: String, val method: String, val amount: Money, val status: String, val test: Boolean = true)

/** Whether a change is still open on the order, and why not when it is not. */
@Serializable
data class OrderChangeState(val changeable: Boolean = false, val reason: String? = null)

/** A return request on one of the order's items, as the order sends it. */
@Serializable
data class OrderReturnRef(
    val orderItemId: Int,
    val status: String,
    val id: Int = 0,
    val kind: String = "refund",
    val reason: String = "",
    val decidedBy: String? = null,
    val declineReason: String? = null,
    val refundAmount: Money? = null,
    /** What of it went back to the gift card and points by itself. */
    val storedBack: Money? = null,
    val refundPaidAt: String? = null,
    val replacementReference: String? = null,
    val createdAt: String? = null,
) {
    /** Withdrawable until the item has been collected, as the web and the iPhone offer it. */
    val mayWithdraw: Boolean get() = id > 0 && status in setOf("requested", "review", "approved")
}

/**
 * What a refunded return says: the money, and what went back to the gift card
 * and points by itself, each only when there is some (the web's `refundSaid`).
 */
data class RefundSaid(val cash: Money?, val stored: Money?) {
    companion object {
        fun of(amount: Money?, storedBack: Money?): RefundSaid {
            val stored = storedBack?.takeIf { it.fils > 0 }
            val cash = amount ?: Money.ZERO
            return RefundSaid(cash.takeIf { it.fils > 0 || stored == null }, stored)
        }
    }
}

/** What the order's address moved to, and what the driver now collects (`orders.changeAddress`). */
@Serializable
data class AddressMoved(val addressLine: String = "", val owed: Money)

@Serializable
data class CancelState(val cancellable: Boolean, val reason: String? = null)

@Serializable
data class OrderSteps(val placedAt: String? = null, val cancelled: Boolean = false, val parcels: List<Parcel> = emptyList()) {
    @Serializable data class Parcel(
        val key: String,
        val vendorName: String? = null,
        val destinationLabel: String? = null,
        val fast: Boolean = false,
        val lineIds: List<Int> = emptyList(),
        val items: Int = 0,
        /** placed, preparing, shipped or delivered. */
        val step: String,
        val deliveredAt: String? = null,
        val promise: Promise? = null,
    )
    /** The store's own estimate: a window, a day, made to order or a pre-order. */
    @Serializable data class Promise(val kind: String, val from: String? = null, val to: String? = null, val at: String? = null, val late: Boolean = false)
}

/** Whether an item can go back now, and until when (`returnStateFor`). */
@Serializable
data class ReturnState(val returnable: Boolean, val reason: String? = null, val closesAt: String? = null, val daysLeft: Int? = null)

@Serializable
data class RequestedReturn(val status: String, val declineReason: String? = null)

@Serializable
data class BuyAgainAnswer(val cartId: String? = null, val added: Int = 0, val skipped: List<Skipped> = emptyList()) {
    @Serializable data class Skipped(val title: String, val reason: String)
}

/** One of the shopper's return requests, across every order (`orders.myReturns`). */
@Serializable
data class ShopperReturn(
    val id: Int,
    val orderItemId: Int,
    val kind: String,
    val reason: String,
    val status: String,
    val declineReason: String? = null,
    val refundAmount: Money? = null,
    /** What of it went back to the gift card and points by itself. */
    val storedBack: Money? = null,
    val refundPaidAt: String? = null,
    val replacementReference: String? = null,
    val createdAt: String,
    val orderReference: String,
    val productTitle: String,
    val variantTitle: String? = null,
    val quantity: Int = 1,
    val photo: String? = null,
)

/** A governorate and its areas, Kuwait's list (`kuwait.json`). */
@Serializable
data class Governorate(val id: String, val label: String, val labelAr: String) {
    fun label(language: Language) = if (language == Language.AR) labelAr else label
}

@Serializable
data class AreaName(val en: String, val ar: String) {
    fun name(language: Language) = if (language == Language.AR) ar else en
}

@Serializable
data class Kuwait(
    val governorates: List<Governorate>,
    val areas: Map<String, List<AreaName>>,
    val requiredParts: List<String> = listOf("area", "block", "street", "building"),
    val partMax: Map<String, Int> = emptyMap(),
    /** What each part is called in a line, by language ("Block", "قطعة"). */
    val partLabels: Map<String, Map<String, String>> = emptyMap(),
    /** Kuwait's box: a pin outside it is refused (`pinProblem`). */
    val bounds: Bounds = Bounds(28.5, 30.15, 46.5, 48.6),
    /** Where the map opens with no governorate chosen. */
    val centre: Pin = Pin(29.3759, 47.9774),
    /** Where the map opens on a governorate chosen. */
    val governorateCentres: Map<String, Pin> = emptyMap(),
) {
    /** An area's name in a language, found by its English name in any governorate; else as given. */
    fun areaName(area: String, language: Language): String =
        areas.values.asSequence().flatten().firstOrNull { it.en.equals(area, ignoreCase = true) }?.name(language) ?: area
}

/** Kuwait's box (`Shared/commerce/geo.ts`'s `KUWAIT_BOUNDS`). */
@Serializable
data class Bounds(val south: Double, val north: Double, val west: Double, val east: Double) {
    fun contains(pin: Pin) = pin.lat in south..north && pin.lng in west..east
}

/** A notice in the inbox: a message key and its params, said in the page's language when it is read. */
@Serializable
data class Notice(
    val id: Int,
    val kind: String,
    val messageKey: String,
    /** As the server sent them: a number is a param as well as a word (the iPhone's `LooseText`). */
    @kotlinx.serialization.SerialName("params") val raw: Map<String, kotlinx.serialization.json.JsonElement> = emptyMap(),
    val link: String? = null,
    val read: Boolean = false,
    val createdAt: String,
) {
    val params: Map<String, String>
        get() = raw.mapNotNull { (name, value) -> (value as? kotlinx.serialization.json.JsonPrimitive)?.takeUnless { it is kotlinx.serialization.json.JsonNull }?.content?.let { name to it } }.toMap()

    /**
     * Each param in the page's language — `store` reads `storeAr` on the
     * Arabic page where there is one — and every money param drawn as money
     * (the web's `noticeValues`, the iPhone's `Notice.values`).
     */
    fun params(language: Language, moneyParams: Collection<String> = MONEY_PARAMS): Map<String, String> = params.filterKeys { !it.endsWith("Ar") }
        .mapValues { (name, value) ->
            val shown = if (language == Language.AR) params[name + "Ar"]?.takeIf { it.isNotBlank() } ?: value else value
            if (name in moneyParams) com.netlet.marketplace.core.Money.parse(shown)?.formatted(language) ?: shown else shown
        }

    companion object {
        /** `MONEY_PARAMS` in `Shared/commerce/notices.ts`, as `rules.json` carries it. */
        val MONEY_PARAMS = setOf("price", "amount", "total")
    }
}

@Serializable
data class NoticePage(val entries: List<Notice> = emptyList(), val total: Int = 0, val unread: Int = 0, val page: Int = 1, val pageSize: Int = 20)

@Serializable
data class ProfileDetails(
    val firstName: String? = null,
    val lastName: String? = null,
    val phone: String? = null,
    val gender: String? = null,
    val birthday: String? = null,
)

@Serializable
data class WishlistSummary(
    val id: Int,
    val title: String,
    val visibility: String,
    val itemCount: Int = 0,
    val phone: String? = null,
    /** The newest few products on it, newest first — the photos on its card, on the owner's word; absent from an older server. */
    val previewIds: List<String> = emptyList(),
) {
    val isPublic: Boolean get() = visibility == "public"
}

@Serializable
data class WishlistDetail(val list: Head, val items: List<Item> = emptyList()) {
    @Serializable data class Head(val id: Int, val title: String, val visibility: String, val ownerName: String? = null)
    @Serializable data class Item(
        val id: Int,
        val productId: String,
        val note: String? = null,
        val quantity: Int = 1,
        /** Who a gift that has arrived is from, as its giver chose (migration 0092) — never before it arrives. */
        val giftFrom: GiftFrom? = null,
    )

    /** The giver's name, or null for one who stayed anonymous. */
    @Serializable data class GiftFrom(val name: String? = null)
}

/** Where `wishlists.moveItem` put an item: a list of the other kind (and whether it was made) or Saved items. */
@Serializable
data class WishMoveAnswer(val to: String, val listId: Int? = null, val title: String? = null, val created: Boolean = false)

@Serializable
data class WishAnswer(val listId: Int, val title: String, val created: Boolean = false)

@Serializable
data class UnwishAnswer(val lists: Int = 0)

/** The account's NetLet points (`rewards.mine`): one point is one fils. */
@Serializable
data class Rewards(
    val code: String,
    val balance: Int,
    val held: Int? = null,
    val nextRelease: String? = null,
    val spendValue: Money,
    val cashOutValue: Money,
    val cashOut: CashOut,
    val minimumCashOut: Int,
    val invited: Int = 0,
    val qualified: Int = 0,
    val entries: List<Entry> = emptyList(),
) {
    @Serializable data class CashOut(val ok: Boolean, val shortBy: Int? = null)
    @Serializable data class Entry(
        val id: Int,
        val points: Int,
        val reason: String,
        val orderReference: String? = null,
        val settledAt: String? = null,
        val availableAt: String? = null,
        val createdAt: String,
    )
}

@Serializable
data class NoticePreference(val kind: String, val enabled: Boolean)

@Serializable
data class NoticeChannels(val email: Boolean)

/** One of the shopper's conversations with NetLet (`support.mine`). */
@Serializable
data class SupportConversation(val id: Int, val topic: String, val orderReference: String? = null, val status: String, val lastMessageAt: String, val unread: Boolean = false)

/** A conversation: what the shopper wrote, the automatic answer (message keys) and NetLet's people's replies. */
@Serializable
data class SupportThread(val id: Int, val topic: String, val orderReference: String? = null, val status: String, val messages: List<Message> = emptyList()) {
    @Serializable data class Message(val id: Int, val author: String, val body: String? = null, val answer: List<Part>? = null, val createdAt: String)
    @Serializable data class Part(val key: String, val params: Map<String, kotlinx.serialization.json.JsonElement> = emptyMap()) {
        val words: Map<String, String> get() = params.mapNotNull { (name, value) -> (value as? kotlinx.serialization.json.JsonPrimitive)?.takeUnless { it is kotlinx.serialization.json.JsonNull }?.content?.let { name to it } }.toMap()
    }
}

@Serializable
data class OpenedSupport(val id: Int)

/** How to reach a person at NetLet (`support.channels`): each only where it is set. */
@Serializable
data class ShopContact(
    val whatsapp: String? = null,
    val phone: String? = null,
    val email: String? = null,
    /** Who runs the shop, the invoices' own issuer, when it is recorded. */
    val company: Company? = null,
) {
    @Serializable data class Company(val name: String, val nameAr: String? = null, val licence: String? = null)
}

/** Whether a line may be rated, and why not (`reviewEligibility` on an order line). */
@Serializable
data class ReviewEligibility(val allowed: Boolean, val reason: String? = null)

/** The shopper's own review: `published`, `waiting` for its quick check, or `removed`. */
@Serializable
data class MyReview(
    val id: Int,
    val rating: Int,
    val title: String? = null,
    val body: String? = null,
    val photos: List<String> = emptyList(),
    val state: String = "published",
)

/** What writing or changing a review answers: where it stands now. */
@Serializable
data class ReviewOutcome(val state: String)

/** A product's published reviews (`reviews.forProduct`): the page asked for, the summary over all of them, how many are written. */
@Serializable
data class ProductReviewsPage(val total: Int = 0, val summary: Summary? = null, val items: List<Item> = emptyList()) {
    /** Every visible rating: how many, their average, and how many gave each star (keys "1" to "5"). */
    @Serializable
    data class Summary(val count: Int, val average: Double, val distribution: Map<String, Int> = emptyMap())

    @Serializable
    data class Item(
        val id: Int,
        val rating: Int,
        val title: String? = null,
        val body: String? = null,
        val author: String? = null,
        val createdAt: String,
        val vendorReply: String? = null,
        val verifiedPurchase: Boolean = true,
        val photos: List<String> = emptyList(),
    )
}

/**
 * Each star's share in whole percentages that add up to a hundred — the
 * website's `distributionPercent`, the largest remainders rounded up, a tie
 * going to the higher star. A star nobody chose is nothing.
 */
fun distributionPercent(summary: ProductReviewsPage.Summary, maxStars: Int = 5): Map<Int, Int> {
    val out = (1..maxStars).associateWith { 0 }.toMutableMap()
    if (summary.count == 0) return out
    val exact = (1..maxStars).map { star -> star to (summary.distribution["$star"] ?: 0) * 100.0 / summary.count }
    var given = 0
    for ((star, value) in exact) { out[star] = kotlin.math.floor(value).toInt(); given += out.getValue(star) }
    val order = exact.sortedWith(compareByDescending<Pair<Int, Double>> { it.second - kotlin.math.floor(it.second) }.thenByDescending { it.first })
    for ((star, _) in order) {
        if (given >= 100) break
        out[star] = out.getValue(star) + 1
        given++
    }
    return out
}
