package com.netlet.marketplace.ui.account

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.model.CaredParcel
import com.netlet.marketplace.model.OrderDetail
import com.netlet.marketplace.model.ParcelCare
import com.netlet.marketplace.model.ClaimWords
import com.netlet.marketplace.net.AfterSalesApi
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.ui.components.Chosen
import com.netlet.marketplace.ui.components.ChoiceCircle
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.Star
import com.netlet.marketplace.ui.components.TruckGlyph
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/*
 * After the door: each parcel that arrived, rated on its delivery and, where a
 * delivery company carried it, reported for damage in transit — the iPhone's
 * `ParcelCareSection`. A rating is about the driver and the parcel, never the
 * product, which has its own review; a claim is against the company frozen as
 * carrying it, capped at what the items were sold for.
 */

/** The order's arrived parcels, each with its rating and its damage report; nothing at all while none has arrived. */
@Composable
fun ParcelCareSection(reference: String, detail: OrderDetail, reload: () -> Unit) {
    val app = LocalApp.current
    val shown = ParcelCare.shown(detail.parcels)
    if (shown.isEmpty()) return
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Brand.surface)
            .border(1.dp, Brand.cardLine, RoundedCornerShape(20.dp)).padding(16.dp).testTag("parcel-care"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(app.t("delivery.heading"), style = inter(17.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        shown.forEachIndexed { index, parcel ->
            if (index > 0) Box(Modifier.fillMaxWidth().heightIn(min = 1.dp, max = 1.dp).background(Brand.cardLine))
            ParcelCard(reference, parcel, reload)
        }
    }
}

/** A refusal from rating or claiming, said with the window it names. */
private fun refusalWords(app: com.netlet.marketplace.app.AppModel, key: String): String {
    val rules = app.reference.rules.orders
    val days = if (key.startsWith("claims.")) rules.claimWindowDays else rules.ratingWindowDays
    return app.t(key, "days" to days)
}

@Composable
private fun ParcelCard(reference: String, parcel: CaredParcel, reload: () -> Unit) {
    val app = LocalApp.current
    var reporting by remember(parcel.key) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().testTag("parcel-${parcel.key}"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TruckGlyph(18.dp, Brand.muted)
            Spacer(Modifier.width(8.dp))
            val vendor = "⁨" + (parcel.vendorName ?: "—") + "⁩"
            Text(
                parcel.destinationLabel?.let { app.t("delivery.parcelFromTo", "vendor" to vendor, "label" to "⁨$it⁩") }
                    ?: app.t("delivery.parcelFrom", "vendor" to vendor),
                style = inter(14.sp, 600, Brand.ink),
                modifier = Modifier.weight(1f),
            )
            parcel.arrivedAt?.let {
                Spacer(Modifier.width(8.dp))
                Text(app.t("delivery.arrivedOn", "date" to shopDate(it, app.language)), style = inter(12.sp, 400, Brand.muted))
            }
        }
        val ratingsOn = app.isOn("deliveryRatings")
        if (ratingsOn || parcel.rating != null) RateDelivery(reference, parcel, readOnly = !ratingsOn, reload)
        parcel.claim?.let { ClaimState(it) }
        if (app.isOn("damageClaims")) {
            when {
                reporting -> ReportDamage(reference, parcel, done = { reporting = false }, reload)
                parcel.claimRefusal == null -> OutlineButton(app.t("claims.report"), Modifier.testTag("claim-report-${parcel.key}")) { reporting = true }
                ParcelCare.saysRefusal(parcel) -> Text(refusalWords(app, parcel.claimRefusal), style = inter(13.sp, 400, Brand.muted))
            }
        }
    }
}

/** Stars in a row, the given number filled; for the eye, the figure said beside it. */
@Composable
private fun StarsRow(rating: Int, size: Int) {
    val app = LocalApp.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(1.dp),
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = app.t("review.outOf", "value" to rating) },
    ) {
        for (i in 1..app.reference.rules.account.ratingMax) Star(if (i <= rating) 1f else 0f, size.dp)
    }
}

/**
 * The delivery rated on its three parts — speed, the package's condition and
 * the courier's conduct (3.4.4) — and the overall they average to, with a
 * comment; a rating already given opens with its parts, and one from before
 * the parts with each at its one figure. Read only once the window has closed
 * or ratings are switched off.
 */
