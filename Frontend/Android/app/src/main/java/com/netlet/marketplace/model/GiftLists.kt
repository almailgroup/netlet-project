package com.netlet.marketplace.model

import com.netlet.marketplace.core.ContactFilter
import kotlinx.serialization.Serializable
import java.text.Normalizer

/**
 * A published list as a giver sees it (`wishlists.byToken`, `findByPhone`,
 * `findByName`): what is on it and whether each is taken, never by whom — the
 * iPhone's `GiftList`.
 */
@Serializable
data class GiftList(
    val token: String,
    val title: String,
    val ownerName: String? = null,
    val items: List<Item> = emptyList(),
    /** Whether a giver may say who a gift is from; false until migration 0092 is pasted, absent from an older server. */
    val namesOpen: Boolean? = null,
) {
    @Serializable
    data class Item(
        val productId: String,
        val note: String? = null,
        val quantity: Int = 1,
        /** available, claimed or bought. */
        val state: String,
        val claimedByYou: Boolean = false,
        /** What this viewer said their gift is from, or null for anonymous. Only beside [claimedByYou]. */
        val yourName: String? = null,
    )

    val anyAvailable: Boolean get() = items.any { it.state == "available" }
}

/**
 * What a giver typed into the gift lookup — `giftLookup` in
 * `Shared/commerce/wishlist.ts`, on its cases: a Kuwaiti number first, since
 * "5012 3456" is a name nobody has, then a name an owner shows on a public list
 * (two to sixty characters with a letter in it), or neither.
 */
sealed class GiftLookup {
    data class Phone(val phone: String) : GiftLookup()
    data class Name(val name: String) : GiftLookup()

    companion object {
        const val NAME_MAX = 60
        private const val COUNTRY_CODE = "965"
        private const val LOCAL_DIGITS = 8

        fun read(raw: String?): GiftLookup? {
            val text = Normalizer.normalize(raw.orEmpty(), Normalizer.Form.NFC).trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
            if (normalisePhone(text) != null) return Phone(text)
            if (text.length in 2..NAME_MAX && text.any { it.isLetter() }) return Name(text)
            return null
        }

        /** `normalisePhone`: `+965` and eight digits, however it was typed, or null for anything that is not a Kuwaiti number. */
        fun normalisePhone(raw: String?): String? {
            if (raw.isNullOrBlank()) return null
            val digits = raw.trim().map {
                when (it) {
                    in '٠'..'٩' -> '0' + (it - '٠')
                    in '۰'..'۹' -> '0' + (it - '۰')
                    else -> it
                }
            }.filter { it in '0'..'9' }.joinToString("")
            val withoutTrunk = if (digits.startsWith("00$COUNTRY_CODE")) digits.drop(2) else digits
            val local = if (withoutTrunk.startsWith(COUNTRY_CODE)) withoutTrunk.drop(COUNTRY_CODE.length) else withoutTrunk
            if (local.length != LOCAL_DIGITS) return null
            return "+$COUNTRY_CODE$local"
        }
    }
}

/**
 * Who a gift off somebody's list is from, the giver's choice (migration 0092):
 * a name they type, shown to the list's owner once the gift arrives, or
 * anonymous. `giverNameProblem`, `cleanGiverName` and `suggestedGiverName` in
 * `Shared/commerce/wishlist.ts`, on the same cases; the server refuses the same
 * names whatever the app says.
 */
object GiverName {
    /** Composed, trimmed, its runs of space one. */
    fun clean(raw: String?): String =
        Normalizer.normalize(raw.orEmpty(), Normalizer.Form.NFC).split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")

    /** The last part of the refusal's key (`wishlist.<problem>`), or null. Counts what a person sees, so an Arabic name is not cut short. */
    fun problem(raw: String?, max: Int = 60): String? {
        val name = clean(raw)
        if (name.isEmpty()) return "giverNameNeeded"
        if (name.codePointCount(0, name.length) > max) return "giverNameTooLong"
        if (ContactFilter.findings(name).isNotEmpty()) return "giverNameContact"
        return null
    }

    /** The box's start: the first word of the account's name, never more. */
    fun suggested(accountName: String?, max: Int = 60): String {
        val first = clean(accountName).split(' ').firstOrNull().orEmpty()
        return if (first.codePointCount(0, first.length) <= max) first else first.substring(0, first.offsetByCodePoints(0, max))
    }
}
