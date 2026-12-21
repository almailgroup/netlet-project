package com.netlet.marketplace.model

import com.netlet.marketplace.net.TeamApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** NetLet's team's rules, `Shared/inventory/team.test.ts`'s own cases. */
class TeamRulesTest {
    private val areas = listOf("catalogue", "orders", "delivery", "customers", "money", "marketing", "stores", "team", "settings")

    private fun problems(name: String, nameAr: String, chosen: List<String>, ready: Boolean = false) =
        TeamRules.problems(name, nameAr, chosen, ready, areas, nameMax = 40)

    @Test fun aRoleNeedsANameUnlessItIsReadyMadeAndOneAreaAlways() {
        assertEquals(mapOf("name" to "team.nameNeeded"), problems(" ", "", listOf("money")))
        assertEquals(emptyMap<String, String>(), problems("", "", listOf("money"), ready = true))
        assertEquals(mapOf("name" to "team.nameTooLong"), problems("x".repeat(41), "", listOf("money")))
        assertEquals(mapOf("areas" to "team.areasNeeded"), problems("Buyers", "", emptyList()))
        assertEquals(mapOf("areas" to "team.areasNeeded"), problems("Buyers", "", listOf("nope")))
        assertEquals(mapOf("nameAr" to "team.nameArTooLong"), problems("Buyers", "س".repeat(41), listOf("money")))
    }

    @Test fun aNameIsSquashedAndEmptyIsNothing() {
        assertEquals("Head of buying", TeamRules.stored("  Head   of  buying "))
        assertEquals(null, TeamRules.stored(" "))
    }

    @Test fun areasAreKeptKnownOnceAndInTheMenusOrder() {
        assertEquals(listOf("catalogue", "team"), TeamRules.cleanAreas(listOf("team", "nope", "catalogue", "team"), areas))
    }

    private val sara = TeamMember(userId = 7, name = "Sara Ali", email = "sara@netlet.net", mayEdit = true)

    /** A member's details send only what changed, and only a new email or password asks for the confirm. */
    @Test fun aMembersChangeIsOnlyWhatWasTyped() {
        val same = MemberChange.of(sara, " Sara Ali ", "SARA@netlet.net", "")
        assertFalse(same.any)
        assertFalse(same.asksConfirm)
        val renamed = MemberChange.of(sara, "Sara", "sara@netlet.net", "")
        assertTrue(renamed.nameChanged && renamed.any && !renamed.asksConfirm)
        assertEquals("""{"userId":7,"name":"Sara"}""", TeamApi.editing(7, renamed, "").toString())
        val cleared = MemberChange.of(sara, "  ", " Sara.New@NetLet.net ", "")
        assertEquals(null, cleared.name)
        assertEquals("sara.new@netlet.net", cleared.email)
        assertEquals("""{"userId":7,"name":null,"email":"sara.new@netlet.net","confirm":"secret"}""", TeamApi.editing(7, cleared, "secret").toString())
        // An emptied email box is no change, never an address taken away.
        assertEquals(null, MemberChange.of(sara, "Sara Ali", "", "").email)
        val password = MemberChange.of(sara, "Sara Ali", "sara@netlet.net", "Another-pass-2027")
        assertEquals("""{"userId":7,"password":"Another-pass-2027","confirm":"x"}""", TeamApi.editing(7, password, "x").toString())
    }

    /** `Staff.tsx`'s own problems, in the form's order: name, email, password, confirm. */
    @Test fun aMembersDetailsSayWhatIsWrongUnderEachBox() {
        fun problems(name: String, email: String, password: String, confirm: String) =
            TeamRules.detailsProblems(MemberChange.of(sara, name, email, password), email, confirm, nameMax = 120,
                emailShaped = { it.contains('@') && it.substringAfter('@').contains('.') }, passwordAcceptable = { it.length >= 8 })
        assertEquals(emptyMap<String, String>(), problems("Sara", "sara@netlet.net", "", ""))
        assertEquals(mapOf("name" to "team.memberNameTooLong"), problems("x".repeat(121), "sara@netlet.net", "", ""))
        assertEquals(listOf("email", "confirm"), problems("Sara Ali", "sara@", "", "").keys.toList())
        assertEquals(mapOf("password" to "team.passwordNeeded", "confirm" to "team.confirmNeeded"), problems("Sara Ali", "sara@netlet.net", "short", " "))
        assertEquals(emptyMap<String, String>(), problems("Sara Ali", "sara@netlet.net", "long-enough", "mine"))
    }
}
