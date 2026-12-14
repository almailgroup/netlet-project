package com.netlet.marketplace.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.model.GroceryShelf
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.net.TrpcClient

/**
 * NetLet Groceries, the iPhone's `GroceriesModel`: the shelf, asked for the
 * first time the home tab switches to it and again in another language or
 * when asked; the aisle chosen and the words typed into its own search.
 */
class GroceriesModel(private val client: TrpcClient) {
    var state by mutableStateOf<LoadState<GroceryShelf>>(LoadState.Idle)
        private set
    /** The aisle chosen, null for every aisle. */
    var aisle by mutableStateOf<String?>(null)
    /** The words typed into the page's own search. */
    var term by mutableStateOf("")
    private var readIn: Language? = null

    suspend fun load(language: Language, force: Boolean = false) {
        if (!force && readIn == language && state.value != null) return
        if (state.value == null || readIn != language) state = LoadState.Loading
        try {
            val shelf = client.call(Api.groceries, Api.LocaleOnly(language.code))
            readIn = language
            state = LoadState.Loaded(shelf)
            // An aisle that has emptied since is no longer one to stand in.
            aisle?.let { if (it !in shelf.aisles.values) aisle = null }
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            // What is drawn stays drawn when asking again fails.
            if (state.value == null) state = LoadState.Failed(failure.asApiError())
        }
    }

    /** Leaving NetLet Groceries forgets the aisle and the words. */
    fun reset() {
        term = ""
        aisle = null
    }
}
