package com.netlet.marketplace.model

import com.netlet.marketplace.core.Money
import kotlinx.serialization.Serializable

/**
 * A return or exchange on the seller's desk (`returns.list`), with the acts the
 * server says it may take next (`returnActions` in
 * `Shared/commerce/returnRequests.ts`) — the page offers only those, so it can
 * never draw a button the API refuses. The iPhone's `ReturnCase`.
 */
@Serializable
data class ReturnCase(
    val id: Int,
    val reference: String,
    val productTitle: String,
    val quantity: Int = 1,
    val lineTotal: Money,
    val vendorName: String? = null,
    val kind: String,
    val reason: String,
    val note: String? = null,
    val status: String,
    val decidedBy: String? = null,
    val declineReason: String? = null,
    val refundAmount: Money? = null,
    /** What of it went back to the gift card and points by itself. */
    val storedBack: Money? = null,
    /** What receiving it now gives back, while it is on its way to the store. */
    val willRefund: ReturnBack? = null,
    val refundPaidAt: String? = null,
    val replacementReference: String? = null,
    val destination: Destination? = null,
    val contactName: String? = null,
    val contactPhone: String? = null,
    val addressLine: String? = null,
    val createdAt: String,
    val actions: List<String> = emptyList(),
    /** What a model read in an "other" note, and its suggestion (3.5.2) — a reading, never a decision. */
    val aiSummary: String? = null,
    val aiSuggestion: String? = null,
    /** The seller's answer while NetLet confirms it, or after. */
    val vendorResponse: String? = null,
) {
    @Serializable data class Destination(val addressLine: String? = null)

    /** In `review`, the decline reason is the seller's proposal (`sellerProposal`). */
    val proposal: String? get() = if (status == "review") (if (declineReason == null) "approve" else "decline") else null

    /** Where to collect it from: a line sent elsewhere is collected from there. */
    val collectFrom: String
        get() = com.netlet.marketplace.ui.account.doorLine(contactName, contactPhone, destination?.addressLine ?: addressLine, contactFirst = true)
}

/** What receiving a return came to (`returns.receive`): a refund, or an exchange sent out as a new order. */
@Serializable
data class ReturnReceived(val outcome: String, val replacementReference: String? = null, val refundAmount: Money? = null, val storedBack: Money? = null)

/** A returned item's share of what the shopper really paid: in money, and to the gift card and points. */
@Serializable
data class ReturnBack(val cash: Money, val stored: Money) {
    val total: Money get() = cash + stored

    /** What the desk's question adds about where the refund goes, as keys and their amounts. */
    fun deskNotes(price: Money): List<Pair<String, Map<String, Money>>> = buildList {
        if (total < price) add("admin.returnsLessCode" to mapOf("price" to price))
        if (stored.fils > 0) {
            if (cash.fils == 0L) add("admin.returnsAllStored" to emptyMap())
            else add("admin.returnsSplit" to mapOf("cash" to cash, "stored" to stored))
        }
    }
}

/** A model's reading of an "other" note, asked again from the desk (`returns.read`). */
@Serializable
data class ReturnReading(val summary: String, val suggestion: String)

/** The returns desk's words, by the server's own codes — the iPhone's `ReturnWords`. */
object ReturnWords {
    fun reason(reason: String) = when (reason) {
        "damaged" -> "returns.reasonDamaged"
        "defective" -> "returns.reasonDefective"
        "wrongItem" -> "returns.reasonWrongItem"
        "notAsDescribed" -> "returns.reasonNotAsDescribed"
        "tooSmall" -> "returns.reasonTooSmall"
        "tooLarge" -> "returns.reasonTooLarge"
        "changedMind" -> "returns.reasonChangedMind"
        else -> "returns.reasonOther"
    }

    fun suggestion(suggestion: String) = when (suggestion) {
        "decline" -> "returns.suggestDecline"
        "exchange" -> "returns.suggestExchange"
        else -> "returns.suggestApprove"
    }

    fun status(status: String) = when (status) {
        "review" -> "returns.statusReview"
        "approved" -> "returns.statusApproved"
        "declined" -> "returns.statusDeclined"
        "collected" -> "returns.statusCollected"
        "refunded" -> "returns.statusRefunded"
        "exchanged" -> "returns.statusExchanged"
        "cancelled" -> "returns.statusCancelled"
        else -> "returns.statusRequested"
    }