@Composable
private fun RateDelivery(reference: String, parcel: CaredParcel, readOnly: Boolean, reload: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val rules = app.reference.rules
    val given = parcel.rating
    val parts = remember(parcel.key, given) {
        mutableStateMapOf<String, Int>().apply {
            if (given != null) {
                put("speed", given.speed ?: given.rating)
                put("condition", given.condition ?: given.rating)
                put("conduct", given.conduct ?: given.rating)
            }
        }
    }
    var comment by remember(parcel.key, given) { mutableStateOf(given?.comment.orEmpty()) }
    var tried by remember(parcel.key) { mutableStateOf(false) }
    var sending by remember(parcel.key) { mutableStateOf(false) }
    val state = parcel.ratingState
    if (!state.allowed || readOnly) {
        if (given != null) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(app.t("delivery.yourRating"), style = inter(13.sp, 400, Brand.body))
                    Spacer(Modifier.width(6.dp))
                    StarsRow(given.rating, 13)
                }
                if (given.speed != null && given.condition != null && given.conduct != null) {
                    for ((part, value) in listOf("speed" to given.speed, "condition" to given.condition, "conduct" to given.conduct)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(app.t(ParcelCare.partLabel(part)), style = inter(12.sp, 400, Brand.muted))
                            Spacer(Modifier.width(6.dp))
                            StarsRow(value, 11)
                        }
                    }
                }
            }
        } else if (!state.allowed && state.reason == "delivery.ratingClosed") {
            Text(refusalWords(app, "delivery.ratingClosed"), style = inter(13.sp, 400, Brand.muted))
        }
        return
    }
    val complete = ParcelCare.PARTS.all { (parts[it] ?: 0) > 0 }
    val tooLong = comment.length > rules.orders.maxDeliveryComment
    Column(Modifier.testTag("rate-${parcel.key}"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(app.t("delivery.rateLegend"), style = inter(14.sp, 600, Brand.ink))
        Text(app.t("delivery.rateNote"), style = inter(13.sp, 400, Brand.muted))
        for (part in ParcelCare.PARTS) {
            val label = app.t(ParcelCare.partLabel(part))
            Column {
                Text(label, style = inter(13.sp, 600, Brand.navy))
                Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    for (star in 1..rules.account.ratingMax) {
                        val chosen = parts[part] ?: 0
                        Box(
                            Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
                                .selectable(chosen == star, role = Role.RadioButton) { parts[part] = star }
                                .semantics { contentDescription = "$label: " + if (star == 1) app.t("review.starsOne") else app.t("review.stars", "count" to star) }
                                .testTag("rate-$part-$star"),
                            contentAlignment = Alignment.Center,
                        ) { Star(if (star <= chosen) 1f else 0f, 26.dp) }
                    }
                }
            }
        }
        if (complete) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(app.t("delivery.overall"), style = inter(13.sp, 600, Brand.navy))
                Spacer(Modifier.width(6.dp))
                StarsRow(ParcelCare.overall(parts["speed"]!!, parts["condition"]!!, parts["conduct"]!!), 13)
            }
        } else if (tried) {
            Text(app.t("delivery.rateEveryPart"), style = inter(13.sp, 500, Brand.danger), modifier = Modifier.testTag("rate-problem"))
        }
        LabeledField(
            app.t("delivery.commentLabel"), comment, { comment = it },
            placeholder = app.t("delivery.commentPlaceholder"),
            problem = if (tooLong) app.t("ios.tooLong", "max" to rules.orders.maxDeliveryComment) else null,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            NavyButton(app.t("delivery.save"), Modifier.testTag("rate-save-${parcel.key}"), enabled = !sending) {
                tried = true
                if (!complete || tooLong) return@NavyButton
                sending = true
                scope.launch {
                    try {
                        app.client.call(
                            AfterSalesApi.rateDelivery,
                            AfterSalesApi.RateParcel(
                                reference, parcel.key, parts["speed"]!!, parts["condition"]!!, parts["conduct"]!!,
                                comment.trim().ifEmpty { null },
                            ),
                        )
                        app.toast(app.t("delivery.saved", "days" to rules.orders.ratingWindowDays))
                        reload()
                    } catch (failure: Throwable) {
                        if (failure is CancellationException) throw failure
                        app.toast(refusalWords(app, failure.asApiError().sayKey))
                    }
                    sending = false
                }
            }
            if (given != null) state.closesAt?.let {
                Text(app.t("delivery.openUntil", "date" to shopDate(it, app.language)), style = inter(12.sp, 400, Brand.muted))
            }
        }
    }
}

/** Where a damage report stands: under review, accepted with what was awarded, or declined with NetLet's note. */
@Composable
private fun ClaimState(claim: CaredParcel.Claim) {
    val app = LocalApp.current
    val accepted = claim.status == "accepted"
    val rejected = claim.status == "rejected"
    val (fill, ink) = when {
        accepted -> Brand.successFill to Brand.success
        rejected -> Color(0xFFFBE9E7) to Brand.danger
        else -> Color(0xFFFFF4DB) to Color(0xFF6E4400)
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.testTag("claim-state")) {
        Text(
            when {
                accepted -> app.t("claims.statusAccepted", "amount" to app.money(claim.awardedAmount ?: claim.claimedAmount))
                rejected -> app.t("claims.statusRejected")
                else -> app.t("claims.statusOpen")
            },
            style = inter(12.sp, 600, ink),
            modifier = Modifier.clip(RoundedCornerShape(50)).background(fill).padding(horizontal = 10.dp, vertical = 4.dp),
        )
        claim.decisionNote?.takeIf { it.isNotBlank() }?.let { Text("⁨$it⁩", style = inter(13.sp, 400, Brand.body)) }
    }
}

