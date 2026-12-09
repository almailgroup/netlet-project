package com.netlet.marketplace.ui.portal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.AutoPurchaseOverview
import com.netlet.marketplace.model.SubscriptionOverview
import com.netlet.marketplace.net.StandingDeskApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.shopDateTime
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.OffsetDateTime

/**
 * NetLet's standing orders — the web's `/admin/subscriptions` and the
 * iPhone's `PortalSubscriptionsView`: Subscribe & Save's counts and whether
 * the daily run is set up, with "Run due now"; then Auto purchase's, with
 * whether the hourly scheduler is calling and its own "Run due now".
 */
@Composable
fun PortalSubscriptions(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<LoadState<SubscriptionOverview>>(LoadState.Loading) }
    var auto by remember { mutableStateOf<LoadState<AutoPurchaseOverview>>(LoadState.Loading) }
    var running by remember { mutableStateOf(false) }

    suspend fun load() {
        state = try {
            LoadState.Loaded(app.client.call(StandingDeskApi.subscriptions))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (state is LoadState.Loaded) state else LoadState.Failed(failure.asApiError())
        }
        auto = try {
            LoadState.Loaded(app.client.call(StandingDeskApi.autoPurchases))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (auto is LoadState.Loaded) auto else LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(Unit) { load() }

    fun run(subscriptions: Boolean) {
        running = true
        scope.launch {
            try {
                val said = if (subscriptions) {
                    val ran = app.client.call(StandingDeskApi.runSubscriptions)
                    app.t("subscriptions.ran", "placed" to ran.placed, "outOfStock" to ran.outOfStock, "paused" to ran.paused)
                } else {
                    val ran = app.client.call(StandingDeskApi.runAutoPurchases)
                    app.t("auto.adminRan", "due" to ran.due, "placed" to ran.placed, "partial" to ran.partial, "skipped" to ran.skipped, "paused" to ran.paused)
                }
                app.toast(said)
                load()
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                app.toast(app.t(failure.asApiError().sayKey))
            } finally {
                running = false
            }
        }
    }

    PortalFrame(go, app.t("subscriptions.adminTitle"), app.t("subscriptions.adminNote")) {
        item(key = "subscriptions") {
            when (val current = state) {
                is LoadState.Loaded -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val overview = current.data
                    Plate(app.t(if (overview.scheduled) "subscriptions.scheduled" else "subscriptions.notScheduled"), good = overview.scheduled)
                    Counts(
                        app.t("subscriptions.countActive") to overview.active,
                        app.t("subscriptions.countPaused") to overview.paused,
                        app.t("subscriptions.countDue") to overview.due,
                    )
                    NavyButton(app.t("subscriptions.runNow"), Modifier.fillMaxWidth(), enabled = !running) { run(subscriptions = true) }
                }
                is LoadState.Failed -> LoadFailed(current.error) { scope.launch { load() } }
                else -> Skeleton(Modifier.fillMaxWidth().height(200.dp))
            }
        }
        item(key = "auto") {
            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(app.t("auto.adminTitle"), style = inter(18.sp, 800, Brand.navy), modifier = Modifier.semantics { heading() })
                Text(app.t("auto.adminNote"), style = inter(13.sp, 400, Brand.muted))
                when (val current = auto) {
                    is LoadState.Loaded -> {
                        val overview = current.data
                        if (!overview.ready) Plate(app.t("auto.adminNotOpen"), good = false)
                        else {
                            // Calling within the last two hours is calling, the iPhone's and the web's rule.
                            val tick = overview.lastTick?.let { runCatching { OffsetDateTime.parse(it) }.getOrNull() }
                            val hourly = tick != null && Duration.between(tick, OffsetDateTime.now()).abs() <= Duration.ofHours(2)
                            Plate(
                                if (hourly) app.t("auto.adminHourly", "when" to shopDateTime(overview.lastTick!!, app.language)) else app.t("auto.adminDaily"),
                                good = hourly,
                            )
                            Counts(
                                app.t("auto.countActive") to overview.active,
                                app.t("auto.countPaused") to overview.paused,
                                app.t("auto.countDue") to overview.due,
                            )
                            OutlineButton(app.t("auto.adminRunNow"), Modifier.fillMaxWidth(), enabled = !running) { run(subscriptions = false) }
                        }
                    }
                    is LoadState.Failed -> LoadFailed(current.error) { scope.launch { load() } }
                    else -> Skeleton(Modifier.fillMaxWidth().height(160.dp))
                }
            }
        }
    }
}

/** A line on a coloured plate: green when all is well, amber when something needs setting up. */
@Composable
private fun Plate(text: String, good: Boolean) {
    Text(
        text,
        style = inter(14.sp, 600, if (good) Brand.success else Brand.accentInk),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(if (good) Brand.success.copy(alpha = 0.10f) else Brand.accentInk.copy(alpha = 0.08f)).padding(12.dp),
    )
}

/** Three counts side by side, each on the portal's surface. */
@Composable
private fun Counts(vararg counts: Pair<String, Int>) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        counts.forEach { (label, value) ->
            Column(PortalCard.weight(1f).padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(value.toString(), style = inter(22.sp, 700, Brand.navy))
                Text(label, style = inter(13.sp, 500, Brand.body))
            }
        }
    }
}
