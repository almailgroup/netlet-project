package com.netlet.marketplace.model

import com.netlet.marketplace.core.Money
import kotlinx.serialization.Serializable
import java.net.URLEncoder

/**
 * The code a member's Share carries (`affiliates.code`), null for somebody
 * whose links earn nothing, and whether the account has joined at all — a
 * suspended member has no code and must not be offered "Join" again.
 */
@Serializable
data class MemberCode(val code: String? = null, val joined: Boolean = false)

/** A product a store offers to affiliates at its own rate (`affiliates.products`, 3.7.1). */
@Serializable
data class AffiliateProduct(
    val productId: Int,
    val handle: String,
    val title: String = "",
    val titleAr: String? = null,
    val vendorName: String = "",
    val image: String? = null,
    val price: Money = Money.ZERO,
    val percent: String = "0",
)

@Serializable
data class AffiliateProductPage(
    val rows: List<AffiliateProduct> = emptyList(),
    val total: Int = 0,
    val page: Int = 1,
    val pageSize: Int = 20,
)

/**
 * A member's own page (`affiliates.mine`), or null before joining (3.7): how
 * their links are doing, in NetLet points, and the old programme's money for
 * the few who have some — the iPhone's `AffiliateDashboard`.
 */
@Serializable
data class AffiliateDashboard(
    /** active or suspended. */
    val status: String = "active",
    val code: String = "",
    val displayName: String = "",
    val joinedAt: String = "",
    val paidOrders: Int = 0,
    val waitingOrders: Int = 0,
    val earnedPoints: Int = 0,
    val heldPoints: Int = 0,
    val reversedPoints: Int = 0,
    val sales: List<Sale> = emptyList(),
    val earlier: Earlier? = null,
) {
    @Serializable
    data class Sale(
        val id: Int,
        val points: Int = 0,
        /** A product bought through a link, or one of them taken back. */
        val reversed: Boolean = false,
        val productTitle: String? = null,
        val orderReference: String? = null,
        /** When held points become spendable; null once they are. */
        val availableAt: String? = null,
        val createdAt: String = "",
    )

    @Serializable
    data class Payout(val ok: Boolean = false, val shortBy: Money? = null)

    @Serializable
    data class Entry(
        val id: Int,
        val reason: String = "",
        val orderReference: String? = null,
        val amount: Money = Money.ZERO,
        val settledAt: String? = null,
        val createdAt: String = "",
    )

    /** Money from the programme before it paid in points. */
    @Serializable
    data class Earlier(val balance: Money = Money.ZERO, val payout: Payout = Payout(), val entries: List<Entry> = emptyList())

    val active: Boolean get() = status == "active"

    /** What the member's links have earned, less what came back. */
    val netEarned: Int get() = earnedPoints - reversedPoints
}

/** What asking for an affiliate payout answers: how much is on its way. */
@Serializable
data class PayoutRequested(val amount: Money = Money.ZERO)

/** A product's address on the shop, carrying a member's code where there is one (`ReferralCode.productPath`). */
object ReferralLink {
    fun productPath(handle: String, code: String?): String {
        val encoded = URLEncoder.encode(handle, "UTF-8").replace("+", "%20")
        return if (code.isNullOrEmpty()) "/products/$encoded" else "/products/$encoded?ref=$code"
    }
}
