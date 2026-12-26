package com.netlet.marketplace.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.netlet.marketplace.core.AiRules
import com.netlet.marketplace.core.ContactFilter
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.model.ChatText
import com.netlet.marketplace.net.AIGateway
import com.netlet.marketplace.net.ChatEvent
import com.netlet.marketplace.net.ChatRequestBody
import com.netlet.marketplace.net.ChatTurn
import com.netlet.marketplace.net.GatewayRefusal
import com.netlet.marketplace.net.ProductBrief
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A conversation with the shop — the web's `useAIChat`, the iPhone's
 * `ChatModel`: the turns so far (at most `maxChatTurns` sent), the answer
 * streamed into its place, Stop where it is, Try again in its place, and a
 * question carrying contact details named back and never sent.
 */
class ChatModel(
    private val gateway: AIGateway,
    private val scope: CoroutineScope,
    private val rules: () -> AiRules,
    private val language: () -> Language,
    /** The help page's box: one question, one answer, nothing said before sent or kept. */
    val single: Boolean = false,
    /** Whether answers are shown as they land rather than typed out (`AppModel.showsAnswersAtOnce`). */
    private val atOnce: () -> Boolean = { false },
) {
    data class Message(val id: Int, val fromShopper: Boolean, val text: String, val state: String = "done")

    var messages by mutableStateOf(listOf<Message>())
        private set
    var busy by mutableStateOf(false)
        private set
    /** The gateway's code for what went wrong, or a draft's problem ("too_large", "contact_details"). */
    var error by mutableStateOf<String?>(null)
        private set
    /** The product a question is about, when the chat was opened from one. */
    var product by mutableStateOf<ProductBrief?>(null)
    /** Called when an answer arrives whole, for the button's dot while the sheet is shut. */
    var onAnswered: (() -> Unit)? = null

    private var nextId = 1
    private var running: Job? = null
    /** Types the answer on its way onto the page a letter at a time. */
    private var typist: Typist? = null

    val failed: Message? get() = messages.lastOrNull()?.takeIf { !it.fromShopper && it.state == "failed" }

    /** What the row above the box offers (`nextQuestions`). */
    fun offer(starters: List<String>): Pair<List<String>, Boolean> =
        ChatText.nextQuestions(messages.map { ChatText.Turn(it.fromShopper, it.text, it.state) }, starters)

    /** Why a draft is not sent (`chatDraftProblem`), or null. */
    fun draftProblem(text: String): String? {
        val trimmed = text.trim()
        return when {
            trimmed.isEmpty() -> "empty"
            trimmed.length > rules().maxChatText -> "too_large"
            ContactFilter.findings(trimmed).isNotEmpty() -> "contact_details"
            else -> null
        }
    }

    fun send(text: String): Boolean = ask(text, messages)

    fun retry() {
        if (busy) return
        val at = messages.indexOfLast { it.fromShopper }
        if (at < 0) return
        ask(messages[at].text, messages.subList(0, at))
    }

    /**
     * Asks [text] in place of the shopper's question [id] — an edited question
     * — so it and everything after it give way to the new one.
     */
    fun resend(id: Int, text: String): Boolean {
        val at = messages.indexOfFirst { it.id == id && it.fromShopper }
        return if (at < 0) send(text) else ask(text, messages.subList(0, at))
    }

    /**
     * Stops the answer where it is. One that has all arrived and is only still
     * being typed out is put down whole: there is nothing left to stop.
     */
    fun stop() {
        val typing = typist
        if (typing != null && typing.arrived) typing.flush() else running?.cancel()
    }

    fun reset() {
        running?.cancel()
        messages = emptyList()
        error = null
        // Whatever was still being typed has nowhere to go, and is let go of.
        typist?.flush()
    }

    fun dismissError() { error = null }

    private fun ask(text: String, base: List<Message>): Boolean {
        draftProblem(text)?.let { problem ->
            if (problem != "empty") error = problem
            return false
        }
        if (busy) return false
        error = null
        val question = Message(nextId, true, text.trim())
        val answer = Message(nextId + 1, false, "", "streaming")
        nextId += 2
        val limits = rules()
        var history = ((if (single) emptyList() else base.filter { it.text.isNotEmpty() && it.state != "failed" }) + question).takeLast(limits.maxChatTurns)
        while (history.isNotEmpty() && !history.first().fromShopper) history = history.drop(1)
        val body = ChatRequestBody(
            locale = language().code,
            messages = history.map { ChatTurn(if (it.fromShopper) "user" else "assistant", it.text.take(limits.maxChatText)) },
            product = product,
        )
        messages = (if (single) emptyList() else base) + question + answer
        busy = true
        val typing = Typist(scope, atOnce()) { shown -> update(answer.id) { it.copy(text = shown) } }
        typist = typing
        running = scope.launch {
            var finish = "done"
            try {
                gateway.chat(body) { event ->
                    withContext(Dispatchers.Main.immediate) {
                        when (event) {
                            is ChatEvent.Delta -> typing.write(event.text)
                            is ChatEvent.Done -> finish = if (event.finish == "blocked") "blocked" else "done"
                            is ChatEvent.Failed -> { finish = "failed"; error = event.code }
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                finish = "stopped"
            } catch (refusal: GatewayRefusal) {
                finish = "failed"
                error = refusal.code
            } catch (failure: Throwable) {
                finish = "failed"
                error = "model_unavailable"
            }
            // An answer that came whole is typed to its end; one that broke off,
            // or was stopped, shows what had arrived.
            if (finish == "done" || finish == "blocked") withContext(NonCancellable) { typing.finish() } else typing.flush()
            update(answer.id) { if (it.state == "streaming") it.copy(state = finish) else it }
            if (typist === typing) typist = null
            busy = false
            running = null
            if (finish == "done") onAnswered?.invoke()
        }
        return true
    }

    private fun update(id: Int, change: (Message) -> Message) {
        messages = messages.map { if (it.id == id) change(it) else it }
    }
}
