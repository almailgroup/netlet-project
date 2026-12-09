package com.netlet.marketplace.core

/**
 * The password floor, `Shared/auth/passwordStrength.ts` in Kotlin and the
 * iPhone's `Validation.checkPassword`, tested on the TypeScript's own cases:
 * the server refuses what this refuses (`newPassword` refines on
 * `checkPassword().acceptable`), so the form says it first. Only length and a
 * common shape block; a case, a number and a symbol are advice that raise the
 * score, because refusing a long passphrase for want of a symbol makes
 * passwords worse. A common shape is matched on its letters alone
 * ("Password123!" is "password"), a single repeated character, or a run of digits.
 */
class PasswordRules(val minLength: Int, common: List<String>) {
    private val common = common.map { it.lowercase() }.toSet()

    enum class Rule { LENGTH, CASE, NUMBER, SYMBOL, NOT_COMMON }
    enum class Band { WEAK, FAIR, GOOD, STRONG }
    data class Verdict(val score: Int, val band: Band, val unmet: List<Rule>, val acceptable: Boolean)

    private fun isCommon(password: String): Boolean {
        if (Regex("^(.)\\1+$").matches(password)) return true
        if (Regex("^(0123456789|1234567890|9876543210|1234567|7654321)\\d*$").matches(password)) return true
        val lower = password.lowercase()
        val core = lower.replace(Regex("[^a-z]"), "")
        return common.any { core == it || lower == it }
    }

    fun check(password: String): Verdict {
        val unmet = mutableListOf<Rule>()
        if (password.length < minLength) unmet += Rule.LENGTH
        if (!(Regex("[a-z]").containsMatchIn(password) && Regex("[A-Z]").containsMatchIn(password))) unmet += Rule.CASE
        if (!Regex("\\d").containsMatchIn(password)) unmet += Rule.NUMBER
        if (!Regex("[^A-Za-z0-9]").containsMatchIn(password)) unmet += Rule.SYMBOL
        if (password.isNotEmpty() && isCommon(password)) unmet += Rule.NOT_COMMON
        // An empty box is not a weak password; it is an unanswered question.
        if (password.isEmpty()) return Verdict(0, Band.WEAK, unmet, acceptable = false)
        var score = 0.0
        if (password.length >= minLength) score += 1
        if (password.length >= 14) score += 1
        if (password.length >= 20) score += 1
        if (Rule.CASE !in unmet) score += 1
        if (Rule.NUMBER !in unmet) score += 0.5
        if (Rule.SYMBOL !in unmet) score += 0.5
        if (Rule.NOT_COMMON in unmet) score = minOf(score, 1.0)
        if (Rule.LENGTH in unmet) score = minOf(score, 1.0)
        // JavaScript's Math.round: a half goes up.
        val rounded = kotlin.math.floor(score + 0.5).toInt().coerceIn(0, 4)
        val band = when { rounded <= 1 -> Band.WEAK; rounded == 2 -> Band.FAIR; rounded == 3 -> Band.GOOD; else -> Band.STRONG }
        return Verdict(rounded, band, unmet, acceptable = Rule.LENGTH !in unmet && Rule.NOT_COMMON !in unmet)
    }

    /** The new password typed again, asked wherever a password is changed (`passwordAgainProblem`). */
    fun againProblem(password: String, again: String): String? = when {
        again.isEmpty() -> "auth.passwordAgainRequired"
        again == password -> null
        else -> "auth.passwordsDiffer"
    }
}
