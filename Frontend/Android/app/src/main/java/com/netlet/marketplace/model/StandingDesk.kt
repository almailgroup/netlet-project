package com.netlet.marketplace.model

import kotlinx.serialization.Serializable

/** The standing orders desk's counts, and whether the daily run is set up (`CRON_SECRET`) or runs only by hand (`subscriptions.overview`). */
@Serializable
data class SubscriptionOverview(val active: Int = 0, val paused: Int = 0, val due: Int = 0, val scheduled: Boolean = false)

/** What "Run due standing orders now" did (`subscriptions.runDue`). */
@Serializable
data class SubscriptionRun(val due: Int = 0, val placed: Int = 0, val outOfStock: Int = 0, val paused: Int = 0)

/** Auto purchase beside them (`autoPurchase.overview`): whether the tables are pasted, the counts and when the hourly scheduler last called. */
@Serializable
data class AutoPurchaseOverview(
    val ready: Boolean = false,
    val active: Int = 0,
    val paused: Int = 0,
    val due: Int = 0,
    val lastTick: String? = null,
    val scheduled: Boolean = false,
)

/** What "Run due auto purchases now" did (`autoPurchase.runDue`). */
@Serializable
data class AutoPurchaseRun(val due: Int = 0, val placed: Int = 0, val partial: Int = 0, val skipped: Int = 0, val refused: Int = 0, val paused: Int = 0)
