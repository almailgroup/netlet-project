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
    /** NetLet's own occasions running today; null until the server has answered or failed to (`occasions.live`). */
    var curated by mutableStateOf<com.netlet.marketplace.model.LiveOccasions?>(null)
        private set
    private var loadedFor: Language? = null

    val shelves: Shelves.Home get() = Shelves.home(catalogue.value.orEmpty(), bestsellers, trending, calendar = calendar, curated = curated)

    suspend fun load(language: Language, force: Boolean = false) = coroutineScope {
        if (!force && loadedFor == language && catalogue.value != null) return@coroutineScope
        if (catalogue.value == null) catalogue = LoadState.Loading
        val sold = async { runCatching { client.call(Api.bestsellers, Api.LocaleOnly(language.code)) }.getOrNull() }
        val hot = async { runCatching { client.call(Api.trending, Api.LocaleOnly(language.code)) }.getOrNull() }
        val counted = async { runCatching { client.call(Api.departmentCounts) }.getOrNull() }
        val live = async {
            try { client.call(Api.liveOccasions, Api.LocaleOnly(language.code)) } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                null
            }
        }
        try {
            val products = client.call(Api.productList, Api.ProductList(first = 24, locale = language.code))
            catalogue = LoadState.Loaded(products)
            loadedFor = language
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (catalogue.value == null) catalogue = LoadState.Failed(failure.asApiError())
        }
        bestsellers = sold.await() ?: bestsellers
        trending = hot.await() ?: trending
        counts = counted.await() ?: counts
        // Answered or not, the page may draw its occasions now: with no answer, the calendar's own.
        curated = live.await() ?: curated ?: com.netlet.marketplace.model.LiveOccasions.EMPTY
    }
}
