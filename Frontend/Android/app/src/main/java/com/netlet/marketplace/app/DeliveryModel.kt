package com.netlet.marketplace.app

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.netlet.marketplace.model.CustomerDefaults
import com.netlet.marketplace.model.SavedAddress
import com.netlet.marketplace.net.AccountApi
import com.netlet.marketplace.net.TrpcClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Where the order goes: the account's address book and the address in use,
 * one rule for the cart, checkout and the address book (the iPhone's
 * `DeliveryModel`, the web's `addressInUse`). The address in use is the one
 * chosen last on this phone, else the book's first — and it *is* the account's
 * default (0088): choosing one anywhere writes it up, and on sign-in the
 * account's default is read into the phone, so a new phone delivers where the
 * account does.
 */
class DeliveryModel(private val client: TrpcClient, private val prefs: SharedPreferences, private val scope: CoroutineScope) {
    /** The address book; a book that could not be read is said as that, never as an empty one. */
    var book by mutableStateOf<LoadState<List<SavedAddress>>>(LoadState.Idle)
        private set

    /** The address chosen last on this phone, kept between launches. */
    var chosen by mutableStateOf(prefs.getInt(KEY, -1).takeIf { it > 0 })
        private set

    /** The account's defaults, as `customer.defaults.get` last answered (null signed out or unread). */
    var accountDefaults by mutableStateOf<CustomerDefaults?>(null)
        private set

    /** The address the order goes to: the one chosen last if it is still in the book, else the book's first. */
    val inUse: SavedAddress?
        get() = book.value?.let { list -> list.firstOrNull { it.id == chosen } ?: list.firstOrNull() }

    suspend fun refresh() = coroutineScope {
        val kept = async {
            try { client.call(AccountApi.defaults) } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                null
            }
        }
        book = try {
            LoadState.Loaded(client.call(AccountApi.addresses))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            // A book already drawn stays drawn through a refresh that fails.
            val had = book.value
            if (had != null) LoadState.Loaded(had) else LoadState.Failed(failure.asApiError())
        }
        kept.await()?.let { adopt(it) }
    }

    /**
     * The account's default read into the phone — or, for an account with none
     * yet, the one this phone was using, written up. The server refuses an id
     * that is not this account's.
     */
    private suspend fun adopt(kept: CustomerDefaults) {
        accountDefaults = kept
        if (!kept.ready) return
        val list = book.value ?: return
        val id = kept.addressId
        if (id != null && list.any { it.id == id }) {
            if (chosen != id) remember(id)
        } else if (id == null) {
            chosen?.takeIf { last -> list.any { it.id == last } }?.let { sendDefault(it) }
        }
    }

    /** Write the account's default; answers whether it was kept (false before 0088, or refused). */
    suspend fun sendDefault(id: Int): Boolean {
        val saved = try { client.call(AccountApi.setDefaultAddress, AccountApi.defaultAddressInput(id)).saved } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            false
        }
        if (saved) accountDefaults = (accountDefaults ?: CustomerDefaults(ready = true)).copy(
            addressId = id,
            governorate = book.value?.firstOrNull { it.id == id }?.governorate,
        )
        return saved
    }

    /** Deliver to this address: checkout starts from it, and it is the account's default, written up behind it. */
    fun choose(id: Int) {
        remember(id)
        if (needsSending(id)) scope.launch { sendDefault(id) }
    }

    /** The address book's "Set as default": the same, awaited by the page that asked. */
    suspend fun makeDefault(id: Int) {
        remember(id)
        if (needsSending(id)) sendDefault(id)
    }

    private fun needsSending(id: Int): Boolean = accountDefaults?.let { it.ready && it.addressId != id } == true

    private fun remember(id: Int) {
        chosen = id
        prefs.edit().putInt(KEY, id).apply()
    }

    /** Signing out forgets the account's book and its defaults; which address was chosen stays this phone's. */
    fun signedOut() {
        book = LoadState.Idle
        accountDefaults = null
    }

    companion object {
        const val KEY = "netlet.lastAddress"
    }
}
