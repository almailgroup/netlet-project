package com.netlet.marketplace.ui.portal

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.AdWords
import com.netlet.marketplace.model.SellerProduct
import com.netlet.marketplace.model.SponsorList
import com.netlet.marketplace.model.SponsorQuote
import com.netlet.marketplace.model.SponsorRow
import com.netlet.marketplace.model.SponsorRules
import com.netlet.marketplace.net.PortalApi
import com.netlet.marketplace.net.SponsorApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.countText
import com.netlet.marketplace.ui.account.shopDay
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.product.Stepper
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Sponsored products — the web's `/admin/sponsored` and the iPhone's
 * `PortalSponsoredView` (migration 0089). A store asks for one of its
 * products among the home page's first products on days it chooses, and pays
 * once NetLet approves: from its earnings, taken off its payouts a day at a
 * time, or by bank transfer, which NetLet confirms here. Every button is the
 * server's answer (`actions`), so the page offers exactly what `sponsor.*`
 * accepts.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PortalSponsored(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val store = app.seller?.kind == "vendor"
    var chosenView by remember { mutableStateOf<String?>(null) }
    val view = chosenView ?: if (store) "all" else "todo"
    var page by remember { mutableStateOf(1) }
    var list by remember { mutableStateOf<LoadState<SponsorList>>(LoadState.Loading) }

    suspend fun load() {
        list = try {
            LoadState.Loaded(app.client.call(SponsorApi.list, SponsorApi.Page(view, page)))
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            if (list is LoadState.Loaded) list else LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(view, page, store) { load() }
    val reload: () -> Unit = { scope.launch { load() } }

    PortalFrame(go, app.t("admin.sponsored"), app.t(if (store) "sponsor.noteStore" else "sponsor.noteNetLet")) {
        if (store) item(key = "how") { SponsorSteps() }
        when (val state = list) {
            is LoadState.Loaded -> {
                val data = state.data
                if (!data.ready) {
                    item(key = "closed") { StoreNotice(app.t("sponsor.unavailable"), warning = false) }
                } else {
                    item(key = "rate") {
                        Text(
                            app.t("sponsor.rateLine", "rate" to shownAmount(app, data.rateCard), "places" to data.capacity.toString()) +
                                if (store) " " + app.t("sponsor.roomLine", "room" to shownAmount(app, data.room ?: "0.000")) else "",
                            style = inter(13.sp, 400, Brand.muted),
                        )
                    }
                    if (store) item(key = "ask") { SponsorAskForm(reload) }
                    item(key = "heading") {
                        Text(app.t(if (store) "sponsor.yourRequests" else "sponsor.requests"), style = inter(17.sp, 700, Brand.ink), modifier = Modifier.padding(top = 8.dp).semantics { heading() })
                    }
                    item(key = "views") {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.semantics { contentDescription = app.t("sponsor.viewLabel") },
                        ) {
                            SponsorRules.views(store).forEach { option ->
                                Chip("${app.t(SponsorRules.viewKey(option, store))} ${data.counts.of(option)}", view == option) { chosenView = option; page = 1 }
                            }
                        }
                    }
                    if (data.rows.isEmpty()) {
                        item(key = "none") {
                            Text(
                                app.t(if (view == "all") (if (store) "sponsor.noneStore" else "sponsor.none") else "sponsor.noneHere"),
                                style = inter(15.sp, 500, Brand.body), modifier = PortalCard.padding(18.dp).fillMaxWidth(),
                            )
                        }
                    } else {
                        data.rows.forEach { row -> item(key = "row-${row.id}") { SponsorRowCard(go, row, data, store, reload) } }
                        item(key = "pager") { Pager(data.page, data.pageSize, data.total) { page = it } }
                    }
                }
            }
            is LoadState.Failed -> item { LoadFailed(state.error) { reload() } }
            else -> item { Skeleton(Modifier.fillMaxWidth().height(160.dp)) }
        }
    }
}

/** The four steps, for the store that takes them; NetLet's people know them. A sequence, so numbered. */
@Composable
private fun SponsorSteps() {
    val app = LocalApp.current
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(app.t("sponsor.howTitle"), style = inter(14.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        listOf("sponsor.how1", "sponsor.how2", "sponsor.how3", "sponsor.how4").forEachIndexed { index, key ->
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(22.dp).clip(CircleShape).background(Brand.navyFill).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
                    Text("${index + 1}", style = inter(12.sp, 700, androidx.compose.ui.graphics.Color.White))
                }
                Text(app.t(key), style = inter(13.sp, 400, Brand.navy), modifier = Modifier.weight(1f))
            }
        }
    }
}

