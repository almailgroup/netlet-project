package com.netlet.marketplace.ui.portal

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.model.Fulfilment
import com.netlet.marketplace.model.FulfilmentCentre
import com.netlet.marketplace.model.FulfilmentPage
import com.netlet.marketplace.model.HeldVariant
import com.netlet.marketplace.model.InboundShipment
import com.netlet.marketplace.model.PackingCharge
import com.netlet.marketplace.model.PickList
import com.netlet.marketplace.model.SendableVariant
import com.netlet.marketplace.model.UploadPlan
import com.netlet.marketplace.net.DeskApi
import com.netlet.marketplace.net.FulfilmentApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.countText
import com.netlet.marketplace.ui.account.shopDate
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.rememberOwnState
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A draft line on a shipment: the option, and the units typed for it. */
private data class Draft(val variantId: Int, val label: String, val quantity: String)

/** What a question asks before an act that moves stock or money. */
private data class Ask(val title: String, val body: String, val confirm: String, val cancel: String? = null, val act: () -> Unit)

/**
 * Fulfilled by NetLet — the web's `/admin/fulfilment` and the iPhone's
 * `PortalFulfilmentView`: two desks on one page. A store announces stock to a
 * centre and sees what NetLet holds of theirs, its shipments and what packing
 * cost; NetLet picks and packs, counts shipments in, sends stock back and
 * runs its centres. Only NetLet counts NetLet's shelf.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PortalFulfilment(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val operates = app.sellerCan("fulfilment.operate", null)
    val maxLines = app.reference.portal.inboundMaxLines
    val maxUnits = app.reference.portal.inboundMaxUnits

    var open by rememberOwnState<Boolean?>("PortalFulfilment.open") { null }
    var centres by rememberOwnState<List<FulfilmentCentre>?>("PortalFulfilment.centres") { null }
    var picks by rememberOwnState<PickList?>("PortalFulfilment.picks") { null }
    var shipmentStatus by rememberOwnState<String?>("PortalFulfilment.shipmentStatus") { null }
    var shipmentPage by rememberOwnState("PortalFulfilment.shipmentPage") { 1 }
    var shipments by rememberOwnState<FulfilmentPage<InboundShipment>?>("PortalFulfilment.shipments") { null }
    var heldPage by rememberOwnState("PortalFulfilment.heldPage") { 1 }
    var held by rememberOwnState<FulfilmentPage<HeldVariant>?>("PortalFulfilment.held") { null }
    var chargePage by rememberOwnState("PortalFulfilment.chargePage") { 1 }
    var charges by rememberOwnState<FulfilmentPage<PackingCharge>?>("PortalFulfilment.charges") { null }
    var busy by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf<Ask?>(null) }

    // A store's shipment being written.
    var centreId by remember { mutableStateOf<Int?>(null) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<SendableVariant>>(emptyList()) }
    var lines by remember { mutableStateOf<List<Draft>>(emptyList()) }
    var note by remember { mutableStateOf("") }
    var announceTried by remember { mutableStateOf(false) }

    // NetLet's centre being opened, and its rates being typed.
    var centreName by remember { mutableStateOf("") }
    var governorate by remember { mutableStateOf(app.kuwait.governorates.firstOrNull()?.id ?: "capital") }
    var centreAddress by remember { mutableStateOf("") }
    var centreTried by remember { mutableStateOf(false) }
    val rates = remember { mutableStateMapOf<Int, String>() }

    suspend fun <T> quietly(call: suspend () -> T): T? = try { call() } catch (failure: Throwable) {
        if (failure is CancellationException) throw failure
        null
    }
    suspend fun loadShipments() { shipments = quietly { app.client.call(FulfilmentApi.shipments, FulfilmentApi.ShipmentFilter(shipmentStatus, shipmentPage)) } ?: shipments ?: FulfilmentPage() }
    suspend fun loadHeld() { held = quietly { app.client.call(FulfilmentApi.held, DeskApi.PageOnly(heldPage)) } ?: held ?: FulfilmentPage() }
    suspend fun loadCharges() { charges = quietly { app.client.call(FulfilmentApi.charges, DeskApi.PageOnly(chargePage)) } ?: charges ?: FulfilmentPage() }
    suspend fun loadAll() {
        if (operates) {
            picks = quietly { app.client.call(FulfilmentApi.pickList) } ?: picks ?: PickList()
            centres = quietly { app.client.call(FulfilmentApi.centres) } ?: centres ?: emptyList()
        } else {
            open = quietly { app.client.call(FulfilmentApi.open) } ?: open ?: false
            if (open == true) centres = quietly { app.client.call(FulfilmentApi.centres) }?.filter { it.active } ?: centres ?: emptyList()
        }
        loadShipments()
        loadHeld()
        loadCharges()
    }
    // NetLet's desk opens on what waits to be counted in; a store's on all of its shipments.
    LaunchedEffect(operates) {
        shipmentStatus = if (operates) "announced" else null
        loadAll()
    }
    LaunchedEffect(shipmentStatus, shipmentPage) { if (shipments != null) loadShipments() }
    LaunchedEffect(heldPage) { if (held != null) loadHeld() }
    LaunchedEffect(chargePage) { if (charges != null) loadCharges() }
    // The options a store could send, searched once typing pauses.
    LaunchedEffect(query, open) {
        if (operates || open != true) return@LaunchedEffect
        delay(250)
        results = quietly { app.client.call(FulfilmentApi.sendable, FulfilmentApi.VariantSearch(query.trim())) } ?: results
    }

    fun act(done: (Any?) -> String?, work: suspend () -> Any?) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val answer = work()
                done(answer)?.let(app::toast)
                loadAll()
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
                app.toast(saveRefusal(app, failure))
            } finally { busy = false }
        }
    }

    PortalFrame(go, app.t("fulfilment.title"), app.t(if (operates) "fulfilment.operatorNote" else "fulfilment.sellerNote")) {
        if (operates) {
            pickSection(app, picks, busy) { order ->
                act({ answer -> app.t("fulfilment.packedToast", "count" to ((answer as? com.netlet.marketplace.model.Packed)?.packed ?: 0).toString()) }) {
                    app.client.call(FulfilmentApi.markPacked, FulfilmentApi.OrderCentre(order.orderId, order.centreId))
                }
            }
        } else {
            item(key = "announce") {
                when (open) {
                    null -> Skeleton(Modifier.fillMaxWidth().height(120.dp))
                    false -> EmptyCard(app.t("fulfilment.notOpen"))
                    true -> {
                        val active = centres.orEmpty()
                        val chosen = centreId ?: active.firstOrNull()?.id
                        val parsed = lines.map { it.variantId to (UploadPlan.figure(it.quantity).trim().toIntOrNull() ?: 0) }
                        val problem = Fulfilment.inboundProblem(parsed, maxLines, maxUnits)
                        Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(app.t("fulfilment.sendTitle"), style = inter(16.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
                            Text(app.t("fulfilment.sendNote"), style = inter(13.sp, 400, Brand.body))
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(app.t("fulfilment.centre"), style = inter(14.sp, 600, Brand.ink))
                                MenuChoice(active.firstOrNull { it.id == chosen }?.name ?: app.t("fulfilment.centre"), app.t("fulfilment.centre"), active.map { it.id to it.name }) { centreId = it }
                            }
                            LabeledField(label = app.t("fulfilment.findVariant"), value = query, onChange = { query = it.take(120) })
                            results.forEach { variant ->
                                val blocked = Fulfilment.blocked(variant, chosen)
                                val added = lines.any { it.variantId == variant.variantId }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text("⁨${variant.label}⁩", style = inter(13.sp, 600, Brand.navy))
                                        val facts = listOfNotNull(
                                            variant.sku?.let(::latin),
                                            app.t(if (variant.centreId != null) "fulfilment.alreadyHeld" else "fulfilment.yourShelf", "count" to variant.stock.toString()),
                                            blocked?.let(app::t),
                                        )
                                        Text(facts.joinToString(" · "), style = inter(12.sp, 400, if (blocked != null) Brand.danger else Brand.muted))
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    OutlineButton(app.t(if (added) "fulfilment.added" else "fulfilment.add"), enabled = blocked == null && !added) {
                                        lines = lines + Draft(variant.variantId, variant.label, "1")
                                    }
                                }
                            }
                            if (lines.isNotEmpty()) {
                                Text(app.t("fulfilment.onThisShipment"), style = inter(14.sp, 700, Brand.navy))
                                lines.forEach { line ->
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("⁨${line.label}⁩", style = inter(13.sp, 400, Brand.ink), modifier = Modifier.weight(1f))
                                        NumberBox(line.quantity, app.t("fulfilment.sendingFor", "item" to line.label), "1") { typed ->
                                            lines = lines.map { if (it.variantId == line.variantId) it.copy(quantity = typed.take(6)) else it }
                                        }
                                        androidx.compose.material3.TextButton(
                                            onClick = { lines = lines.filterNot { it.variantId == line.variantId } },
                                            modifier = Modifier.width(48.dp).semantics { contentDescription = app.t("fulfilment.removeItem", "item" to line.label) },
                                        ) { Text("✕", style = inter(16.sp, 700, Brand.danger)) }
                                    }
                                }
                            }
                            if (announceTried && problem != null) {
                                Text(app.t(problem, "max" to countText(maxUnits)), style = inter(13.sp, 600, Brand.danger))
                            }
                            LabeledField(label = app.t("fulfilment.note"), value = note, onChange = { note = it.take(500) })
                            NavyButton(app.t("fulfilment.announce"), Modifier.fillMaxWidth(), enabled = !busy && chosen != null) {
                                announceTried = true
                                if (problem != null || chosen == null) return@NavyButton
                                val input = FulfilmentApi.Announce(chosen, parsed.map { FulfilmentApi.InboundLine(it.first, it.second) }, note.trim().ifEmpty { null })
                                act({ answer -> app.t("fulfilment.announced", "reference" to latin((answer as? com.netlet.marketplace.model.Announced)?.reference.orEmpty())) }) {
                                    val sent = app.client.call(FulfilmentApi.announce, input)
                                    lines = emptyList(); note = ""; announceTried = false
                                    sent
                                }
                            }
                        }
                    }
                }
            }
        }

        // Shipments: NetLet counts them in, a store follows them and can call one off while it is only announced.
        item(key = "shipments-title") { Heading(app.t(if (operates) "fulfilment.toReceive" else "fulfilment.yourShipments")) }
        item(key = "shipments-filter") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                (listOf<String?>(null) + Fulfilment.STATUSES).forEach { status ->
                    Chip(app.t(status?.let(Fulfilment::statusKey) ?: "support.filterAll"), shipmentStatus == status) {
                        shipmentStatus = status; shipmentPage = 1
                    }
                }
            }
        }
        val shipmentRows = shipments
        when {
            shipmentRows == null -> item(key = "shipments-loading") { Skeleton(Modifier.fillMaxWidth().height(100.dp)) }
            shipmentRows.rows.isEmpty() -> item(key = "shipments-none") { EmptyCard(app.t("fulfilment.noShipments")) }
            else -> {
                shipmentRows.rows.forEach { shipment ->
                    item(key = "shipment-${shipment.id}") {
                        ShipmentCard(app, shipment, operates, maxUnits, busy,
                            receive = { counts ->
                                ask = Ask(app.t("fulfilment.recordCountTitle", "reference" to latin(shipment.reference)), app.t("fulfilment.recordCountBody"), app.t("fulfilment.recordCount")) {
                                    act({ answer -> app.t("fulfilment.receivedToast", "count" to ((answer as? com.netlet.marketplace.model.Received)?.received ?: 0).toString()) }) {
                                        app.client.call(FulfilmentApi.receive, FulfilmentApi.Receipt(shipment.id, counts.map { FulfilmentApi.Count(it.first, it.second) }))
                                    }
                                }
                            },
                            cancel = {
                                // "Cancel" beside "Cancel this shipment" would read as the act itself.
                                ask = Ask(app.t("remove.shipmentTitle"), app.t("remove.shipmentBody"), app.t("fulfilment.cancelShipment"), cancel = app.t("admin.keepLine")) {
                                    act({ app.t("admin.saved") }) { app.client.call(FulfilmentApi.cancel, FulfilmentApi.Id(shipment.id)) }
                                }
                            },
                        )
                    }
                }
                item(key = "shipments-pager") { Pager(shipmentRows.page, shipmentRows.pageSize, shipmentRows.total) { shipmentPage = it } }
            }
        }

        // What NetLet holds: a store's own, or everybody's with the way to send it back.
        item(key = "held-title") { Heading(app.t(if (operates) "fulfilment.heldAll" else "fulfilment.heldYours")) }
        val heldRows = held
        when {
            heldRows == null -> item(key = "held-loading") { Skeleton(Modifier.fillMaxWidth().height(80.dp)) }
            heldRows.rows.isEmpty() -> item(key = "held-none") { EmptyCard(app.t("fulfilment.nothingHeld")) }
            else -> {
                heldRows.rows.forEach { row ->
                    item(key = "held-${row.variantId}") {
                        Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("⁨${row.label}⁩", style = inter(14.sp, 600, Brand.navy))
                            Text(listOfNotNull(row.sku?.let(::latin), if (operates) row.vendorName?.let { "⁨$it⁩" } else null, "⁨${row.centreName}⁩").joinToString(" · "), style = inter(12.sp, 400, Brand.muted))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(app.t("fulfilment.onShelf", "count" to row.stock.toString()), style = inter(13.sp, 700, Brand.navy), modifier = Modifier.weight(1f))
                                if (operates) OutlineButton(app.t("fulfilment.sendBack"), enabled = !busy) {
                                    ask = Ask(app.t("fulfilment.sendBackTitle", "item" to "⁨${row.label}⁩"), app.t("fulfilment.sendBackBody", "count" to row.stock.toString()), app.t("fulfilment.sendBack")) {
                                        act({ app.t("fulfilment.sentBackToast") }) { app.client.call(FulfilmentApi.returnToSeller, FulfilmentApi.VariantRef(row.variantId)) }
                                    }
                                }
                            }
                        }
                    }
                }
                item(key = "held-pager") { Pager(heldRows.page, heldRows.pageSize, heldRows.total) { heldPage = it } }
            }
        }

        // What packing cost: taken from the store's next payout.
        item(key = "charges-title") { Heading(app.t("fulfilment.chargesTitle"), app.t("fulfilment.chargesNote")) }
        val chargeRows = charges
        when {
            chargeRows == null -> item(key = "charges-loading") { Skeleton(Modifier.fillMaxWidth().height(80.dp)) }
            chargeRows.rows.isEmpty() -> item(key = "charges-none") { EmptyCard(app.t("fulfilment.noCharges")) }
            else -> {
                chargeRows.rows.forEach { row -> item(key = "charge-${row.id}") { ChargeCard(app, row, operates) } }
                item(key = "charges-pager") { Pager(chargeRows.page, chargeRows.pageSize, chargeRows.total) { chargePage = it } }
            }
        }

        if (operates) {
            item(key = "centres-title") { Heading(app.t("fulfilment.centres"), app.t("fulfilment.centresNote")) }
            val known = centres
            if (known != null && known.isEmpty()) item(key = "centres-none") { EmptyCard(app.t("fulfilment.noCentres")) }
            known.orEmpty().forEach { centre ->
                item(key = "centre-${centre.id}") {
                    val rate = rates[centre.id] ?: centre.packFeePerUnit.orEmpty()
                    // A rate's problem is said as it is typed, beside its Set.
                    val rateProblem = Fulfilment.rateProblem(rate)
                    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("⁨${centre.name}⁩", style = inter(15.sp, 600, Brand.navy))
                        Text("${zoneName(app, centre.governorate)} · ⁨${centre.addressLine}⁩", style = inter(12.sp, 400, Brand.muted))
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LabeledField(
                                label = app.t("fulfilment.packRateFor", "centre" to "⁨${centre.name}⁩"), value = rate, onChange = { rates[centre.id] = it.take(16) },
                                keyboard = KeyboardType.Decimal, placeholder = app.t("fulfilment.packRatePlaceholder"), problem = rateProblem?.let(app::t), ltr = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlineButton(app.t("fulfilment.setRate"), enabled = !busy) {
                                if (rateProblem != null) return@OutlineButton
                                act({ app.t("admin.saved") }) { app.client.call(FulfilmentApi.setPackRate, FulfilmentApi.packRate(centre.id, UploadPlan.figure(rate))) }
                            }
                        }
                        val label = app.t(if (centre.active) "fulfilment.closeCentre" else "fulfilment.reopenCentre")
                        val flip = { act({ app.t("admin.saved") }) { app.client.call(FulfilmentApi.setCentreActive, FulfilmentApi.ActiveFlag(centre.id, !centre.active)) } }
                        if (centre.active) DangerButton(label, enabled = !busy) { flip() } else OutlineButton(label, enabled = !busy) { flip() }
                    }
                }
            }
            item(key = "centre-new") {
                val nameProblem = if (centreName.isBlank()) "fulfilment.needCentreName" else null
                val addressProblem = if (centreAddress.isBlank()) "fulfilment.needCentreAddress" else null
                Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LabeledField(label = app.t("fulfilment.centreName"), value = centreName, onChange = { centreName = it.take(120) }, problem = if (centreTried) nameProblem?.let(app::t) else null)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(app.t("admin.governorate"), style = inter(14.sp, 600, Brand.ink))
                        MenuChoice(zoneName(app, governorate), app.t("admin.governorate"), app.kuwait.governorates.map { it.id to it.label(app.language) }) { governorate = it }
                    }
                    LabeledField(label = app.t("admin.addressLine"), value = centreAddress, onChange = { centreAddress = it.take(300) }, problem = if (centreTried) addressProblem?.let(app::t) else null)
                    NavyButton(app.t("fulfilment.openCentre"), Modifier.fillMaxWidth(), enabled = !busy) {
                        centreTried = true
                        if (nameProblem != null || addressProblem != null) return@NavyButton
                        val input = FulfilmentApi.NewCentre(centreName.trim(), governorate, centreAddress.trim())
                        act({ app.t("admin.saved") }) {
                            app.client.call(FulfilmentApi.createCentre, input)
                            centreName = ""; centreAddress = ""; centreTried = false
                        }
                    }
                }
            }
        }
    }

    ask?.let { question ->
        AskFirst(question.title, question.body, question.confirm, danger = true, onDismiss = { ask = null }, cancel = question.cancel) {
            ask = null
            question.act()
        }
    }
}

private fun LazyListScope.pickSection(app: AppModel, picks: PickList?, busy: Boolean, pack: (PickList.Order) -> Unit) {
    item(key = "pick-title") { Heading(app.t("fulfilment.pickTitle"), app.t("fulfilment.pickNote")) }
    when {
        picks == null -> item(key = "pick-loading") { Skeleton(Modifier.fillMaxWidth().height(100.dp)) }
        picks.orders.isEmpty() -> item(key = "pick-none") { EmptyCard(app.t("fulfilment.nothingToPick")) }
        else -> {
            picks.orders.forEach { order ->
                item(key = "pick-${order.orderId}-${order.centreId}") {
                    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.Top) {
                            Text(
                                "${latin(order.reference)} · ⁨${order.centreName}⁩ · ${shopDate(order.placedAt, app.language)}",
                                style = inter(13.sp, 600, Brand.navy), modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(8.dp))
                            NavyButton(app.t("fulfilment.markPacked"), enabled = !busy) { pack(order) }
                        }
                        order.lines.forEach { line ->
                            val item = "${latin("${line.quantity}×")} ⁨${Fulfilment.label(line.productTitle, line.variantTitle)}⁩"
                            Text(listOfNotNull(item, line.sku?.let(::latin), line.vendorName?.let { "⁨$it⁩" }).joinToString(" · "), style = inter(13.sp, 400, Brand.body))
                        }
                    }
                }
            }
            if (picks.truncated) item(key = "pick-more") { Text(app.t("fulfilment.pickTruncated"), style = inter(12.sp, 400, Brand.muted)) }
        }
    }
}

/**
 * A shipment: its reference, store, centre and day, where it stands, and its
 * lines — counted in by NetLet while it is only announced (zero is a real
 * count: nothing arrived), or as expected and counted otherwise.
 */
