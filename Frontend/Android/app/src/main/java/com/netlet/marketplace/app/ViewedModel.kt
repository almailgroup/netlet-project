package com.netlet.marketplace.app

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * What this phone looked at lately: the home page's "Previously viewed" shelf
 * and the account's browsing history. It is the web's `lib/recentlyViewed.ts`
 * and the iPhone's `RecentlyViewed`, rule for rule.
 *
 * It is kept on the phone and never sent to be stored. The product page
 * records an opening by the product's id, newest first and once; the shelf
 * reads the products back by id, so the cards carry today's price and photo.
 * Nothing older than [DAYS] is offered back, and at most [MOST] are kept.
 */
class ViewedModel(private val prefs: SharedPreferences, private val now: () -> Long = System::currentTimeMillis) {
    @Serializable
    data class Entry(val id: String, val at: Long)

    var entries by mutableStateOf(fresh(read(), now()))
        private set

    /** The ids alone, newest first: what the shelf asks for. */
    val ids: List<String> get() = entries.map { it.id }

    fun remember(id: String) {
        entries = with(entries, id, now())
        write()
    }

    /** Takes every product named off: one product's own remove, or the history's Delete (n). */
    fun forget(ids: Collection<String>) {
        entries = without(entries, ids)
        write()
    }

    fun clear() {
        entries = emptyList()
        write()
    }

    private fun read(): List<Entry> = prefs.getString(KEY, null)?.let { stored ->
        runCatching { json.decodeFromString(ListSerializer(Entry.serializer()), stored) }.getOrNull()
    }.orEmpty()

    private fun write() {
        if (entries.isEmpty()) prefs.edit().remove(KEY).apply()
        else prefs.edit().putString(KEY, json.encodeToString(ListSerializer(Entry.serializer()), entries)).apply()
    }

    companion object {
        const val KEY = "netlet.recentlyViewed"
        /** The most kept (`MAX_VIEWED`). */
        const val MOST = 24
        /** Older than this, an opening is forgotten (`VIEWED_DAYS`). */
        const val DAYS = 90
        /** Longer than any product id; the storefront's is a number or a demo handle. */
        const val LONGEST_ID = 191
        private const val DAY_MS = 24L * 60 * 60 * 1000
        private val json = Json { ignoreUnknownKeys = true }

        /** The list with [id] put first, once (`withViewed`). */
        fun with(list: List<Entry>, id: String, at: Long): List<Entry> {
            if (id.isEmpty() || id.length > LONGEST_ID) return list
            return (listOf(Entry(id, at)) + list.filter { it.id != id }).take(MOST)
        }

        /** The list without every product named, the rest in order (`withoutViewed`). */
        fun without(list: List<Entry>, ids: Collection<String>): List<Entry> {
            val gone = ids.toSet()
            return list.filter { it.id !in gone }
        }

        /** The entries still worth offering: well formed, newest first, inside the window, once each (`freshViewed`). */
        fun fresh(list: List<Entry>, now: Long): List<Entry> {
            val floor = now - DAYS * DAY_MS
            val seen = HashSet<String>()
            return list.filter { it.id.isNotEmpty() && it.id.length <= LONGEST_ID && it.at >= floor }
                .sortedByDescending { it.at }
                .filter { seen.add(it.id) }
                .take(MOST)
        }
    }
}