/**
 * Asking for a place: a product, its days and a note, with the rate card's
 * price and whether the days have room said before anything is sent. Send is
 * pressable whatever is missing, and says what stops it.
 */
@Composable
private fun SponsorAskForm(sent: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val rules = app.reference.portal.ads
    val limits = app.reference.portal.sponsor
    var search by remember { mutableStateOf("") }
    var products by remember { mutableStateOf<List<SellerProduct>>(emptyList()) }
    var productId by remember { mutableStateOf<Int?>(null) }
    var startsOn by remember { mutableStateOf(AdWords.addDays(AdWords.todayInKuwait(), 2)) }
    var days by remember { mutableStateOf(7) }
    var note by remember { mutableStateOf("") }
    var quote by remember { mutableStateOf<SponsorQuote?>(null) }
    var choosingDay by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var tried by remember { mutableStateOf(false) }

    LaunchedEffect(search) {
        delay(250)
        try {
            products = app.client.call(PortalApi.products, PortalApi.ProductList(pageSize = 50, query = search.trim().ifEmpty { null }, status = "published")).rows
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
        }
    }
    LaunchedEffect(productId, startsOn, days) {
        val product = productId ?: run { quote = null; return@LaunchedEffect }
        quote = try {
            app.client.call(SponsorApi.quote, SponsorApi.Ask(product, startsOn, days))
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            null
        }
    }

    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(app.t("sponsor.askTitle"), style = inter(16.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        Text(app.t("sponsor.askNote"), style = inter(13.sp, 400, Brand.muted))
        LabeledField(label = app.t("ads.findProduct"), value = search, onChange = { search = it.take(160) })
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(app.t("ads.product"), style = inter(14.sp, 600, Brand.ink))
            val options = products.map { it.id to "⁨${if (app.language.isRightToLeft) it.titleAr?.takeIf(String::isNotBlank) ?: it.title else it.title}⁩" }
            MenuChoice(options.firstOrNull { it.first == productId }?.second ?: "—", app.t("ads.product"), options) { productId = it }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(app.t("ads.startsOn"), style = inter(14.sp, 600, Brand.ink))
            OutlineButton(shopDay(startsOn, app.language)) { choosingDay = true }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(app.t("ads.days", "max" to rules.maxDays.toString()), style = inter(14.sp, 600, Brand.ink), modifier = Modifier.weight(1f))
            Stepper(days, rules.maxDays, floor = 1) { days = it }
        }
        val product = productId
        if (product == null) {
            Text(app.t("ads.calendarPickProduct"), style = inter(13.sp, if (tried) 600 else 400, if (tried) Brand.danger else Brand.muted))
        } else {
            PlacementCalendarCard(product, "home", startsOn, days) { from, length -> startsOn = from; days = length }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            LabeledField(label = app.t("sponsor.noteLabel"), value = note, onChange = { note = it.take(limits.noteMax) })
            Text(app.t("sponsor.noteHint"), style = inter(12.sp, 400, Brand.muted))
        }
        quote?.takeIf { product != null }?.let { shown ->
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Brand.tint).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    if (days == 1) app.t("ads.quoteLineOne", "total" to shownAmount(app, shown.cost))
                    else app.t("ads.quoteLine", "total" to shownAmount(app, shown.cost), "rate" to shownAmount(app, shown.dailyRate), "days" to days.toString()),
                    style = inter(14.sp, 700, Brand.navy),
                )
                Text(runWords(app, startsOn, AdWords.addDays(startsOn, days - 1)), style = inter(13.sp, 400, Brand.body))
                Text(app.t("sponsor.quoteNote"), style = inter(12.sp, 400, Brand.muted))
                shown.problem?.let { problem ->
                    val full = shown.fullDays.joinToString(" · ") { shopDay(it, app.language) }
                    Text((if (app.t(problem) != problem) app.t(problem) else problem) + if (full.isEmpty()) "" else " $full", style = inter(13.sp, 600, Brand.danger))
                }
            }
        }
        Text(app.t("sponsor.previewNote"), style = inter(12.sp, 400, Brand.muted))
        NavyButton(app.t("sponsor.send"), Modifier.fillMaxWidth(), enabled = !sending) {
            tried = true
            if (product == null || quote == null || quote?.problem != null) return@NavyButton
            confirming = true
        }
    }

    if (choosingDay) {
        ReleaseDayPicker(startsOn, onDismiss = { choosingDay = false }) { day -> choosingDay = false; startsOn = day }
    }
    if (confirming) {
        AskFirst(
            app.t("sponsor.confirmTitle"),
            app.t("sponsor.confirmBody", "run" to runWords(app, startsOn, AdWords.addDays(startsOn, days - 1)), "total" to shownAmount(app, quote?.cost ?: "0")),
            app.t("sponsor.send"), danger = false, onDismiss = { confirming = false },
        ) {
            confirming = false
            val chosen = productId ?: return@AskFirst
            val words = note.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
            sending = true
            scope.launch {
                try {
                    app.client.call(SponsorApi.request, SponsorApi.Ask(chosen, startsOn, days, words.ifEmpty { null }))
                    app.toast(app.t("sponsor.sent"))
                    note = ""; productId = null; quote = null; tried = false
                    sent()
                } catch (failure: Throwable) {
                    if (failure is CancellationException) throw failure
                    app.toast(saveRefusal(app, failure))
                } finally { sending = false }
            }
        }
    }
}

