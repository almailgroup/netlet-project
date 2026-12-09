package com.netlet.marketplace.ui.product

import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.model.AutoPlan
import com.netlet.marketplace.model.AutoPlans
import com.netlet.marketplace.model.AutoSchedule
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.model.ProductVariant
import com.netlet.marketplace.model.SavedAddress
import com.netlet.marketplace.net.AccountApi
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.net.AutoPurchaseApi
import com.netlet.marketplace.ui.LocalGo
import com.netlet.marketplace.ui.Tab
import com.netlet.marketplace.ui.account.shopDay
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * How Auto purchase's hours and days are written: on Kuwait's clock and
 * calendar, in the app's language, whatever the phone's own zone — the
 * iPhone's `AutoWording`. Each is isolated, so it reads whole inside a
 * sentence of the other direction.
 */
internal object AutoWording {
    private fun locale(language: Language): Locale = Locale.forLanguageTag(if (language.isRightToLeft) "ar-KW-u-nu-latn" else "en-GB")

    /** "10:00" for an hour of a Kuwaiti day. */
    fun hour(day: String, hour: Int, language: Language): String {
        val at = AutoSchedule.slotAt(day, hour) ?: return "$hour:00"
        val formatter = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale(language)).withZone(AutoSchedule.KUWAIT)
        return "⁨${formatter.format(at)}⁩"
    }

    /** "Thu 17 Dec, 10:00": when a plan runs, from the server's instant. */
    fun slot(iso: String, language: Language): String = runCatching { slot(Instant.parse(iso), language) }.getOrElse { iso }

    fun slot(at: Instant, language: Language): String {
        val format = android.icu.text.DateFormat.getInstanceForSkeleton("EEEdMMMjjmm", android.icu.util.ULocale(language.dateLocale))
        format.timeZone = android.icu.util.TimeZone.getTimeZone("Asia/Kuwait")
        return "⁨${format.format(java.util.Date(at.toEpochMilli()))}⁩"
    }

    /** What a way to pay is called. */
    fun payment(method: String): String = "storePay.method.$method"
}

/** Its name, else its product, else its first and "and more", in the page's language — the web's `planTitle`. */
internal fun planTitle(plan: AutoPlan, app: AppModel): String {
    plan.name?.let { return it }
    val first = plan.items.firstOrNull() ?: return app.t("auto.title")
    val shown = first.shownTitle(app.language.isRightToLeft)
    return if (plan.items.size == 1) shown else app.t("auto.untitled", "product" to "⁨$shown⁩")
}

