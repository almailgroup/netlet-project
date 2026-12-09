package com.netlet.marketplace.app

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.netlet.marketplace.net.MoreAccountApi
import com.netlet.marketplace.net.TrpcClient

/**
 * The hearts. A guest's are kept on this phone; signed in they are the
 * account's, and at sign-in the phone's join the account's and leave the
 * phone (`CustomerContext`'s rule), so the next person on it starts with none.
 */
class SavedModel(private val client: TrpcClient, private val prefs: SharedPreferences) {
    var ids by mutableStateOf(device())
        private set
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
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            unread = true
        }
    }

    fun signedOut() {
        signedIn = false
        ids = device()
        unread = false
    }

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
