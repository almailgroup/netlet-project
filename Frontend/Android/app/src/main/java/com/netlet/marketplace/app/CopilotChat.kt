package com.netlet.marketplace.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.netlet.marketplace.model.CopilotAction
import com.netlet.marketplace.model.CopilotQuestion
import com.netlet.marketplace.model.CopilotRules
import com.netlet.marketplace.net.PortalApi
import com.netlet.marketplace.net.TrpcClient
import kotlinx.coroutines.CancellationException

/**
 * The co-pilot's conversation, the iPhone's `CopilotSheet` state: the turns
 * so far, whether a question is being answered, and what is wrong with the
 * one typed. It lives as long as the sheet. A turn that failed is shown and
 * never sent again; at most [CopilotRules.MAX_TURNS] go with a question.
 */
class CopilotChat(private val client: TrpcClient) {
    data class Turn(val role: String, val text: String, val actions: List<CopilotAction> = emptyList(), val failedKey: String? = null)

    val turns = mutableStateListOf<Turn>()
    var asking by mutableStateOf(false)
        private set
    var problem by mutableStateOf<String?>(null)

    /** Sends a question, unless one is already being answered or the question would be refused. Answers whether it was sent. */
    suspend fun send(text: String, locale: String): Boolean {
        if (asking) return false
        CopilotRules.problem(text)?.let {
            problem = it
            return false
        }
        problem = null
        turns += Turn("admin", text.trim())
        asking = true
        val sent = turns.filter { it.failedKey == null }.takeLast(CopilotRules.MAX_TURNS).map { CopilotQuestion.Turn(it.role, it.text) }
        val reply = try {
            val answer = client.call(PortalApi.copilotAsk, CopilotQuestion(sent, locale))
            when (val failed = CopilotRules.failureKey(answer)) {
                null -> Turn("copilot", answer.text.orEmpty(), answer.actions.orEmpty().take(2))
                else -> Turn("copilot", "", failedKey = failed)
            }
        } catch (cancelled: CancellationException) {
            asking = false
            throw cancelled
        } catch (failure: Throwable) {
            Turn("copilot", "", failedKey = "copilot.unavailable")
        }
        turns += reply
        asking = false
        return true
    }

    /** A new conversation: the turns and the problem go. */
    fun clear() {
        turns.clear()
        problem = null
    }
}
