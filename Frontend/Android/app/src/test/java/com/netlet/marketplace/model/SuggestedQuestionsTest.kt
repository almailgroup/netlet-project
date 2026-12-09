package com.netlet.marketplace.model

import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.core.Reference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A product's own assistant's questions, on `assistant.test.ts`'s cases, with the department questions as `rules.json` carries them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SuggestedQuestionsTest {
    private val rules = Reference.read(ApplicationProvider.getApplicationContext<android.content.Context>().assets).rules.ai

    @Test fun aDepartmentsTwoQuestionsFollowWhatItIs() {
        assertEquals(
            listOf("assistant.openerWhat", "assistant.askSize", "assistant.askClean", "assistant.openerSpecs"),
            ChatText.suggestedQuestions("Home & Kitchen", hasSpecs = true, rules = rules),
        )
    }

    @Test fun asksWhoItIsForWhenThereAreNoRowsToExplain() {
        assertEquals(
            listOf("assistant.openerWhat", "assistant.askUse", "assistant.askSkin", "assistant.openerWho"),
            ChatText.suggestedQuestions("Beauty", hasSpecs = false, rules = rules),
        )
    }

    @Test fun fallsBackToTheGeneralQuestionsOutsideADepartment() {
        assertEquals(listOf("assistant.openerWhat", "assistant.openerSpecs", "assistant.openerWho"), ChatText.suggestedQuestions("Gadgets", hasSpecs = true, rules = rules))
        assertEquals(listOf("assistant.openerWhat", "assistant.openerWho"), ChatText.suggestedQuestions(null, hasSpecs = false, rules = rules))
    }

    @Test fun neverOffersMoreThanFitOnAPhonesTwoLines() {
        for (category in listOf("Electronics", "Home & Kitchen", "Beauty", "Style", "Grocery", null)) {
            assertTrue(ChatText.suggestedQuestions(category, hasSpecs = true, rules = rules).size <= rules.maxSuggestions)
        }
    }
}
