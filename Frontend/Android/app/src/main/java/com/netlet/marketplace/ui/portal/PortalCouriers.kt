package com.netlet.marketplace.ui.portal

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.BuildConfig
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.copySecret
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.model.AccountTyped
import com.netlet.marketplace.model.CourierDetails
import com.netlet.marketplace.model.CourierDetailsList
import com.netlet.marketplace.model.CourierDraft
import com.netlet.marketplace.model.CourierMember
import com.netlet.marketplace.model.CourierRules
import com.netlet.marketplace.model.DispatchWords
import com.netlet.marketplace.model.StoreRules
import com.netlet.marketplace.net.CourierApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.displayNumber
import com.netlet.marketplace.ui.account.shopDay
import com.netlet.marketplace.ui.components.CalmField
import com.netlet.marketplace.ui.components.CalmRim
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.SecureWhileShown
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.product.kuwaitToday
import com.netlet.marketplace.ui.rememberOwnState
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/**
 * The delivery companies NetLet works with — the iPhone's `PortalCouriersView`
 * and the web's `/admin/couriers` (migration 0097, on the owner's word:
 * "expand the options available for creating a delivery company"): each
 * company's contact, its details as facts, its drivers, and a company added
 * or changed in a form drawn where it is. A driver's login is made here and
 * handed over ("create a new delivery account … you give it to the delivery
 * person"). Suspending a company asks first.
 */
@Composable
fun PortalCouriers(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var list by rememberOwnState<CourierDetailsList?>("PortalCouriers.list") { null }
    var failure by remember { mutableStateOf<Throwable?>(null) }
    var busy by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Int?>(null) }
    var suspending by remember { mutableStateOf<CourierDetails?>(null) }

    suspend fun load() {
        try {
            list = app.client.call(CourierApi.details)
            failure = null
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            if (list == null) failure = error
        }
    }

    fun setStatus(company: CourierDetails, status: String) {
        if (busy) return
        busy = true
        suspending = null
        scope.launch {
            try {
                app.client.call(CourierApi.setStatus, CourierApi.Status(company.id, status))
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                app.toast(saveRefusal(app, error))
            } finally { busy = false }
            load()
        }
    }

    /** Records a new company or saves one; true once the server took it. */
    suspend fun save(draft: CourierDraft, ready: Boolean, courierId: Int?): Boolean = try {
        if (courierId == null) app.client.call(CourierApi.create, CourierApi.form(draft, ready))
        else app.client.call(CourierApi.update, CourierApi.form(draft, ready, courierId))
        app.toast(app.t(if (courierId == null) "dispatch.created" else "courier.saved"))
        load()
        true
    } catch (error: Throwable) {
        if (error is CancellationException) throw error
        app.toast(saveRefusal(app, error))
        false
    }

    LaunchedEffect(Unit) { load() }

    PortalFrame(go, app.t("admin.couriers"), app.t("admin.couriersNote"), state = listState) {
        val shown = list
        when {
            shown == null && failure != null -> item(key = "failed") { LoadFailed(failure!!.asApiError()) { scope.launch { load() } } }
            shown == null -> items(3) { Skeleton(Modifier.fillMaxWidth().height(140.dp)) }
            else -> {
                val ready = shown.ready
                // The form brings itself into view when Save finds a problem: the page's own title is item 0.
                val formIndex = 1 + if (ready) 0 else 1
                if (!ready) item(key = "not-open") { StoreNotice(app.t("courier.notOpen"), warning = true) }
                item(key = "add") {
                    if (adding) {
                        CourierForm(app.t("dispatch.newCourier"), CourierDraft(), ready, app.t("dispatch.create"),
                            reveal = { scope.launch { listState.scrollToItem(formIndex) } }, cancel = { adding = false }) { draft ->
                            save(draft, ready, null).also { if (it) adding = false }
                        }
                    } else {
                        NavyButton(app.t("courier.add"), Modifier.fillMaxWidth()) { adding = true; editing = null }
                    }
                }
                if (shown.companies.isEmpty()) item(key = "none") {
                    Column(PortalCard.padding(20.dp)) { Text(app.t("dispatch.noCompanies"), style = inter(15.sp, 500, Brand.body)) }
                }
                shown.companies.forEachIndexed { index, company ->
                    item(key = "c${company.id}") {
                        if (editing == company.id) {
                            CourierForm(app.t("courier.edit"), CourierRules.draftOf(company), true, app.t("courier.save"),
                                reveal = { scope.launch { listState.scrollToItem(formIndex + 1 + index) } }, cancel = { editing = null }) { draft ->
                                save(draft, true, company.id).also { if (it) editing = null }
                            }
                        } else {
                            Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                CompanyHeader(company, ready, busy, edit = { editing = company.id; adding = false }, suspend = { suspending = company }) {
                                    setStatus(company, "active")
                                }
                                CourierFacts(company)
                                HorizontalDivider(color = Brand.cardLine)
                                CourierDrivers(company.id) { scope.launch { load() } }
                            }
                        }
                    }
                }
            }
        }
    }

    suspending?.let { company ->
        AskFirst(
            app.t("dispatch.suspendTitle", "name" to "⁨${company.name}⁩"), app.t("dispatch.suspendBody"),
            app.t("dispatch.suspend"), danger = true, onDismiss = { suspending = null },
        ) { setStatus(company, "suspended") }
    }
}

