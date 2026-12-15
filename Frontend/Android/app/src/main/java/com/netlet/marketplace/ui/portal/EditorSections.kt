package com.netlet.marketplace.ui.portal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.model.EditableProduct
import com.netlet.marketplace.model.SizeChart
import com.netlet.marketplace.model.SpecRules
import com.netlet.marketplace.model.measureLabelKey
import com.netlet.marketplace.net.PortalApi
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/*
 * The product editor's sections that save as they change or on their own
 * Save — the condition, delivery and the specification rows, and the size
 * chart — the iPhone's `ConditionSection`, `ShippingSection` and
 * `SizeChartSection`, each over the shared rule it is named after.
 */

/** New or refurbished, saved as it changes: the refurbished section is a shop of its own, so the move is one decision, on the trail. */
@Composable
internal fun ConditionSection(product: EditableProduct, mayEdit: Boolean, saved: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var refurbished by remember(product) { mutableStateOf(product.isRefurbished) }
    var saving by remember { mutableStateOf(false) }
    fun choose(value: Boolean) {
        if (value == refurbished || !mayEdit || saving) return
        val before = refurbished
        refurbished = value
        saving = true
        scope.launch {
            try {
                app.client.call(PortalApi.setCondition, PortalApi.ProductCondition(product.id, if (value) "refurbished" else "new"))
                app.toast(app.t(if (value) "refurbished.movedToRefurbished" else "refurbished.movedToNew"))
                saved()
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                refurbished = before
                app.toast(saveRefusal(app, failure))
            } finally { saving = false }
        }
    }
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(app.t("refurbished.conditionLabel"), style = inter(16.sp, 700, Brand.navy))
        ConditionRow(app.t("refurbished.conditionNew"), app.t("refurbished.conditionNewHint"), !refurbished) { choose(false) }
        ConditionRow(app.t("refurbished.conditionRefurbished"), app.t("refurbished.conditionRefurbishedHint"), refurbished) { choose(true) }
        Text(app.t("refurbished.conditionNote"), style = inter(12.sp, 400, Brand.muted))
    }
}

/**
 * Delivery and the specification rows. The speed, the size and whether
 * shoppers may ask for a price each save as they are chosen; the rows the
 * department asks — and, once its Type names a subcategory, that
 * subcategory's own — save on their own Save, everything the schema does not
 * know kept as it was.
 */
