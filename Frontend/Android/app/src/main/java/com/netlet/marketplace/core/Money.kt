package com.netlet.marketplace.core

import android.icu.text.NumberFormat
import android.icu.util.Currency
import android.icu.util.ULocale
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.abs

/**
 * An amount of money, held in fils — thousandths of a dinar — never as a
 * floating-point number: the dinar has three decimal places and a binary
 * fraction cannot hold 24.375. The iPhone app's `Money`, the same rules.
 *
 * It reads the two shapes the API uses: `{ "amount": "4.750",
 * "currencyCode": "KWD" }` on the catalogue and the cart, and a bare
 * `"72.000"` on an order.
 */
@Serializable(with = MoneySerializer::class)
data class Money(val fils: Long, val currencyCode: String = "KWD") : Comparable<Money> {

    /** The amount as the API writes it: three decimals, a dot, no grouping. */
    val amount: String
        get() {
            val sign = if (fils < 0) "-" else ""
            val value = abs(fils)
            return "$sign${value / 1000}.${(value % 1000).toString().padStart(3, '0')}"
        }

    val isZero: Boolean get() = fils == 0L

    operator fun plus(other: Money) = Money(fils + other.fils, currencyCode)
    operator fun minus(other: Money) = Money(fils - other.fils, currencyCode)
    operator fun times(count: Int) = Money(fils * count, currencyCode)
    override fun compareTo(other: Money) = fils.compareTo(other.fils)

    /**
     * The web's `formatMoney`: the currency's own three decimals, and a whole
     * amount drawn clean — "KWD 129", not "KWD 129.000" — in Latin digits on
     * both pages, by ICU as the browser's `Intl` writes it.
     */
    fun formatted(language: Language): String = format(language, if (fils % 1000 == 0L) 0 else 3)

    /** The amount in full, a whole one too — "KWD 75.000": a document's figure. */
    fun exact(language: Language): String = format(language, 3)

    private fun format(language: Language, digits: Int): String = runCatching {
        val formatter = NumberFormat.getCurrencyInstance(ULocale(language.icuLocale))
        formatter.currency = Currency.getInstance(currencyCode)
        formatter.minimumFractionDigits = digits
        formatter.maximumFractionDigits = digits
        formatter.format(java.math.BigDecimal.valueOf(fils, 3))
    }.getOrElse { "$currencyCode $amount" }

    companion object {
        val ZERO = Money(0)

        /** Reads a decimal string — "4.750", "72", "385.00" — or null if it is not one. */
        fun parse(text: String, currencyCode: String = "KWD"): Money? = parseFils(text)?.let { Money(it, currencyCode) }

        fun parseFils(text: String): Long? {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return null
            val negative = trimmed.startsWith("-")
            val body = if (negative) trimmed.drop(1) else trimmed
            val parts = body.split(".")
            if (parts.size > 2) return null
            val whole = parts[0]
            if (whole.isEmpty() || !whole.all { it in '0'..'9' }) return null
            var fraction = 0L
            if (parts.size == 2) {
                val digits = parts[1]
                if (digits.isEmpty() || digits.length > 3 || !digits.all { it in '0'..'9' }) return null
                fraction = digits.padEnd(3, '0').toLong()
            }
            val fils = whole.toLong() * 1000 + fraction
            return if (negative) -fils else fils
        }
    }
}

object MoneySerializer : KSerializer<Money> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("Money", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): Money {
        val json = (decoder as? JsonDecoder)?.decodeJsonElement()
            ?: return Money.parse(decoder.decodeString()) ?: Money.ZERO
        return when (json) {
            is JsonPrimitive -> json.contentOrNull?.let { Money.parse(it) } ?: Money.ZERO
            is JsonObject -> {
                val amount = json["amount"]?.jsonPrimitive?.contentOrNull ?: "0"
                val code = json["currencyCode"]?.jsonPrimitive?.contentOrNull ?: "KWD"
                Money.parse(amount, code) ?: Money(0, code)
            }
            else -> Money.ZERO
        }
    }

    override fun serialize(encoder: Encoder, value: Money) = encoder.encodeString(value.amount)
}
