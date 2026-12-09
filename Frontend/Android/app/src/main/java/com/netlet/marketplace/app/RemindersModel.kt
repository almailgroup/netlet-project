package com.netlet.marketplace.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.netlet.marketplace.net.FollowApi
import com.netlet.marketplace.net.TrpcClient

/**
 * "Notify me when back in stock", the web's `useStockReminder` and the
 * iPhone's `StockReminders`: one reminder per product, the shopper's own, on
 * every sold-out product the app draws. It is the follow row's `backInStock`
 * and nothing else, so a reminder never turns price-drop notices on as well
 * (`followFlags`). How it will arrive (`customer.follows.reach`) is read with
 * the reminders, so the toast never promises an email that will not come.
 * Held once for the app, so a grid of sold-out cards agrees.
 */
class RemindersModel(private val client: TrpcClient) {
    /** A guest who pressed Notify me is signing in; the reminder is set once the session exists. */
    data class Pending(val productId: String, val title: String)

    var ids by mutableStateOf<Set<String>>(emptySet())
        private set
    var working by mutableStateOf<Set<String>>(emptySet())
        private set
    var byEmail by mutableStateOf(false)
        private set
    var afterSignIn: Pending? = null
    private var loaded = false

    fun isOn(productId: String) = productId in ids

    /** The account's reminders and how they arrive, once per sign-in; a read that fails is asked again next time. */
    suspend fun load() {
        if (loaded) return
        loaded = true
        val follows = try {
            client.call(FollowApi.list)
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            loaded = false
            return
        }
        ids = follows.filter { it.backInStock }.map { it.productId }.toSet()
        byEmail = runCatching { client.call(FollowApi.reach).email }.getOrDefault(false)
    }

    /** Turns it on or off; throws what the server refused with. */
    suspend fun set(productId: String, on: Boolean) {
        working = working + productId
        try {
            client.call(FollowApi.set, FollowApi.Follow(productId, backInStock = on))
            ids = if (on) ids + productId else ids - productId
        } finally {
            working = working - productId
        }
    }

    /** The last account's reminders are not the next one's. */
    fun signedOut() {
        ids = emptySet()
        working = emptySet()
        byEmail = false
        loaded = false
        afterSignIn = null
    }
}