/** A company's name, how to reach it, its state, and what may be done to it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CompanyHeader(company: CourierDetails, ready: Boolean, busy: Boolean, edit: () -> Unit, suspend: () -> Unit, restore: () -> Unit) {
    val app = LocalApp.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            company.name + (company.nameAr?.takeIf(String::isNotBlank)?.let { " · ⁨$it⁩" } ?: ""),
            style = inter(17.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() },
        )
        val contact = listOfNotNull(
            company.contactName?.takeIf(String::isNotBlank),
            company.contactPhone?.takeIf(String::isNotBlank)?.let(::displayNumber),
            company.contactEmail?.takeIf(String::isNotBlank)?.let(::latin),
        )
        if (contact.isNotEmpty()) Text(contact.joinToString(" · "), style = inter(13.sp, 400, Brand.muted))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            StatusPill(app.t(if (company.active) "dispatch.statusActive" else "dispatch.statusSuspended"), if (company.active) "good" else "danger")
            if (ready) OutlineButton(app.t("courier.edit"), enabled = !busy, onClick = edit)
            if (company.active) DangerButton(app.t("dispatch.suspend"), enabled = !busy, onClick = suspend)
            else OutlineButton(app.t("dispatch.restore"), enabled = !busy, onClick = restore)
        }
    }
}

/** What a company does, as facts: what it drives, its office, where and when it delivers, its cash, its papers, where it is paid, and NetLet's notes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CourierFacts(company: CourierDetails) {
    val app = LocalApp.current
    val vehicles = CourierRules.vehicles.filter { company.vehicles?.contains(it) == true }
    val facts = courierFacts(app, company)
    if (vehicles.isEmpty() && facts.isEmpty() && company.notes.isNullOrBlank()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (vehicles.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            vehicles.forEach { vehicle ->
                Text(
                    app.t(DispatchWords.vehicleKey(vehicle)), style = inter(13.sp, 600, Brand.navy),
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Brand.tint).padding(horizontal = 10.dp, vertical = 7.dp),
                )
            }
        }
        facts.forEach { (text, loud) -> Text(text, style = inter(14.sp, if (loud) 700 else 400, if (loud) Brand.danger else Brand.body)) }
        company.notes?.takeIf(String::isNotBlank)?.let { notes ->
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.well).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(app.t("courier.notesTitle"), style = inter(12.sp, 700, Brand.navy))
                Text(notes, style = inter(13.sp, 400, Brand.body))
            }
        }
    }
}

/** The facts' lines, each with whether it needs looking at (a licence that has passed). */
internal fun courierFacts(app: AppModel, company: CourierDetails): List<Pair<String, Boolean>> {
    val facts = mutableListOf<Pair<String, Boolean>>()
    val zones = app.kuwait.governorates
    fun zone(id: String) = zones.firstOrNull { it.id == id }?.label(app.language) ?: id
    company.governorate?.takeIf(String::isNotBlank)?.let { facts += app.t("courier.factOffice", "area" to zone(it)) to false }
    val areas = company.areas.orEmpty()
    if (areas.isNotEmpty() && areas.size < CourierRules.governorates.size) facts += app.t("courier.factCovers", "areas" to app.list(areas.map(::zone))) to false
    val days = CourierRules.weekDays.filter { company.workDays?.contains(it) == true }.map { weekDayName(it, app.language, short = true) }
    val hours = listOfNotNull(company.worksFrom?.take(5), company.worksUntil?.take(5))
    if (days.isNotEmpty() || hours.size == 2) {
        facts += (listOfNotNull(app.list(days).takeIf(String::isNotEmpty)) + if (hours.size == 2) listOf(latin("${hours[0]}–${hours[1]}")) else emptyList()).joinToString(" ") to false
    }
    if (!company.collectsCash) facts += app.t("courier.factNoCash") to false
    else company.cashLimit?.let(Money::parse)?.let { facts += app.t("courier.factCashUpTo", "amount" to app.money(it)) to false }
    company.commercialRegistration?.takeIf(String::isNotBlank)?.let { facts += app.t("courier.factCr", "number" to latin(it)) to false }
    val state = CourierRules.licenceState(company.licenceExpiresOn, kuwaitToday().toString())
    company.licenceExpiresOn?.takeIf { state != "none" }?.let { day ->
        val key = when (state) {
            "expired" -> "courier.licenceExpired"
            "soon" -> "courier.licenceSoon"
            else -> "courier.licenceValid"
        }
        facts += app.t(key, "date" to shopDay(day, app.language)) to (state == "expired")
    }
    company.payoutIban?.takeIf { it.length > 8 }?.let { facts += app.t("courier.factPayout", "iban" to latin("${it.take(4)} •••• ${it.takeLast(4)}")) to false }
    return facts
}

