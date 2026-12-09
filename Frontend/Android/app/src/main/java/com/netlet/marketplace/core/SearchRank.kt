package com.netlet.marketplace.core

import com.netlet.marketplace.model.Product
import kotlinx.serialization.Serializable
import java.text.BreakIterator

/** The shop's search rule's data (`search.json`, exported from `Shared/commerce/search.ts`). */
@Serializable
data class SearchRules(
    val foldFrom: String = "",
    val foldTo: String = "",
    val foldMarks: String = "[ً-ٰ]",
    val maxQueryWords: Int = 6,
    /** The longest term the server takes (`MAX_SEARCH_TERM`), in UTF-16 units as it counts them. */
    val maxTerm: Int = 120,
    val synonymGroups: List<List<String>> = emptyList(),
)

/**
 * The shop's one search rule (`Shared/commerce/search.ts`, the iPhone's
 * `SearchRank`), for the searches the app answers from what it already
 * holds — a store's own shelf. A word in the title counts above the brand, the
 * brand above the department (in both languages), then tags, a variant's name
 * and the description; a whole word above a word it only starts; the
 * shopper's own word for a thing (`SYNONYM_GROUPS`) a little less than the
 * word itself. Words are compared as people mean them: Arabic's spellings
 * folded, its article and sound plural taken off, an English plural taken
 * off. The folding table and the synonyms come from the shared code, so the
 * three cannot drift.
 */
