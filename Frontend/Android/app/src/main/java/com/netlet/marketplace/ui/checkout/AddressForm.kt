package com.netlet.marketplace.ui.checkout

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.model.AddressParts
import com.netlet.marketplace.model.Pin
import com.netlet.marketplace.model.PinFill
import com.netlet.marketplace.model.PlaceAnswer
import com.netlet.marketplace.model.line
import com.netlet.marketplace.model.rounded
import com.netlet.marketplace.model.SavedAddress
import com.netlet.marketplace.net.AccountApi
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.ui.BackChevron
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/**
 * A new address in its parts, `AddressPartsFields`' order: the governorate
 * (it prices each seller's delivery), the area from that governorate's own
 * list or typed, block, street, avenue, house, floor, apartment and the
 * PACI number, then who receives it and the number the driver calls. Area,
 * block, street and house are required, said under the form with Save.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddressForm(onBack: () -> Unit, editing: SavedAddress? = null, onSaved: (SavedAddress) -> Unit) {
    val app = LocalApp.current
    val kuwait = app.kuwait
    // Editing starts from the address as saved; a new one from nothing but who receives it.
    val was = editing?.parts
    var label by rememberSaveable { mutableStateOf(editing?.label.orEmpty()) }
    var governorate by rememberSaveable { mutableStateOf(editing?.governorate) }
    var area by rememberSaveable { mutableStateOf(was?.area.orEmpty()) }
    var block by rememberSaveable { mutableStateOf(was?.block.orEmpty()) }
    var street by rememberSaveable { mutableStateOf(was?.street.orEmpty()) }
    var avenue by rememberSaveable { mutableStateOf(was?.avenue.orEmpty()) }
    var building by rememberSaveable { mutableStateOf(was?.building.orEmpty()) }
    var floor by rememberSaveable { mutableStateOf(was?.floor.orEmpty()) }
    var apartment by rememberSaveable { mutableStateOf(was?.apartment.orEmpty()) }
    var paci by rememberSaveable { mutableStateOf(was?.paciNumber.orEmpty()) }
    var name by rememberSaveable { mutableStateOf(if (editing != null) editing.contactName.orEmpty() else app.session.user?.name.orEmpty()) }
    var phone by rememberSaveable { mutableStateOf(if (editing != null) editing.contactPhone.orEmpty() else app.session.user?.phone.orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(editing?.addressNotes.orEmpty()) }
    var pin by remember { mutableStateOf(editing?.pin) }
    var place by remember { mutableStateOf<PlaceAnswer?>(null) }
    /** The parts the pin wrote and nobody has changed since, drawn pale orange. */
    var byPin by remember { mutableStateOf(listOf<String>()) }
    /** Parts typed that the pin disagrees with, left as typed. */
    var conflicts by remember { mutableStateOf(listOf<String>()) }
    var confirming by remember { mutableStateOf(false) }
    var tried by remember { mutableStateOf(false) }
    var choosingArea by remember { mutableStateOf(false) }
    var refusal by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val problems = buildList {
        if (label.isBlank()) add(app.t("address.needsLabel"))
        if (governorate == null) add(app.t("address.needsGovernorate"))
        if (listOf(area, block, street, building).any { it.isBlank() }) add(app.t("address.needsParts"))
    }
    fun parts() = AddressParts(
        area = area.trim(), block = block.trim(), street = street.trim(), avenue = avenue.trim().ifEmpty { null },
        building = building.trim(), floor = floor.trim().ifEmpty { null }, apartment = apartment.trim().ifEmpty { null },
        paciNumber = paci.ifEmpty { null },
    )
    /** The pin's answer into the boxes, by the shared rule: what is empty or was the pin's. */
    fun fill(answer: PlaceAnswer, force: Boolean) {
        val result = PinFill.apply(parts(), governorate, answer, byPin, force)
        area = result.parts.area.orEmpty(); block = result.parts.block.orEmpty(); street = result.parts.street.orEmpty()
        avenue = result.parts.avenue.orEmpty(); building = result.parts.building.orEmpty()
        governorate = result.governorate
        byPin = result.filled
        conflicts = result.conflicts
    }
    /** Save it — a new address, or the one being edited in full — then hand it back. */
    fun save() {
        refusal = null
        busy = true
        scope.launch {
            try {
                val contactName = name.trim().ifEmpty { null }
                val contactPhone = phone.trim().ifEmpty { null }
                val addressNotes = notes.trim().ifEmpty { null }
                val saved = if (editing == null) app.client.call(
                    AccountApi.addAddress,
                    AccountApi.AddressInput(
                        label = label.trim(), contactName = contactName, contactPhone = contactPhone,
                        governorate = governorate, addressNotes = addressNotes, pin = pin?.rounded(), parts = parts(),
                    ),
                ) else app.client.call(
                    AccountApi.updateAddress,
                    AccountApi.AddressUpdate(
                        id = editing.id, label = label.trim(), contactName = contactName, contactPhone = contactPhone,
                        governorate = governorate, addressNotes = addressNotes, pin = pin?.rounded(), parts = parts(),
                    ),
                )
                confirming = false
                onSaved(saved)
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                refusal = app.t((failure as? ApiError)?.sayKey ?: "error.serverProblem")
            } finally { busy = false }
        }
    }
    /** A box typed in is the shopper's: it is no longer the pin's. */
    fun typed(key: String) { if (key in byPin) byPin = byPin - key; if (key in conflicts) conflicts = conflicts - key }
    Column(Modifier.fillMaxSize().background(Brand.ground).verticalScroll(rememberScrollState()).statusBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row { BackChevron(onBack); Spacer(Modifier.width(12.dp)); Text(app.t(if (editing == null) "address.addTitle" else "address.editTitle"), style = inter(22.sp, 700, Brand.ink)) }
        // The map card leads the form, since it fills the boxes under it.
        PinCard(
            pin = pin, place = place, governorate = governorate,
            onPick = { picked, read ->
                pin = picked
                place = read
                if (read != null) fill(read, force = false)
            },
            onRemove = { pin = null; place = null; byPin = emptyList(); conflicts = emptyList() },
        )
        if (byPin.isNotEmpty()) {
            Text(
                app.t(if (building.isBlank()) "pin.filledAddHouse" else "pin.filled"),
                style = inter(13.sp, 500, Brand.fromPinInk),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.fromPin).padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }
        val answer = place
        if (conflicts.isNotEmpty() && answer != null) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.accentWash).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(app.t("pin.conflict", "place" to "\u2068${answer.parts.line(app.language, kuwait)}\u2069"), style = inter(13.sp, 500, Brand.ink))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    NavyButton(app.t("pin.usePin"), Modifier.weight(1f)) { fill(answer, force = true) }
                    com.netlet.marketplace.ui.components.OutlineButton(app.t("pin.keepTyped"), Modifier.weight(1f)) { conflicts = emptyList() }
                }
            }
        }
        LabeledField(app.t("address.label"), label, { label = it }, placeholder = app.t("address.labelPlaceholder"))
        Text(app.t("address.governorate"), style = inter(14.sp, 600, Brand.ink))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (zone in kuwait.governorates) Chip(zone.label(app.language), governorate == zone.id) {
                if (governorate != zone.id) { governorate = zone.id; area = ""; typed("area") }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(app.t("address.area"), style = inter(14.sp, 600, Brand.ink))
            Text(
                area.ifBlank { app.t("address.areaChoose") }.let { shown -> kuwait.areas[governorate].orEmpty().firstOrNull { it.en == area }?.name(app.language) ?: shown },
                style = inter(16.sp, 400, if (area.isBlank()) Brand.muted else Brand.ink),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .background(if ("area" in byPin) Brand.fromPin else com.netlet.marketplace.ui.components.CalmField)
                    .border(1.dp, if ("area" in byPin) Brand.fromPinRim else com.netlet.marketplace.ui.components.CalmRim, RoundedCornerShape(14.dp))
                    .clickable(enabled = governorate != null) { choosingArea = true }.padding(horizontal = 14.dp, vertical = 15.dp),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LabeledField(app.t("address.block"), block, { block = it; typed("block") }, Modifier.weight(1f), keyboard = KeyboardType.Number, fromPin = "block" in byPin)
            LabeledField(app.t("address.street"), street, { street = it; typed("street") }, Modifier.weight(2f), fromPin = "street" in byPin)
        }
        LabeledField(app.t("address.avenue"), avenue, { avenue = it; typed("avenue") }, fromPin = "avenue" in byPin)
        LabeledField(app.t("address.building"), building, { building = it; typed("building") }, fromPin = "building" in byPin)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LabeledField(app.t("address.floor"), floor, { floor = it }, Modifier.weight(1f), keyboard = KeyboardType.Number)
            LabeledField(app.t("address.apartment"), apartment, { apartment = it }, Modifier.weight(1f))
        }
        LabeledField(app.t("address.paci"), paci, { paci = it.filter(Char::isDigit).take(8) }, keyboard = KeyboardType.Number, ltr = true)
        LabeledField(app.t("address.contactName"), name, { name = it })
        LabeledField(app.t("address.contactPhone"), phone, { phone = it }, keyboard = KeyboardType.Phone, ltr = true)
        LabeledField(app.t("address.notes"), notes, { notes = it })
        if (tried) for (problem in problems) Text(problem, style = inter(14.sp, 500, Brand.danger))
        refusal?.let { Text(it, style = inter(14.sp, 500, Brand.danger)) }
        NavyButton(app.t("address.save"), Modifier.fillMaxWidth(), enabled = !busy) {
            tried = true
            if (problems.isNotEmpty()) return@NavyButton
            // A new address, or one moved, is read back before it is saved (the web's
            // AddressConfirm); renaming one is not, or Yes becomes a reflex.
            if (editing == null || whereChanged(editing, governorate, parts(), pin)) confirming = true else save()
        }
        Spacer(Modifier.heightIn(min = 120.dp))
    }
    if (confirming) {
        AddressConfirmSheet(
            label = label, governorate = governorate, parts = parts(), pin = pin,
            contactName = name, contactPhone = phone, notes = notes, saving = busy,
            refusal = refusal,
            onEdit = { confirming = false },
        ) { save() }
    }
    val zone = governorate
    if (choosingArea && zone != null) {
        AlertDialog(
            onDismissRequest = { choosingArea = false },
            title = { Text(app.t("address.areaChoose"), style = inter(18.sp, 700, Brand.ink)) },
            text = {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(kuwait.areas[zone].orEmpty()) { item ->
                        Text(
                            item.name(app.language),
                            style = inter(16.sp, 400, Brand.ink),
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { area = item.en; typed("area"); choosingArea = false }.padding(vertical = 12.dp, horizontal = 6.dp),
                        )
                    }
                }
            },
            confirmButton = { TextButton({ choosingArea = false }) { Text(app.t("common.close"), style = inter(15.sp, 600, Brand.navy)) } },
            containerColor = Brand.surface,
        )
    }
}

/**
 * Whether an edit moved the address — its governorate, a part a driver reads
 * or its pin — and so is read back before it is saved (the web's `whereChanged`).
 */
internal fun whereChanged(was: SavedAddress, governorate: String?, parts: AddressParts, pin: Pin?): Boolean {
    fun clean(value: String?) = value?.trim().orEmpty()
    val old = was.parts ?: AddressParts()
    return clean(was.governorate) != clean(governorate) ||
        listOf(old.area to parts.area, old.block to parts.block, old.street to parts.street, old.avenue to parts.avenue,
            old.building to parts.building, old.floor to parts.floor, old.apartment to parts.apartment, old.paciNumber to parts.paciNumber)
            .any { (a, b) -> clean(a) != clean(b) } ||
        was.pin?.rounded() != pin?.rounded()
}