    fun tone(status: String) = when (status) {
        "requested", "review" -> "warning"
        "approved", "collected" -> "navy"
        "refunded", "exchanged" -> "good"
        "declined" -> "danger"
        else -> "neutral"
    }
}

/** A shopper's request for a special price, as the seller answers it (`offers.inbox`). */
@Serializable
data class PriceAsk(
    val id: Int,
    val state: String,
    val productTitle: String,
    val variantTitle: String? = null,
    val vendorName: String? = null,
    val listPrice: Money,
    val askedPrice: Money,
    val offeredPrice: Money? = null,
    val quantity: Int = 1,
    val shopperNote: String? = null,
    val vendorNote: String? = null,
    val createdAt: String,
    /** "store" for a price the store sent to a cart (migration 0094), which the inbox lists as sent rather than asked. */
    val startedBy: String? = null,
) {
    val sentByStore: Boolean get() = startedBy == "store"

    /** The pill's words and tone: an open request waits on the store. */
    val stateKey: String
        get() = if (state == "offered" && sentByStore) "admin.offersSentToCart" else when (state) {
            "pending" -> "admin.offersOpenOnly"
            "offered" -> "admin.offersAnswered"
            "declined" -> "offers.statusDeclined"
            "expired" -> "offers.statusExpired"
            "withdrawn" -> "offers.statusWithdrawn"
            else -> "offers.statusUsed"
        }

    val tone: String get() = when (state) { "pending" -> "warning"; "offered" -> "good"; "used" -> "navy"; else -> "neutral" }
}

@Serializable data class PriceAskCounts(val open: Int, val all: Int)

@Serializable
data class PriceAskPage(val rows: List<PriceAsk>, val total: Int, val page: Int, val pageSize: Int, val counts: PriceAskCounts? = null)

/**
 * One of the store's products in a signed-in shopper's cart
 * (`offers.cartInterest`), naming nobody, with what the store may do about it:
 * `send` a price, `answer` the shopper's own request in Price requests, or say
 * the price they already `held`.
 */
@Serializable
data class CartInterest(
    val lineId: Int,
    val productTitle: String,
    val productTitleAr: String? = null,
    val variantTitle: String = "Default",
    val image: String? = null,
    val quantity: Int = 1,
    val listPrice: Money,
    val addedAt: String,
    val offer: HeldPrice? = null,
    val action: String,
) {
    @Serializable data class HeldPrice(val state: String, val price: Money? = null, val expiresAt: String? = null, val startedBy: String = "shopper")

    fun title(arabic: Boolean) = if (arabic && !productTitleAr.isNullOrBlank()) productTitleAr else productTitle

    /** A lone "Default" names nothing a shopper chose. */
    val variantLabel: String? get() = variantTitle.takeUnless { it.isBlank() || it == "Default" }
}

/** A page of them, and whether migration 0094 is pasted. */
@Serializable
data class CartInterestPage(val rows: List<CartInterest>, val total: Int, val page: Int, val pageSize: Int, val ready: Boolean = true)

@Serializable data class SentCartPrice(val offerId: Int, val expiresAt: String)

/** A store's price for a cart: below the listed price and above nothing, in whole fils (`acceptableStorePrice`). */
object CartInterestRules {
    fun acceptable(typed: String, listed: Money): Boolean {
        val amount = PriceRequest.typedAmount(typed) ?: return false
        val fils = Money.parseFils(amount) ?: return false
        return fils in 1 until listed.fils
    }
}

/**
 * What is ready to pay a store (`finance.payoutBatches`): every order the
 * schedule says has come due and has not been paid, less placement and
 * packing fees and anything clawed back. Nobody assembles it by hand.
 */
@Serializable
data class PayoutBatch(
    val vendorId: Int,
    val vendorName: String,
    val iban: String? = null,
    val total: Money,
    val payable: Boolean,
    /** The payout account changed in the last 72 hours: nothing is paid out until then (`payoutHold.ts`). None before 0098. */
    val heldUntil: String? = null,
    val lines: List<Line> = emptyList(),
) {
    @Serializable data class Line(val orderId: Int? = null, val reference: String, val amount: Money, val kind: String = "payout")

    /** Ready to be prepared now: something to send and no hold on the account. */
    val preparable: Boolean get() = payable && heldUntil == null
}

