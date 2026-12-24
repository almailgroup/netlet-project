@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.netlet.marketplace.ui.portal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.FraudWords
import com.netlet.marketplace.model.ReferralWatchRow
import com.netlet.marketplace.model.ReviewWatchRow
import com.netlet.marketplace.model.RiskFlag
import com.netlet.marketplace.model.WaitingReview
import com.netlet.marketplace.model.WaitingReviews
import com.netlet.marketplace.net.FraudApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.shopDateTime
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.components.StarRow
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.rememberOwnState
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** The longest reason a review is taken down with (`reviews.setHidden`). */
private const val MAX_HIDE_REASON = 200

/**
 * Fraud watch — the web's `/admin/fraud` and the iPhone's `PortalFraudView`:
 * the reviews the automatic check left for a person (opened on whenever any
 * wait), the newest reviews and referrals as fraud watch judged them, flagged
 * ones only unless asked, each signal said in words. A review is published or
 * kept off, hidden with a reason or shown again; opening the desk reads the
 * alerts that sent somebody here.
 */
@Composable
fun PortalFraud(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var view by rememberOwnState<String?>("PortalFraud.view") { null }
    var onlyFlagged by rememberOwnState("PortalFraud.onlyFlagged") { true }
    var waiting by rememberOwnState<WaitingReviews?>("PortalFraud.waiting") { null }
    var reviews by rememberOwnState<List<ReviewWatchRow>?>("PortalFraud.reviews") { null }
    var referrals by rememberOwnState<List<ReferralWatchRow>?>("PortalFraud.referrals") { null }
    var failure by remember { mutableStateOf<Throwable?>(null) }

    suspend fun load() {
        try {
            when (view) {
                "waiting" -> waiting = app.client.call(FraudApi.waiting)
                "referrals" -> referrals = app.client.call(FraudApi.referralWatch)
                else -> reviews = app.client.call(FraudApi.reviewWatch)
            }
            failure = null
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            failure = error
        }
    }
    LaunchedEffect(Unit) {
        // Opening the desk reads the alerts that sent somebody here (3.6.5), and the
        // reviews waiting for a person come first whenever any wait.
        runCatchingQuietly { app.client.call(FraudApi.seen, FraudApi.Desk("watch")) }
        val count = runCatchingQuietly { app.client.call(FraudApi.waitingCount) } ?: 0
        view = if (count > 0) "waiting" else "reviews"
    }
    LaunchedEffect(view, app.language) { if (view != null) load() }

    PortalFrame(go, app.t("fraud.title"), app.t("fraud.intro")) {
        item(key = "views") {
            val count = waiting?.total ?: 0
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(app.t("review.waitingTile") + if (count > 0) " ($count)" else "", view == "waiting") { view = "waiting" }
                Chip(app.t("fraud.tabReviews"), view == "reviews") { view = "reviews" }
                Chip(app.t("fraud.tabReferrals"), view == "referrals") { view = "referrals" }
            }
        }
        if (view != null && view != "waiting") item(key = "flagged") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(app.t("fraud.onlyFlagged"), style = inter(15.sp, 600, Brand.navy), modifier = Modifier.weight(1f))
                Switch(
                    checked = onlyFlagged,
                    onCheckedChange = { onlyFlagged = it },
                    colors = SwitchDefaults.colors(checkedTrackColor = Brand.control),
                    modifier = Modifier.semantics { contentDescription = app.t("fraud.onlyFlagged") },
                )
            }
        }
        val shown: Any? = when (view) { "waiting" -> waiting; "referrals" -> referrals; null -> null; else -> reviews }
        when {
            shown == null && failure != null -> item(key = "failed") { LoadFailed(failure!!.asApiError()) { scope.launch { load() } } }
            shown == null -> items(3) { Skeleton(Modifier.fillMaxWidth().height(140.dp)) }
            view == "waiting" -> {
                val items = waiting!!.items
                if (items.isEmpty()) item(key = "none") { Empty(app.t("review.waitingNone")) }
                else {
                    item(key = "intro") { Text(app.t("review.waitingIntro"), style = inter(13.sp, 400, Brand.muted)) }
                    items(items, key = { "w${it.id}" }) { WaitingReviewCard(app, it) { scope.launch { load() } } }
                }
            }
            view == "referrals" -> {
                val all = referrals!!
                val rows = if (onlyFlagged) all.filter { it.flags.isNotEmpty() } else all
                if (rows.isEmpty()) item(key = "none") {
                    Empty(if (onlyFlagged) app.t("fraud.noneFlagged", "count" to all.size) else app.t("fraud.noReferrals"))
                } else items(rows, key = { "r${it.id}" }) { ReferralCard(app, it) }
            }
            else -> {
                val all = reviews!!
                val rows = if (onlyFlagged) all.filter { it.flags.isNotEmpty() } else all
                if (rows.isEmpty()) item(key = "none") {
                    Empty(if (onlyFlagged) app.t("fraud.noneFlagged", "count" to all.size) else app.t("fraud.noReviews"))
                } else items(rows, key = { "v${it.id}" }) { ReviewWatchCard(app, it) { scope.launch { load() } } }
            }
        }
    }
}

