package com.netlet.marketplace.model

import com.netlet.marketplace.core.AccountPlace
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.SearchRank

/**
 * The account's own search — the iPhone's `AccountSearch` and the web's
 * `accountPlacesMatching`: every place on the account a shopper looks for, by
 * its name, its page and the words it answers to, in both languages, so
 * "password" finds the password on either page. A place named by the search
 * comes before one found by its page; one whose page this account has not got
 * (`needs`) is left out.
 */
object AccountSearch {
    fun matching(search: com.netlet.marketplace.core.SearchRank, term: String, places: List<AccountPlace>, has: (String) -> Boolean, words: (String, Language) -> String): List<AccountPlace> {
        fun both(key: String) = listOf(words(key, Language.EN), words(key, Language.AR))
        val found = places.filter { place ->
            (place.needs?.let(has) ?: true) &&
                search.textsMatch((listOf(place.label) + listOfNotNull(place.within) + place.words).flatMap(::both), term)
        }
        val named = { place: AccountPlace -> search.textsMatch(both(place.label), term) }
        return found.filter(named) + found.filterNot(named)
    }
}