/**
 * Auto purchase on the product page — the web's `AutoPurchasePanel` and the
 * iPhone's: one line and a button until it is pressed; open, a new plan or
 * one the shopper has, and for a new one the day, the hour, the repeat, the
 * address and a name. The way to pay is never asked: it is the account's
 * default, said here. Each problem is said where it is, with the press.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AutoPurchasePanel(product: Product, variant: ProductVariant, quantity: Int) {
    val app = LocalApp.current
    val go = LocalGo.current
    val scope = rememberCoroutineScope()
    val rules = app.reference.rules.account
    val count = quantity.coerceIn(1, rules.maxAutoQuantity)
    var open by remember(variant.id) { mutableStateOf(false) }
    var target by remember { mutableIntStateOf(0) }
    var cadence by remember { mutableStateOf(if ("weekly" in rules.autoRepeats) "weekly" else rules.autoRepeats.first()) }
    var day by remember { mutableStateOf(kuwaitToday()) }
    var hour by remember { mutableIntStateOf(9) }
    var name by remember { mutableStateOf("") }
    var picking by remember { mutableStateOf(false) }
    var hours by remember { mutableStateOf(false) }
    var book by remember { mutableStateOf<LoadState<List<SavedAddress>>>(LoadState.Loading) }
    var addressId by remember { mutableStateOf<Int?>(null) }
    var plans by remember { mutableStateOf<AutoPlans?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var refusal by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    val nameFocus = remember { FocusRequester() }

    suspend fun readBook() {
        book = LoadState.Loading
        book = try {
            val addresses = app.client.call(AccountApi.addresses)
            if (addressId == null) {
                val chosen = runCatching { app.client.call(AutoPurchaseApi.defaults) }.getOrNull()?.addressId
                if (chosen != null && addresses.any { it.id == chosen }) addressId = chosen
            }
            LoadState.Loaded(addresses)
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            LoadState.Failed(failure.asApiError())
        }
    }

    LaunchedEffect(open) {
        if (!open) return@LaunchedEffect
        val (firstDay, firstHour) = AutoSchedule.suggested()
        day = LocalDate.parse(firstDay)
        hour = firstHour
        readBook()
        plans = runCatching { app.client.call(AutoPurchaseApi.mine) }.getOrNull()
    }

    val openPlans = plans?.plans.orEmpty().filter { it.status != "done" }

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Brand.tint.copy(alpha = 0.6f))
            .padding(14.dp).animateContentSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(app.t("auto.title"), style = inter(15.sp, 800, Brand.navy))
        Text(
            if (plans != null && plans?.payment == null) app.t("auto.introNoPayment")
            else app.t("auto.intro", "method" to app.t(AutoWording.payment(plans?.payment ?: "cod"))),
            style = inter(14.sp, 400, Brand.ink),
        )
        Text(app.t("auto.promise", "price" to app.price(variant.price)), style = inter(12.sp, 400, Brand.muted))
        if (!open) {
            val signedIn = app.session.user != null
            OutlineButton(app.t(if (signedIn) "auto.setUp" else "auto.signIn")) {
                if (signedIn) open = true else go?.tab(Tab.PROFILE)
            }
            return@Column
        }
        if (openPlans.isNotEmpty()) {
            Text(app.t("auto.addTo"), style = inter(14.sp, 600, Brand.ink))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice(app.t("auto.newPlan"), chosen = target == 0) { target = 0; problem = null }
                for (plan in openPlans) Choice("⁨${planTitle(plan, app)}⁩", chosen = target == plan.id) { target = plan.id; problem = null }
            }
        }
        if (target == 0) {
            Text(app.t("auto.day"), style = inter(14.sp, 600, Brand.ink))
            ChoiceRow(shopDay(day.toString(), app.language), app.t("auto.day")) { picking = true }
            if (picking) {
                KuwaitDayPicker(day, onDismiss = { picking = false }) { day = it; picking = false; problem = null }
            }
            Text(app.t("auto.time"), style = inter(14.sp, 600, Brand.ink))
            Box {
                ChoiceRow(AutoWording.hour(day.toString(), hour, app.language), app.t("auto.time")) { hours = true }
                DropdownMenu(expanded = hours, onDismissRequest = { hours = false }) {
                    for (value in 0..23) {
                        DropdownMenuItem(
                            text = { Text(AutoWording.hour(day.toString(), value, app.language), style = inter(15.sp, if (value == hour) 700 else 400, Brand.ink)) },
                            onClick = { hour = value; hours = false; problem = null },
                        )
                    }
                }
            }
            Text(app.t("auto.repeat"), style = inter(14.sp, 600, Brand.ink))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (value in rules.autoRepeats) Choice(app.t(AutoSchedule.repeatKey(value)), chosen = value == cadence) { cadence = value; problem = null }
            }
            problem?.takeIf { it != "auto.nameTooLong" }?.let { Text(app.t(it), style = inter(13.sp, 600, Brand.danger)) }
            when (val current = book) {
                is LoadState.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(app.t("delivery.loadFailed"), style = inter(13.sp, 400, Brand.body), modifier = Modifier.weight(1f))
                    Text(
                        app.t("home.refreshCatalog"),
                        style = inter(13.sp, 700, Brand.navy),
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { scope.launch { readBook() } }.padding(6.dp),
                    )
                }
                is LoadState.Loaded -> if (current.data.isEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(app.t("auto.needAddress"), style = inter(13.sp, 400, Brand.body), modifier = Modifier.weight(1f))
                        Text(
                            app.t("auto.addAddress"),
                            style = inter(13.sp, 700, Brand.navy),
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { go?.addresses() }.padding(6.dp),
                        )
                    }
                } else {
                    Text(app.t("auto.deliverTo"), style = inter(14.sp, 600, Brand.ink))
                    val chosenId = addressId ?: current.data.first().id
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (address in current.data) Choice("⁨${address.label}⁩", chosen = address.id == chosenId) { addressId = address.id }
                    }
                }
                else -> Text("…", style = inter(13.sp, 400, Brand.muted))
            }
            LabeledField(
                label = app.t("auto.name"),
                value = name,
                onChange = { name = it; if (problem == "auto.nameTooLong") problem = null },
                placeholder = app.t("auto.namePlaceholder"),
                problem = if (problem == "auto.nameTooLong") app.t("auto.nameTooLong") else null,
                focus = nameFocus,
            )
        }
        Text(
            app.t("auto.summary", "count" to count, "price" to app.price(variant.price), "total" to app.price(variant.price * count)),
            style = inter(13.sp, 600, Brand.ink),
        )
        refusal?.let { Text(it, style = inter(13.sp, 500, Brand.danger)) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NavyButton(app.t(if (target == 0) "auto.create" else "auto.addToPlan"), enabled = !working) {
                if (working) return@NavyButton
                val variantId = variant.id.toIntOrNull() ?: return@NavyButton
                refusal = null
                if (target != 0) {
                    val plan = openPlans.firstOrNull { it.id == target }
                    working = true
                    scope.launch {
                        try {
                            app.client.call(AutoPurchaseApi.add, AutoPurchaseApi.Add(target, variantId, count, variant.price.amount))
                            app.toast(app.t("auto.added", "plan" to (plan?.let { planTitle(it, app) } ?: product.title)))
                            open = false
                        } catch (failure: Throwable) {
                            if (failure is kotlinx.coroutines.CancellationException) throw failure
                            refusal = app.t((failure as? ApiError)?.sayKey ?: "error.serverProblem")
                        } finally {
                            working = false
                        }
                    }
                    return@NavyButton
                }
                val dayText = day.toString()
                val issue = AutoSchedule.problem(cadence, dayText, hour, rules = rules) ?: AutoSchedule.nameProblem(name, rules)
                if (issue != null) {
                    problem = issue
                    if (issue == "auto.nameTooLong") runCatching { nameFocus.requestFocus() }
                    return@NavyButton
                }
                // With no address the line above already says what is missing.
                val address = addressId ?: (book as? LoadState.Loaded)?.data?.firstOrNull()?.id ?: return@NavyButton
                working = true
                scope.launch {
                    try {
                        val made = app.client.call(
                            AutoPurchaseApi.create,
                            AutoPurchaseApi.Create(
                                name = AutoSchedule.cleanName(name), cadence = cadence, day = dayText, hour = hour, addressId = address,
                                items = listOf(AutoPurchaseApi.Item(variantId, count, variant.price.amount)),
                            ),
                        )
                        val whenText = made.nextRunAt?.let { AutoWording.slot(it, app.language) }
                            ?: AutoSchedule.slotAt(dayText, hour)?.let { AutoWording.slot(it, app.language) } ?: dayText
                        app.toast(app.t("auto.done", "when" to whenText))
                        open = false
                        name = ""
                    } catch (failure: Throwable) {
                        if (failure is kotlinx.coroutines.CancellationException) throw failure
                        refusal = app.t((failure as? ApiError)?.sayKey ?: "error.serverProblem")
                    } finally {
                        working = false
                    }
                }
            }
            OutlineButton(app.t("auto.notNow")) { open = false; problem = null; refusal = null }
        }
    }
}

/** A row that opens a choice: what is chosen, and "Change". */
@Composable
internal fun ChoiceRow(value: String, name: String, onClick: () -> Unit) {
    val app = LocalApp.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).background(Brand.surface)
            .border(1.dp, Brand.line, RoundedCornerShape(12.dp)).clickable(onClick = onClick)
            .semantics { contentDescription = "$name: $value" }.padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(value, style = inter(15.sp, 600, Brand.ink), modifier = Modifier.weight(1f))
        Text(app.t("profile.change"), style = inter(14.sp, 700, Brand.navy))
    }
}

/** A Kuwaiti day on the phone's own calendar: today to the furthest an auto purchase may be set. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun KuwaitDayPicker(day: LocalDate, onDismiss: () -> Unit, onPick: (LocalDate) -> Unit) {
    val app = LocalApp.current
    val today = kuwaitToday()
    val furthest = app.reference.rules.account.maxAutoAheadDays.toLong()
    val dayMs = 86_400_000L
    val state = androidx.compose.material3.rememberDatePickerState(
        initialSelectedDateMillis = day.toEpochDay() * dayMs,
        selectableDates = object : androidx.compose.material3.SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean = (utcTimeMillis / dayMs - today.toEpochDay()) in 0..furthest
        },
    )
    androidx.compose.material3.DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            androidx.compose.material3.TextButton({
                val picked = state.selectedDateMillis?.let { LocalDate.ofEpochDay(it / dayMs) }
                if (picked != null) onPick(picked) else onDismiss()
            }) { Text(app.t("cart.choose"), style = inter(15.sp, 600, Brand.navy)) }
        },
        dismissButton = { androidx.compose.material3.TextButton(onDismiss) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
    ) {
        androidx.compose.material3.DatePicker(state)
    }
}