/** What a press on a request opens on its card: a form, or a question. */
private enum class SponsorAct { APPROVE, DECLINE, TRANSFER, CONFIRM, MISSING }

/**
 * One request: the product, its run and price, where it stands, its notes,
 * how it did, and what this person may do about it now. A form opens on the
 * card itself, under the buttons.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SponsorRowCard(go: Go, row: SponsorRow, list: SponsorList, store: Boolean, changed: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var acting by remember(row.id, row.state) { mutableStateOf<SponsorAct?>(null) }
    var asking by remember(row.id) { mutableStateOf<String?>(null) }
    val room = row.storeRoom ?: list.room
    val short = room?.let { (com.netlet.marketplace.core.Money.parseFils(it) ?: 0) < (com.netlet.marketplace.core.Money.parseFils(row.total) ?: 0) } ?: false
    val a = row.actions

    fun act(done: String, work: suspend () -> Unit) {
        scope.launch {
            try {
                work()
                app.toast(app.t(done))
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
                app.toast(saveRefusal(app, failure))
            }
            changed()
        }
    }

    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)).background(androidx.compose.ui.graphics.Color.White)
                    .border(1.dp, Brand.cardLine, RoundedCornerShape(12.dp)).clearAndSetSemantics {},
            ) { RemotePhoto(row.photo, null, Modifier.size(64.dp)) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        listOfNotNull("⁨${row.productTitle}⁩", if (store) null else "⁨${row.vendorName}⁩").joinToString(" · "),
                        style = inter(15.sp, 700, Brand.navy),
                        modifier = Modifier.weight(1f).then(row.productHandle?.let { handle -> Modifier.clickable { go.product(handle) } } ?: Modifier),
                    )
                    Spacer(Modifier.width(8.dp))
                    StatusPill(app.t(SponsorRules.stateKey(row.state, store)), SponsorRules.stateTone(row.state))
                }
                val total = shownAmount(app, row.total)
                Text(
                    runWords(app, row.placement?.startsOn ?: row.startsOn, row.placement?.endsOn ?: row.endsOn) + " · " +
                        if (row.days == 1) app.t("ads.quoteLineOne", "total" to total)
                        else app.t("ads.quoteLine", "total" to total, "rate" to shownAmount(app, row.dailyRate), "days" to row.days.toString()),
                    style = inter(13.sp, 400, Brand.body),
                )
                Text(app.t("sponsor.referenceLine", "reference" to latin(row.transferReference)), style = inter(12.sp, 400, Brand.muted))
            }
        }
        StepsBar(row.step, row.stopped)
        row.note?.let { Quoted(app.t("sponsor.noteFromStore"), it) }
        row.reply?.let { Quoted(app.t("sponsor.replyFromNetLet"), it) }
        StateLine(row, store)
        if (!store && row.storeRoom != null && (row.state == "review" || row.state == "payment")) {
            Text(app.t("sponsor.storeRoom", "room" to shownAmount(app, row.storeRoom)), style = inter(13.sp, 400, Brand.muted))
        }
        row.results?.takeIf { it.daysShown > 0 }?.let { Results(it) }
        if (a.any) {
            HorizontalDivider(color = Brand.cardLine)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (a.approve) NavyButton(app.t("sponsor.approve")) { acting = SponsorAct.APPROVE }
                if (a.confirmPayment) NavyButton(app.t("sponsor.confirm")) { acting = SponsorAct.CONFIRM }
                if (a.payFromEarnings) NavyButton(app.t("sponsor.payEarnings")) { asking = "earnings" }
                if (a.sendTransfer) OutlineButton(app.t("sponsor.payTransfer")) { acting = SponsorAct.TRANSFER }
                if (a.notReceived) OutlineButton(app.t("sponsor.notReceived")) { acting = SponsorAct.MISSING }
                if (a.withdraw) DangerButton(app.t("sponsor.withdraw")) { asking = "withdraw" }
                if (a.decline) DangerButton(app.t("sponsor.decline")) { acting = SponsorAct.DECLINE }
                if (a.stop) DangerButton(app.t(if (store) "sponsor.stop" else "ads.takeDown")) { asking = "stop" }
            }
        }
        acting?.let { chosen -> ActForm(chosen, row, list) { done -> acting = null; if (done) changed() } }
    }

    when (asking) {
        "earnings" -> AskFirst(
            app.t("sponsor.earningsTitle", "total" to shownAmount(app, row.total)),
            app.t(if (short) "sponsor.earningsShort" else "sponsor.earningsBody", "room" to shownAmount(app, room ?: "0.000"), "run" to runWords(app, row.startsOn, row.endsOn)),
            app.t(if (short) "common.close" else "sponsor.payEarnings"), danger = false, onDismiss = { asking = null },
            cancel = if (short) "" else null,
        ) {
            asking = null
            if (!short) act("sponsor.paidEarnings") { app.client.call(SponsorApi.payFromEarnings, SponsorApi.Id(row.id)) }
        }
        "withdraw" -> AskFirst(
            app.t("sponsor.withdrawTitle", "product" to "⁨${row.productTitle}⁩"), app.t("sponsor.withdrawBody"),
            app.t("sponsor.withdraw"), danger = true, onDismiss = { asking = null }, cancel = app.t("sponsor.keep"),
        ) {
            asking = null
            act("sponsor.withdrawn") { app.client.call(SponsorApi.withdraw, SponsorApi.Id(row.id)) }
        }
        "stop" -> AskFirst(
            app.t(if (store) "ads.cancelTitle" else "ads.takeDownTitle", "product" to "⁨${row.productTitle}⁩"),
            row.refundIfStopped?.let { app.t("sponsor.stopRefund", "refund" to shownAmount(app, it)) }
                ?: app.t(if (row.placement?.state == "upcoming") "ads.cancelFree" else "ads.cancelToday"),
            app.t(if (store) "sponsor.stop" else "ads.takeDown"), danger = true, onDismiss = { asking = null }, cancel = app.t("sponsor.keep"),
        ) {
            asking = null
            scope.launch {
                try {
                    val answer = app.client.call(SponsorApi.stop, SponsorApi.Id(row.id))
                    app.toast(answer.refund?.let { app.t("sponsor.stoppedRefund", "refund" to shownAmount(app, it)) } ?: app.t("sponsor.stopped"))
                } catch (failure: Throwable) {
                    if (failure is CancellationException) throw failure
                    app.toast(saveRefusal(app, failure))
                }
                changed()
            }
        }
    }
}

/** Requested, payment, live, ended: the step a request is on, and whether it stopped there. */
@Composable
private fun StepsBar(step: String, stopped: Boolean) {
    val app = LocalApp.current
    val reached = SponsorRow.STEPS.indexOf(step).coerceAtLeast(0)
    Row(
        Modifier.fillMaxWidth().padding(top = 2.dp).clearAndSetSemantics { contentDescription = "${app.t("sponsor.stepsLabel")}: ${app.t(SponsorRules.stepKey(step))}" },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        SponsorRow.STEPS.forEachIndexed { index, name ->
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val fill = when {
                    index < reached || (index == reached && !stopped) -> Brand.navy
                    index == reached -> Brand.danger
                    else -> Brand.line
                }
                Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(fill))
                Text(
                    app.t(SponsorRules.stepKey(name)), maxLines = 1,
                    style = inter(11.sp, if (index == reached) 700 else 400, if (index <= reached) Brand.navy else Brand.muted),
                )
            }
        }
    }
}

