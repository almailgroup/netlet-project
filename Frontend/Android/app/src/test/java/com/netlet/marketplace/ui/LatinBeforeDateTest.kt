package com.netlet.marketplace.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A line takes its first word's direction. A review by "Noura A." on the
 * Arabic page ran left to right, and its date, "3 أكتوبر 2026", was drawn
 * "3 2026 أكتوبر". A name, a reference or an option written before a date or
 * a price is kept to itself (U+2068 or U+2066), so the line's first word is
 * the page's own.
 */
class LatinBeforeDateTest {
    private val root = File("src/main/java/com/netlet/marketplace/ui")
    private val dates = Regex("""shop(Date|DateTime|Day)\(""")

    /** What may lead a line with a date in it: a word of the page's, the date itself, or something kept to itself. */
    private fun leads(piece: String): Boolean {
        val own = listOf("\u2068", "\u2066", "\\u2068", "\\u2066", "latin(", "::latin", "app.t(", "shopDate(", "shopDateTime(", "shopDay(", "sizeWords(", "StockMove.reasonKey(", "com.netlet.marketplace.ui.account.shop")
        return own.any { piece.contains(it) }
    }

    private fun lines(): List<Pair<String, String>> = root.walkTopDown().filter { it.extension == "kt" }
        .flatMap { file -> file.readLines().mapIndexed { index, line -> "${file.name}:${index + 1}" to line } }.toList()

    /** The dated lines among [lines] that something unprotected leads. */
    private fun bare(lines: List<Pair<String, String>>): List<String> = lines.filter { (_, line) ->
        val date = dates.find(line)?.range?.first ?: return@filter false
        val join = line.indexOf(" · ")
        // Nothing comes before the date where the date leads, or where it is a list of dates that is joined.
        if (join < 0 || date < join && !line.contains("listOf") || line.contains("""joinToString(" · ") {""")) return@filter false
        val first = Regex("""listOf(?:NotNull)?\((.*)""").find(line)?.groupValues?.get(1)?.substringBefore(", shop") ?: line.substringAfter('"').substringBefore(" · ")
        !leads(first)
    }.map { it.first }

    @Test fun nothingLatinLeadsALineWithADateInIt() {
        val read = lines().filter { (_, line) -> dates.containsMatchIn(line) && line.contains(" · ") }
        assertTrue("it reads the lines that join a date: ${read.size}", read.size >= 15)
        assertEquals(emptyList<String>(), bare(read))
    }

    @Test fun theLinesThatWereScrambledAreCaught() {
        val were = listOf(
            "review" to """Text("${'$'}author · ${'$'}{shopDate(review.createdAt, app.language)}", style = muted)""",
            "help" to """Text(listOfNotNull(conversation.orderReference, shopDate(conversation.lastMessageAt, app.language)).joinToString(" · "))""",
        )
        assertEquals(listOf("review", "help"), bare(were))
    }
}
