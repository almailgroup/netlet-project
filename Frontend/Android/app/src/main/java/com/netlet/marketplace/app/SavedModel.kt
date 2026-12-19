package com.netlet.marketplace.app

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.netlet.marketplace.net.MoreAccountApi
import com.netlet.marketplace.net.TrpcClient
import com.netlet.marketplace.net.WishApi

/**
 * The hearts. A guest's are kept on this phone; signed in they are the
 * account's, and at sign-in the phone's join the account's and leave the
 * phone (`CustomerContext`'s rule), so the next person on it starts with none.
 */
class SavedModel(private val client: TrpcClient, private val prefs: SharedPreferences) {
    var ids by mutableStateOf(device())
        private set
    /** Every product on the account's wishlists, once each, so a heart fills for those as well (`wishedIds`). */
    var wished by mutableStateOf<Set<String>>(emptySet())
        private set
    /**
     * Signed in and the lists could not be read, so an empty [wished] is not
     * "none": the account's Saved items tile says it could not load rather
     * than "Nothing saved yet", the iPhone's `wishedUnread`.
     */
    var wishedUnread by mutableStateOf(false)
        private set

    /** The heart is filled for what is saved or on a wishlist. */
    fun isHearted(productId: String) = productId in ids || productId in wished

    /** The account's list could not be read: said as that, never as "nothing saved". */
    var unread by mutableStateOf(false)
        private set
    private var signedIn = false

    private fun device(): Set<String> = prefs.getStringSet(KEY, emptySet()).orEmpty().toSet()

    fun isSaved(productId: String) = productId in ids

    suspend fun adoptAccount() {
        signedIn = true
        val kept = device()
        try {
            var list = client.call(MoreAccountApi.saved).toSet()
            for (id in kept - list) list = client.call(MoreAccountApi.setSaved, MoreAccountApi.SavedChange(id, true)).toSet()
            ids = list
            unread = false
            prefs.edit().remove(KEY).apply()
            // A read that fails keeps the hearts drawn: an activity drawn afresh
            // offline read the account again, and an empty default here took
            // every wishlisted product's heart away.
            readWished()
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            unread = true
        }
    }

    fun signedOut() {
        signedIn = false
        ids = device()
        wished = emptySet()
        wishedUnread = false
        unread = false
    }

    /** The heart's second answer: onto the account's oldest private or public list, made if there is none. */
    suspend fun wish(productId: String, public: Boolean, title: String): com.netlet.marketplace.model.WishAnswer? = try {
        client.call(WishApi.wish, WishApi.Wish(productId, if (public) "public" else "private", title)).also { wished = wished + productId }
    } catch (failure: Throwable) {
        if (failure is kotlinx.coroutines.CancellationException) throw failure
        null
    }

    /** A filled heart on something on a list: off every list and out of Saved. */
    suspend fun unwish(productId: String): Boolean = try {
        client.call(WishApi.unwish, WishApi.Unwish(productId))
        wished = wished - productId
        ids = ids - productId
        true
    } catch (failure: Throwable) {
        if (failure is kotlinx.coroutines.CancellationException) throw failure
        false
    }

    /** After an item went from a list into Saved on the server: read the account's Saved again. */
    suspend fun rereadSaved() {
        if (!signedIn) return
        runCatching { client.call(MoreAccountApi.saved).toSet() }.getOrNull()?.let { ids = it; unread = false }
    }

    /** After a list's item is taken off: read which products are still on a list. */
    suspend fun rereadWished() = readWished()

    /** The lists read again; a read that fails keeps what is drawn and says so. */
    private suspend fun readWished() {
        try {
            wished = client.call(WishApi.wishedIds).toSet()
            wishedUnread = false
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            wishedUnread = signedIn
        }
    }

    /** Into Saved, if it is not there already: whether it is there now. */
    suspend fun save(productId: String): Boolean = productId in ids || toggle(productId)

    /** Out of Saved, if it is there: whether it is out now. */
    suspend fun unsave(productId: String): Boolean = productId !in ids || toggle(productId)

    /** Saves or unsaves, drawn at once and put back if the server refuses. */
    suspend fun toggle(productId: String): Boolean {
        val was = ids
        val next = productId !in ids
        ids = if (next) ids + productId else ids - productId
        if (!signedIn) {
            prefs.edit().putStringSet(KEY, ids).apply()
            return true
        }
        return try {
            ids = client.call(MoreAccountApi.setSaved, MoreAccountApi.SavedChange(productId, next)).toSet()
            true
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            ids = was
            false
        }
    }

    companion object {
        const val KEY = "netlet.saved"
    }
}