@Composable
private fun ShipmentCard(
    app: AppModel,
    shipment: InboundShipment,
    operates: Boolean,
    maxUnits: Int,
    busy: Boolean,
    receive: (List<Pair<Int, Int>>) -> Unit,
    cancel: () -> Unit,
) {
    val counts = remember(shipment.id) { mutableStateMapOf<Int, String>().apply { shipment.lines.forEach { put(it.id, it.expected.toString()) } } }
    var tried by remember(shipment.id) { mutableStateOf(false) }
    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            val facts = listOfNotNull(latin(shipment.reference), if (operates) shipment.vendorName?.let { "⁨$it⁩" } else null, "⁨${shipment.centreName}⁩", shopDate(shipment.createdAt, app.language))
            Text(facts.joinToString(" · "), style = inter(13.sp, 600, Brand.navy), modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            StatusPill(app.t(Fulfilment.statusKey(shipment.status)), Fulfilment.statusTone(shipment.status))
        }
        shipment.note?.takeIf { it.isNotBlank() }?.let { Text(it, style = inter(13.sp, 400, Brand.body)) }
        if (operates && shipment.status == "announced") {
            Text(app.t("fulfilment.countIn", "reference" to latin(shipment.reference)), style = inter(13.sp, 700, Brand.navy))
            shipment.lines.forEach { line ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("⁨${line.label}⁩", style = inter(13.sp, 400, Brand.ink))
                        Text("${app.t("fulfilment.expected")} ${line.expected}", style = inter(12.sp, 400, Brand.muted))
                    }
                    NumberBox(counts[line.id].orEmpty(), app.t("fulfilment.countFor", "item" to line.label)) { counts[line.id] = it.take(6) }
                }
            }
            val parsed = shipment.lines.map { it.id to UploadPlan.figure(counts[it.id].orEmpty()).trim().toIntOrNull() }
            val valid = parsed.all { Fulfilment.validCount(it.second, maxUnits) }
            if (tried && !valid) Text(app.t("fulfilment.needCounts", "max" to countText(maxUnits)), style = inter(13.sp, 600, Brand.danger))
            NavyButton(app.t("fulfilment.recordCount"), enabled = !busy) {
                tried = true
                if (valid) receive(parsed.map { it.first to (it.second ?: 0) })
            }
        } else {
            shipment.lines.forEach { line ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(listOfNotNull("⁨${line.label}⁩", line.sku?.let(::latin)).joinToString(" · "), style = inter(13.sp, 400, Brand.ink))
                    val counted = listOfNotNull(
                        if (line.received == null) app.t("fulfilment.expectedOnly", "expected" to line.expected.toString())
                        else app.t("fulfilment.counted", "expected" to line.expected.toString(), "received" to line.received.toString()),
                        if (line.short > 0) app.t("fulfilment.short", "count" to line.short.toString()) else null,
                        if (line.over > 0) app.t("fulfilment.over", "count" to line.over.toString()) else null,
                    )
                    Text(counted.joinToString(" · "), style = inter(12.sp, if (line.short + line.over > 0) 600 else 400, if (line.short > 0) Brand.danger else Brand.muted))
                }
            }
        }
        if (!operates && shipment.status == "announced") DangerButton(app.t("fulfilment.cancelShipment"), enabled = !busy, onClick = cancel)
    }
}

