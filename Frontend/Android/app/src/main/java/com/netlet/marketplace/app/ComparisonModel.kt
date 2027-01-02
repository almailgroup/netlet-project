package com.netlet.marketplace.app

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.netlet.marketplace.model.CompareRules
import com.netlet.marketplace.model.Product
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * The products being compared on this phone (the web's `lib/compareList.ts`,
 * the iPhone's `Comparison`). It is kept on the phone and never sent to be
 * stored, the browsing history's rule.
 */
class ComparisonModel(private val prefs: SharedPreferences) {
    var entries by mutableStateOf(CompareRules.clean(read()))
        private set

    val ids: List<String> get() = entries.map { it.id }

    fun holds(id: String) = entries.any { it.id == id }

    /** Puts a product in; false when there are four already. */
    fun add(product: Product): Boolean {
        val next = CompareRules.with(entries, CompareRules.entry(product))
        if (!next.full) keep(next.list)
        return !next.full
    }

    fun keep(list: List<CompareRules.Entry>) {
        entries = list
        if (list.isEmpty()) prefs.edit().remove(KEY).apply()
        else prefs.edit().putString(KEY, Json.encodeToString(ListSerializer(CompareRules.Entry.serializer()), list)).apply()
    }

    private fun read(): List<CompareRules.Entry> = prefs.getString(KEY, null)?.let { stored ->
        runCatching { Json.decodeFromString(ListSerializer(CompareRules.Entry.serializer()), stored) }.getOrNull()
    }.orEmpty()

    companion object {
        const val KEY = "netlet.compare"
    }
}