/** A read whose failure says nothing, rethrowing a cancellation so it never writes over a newer answer. */
private suspend fun <T> runCatchingQuietly(work: suspend () -> T): T? = try {
    work()
} catch (error: Throwable) {
    if (error is CancellationException) throw error
    null
}

@Composable
private fun Empty(text: String) {
    Column(PortalCard.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, style = inter(15.sp, 500, Brand.body))
    }
}

/** What was noticed, one line a signal, a serious one in red. */
@Composable
private fun Flags(app: AppModel, flags: List<RiskFlag>) {
    if (flags.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        flags.forEach { flag ->
            Text(
                "· " + signalWords(app, flag, "fraud.${flag.signal}"),
                style = inter(13.sp, if (flag.serious) 600 else 400, if (flag.serious) Brand.danger else Brand.body),
            )
        }
    }
}

/** A signal's sentence with its figures, money formatted like every other figure; an unknown signal says its name. */
internal fun signalWords(app: AppModel, flag: RiskFlag, key: String): String {
    if (!app.isWord(key)) return flag.signal
    val params = flag.detail.map { (name, value) ->
        val written = FraudWords.written(value)
        name to if (name == "total") com.netlet.marketplace.core.Money.parse(written)?.let(app::money) ?: written else written
    }
    return app.t(key, *params.toTypedArray())
}

@Composable
private fun RiskPill(app: AppModel, risk: String) {
    FraudWords.risk(risk)?.let { StatusPill(app.t(it), if (risk == "high") "danger" else "warning") }
}

/** One of the newest reviews: hidden with a reason, asked under the review it is about, or shown again. */
@Composable
private fun ReviewWatchCard(app: AppModel, row: ReviewWatchRow, changed: () -> Unit) {
    val scope = rememberCoroutineScope()
    var hiding by remember { mutableStateOf(false) }
    var reason by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    fun set(hidden: Boolean) {
        busy = true
        scope.launch {
            try {
                app.client.call(FraudApi.setHidden, FraudApi.Hide(row.id, hidden, reason.trim().ifEmpty { null }.takeIf { hidden }))
                app.toast(app.t(if (hidden) "fraud.hiddenDone" else "fraud.shownDone"))
                hiding = false
                reason = ""
                changed()
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                app.toast(app.t(error.asApiError().sayKey))
            } finally {
                busy = false
            }
        }
    }
    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("⁨${row.productTitle}⁩ · ${app.t("fraud.stars", "rating" to row.rating)}", style = inter(15.sp, 700, Brand.navy))
            if (row.hidden) StatusPill(app.t("fraud.hiddenPill"), "neutral")
            RiskPill(app, row.risk)
        }
        Text(
            app.t("fraud.reviewBy", "email" to latin(row.reviewerEmail.orEmpty())) + " · " + shopDateTime(row.createdAt, app.language),
            style = inter(12.sp, 400, Brand.muted),
        )
        val words = listOfNotNull(row.title?.takeIf { it.isNotBlank() }, row.body?.takeIf { it.isNotBlank() }).joinToString(" ")
        if (words.isNotEmpty()) Text(words, style = inter(13.sp, 400, Brand.ink), maxLines = 3)
        Flags(app, row.flags)
        if (row.hidden && !row.hiddenReason.isNullOrBlank()) {
            val why = FraudWords.hiddenReasonKey(row.hiddenReason)?.let(app::t) ?: row.hiddenReason
            Text(app.t("fraud.hiddenBecause", "reason" to why), style = inter(13.sp, 400, Brand.muted))
        }
        when {
            row.hidden -> OutlineButton(app.t("fraud.show"), enabled = !busy) { set(false) }
            hiding -> HideQuestion(app, reason, { reason = it.take(MAX_HIDE_REASON) }, app.t("fraud.hide"), busy, { hiding = false; reason = "" }) { set(true) }
            else -> OutlineButton(app.t("fraud.hide")) { hiding = true }
        }
    }
}