/** A transfer frozen before the money moves (`finance.preparedPayouts`): never recomputed after. */
@Serializable
data class PreparedRun(
    val id: Int,
    val vendorName: String,
    val total: Money,
    val iban: String? = null,
    val preparedAt: String? = null,
    val fileReference: String? = null,
)

@Serializable
data class PreparedRuns(val rows: List<PreparedRun>, val total: Int, val page: Int, val pageSize: Int, val unfiled: Int = 0)

/** A bank file of prepared transfers (`finance.payoutFiles`). */
@Serializable
data class BankFile(val id: Int, val reference: String, val createdAt: String, val waiting: Int, val sent: Int, val cancelled: Int, val total: Money)

@Serializable
data class BankFiles(
    val rows: List<BankFile>,
    val total: Int,
    val page: Int,
    val pageSize: Int,
    /** Why the ISO 20022 file cannot be made, when it cannot (a message key). */
    val pain001: String? = null,
)

/** A payout already sent or being sent (`finance.payoutHistory`). */
@Serializable
data class PayoutRun(
    val id: Int,
    val vendorName: String,
    val total: Money,
    val status: String,
    val bankReference: String? = null,
    val iban: String? = null,
    val preparedAt: String? = null,
    val paidAt: String? = null,
    val lines: List<Line> = emptyList(),
) {
    @Serializable data class Line(val reference: String, val amount: Money)
}

@Serializable
data class PayoutRunPage(val rows: List<PayoutRun>, val total: Int, val page: Int, val pageSize: Int)

/** When an order's money comes to its seller (`finance.payoutsDue`, `payoutSchedule.ts`). */
@Serializable
data class PayoutDue(
    val orderId: Int,
    val reference: String,
    val vendorId: Int,
    val vendorName: String,
    val owed: Money,
    val paid: Money,
    val sending: Money,
    val due: Due,
) {
    @Serializable data class Due(val state: String, val window: Window? = null, val overdue: Boolean? = null, val delivery: Boolean? = null)
    @Serializable data class Window(val from: String, val to: String)
}

@Serializable data class PreparedAll(val prepared: Int, val skipped: List<String> = emptyList())
@Serializable data class PreparedOne(val total: Money)
@Serializable data class MadeFile(val reference: String, val transfers: Int)
@Serializable data class MarkedSent(val runs: Int)
/** A bank file's contents, to hand to the bank (`finance.downloadPayoutFile`). */
@Serializable data class PayoutFileContent(val filename: String, val mimeType: String, val content: String)

/** How an order's payout is said on the schedule — the iPhone's `dueState`, the web's `PayoutsDue`. */
object PayoutWords {
    /** What the line says, and how loud: `tone` is "muted", "body", "navy" or "danger". */
    data class Said(val key: String, val params: Map<String, String> = emptyMap(), val tone: String, val loud: Boolean = false, val overdue: Boolean = false)

    fun dueState(row: PayoutDue, date: (String) -> String): Said {
        val paid = row.paid.fils
        val sending = row.sending.fils
        val owed = row.owed.fils
        if (paid > 0 && paid >= owed) return Said("admin.payoutSent", tone = "muted")
        if (sending > 0 && paid + sending >= owed) return Said("admin.payoutBeingSent", tone = "navy")
        if (row.due.state == "refunded") return Said("admin.payoutRefunded", tone = "muted")
        // A due order whose every line came back owes nothing; "Overdue" against KWD 0 would say otherwise.
        if (row.due.state == "due" && owed <= 0 && paid == 0L && sending == 0L) return Said("admin.payoutNothingOwed", tone = "muted")
        if (row.due.state == "unpaid") return Said(if (row.due.delivery == true) "admin.payoutAwaitDelivery" else "admin.payoutUnpaid", tone = "muted")
        val window = row.due.window ?: return Said("admin.payoutUnpaid", tone = "muted")
        val from = date(window.from)
        if (row.due.state == "held") return Said("admin.payoutHeld", mapOf("from" to from), tone = "body")
        val said = if (window.from == window.to) Said("admin.payoutDueOn", mapOf("from" to from), tone = "navy")
        else Said("admin.payoutDueBetween", mapOf("from" to from, "to" to date(window.to)), tone = "navy")
        return if (row.due.overdue == true) said.copy(tone = "danger", loud = true, overdue = true) else said
    }

    /** No figure before the money exists (`owedIsKnown`): "KWD 0" over "Waiting on payment" read as owed nothing. */
    fun owedIsKnown(row: PayoutDue) = row.due.state != "unpaid"
}