@Composable
private fun Quoted(who: String, words: String) {
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append("$who ") }
            // A person's own words keep their own direction, or an English note's full stop lands on the Arabic page's wrong end.
            append("\u2068$words\u2069")
        },
        style = inter(13.sp, 400, Brand.body),
    )
}

/** The web's `StateLine`: where the request stands, in a sentence for this side. */
@Composable
private fun StateLine(row: SponsorRow, store: Boolean) {
    val app = LocalApp.current
    fun day(value: String?) = value?.let { shopDay(it, app.language) }.orEmpty()
    val total = shownAmount(app, row.total)
    val line = when (row.state) {
        "review" -> app.t(if (store) "sponsor.lineReviewStore" else "sponsor.lineReviewNetLet")
        "payment" -> app.t(if (store) "sponsor.linePaymentStore" else "sponsor.linePaymentNetLet", "total" to total, "day" to day(row.payBy))
        "sent" -> app.t(
            if (store) "sponsor.lineSentStore" else "sponsor.lineSentNetLet",
            "total" to total, "reference" to latin(row.paymentReference.orEmpty()), "ours" to latin(row.transferReference),
        )
        "paid" -> row.placement?.let { placement ->
            val end = placement.cancelledOn?.takeIf { it < placement.endsOn } ?: placement.endsOn
            val key = when {
                placement.state == "upcoming" -> "sponsor.lineUpcoming"
                placement.state == "running" -> "sponsor.lineRunning"
                placement.cancelledOn != null -> "sponsor.lineStopped"
                else -> "sponsor.lineEnded"
            }
            app.t(key, "day" to day(placement.startsOn), "end" to day(end))
        }
        "declined" -> app.t("sponsor.lineDeclined")
        "withdrawn" -> app.t("sponsor.lineWithdrawn")
        "lapsed" -> app.t(if (row.status == "payment") "sponsor.lineLapsedPayment" else "sponsor.lineLapsedReview", "day" to day(row.payBy ?: row.endsOn))
        else -> null
    }
    line?.let { Text(it, style = inter(13.sp, 600, Brand.navy)) }
    if (row.state == "paid" && row.paidWith != null) {
        Text(
            app.t(
                if (row.paidWith == "earnings") "sponsor.paidWithEarnings" else "sponsor.paidWithTransfer",
                "total" to total, "accrued" to shownAmount(app, row.placement?.accrued ?: "0.000"),
            ),
            style = inter(12.sp, 400, Brand.muted),
        )
    }
}