/** A week day's name in the page's language. */
internal fun weekDayName(day: String, language: Language, short: Boolean): String {
    val index = CourierRules.weekDays.indexOf(day).coerceAtLeast(0)
    val dayOfWeek = DayOfWeek.SUNDAY.plus(index.toLong())
    val locale = Locale.forLanguageTag(if (language.isRightToLeft) "ar-KW-u-nu-latn" else "en-GB")
    return dayOfWeek.getDisplayName(if (short) TextStyle.SHORT else TextStyle.FULL, locale)
}

/** The times a working day may start or end, every half hour, and the one already chosen if it falls between. */
private fun halfHours(current: String): List<String> {
    val steps = (0 until 48).map { "%02d:%02d".format(it / 2, (it % 2) * 30) }
    return if (current.isEmpty() || current in steps) steps else (steps + current).sorted()
}

/**
 * A company's details, for a new company and for changing one: grouped by
 * what they are for, every box held to `CourierRules.problems` with its
 * problem said under it on Save. Before 0097 it is the four fields the table
 * had.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CourierForm(
    title: String,
    initial: CourierDraft,
    ready: Boolean,
    saveLabel: String,
    reveal: () -> Unit,
    cancel: () -> Unit,
    save: suspend (CourierDraft) -> Boolean,
) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var draft by remember { mutableStateOf(initial) }
    var tried by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var pickingDay by remember { mutableStateOf(false) }
    val problems = CourierRules.problems(draft)
    fun shown(field: CourierRules.Field): String? = if (tried) problems[field]?.let { app.t(CourierRules.key(it)) } else null
    fun optional(key: String) = "${app.t(key)} (${app.t("admin.optional")})"
    val zones = app.kuwait.governorates

    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(title, style = inter(18.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        FormSection(app.t("courier.sectionCompany")) {
            LabeledField(app.t("dispatch.companyName"), draft.name, { v -> draft = draft.copy(name = v.take(CourierRules.Limits.NAME)) }, problem = shown(CourierRules.Field.NAME))
            LabeledField(optional("dispatch.companyNameAr"), draft.nameAr, { v -> draft = draft.copy(nameAr = v.take(CourierRules.Limits.NAME_AR)) })
            if (ready) LabeledField(optional("courier.contactName"), draft.contactName, { v -> draft = draft.copy(contactName = v.take(CourierRules.Limits.CONTACT_NAME)) })
            LabeledField(
                optional("dispatch.companyPhone"), draft.contactPhone, { v -> draft = draft.copy(contactPhone = v.take(CourierRules.Limits.CONTACT_PHONE)) },
                keyboard = KeyboardType.Phone, problem = shown(CourierRules.Field.CONTACT_PHONE), ltr = true,
            )
            LabeledField(
                optional("dispatch.companyEmail"), draft.contactEmail, { v -> draft = draft.copy(contactEmail = v.take(CourierRules.Limits.CONTACT_EMAIL)) },
                keyboard = KeyboardType.Email, problem = shown(CourierRules.Field.CONTACT_EMAIL), ltr = true,
            )
        }
        if (ready) {
            FormSection(app.t("courier.sectionOffice")) {
                LabeledField(optional("courier.addressLine"), draft.addressLine, { v -> draft = draft.copy(addressLine = v.take(CourierRules.Limits.ADDRESS_LINE)) })
                Text(optional("courier.governorate"), style = inter(14.sp, 600, Brand.ink))
                MenuChoice(
                    zones.firstOrNull { it.id == draft.governorate }?.label(app.language) ?: app.t("courier.chooseGovernorate"),
                    app.t("courier.governorate"),
                    listOf("" to app.t("courier.chooseGovernorate")) + CourierRules.governorates.map { id -> id to (zones.firstOrNull { it.id == id }?.label(app.language) ?: id) },
                ) { draft = draft.copy(governorate = it) }
            }
            FormSection(app.t("courier.sectionPapers")) {
                LabeledField(optional("courier.commercialRegistration"), draft.commercialRegistration, { v -> draft = draft.copy(commercialRegistration = v.take(CourierRules.Limits.COMMERCIAL_REGISTRATION)) }, ltr = true)
                LabeledField(optional("courier.tradeLicence"), draft.tradeLicence, { v -> draft = draft.copy(tradeLicence = v.take(CourierRules.Limits.TRADE_LICENCE)) }, ltr = true)
                SwitchLine(app.t("courier.licenceExpiresOn"), draft.licenceExpiresOn.isNotEmpty()) { on ->
                    draft = draft.copy(licenceExpiresOn = if (on) draft.licenceExpiresOn.ifEmpty { kuwaitToday().toString() } else "")
                }
                if (draft.licenceExpiresOn.isNotEmpty()) {
                    OutlineButton(shopDay(draft.licenceExpiresOn, app.language)) { pickingDay = true }
                    shown(CourierRules.Field.LICENCE_EXPIRES_ON)?.let { Problem(it) }
                }
            }
            FormSection(app.t("courier.sectionWork")) {
                ChoiceChips(
                    app.t("courier.areas"), app.t("courier.areasHint"),
                    CourierRules.governorates.map { id -> id to (zones.firstOrNull { it.id == id }?.label(app.language) ?: id) }, draft.areas,
                ) { id -> draft = draft.copy(areas = CourierRules.toggled(draft.areas, id, CourierRules.governorates)) }
                ChoiceChips(
                    app.t("courier.workDays"), null, CourierRules.weekDays.map { it to weekDayName(it, app.language, short = false) }, draft.workDays,
                ) { day -> draft = draft.copy(workDays = CourierRules.toggled(draft.workDays, day, CourierRules.weekDays)) }
                SwitchLine(app.t("courier.workingHours"), draft.worksFrom.isNotEmpty()) { on ->
                    draft = draft.copy(worksFrom = if (on) "09:00" else "", worksUntil = if (on) "21:00" else "")
                }
                if (draft.worksFrom.isNotEmpty() || draft.worksUntil.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(app.t("courier.worksFrom"), style = inter(13.sp, 600, Brand.muted))
                            MenuChoice(latin(draft.worksFrom.ifEmpty { "—" }), app.t("courier.worksFrom"), halfHours(draft.worksFrom).map { it to latin(it) }) { draft = draft.copy(worksFrom = it) }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(app.t("courier.worksUntil"), style = inter(13.sp, 600, Brand.muted))
                            MenuChoice(latin(draft.worksUntil.ifEmpty { "—" }), app.t("courier.worksUntil"), halfHours(draft.worksUntil).map { it to latin(it) }) { draft = draft.copy(worksUntil = it) }
                        }
                    }
                    (shown(CourierRules.Field.WORKS_FROM) ?: shown(CourierRules.Field.WORKS_UNTIL))?.let { Problem(it) }
                }
            }
            FormSection(app.t("courier.sectionVehicles")) {
                CourierRules.vehicles.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { vehicle ->
                            val on = vehicle in draft.vehicles
                            Text(
                                app.t(DispatchWords.vehicleKey(vehicle)), style = inter(14.sp, 700, if (on) Brand.navy else Brand.body),
                                modifier = Modifier.weight(1f).heightIn(min = 56.dp).clip(RoundedCornerShape(14.dp))
                                    .background(if (on) Brand.tint else Brand.surface)
                                    .border(if (on) 2.dp else 1.dp, if (on) Brand.navy else Brand.cardLine, RoundedCornerShape(14.dp))
                                    .toggleable(value = on, role = Role.Checkbox) { draft = draft.copy(vehicles = CourierRules.toggled(draft.vehicles, vehicle, CourierRules.vehicles)) }
                                    .padding(horizontal = 12.dp, vertical = 18.dp),
                            )
                        }
                    }
                }
            }
            FormSection(app.t("courier.sectionCash")) {
                SwitchLine(app.t("courier.collectsCash"), draft.collectsCash) { draft = draft.copy(collectsCash = it) }
                if (draft.collectsCash) {
                    LabeledField(
                        optional("courier.cashLimit"), draft.cashLimit, { v -> draft = draft.copy(cashLimit = v.take(20)) },
                        keyboard = KeyboardType.Decimal, problem = shown(CourierRules.Field.CASH_LIMIT), ltr = true,
                    )
                    Text(app.t("courier.cashLimitHint"), style = inter(12.sp, 400, Brand.muted))
                }
            }
            FormSection(app.t("courier.sectionPayout")) {
                LabeledField(
                    optional("courier.payoutIban"), draft.payoutIban, { v -> draft = draft.copy(payoutIban = v.take(42)) },
                    problem = shown(CourierRules.Field.PAYOUT_IBAN), ltr = true,
                )
                StoreRules.ibanReadAs(draft.payoutIban)?.let { Text(app.t("admin.ibanReadAs", "iban" to latin(it)), style = inter(12.sp, 400, Brand.muted)) }
                LabeledField(optional("courier.payoutAccountName"), draft.payoutAccountName, { v -> draft = draft.copy(payoutAccountName = v.take(CourierRules.Limits.PAYOUT_ACCOUNT_NAME)) })
            }
            FormSection(app.t("courier.notes")) {
                Notes(optional("courier.notes"), draft.notes) { v -> draft = draft.copy(notes = v.take(CourierRules.Limits.NOTES)) }
                Text(app.t("courier.notesHint"), style = inter(12.sp, 400, Brand.muted))
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            NavyButton(saveLabel, enabled = !saving) {
                tried = true
                val fine = problems.isEmpty() || (!ready && CourierRules.basicsFine(draft))
                if (!fine) { reveal(); return@NavyButton }
                saving = true
                scope.launch {
                    try { save(draft) } finally { saving = false }
                }
            }
            OutlineButton(app.t("common.cancel"), enabled = !saving, onClick = cancel)
        }
    }

    if (pickingDay) {
        ReleaseDayPicker(draft.licenceExpiresOn.ifEmpty { null }, onDismiss = { pickingDay = false }, pastToo = true) { day ->
            draft = draft.copy(licenceExpiresOn = day)
            pickingDay = false
        }
    }
}

/** A group of the form's boxes under its name. */
@Composable
private fun FormSection(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.well).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, style = inter(15.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        content()
    }
}

