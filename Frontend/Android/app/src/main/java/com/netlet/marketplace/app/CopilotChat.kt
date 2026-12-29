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
import kotlinx.coroutines.coroutineScope

/**
 * The co-pilot's conversation, the iPhone's `CopilotSheet` state: the turns
 * so far, whether a question is being answered, and what is wrong with the
 * one typed. It lives as long as the sheet. A turn that failed is shown and
 * never sent again; at most [CopilotRules.MAX_TURNS] go with a question.
 */
class CopilotChat(
    private val client: TrpcClient,
    /** Whether an answer is drawn whole rather than typed out a letter at a time. */
    private val atOnce: () -> Boolean = { true },
) {
    data class Turn(
        val role: String, val text: String, val actions: List<CopilotAction> = emptyList(), val failedKey: String? = null,
        /** Still being typed onto the page: its proposals and its note follow the last letter. */
        val writing: Boolean = false,
    )

    val turns = mutableStateListOf<Turn>()
    /** Which conversation this is: a new one leaves behind an answer still on its way, or still being typed. */
    private var round = 0
    var asking by mutableStateOf(false)
        private set
    var problem by mutableStateOf<String?>(null)
    /** A question is being answered, or its answer is still being written. */
    val busy: Boolean get() = asking || turns.lastOrNull()?.writing == true

    /** Sends a question, unless one is already being answered or the question would be refused. Answers whether it was sent. */
    suspend fun send(text: String, locale: String): Boolean {
        if (busy) return false
        CopilotRules.problem(text)?.let {
            problem = it
            return false
        }
        problem = null
        turns += Turn("admin", text.trim())
        asking = true
        val mine = round
        val sent = turns.filter { it.failedKey == null }.takeLast(CopilotRules.MAX_TURNS).map { CopilotQuestion.Turn(it.role, it.text) }
        val reply = try {
            val answer = client.call(PortalApi.copilotAsk, CopilotQuestion(sent, locale))
            when (val failed = CopilotRules.failureKey(answer)) {
                null -> Turn("copilot", answer.text.orEmpty(), answer.actions.orEmpty().take(2))
                else -> Turn("copilot", "", failedKey = failed)
            }
        } catch (cancelled: CancellationException) {
            if (round == mine) asking = false
            throw cancelled
        } catch (failure: Throwable) {
            Turn("copilot", "", failedKey = "copilot.unavailable")
        }
        // A new conversation was started meanwhile: this answer is to a question no longer there.
        if (round != mine) return true
        asking = false
        type(reply)
        return true
    }

    /** Puts the answer down a letter at a time (`Typist`), then whole with its proposals. */
    private suspend fun type(reply: Turn) {
        if (reply.text.isEmpty() || atOnce()) {
            turns += reply
            return
        }
        turns += reply.copy(text = "", writing = true)
        val mine = round
        // Emptied under it by a new conversation: nothing left to write on.
        fun onPage() = round == mine && turns.lastOrNull()?.writing == true
        try {
            coroutineScope {
                val typist = Typist(this, instant = false) { shown ->
                    if (onPage()) turns[turns.lastIndex] = reply.copy(text = shown, writing = true)
                }
                typist.write(reply.text)
                typist.finish()
            }
        } finally {
            if (onPage()) turns[turns.lastIndex] = reply
        }
    }

    /** A new conversation: the turns, the problem and the wait for an answer go. */
    fun clear() {
        round += 1
        asking = false
        turns.clear()
        problem = null
    }
}