@Composable
internal fun ShippingSection(product: EditableProduct, departmentSlug: String?, mayEdit: Boolean, saved: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val rules = app.reference.editor
    val language = app.language
    var specs by remember(product) {
        mutableStateOf(product.attributes.filter { it.namespace == SpecRules.SPEC }.associate { it.key to it.value })
    }
    var saving by remember { mutableStateOf(false) }
    val department = app.reference.department(departmentSlug)
    val typeSub = SpecRules.subOfType(department, specs["type"])
    val fields = SpecRules.fields(rules, departmentSlug, typeSub)
    val kept = SpecRules.freeFormRows(rules, product.attributes, departmentSlug, typeSub)
    val unset = app.t("admin.sizeUnset")

    fun run(work: suspend () -> Unit) {
        saving = true
        scope.launch {
            try {
                work()
                app.toast(app.t("admin.saved"))
                saved()
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                app.toast(saveRefusal(app, failure))
            } finally { saving = false }
        }
    }

    // A seller's band, or the store's when it says nothing: NetLet promises nothing for a seller.
    val inherit = app.t("admin.speedInherit")
    Chooser(app.t("admin.fieldDeliverySpeedProduct"), product.deliverySpeed?.let { app.t(speedKey(it)) } ?: inherit, mayEdit && !saving,
        listOf<Pair<String?, String>>(null to inherit) + rules.deliverySpeeds.map { it to app.t(speedKey(it)) }) { speed ->
        if (speed != product.deliverySpeed) run { app.client.call(PortalApi.setDeliverySpeed, PortalApi.speedInput(product.id, speed)) }
    }
    val vehicle = SpecRules.vehicleFor(rules, product.sizeClass)
    Chooser(app.t("admin.fieldSizeClass"), product.sizeClass?.let { app.t(sizeKey(it)) } ?: unset, mayEdit && !saving,
        listOf<Pair<String?, String>>(null to unset) + rules.sizeClasses.map { it to app.t(sizeKey(it)) },
        hint = vehicle?.let { app.t("admin.needsVehicle", "vehicle" to app.t(vehicleKey(it))) }) { size ->
        if (size != product.sizeClass) run { app.client.call(PortalApi.setSizeClass, PortalApi.sizeClassInput(product.id, size)) }
    }
    val asksInherit = app.t("admin.offersProductInherit")
    val asksShown = when (product.acceptsOffers) { true -> app.t("admin.offersProductYes"); false -> app.t("admin.offersProductNo"); null -> asksInherit }
    Chooser(app.t("admin.offersProductOpen"), asksShown, mayEdit && !saving,
        listOf<Pair<Boolean?, String>>(null to asksInherit, true to app.t("admin.offersProductYes"), false to app.t("admin.offersProductNo"))) { accepts ->
        if (accepts != product.acceptsOffers) run { app.client.call(PortalApi.setTakesAsks, PortalApi.takesAsksInput(product.id, accepts)) }
    }
    if (fields.isNotEmpty()) {
        HorizontalDivider(color = Brand.cardLine)
        Text(app.t("admin.specifications"), style = inter(15.sp, 700, Brand.navy))
        fields.forEach { field ->
            val label = field.shown(language)
            val options = field.options
            if (options != null) {
                val value = specs[field.key].orEmpty()
                Chooser(label, if (value.isEmpty()) unset else field.shownOption(value, language), mayEdit,
                    listOf("" to unset) + options.map { it to field.shownOption(it, language) }) { chosen ->
                    specs = specs + (field.key to chosen)
                }
            } else {
                LabeledField(
                    field.unit?.let { "$label (⁦$it⁩)" } ?: label, specs[field.key].orEmpty(), { specs = specs + (field.key to it.take(500)) },
                )
            }
        }
        // Anything the schema does not know is kept, listed and untouched.
        if (kept.isNotEmpty()) {
            Text(app.t("admin.specificationsKept", "rows" to app.list(kept.map { "⁨${it.label}⁩" })), style = inter(12.sp, 400, Brand.muted))
        }
        if (mayEdit) {
            NavyButton(app.t("admin.save"), enabled = !saving) {
                val merged = SpecRules.mergeAttributes(rules, product.attributes, departmentSlug, specs, typeSub)
                run { app.client.call(PortalApi.setAttributes, PortalApi.ProductAttributes(product.id, merged)) }
            }
        }
    }
}

/** A labelled choice from a short list; nothing to press while it cannot change. */
@Composable
private fun <T> Chooser(label: String, shown: String, enabled: Boolean, options: List<Pair<T, String>>, hint: String? = null, choose: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = inter(14.sp, 600, Brand.ink))
        if (enabled) MenuChoice(shown, label, options, Modifier.fillMaxWidth(), choose)
        else Text(shown, style = inter(14.sp, 500, Brand.body), modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.wash).padding(12.dp))
        hint?.let { Text(it, style = inter(12.sp, 400, Brand.muted)) }
    }
}

internal fun speedKey(speed: String) = when (speed) {
    "same_day" -> "speed.same_day"
    "next_day" -> "speed.next_day"
    "two_to_four" -> "speed.two_to_four"
    "up_to_week" -> "speed.up_to_week"
    else -> "speed.made_to_order"
}

private fun sizeKey(size: String) = when (size) {
    "small" -> "size.small"
    "medium" -> "size.medium"
    "large" -> "size.large"
    else -> "size.oversize"
}

