package com.netlet.marketplace.core

import java.text.Normalizer
import java.util.regex.Matcher
import java.util.regex.Pattern

/**
 * Whether a message carries a way to take the sale off NetLet — a phone
 * number, an email, a link or a handle on another platform. The Kotlin twin
 * of `Shared/commerce/contactFilter.ts` (and the iPhone's `ContactFilter`),
 * pattern for pattern, so a form can name what it found before the press is
 * answered. It decides nothing on its own: the server refuses the same text
 * whatever the app says.
 *
 * The patterns run with Unicode character classes, as the iPhone's ICU
 * expressions do, so `\s` is any space and `\b` knows Arabic letters.
 */
object ContactFilter {
    val KINDS = listOf("phone", "email", "link", "handle")

    /** The kinds found, in a fixed order, never the match itself. */
    fun findings(text: String): List<String> {
        val view = normalise(text)
        val addresses = addressView(view)
        val found = mutableSetOf<String>()
        if (hasPhone(view)) found += "phone"
        if (matches(email, addresses) || matches(mailProvider, view)) found += "email"
        if (matches(link, replace(email, addresses, " "))) found += "link"
        if (matches(atHandle, replace(email, view, " ")) ||
            matches(platformsLatin, view) || matches(platformsArabic, view) || matches(igHandle, view)
        ) found += "handle"
        return KINDS.filter { it in found }
    }

    // The view the patterns read

    /**
     * Lower case, compatibility forms folded, what draws nothing removed,
     * Arabic-Indic digits and spelled numbers read as digits, and a letter O
     * or l between digits read as the digit it stands in for.
     */
    fun normalise(text: String): String {
        val compatible = Normalizer.normalize(text, Normalizer.Form.NFKC)
        val plain = foldDigits(replace(invisible, compatible, "").lowercase())
        return replaceGroups(lookalike, spellOut(plain)) { groups ->
            when (groups[0]) { "o" -> "0"; "i", "l", "|" -> "1"; else -> groups[0] }
        }
    }

    private fun foldDigits(text: String): String {
        val out = StringBuilder(text.length)
        var at = 0
        while (at < text.length) {
            val point = text.codePointAt(at)
            when (point) {
                in 0x0660..0x0669 -> out.append('0' + (point - 0x0660))
                in 0x06F0..0x06F9 -> out.append('0' + (point - 0x06F0))
                else -> out.appendCodePoint(point)
            }
            at += Character.charCount(point)
        }
        return out.toString()
    }

    private val spelled: List<Pair<Pattern, String>> = listOf(
        "zero" to "0", "one" to "1", "two" to "2", "three" to "3", "four" to "4",
        "five" to "5", "six" to "6", "seven" to "7", "eight" to "8", "nine" to "9",
    ).map { (word, digit) -> pattern("(?<![a-z])$word(?![a-z])") to digit }

    private val spelledArabic: List<Pair<List<String>, String>> = listOf(
        listOf("صفر") to "0", listOf("واحد", "وحدة") to "1", listOf("اثنين", "اثنان", "إثنين", "ثنين", "اتنين") to "2",
        listOf("ثلاثة", "ثلاث", "تلاتة", "تلات") to "3", listOf("اربعة", "أربعة", "اربع", "أربع") to "4", listOf("خمسة", "خمس") to "5",
        listOf("ستة", "ست") to "6", listOf("سبعة", "سبع") to "7", listOf("ثمانية", "ثمان", "تمانية") to "8", listOf("تسعة", "تسع") to "9",
    )

    private val spelledArabicPatterns: List<Pair<Pattern, String>> = spelledArabic.flatMap { (words, digit) ->
        words.map { word -> pattern("""(^|[^\p{L}])و?""" + word + """(?=[^\p{L}]|${'$'})""") to digit }
    }

    private fun spellOut(text: String): String {
        var out = text
        for ((shape, digit) in spelled) out = replace(shape, out, digit)
        for ((shape, digit) in spelledArabicPatterns) out = replaceGroups(shape, out) { it[1] + digit }
        return out
    }

    private val invisible = pattern("""[\p{Cf}\x{034F}\x{115F}\x{1160}\x{3164}\x{FFA0}\x{FE00}-\x{FE0F}\x{20E3}]""")
    private val lookalike = pattern("""(?<=[0-9][\s\-.]{0,2})[oil|](?=[\s\-.]{0,2}[0-9])""")

    // Phones

    private const val SEPARATOR = """[\s\-.()\[\]/_*,|:+~]"""
    private val digitRun = pattern("""(?:\+|00)?[0-9](?:""" + SEPARATOR + """{0,3}[0-9]){6,}""")
    private val orderReference = pattern("""\bnl-[0-9]{8}-[a-z]{5}\b""")
    private val currency = pattern("""(kwd|kd|د\.?\s?ك|دينار|dinar|fils|فلس)""")
    private val ymd = pattern("""^([0-9]{4})[-/.]([0-9]{1,2})[-/.]([0-9]{1,2})${'$'}""")
    private val dmy = pattern("""^([0-9]{1,2})[-/.]([0-9]{1,2})[-/.]([0-9]{4})${'$'}""")
    private val priceShape = pattern("""^[0-9]{1,3}(?:,[0-9]{3})*(?:\.[0-9]{1,3})?${'$'}|^[0-9]+\.[0-9]{3}${'$'}""")