/** A discount code on the codes desk (`orders.vouchers`): what it takes off, what it covers and who pays (0074). */
@Serializable
data class DiscountCode(
    val id: Int,
    val code: String,
    /** "percent" or "fixed". */
    val kind: String,
    val value: String,
    val minSpend: String? = null,
    val endsAt: String? = null,
    val maxRedemptions: Int? = null,
    val perShopper: Int = 1,
    val used: Int = 0,
    val scope: String = "order",
    val vendorId: Int? = null,
    val vendorName: String? = null,
    val fundedBy: String = "netlet",
    val productIds: List<Int> = emptyList(),
)

@Serializable
data class GiftCardRow(val id: Int, val code: String, val initialBalance: Money, val remaining: Money, val expiresAt: String? = null, val note: String? = null)

@Serializable
data class Vouchers(
    val codes: List<DiscountCode> = emptyList(),
    val cards: List<GiftCardRow> = emptyList(),
    /** How many there are, matching the search: each list is the newest hundred. */
    val codeCount: Int? = null,
    val cardCount: Int? = null,
)

@Serializable data class MintedCard(val code: String)

/**
 * A code's boxes, held to the server's own rules (`Shared/commerce/vouchers.ts`)
 * so each problem is said under its box before Save sends anything.
 */
object CodeRules {
    const val MAX_CODE_REDEMPTIONS = 1_000_000
    const val MAX_PER_SHOPPER = 100
    private val AMOUNT = Regex("^\\d{1,9}(\\.\\d{1,3})?$")

    fun isAmount(text: String) = AMOUNT.matches(text.trim())

    /** A code is at least three letters or digits. */
    fun codeProblem(code: String): String? = if (code.trim().length >= 3) null else "admin.codeNeedCode"

    /** It takes off something, and a percentage at most a hundred (`codeValueProblem`). */
    fun valueProblem(kind: String, value: String): String? {
        val typed = ListingChecks.fold(value).trim()
        if (!isAmount(typed) || (typed.toDoubleOrNull() ?: 0.0) <= 0.0) return "admin.codeNeedValue"
        return if (kind == "percent" && (typed.toDoubleOrNull() ?: 0.0) > 100.0) "admin.codePercentTooHigh" else null
    }

    /** A whole number from one to the ceiling, or nothing where nothing means no limit (`codeLimitProblem`). */
    fun limitProblem(text: String, max: Int, optional: Boolean): String? {
        val typed = ListingChecks.fold(text).trim()
        if (typed.isEmpty()) return if (optional) null else "admin.codeLimitRange"
        val number = typed.takeIf { it.all(Char::isDigit) }?.toLongOrNull()
        return if (number != null && number in 1..max) null else "admin.codeLimitRange"
    }

    fun minSpendProblem(text: String): String? {
        val typed = ListingChecks.fold(text).trim()
        return if (typed.isEmpty() || isAmount(typed)) null else "admin.codeNeedMinSpend"
    }

    /** What the code covers is complete: a store for a store's or products' code, and products chosen for the latter. */
    fun shapeProblem(scope: String, netlet: Boolean, store: Int?, products: List<Int>): String? = when {
        scope == "order" -> if (netlet) null else "promotion.orderIsNetlet"
        store == null -> "promotion.needsStore"
        scope == "products" && products.isEmpty() -> "promotion.needsProducts"
        else -> null
    }

    /** A percentage shown as typed, without the server's trailing zeros ("10.00" is 10). */
    fun trimmedRate(value: String): String = value.trimEnd('0').trimEnd('.').ifEmpty { "0" }

    /** The Kuwaiti day an end-of-day instant names ("2026-12-31T20:59:59.999Z" is the 31st). */
    fun kuwaitDay(iso: String): String? = runCatching {
        java.time.Instant.parse(iso).atOffset(java.time.ZoneOffset.ofHours(3)).toLocalDate().toString()
    }.getOrNull()
}

/**
 * Somebody who can sign in to the store (`inventory.vendors.members`). An
 * account made with a phone alone has no email (migration 0077), so it is
 * named by its number.
 */
