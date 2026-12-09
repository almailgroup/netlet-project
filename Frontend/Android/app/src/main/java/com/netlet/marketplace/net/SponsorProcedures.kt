package com.netlet.marketplace.net

import com.netlet.marketplace.model.SponsorList
import com.netlet.marketplace.model.SponsorQuote
import com.netlet.marketplace.model.SponsorRefund
import com.netlet.marketplace.model.SponsorSent
import com.netlet.marketplace.model.SponsorWaiting
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/** Sponsored products (`sponsor.*`), the iPhone's `API.sponsor*`. A null the server reads as none is left out. */
object SponsorApi {
    @Serializable data class Ask(val productId: Int, val startsOn: String, val days: Int, val note: String? = null)
    /** The view is always sent: the server's own default is not every side's. */
    @Serializable data class Page(val view: String, val page: Int = 1)
    @Serializable data class Id(val id: Int)
    @Serializable data class Approval(val id: Int, val dailyRate: String, val payBy: String, val reply: String? = null)
    @Serializable data class Reply(val id: Int, val reply: String, val payBy: String? = null)
    @Serializable data class Transfer(val id: Int, val reference: String)
    /** A transfer confirmed after the run's first day runs from the day chosen; otherwise it keeps its own. */
    @Serializable data class Confirmation(val id: Int, val startsOn: String? = null)

    val quote = Procedure.query("sponsor.quote", Ask.serializer(), SponsorQuote.serializer())
    val request = Procedure.mutation("sponsor.request", Ask.serializer(), SponsorSent.serializer())
    val list = Procedure.query("sponsor.list", Page.serializer(), SponsorList.serializer())
    val waiting = Procedure.query("sponsor.waiting", SponsorWaiting.serializer())
    val approve = Procedure.mutation("sponsor.approve", Approval.serializer(), JsonElement.serializer())
    val decline = Procedure.mutation("sponsor.decline", Reply.serializer(), SponsorRefund.serializer())
    val payFromEarnings = Procedure.mutation("sponsor.payFromEarnings", Id.serializer(), JsonElement.serializer())
    val sendTransfer = Procedure.mutation("sponsor.sendTransfer", Transfer.serializer(), JsonElement.serializer())
    val confirmPayment = Procedure.mutation("sponsor.confirmPayment", Confirmation.serializer(), JsonElement.serializer())
    val notReceived = Procedure.mutation("sponsor.notReceived", Reply.serializer(), JsonElement.serializer())
    val withdraw = Procedure.mutation("sponsor.withdraw", Id.serializer(), JsonElement.serializer())
    val stop = Procedure.mutation("sponsor.stop", Id.serializer(), SponsorRefund.serializer())
}
