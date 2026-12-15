package com.netlet.marketplace.model

import com.netlet.marketplace.core.ContactFilter
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive

/**
 * The portal's co-pilot (`Shared/ai/copilot.ts` is the rule; the iPhone's
 * `CopilotBrief`, `CopilotInsight`, `CopilotAction` and `CopilotAnswer`).
 * The brief needs no model; a question goes to NetLet AI over the facts the
 * server builds for this person, and an answer may carry up to two
 * proposals, which the page does only on Confirm.
 */
@Serializable
data class CopilotBrief(val insights: List<CopilotInsight> = emptyList(), val ask: Boolean = false, val inquiries: Int = 0)

/** One line of the brief: a message key with its parameters, a tone, perhaps a count, and the one act that answers it. */
@Serializable
data class CopilotInsight(
    val tone: String,
    val key: String,
    /** A word or a number on the wire, said as it is (an amount as money). */
    val params: Map<String, JsonPrimitive> = emptyMap(),
    /** Parameters that are themselves words, said in the page's language. */
    val words: Map<String, String>? = null,
    val count: Int? = null,
    val action: CopilotAction? = null,
)

/** An act the co-pilot proposes: open a page, or set a variant's reorder point. */
@Serializable
data class CopilotAction(
    val kind: String,
    val page: String? = null,
    val variantId: Int? = null,
    val level: Int? = null,
    val product: String? = null,
)

/** One answer from the model, or why there is none. */
@Serializable
data class CopilotAnswer(
    val kind: String,
    val text: String? = null,
    val actions: List<CopilotAction>? = null,
    val reason: String? = null,
)

/** What a question sends: the turns so far and the page's language. */
@Serializable
data class CopilotQuestion(val turns: List<Turn>, val locale: String) {
    /** "admin" for the person asking, "copilot" for an earlier answer. */
    @Serializable
    data class Turn(val role: String, val text: String)
}

object CopilotRules {
    /** A question's ceiling (`MAX_COPILOT_QUESTION`). */
    const val MAX_QUESTION = 1000

    /** At most this many turns are sent (`COPILOT_TURNS`, a question and an answer each). */
    const val MAX_TURNS = 16

    /**
     * What is wrong with a question before it is sent (`copilotProblem`):
     * nothing typed, too long, or carrying contact details, which the model
     * has no business seeing.
     */
    fun problem(text: String): String? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return "copilot.empty"
        if (trimmed.length > MAX_QUESTION) return "copilot.tooLong"
        if (ContactFilter.findings(trimmed).isNotEmpty()) return "copilot.contact"
        return null
    }

    /** The questions offered before anything is asked, the summary of inquiries only while some wait. */
    fun suggestions(brief: CopilotBrief?): List<String> =
        listOf("copilot.suggest.waiting", "copilot.suggest.restock", "copilot.suggest.week", "copilot.suggest.forecast") +
            if ((brief?.inquiries ?: 0) > 0) listOf("copilot.suggest.inquiries") else emptyList()

    /** The message key a refusal is said by: the answer's own when there is one, else the general one. */
    fun failureKey(answer: CopilotAnswer): String? = when (answer.kind) {
        "answer" -> null
        "tooMany" -> "copilot.tooMany"
        "refused" -> answer.reason ?: "copilot.unavailable"
        else -> "copilot.unavailable"
    }
}