/**
 * Damage in transit reported: which items, how much (at most what they were
 * sold for, blank claiming all of it), what happened and a link to a photo.
 * Each problem is said under its box with the press, the web's rule.
 */
@Composable
private fun ReportDamage(reference: String, parcel: CaredParcel, done: () -> Unit, reload: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val rules = app.reference.rules.orders
    val chosen = remember(parcel.key) { mutableStateMapOf<Int, Boolean>().apply { if (parcel.lines.size == 1) put(parcel.lines[0].lineId, true) } }
    var amount by remember(parcel.key) { mutableStateOf("") }
    var description by remember(parcel.key) { mutableStateOf("") }
    var evidence by remember(parcel.key) { mutableStateOf("") }
    var tried by remember(parcel.key) { mutableStateOf(false) }
    var sending by remember(parcel.key) { mutableStateOf(false) }
    val ids = chosen.filterValues { it }.keys
    val ceiling = parcel.ceiling(ids)
    val problems = if (tried) ParcelCare.claimProblems(ids, amount, ceiling, description, evidence) else emptyMap()
    val tooLong = description.length > rules.maxClaimDescription
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Brand.tint).padding(12.dp).testTag("claim-form-${parcel.key}"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(app.t("claims.reportHeading"), style = inter(15.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        Text(app.t("claims.reportNote"), style = inter(13.sp, 400, Brand.body))
        Text(app.t("claims.whichItems"), style = inter(14.sp, 600, Brand.ink))
        for (line in parcel.lines) {
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                ChoiceCircle(if (chosen[line.lineId] == true) Chosen.ALL else Chosen.NONE, line.productTitle) { chosen[line.lineId] = it }
                Spacer(Modifier.width(8.dp))
                Text(
                    line.productTitle,
                    style = inter(14.sp, 400, Brand.ink),
                    // The words choose it too, for a thumb; the circle, named for the item, is the one control a screen reader meets.
                    modifier = Modifier.weight(1f).clickable { chosen[line.lineId] = chosen[line.lineId] != true }.clearAndSetSemantics { },
                )
                Text(app.money(line.lineTotal), style = inter(13.sp, 600, Brand.navy))
            }
        }
        problems["lines"]?.let { Text(app.t(it), style = inter(13.sp, 500, Brand.danger)) }
        LabeledField(
            app.t("claims.amountLabel"), amount, { amount = it.take(16) },
            keyboard = KeyboardType.Decimal, ltr = true,
            placeholder = ceiling.amount,
            problem = problems["amount"]?.let { app.t(it) },
        )
        Text(app.t("claims.amountHint", "amount" to app.money(ceiling)), style = inter(12.sp, 400, Brand.muted))
        MessageBox(
            app.t("claims.descriptionLabel"), description, { description = it },
            problems["description"]?.let { app.t(it) } ?: if (tooLong) app.t("ios.tooLong", "max" to rules.maxClaimDescription) else null,
        )
        LabeledField(
            app.t("claims.evidenceLabel"), evidence, { evidence = it.take(2000) },
            keyboard = KeyboardType.Uri, ltr = true, placeholder = "https://",
            problem = problems["evidence"]?.let { app.t(it) },
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            NavyButton(app.t("claims.submit"), Modifier.testTag("claim-send-${parcel.key}"), enabled = !sending) {
                tried = true
                if (ParcelCare.claimProblems(ids, amount, ceiling, description, evidence).isNotEmpty() || tooLong) return@NavyButton
                sending = true
                scope.launch {
                    try {
                        val sent = ClaimWords.award(amount, ceiling).first ?: ceiling.amount
                        val link = evidence.trim().ifEmpty { null }
                        app.client.call(
                            AfterSalesApi.claimDamage,
                            AfterSalesApi.FileClaim(reference, parcel.lines.map { it.lineId }.filter { it in ids }, sent, description.trim(), link),
                        )
                        app.toast(app.t("claims.filed", "days" to rules.claimWindowDays))
                        done()
                        reload()
                    } catch (failure: Throwable) {
                        if (failure is CancellationException) throw failure
                        app.toast(refusalWords(app, failure.asApiError().sayKey))
                    }
                    sending = false
                }
            }
            OutlineButton(app.t("claims.cancel"), onClick = done)
        }
    }
}
