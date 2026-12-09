package com.netlet.marketplace.net

import com.netlet.marketplace.model.ChangeQuote
import com.netlet.marketplace.model.HelpIssues
import com.netlet.marketplace.model.LookedUpOrder
import com.netlet.marketplace.model.OpenedSupport
import com.netlet.marketplace.model.SelfHelpAnswer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/**
 * The help centre's calls: the answer to an issue from the shopper's own
 * order (`support.selfHelp`), finding an order by its number and email
 * (`help.lookupOrder`, open signed out), cancelling an item at the figure the
 * quote showed (`orders.changeQuote`, `orders.change`), and a conversation
 * handed to a person with everything the page did (`support.open`).
 */
object SelfHelpApi {
    @Serializable data class Ask(val issue: String, val reference: String? = null, val lineId: Int? = null, val locale: String)
    @Serializable data class Lookup(val reference: String, val email: String)
    @Serializable data class LineChange(val lineId: Int, val quantity: Int)
    @Serializable data class Quote(val reference: String, val changes: List<LineChange>)
    @Serializable data class Apply(val reference: String, val changes: List<LineChange>, val expectOwed: String)

    val selfHelp = Procedure.query("support.selfHelp", Ask.serializer(), SelfHelpAnswer.serializer())
    val lookupOrder = Procedure.mutation("help.lookupOrder", Lookup.serializer(), LookedUpOrder.serializer().nullable)
    val changeQuote = Procedure.query("orders.changeQuote", Quote.serializer(), ChangeQuote.serializer())
    val change = Procedure.mutation("orders.change", Apply.serializer(), JsonElement.serializer())
    val open = Procedure.mutation("support.open", JsonObject.serializer(), OpenedSupport.serializer())

    /** The most done acts a handover carries (`MAX_HANDOVER_DONE`). */
    const val MAX_DONE = 10

    /**
     * A conversation handed to a person, built by hand: the handover's
     * `issue` and `lineId` are nullable, not optional, and the client's JSON
     * leaves a null out — so they are always written, a null included.
     */
    fun openInput(topic: String, orderReference: String?, body: String, issue: String?, lineId: Int?, done: List<HelpIssues.Done>): JsonObject = buildJsonObject {
        put("topic", JsonPrimitive(topic))
        orderReference?.let { put("orderReference", JsonPrimitive(it)) }
        put("body", JsonPrimitive(body))
        put(
            "handover",
            buildJsonObject {
                put("issue", issue?.let(::JsonPrimitive) ?: JsonNull)
                put("lineId", lineId?.let(::JsonPrimitive) ?: JsonNull)
                put(
                    "done",
                    JsonArray(
                        done.takeLast(MAX_DONE).map { item ->
                            buildJsonObject {
                                put("act", JsonPrimitive(item.act))
                                put("lineId", item.lineId?.let(::JsonPrimitive) ?: JsonNull)
                            }
                        },
                    ),
                )
            },
        )
    }
}