/** A line the whole of which turns its switch. */
@Composable
private fun SwitchLine(label: String, on: Boolean, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = on, role = Role.Switch, onValueChange = change).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = inter(14.sp, 600, Brand.ink), modifier = Modifier.weight(1f))
        Spacer(Modifier.width(10.dp))
        Switch(checked = on, onCheckedChange = null, colors = SwitchDefaults.colors(checkedTrackColor = Brand.control))
    }
}

/** Several choices, each a chip the press turns on or off. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChoiceChips(legend: String, hint: String?, options: List<Pair<String, String>>, chosen: List<String>, toggle: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(legend, style = inter(14.sp, 600, Brand.ink))
        hint?.let { Text(it, style = inter(12.sp, 400, Brand.muted)) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (id, word) -> Chip(word, id in chosen) { toggle(id) } }
        }
    }
}

@Composable
private fun Problem(text: String) {
    Text(text, style = inter(13.sp, 600, Brand.danger))
}

/** NetLet's own notes, a box of several lines. */
@Composable
private fun Notes(label: String, value: String, onChange: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = inter(14.sp, 600, Brand.ink))
        BasicTextField(
            value = value,
            onValueChange = onChange,
            textStyle = inter(15.sp, 400, Brand.ink).copy(textDirection = androidx.compose.ui.text.style.TextDirection.Content),
            cursorBrush = SolidColor(Brand.navy),
            modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp).clip(RoundedCornerShape(14.dp)).background(CalmField)
                .border(1.dp, CalmRim, RoundedCornerShape(14.dp)).semantics { contentDescription = label }.padding(14.dp),
        )
    }
}

