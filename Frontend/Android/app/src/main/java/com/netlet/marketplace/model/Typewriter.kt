package com.netlet.marketplace.model

/**
 * How an answer is typed onto the page — `Shared/ai/typewriter.ts` in Kotlin,
 * on its own cases (`TypewriterTest`). A model's words arrive in lumps; what
 * has arrived is let out a letter at a time at a steady pace that hurries when
 * a lot is waiting.
 *
 * Never seen half-written: a marker (`[[search: …]]`), stepped over whole and
 * waited for while it is still arriving; a list's dash, which comes with the
 * letter after it; spaces and line breaks, which do too; and a letter made of
 * several characters — a vowel mark, a flag, an emoji and its skin.
 */
object Typewriter {
    /** Letters a second when nothing much is waiting. */
    const val RATE = 55.0
    /** The more is waiting the quicker it types. */
    const val CATCH_UP = 2.4

    /** How many letters a second to type with [waiting] of them still to come. */
    fun rate(waiting: Int): Double = maxOf(RATE, waiting / CATCH_UP)

    /**
     * Types up to [letters] more of [text], of which [shown] characters are on
     * the page, and answers how many characters are now. [arriving] while the
     * model may still add to it.
     */
    fun on(text: String, shown: Int, letters: Int, arriving: Boolean): Int {
        var at = shown
        var left = letters
        while (true) {
            var next = at
            // Everything that comes free with the next letter.
            while (true) {
                if (next >= text.length) return if (arriving) at else text.length
                val letter = text[next]
                if (letter.isWhitespace()) { next += 1; continue }
                if (text.startsWith("[[", next)) {
                    val close = text.indexOf("]]", next)
                    if (close != -1) { next = close + 2; at = next; continue }
                    if (arriving) return at
                }
                if (arriving && letter == '[' && next == text.length - 1) return at
                if ((letter == '-' || letter == '•' || letter == '*') && startsLine(text, next)) {
                    if (next + 1 < text.length && text[next + 1].isWhitespace()) { next += 2; continue }
                    if (arriving && next == text.length - 1) return at
                }
                break
            }
            if (left < 1) return at
            at = letterEnd(text, next)
            left -= 1
        }
    }

    /** Whether only spaces stand between [at] and the start of its line. */
    private fun startsLine(text: String, at: Int): Boolean {
        var before = at - 1
        while (before >= 0 && (text[before] == ' ' || text[before] == '\t')) before -= 1
        return before < 0 || text[before] == '\n'
    }

    private const val JOINER = 0x200D

    private fun isFlag(point: Int) = point in 0x1F1E6..0x1F1FF

    private fun extends(point: Int): Boolean = when (Character.getType(point).toByte()) {
        Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> true
        else -> point in 0xFE00..0xFE0F || point in 0x1F3FB..0x1F3FF
    }

    /** Where the whole letter starting at [at] ends. */
    private fun letterEnd(text: String, at: Int): Int {
        val first = text.codePointAt(at)
        var end = at + Character.charCount(first)
        if (isFlag(first) && end < text.length && isFlag(text.codePointAt(end))) end += 2
        while (end < text.length) {
            val point = text.codePointAt(end)
            if (point == JOINER) {
                end += 1
                if (end < text.length) end += Character.charCount(text.codePointAt(end))
            } else if (extends(point)) end += Character.charCount(point) else break
        }
        return end
    }
}
