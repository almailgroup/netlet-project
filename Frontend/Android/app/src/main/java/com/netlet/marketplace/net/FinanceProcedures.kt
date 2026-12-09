package com.netlet.marketplace.net

import com.netlet.marketplace.model.FinanceReport
import com.netlet.marketplace.model.PendingCashOut
import com.netlet.marketplace.model.Settled
import com.netlet.marketplace.model.WeeklyPayouts
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/** NetLet's finance panel (`finance.report`, `finance.payouts`) and the cash-outs waiting to be paid. */
object FinanceApi {
    val report = Procedure.query("finance.report", FinanceReport.serializer())
    val weekly = Procedure.query("finance.payouts", WeeklyPayouts.serializer())
    val pendingCashOuts = Procedure.query("rewards.pendingCashOuts", ListSerializer(PendingCashOut.serializer()))
    @Serializable data class Entry(val entryId: Int)
    val settleCashOut = Procedure.mutation("rewards.settleCashOut", Entry.serializer(), Settled.serializer())
}
