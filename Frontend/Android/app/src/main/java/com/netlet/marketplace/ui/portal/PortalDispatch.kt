package com.netlet.marketplace.ui.portal

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.BoardParcel
import com.netlet.marketplace.model.DeliveryCompany
import com.netlet.marketplace.model.DeliveryScores
import com.netlet.marketplace.model.DispatchBoard
import com.netlet.marketplace.model.DispatchWords
import com.netlet.marketplace.model.HandoverAnswer
import com.netlet.marketplace.net.DispatchApi
import com.netlet.marketplace.net.StoreApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.shopDate
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.components.StarRow
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The dispatch board — the web's `/admin/dispatch` and the iPhone's
 * `PortalDispatchView`: every parcel, one seller's goods to one door, by where
 * it is. NetLet gives a parcel to a company; a company's people collect it
 * and hand it over, checking how the order is paid at the door. The board
 * asks again every 20 seconds while it is open, so a shopper paying online on
 * the driver's way shows without anybody pulling.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PortalDispatch(go: Go, scanFirst: Boolean = false) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val courier = app.seller?.kind == "courier"
    val mayAssign = app.sellerCan("delivery.assign", null)
    val mayMove = app.sellerCan("delivery.move", null)
    var tab by remember { mutableStateOf("waiting") }
    var board by remember { mutableStateOf<LoadState<DispatchBoard>>(LoadState.Loading) }
    var companies by remember { mutableStateOf<List<DeliveryCompany>>(emptyList()) }
    var scores by remember { mutableStateOf<DeliveryScores?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    // The check at the door, opened on one order (0086), or on none from its own address.
    var scanning by remember { mutableStateOf<Int?>(if (scanFirst) 0 else null) }

    suspend fun load() {
        try {
            scores = app.client.call(DispatchApi.scores)
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
        }
        if (mayAssign && companies.isEmpty()) {
            try {
                companies = app.client.call(StoreApi.deliveryCompanies)
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
            }
        }
        board = try {
            LoadState.Loaded(app.client.call(DispatchApi.board, DispatchApi.BoardState(tab)))
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            if (board is LoadState.Loaded) board else LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(tab, mayAssign) { load() }
    LaunchedEffect(tab) {
        while (true) {
            delay(20_000)
            if (busy == null) load()
        }
    }

    fun move(parcel: BoardParcel, to: String) {
        busy = parcel.id
        scope.launch {
            try {
                app.client.call(DispatchApi.move, DispatchApi.Move(parcel.orderId, parcel.key, to))
                app.toast(app.t("dispatch.moved"))
                load()
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
                app.toast(saveRefusal(app, failure))
            } finally { busy = null }
        }
    }

    fun assign(parcel: BoardParcel, courierId: Int?) {
        busy = parcel.id
        scope.launch {
            try {
                app.client.call(DispatchApi.assign, DispatchApi.assignment(parcel.orderId, parcel.key, courierId))
                app.toast(app.t("dispatch.assigned"))
                load()
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
                app.toast(saveRefusal(app, failure))
            } finally { busy = null }
        }
    }

    PortalFrame(go, app.t("admin.dispatch"), app.t("admin.dispatchNote")) {
        // A driver shares where they are from here, by choice, every time.
        if (courier) item(key = "share") { ShareLocationCard() }
        if (scanning != null) {
            item(key = "scan") { HandoverCard(scanning?.takeIf { it > 0 }, onClose = { scanning = null }) { scope.launch { load() } } }
        }
        item(key = "tabs") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DispatchWords.TABS.forEach { (value, key) -> Chip(app.t(key), tab == value) { tab = value } }
            }
        }
        when (val state = board) {
            is LoadState.Loaded -> {
                if (state.data.parcels.isEmpty()) {
                    item(key = "none") {
                        Text(app.t(if (courier) "dispatch.noneCourier" else "dispatch.none"), style = inter(15.sp, 500, Brand.body), modifier = PortalCard.padding(18.dp).fillMaxWidth())
                    }
                } else {
                    state.data.parcels.forEach { parcel ->
                        item(key = "parcel-${parcel.id}") {
                            ParcelCard(parcel, companies, mayAssign, mayMove, busy == parcel.id, { courierId -> assign(parcel, courierId) }, { to -> move(parcel, to) }) {
                                scanning = parcel.orderId
                            }
                        }
                    }
                }
                // The board reads at most this many orders with work of the tab's kind, and says so.
                if (state.data.truncated) item(key = "truncated") {
                    StoreNotice(app.t("dispatch.truncated", "count" to DispatchWords.ORDER_CEILING.toString()), warning = false)
                }
            }
            is LoadState.Failed -> item { LoadFailed(state.error) { scope.launch { load() } } }
            else -> item { Skeleton(Modifier.fillMaxWidth().height(160.dp)) }
        }
        item(key = "scores-title") {
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(app.t("delivery.scoresHeading"), style = inter(17.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
                Text(app.t("delivery.scoresNote"), style = inter(13.sp, 400, Brand.muted))
            }
        }
        scores?.let { found ->
            if (found.scores.isEmpty()) {
                item(key = "no-scores") { Text(app.t("delivery.noScores"), style = inter(14.sp, 400, Brand.body), modifier = PortalCard.padding(16.dp).fillMaxWidth()) }
            } else {
                found.scores.forEachIndexed { index, score -> item(key = "score-$index") { ScoreCard(score) } }
                val comments = found.recent.filter { !it.comment.isNullOrBlank() }
                if (comments.isNotEmpty()) {
                    item(key = "recent-title") { Text(app.t("delivery.recentHeading"), style = inter(14.sp, 700, Brand.navy)) }
                    comments.forEachIndexed { index, row ->
                        item(key = "recent-$index") {
                            Column(PortalCard.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    StarRow(row.rating.toDouble(), 0, figures = false)
                                    Text(listOfNotNull(shopDate(row.createdAt, app.language), row.vendorName?.let { "⁨$it⁩" }).joinToString(" · "), style = inter(12.sp, 400, Brand.muted))
                                }
                                Text("⁨${row.comment.orEmpty()}⁩", style = inter(13.sp, 400, Brand.ink))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** One parcel: the order, the seller and where it goes, how it is paid, its vehicle, what is in it, and what this person may do with it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ParcelCard(
    parcel: BoardParcel,
    companies: List<DeliveryCompany>,
    mayAssign: Boolean,
    mayMove: Boolean,
    busy: Boolean,
    assign: (Int?) -> Unit,
    move: (String) -> Unit,
    scan: () -> Unit,
) {
    val app = LocalApp.current
    val context = LocalContext.current
    val address = parcel.destination ?: parcel.orderAddress
    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(latin(parcel.reference), style = inter(14.sp, 700, Brand.navy))
                Text(
                    app.t(
                        "dispatch.parcelOf",
                        "seller" to "⁨${parcel.vendorName ?: "—"}⁩",
                        "where" to (parcel.destination?.label?.let { "⁨$it⁩" } ?: app.t("dispatch.toOrderAddress")),
                    ),
                    style = inter(13.sp, 400, Brand.body),
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                // Members are first in line, and the board says so.
                if (parcel.member == true && parcel.state != "delivered") StatusPill(app.t("membership.priority"), "navy")
                // A fast parcel (3.2.5): the shopper paid for its own trip, and it goes first.
                if (parcel.fast == true && parcel.state != "delivered") StatusPill(app.t("dispatch.fastParcel"), "warning")
                StatusPill(if (parcel.items == 1) app.t("dispatch.itemsOne") else app.t("dispatch.items", "count" to parcel.items.toString()), "neutral")
            }
        }
        if (address.line.isNotEmpty()) Text("⁨${address.line}⁩", style = inter(13.sp, 400, Brand.ink))
        address.pin?.let { pin ->
            Text(
                app.t("pin.openInMaps"), style = inter(13.sp, 600, Brand.navy),
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${pin.lat},${pin.lng}?q=${pin.lat},${pin.lng}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }.semantics { role = Role.Button }.padding(vertical = 4.dp),
            )
        }
        // NetLet's shelf: the driver collects from the centre, not the seller.
        parcel.collectFrom?.let { from ->
            Text("${app.t("fulfilment.collectFrom")} ⁨${from.name}⁩ · ⁨${from.addressLine}⁩", style = inter(13.sp, 400, Brand.body))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            StatusPill(
                parcel.vehicle?.let { app.t("dispatch.vehicle", "vehicle" to app.t(DispatchWords.vehicleKey(it))) } ?: app.t("dispatch.vehicleUnknown"),
                if (parcel.vehicle == null) "warning" else "navy",
            )
            // Paid online instead (0086): nothing to collect, said in green.
            val paid = parcel.paidOnline
            if (paid != null) {
                StatusPill(app.t("dispatch.paidOnline", "method" to app.t(DispatchWords.onlineMethodKey(paid.method))), "good")
            } else if (parcel.paymentMethod == "cod") {
                StatusPill(
                    if (parcel.paymentCollectedAt != null) app.t("dispatch.cashPaid") else app.t("dispatch.collectCash", "amount" to shownAmount(app, parcel.orderTotal)),
                    if (parcel.paymentCollectedAt != null) "good" else "warning",
                )
            }
            if (!mayAssign || parcel.selfDelivered == true) {
                Text(
                    when {
                        parcel.selfDelivered == true -> app.t("dispatch.storeDelivers")
                        parcel.courierName != null -> app.t("dispatch.assignedTo", "name" to "⁨${parcel.courierName}⁩")
                        else -> app.t("dispatch.unassigned")
                    },
                    style = inter(12.sp, 400, Brand.muted),
                )
            }
        }
        parcel.lines.forEach { line ->
            Text("${latin("${line.quantity} ×")} ⁨${line.productTitle}⁩", style = inter(13.sp, 400, Brand.body))
        }
        // Not NetLet's to give out when the store carries it itself (3.3.13).
        val assignable = mayAssign && parcel.selfDelivered != true
        val doorCheck = parcel.state == "shipped" && mayMove
        if (assignable || parcel.courierMoves.isNotEmpty() || doorCheck) {
            HorizontalDivider(color = Brand.cardLine)
            if (assignable) {
                val options = listOf<Pair<Int?, String>>(null to app.t("dispatch.unassigned")) +
                    companies.filter { it.status == "active" || it.id == parcel.courierId }.map { company ->
                        company.id to "⁨${if (app.language.isRightToLeft) company.nameAr?.takeIf(String::isNotBlank) ?: company.name else company.name}⁩"
                    }
                MenuChoice(
                    parcel.courierName?.let { "⁨$it⁩" } ?: app.t("dispatch.unassigned"),
                    app.t("dispatch.assign", "parcel" to parcel.reference), options,
                ) { if (!busy) assign(it) }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // On the way: the shopper's code at the door (0086).
                if (doorCheck) OutlineButton(app.t("dispatch.scanAtDoor"), onClick = scan)
                parcel.courierMoves.forEach { state ->
                    NavyButton(app.t(if (state == "shipped") "dispatch.collect" else "dispatch.handOver"), enabled = !busy) { move(state) }
                }
            }
        }
    }
}

@Composable
private fun ScoreCard(score: DeliveryScores.Score) {
    val app = LocalApp.current
    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(score.courierName?.let { "⁨$it⁩" } ?: app.t("delivery.sellerCarried"), style = inter(14.sp, 600, Brand.navy))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StarRow(score.average, 0, figures = false)
            Text(
                app.t(
                    if (score.count == 1) "delivery.scoreLineOne" else "delivery.scoreLine",
                    "average" to String.format(java.util.Locale.ROOT, "%.1f", score.average), "count" to score.count.toString(),
                ),
                style = inter(13.sp, 400, Brand.body),
            )
        }
        // The three parts (3.4.4), from the ratings that gave them.
        score.parts?.takeIf { it.any }?.let { parts ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Part(app.t("delivery.partSpeed"), parts.speed, Modifier.weight(1f))
                Part(app.t("delivery.partCondition"), parts.condition, Modifier.weight(1f))
                Part(app.t("delivery.partConduct"), parts.conduct, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Part(label: String, value: Double?, modifier: Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = inter(12.sp, 400, Brand.muted))
        Text(latin(value?.let { String.format(java.util.Locale.ROOT, "%.1f", it) } ?: "—"), style = inter(13.sp, 700, Brand.navy))
    }
}

/**
 * The driver's check at the door (0086) — the web's `/admin/dispatch/scan`:
 * the shopper's QR read by the camera (`LocalQrCamera`), or the eight
 * characters under it typed against an order on the way, to see how it is paid
 * and hand it over. Paid online is one step; cash is two, "Cash received, hand
 * over" once the money is in hand. The camera opens only on a press, which is
 * when the permission is asked; a phone with no camera is told its own camera
 * app opens the QR's address, as the web's page says where it cannot read one.
 */
@Composable
private fun HandoverCard(orderId: Int?, onClose: () -> Unit, handedOver: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var orders by remember { mutableStateOf<List<Pair<Int, String>>>(emptyList()) }
    var chosen by remember(orderId) { mutableStateOf(orderId) }
    var code by remember { mutableStateOf("") }
    var codeProblem by remember { mutableStateOf<String?>(null) }
    var asked by remember { mutableStateOf<DispatchApi.Handover?>(null) }
    var checking by remember { mutableStateOf(false) }
    var answer by remember { mutableStateOf<HandoverAnswer?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val hasCamera = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
    var cameraOn by remember { mutableStateOf(false) }
    var cameraRefused by remember { mutableStateOf(false) }
    var cameraGone by remember { mutableStateOf(false) }
    var notNetLet by remember { mutableStateOf(false) }
    val askCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) cameraOn = true else cameraRefused = true
    }

    LaunchedEffect(Unit) {
        try {
            val board = app.client.call(DispatchApi.board, DispatchApi.BoardState("transit"))
            orders = board.parcels.distinctBy { it.orderId }.map { parcel ->
                parcel.orderId to (parcel.orderAddress.contactName?.let { "${latin(parcel.reference)} · ⁨$it⁩" } ?: latin(parcel.reference))
            }
        } catch (failed: Throwable) {
            if (failed is CancellationException) throw failed
        }
    }

    fun ask(question: DispatchApi.Handover) {
        asked = question
        failure = null
        checking = true
        scope.launch {
            try {
                val got = app.client.call(DispatchApi.handover, question)
                answer = got
                if (got.done) handedOver()
            } catch (failed: Throwable) {
                if (failed is CancellationException) throw failed
                failure = failed.asApiError().sayKey
            } finally { checking = false }
        }
    }

    fun reset() {
        answer = null; failure = null; asked = null; code = ""; notNetLet = false
    }

    fun openCamera() {
        cameraRefused = false
        notNetLet = false
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) cameraOn = true
        else askCamera.launch(Manifest.permission.CAMERA)
    }

    val camera = LocalQrCamera.current

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.surface).border(1.dp, Brand.cardLine, RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(app.t("dispatch.scanTitle"), style = inter(17.sp, 700, Brand.navy), modifier = Modifier.weight(1f).semantics { heading() })
            OutlineButton(app.t("common.close"), onClick = onClose)
        }
        Text(app.t("dispatch.scanNote"), style = inter(14.sp, 400, Brand.body))
        if (checking) StoreNotice(app.t("dispatch.scanChecking"), warning = false)
        failure?.let { key ->
            Text(app.t(key), style = inter(14.sp, 600, Brand.danger))
            OutlineButton(app.t("dispatch.scanAgain")) { reset() }
        }
        val got = answer
        if (got != null) {
            AnswerCard(got, checking, cashIn = { asked?.let { ask(it.copy(cashReceived = true)) } }, again = { reset() })
        } else {
            Text(app.t("dispatch.scanCameraTitle"), style = inter(15.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
            if (hasCamera && !cameraGone) {
                Text(app.t("dispatch.scanCameraNote"), style = inter(13.sp, 400, Brand.body))
                when {
                    cameraOn -> {
                        camera(
                            Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(14.dp)).background(Brand.ink)
                                .semantics { contentDescription = app.t("dispatch.scanCameraTitle") },
                            { text ->
                                val token = DispatchWords.tokenFromScan(text)
                                if (token == null) notNetLet = true
                                else if (!checking) {
                                    cameraOn = false
                                    notNetLet = false
                                    ask(DispatchApi.Handover(token = token))
                                }
                            },
                            { cameraOn = false; cameraGone = true },
                        )
                        if (notNetLet) Text(app.t("dispatch.scanNotNetLet"), style = inter(14.sp, 600, Brand.danger))
                        OutlineButton(app.t("dispatch.scanStopCamera")) { cameraOn = false; notNetLet = false }
                    }
                    else -> {
                        if (cameraRefused) StoreNotice(app.t("dispatch.scanCameraRefused"), warning = true)
                        NavyButton(app.t("dispatch.scanOpenCamera"), enabled = !checking) { openCamera() }
                    }
                }
            } else {
                Text(app.t("dispatch.scanPhoneCamera"), style = inter(13.sp, 400, Brand.body))
            }
            Text(app.t("dispatch.scanCodeTitle"), style = inter(15.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
            Text(app.t("dispatch.scanCodeNote"), style = inter(13.sp, 400, Brand.body))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(app.t("dispatch.scanOrder"), style = inter(14.sp, 600, Brand.ink))
                MenuChoice(orders.firstOrNull { it.first == chosen }?.second ?: app.t("dispatch.scanChooseOrder"), app.t("dispatch.scanOrder"), orders) { chosen = it }
            }
            LabeledField(
                label = app.t("dispatch.scanCode"), value = code, onChange = { code = it.take(12); codeProblem = null },
                placeholder = "ABCD EFGH", ltr = true, problem = codeProblem?.let(app::t),
            )
            NavyButton(app.t("dispatch.scanCheck"), enabled = !checking) {
                val id = chosen
                when {
                    id == null -> codeProblem = "dispatch.scanChooseOrder"
                    DispatchWords.normalise(code) == null -> codeProblem = "dispatch.scanCodeLength"
                    else -> ask(DispatchApi.Handover(orderId = id, code = code))
                }
            }
        }
    }
}

/** What the check answered: amber for cash still to take, green once handed over. */
@Composable
private fun AnswerCard(answer: HandoverAnswer, busy: Boolean, cashIn: () -> Unit, again: () -> Unit) {
    val app = LocalApp.current
    val cash = answer.payment.kind == "cash"
    val waiting = cash && !answer.done
    val collect = shownAmount(app, answer.payment.collect ?: "0.000")
    val ink = if (waiting) Brand.ink else Brand.success
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (waiting) Brand.tint else Brand.successFill)
            .border(2.dp, if (waiting) Brand.cardLine else Brand.success.copy(alpha = 0.35f), RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            when (answer.payment.kind) {
                "online" -> app.t("dispatch.scanPaidOnline", "method" to app.t(DispatchWords.onlineMethodKey(answer.payment.method)))
                "cash" -> if (answer.done) app.t("dispatch.scanCashTaken", "amount" to collect) else app.t("dispatch.scanCollect", "amount" to collect)
                else -> app.t("dispatch.scanNothingOwed")
            },
            style = inter(20.sp, 800, ink), modifier = Modifier.semantics { heading() },
        )
        Text(
            listOfNotNull(latin(answer.reference), answer.contactName?.let { "⁨$it⁩" }, app.t("dispatch.scanParcels", "count" to answer.parcels.size.toString())).joinToString(" · "),
            style = inter(13.sp, 400, ink),
        )
        if (waiting) {
            Text(app.t("dispatch.scanCollectNote"), style = inter(13.sp, 400, ink))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NavyButton(app.t("dispatch.scanCashIn"), enabled = !busy, onClick = cashIn)
                OutlineButton(app.t("dispatch.scanAnother"), onClick = again)
            }
        } else {
            Text(app.t("dispatch.scanHandedOver"), style = inter(13.sp, 600, ink))
            if (answer.payment.kind == "online" && answer.payment.test == true) Text(app.t("dispatch.scanTestPaid"), style = inter(12.sp, 400, Brand.muted))
            OutlineButton(app.t("dispatch.scanAnother"), onClick = again)
        }
    }
}
