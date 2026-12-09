package com.netlet.marketplace.net

import com.netlet.marketplace.model.DraftAnswer
import com.netlet.marketplace.model.StaffInboxPage
import com.netlet.marketplace.model.StaffSupportThread
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement

/** NetLet's help desk (`support.inbox` and the staff's side of a conversation). */
object HelpDeskApi {
    /** `query` is the shopper's email or name, the order's number, or anything said. */
    @Serializable data class InboxQuery(val status: String? = null, val page: Int? = null, val query: String? = null)
    @Serializable data class RowId(val id: Int)
    @Serializable data class Reply(val id: Int, val body: String)

    /** Conversations waiting on NetLet: the front page's tile. */
    val waiting = Procedure.query("support.waiting", Int.serializer())
    val inbox = Procedure.query("support.inbox", InboxQuery.serializer(), StaffInboxPage.serializer())
    /** Opening a conversation marks it read for NetLet. */
    val thread = Procedure.query("support.staffThread", RowId.serializer(), StaffSupportThread.serializer())
    val reply = Procedure.mutation("support.staffReply", Reply.serializer(), JsonElement.serializer())
    val resolve = Procedure.mutation("support.staffResolve", RowId.serializer(), JsonElement.serializer())
    /** Whether a model can draft a reply at all: the button is absent rather than answering nothing. */
    val draftAvailable = Procedure.query("support.draftAvailable", Boolean.serializer())
    val draft = Procedure.mutation("support.draft", RowId.serializer(), DraftAnswer.serializer())
}