@Serializable
data class StoreMember(
    val id: Int,
    val userId: Int,
    val role: String,
    val email: String? = null,
    val name: String? = null,
    val phone: String? = null,
) {
    /** How to reach it: the email, else the number as people read one (`contactLine`). */
    val contact: String? get() = email?.takeIf(String::isNotEmpty) ?: phone?.takeIf(String::isNotEmpty)?.let { com.netlet.marketplace.ui.account.displayNumber(it) }

    /** What it is called: the name, else the email or the number, else its number in NetLet's records (`accountName`). */
    val shownName: String get() = name?.takeIf(String::isNotEmpty) ?: contact ?: "#$userId"
}

/** A store rank's name and what it lets somebody do (`TeamWords` in the iPhone app). */
object TeamWords {
    val RANKS = listOf("staff", "manager", "owner")

    fun role(role: String) = when (role) {
        "owner" -> "admin.roleOwner"
        "manager" -> "admin.roleManager"
        else -> "admin.roleStaff"
    }

    fun note(role: String) = when (role) {
        "owner" -> "admin.roleOwnerNote"
        "manager" -> "admin.roleManagerNote"
        else -> "admin.roleStaffNote"
    }
}

/** The ways a store takes (`storePayments.get`): cash on delivery and its limit, and the online ways it chose. */
@Serializable
data class StorePaymentsView(
    val vendorId: Int,
    val name: String,
    val nameAr: String? = null,
    /** Whether the online choices can be saved: false until 0093 is pasted. */
    val ready: Boolean = true,
    val cod: Boolean = true,
    val codCeiling: String? = null,
    val online: List<String> = emptyList(),
    val methods: List<String> = emptyList(),
    /** Whether checkout takes the online ways yet. It does not. */
    val live: Boolean = false,
)

/** A store's ways to pay, the rule both sides ask (`Shared/commerce/storePayments.ts`). */
object StorePay {
    val ONLINE = listOf("knet", "card", "apple_pay")
    private val AMOUNT = Regex("^\\d{1,9}(\\.\\d{1,3})?$")

    /** The dictionary's word for a way to pay. */
    fun key(method: String) = "storePay.method.$method"

    /** The online ways named, once each and in the shop's order. */
    fun clean(values: List<String>): List<String> = ONLINE.filter { it in values }

    /** Those that work today, and those that are coming (`payLine`): cash always, the online ways once checkout takes them. */
    fun line(methods: List<String>, live: Boolean): Pair<List<String>, List<String>> =
        methods.filter { it == "cod" || live } to methods.filter { it != "cod" && !live }

    /** What saving would be refused for: a store keeps one way at least. */
    fun problem(cod: Boolean, online: List<String>): String? = if (cod || clean(online).isNotEmpty()) null else "storePay.needOne"

    /** A cash limit is an amount or nothing; only asked while cash is on. */
    fun ceilingProblem(cod: Boolean, typed: String): String? {
        val text = ListingChecks.fold(typed).trim()
        return if (!cod || text.isEmpty() || AMOUNT.matches(text)) null else "storePay.badCeiling"
    }
}

/**
 * One of a store's documents as the server lists it
 * (`Backend/src/services/storeDocuments.ts`). The server decides what each
 * person may do and says so on the row: `mayRemove` is the Remove button,
 * `netletOnly` is only ever true in NetLet's own list, and `expiry` is where
 * the paper's last day stands on Kuwait's calendar today.
 */
@Serializable
data class StoreDocument(
    val id: Int,
    val kind: String,
    val title: String? = null,
    val fileName: String,
    val contentType: String,
    val byteSize: Int,
    val expiresOn: String? = null,
    val expiry: Expiry = Expiry("none"),
    val netletOnly: Boolean = false,
    /** `netlet`, `store`, or null once the account that added it is gone. */
    val by: String? = null,
    val uploader: String? = null,
    val mayRemove: Boolean = false,
    val createdAt: String,
) {
    @Serializable
    data class Expiry(val kind: String, val days: Int? = null)

    val needsAttention: Boolean get() = expiry.kind == "expired" || expiry.kind == "soon"
}

@Serializable
data class StoreDocumentList(
    /** False until the table exists on the server: the section says it is not open yet. */
    val ready: Boolean = true,
    /** Whether the person asking is NetLet, who may also keep a file from the store. */
    val netlet: Boolean = false,
    /** How many more files this store can hold. */
    val room: Int = 0,
    val documents: List<StoreDocument> = emptyList(),
)

