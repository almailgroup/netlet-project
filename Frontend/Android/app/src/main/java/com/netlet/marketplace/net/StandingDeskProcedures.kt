package com.netlet.marketplace.net

import com.netlet.marketplace.model.AutoPurchaseOverview
import com.netlet.marketplace.model.AutoPurchaseRun
import com.netlet.marketplace.model.SubscriptionOverview
import com.netlet.marketplace.model.SubscriptionRun

/** NetLet's standing orders desk: Subscribe & Save and Auto purchase, each counted and run by hand. */
object StandingDeskApi {
    val subscriptions = Procedure.query("subscriptions.overview", SubscriptionOverview.serializer())
    val runSubscriptions = Procedure.mutation("subscriptions.runDue", SubscriptionRun.serializer())
    val autoPurchases = Procedure.query("autoPurchase.overview", AutoPurchaseOverview.serializer())
    val runAutoPurchases = Procedure.mutation("autoPurchase.runDue", AutoPurchaseRun.serializer())
}
