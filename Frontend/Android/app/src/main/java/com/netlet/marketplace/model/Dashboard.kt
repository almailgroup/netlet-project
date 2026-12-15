package com.netlet.marketplace.model

import com.netlet.marketplace.core.Money
import kotlinx.serialization.Serializable

/**
 * What the portal opens on for a rank that reads the money
 * (`inventory.dashboard`, `Shared/commerce/dashboard.ts`, the iPhone's
 * `PortalDashboard`): each day's sales with the period before on the same
 * axis and a week's estimate after it, the four figures against the period
 * before, revenue by department, who bought and who joined, the shelf's health
 * and what sold most. Every figure is the server's; the app only draws it.
 */
@Serializable
data class PortalDashboard(
    val range: Int,
    val days: List<Day>,
    val previousDays: List<Point> = emptyList(),
    val forecast: List<Point> = emptyList(),
    val totals: Totals,
    val departments: List<Department> = emptyList(),
    val top: List<Top> = emptyList(),
    /** Accounts opened each day — an administrator's alone, null for a store. */
    val newAccounts: List<Joined>? = null,
    val stock: ShelfHealth = ShelfHealth(),
    val truncated: Boolean = false,
) {
    @Serializable data class Change(val current: Money, val previous: Money, val change: Double? = null)
    @Serializable data class CountChange(val current: Int, val previous: Int, val change: Double? = null)
    @Serializable data class Day(val day: String, val sales: Money, val orders: Int, val customers: Int, val averageOrder: Money)
    @Serializable data class Point(val day: String, val sales: Money)
    @Serializable data class Totals(val sales: Change, val orders: CountChange, val averageOrder: Change, val customers: CountChange)

    /** A department's takings; `slug` is null for a product filed nowhere, `other` the rest folded together. */
    @Serializable data class Department(val slug: String? = null, val other: Boolean? = null, val sales: Money, val percent: Int)

    /** A best seller; its share of the period's takings to one decimal (51.1), never rounded to a whole. */
    @Serializable data class Top(val productId: Int? = null, val title: String, val units: Int, val sales: Money, val percent: Double)

    @Serializable data class Joined(val day: String, val count: Int)
}

/** The dashboard's small rules, the TypeScript's own (`Shared/commerce/dashboard.ts`), tested on their cases. */
object DashboardRules {
    /** The periods the front page offers, in days. */
    val ranges = listOf(7, 30, 90)

    /** Where the chosen period is kept on the phone, the iPhone's key. */
    const val RANGE_KEY = "netlet.portalRange"

    /**
     * A part's share as a list prints it (`shareLabel`): its whole percentage,
     * or "<1%" for a part that holds something and rounds to nothing —
     * "Running low 2 · 0%" read as nothing running low.
     */
    fun shareLabel(percent: Int, some: Boolean): String = if (percent == 0 && some) "<1%" else "$percent%"

    /**
     * Each part's share in whole percentages that add up to a hundred, by the
     * largest remainder (`wholePercents`), so a bar's labels never sum to 99.
     * Ties go to the earlier part.
     */
    fun wholePercents(amounts: List<Long>): List<Int> {
        val whole = amounts.sum()
        if (whole <= 0L) return amounts.map { 0 }
        // To four decimals by whole division, as the TypeScript reads it, so ties fall the same way.
        val exact = amounts.map { (it * 1_000_000L / whole).toDouble() / 10_000.0 }
        val out = exact.map { kotlin.math.floor(it).toInt() }.toMutableList()
        var given = out.sum()
        val order = exact.indices.sortedWith(compareByDescending<Int> { exact[it] - kotlin.math.floor(exact[it]) }.thenBy { it })
        var index = 0
        while (given < 100 && index < order.size) {
            out[order[index]] += 1
            given += 1
            index += 1
        }
        return out
    }

    /** How a change reads on a figure: its size to one decimal, a whole number without one. */
    fun changeShown(change: Double): String {
        val rounded = Math.round(kotlin.math.abs(change) * 10) / 10.0
        return if (rounded == kotlin.math.floor(rounded)) rounded.toLong().toString() else String.format(java.util.Locale.ROOT, "%.1f", rounded)
    }
}

/** The shelf's four states added up. */
val ShelfHealth.total: Int get() = healthy + low + out + preorder
