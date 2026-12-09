package com.netlet.marketplace.model

import com.netlet.marketplace.core.Money
import kotlinx.serialization.Serializable

/**
 * What the orders froze, reported (`finance.report`): gross, refunded and net
 * are three figures, never one; commission and what the sellers are owed add
 * up to the net (`Shared/commerce/finance.ts`).
 */
@Serializable
data class FinanceTotals(
    val gross: Money,
    val refunded: Money,
    val net: Money,
    val commission: Money,
    val vendorNet: Money,
    val paidLines: Int = 0,
    val refundedLines: Int = 0,
) {
    /** NetLet's cut as a share of the net, to one decimal; none while nothing is net. */
    val takeRate: String?
        get() {
            if (net.fils <= 0) return null
            val tenths = commission.fils * 1000 / net.fils
            return if (tenths % 10 == 0L) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}"
        }
}

/** One row of the report, a seller's or a month's: the same seven figures under its name. */
@Serializable
data class FinanceRow(
    val vendorId: Int? = null,
    val vendorName: String? = null,
    /** "2026-10", in UTC, which the page says. */
    val month: String? = null,
    val gross: Money,
    val refunded: Money,
    val net: Money,
    val commission: Money,
    val vendorNet: Money,
    val paidLines: Int = 0,
    val refundedLines: Int = 0,
)

@Serializable
data class FinanceReport(
    val totals: FinanceTotals,
    val vendors: List<FinanceRow> = emptyList(),
    val months: List<FinanceRow> = emptyList(),
    /** The report read its ceiling of lines and says so rather than under-reporting. */
    val truncated: Boolean = false,
)

/** What each seller is owed, week by week, Sunday to Saturday (`finance.payouts`). */
@Serializable
data class WeeklyPayouts(val vendors: List<Seller> = emptyList(), val owed: Money) {
    @Serializable
    data class Seller(val vendorId: Int? = null, val vendorName: String, val weeks: List<Week> = emptyList(), val owed: Money)

    @Serializable
    data class Week(val weekStart: String, val gross: Money, val refunded: Money, val commission: Money, val owed: Money, val lines: Int = 0)
}

/** A shopper's points, or an affiliate's commission, waiting to be paid (`rewards.pendingCashOuts`). */
@Serializable
data class PendingCashOut(
    val id: Int,
    val name: String? = null,
    /** Null for an account made with a phone alone. */
    val email: String? = null,
    val phone: String? = null,
    /** "points" or "affiliate", paid at different rates. */
    val pot: String = "points",
    val points: Int = 0,
    val value: Money,
    val requestedAt: String,
)

@Serializable
data class Settled(val settled: Boolean = false)
