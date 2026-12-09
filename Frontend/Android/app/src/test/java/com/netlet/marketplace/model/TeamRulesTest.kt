package com.netlet.marketplace.model

import org.junit.Assert.assertEquals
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
}
