package com.netlet.marketplace.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * How often a store's products were opened, where and from, and whether
 * people went on to buy (`inventory.views`, `Shared/commerce/productViews.ts`).
 * Every figure and every reading is the server's.
 */
@Serializable
data class ViewsReport(
    val range: Int = 30,
    /** False before migration 0084 is pasted: nothing is counted yet. */
    val ready: Boolean = true,
    val days: List<Day> = emptyList(),
    val previousDays: List<Before> = emptyList(),
    val totals: Totals,
    val channels: List<ChannelRow> = emptyList(),
    val sources: List<SourceRow> = emptyList(),
    val conversion: Double? = null,
    val products: List<ProductRow> = emptyList(),
    val productCount: Int = 0,
) {
    @Serializable
    data class Channels(val app: Int = 0, @SerialName("web_phone") val webPhone: Int = 0, @SerialName("web_computer") val webComputer: Int = 0) {
        fun value(channel: String) = when (channel) {
            "app" -> app
            "web_phone" -> webPhone
            else -> webComputer
        }
    }

    @Serializable data class Day(val day: String, val views: Int, val visitors: Int, val channels: Channels = Channels())
    @Serializable data class Before(val day: String, val views: Int)
    @Serializable data class CountChange(val current: Int, val previous: Int, val change: Double? = null)
    @Serializable data class Totals(val views: CountChange, val visitors: CountChange, val orders: CountChange)
    @Serializable data class ChannelRow(val channel: String, val views: Int, val visitors: Int, val percent: Int)
    @Serializable data class SourceRow(val source: String, val views: Int, val visitors: Int, val percent: Int)

    @Serializable
    data class ProductRow(
        val productId: Int,
        val title: String,
        val titleAr: String? = null,
        val handle: String,
        val image: String? = null,
        /** The store's name, on an administrator's list across stores. */
        val vendorName: String? = null,
        val published: Boolean = true,
        val views: Int,
        val visitors: Int,
        val previousViews: Int = 0,
        val change: Double? = null,
        val channels: Channels = Channels(),
        val inCarts: Int = 0,
        val units: Int = 0,
        val orders: Int = 0,
        val conversion: Double? = null,
        /** unseen, few, notBuying, some or strong. */
        val demand: String,
    )
}

/** The words and the order of a views report (`ViewsWords` in the iPhone app). */
object ViewsWords {
    /** The server's `MIN_VISITORS_TO_JUDGE`. */
    const val MIN_VISITORS = 10
    val CHANNELS = listOf("app", "web_phone", "web_computer")

    fun channel(channel: String) = when (channel) {
        "app" -> "views.channelApp"
        "web_phone" -> "views.channelPhone"
        else -> "views.channelComputer"
    }

    fun source(source: String) = when (source) {
        "home" -> "views.sourceHome"
        "search" -> "views.sourceSearch"
        "browse" -> "views.sourceBrowse"
        "store" -> "views.sourceStore"
        "product" -> "views.sourceProduct"
        "account" -> "views.sourceAccount"
        "outside" -> "views.sourceOutside"
        else -> "views.sourceOther"
    }

    fun demand(demand: String) = when (demand) {
        "unseen" -> "views.demandUnseen"
        "few" -> "views.demandFew"
        "notBuying" -> "views.demandNotBuying"
        "some" -> "views.demandSome"
        else -> "views.demandStrong"
    }

    /** What a demand means, said under its pill on a product's own card. */
    fun explain(demand: String) = when (demand) {
        "unseen" -> "views.explainUnseen"
        "few" -> "views.explainFew"
        "notBuying" -> "views.explainNotBuying"
        "some" -> "views.explainSome"
        else -> "views.explainStrong"
    }

    /** The web's pill tones: a product looked at and not bought is the one to act on. */
    fun tone(demand: String) = when (demand) {
        "notBuying" -> "warning"
        "some" -> "navy"
        "strong" -> "good"
        else -> "neutral"
    }

    /** A share of nothing that holds something is "<1%", never "0%" (`shareLabel`). */
    fun share(percent: Int, some: Boolean) = if (percent == 0 && some) "<1%" else "$percent%"

    /** 12.5, or 12 for a whole one, in Latin digits. */
    fun decimal(value: Double): String {
        val rounded = Math.round(value * 10) / 10.0
        return if (rounded == Math.floor(rounded)) rounded.toLong().toString() else String.format(java.util.Locale.ROOT, "%.1f", rounded)
    }

    /** Orders per hundred visitors in the period before, and how the rate moved against it; null with nothing to compare. */
    fun conversionChange(report: ViewsReport): Double? {
        val totals = report.totals
        val now = report.conversion ?: return null
        if (totals.visitors.previous <= 0) return null
        val before = Math.round(totals.orders.previous.toDouble() / totals.visitors.previous * 1000) / 10.0
        if (before <= 0) return null
        return Math.round((now - before) / before * 1000) / 10.0
    }

    /** The products in the order chosen: as the server sent them, by orders, or what to act on first. */
    fun sorted(rows: List<ViewsReport.ProductRow>, sort: String): List<ViewsReport.ProductRow> = when (sort) {
        "orders" -> rows.sortedWith(compareByDescending<ViewsReport.ProductRow> { it.orders }.thenByDescending { it.units }.thenByDescending { it.views })
        "attention" -> rows.sortedWith(compareBy<ViewsReport.ProductRow> { if (it.demand == "notBuying") 0 else if (it.demand == "some") 1 else 2 }.thenByDescending { it.views })
        else -> rows
    }

    /** Every word typed is somewhere in the product's names or its store's, case and Arabic-Indic digits aside. */
    fun matches(row: ViewsReport.ProductRow, typed: String): Boolean {
        val words = ListingChecks.fold(typed).lowercase().split(Regex("\\s+")).filter(String::isNotBlank)
        val text = listOfNotNull(row.title, row.titleAr, row.vendorName).joinToString(" ").lowercase()
        return words.all { it in text }
    }
}
