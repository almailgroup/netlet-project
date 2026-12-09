package com.netlet.marketplace.core

import android.icu.text.NumberFormat
import android.icu.util.Currency
import android.icu.util.ULocale
import kotlinx.serialization.Serializable
import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * The currencies prices may be read in, and the reference rates
 * (`Shared/commerce/currency.ts`, exported as `currency.json`): the dinar, the
 * US dollar, the pound, the euro and the Gulf's. The iPhone's `CurrencyTable`.
 *
 * **NetLet sells in Kuwaiti dinars, and that does not change.** A display
 * currency is a reading aid on the shopping screens — a dinar price converted
 * at the day's rate and marked "≈" — while checkout charges, and every record
 * shows, dinars.
 */
@Serializable
data class CurrencyTable(
    val currencies: List<String> = listOf(SHOP),
    val rates: Map<String, Double> = mapOf(SHOP to 1.0),
    val asOf: String = "",
    val minorDigits: Map<String, Int> = mapOf(SHOP to 3),
) {
    fun knows(code: String): Boolean = code in currencies

    /**
     * A dinar amount in another currency, rounded to that currency's own minor
     * unit — `convertFromDinars`. Null without a rate, so the caller shows
     * dinars rather than an invented figure.
     */
    fun convert(fils: Long, to: String, rates: Map<String, Double> = this.rates): Double? {
        if (to == SHOP) return fils / 1000.0
        val rate = rates[to] ?: this.rates[to] ?: return null
        if (rate <= 0 || !rate.isFinite()) return null
        val scale = 10.0.pow(minorDigits[to] ?: 2)
        return (fils / 1000.0 * rate * scale).roundToLong() / scale
    }

    /** An amount in a currency, in the language's own way of writing it; a whole amount clean, as the dinar's is. */
    fun format(value: Double, code: String, language: Language): String = runCatching {
        val whole = value == Math.rint(value)
        val digits = if (whole) 0 else (minorDigits[code] ?: 2)
        val formatter = NumberFormat.getCurrencyInstance(ULocale(language.icuLocale))
        formatter.currency = Currency.getInstance(code)
        formatter.minimumFractionDigits = digits
        formatter.maximumFractionDigits = digits
        formatter.format(value)
    }.getOrElse { "$code $value" }

    companion object {
        const val SHOP = "KWD"

        /** "US Dollar (USD)", named by the phone in the page's language. */
        fun name(code: String, language: Language): String = runCatching {
            val name = Currency.getInstance(code).getDisplayName(ULocale(language.icuLocale).toLocale())
            if (name.isNullOrBlank() || name == code) code else "$name ($code)"
        }.getOrElse { code }
    }
}

/** The day's rates, as the server reads them (`commerce.currencyRates`). */
@Serializable
data class CurrencyRates(val rates: Map<String, Double> = emptyMap(), val asOf: String = "", val source: String = "")