class SearchRank(
    private val rules: SearchRules = SearchRules(),
    /** Each department's English name to its Arabic one, so either finds it. */
    private val departmentArabic: Map<String, String> = emptyMap(),
) {
    /** Each folded character to what it reads as; the tatweel to nothing. */
    private val foldMap: Map<Int, String> = run {
        val from = rules.foldFrom.codePoints().toArray()
        val to = rules.foldTo.codePoints().toArray()
        from.withIndex().associate { (index, point) -> point to (if (index < to.size) String(Character.toChars(to[index])) else "") }
    }
    private val marks = runCatching { Regex(rules.foldMarks) }.getOrNull()
    private val wordPattern = Regex("[\\p{L}\\p{N}]+")

    /**
     * The term as the server takes it (`cleanSearchTerm`): control characters
     * read as spaces, trimmed, and cut to the server's length from its start,
     * never through a character.
     */
    fun clean(term: String): String {
        val plain = buildString { term.forEach { append(if (it.code < 0x20 || it.code == 0x7F) ' ' else it) } }.trim()
        if (plain.length <= rules.maxTerm) return plain
        val characters = BreakIterator.getCharacterInstance()
        characters.setText(plain)
        var end = 0
        var next = characters.next()
        while (next != BreakIterator.DONE && next <= rules.maxTerm) {
            end = next
            next = characters.next()
        }
        return plain.substring(0, end).trim()
    }

    /** Lower case, the spellings keyboards disagree on folded, digits read as digits, the vowel marks dropped (`foldText`). */
    fun fold(text: String?): String {
        if (text.isNullOrEmpty()) return ""
        val folded = buildString {
            text.lowercase().codePoints().forEach { point -> append(foldMap[point] ?: String(Character.toChars(point))) }
        }
        return marks?.replace(folded, "") ?: folded
    }

    /** The words in a text, folded (`tokensOf`). */
    fun tokens(text: String?): List<String> {
        val folded = fold(text)
        if (folded.isEmpty()) return emptyList()
        return wordPattern.findAll(folded).map { it.value }.toList()
    }

    private fun isArabic(word: String) = word.any { it.code in 0x0600..0x06FF }

    /** A word without its article or plural (`stemWord`). */
    fun stem(word: String): String {
        val length = word.length
        if (isArabic(word)) {
            var stem = word
            if (listOf("وال", "بال", "فال", "كال").any { stem.startsWith(it) } && length - 3 >= 2) {
                stem = stem.drop(3)
            } else if (stem.startsWith("لل") && length - 2 >= 2) {
                stem = stem.drop(2)
            } else if (stem.startsWith("ال") && length - 2 >= 2) {
                stem = stem.drop(2)
            }
            if (stem.endsWith("ات") && stem.length - 2 >= 3) stem = stem.dropLast(2)
            return stem
        }
        if (length <= 3 || word.any { it in '0'..'9' }) return word
        var stem = word
        if (stem.endsWith("ies") && stem.length > 4) {
            stem = stem.dropLast(3) + "i"
        } else if (ES_ENDING.containsMatchIn(stem)) {
            stem = stem.dropLast(2)
        } else if (stem.endsWith("s") && !KEEPS_S.containsMatchIn(stem)) {
            stem = stem.dropLast(1)
        }
        if (stem.length > 3 && stem.endsWith("y")) {
            stem = stem.dropLast(1) + "i"
        } else if (stem.length > 3 && stem.endsWith("e")) {
            stem = stem.dropLast(1)
        }
        return stem
    }

    /** The stems of a text's words (`searchWords`). */
    fun words(text: String?): List<String> = tokens(text).map(::stem)

    private val groupStems: List<List<String>> by lazy { rules.synonymGroups.map { group -> group.flatMap { words(it) }.distinct() } }

    private val groupsByStem: Map<String, List<Int>> by lazy {
        buildMap<String, MutableList<Int>> {
            groupStems.forEachIndexed { index, stems -> stems.forEach { getOrPut(it) { mutableListOf() }.add(index) } }
        }
    }

    /** The other words for the same thing (`synonymsOf`). */
    fun synonyms(stem: String): List<String> =
        groupsByStem[stem].orEmpty().flatMap { groupStems[it] }.distinct().filter { it != stem }

    data class QueryWord(val stem: String, val synonyms: List<String>)

    fun queryWords(term: String): List<QueryWord> =
        words(term).distinct().take(rules.maxQueryWords).map { QueryWord(it, synonyms(it)) }

    /** What a search reads of a product (`SearchDoc`). */
    data class Doc(
        val title: String,
        val brand: String? = null,
        val department: String? = null,
        val tags: List<String> = emptyList(),
        val variants: List<String> = emptyList(),
        val description: String? = null,
    )

    fun doc(product: Product): Doc {
        val brand = product.attributes.firstOrNull { it.key == "brand" && it.namespace != "reviews" }?.value?.trim()
        return Doc(
            title = product.title,
            brand = brand?.takeIf { it.isNotEmpty() },
            department = product.productType,
            tags = product.tags,
            variants = product.variants.map { it.title } + product.options.flatMap { it.values },
            description = product.description,
        )
    }

    private class Field(val weight: Double, val tokens: List<String>)

    private fun fields(doc: Doc): List<Field> = listOf(
        Field(10.0, words(doc.title)),
        Field(8.0, words(doc.brand)),
        Field(6.0, words(doc.department) + words(doc.department?.let { departmentArabic[it] })),
        Field(4.0, doc.tags.flatMap { words(it) }),
        Field(3.0, doc.variants.flatMap { words(it) }),
        Field(1.0, words(doc.description)),
    )

    private fun match(token: String, word: QueryWord): Double {
        if (token == word.stem) return 1.0
        if (token.startsWith(word.stem)) return 0.5
        for (synonym in word.synonyms) {
            if (token == synonym) return 0.8
            if (synonym.length >= 4 && token.startsWith(synonym)) return 0.4
        }
        return 0.0
    }

    /**
     * Whether every word of a search is somewhere in these texts — whole,
     * begun or a synonym (`textsMatch`). Nothing typed is everything.
     */
    fun textsMatch(texts: List<String?>, term: String): Boolean {
        val wanted = queryWords(term)
        if (wanted.isEmpty()) return true
        val tokens = texts.flatMap { words(it) }
        return wanted.all { word -> tokens.any { match(it, word) > 0 } }
    }

    /** How well a product answers the words; nought when any word is nowhere in it (`scoreDoc`). */
    fun score(doc: Doc, words: List<QueryWord>): Double {
        if (words.isEmpty()) return 1.0
        val fields = fields(doc)
        var total = 0.0
        for (word in words) {
            var best = 0.0
            for (field in fields) for (token in field.tokens) best = maxOf(best, field.weight * match(token, word))
            if (best == 0.0) return 0.0
            total += best
        }
        return total
    }

    /** The products that answer the words, best first; ties keep their order (`rankBySearch`). */
    fun rank(products: List<Product>, term: String): List<Product> {
        val words = queryWords(term)
        return products.withIndex()
            .map { (index, product) -> Triple(index, product, score(doc(product), words)) }
            .filter { it.third > 0 }
            .sortedWith(compareByDescending<Triple<Int, Product, Double>> { it.third }.thenBy { it.first })
            .map { it.second }
    }

    private companion object {
        val ES_ENDING = Regex("(?:ss|x|z|ch|sh)es$")
        val KEEPS_S = Regex("(?:ss|us|is)$")
    }
}
