package com.netlet.marketplace.app

import android.content.SharedPreferences
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive

/**
 * The shopper's measurements for the size guide, kept on this phone only when
 * they tick "Remember", as the website keeps them in the browser and the
 * iPhone in its own settings (`netlet.measurements`). Never sent anywhere.
 */
class Measurements(private val prefs: SharedPreferences) {
    fun read(): Map<String, String> = runCatching {
        val stored = prefs.getString(KEY, null) ?: return emptyMap()
        (Json.parseToJsonElement(stored) as JsonObject).mapValues { it.value.jsonPrimitive.content }
    }.getOrDefault(emptyMap())

    /** Kept when asked, else forgotten: unticking "Remember" takes them off the phone. */
    fun keep(values: Map<String, String>, remember: Boolean) {
        val kept = values.filterValues { it.isNotBlank() }
        if (!remember || kept.isEmpty()) prefs.edit().remove(KEY).apply()
        else prefs.edit().putString(KEY, JsonObject(kept.mapValues { JsonPrimitive(it.value) }).toString()).apply()
    }

    companion object {
        const val KEY = "netlet.measurements"
    }
}
