package com.netlet.marketplace.model

import com.netlet.marketplace.core.ContactFilter
import java.util.regex.Pattern

/** One piece of an answer: words, a search to show as a shelf, or a question to offer next. */
sealed interface ChatPiece {
    data class Text(val text: String) : ChatPiece
    data class Search(val term: String) : ChatPiece
    data class Ask(val question: String) : ChatPiece
}

/**
 * An answer read into its pieces (`Shared/ai/chatText.ts`, the iPhone's
 * `ChatText`): the model writes `[[search: words]]` and `[[ask: question]]`
 * on lines of their own; a search that is not plain words or a question that
 * is not a plain question, or either carrying contact details, is dropped
 * rather than shown, and a marker still being written while the answer
 * streams is held back.
 */
object ChatText {
    const val MAX_SEARCHES = 3
    const val MAX_ASKS = 3
    private const val MAX_TERM = 60
    private const val MAX_QUESTION = 80

    private val MARKER = Pattern.compile("\\[\\[\\s*(search|ask)\\s*:\\s*([^\\]\\n]{1,200}?)\\s*\\]\\]", Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE)
    private val TERM = Pattern.compile("^[\\p{L}\\p{N}][\\p{L}\\p{N}\\p{M} '&.,+\\-]*$", Pattern.UNICODE_CHARACTER_CLASS)
    private val QUESTION = Pattern.compile("^[\\p{L}\\p{N}][\\p{L}\\p{N}\\p{M} '&.,+\\-?!؟،()/%]*$", Pattern.UNICODE_CHARACTER_CLASS)

    private fun acceptable(kind: String, text: String): Boolean {
        val search = kind == "search"
        return text.length <= (if (search) MAX_TERM else MAX_QUESTION) &&
            (if (search) TERM else QUESTION).matcher(text).matches() &&
            ContactFilter.findings(text).isEmpty()
    }

    fun pieces(answer: String, streaming: Boolean = false): List<ChatPiece> {
        var text = answer
        if (streaming) {
            val open = text.lastIndexOf("[[")
            if (open >= 0 && text.indexOf("]]", open + 2) < 0) text = text.substring(0, open)
        }
        val pieces = mutableListOf<ChatPiece>()
        val seen = mapOf("search" to mutableSetOf<String>(), "ask" to mutableSetOf())
        var at = 0
        val matcher = MARKER.matcher(text)
        while (matcher.find()) {
            val before = text.substring(at, matcher.start())
            if (before.isNotBlank()) pieces += ChatPiece.Text(before)
            at = matcher.end()
            val kind = matcher.group(1)!!.lowercase()
            val said = matcher.group(2)!!.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
            val key = said.lowercase()
            val kept = seen.getValue(kind)
            if (acceptable(kind, said) && key !in kept && kept.size < (if (kind == "search") MAX_SEARCHES else MAX_ASKS)) {
                kept += key
                pieces += if (kind == "search") ChatPiece.Search(said) else ChatPiece.Ask(said)
            }
        }
        val rest = text.substring(at)
        if (rest.isNotBlank()) pieces += ChatPiece.Text(rest)
        return pieces.mapNotNull { piece ->
            if (piece !is ChatPiece.Text) return@mapNotNull piece
            val tidy = piece.text.replace(Regex("\\n{3,}"), "\n\n").trim()
            if (tidy.isEmpty()) null else ChatPiece.Text(tidy)
        }
    }

    /**
     * The part of the shopper's day (`partOfDay`): morning from five to noon,
     * afternoon to five, evening otherwise — night included.
     */
    fun partOfDay(hour: Int): String = when (hour) {
        in 5..11 -> "morning"
        in 12..16 -> "afternoon"
        else -> "evening"
    }

    /**
     * The name the welcome greets by (`greetingName`): the first word of the
     * account's name, and none for one too long or carrying contact details —
     * an address typed as a name, say.
     */
    fun greetingName(name: String?): String? {
        val first = name?.trim()?.split(Regex("\\s+"))?.firstOrNull().orEmpty()
        return first.takeIf { it.isNotEmpty() && it.length <= 40 && ContactFilter.findings(it).isEmpty() }
    }

    /**
     * The words of an answer as they are read aloud (`spokenAnswer`): its
     * text alone, never the markers, each list item a line without its bullet.
     */
    fun spokenAnswer(answer: String): String =
        pieces(answer).filterIsInstance<ChatPiece.Text>().joinToString("\n") { it.text }
            .split("\n")
            .map { it.replace(Regex("^\\s*[-•*]\\s+"), "").trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")

    data class Turn(val fromShopper: Boolean, val text: String, val state: String = "done")

    /**
     * What the row above the box offers (`nextQuestions`): the starters before
     * anything is asked; nothing while an answer is coming; after a whole
     * answer its own questions less those already asked, else the starters
     * not yet asked, at most three.
     */
    fun nextQuestions(turns: List<Turn>, starters: List<String>): Pair<List<String>, Boolean> {
        val last = turns.lastOrNull() ?: return starters to false
        if (last.fromShopper || last.state == "streaming") return emptyList<String>() to false
        val asked = turns.filter { it.fromShopper }.map { it.text.trim().lowercase() }.toSet()
        fun fresh(question: String) = question.trim().lowercase() !in asked
        val offered = if (last.state == "done") pieces(last.text).filterIsInstance<ChatPiece.Ask>().map { it.question }.filter(::fresh) else emptyList()
        if (offered.isNotEmpty()) return offered to true
        return starters.filter(::fresh).take(MAX_ASKS) to false
    }

    /**
     * The questions a product's own assistant opens on (`suggestedQuestions`):
     * what it is, the two its department's shoppers ask first, the
     * specifications only where there are rows, and who it is for — at most
     * `maxSuggestions`, as message keys.
     */
    fun suggestedQuestions(category: String?, hasSpecs: Boolean, rules: com.netlet.marketplace.core.AiRules): List<String> {
        val department = rules.departmentQuestions[(category ?: "").trim().lowercase()] ?: emptyList()
        return (listOf("assistant.openerWhat") + department + (if (hasSpecs) listOf("assistant.openerSpecs") else emptyList()) + "assistant.openerWho")
            .take(rules.maxSuggestions)
    }
}
