package com.netlet.marketplace.core

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The password floor on `passwordStrength.test.ts`'s own cases, with the shared list as `rules.json` carries it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PasswordRulesTest {
    private val rules = Reference.read(ApplicationProvider.getApplicationContext<android.content.Context>().assets).rules
    private val passwords = PasswordRules(rules.minPasswordLength, rules.commonPasswords)
    private fun check(password: String) = passwords.check(password)

    @Test fun theSharedRuleIsTheOneRead() {
        assertEquals(8, passwords.minLength)
        assertTrue(rules.commonPasswords.contains("password"))
    }

    @Test fun treatsAnEmptyBoxAsUnansweredNotWeak() {
        val verdict = check("")
        assertEquals(0, verdict.score)
        assertFalse(verdict.acceptable)
        assertEquals(listOf(PasswordRules.Rule.LENGTH, PasswordRules.Rule.CASE, PasswordRules.Rule.NUMBER, PasswordRules.Rule.SYMBOL), verdict.unmet)
    }

    @Test fun blocksAnythingUnderTheFloorHoweverVaried() {
        val verdict = check("Aa1!Aa1")
        assertTrue(PasswordRules.Rule.LENGTH in verdict.unmet)
        assertFalse(verdict.acceptable)
        assertFalse(PasswordRules.Rule.LENGTH in check("Aa1!Aa1!").unmet)
    }

    @Test fun rewardsLengthOverPunctuationSoup() {
        val passphrase = check("correct horse battery staple")
        assertTrue(passphrase.score >= check("Xk9#mQ2\$vZ").score)
        assertTrue(passphrase.acceptable)
    }

    /** The case the old sign-up let through: its list matched the whole password, not its letters. */
    @Test fun collapsesACommonPasswordWhateverElseItHas() {
        val verdict = check("Password123!")
        assertTrue(PasswordRules.Rule.NOT_COMMON in verdict.unmet)
        assertTrue(verdict.score <= 1)
        assertFalse(verdict.acceptable)
    }

    @Test fun matchesTheCoreNotASubstring() {
        assertTrue(check("correct horse password staple").acceptable)
        assertTrue(check("my-kuwait-harbour-walk").acceptable)
        assertTrue(PasswordRules.Rule.NOT_COMMON in check("passw0rd").unmet)
        assertTrue(PasswordRules.Rule.NOT_COMMON in check("qwerty_1").unmet)
    }

    @Test fun catchesASingleRepeatedCharacterAndADigitRun() {
        assertTrue(PasswordRules.Rule.NOT_COMMON in check("aaaaaaaaaaaa").unmet)
        assertTrue(PasswordRules.Rule.NOT_COMMON in check("1234567890123").unmet)
    }

    @Test fun namesWhatIsMissingRatherThanOnlyScoring() {
        val verdict = check("lowercaseonly")
        assertTrue(verdict.unmet.containsAll(listOf(PasswordRules.Rule.CASE, PasswordRules.Rule.NUMBER, PasswordRules.Rule.SYMBOL)))
        assertFalse(PasswordRules.Rule.LENGTH in verdict.unmet)
        assertTrue(verdict.acceptable)
    }

    @Test fun climbsThroughTheBandsAsAPasswordImproves() {
        val bands = listOf("sho1!Ab", "reasonablepass", "ReasonablePass1", "ReasonablePassphrase1!").map { check(it).band }
        assertEquals(PasswordRules.Band.WEAK, bands.first())
        assertEquals(PasswordRules.Band.STRONG, bands.last())
        for (index in 1 until bands.size) assertTrue(bands[index].ordinal >= bands[index - 1].ordinal)
    }

    @Test fun neverScoresOutsideTheBarItDraws() {
        for (candidate in listOf("", "a", "aB1!", "x".repeat(200), "ReasonablePassphrase1!".repeat(5))) {
            assertTrue(check(candidate).score in 0..4)
        }
    }

    @Test fun asksForItAgainThenForTheSameOne() {
        assertEquals("auth.passwordAgainRequired", passwords.againProblem("correct horse", ""))
        assertEquals("auth.passwordsDiffer", passwords.againProblem("correct horse", "correct horse "))
        assertEquals("auth.passwordsDiffer", passwords.againProblem("correct horse", "Correct horse"))
        assertNull(passwords.againProblem("correct horse", "correct horse"))
    }
}
