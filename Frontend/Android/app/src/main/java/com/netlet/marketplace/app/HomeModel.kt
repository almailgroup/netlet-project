package com.netlet.marketplace.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.net.TrpcClient
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/** The home page's reads: the catalogue, the bestsellers, what is trending and the departments' counts. */
class HomeModel(private val client: TrpcClient, private val calendar: List<com.netlet.marketplace.model.CalendarOccasion> = emptyList()) {
    var catalogue by mutableStateOf<LoadState<List<Product>>>(LoadState.Idle)
        private set
    var bestsellers by mutableStateOf<List<Product>>(emptyList())
        private set
    var trending by mutableStateOf<List<Product>>(emptyList())
        private set
    var counts by mutableStateOf<Map<String, Int>?>(null)
        private set
    /** The brands on the shelf (`commerce.brands`): Brands, and a brand the search's words name. */
    var brands by mutableStateOf<List<com.netlet.marketplace.model.BrandCount>>(emptyList())
        private set
    /** The refurbished section's first products, for its own shelf here, never mixed into the new shop's. */
    var refurbished by mutableStateOf<List<Product>>(emptyList())
        private set
    /** How much is refurbished, and in which departments: whether the section is offered at all. */
    var refurbishedSummary by mutableStateOf(com.netlet.marketplace.model.RefurbishedSummary())
        private set
    /** The server has said how much that is, rather than it being the nought the app starts from. */
    private var refurbishedAnswered by mutableStateOf(false)
    /** NetLet's own occasions running today; null until the server has answered or failed to (`occasions.live`). */
    var curated by mutableStateOf<com.netlet.marketplace.model.LiveOccasions?>(null)
        private set
    /**
     * The shop's savings, the deepest first, looked for over everything on
     * sale: chosen from the newest two dozen alone, the deals were not drawn
     * once a store had imported a few dozen products at their ordinary price.
     */
    var savings by mutableStateOf<List<Product>>(emptyList())
        private set
    private var loadedFor: Language? = null

    val shelves: Shelves.Home get() = Shelves.home(catalogue.value.orEmpty(), bestsellers, trending, calendar = calendar, curated = curated, savings = savings)

    /**
     * Nothing at all is on sale, new or refurbished, and the server has said
     * so (the web's `useShopEmpty`) — never while it is being asked, or after
     * a read that failed.
     */
    val shopEmpty: Boolean
        get() = catalogue.value?.isEmpty() == true && refurbishedAnswered && refurbishedSummary.total == 0

    suspend fun load(language: Language, force: Boolean = false) = coroutineScope {
        if (!force && loadedFor == language && catalogue.value != null) return@coroutineScope
        if (catalogue.value == null) catalogue = LoadState.Loading
        val sold = async { runCatching { client.call(Api.bestsellers, Api.LocaleOnly(language.code)) }.getOrNull() }
        val hot = async { runCatching { client.call(Api.trending, Api.LocaleOnly(language.code)) }.getOrNull() }
        val counted = async { runCatching { client.call(Api.departmentCounts) }.getOrNull() }
        val offers = async { quietly { client.call(Api.productList, com.netlet.marketplace.model.ShelfAsk.DEALS.input(Shelves.SAVINGS_READ, language)) } }
        val used = async { quietly { client.call(Api.productList, Api.ProductList(first = 24, locale = language.code, condition = "refurbished")) } }
        val usedSummary = async { quietly { client.call(Api.refurbishedSummary) } }
        val brandRows = async { quietly { client.call(Api.brands) } }
        val live = async {
            try { client.call(Api.liveOccasions, Api.LocaleOnly(language.code)) } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                null
            }
        }
        try {
            val products = client.call(Api.productList, Api.ProductList(first = 24, locale = language.code))
            // Asked in the same moment and waited for, so the deals are drawn with the shelves under them rather than pushing them down.
            savings = offers.await() ?: savings
            catalogue = LoadState.Loaded(products)
            loadedFor = language
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (catalogue.value == null) catalogue = LoadState.Failed(failure.asApiError())
        }
        bestsellers = sold.await() ?: bestsellers
        trending = hot.await() ?: trending
        counts = counted.await() ?: counts
        refurbished = used.await() ?: refurbished
        usedSummary.await()?.let {
            refurbishedSummary = it
            refurbishedAnswered = true
        }
        brands = brandRows.await() ?: brands
        // Answered or not, the page may draw its occasions now: with no answer, the calendar's own.
        curated = live.await() ?: curated ?: com.netlet.marketplace.model.LiveOccasions.EMPTY
    }
}

/** An answer, or null for any failure but a cancellation, which is passed on. */
private suspend fun <T> quietly(read: suspend () -> T): T? = try { read() } catch (failure: Throwable) {
    if (failure is kotlinx.coroutines.CancellationException) throw failure
    null
}
