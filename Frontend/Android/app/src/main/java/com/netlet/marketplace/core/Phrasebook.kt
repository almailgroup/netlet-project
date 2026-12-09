package com.netlet.marketplace.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One counted sentence's forms, by plural category (`Shared/i18n/plurals.ts`). */
@Serializable
data class PluralEntry(val param: String, val en: Map<String, String>? = null, val ar: Map<String, String>? = null) {
    fun forms(language: Language) = if (language == Language.AR) ar else en
}

/**
 * NetLet's one dictionary — `dictionary.json` and `plurals.json`, which
 * `pnpm ios:resources` writes from `Shared/i18n/` for both apps — so the
 * Android app says exactly what the web and the iPhone app say, in both
 * languages. `translate()` in TypeScript and `Phrasebook` in Swift, rule for
 * rule: the plural form for this number, then the language's string, then
 * English, then the key itself.
 */
class Phrasebook(
    private val entries: Map<String, Map<String, String>>,
    private val plurals: Map<String, PluralEntry>,
) {
    fun has(key: String) = entries["en"]?.containsKey(key) == true

    fun text(key: String, language: Language, params: Map<String, String> = emptyMap()): String {
        val template = pluralForm(key, language, params)
            ?: entries[language.code]?.get(key)
            ?: entries["en"]?.get(key)
            ?: key
        if (params.isEmpty()) return template
        val out = StringBuilder()
        var i = 0
        while (i < template.length) {
            val open = template.indexOf('{', i)
            if (open < 0) { out.append(template, i, template.length); break }
            out.append(template, i, open)
            val close = template.indexOf('}', open)
            if (close < 0) { out.append(template, open, template.length); break }
            val name = template.substring(open + 1, close)
            val value = params[name]
            if (value != null && name.isNotEmpty() && name.all { it.isLetterOrDigit() || it == '_' }) {
                out.append(value)
                i = close + 1
                // A value ending on its own dot takes no second one ("د.ك.").
                if (i < template.length && template[i] == '.' && endsOnDot(value)) i += 1
            } else {
                out.append(template, open, close + 1)
                i = close + 1
            }
        }
        return out.toString()
    }

    private fun pluralForm(key: String, language: Language, params: Map<String, String>): String? {
        val entry = plurals[key] ?: return null
        val forms = entry.forms(language) ?: return null
        val raw = params[entry.param] ?: return null
        val n = raw.filterNot { it in ",٬  " }.toIntOrNull() ?: return null
        return forms[pluralCategory(n, language)]
    }

    companion object {
        private val marks = setOf('‎', '‏', '؜', '⁦', '⁧', '⁨', '⁩')

        fun endsOnDot(value: String): Boolean = value.trimEnd { it in marks }.endsWith(".")

        /** CLDR's categories for the two languages, which is what `Intl.PluralRules` answers. */
        fun pluralCategory(n: Int, language: Language): String = when (language) {
            Language.EN -> if (n == 1) "one" else "other"
            Language.AR -> when {
                n == 0 -> "zero"
                n == 1 -> "one"
                n == 2 -> "two"
                n % 100 in 3..10 -> "few"
                n % 100 in 11..99 -> "many"
                else -> "other"
            }
        }

        private val json = Json { ignoreUnknownKeys = true }

        fun read(dictionary: String, plurals: String): Phrasebook = Phrasebook(
            json.decodeFromString(dictionary),
            json.decodeFromString(plurals),
        )
    }
}
