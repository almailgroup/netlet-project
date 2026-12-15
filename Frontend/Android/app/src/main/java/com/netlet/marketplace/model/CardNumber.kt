package com.netlet.marketplace.model

/** The networks NetLet takes for a saved card, in the order they are drawn. */
enum class CardBrand(val tag: String) { VISA("visa"), MASTERCARD("mastercard"), AMEX("amex") }

/**
 * A card number as it is typed into "Add a payment method" — the web's
 * `Shared/commerce/cardNumber.ts` and the iPhone's `CardNumber`, rule for
 * rule, tested on its own cases (`CardNumberTest`), on the owner's word
 * ("once you enter your card number it should automatically detect what type
 * of card it is. Visa, Mastercard or American Express"). Nothing here keeps
 * or sends a number: the sheet is a preview, and these are what it says as
 * somebody types.
 */
object CardNumber {
    /** The longest number any of the three has. */
    const val MAX_DIGITS = 19

    enum class NumberProblem { UNSUPPORTED, INVALID }
    enum class ExpiryProblem { MONTH, PAST }

    /** The digits of what was typed — spaces, dashes and Arabic-Indic digits allowed — at most [MAX_DIGITS]. */
    fun digits(typed: String): String = latin(typed).take(MAX_DIGITS)

    /** Visa starts with 4; Mastercard with 51 to 55 or 2221 to 2720; American Express with 34 or 37. */
    fun brand(digits: String): CardBrand? {
        if (digits.startsWith("4")) return CardBrand.VISA
        if (digits.startsWith("34") || digits.startsWith("37")) return CardBrand.AMEX
        if (digits.length >= 2 && digits[0] == '5' && digits[1] in '1'..'5') return CardBrand.MASTERCARD
        if (digits.length >= 4) {
            val first4 = digits.take(4).toIntOrNull()
            if (first4 != null && first4 in 2221..2720) return CardBrand.MASTERCARD
        }
        return null
    }

    /** Whether the digits so far can no longer become a number of any of the three. */
    fun unsupported(digits: String): Boolean {
        if (digits.isEmpty() || brand(digits) != null) return false
        return when (digits[0]) {
            '3', '5' -> digits.length >= 2
            '2' -> {
                val head = digits.take(4)
                (2221..2720).none { it.toString().startsWith(head) }
            }
            else -> true
        }
    }

    fun lengths(brand: CardBrand?): List<Int> = when (brand) {
        CardBrand.AMEX -> listOf(15)
        CardBrand.MASTERCARD -> listOf(16)
        CardBrand.VISA -> listOf(13, 16, 19)
        null -> listOf(16)
    }

    fun maxDigits(brand: CardBrand?): Int = lengths(brand).max()

    /** 4-6-5 for American Express, fours for the rest. */
    fun groups(brand: CardBrand?): List<Int> = if (brand == CardBrand.AMEX) listOf(4, 6, 5) else listOf(4, 4, 4, 4, 3)

    private fun grouped(text: String, brand: CardBrand?): String {
        val out = mutableListOf<String>()
        var at = 0
        for (size in groups(brand)) {
            if (at >= text.length) break
            out += text.substring(at, minOf(at + size, text.length))
            at += size
        }
        return out.joinToString(" ")
    }

    /** The digits written as the card prints them. */
    fun formatted(digits: String): String {
        val brand = brand(digits)
        return grouped(digits.take(maxDigits(brand)), brand)
    }

    /** The number as the card's face shows it: what was typed, and dots for the rest. */
    fun face(digits: String, brand: CardBrand?): String {
        val length = if (brand == CardBrand.AMEX) 15 else maxOf(16, digits.length)
        return grouped((digits + "•".repeat(length)).take(length), brand)
    }

    /** The check digit every card number carries (Luhn). */
    fun luhnValid(digits: String): Boolean {
        if (digits.isEmpty() || digits.any { it !in '0'..'9' }) return false
        var sum = 0
        for ((index, character) in digits.reversed().withIndex()) {
            var digit = character - '0'
            if (index % 2 == 1) {
                digit *= 2
                if (digit > 9) digit -= 9
            }
            sum += digit
        }
        return sum % 10 == 0
    }

    /** None of the three as soon as the first digits say so; a wrong check digit once the number is whole. */
    fun problem(digits: String): NumberProblem? {
        if (unsupported(digits)) return NumberProblem.UNSUPPORTED
        val brand = brand(digits) ?: return null
        val whole = digits.length >= maxDigits(brand) || (brand == CardBrand.VISA && digits.length == 16)
        return if (whole && !luhnValid(digits)) NumberProblem.INVALID else null
    }

    /** Four on the front of an American Express, three on the back of the rest. */
    fun cvcLength(brand: CardBrand?): Int = if (brand == CardBrand.AMEX) 4 else 3

    fun cvcDigits(typed: String, brand: CardBrand?): String = latin(typed).take(cvcLength(brand))

    /** An expiry as typed, written MM/YY: the slash comes by itself after the month. */
    fun formatExpiry(typed: String): String {
        var digits = latin(typed).take(4)
        if (digits.length == 1 && (digits.toIntOrNull() ?: 0) > 1) digits = "0$digits"
        if (digits.length <= 2) return if (digits.length == 2 && typed.contains('/')) "$digits/" else digits
        return digits.take(2) + "/" + digits.drop(2)
    }

    /** What to say under the expiry, against the shopper's own month. */
    fun expiryProblem(expiry: String, year: Int, month: Int): ExpiryProblem? {
        val digits = expiry.filter { it in '0'..'9' }
        if (digits.length < 2) return null
        val typedMonth = digits.take(2).toInt()
        if (typedMonth < 1 || typedMonth > 12) return ExpiryProblem.MONTH
        if (digits.length < 4) return null
        val typedYear = 2000 + digits.substring(2, 4).toInt()
        return if (typedYear < year || (typedYear == year && typedMonth < month)) ExpiryProblem.PAST else null
    }

    /** The digits alone, Arabic-Indic ones read as Latin. */
    private fun latin(text: String): String = buildString {
        for (ch in text) when (ch) {
            in '0'..'9' -> append(ch)
            in '٠'..'٩' -> append('0' + (ch - '٠'))
            in '۰'..'۹' -> append('0' + (ch - '۰'))
            else -> {}
        }
    }
}
