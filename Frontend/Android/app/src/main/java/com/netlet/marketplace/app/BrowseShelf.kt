package com.netlet.marketplace.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.model.BrowseFilters
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.model.ShelfAsk
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.net.TrpcClient
import kotlinx.coroutines.CancellationException

/**
 * A shelf page's products — the web's `useBrowseShelf`, the iPhone's
 * `BrowseModel`: the hundred the page is about, and, for a brand or "On
 * offer" ticked over a page that came back full, what the whole of its shelf
 * holds of them. Both are the server's to find.
 */
class BrowseShelf(private val client: TrpcClient, val ask: ShelfAsk, private val language: Language) {
    var page by mutableStateOf<LoadState<List<Product>>>(LoadState.Loading)
        private set
    private var extra by mutableStateOf<List<Product>>(emptyList())
    private var extraFor by mutableStateOf<ShelfAsk?>(null)

    /** The second question is still being asked: "nothing matches" may not be said yet. */
    var looking by mutableStateOf(false)
        private set

    /** Or could not be asked, which is not "nothing matches" either. */
    var narrowFailure by mutableStateOf<ApiError?>(null)
        private set

    /** When the page was last read, so Back does not ask again for what was read a moment ago. */
    private var readAt = 0L

    /** A page that came back short of its hundred holds everything there is. */
    private val holdsAll: Boolean get() = page.value?.let { it.size < ShelfAsk.PAGE } ?: false

    /** What `loadNarrowed` is asked again for: another question, or the page having come back with everything. */
    fun narrowing(filters: BrowseFilters): Pair<ShelfAsk?, Boolean> = ask.narrowedBy(filters) to holdsAll

    /** Reads the page; not again within [FRESH_MS] of the last time, unless told to ([again]). */
    suspend fun load(again: Boolean = false) {
        if (!again && page.value != null && System.currentTimeMillis() - readAt < FRESH_MS) return
        if (page is LoadState.Failed) page = LoadState.Loading
        try {
            page = LoadState.Loaded(client.call(Api.productList, ask.input(ShelfAsk.PAGE, language)))
            readAt = System.currentTimeMillis()
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            // A refresh that fails leaves what is drawn.
            if (page.value == null) page = LoadState.Failed(failure.asApiError())
        }
    }

    /** Asks the second question once, beside the page's own read; not at all once that read held everything. */
    suspend fun loadNarrowed(filters: BrowseFilters) {
        val asked = ask.narrowedBy(filters)
        narrowFailure = null
        if (asked == null || holdsAll || asked == extraFor) {
            looking = false
            return
        }
        looking = true
        try {
            extra = client.call(Api.productList, asked.input(ShelfAsk.PAGE, language))
            extraFor = asked
        } catch (failure: Throwable) {
            // Something else was ticked meanwhile: that question's own answer is the one to wait for.
            if (failure is CancellationException) throw failure
            narrowFailure = failure.asApiError()
        }
        looking = false
    }

    /** The page's own products, then what the second question found beyond them, each once. */
    fun held(filters: BrowseFilters): List<Product> {
        val own = page.value.orEmpty()
        if (ask.narrowedBy(filters) == null || holdsAll || extra.isEmpty()) return own
        val here = own.mapTo(HashSet()) { it.id }
        return own + extra.filterNot { it.id in here }
    }

    companion object {
        /** How long a page read stays fresh: the website's own half minute. */
        const val FRESH_MS = 30_000L
    }
}
