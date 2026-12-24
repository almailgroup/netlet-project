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

    /** How many of the shop's savings the page draws from: Mega deals' dozen and the Deals shelf's two (`HOME_DEALS`). */
    const val SAVINGS_READ = 36

    /** The most occasions drawn on one day (`MAX_OCCASIONS`). */
    const val MOST_OCCASIONS = 2

    /** An occasion whose shopping is on: the calendar's, or one NetLet curated, with what it shows. */
    data class OccasionShelf(
        val slug: String,
        val calendar: com.netlet.marketplace.model.CalendarOccasion?,
        val curated: com.netlet.marketplace.model.CuratedOccasion?,
        val products: List<Product>,
    )

    data class Home(
        val mega: List<Product> = emptyList(),
        val deals: List<Product> = emptyList(),
        /** The seasons and occasions whose shopping is on today, after the deals and before Trending. */
        val occasions: List<OccasionShelf> = emptyList(),
        val trending: List<Product> = emptyList(),
        val bestsellers: List<Product> = emptyList(),
        val newest: List<Product> = emptyList(),
    ) {
        val dealsDrawn: Boolean get() = mega.isNotEmpty() || deals.isNotEmpty()
    }

    data class DepartmentTab(val slug: String, val label: String, val products: List<Product>)

    /**
     * [curated] is NetLet's own occasions running today, null until the
     * server has answered or failed to — and until then no occasion is drawn,
     * so a calendar occasion NetLet took over never shows for a moment first.
     *
     * [catalogue] is the shop's newest, which is what New arrivals is; a
     * saving and a season's product may be older, so the deals are chosen
     * from [savings] too and the seasons from what the server found tagged.
     */
    fun home(
        catalogue: List<Product>,
        bestsellers: List<Product>,
        trending: List<Product>,
        now: java.time.Instant = java.time.Instant.now(),
        calendar: List<com.netlet.marketplace.model.CalendarOccasion> = emptyList(),
        curated: com.netlet.marketplace.model.LiveOccasions? = null,
        savings: List<Product> = emptyList(),
    ): Home {
        val shown = mutableSetOf<String>()
        fun pick(candidates: List<Product>, floor: Int, most: Int = MOST): List<Product> {
            val fresh = candidates.filterNot { it.id in shown }
            if (fresh.size < floor) return emptyList()
            return fresh.take(most).also { chosen -> chosen.forEach { shown += it.id } }
        }
        val offers = byDiscount(together(catalogue, savings).filter { isOnOffer(it) })
        val mega = pick(offers.filter { bestSaving(it) >= MEGA_PERCENT }, FLOOR)
        val deals = pick(offers, FLOOR, TABBED)
        // NetLet's own lead: what it chose is shown whole and in its order, what the stores tagged follows less what a shelf above shows.
        val occasions = mutableListOf<OccasionShelf>()
        val seasonal = together(catalogue, curated?.tagged.orEmpty())
        for (entry in curated?.occasions.orEmpty()) {
            if (occasions.size >= MOST_OCCASIONS) break
            val chosen = entry.products.map { it.id }.toSet()
            val fresh = entry.occasion.products(entry.products, seasonal, calendar).filter { it.id in chosen || it.id !in shown }
            if (fresh.size < FLOOR) continue
            val products = fresh.take(MOST).also { picked -> picked.forEach { shown += it.id } }
            occasions += OccasionShelf(entry.slug, null, entry.occasion, products)
        }
        // Then the calendar's, but for one NetLet took over or switched off.
        if (curated != null) {
            val replaced = curated.replaced.toSet() + occasions.map { it.slug }
            for (occasion in calendar) {
                if (occasions.size >= MOST_OCCASIONS) break
                if (occasion.slug in replaced || !occasion.isOn(now)) continue
                val chosen = pick(seasonal.filter { occasion.matches(it.tags) }, FLOOR)
                if (chosen.isNotEmpty()) occasions += OccasionShelf(occasion.slug, occasion, null, chosen)
            }
        }
        val hot = pick(trending, FLOOR, TABBED)
        val sold = pick(bestsellers, FLOOR, TABBED)
        // The catalogue arrives newest first. It was read from its other end
        // here, so New arrivals opened on the oldest of it.
        val newest = pick(catalogue, 1, TABBED)
        return Home(mega, deals, occasions, hot, sold, newest)
    }

    /** Two lists as one, each product once, the first list's order first. */
    fun together(first: List<Product>, second: List<Product>): List<Product> {
        if (second.isEmpty()) return first
        val held = first.mapTo(HashSet()) { it.id }
        return first + second.filterNot { it.id in held }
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