    private fun isDate(run: String): Boolean {
        val parts = groups(ymd, run)?.let { listOf(it[1], it[2], it[3]) }
            ?: groups(dmy, run)?.let { listOf(it[3], it[2], it[1]) }
            ?: return false
        val numbers = parts.mapNotNull { it.toIntOrNull() }
        if (numbers.size != 3) return false
        return numbers[0] in 1900..2100 && numbers[1] in 1..12 && numbers[2] in 1..31
    }

    private fun isPrice(run: String, around: String): Boolean =
        matches(priceShape, run.trim()) && matches(currency, around)

    private fun hasPhone(view: String): Boolean {
        val text = replace(orderReference, view, " ")
        val matcher = digitRun.matcher(text)
        while (matcher.find()) {
            val run = matcher.group()
            val digits = run.count { it in '0'..'9' }
            val international = run.startsWith("+") || run.startsWith("00")
            if (digits < 8 && !(international && digits >= 7)) continue
            if (isDate(run.trim())) continue
            val around = text.substring(maxOf(0, matcher.start() - 12), minOf(text.length, matcher.end() + 12))
            if (isPrice(run, around)) continue
            return true
        }
        return false
    }

    // Addresses, links and handles

    private const val TLDS = "com|net|org|io|me|co|kw|ly|gl|app|link|info|biz|store|shop|xyz|online|site"

    private val addressSteps: List<Pair<Pattern, String>> = listOf(
        pattern("""\s*[(\[{<]\s*(?:at|@)\s*[)\]}>]\s*""") to "@",
        pattern("""\s*[(\[{<]\s*(?:dot|\.)\s*[)\]}>]\s*""") to ".",
        pattern("""\s+at\s+(?=[a-z0-9-]+\s*(?:\.|dot\b|[(\[{<]))""") to "@",
        pattern("""\s+dot\s+(?=[a-z]{2,})""") to ".",
        pattern("""\s+(?:آت|أت)\s+""") to "@",
        pattern("""\s+(?:نقطة|دوت)\s+""") to ".",
        pattern("""\s*@\s*""") to "@",
        pattern("""(?<=[a-z0-9])\s*\.\s*(?=(?:""" + TLDS + """)\b)""") to ".",
    )

    private val spelledLetters = pattern("""(?<=(?:^|\s)\S) (?=\S(?:\s|${'$'}))""")

    private fun addressView(view: String): String =
        addressSteps.fold(replace(spelledLetters, view, "")) { text, (shape, with) -> replace(shape, text, with) }

    private val email = pattern("""[a-z0-9._%+-]+@[a-z0-9-]+(?:\.[a-z0-9-]+)*\.[a-z]{2,}""")
    private val mailProvider = pattern("""(^|[^a-z])(gmail|hotmail|yahoo|outlook|icloud|protonmail)([^a-z]|${'$'})""")
    private val link = pattern("""(?:https?://|www\.)\S+|(?:^|[^a-z0-9@._-])[a-z0-9-]+(?:\.[a-z0-9-]+)*\.(?:""" + TLDS + """)(?![a-z0-9])""")
    private val atHandle = pattern("""(?:^|[^a-z0-9._%+-])@[a-z0-9_.]{3,}""")
    private val platformsLatin = pattern("""(^|[^a-z])(whats\s?app|watsapp|wtsp|insta|instagram|snapchat|telegram|tiktok|tik\s?tok|facebook|messenger|twitter|threads|signal|viber|imo)([^a-z]|${'$'})""")
    private val igHandle = pattern("""(^|[^a-z])ig\s*(?::|\s+(?=[a-z0-9._]*[._0-9])[a-z0-9._]{3,})""")
    private val platformsArabic = pattern("""(واتس|وتساب|انستا|إنستا|انستقرام|انستغرام|سناب|تيليجرام|تلغرام|تليجرام|تيك\s?توك|فيسبوك|فيس\s?بوك|ماسنجر|تويتر|سيجنال)""")

    // Regular expressions

    private fun pattern(source: String): Pattern = Pattern.compile(source, Pattern.UNICODE_CHARACTER_CLASS)

    private fun matches(expression: Pattern, text: String): Boolean = expression.matcher(text).find()

    private fun groups(expression: Pattern, text: String): List<String>? {
        val matcher = expression.matcher(text)
        if (!matcher.find()) return null
        return (0..matcher.groupCount()).map { matcher.group(it) ?: "" }
    }

    private fun replace(expression: Pattern, text: String, with: String): String = replaceGroups(expression, text) { with }

    /**
     * Every match replaced by what its groups make, without the template
     * syntax — `$1` before a digit would read as a group that is not there.
     */
    private fun replaceGroups(expression: Pattern, text: String, make: (List<String>) -> String): String {
        val matcher: Matcher = expression.matcher(text)
        val out = StringBuilder()
        var at = 0
        while (matcher.find()) {
            out.append(text, at, matcher.start())
            out.append(make((0..matcher.groupCount()).map { matcher.group(it) ?: "" }))
            at = matcher.end()
        }
        out.append(text, at, text.length)
        return out.toString()
    }
}
