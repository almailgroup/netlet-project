package com.netlet.marketplace.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.netlet.marketplace.model.Notice
import com.netlet.marketplace.model.withFirstPage
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.net.MoreAccountApi
import com.netlet.marketplace.net.TrpcClient
import kotlinx.coroutines.CancellationException

/**
 * An account's notices, for the portal's bell (the website's `PortalNotices`
 * and the iPhone's `PortalNoticesModel`) and for the account's own inbox: the
 * newest page, older ones added under it on "Show older", each page marked
 * read as it is shown and its "New" kept for this opening. It lives as long
 * as the sheet, or as long as the inbox is in the history.
 */
class PortalNoticesModel(private val client: TrpcClient) {
    val entries = mutableStateListOf<Notice>()
    var total by mutableStateOf(0)
        private set
    var unread by mutableStateOf(0)
        private set
    /** The first page has been answered, with notices or none. */
    var loaded by mutableStateOf(false)
        private set
    /** The first page could not be read, with nothing drawn to keep. */
    var failed by mutableStateOf<ApiError?>(null)
        private set
    var loadingMore by mutableStateOf(false)
        private set
    /** An older page could not be read: said, with the press that asks again. */
    var moreFailed by mutableStateOf(false)
        private set
    /** What was unread when this opening showed it: still tagged New after it is marked read. */
    var fresh by mutableStateOf<Set<Int>>(emptySet())
        private set
    private var pages = 0

    val hasMore: Boolean get() = entries.size < total

    /** Whether a notice wears its New tag in this opening. */
    fun isNew(notice: Notice): Boolean = !notice.read || notice.id in fresh

    /** The newest page, with the older ones already shown kept under it. */
    suspend fun load() {
        try {
            val answer = client.call(MoreAccountApi.notices, MoreAccountApi.Page(1))
            val rows = withFirstPage(entries.toList(), answer.entries) { it.id }
            entries.clear()
            entries.addAll(rows)
            total = answer.total
            unread = answer.unread
            if (rows.size == answer.entries.size) pages = 1
            loaded = true
            failed = null
            moreFailed = false
            markShown(answer.entries)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            if (entries.isEmpty()) failed = failure.asApiError()
        }
    }

    /** The next older page, under what is drawn; a notice already held is not added twice. */
    suspend fun more() {
        if (!hasMore || loadingMore) return
        loadingMore = true
        try {
            val answer = client.call(MoreAccountApi.notices, MoreAccountApi.Page(pages + 1))
            val held = entries.map { it.id }.toSet()
            val added = answer.entries.filter { it.id !in held }
            entries.addAll(added)
            // A page that brought nothing new is the list's end, whatever the count says.
            total = if (added.isEmpty()) entries.size else answer.total
            pages += 1
            moreFailed = false
            markShown(added)
        } catch (cancelled: CancellationException) {
            loadingMore = false
            throw cancelled
        } catch (failure: Throwable) {
            moreFailed = true
        }
        loadingMore = false
    }

    /** Marks every notice read; answers the refusal's message key, or null once it took. */
    suspend fun markAll(): String? {
        try {
            client.call(MoreAccountApi.markRead, MoreAccountApi.MarkRead(all = true))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            return failure.asApiError().sayKey
        }
        fresh = emptySet()
        load()
        return null
    }

    private suspend fun markShown(shown: List<Notice>) {
        val unseen = shown.filter { !it.read && it.id !in fresh }.map { it.id }
        if (unseen.isEmpty()) return
        fresh = fresh + unseen
        try {
            client.call(MoreAccountApi.markRead, MoreAccountApi.MarkRead(ids = unseen))
            unread = (unread - unseen.size).coerceAtLeast(0)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            // A background write: nobody is told if it fails, and the tags stay either way.
        }
    }
}