/** A file's size as people read one (`DocumentWords.size`): megabytes to one decimal from a million, else whole kilobytes. */
object FileSize {
    fun key(bytes: Int): Pair<String, String> =
        if (bytes >= 1_000_000) "documents.sizeMb" to String.format(java.util.Locale.ROOT, "%.1f", bytes / 1_000_000.0)
        else "documents.sizeKb" to maxOf(1, Math.round(bytes / 1000.0).toInt()).toString()
}


/**
 * A set sold together for less (`inventory.bundles.list` and `.asked`): its
 * price as the shop quotes it (the sum of its members' shares, a fil or two
 * under the figure typed and never over), what it costs bought separately,
 * and, for a set holding another store's product, each store's answer.
 */
@Serializable
data class BundleRow(
    val id: Int,
    val name: String,
    val nameAr: String? = null,
    /** The store the set belongs to, or none for one of NetLet's own. */
    val vendorId: Int? = null,
    val bundlePrice: Money,
    val separately: Money = Money.ZERO,
    val active: Boolean,
    val crossVendor: Boolean = false,
    val members: List<Member> = emptyList(),
    val ownerName: String? = null,
    val ownerNameAr: String? = null,
    val agreement: Agreement? = null,
    /** On `inventory.bundles.asked` alone: this store's own answer. */
    val myState: String? = null,
) {
    @Serializable
    data class Member(
        val productTitle: String,
        val productTitleAr: String? = null,
        val vendorId: Int? = null,
        val variantId: Int? = null,
        val quantity: Int? = null,
        /** What one costs on its own, and inside the set. */
        val unitPrice: Money? = null,
        val bundleUnitPrice: Money? = null,
    )

    /** Each store asked about a set made with its products (3.3.11), and its answer. */
    @Serializable
    data class Agreement(val asked: List<Asked> = emptyList(), val agreed: Boolean = true, val declined: Boolean = false) {
        @Serializable
        data class Asked(val vendorId: Int, val vendorName: String? = null, val vendorNameAr: String? = null, val state: String, val note: String? = null)
    }

    fun shownName(arabic: Boolean) = if (arabic) nameAr?.takeIf(String::isNotBlank) ?: name else name
}

/** A set's rules, the server's own (`Shared/commerce/bundles.ts`). */
object BundleRules {
    /** A decline needs the store's words, and words are at most `noteMax` long (`bundleAnswerProblem`). */
    fun answerProblem(state: String, note: String?, noteMax: Int): String? {
        val words = note.orEmpty().trim()
        if (words.length > noteMax) return "bundle.noteTooLong"
        if (state == "declined" && words.isEmpty()) return "bundle.declineNeedsNote"
        return null
    }

    /** What the set's members come to bought separately, in fils. */
    fun separately(members: List<Pair<Money, Int>>): Long = members.sumOf { (price, quantity) -> price.fils * quantity }

    /** What a set's boxes still need, in the order they are drawn: a name, a price, two items, and a saving. */
    fun problems(name: String, price: String, items: Int, separatelyFils: Long): Map<String, String> {
        val found = linkedMapOf<String, String>()
        if (name.isBlank()) found["name"] = "admin.bundleNeedName"
        val typed = ListingChecks.fold(price).trim()
        val fils = if (CodeRules.isAmount(typed)) Money.parse(typed)?.fils else null
        if (fils == null) found["price"] = "admin.bundleNeedPrice"
        else if (items >= 2 && fils >= separatelyFils) found["price"] = "bundle.noSaving"
        if (items < 2) found["items"] = "bundle.tooFew"
        return found
    }
}

/**
 * A warranty claim on the desk (`warranty.list`, migration 0072): what the
 * shopper filed, the store's own warranty words beside it, where it stands,
 * and the buttons the server allows (`warrantyActions`). The shopper is a
 * first name and nothing else — a store needs to know who, never how to
 * reach them.
 */
@Serializable
data class WarrantyDeskClaim(
    val id: Int,
    val reference: String,
    val productTitle: String,
    val variantTitle: String? = null,
    val quantity: Int = 1,
    val deliveredAt: String? = null,
    val vendorName: String? = null,
    val status: String = "open",
    val problem: String = "",
    val photos: List<String> = emptyList(),
    val remedy: String? = null,
    val response: String? = null,
    val shopper: String? = null,
    val terms: String? = null,
    val createdAt: String,
    /** waiting, repairing, returning, done, declined or withdrawn (`claimStage`). */
    val stage: String = "waiting",
    /** accept, decline, complete. */
    val actions: List<String> = emptyList(),
)