@Composable
private fun ChargeCard(app: AppModel, row: PackingCharge, operates: Boolean) {
    Row(PortalCard.padding(14.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(latin(row.reference), style = inter(13.sp, 600, Brand.navy))
            Text(
                listOfNotNull(latin(row.orderReference), if (operates) row.vendorName?.let { "⁨$it⁩" } else null, "⁨${row.centreName}⁩", shopDate(row.createdAt, app.language)).joinToString(" · "),
                style = inter(12.sp, 400, Brand.muted),
            )
            Text(app.t("fulfilment.chargeUnits", "units" to row.units.toString(), "rate" to money(app, row.ratePerUnit)), style = inter(12.sp, 400, Brand.body))
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(money(app, row.amount), style = inter(14.sp, 700, Brand.navy))
            Text(app.t(if (row.deducted) "fulfilment.chargeTaken" else "fulfilment.chargeNext"), style = inter(12.sp, 400, Brand.muted))
        }
    }
}

private fun money(app: AppModel, amount: String): String = Money.parse(amount)?.let(app::money) ?: amount

private fun zoneName(app: AppModel, id: String): String = app.kuwait.governorates.firstOrNull { it.id == id }?.label(app.language) ?: id

@Composable
private fun Heading(title: String, note: String? = null) {
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = inter(17.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
        note?.let { Text(it, style = inter(13.sp, 400, Brand.muted)) }
    }
}

@Composable
private fun EmptyCard(text: String) {
    Box(PortalCard.padding(18.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text(text, style = inter(15.sp, 500, Brand.body))
    }
}
