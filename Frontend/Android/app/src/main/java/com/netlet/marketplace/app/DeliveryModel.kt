package com.netlet.marketplace.app

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.netlet.marketplace.model.SavedAddress
import com.netlet.marketplace.net.AccountApi
import com.netlet.marketplace.net.TrpcClient

/**
 * Where the order goes: the account's address book and the address in use,
 * one rule for the cart and checkout (the iPhone's `DeliveryModel`, the web's
 * `addressInUse`). The address in use is the one used last on this phone,
 * else the book's first; choosing one anywhere is where the next order starts.
 */
class DeliveryModel(private val client: TrpcClient, private val prefs: SharedPreferences) {
    /** The address book; a book that could not be read is said as that, never as an empty one. */
    var book by mutableStateOf<LoadState<List<SavedAddress>>>(LoadState.Idle)
        private set

    /** The address chosen last on this phone, kept between launches. */
    var chosen by mutableStateOf(prefs.getInt(KEY, -1).takeIf { it > 0 })
        private set

    /** The address the order goes to: the one chosen last if it is still in the book, else the book's first. */
    val inUse: SavedAddress?
        get() = book.value?.let { list -> list.firstOrNull { it.id == chosen } ?: list.firstOrNull() }

    suspend fun refresh() {
        book = try {
            LoadState.Loaded(client.call(AccountApi.addresses))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            // A book already drawn stays drawn through a refresh that fails.
            val had = book.value
            if (had != null) LoadState.Loaded(had) else LoadState.Failed(failure.asApiError())
        }
    }

    fun choose(id: Int) {
        chosen = id
        prefs.edit().putInt(KEY, id).apply()
    }

    /** Signing out forgets the account's book; which address was chosen stays this phone's. */
    fun signedOut() {
        book = LoadState.Idle
    }

    companion object {
        const val KEY = "netlet.lastAddress"
    }
}