/** The question a review is taken down with: what it does, an optional reason, and the act beside Cancel. */
@Composable
private fun HideQuestion(app: AppModel, reason: String, change: (String) -> Unit, act: String, busy: Boolean, cancel: () -> Unit, confirm: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
        Text(app.t("fraud.hideTitle"), style = inter(15.sp, 700, Brand.navy))
        Text(app.t("fraud.hideBody"), style = inter(13.sp, 400, Brand.body))
        LabeledField(label = app.t("fraud.hideReason"), value = reason, onChange = change)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlineButton(app.t("common.cancel"), enabled = !busy) { cancel() }
            NavyButton(act, enabled = !busy) { confirm() }
        }
    }
}

/** One review waiting for a person: Publish puts it on the product page, Keep it off takes it down with a reason. */
@Composable
private fun WaitingReviewCard(app: AppModel, item: WaitingReview, changed: () -> Unit) {
    val scope = rememberCoroutineScope()
    var keeping by remember { mutableStateOf(false) }
    var reason by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    fun decide(publish: Boolean) {
        busy = true
        scope.launch {
            try {
                app.client.call(FraudApi.setHidden, FraudApi.Hide(item.id, !publish, reason.trim().ifEmpty { null }.takeIf { !publish }))
                app.toast(app.t(if (publish) "review.publishedToast" else "review.keptOffToast"))
                keeping = false
                reason = ""
                changed()
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                app.toast(app.t(error.asApiError().sayKey))
            } finally {
                busy = false
            }
        }
    }
    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("⁨${item.productTitle}⁩", style = inter(15.sp, 700, Brand.navy))
            StatusPill(app.t(FraudWords.holdKey(item.reason)), "warning")
        }
        Text(
            app.t("review.byReviewer", "email" to latin(item.reviewerEmail.orEmpty())) + " · " + shopDateTime(item.createdAt, app.language),
            style = inter(12.sp, 400, Brand.muted),
        )
        StarRow(item.rating.toDouble(), 0, figures = false, size = 14.dp)
        item.concern?.takeIf { it.isNotBlank() }?.let { Text(it, style = inter(13.sp, 600, Brand.danger)) }
        val words = listOfNotNull(item.title?.takeIf { it.isNotBlank() }, item.body?.takeIf { it.isNotBlank() }).joinToString(" ")
        if (words.isNotEmpty()) Text(words, style = inter(13.sp, 400, Brand.ink))
        if (item.photos.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item.photos.forEachIndexed { index, photo ->
                    RemotePhoto(
                        photo,
                        app.t("review.photoOf", "index" to index + 1, "count" to item.photos.size, "author" to item.reviewerEmail.orEmpty()),
                        Modifier.size(96.dp).clip(RoundedCornerShape(10.dp)),
                    )
                }
            }
        }
        if (keeping) {
            HideQuestion(app, reason, { reason = it.take(MAX_HIDE_REASON) }, app.t("review.keepOff"), busy, { keeping = false; reason = "" }) { decide(false) }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NavyButton(app.t("review.publish"), enabled = !busy) { decide(true) }
                OutlineButton(app.t("review.keepOff")) { keeping = true }
            }
        }
    }
}

/** One referral: who invited whom, when, whether it qualified, and what was noticed. */
@Composable
private fun ReferralCard(app: AppModel, row: ReferralWatchRow) {
    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Text(
                app.t("fraud.referralLine", "referrer" to latin(row.referrerEmail.orEmpty()), "referred" to latin(row.referredEmail.orEmpty())),
                style = inter(15.sp, 700, Brand.navy),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            RiskPill(app, row.risk)
        }
        Text(
            shopDateTime(row.createdAt, app.language) + " · " +
                (row.qualifiedAt?.let { app.t("fraud.qualifiedOn", "date" to shopDateTime(it, app.language)) } ?: app.t("fraud.notQualified")),
            style = inter(12.sp, 400, Brand.muted),
        )
        Flags(app, row.flags)
    }
}
