package com.netlet.marketplace.app

import com.netlet.marketplace.core.Department
import com.netlet.marketplace.model.Product

/**
 * The home page's shelves — `shelvesFor` in `content/homeLayout.ts`, the
 * iPhone app's `HomeShelf.shelves` — pure: Mega deals from
 * `MEGA_PERCENT` off, Deals every other saving deepest first, Trending,
 * Bestsellers and New arrivals, each leaving out what a shelf above shows, a
 * strip below `FLOOR` products not drawn, New arrivals from one.
 */
object Shelves {
    const val FLOOR = 4
    const val MOST = 12
    const val TABBED = 24
    const val MEGA_PERCENT = 30
    const val MIN_TAB = 2

    data class Home(
        val mega: List<Product> = emptyList(),
        val deals: List<Product> = emptyList(),
        val trending: List<Product> = emptyList(),
        val bestsellers: List<Product> = emptyList(),
        val newest: List<Product> = emptyList(),
    ) {
        val dealsDrawn: Boolean get() = mega.isNotEmpty() || deals.isNotEmpty()
    }

    data class DepartmentTab(val slug: String, val label: String, val products: List<Product>)

    fun home(catalogue: List<Product>, bestsellers: List<Product>, trending: List<Product>): Home {
        val shown = mutableSetOf<String>()
        fun pick(candidates: List<Product>, floor: Int, most: Int = MOST): List<Product> {
            val fresh = candidates.filterNot { it.id in shown }
            if (fresh.size < floor) return emptyList()
            return fresh.take(most).also { chosen -> chosen.forEach { shown += it.id } }
        }
        val offers = byDiscount(catalogue.filter { isOnOffer(it) })
        val mega = pick(offers.filter { bestSaving(it) >= MEGA_PERCENT }, FLOOR)
        val deals = pick(offers, FLOOR, TABBED)
        val hot = pick(trending, FLOOR, TABBED)
        val sold = pick(bestsellers, FLOOR, TABBED)
        // The catalogue arrives oldest first, so the newest is its end.
        val newest = pick(catalogue.reversed(), 1, TABBED)
        return Home(mega, deals, hot, sold, newest)
    }

    /** A saving the shop may advertise on any variant: the server already dropped a lapsed permit's. */
    fun isOnOffer(product: Product): Boolean = product.variants.any { it.compareAtPrice != null && it.compareAtPrice > it.price }

    /** The best live saving across what can be bought, in percent (`savingPercentOf`). */
    fun bestSaving(product: Product): Int = product.variants.filter { it.availableForSale }.mapNotNull { it.savingPercent }.maxOrNull() ?: 0

    private fun deepestSaving(product: Product): Double = product.variants.maxOfOrNull { variant ->
        val was = variant.compareAtPrice
        if (was == null || was.fils <= 0 || was <= variant.price) 0.0 else (was.fils - variant.price.fils).toDouble() / was.fils
    } ?: 0.0

    /** Deepest saving first, then the cheaper, then as they came. */
    fun byDiscount(products: List<Product>): List<Product> = products.withIndex().sortedWith(
        compareByDescending<IndexedValue<Product>> { deepestSaving(it.value) }
            .thenBy { it.value.priceRange.min.fils }
            .thenBy { it.index },
    ).map { it.value }

    /** A shelf cut by department: each with `MIN_TAB` of the shelf, none when a row could change nothing. */
    fun departmentTabs(products: List<Product>, departments: List<Department>): List<DepartmentTab> {
        val tabs = departments.map { department ->
            DepartmentTab(department.slug, department.label, products.filter { it.productType == department.name || department.name in it.tags })
        }.filter { it.products.size >= MIN_TAB }
        if (tabs.size == 1 && tabs[0].products.size == products.size) return emptyList()
        return tabs
    }
}
