package com.netlet.marketplace.model

import com.netlet.marketplace.core.Money
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive

/**
 * The help page's answers (`content.json`'s `help`, the shared
 * `HELP_GROUPS`): each a question and its answer as dictionary keys, the
 * figures the answer quotes, and the page it is acted on.
 */
@Serializable
data class HelpContent(val groups: List<HelpGroup> = emptyList())

@Serializable
data class HelpGroup(val id: String, val title: String, val entries: List<HelpEntry> = emptyList())

@Serializable
data class HelpEntry(
    val id: String,
    val question: String,
    val answer: String,
    val params: Map<String, JsonPrimitive> = emptyMap(),
    val link: HelpLink? = null,
)

@Serializable
data class HelpLink(val href: String, val label: String)

/**
 * One act the help centre offers (`HelpOffer` in `Shared/commerce/selfService.ts`):
 * a return, cancelling the order or an item, buying again — each done on
 * Confirm — or a panel to open (`open`) or an account page (`page`).
 */
@Serializable
data class HelpOffer(
    /** return, cancelOrder, cancelItem, buyAgain, open or page. */
    val kind: String,
    val lineId: Int? = null,
    val returnKinds: List<String>? = null,
    val reasons: List<String>? = null,
    /** track, refund, returnForm, warranty, address, modify or rate. */
    val panel: String? = null,
    /** profile, notifications, addresses or returns (an older answer may say security). */
    val to: String? = null,
) {
    /** An act the shopper confirms here, rather than a way somewhere else. */
    val isAct: Boolean get() = kind != "open" && kind != "page"
}

/**
 * The help centre's answer to an issue (`support.selfHelp`): what is true of
 * the order now, the acts that would settle it, whether a person is the next
 * step, and the order's items to choose from.
 */
@Serializable
data class SelfHelpAnswer(
    val say: List<SupportThread.Part> = emptyList(),
    val offers: List<HelpOffer> = emptyList(),
    /** "next" or "offer". */
    val person: String = "offer",
    val items: List<Item> = emptyList(),
) {
    @Serializable
    data class Item(
        val id: Int,
        val title: String,
        val variant: String? = null,
        val photo: String? = null,
        val fulfilment: String,
        val variantId: Int? = null,
        val quantity: Int = 1,
    )

    /** Asking which item before answering. */
    val picksItem: Boolean get() = say.firstOrNull()?.key == "help.pickItem" && items.isNotEmpty()
}

/** An order found by its number and the email it was placed with (`help.lookupOrder`): its state and each line's, nothing else. */
@Serializable
data class LookedUpOrder(val reference: String, val placedAt: String, val status: String, val lines: List<Line> = emptyList()) {
    @Serializable data class Line(val title: String, val variantTitle: String? = null, val quantity: Int, val fulfilment: String)
}

/**
 * What a change to an order would cost (`orders.changeQuote`): each item's
 * quantity before and after, a store's flat fee the change brings back, the
 * code that shrinks or comes off, the card and points that go back, and what
 * the driver collects before and after.
 */
@Serializable
data class ChangeQuote(
    val owedBefore: Money,
    val owedAfter: Money,
    val lines: List<Line> = emptyList(),
    val addedFees: List<AddedFee> = emptyList(),
    val discountBefore: Money = Money(0),
    val discountAfter: Money = Money(0),
    val codeLost: Boolean = false,
    val giftCardBack: Money = Money(0),
    val pointsBack: Money = Money(0),
) {
    @Serializable data class Line(val lineId: Int, val from: Int, val to: Int)
    @Serializable data class AddedFee(val vendorName: String, val destinationLabel: String? = null, val fee: Money, val waived: Boolean = false)
}

/**
 * The help centre's small rules — the iPhone's `HelpIssues`, case for case:
 * where a conversation about an issue is filed, what an answer's panel and
 * page are called, and how a return's answer is reported to a person.
 */
object HelpIssues {
    /** Where a conversation about an issue is filed on NetLet's desk (`topicFor`). */
    fun topic(issue: String?): String = when (issue) {
        null -> "order"
        "late" -> "delivery"
        "payment" -> "payment"
        "account" -> "account"
        else -> "return"
    }

    /** What a panel an answer opens is called. */
    fun panelLabel(panel: String, item: Boolean): String = when (panel) {
        "track" -> if (item) "orders.trackItem" else "orders.track"
        "refund" -> "orders.requestRefund"
        "returnForm" -> "help.offer.otherReason"
        "warranty" -> "warranty.title"
        "address" -> "orders.changeAddress"
        "modify" -> "orders.modify"
        else -> "orders.rateItems"
    }

    /** An account page an answer sends a shopper to, and its name. Account security went into "Your profile". */
    fun page(to: String): Pair<AppLink, String> = when (to) {
        "security", "profile" -> AppLink.Profile to "help.page.profile"
        "notifications" -> AppLink.Preferences to "help.page.notifications"
        "addresses" -> AppLink.Addresses to "help.page.addresses"
        else -> AppLink.Returns to "help.page.returns"
    }

    /** How a return's answer is reported to a person (`doneForReturn`). */
    fun doneForReturn(kind: String, status: String): String {
        val decided = when (status) {
            "approved" -> "Approved"
            "declined" -> "Declined"
            else -> "Waiting"
        }
        return (if (kind == "exchange") "exchange" else "return") + decided
    }

    /** How an order found by its number is paid, in the order list's words. */
    fun payment(status: String): String = when (status) {
        "paid" -> "orders.statusPaid"
        "refunded" -> "orders.statusRefunded"
        "cancelled" -> "orders.statusCancelled"
        else -> "orders.payOnDelivery"
    }

    /** Where one line of it is. */
    fun line(fulfilment: String): String = when (fulfilment) {
        "preparing" -> "orders.linePreparing"
        "shipped" -> "orders.lineShipped"
        "delivered" -> "orders.lineDelivered"
        "cancelled" -> "orders.lineCancelled"
        "returned" -> "orders.lineReturned"
        else -> "orders.linePending"
    }

    /** An email the lookup needs: there, and one (`Validation.emailProblem`). */
    fun emailProblem(email: String): String? {
        val value = email.trim()
        if (value.isEmpty()) return "auth.emailRequired"
        val parts = value.split("@")
        val ok = parts.size == 2 && parts[0].isNotEmpty() && parts[1].contains('.') &&
            !parts[1].startsWith('.') && !parts[1].endsWith('.') && ' ' !in value
        return if (ok) null else "auth.emailInvalid"
    }

    /** What was done, for a person: an act and the line it was about. */
    data class Done(val act: String, val lineId: Int?)
}