/**
 * A company's drivers: who has a login, a new login made and handed over,
 * and an account that already exists attached. Each login offers "Send a
 * password link" where it has an email.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CourierDrivers(courierId: Int, changed: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var members by remember(courierId) { mutableStateOf<List<CourierMember>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var making by remember { mutableStateOf(false) }
    var attaching by remember { mutableStateOf(false) }
    var account by remember { mutableStateOf("") }
    var tried by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<CourierMember?>(null) }

    suspend fun load() {
        try {
            members = app.client.call(CourierApi.members, CourierApi.CourierId(courierId))
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            if (members == null) members = emptyList()
        }
    }

    fun act(done: String?, call: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                call()
                done?.let { app.toast(app.t(it)) }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                app.toast(saveRefusal(app, error))
            } finally { busy = false }
        }
    }

    LaunchedEffect(courierId) { load() }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(app.t("courier.drivers"), style = inter(16.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        val shown = members
        when {
            shown == null -> Skeleton(Modifier.fillMaxWidth().height(48.dp))
            shown.isEmpty() -> Text(app.t("courier.noDrivers"), style = inter(13.sp, 400, Brand.muted))
            else -> shown.forEach { member ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    androidx.compose.foundation.layout.Box(
                        Modifier.size(40.dp).clip(CircleShape).background(Brand.tint).clearAndSetSemantics { },
                        contentAlignment = Alignment.Center,
                    ) { Text(member.shownName.take(1).uppercase(), style = inter(15.sp, 800, Brand.navy)) }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        member.name?.takeIf(String::isNotBlank)?.let { Text(it, style = inter(14.sp, 600, Brand.ink)) }
                        member.contact?.let { Text(latin(it), style = inter(12.sp, 400, Brand.muted), maxLines = 1) }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (member.email != null) OutlineButton(app.t("courier.sendReset"), enabled = !busy) {
                        act(null) {
                            val answer = app.client.call(CourierApi.sendDriverReset, CourierApi.Reset(courierId, member.userId, app.language.code))
                            app.toast(if (answer.sent) app.t("admin.resetSentTo", "email" to latin(answer.email.orEmpty())) else app.t("admin.resetNotConfigured"))
                        }
                    }
                    DangerButton(app.t("admin.removeMember"), enabled = !busy) { removing = member }
                }
            }
        }
        if (making) {
            NewDriverForm(courierId, done = { making = false }) {
                scope.launch { load() }
                changed()
            }
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NavyButton(app.t("courier.newDriver")) { making = true }
                OutlineButton(app.t("courier.attachExisting")) { attaching = !attaching }
            }
        }
        if (attaching && !making) {
            LabeledField(
                app.t("admin.accountField"), account, { account = it }, keyboard = KeyboardType.Email, ltr = true,
                problem = if (tried) AccountTyped.problem(account)?.let { app.t(it) } else null,
            )
            Text(app.t("dispatch.addMemberNoteNumber"), style = inter(12.sp, 400, Brand.muted))
            OutlineButton(app.t("dispatch.addMember"), enabled = !busy) {
                tried = true
                if (AccountTyped.problem(account) != null) return@OutlineButton
                act("dispatch.memberAdded") {
                    app.client.call(CourierApi.addMember, CourierApi.Account(courierId, account.trim()))
                    account = ""
                    tried = false
                    attaching = false
                    load()
                    changed()
                }
            }
        }
    }

    removing?.let { member ->
        AskFirst(
            app.t("dispatch.removeMemberTitle", "name" to "⁨${member.shownName}⁩"), app.t("dispatch.removeMemberBody"),
            app.t("admin.removeMember"), danger = true, onDismiss = { removing = null },
        ) {
            removing = null
            act("dispatch.memberRemoved") {
                app.client.call(CourierApi.removeMember, CourierApi.Member(courierId, member.userId))
                load()
                changed()
            }
        }
    }
}

/** The delivery portal's address, from the shop's own. */
internal fun deliveryHost(): String {
    val shop = runCatching { java.net.URI(BuildConfig.API_BASE_URL).host }.getOrNull()?.removePrefix("www.")?.takeIf(String::isNotBlank) ?: "netlet.net"
    return "delivery.$shop"
}