/** A claim's words, the server's own (`Shared/commerce/warranty.ts`). */
object WarrantyWords {
    fun stage(stage: String) = when (stage) {
        "repairing" -> "warranty.stageRepairing"
        "returning" -> "warranty.stageReturning"
        "done" -> "warranty.stageDone"
        "declined" -> "warranty.stageDeclined"
        "withdrawn" -> "warranty.stageWithdrawn"
        else -> "warranty.stageWaiting"
    }

    fun tone(stage: String) = when (stage) {
        "done" -> "good"
        "declined" -> "danger"
        "withdrawn" -> "neutral"
        "repairing", "returning" -> "navy"
        else -> "warning"
    }

    fun remedy(remedy: String) = when (remedy) {
        "replace" -> "warranty.deskReplace"
        "refund" -> "warranty.deskRefund"
        else -> "warranty.deskRepair"
    }

    /**
     * `responseIssue`, rule for rule: a refusal says why, a reply is at most
     * `maxResponse` once its spaces are folded, and nothing a store writes
     * carries contact details.
     */
    fun responseProblem(declining: Boolean, words: String, maxResponse: Int = 600): String? {
        val trimmed = words.replace(Regex("\\s+"), " ").trim()
        if (declining && trimmed.isEmpty()) return "warranty.needsReason"
        if (trimmed.length > maxResponse) return "warranty.responseTooLong"
        if (trimmed.isNotEmpty() && com.netlet.marketplace.core.ContactFilter.findings(trimmed).isNotEmpty()) return "warranty.contactDetails"
        return null
    }
}

/**
 * A damage claim (`dispatch.claims.list`, `Backend/src/services/parcelCare.ts`):
 * against the company frozen as carrying the parcel when it was filed, capped
 * by the frozen totals of the lines it names. A store reads its own, a
 * delivery company those against it, NetLet every one.
 */
@Serializable
data class DamageClaim(
    val id: Int,
    val reference: String,
    val vendorName: String? = null,
    val courierName: String? = null,
    /** seller, shopper or admin. */
    val filedAs: String = "shopper",
    val lines: List<Line> = emptyList(),
    val claimedAmount: Money,
    val description: String = "",
    val evidenceUrl: String? = null,
    val courierResponse: String? = null,
    /** open, accepted or rejected. */
    val status: String = "open",
    val awardedAmount: Money? = null,
    val decisionNote: String? = null,
    val createdAt: String,
) {
    @Serializable
    data class Line(val lineId: Int, val productTitle: String, val lineTotal: Money)
}

/** What each company owes on claims NetLet accepted, with how many stand open and were turned down. */
@Serializable
data class ClaimLedgerRow(
    val courierId: Int? = null,
    val courierName: String? = null,
    val owed: Money,
    val accepted: Int = 0,
    val open: Int = 0,
    val rejected: Int = 0,
)

/** A claim's words (the iPhone's `ClaimWords`). */
object ClaimWords {
    fun filedBy(filer: String) = when (filer) {
        "seller" -> "admin.claimsFiledBy.seller"
        "admin" -> "admin.claimsFiledBy.admin"
        else -> "admin.claimsFiledBy.shopper"
    }

    fun status(status: String) = when (status) {
        "accepted" -> "admin.claimsTabAccepted"
        "rejected" -> "admin.claimsTabRejected"
        else -> "admin.claimsTabOpen"
    }

    fun tone(status: String) = when (status) {
        "open" -> "warning"
        "accepted" -> "good"
        else -> "neutral"
    }

    /**
     * `amountRefusal`, rule for rule: an award is an amount in dinars above
     * nothing (`claims.badAmount`) and at most what was claimed
     * (`claims.overValue`). Blank awards what was claimed, as the server does;
     * an Arabic keyboard's digits are read as digits. Answers the amount to
     * send, or the refusal.
     */
    fun award(typed: String, claimed: Money): Pair<String?, String?> {
        val text = UploadPlan.figure(typed.trim())
        if (text.isEmpty()) return null to null
        if (!AMOUNT.matches(text)) return null to "claims.badAmount"
        val fils = Money.parseFils(text) ?: return null to "claims.badAmount"
        if (fils <= 0) return null to "claims.badAmount"
        if (fils > claimed.fils) return null to "claims.overValue"
        return text to null
    }

    private val AMOUNT = Regex("^\\d{1,9}(\\.\\d{1,3})?$")
}
