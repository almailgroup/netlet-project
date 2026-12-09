package com.netlet.marketplace.model

import kotlinx.serialization.Serializable

/** One conversation in NetLet's inbox (`support.inbox`): open ones first, then the rest by latest activity. */
@Serializable
data class StaffInboxRow(
    val id: Int,
    val topic: String,
    val orderReference: String? = null,
    /** open, waiting or resolved. */
    val status: String,
    val lastMessageAt: String,
    /** The shopper wrote after NetLet last looked. */
    val unread: Boolean = false,
    val shopperEmail: String? = null,
)

@Serializable
data class StaffInboxPage(val rows: List<StaffInboxRow> = emptyList(), val total: Int = 0, val page: Int = 1, val pageSize: Int = 20)

/** A conversation as NetLet reads it (`support.staffThread`): the shopper's name and email beside what the shopper sees. */
@Serializable
data class StaffSupportThread(
    val id: Int,
    val topic: String,
    val orderReference: String? = null,
    val status: String,
    val shopperName: String? = null,
    val shopperEmail: String? = null,
    val messages: List<SupportThread.Message> = emptyList(),
)

/** A model's draft for a person to read (`support.draft`): the words, or why there are none (`nothingToAnswer`, `unavailable`). */
@Serializable
data class DraftAnswer(val kind: String, val text: String? = null)

/** The inbox's filters, in the iPhone's and the web's order. */
object HelpDeskRules {
    val filters = listOf("open", "waiting", "resolved", "all")
}