/**
 * A driver's login, made in one step and then handed over: where to sign in,
 * the email and the password, with Copy and Share — once, from what was typed
 * here; NetLet keeps no copy it could show again.
 */
@Composable
private fun NewDriverForm(courierId: Int, done: () -> Unit, made: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var tried by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var handOver by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    var copied by remember { mutableStateOf(false) }
    val host = deliveryHost()

    val given = handOver
    if (given != null) {
        // The password is on screen: not in a screenshot or the recent apps.
        SecureWhileShown()
        val text = app.t("courier.handText", "url" to "https://$host", "email" to given.second, "password" to given.third)
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brand.surface).border(2.dp, Brand.navy, RoundedCornerShape(18.dp)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(app.t("courier.handTitle", "name" to "⁨${given.first}⁩"), style = inter(17.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
            listOf("courier.handWhere" to host, "courier.handEmail" to given.second, "courier.handPassword" to given.third).forEach { (key, value) ->
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.well).padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(app.t(key), style = inter(12.sp, 700, Brand.muted))
                    Text(latin(value), style = inter(16.sp, 700, Brand.navy))
                }
            }
            Text(app.t("courier.handOnce"), style = inter(12.sp, 400, Brand.muted))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlineButton(app.t(if (copied) "courier.handCopied" else "courier.handCopy"), Modifier.weight(1f)) {
                    copySecret(context, app.t("courier.handTitle", "name" to given.first), text)
                    copied = true
                    app.toast(app.t("courier.handCopied"))
                }
                OutlineButton(app.t("courier.handShare"), Modifier.weight(1f)) {
                    copied = true
                    shareWords(context, app.t("courier.handShare"), text)
                }
            }
            NavyButton(app.t("courier.handDone"), Modifier.fillMaxWidth(), onClick = done)
        }
        return
    }

    val nameProblem = if (tried && name.isBlank()) app.t("courier.driverNameNeeded") else null
    val emailProblem = if (tried) StoreRules.requiredEmailProblem(email)?.let { app.t(it) } else null
    val passwordProblem = if (tried && !app.passwords.check(password).acceptable) app.t("admin.formNeedPassword", "min" to app.reference.rules.minPasswordLength.toString()) else null
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.well).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(app.t("courier.newDriver"), style = inter(15.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        Text(app.t("courier.newDriverNote", "host" to latin(host)), style = inter(13.sp, 400, Brand.muted))
        LabeledField(app.t("courier.driverName"), name, { name = it.take(255) }, problem = nameProblem)
        LabeledField(app.t("courier.driverEmail"), email, { email = it.take(320) }, keyboard = KeyboardType.Email, problem = emailProblem, ltr = true)
        LabeledField(app.t("courier.driverPassword"), password, { password = it.take(200) }, keyboard = KeyboardType.Password, problem = passwordProblem, ltr = true)
        OutlineButton(app.t("courier.suggestPassword")) { password = CourierRules.makePassword({ app.passwords.check(it).acceptable }) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NavyButton(app.t("courier.createDriver"), enabled = !busy) {
                tried = true
                if (name.isBlank() || StoreRules.requiredEmailProblem(email) != null || !app.passwords.check(password).acceptable) return@NavyButton
                busy = true
                scope.launch {
                    try {
                        val answer = app.client.call(CourierApi.addNewDriver, CourierApi.NewDriver(courierId, name.trim(), email.trim(), password))
                        app.toast(app.t("courier.driverCreated"))
                        handOver = Triple(name.trim(), answer.email, password)
                        made()
                    } catch (error: Throwable) {
                        if (error is CancellationException) throw error
                        app.toast(saveRefusal(app, error))
                    } finally { busy = false }
                }
            }
            OutlineButton(app.t("common.cancel"), enabled = !busy, onClick = done)
        }
    }
}

/** Words handed to the phone's own share sheet. */
private fun shareWords(context: Context, sheetTitle: String, text: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    runCatching { context.startActivity(Intent.createChooser(send, sheetTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
