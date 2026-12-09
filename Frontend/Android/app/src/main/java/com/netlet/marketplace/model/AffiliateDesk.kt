package com.netlet.marketplace.model

import com.netlet.marketplace.core.Money
import kotlinx.serialization.Serializable

/** One member of the affiliate programme on NetLet's desk (`affiliates.list`). */
@Serializable
data class AffiliateRow(
    val id: Int,
    /** Null for an account made with a phone alone (migration 0077). */
    val email: String? = null,
    val name: String? = null,
    val phone: String? = null,
    val code: String,
    val displayName: String,
    val channel: String? = null,
    /** active or suspended — or pending, an application left from before joining was instant. */
    val status: String,
    val createdAt: String,
    val paidOrders: Int = 0,
    /** Points a member's links earned, net of returns. */
    val points: Int = 0,
    /** The old programme's money, net of refunds. */
    val earned: Money,
) {
    /** How to reach them: the email, else the number as people read one. */
    val contact: String?
        get() = email?.takeIf { it.isNotEmpty() } ?: phone?.takeIf { it.isNotEmpty() }?.let { com.netlet.marketplace.ui.account.displayNumber(it) }
}

@Serializable
data class AffiliatePage(
    val rows: List<AffiliateRow> = emptyList(),
    val total: Int = 0,
    val page: Int = 1,
    val pageSize: Int = 50,
    /** How many members are in each state over the words typed; absent from an older server. */
    val counts: Map<String, Int>? = null,
)

object AffiliateDeskWords {
    /** A member's state in words, for the card and the desk's filter alike. */
    fun statusKey(status: String) = when (status) {
        "active" -> "affiliate.statusActive"
        "suspended" -> "affiliate.statusSuspended"
        else -> "affiliate.statusPending"
    }

    /** All, member, suspended — and waiting, the old review's, only while somebody is still in it or it is chosen. */
    fun views(counts: Map<String, Int>?, chosen: String): List<String> =
        listOf("", "active", "suspended") + if ((counts?.get("pending") ?: 0) > 0 || chosen == "pending") listOf("pending") else emptyList()

    /** The ceiling a store may offer, written as it reads: 20, or 12.5. */
    fun ceiling(value: Double): String = if (value == Math.rint(value)) value.toLong().toString() else value.toString()
}
