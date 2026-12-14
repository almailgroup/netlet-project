package com.netlet.marketplace.model

import com.netlet.marketplace.core.Language
import java.util.Locale

/**
 * What the account home's tiles hold, the iPhone's `AccountHome`: the last
 * few pictures of what is in each, read from the server's own answers.
 */
object AccountTiles {
    /** At most this many pictures a tile, the iPhone's and the web's four. */
    const val MOST = 4

    /** The first pictures across rows, each once, in their order: the orders' own photos, a product's first, a list's. */
    fun firstPhotos(groups: List<List<String>>): List<String> =
        groups.asSequence().flatten().map(String::trim).filter(String::isNotEmpty).distinct().take(MOST).toList()

    /** A flag from a country code, by its regional-indicator letters — `flagOf`, the iPhone's `QuickSettingsCard.flag`. */
    fun flag(code: String): String {
        val letters = code.trim().uppercase()
        if (letters.length != 2 || !letters.all { it in 'A'..'Z' }) return ""
        return letters.map { Character.toChars(0x1F1E6 + (it - 'A')).concatToString() }.joinToString("")
    }

    /** A country's name as the phone writes it in the page's language (the iPhone's `CountryNames.name`). */
    fun countryName(code: String, language: Language): String =
        Locale("", code).getDisplayCountry(Locale.forLanguageTag(if (language.isRightToLeft) "ar" else "en")).ifBlank { code }
}