/** How a run is doing: home-page views against the days before it, and orders. */
@Composable
private fun Results(results: SponsorRow.Results) {
    val app = LocalApp.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.tint).border(1.dp, Brand.cardLine, RoundedCornerShape(12.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(app.t("sponsor.resultsTitle", "days" to results.daysShown.toString()), style = inter(13.sp, 600, Brand.navy))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Figure(app.t("sponsor.resultViews"), results.homeViews, results.lift, Modifier.weight(1f))
            Figure(app.t("sponsor.resultVisitors"), results.homeVisitors, null, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Figure(app.t("sponsor.resultBefore"), results.viewsBefore, null, Modifier.weight(1f))
            Figure(app.t("sponsor.resultOrders"), results.orders, null, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Figure(label: String, value: Int, lift: Int?, modifier: Modifier) {
    val app = LocalApp.current
    Column(modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = inter(12.sp, 400, Brand.muted))
        Text(countText(value), style = inter(17.sp, 700, Brand.navy))
        if (lift != null && lift != 0) {
            Text(
                app.t(if (lift > 0) "sponsor.liftUp" else "sponsor.liftDown", "percent" to kotlin.math.abs(lift).toString()),
                style = inter(12.sp, 600, if (lift > 0) Brand.success else Brand.danger),
            )
        }
    }
}

/**
 * The forms behind a request's buttons: NetLet approving at a rate, declining
 * with a reason, confirming a transfer or saying it has not arrived; the store
 * sending a transfer. Each problem is said under its box on the press.
 */
@Composable
private fun ActForm(act: SponsorAct, row: SponsorRow, list: SponsorList, finish: (Boolean) -> Unit) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val limits = app.reference.portal.sponsor
    val today = AdWords.todayInKuwait()
    val startPassed = row.startsOn < today
    var rate by remember { mutableStateOf(row.dailyRate) }
    var payBy by remember { mutableStateOf(row.suggestedPayBy) }
    var reply by remember { mutableStateOf("") }
    var reference by remember { mutableStateOf("") }
    var startsFrom by remember { mutableStateOf(today) }
    var choosing by remember { mutableStateOf<String?>(null) }
    var tried by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val replyMissing = reply.isBlank()
    val total = shownAmount(app, row.total)

    val title = when (act) {
        SponsorAct.APPROVE -> "sponsor.approveTitle"
        SponsorAct.DECLINE -> "sponsor.declineTitle"
        SponsorAct.TRANSFER -> "sponsor.transferTitle"
        SponsorAct.CONFIRM -> "sponsor.confirmPaidTitle"
        SponsorAct.MISSING -> "sponsor.missingTitle"
    }
    val confirmLabel = when (act) {
        SponsorAct.APPROVE -> "sponsor.approveSend"
        SponsorAct.DECLINE -> "sponsor.decline"
        SponsorAct.TRANSFER -> "sponsor.transferDone"
        SponsorAct.CONFIRM -> "sponsor.confirm"
        SponsorAct.MISSING -> "sponsor.notReceived"
    }
    val explanation = when (act) {
        SponsorAct.APPROVE -> app.t(if (startPassed) "sponsor.approveLate" else "sponsor.approveBody", "run" to runWords(app, if (startPassed) today else row.startsOn, row.endsOn))
        SponsorAct.DECLINE -> app.t(if (row.state == "sent") "sponsor.declineSent" else "sponsor.declineBody", "total" to total)
        SponsorAct.TRANSFER -> app.t("sponsor.transferBody", "day" to (row.payBy?.let { shopDay(it, app.language) } ?: ""))
        SponsorAct.CONFIRM -> app.t(
            if (startPassed) "sponsor.confirmLate" else "sponsor.confirmPaidBody",
            "reference" to latin(row.paymentReference.orEmpty()), "ours" to latin(row.transferReference), "run" to runWords(app, row.startsOn, row.endsOn),
        )
        SponsorAct.MISSING -> app.t("sponsor.missingBody", "reference" to latin(row.paymentReference.orEmpty()))
    }

    fun words(text: String) = text.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")

    fun send(done: String, work: suspend () -> Unit) {
        busy = true
        scope.launch {
            try {
                work()
                app.toast(app.t(done))
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
                app.toast(saveRefusal(app, failure))
            } finally { busy = false }
            // A refusal (another person moved it first) closes the form too, so the page shows where it stands.
            finish(true)
        }
    }

    fun submit() {
        tried = true
        when (act) {
            SponsorAct.APPROVE -> {
                if (SponsorRules.rateProblem(rate, limits) != null || SponsorRules.payByProblem(payBy, row.startsOn, today) != null) return
                val input = SponsorApi.Approval(row.id, rate.trim(), payBy, words(reply).ifEmpty { null })
                send("sponsor.approved") { app.client.call(SponsorApi.approve, input) }
            }
            SponsorAct.DECLINE -> {
                if (replyMissing) return
                busy = true
                scope.launch {
                    var ok = false
                    try {
                        val answer = app.client.call(SponsorApi.decline, SponsorApi.Reply(row.id, words(reply)))
                        app.toast(answer.refund?.let { app.t("sponsor.declinedRefund", "refund" to shownAmount(app, it)) } ?: app.t("sponsor.declined"))
                        ok = true
                    } catch (failure: Throwable) {
                        if (failure is CancellationException) throw failure
                        app.toast(saveRefusal(app, failure))
                    } finally { busy = false }
                    finish(ok)
                }
            }
            SponsorAct.TRANSFER -> {
                if (SponsorRules.referenceProblem(reference, limits) != null) return
                send("sponsor.transferSent") { app.client.call(SponsorApi.sendTransfer, SponsorApi.Transfer(row.id, words(reference))) }
            }
            SponsorAct.CONFIRM -> send("sponsor.confirmed") {
                app.client.call(SponsorApi.confirmPayment, SponsorApi.Confirmation(row.id, if (startPassed) startsFrom else null))
            }
            SponsorAct.MISSING -> {
                if (replyMissing || SponsorRules.payByProblem(payBy, row.startsOn, today) != null) return
                send("sponsor.notReceivedDone") { app.client.call(SponsorApi.notReceived, SponsorApi.Reply(row.id, words(reply), payBy)) }
            }
        }
    }

    @Composable
    fun PayByField() {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(app.t("sponsor.payBy"), style = inter(14.sp, 600, Brand.ink))
            OutlineButton(shopDay(payBy, app.language)) { choosing = "payBy" }
            SponsorRules.payByProblem(payBy, row.startsOn, today)?.let { Text(app.t(it), style = inter(13.sp, 400, Brand.danger)) }
        }
    }

    @Composable
    fun ReplyField(label: String) {
        LabeledField(
            label = app.t(label), value = reply, onChange = { reply = it.take(limits.noteMax) },
            problem = if (tried && replyMissing) app.t("sponsor.needsReply") else null,
        )
    }

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.tint).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(app.t(title, "product" to "⁨${row.productTitle}⁩", "total" to total), style = inter(16.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        Text(explanation, style = inter(14.sp, 400, Brand.body))
        when (act) {
            SponsorAct.APPROVE -> {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LabeledField(
                        label = app.t("sponsor.dayRate"), value = rate, onChange = { rate = it.take(12) }, ltr = true,
                        keyboard = androidx.compose.ui.text.input.KeyboardType.Decimal,
                        problem = SponsorRules.rateProblem(rate, limits)?.let(app::t),
                    )
                    Text(app.t("sponsor.dayRateHint", "rate" to shownAmount(app, list.rateCard)), style = inter(12.sp, 400, Brand.muted))
                }
                PayByField()
                SponsorRules.approvedRun(row.startsOn, row.endsOn, today, rate, limits)?.let { run ->
                    Text(app.t("sponsor.approveTotal", "total" to app.money(run.total)), style = inter(15.sp, 700, Brand.navy))
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LabeledField(label = app.t("sponsor.replyLabel"), value = reply, onChange = { reply = it.take(limits.noteMax) })
                    Text(app.t("sponsor.replyHint"), style = inter(12.sp, 400, Brand.muted))
                }
            }
            SponsorAct.DECLINE -> ReplyField("sponsor.declineReason")
            SponsorAct.TRANSFER -> {
                list.transfer?.let { account ->
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.surface).border(1.dp, Brand.cardLine, RoundedCornerShape(12.dp)).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AccountLine(app.t("sponsor.accountName"), account.name, copy = false, context)
                        AccountLine(app.t("sponsor.accountIban"), account.iban, copy = true, context)
                        AccountLine(app.t("sponsor.accountAmount"), total, copy = false, context)
                        AccountLine(app.t("sponsor.accountReference"), row.transferReference, copy = true, context)
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LabeledField(
                        label = app.t("sponsor.bankReference"), value = reference, onChange = { reference = it.take(limits.referenceMax) }, ltr = true,
                        problem = if (tried) SponsorRules.referenceProblem(reference, limits)?.let(app::t) else null,
                    )
                    Text(app.t("sponsor.bankReferenceHint"), style = inter(12.sp, 400, Brand.muted))
                }
            }
            SponsorAct.CONFIRM -> if (startPassed) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(app.t("sponsor.runsFrom"), style = inter(14.sp, 600, Brand.ink))
                    OutlineButton(shopDay(startsFrom, app.language)) { choosing = "startsFrom" }
                    Text(app.t("sponsor.runsFromHint", "days" to row.days.toString()), style = inter(12.sp, 400, Brand.muted))
                }
            }
            SponsorAct.MISSING -> {
                ReplyField("sponsor.missingReason")
                PayByField()
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (act == SponsorAct.DECLINE) DangerButton(app.t(confirmLabel), enabled = !busy) { submit() }
            else NavyButton(app.t(confirmLabel), enabled = !busy) { submit() }
            OutlineButton(app.t("common.cancel"), enabled = !busy) { finish(false) }
        }
    }

    when (choosing) {
        "payBy" -> ReleaseDayPicker(payBy, onDismiss = { choosing = null }) { day -> choosing = null; payBy = day }
        "startsFrom" -> ReleaseDayPicker(startsFrom, onDismiss = { choosing = null }) { day -> choosing = null; startsFrom = day }
    }
}

/** One line of NetLet's account, read left to right, with Copy where it is a thing to paste. */
@Composable
private fun AccountLine(label: String, value: String, copy: Boolean, context: android.content.Context) {
    val app = LocalApp.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = inter(12.sp, 400, Brand.muted))
            Text(latin(value), style = inter(14.sp, 600, Brand.navy))
        }
        if (copy) {
            TextButton(
                onClick = {
                    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(label, value))
                    app.toast(app.t("sponsor.copied"))
                },
                modifier = Modifier.semantics { contentDescription = app.t("sponsor.copy", "what" to label) },
            ) { Text(app.t("sponsor.copy", "what" to "").trim().ifEmpty { "⧉" }, style = inter(13.sp, 600, Brand.navy)) }
        }
    }
}