private fun vehicleKey(vehicle: String) = when (vehicle) {
    "bike" -> "vehicle.bike"
    "car" -> "vehicle.car"
    "van" -> "vehicle.van"
    else -> "vehicle.truck"
}

/** One size of a chart as typed: its name and each measure's two ends. */
private class DraftSize(size: String, ranges: Map<String, Pair<String, String>>) {
    var size by mutableStateOf(size)
    var ranges by mutableStateOf(ranges)
}

/**
 * The seller's size chart: a range in centimetres per measurement per size.
 * Save says what `chartProblem` finds — the rule the server refuses by —
 * under the chart, and sends nothing until it finds nothing; removing a saved
 * chart asks first.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SizeChartSection(product: EditableProduct, mayEdit: Boolean, saved: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val rules = app.reference.editor
    val saved0 = product.sizeChart
    var drafting by remember(product) { mutableStateOf(saved0 != null) }
    var axis by remember(product) { mutableStateOf(saved0?.axis ?: "") }
    var measures by remember(product) { mutableStateOf(saved0?.measures ?: emptyList()) }
    val rows = remember(product) {
        mutableStateListOf<DraftSize>().apply {
            saved0?.rows?.forEach { row ->
                add(DraftSize(row.size, row.ranges.filterValues { it.size == 2 }.mapValues { (_, pair) -> SpecRules.rangeText(pair[0]) to SpecRules.rangeText(pair[1]) }))
            }
        }
    }
    var tried by remember(product) { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<DraftSize?>(null) }
    var removingChart by remember { mutableStateOf(false) }
    val axes = product.variants.flatMap { it.options.orEmpty().keys }.distinct().sorted()

    fun chart() = SizeChart(axis, measures, rows.map { row ->
        SizeChart.Row(row.size, measures.associateWith { measure ->
            val pair = row.ranges[measure] ?: ("" to "")
            listOf(pair.first.toDoubleOrNull() ?: Double.NaN, pair.second.toDoubleOrNull() ?: Double.NaN)
        })
    })

    fun save(chart: SizeChart?) {
        saving = true
        scope.launch {
            try {
                app.client.call(PortalApi.setSizeChart, PortalApi.chartInput(product.id, chart))
                app.toast(app.t(if (chart == null) "sizeGuide.removed" else "sizeGuide.saved"))
                if (chart == null) drafting = false
                tried = false
                saved()
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                app.toast(saveRefusal(app, failure))
            } finally { saving = false }
        }
    }

    Text(app.t("sizeGuide.editorHint"), style = inter(13.sp, 400, Brand.muted))
    if (!drafting) {
        if (mayEdit) {
            OutlineButton("+ " + app.t("sizeGuide.add")) {
                // The sizes start from the option that names them, else the first one.
                val preferred = axes.firstOrNull { it.contains("size", ignoreCase = true) || it.contains("مقاس") } ?: axes.firstOrNull() ?: "Size"
                val sizes = product.variants.mapNotNull { it.options?.get(preferred) }.distinct().sorted()
                axis = preferred
                measures = listOf("chest")
                rows.clear()
                (sizes.ifEmpty { listOf("") }).take(rules.maxSizes).forEach { rows.add(DraftSize(it, emptyMap())) }
                drafting = true
            }
        } else Text(app.t("sizeGuide.none"), style = inter(14.sp, 400, Brand.muted))
        return
    }
    if (axes.size > 1) {
        Chooser(app.t("sizeGuide.axis"), "⁨$axis⁩", mayEdit, axes.map { it to "⁨$it⁩" }) { axis = it }
    }
    Text(app.t("sizeGuide.measures"), style = inter(14.sp, 600, Brand.ink))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rules.measures.forEach { measure ->
            val on = measure in measures
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(if (on) Brand.navyFill else Brand.tint)
                    .border(1.dp, if (on) Brand.navyFill else Brand.line, RoundedCornerShape(50))
                    .clickable(enabled = mayEdit) { measures = if (on) measures - measure else rules.measures.filter { it == measure || it in measures } }
                    .semantics { role = Role.Checkbox; selected = on }.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text((if (on) "✓ " else "") + app.t(measureLabelKey(measure)), style = inter(13.sp, 600, if (on) androidx.compose.ui.graphics.Color.White else Brand.navy))
            }
        }
    }
    rows.forEach { row ->
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.wash).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LabeledField(app.t("sizeGuide.size"), row.size, { row.size = it.take(rules.maxSizeLabel) }, modifier = Modifier.weight(1f))
                if (mayEdit) {
                    Text(
                        "✕", style = inter(16.sp, 600, Brand.danger),
                        modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).clickable { removing = row }
                            .semantics { role = Role.Button; contentDescription = app.t("sizeGuide.removeSize", "size" to row.size.ifBlank { "—" }) }
                            .padding(12.dp),
                        textAlign = TextAlign.Center,
                    )
                }
            }
            measures.forEach { measure ->
                val word = app.t(measureLabelKey(measure))
                val pair = row.ranges[measure] ?: ("" to "")
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(app.t("sizeGuide.rangeCm", "measure" to word), style = inter(13.sp, 500, Brand.body), modifier = Modifier.weight(1f))
                    // A range reads low to high, left to right, in either language.
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            RangeBox(pair.first, app.t("sizeGuide.from", "measure" to word, "size" to row.size.ifBlank { "—" })) { row.ranges = row.ranges + (measure to (it to pair.second)) }
                            Text("–", style = inter(14.sp, 500, Brand.muted))
                            RangeBox(pair.second, app.t("sizeGuide.to", "measure" to word, "size" to row.size.ifBlank { "—" })) { row.ranges = row.ranges + (measure to (pair.first to it)) }
                        }
                    }
                }
            }
        }
    }
    val problem = if (tried) SpecRules.chartProblem(rules, chart()) else null
    problem?.let { Text(app.t(it), style = inter(13.sp, 500, Brand.danger)) }
    if (mayEdit) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (rows.size < rules.maxSizes) OutlineButton("+ " + app.t("sizeGuide.addSize")) { rows.add(DraftSize("", emptyMap())) }
            NavyButton(app.t("admin.save"), enabled = !saving) {
                tried = true
                val chart = chart()
                if (SpecRules.chartProblem(rules, chart) == null) save(chart)
            }
            OutlineButton(app.t("sizeGuide.remove"), enabled = !saving) {
                // Removing a saved guide asks first; a draft never saved just closes.
                if (product.sizeChart != null) removingChart = true else { drafting = false; tried = false }
            }
        }
    }
    removing?.let { row -> RemoveRowQuestion(onCancel = { removing = null }) { rows.remove(row); removing = null } }
    if (removingChart) {
        AskFirst(app.t("remove.sizeChartTitle"), app.t("remove.sizeChartBody"), app.t("admin.remove"), danger = true, onDismiss = { removingChart = false }) {
            removingChart = false
            save(null)
        }
    }
}

/** One end of a range: digits and a decimal point, an Arabic keyboard's read as digits. */
@Composable
private fun RangeBox(value: String, label: String, onChange: (String) -> Unit) {
    BasicTextField(
        value = value,
        onValueChange = { typed ->
            onChange(typed.map { if (it in '٠'..'٩') '0' + (it - '٠') else if (it == '٫') '.' else it }.filter { it.isDigit() || it == '.' }.joinToString("").take(6))
        },
        textStyle = inter(15.sp, 600, Brand.ink).copy(textAlign = TextAlign.Center),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        modifier = Modifier.width(64.dp).height(40.dp).clip(RoundedCornerShape(10.dp)).background(Brand.surface)
            .border(1.dp, Brand.line, RoundedCornerShape(10.dp)).semantics { contentDescription = label }.padding(horizontal = 6.dp, vertical = 10.dp),
        decorationBox = { inner -> Box(contentAlignment = Alignment.Center) { inner() } },
    )
}
