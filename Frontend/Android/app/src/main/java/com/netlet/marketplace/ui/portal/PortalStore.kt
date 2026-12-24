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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.model.CommissionWords
import com.netlet.marketplace.model.DeliveryCompany
import com.netlet.marketplace.model.StoreDetail
import com.netlet.marketplace.model.StoreRules
import com.netlet.marketplace.model.StoreWarnings
import com.netlet.marketplace.model.UploadPlan
import com.netlet.marketplace.net.StoreApi
import com.netlet.marketplace.ui.rememberOwnState
import com.netlet.marketplace.ui.rememberOwn
import com.netlet.marketplace.ui.Answer
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.shopDate
import com.netlet.marketplace.ui.account.shopDay
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * The boxes of a store's page, filled once from the server, so saving one
 * section never puts back what somebody was typing in another.
 */
private data class StoreDraft(
    val name: String = "",
    val nameAr: String = "",
    val logoUrl: String = "",
    val description: String = "",
    val descriptionAr: String = "",
    val contactEmail: String = "",
    val contactPhone: String = "",
    val governorate: String? = null,
    val addressLine: String = "",
    val licenceNumber: String = "",
    val underPlatformLicence: Boolean = false,
    val discountLicenceNumber: String = "",
    /** The permit's last day, `yyyy-mm-dd` on Kuwait's calendar, or none. */
    val expires: String? = null,
    val deliverySpeed: String? = null,
    val deliveryFlat: String = "",
    val deliveryFreeOver: String = "",
    val deliveryProvider: String = "",
    val fastDeliveryFee: String = "",
    val fastDeliverySpeed: String? = null,
    val ownDelivery: Boolean = false,
    val deliveryCourierId: Int? = null,
    val subscriptionPercent: String = "",
    val payoutIban: String = "",
    val percent: String = "",
    val fixed: String = "",
) {
    companion object {
        fun of(store: StoreDetail) = StoreDraft(
            name = store.name, nameAr = store.nameAr.orEmpty(), logoUrl = store.logoUrl.orEmpty(),
            description = store.description.orEmpty(), descriptionAr = store.descriptionAr.orEmpty(),
            contactEmail = store.contactEmail.orEmpty(), contactPhone = store.contactPhone.orEmpty(),
            governorate = store.governorate, addressLine = store.addressLine.orEmpty(),
            licenceNumber = store.licenceNumber.orEmpty(), underPlatformLicence = store.underPlatformLicence == true,
            discountLicenceNumber = store.discountLicenceNumber.orEmpty(),
            expires = store.discountLicenceExpiresAt?.let(StoreRules::kuwaitDay),
            deliverySpeed = store.deliverySpeed, deliveryFlat = store.deliveryFlat.orEmpty(),
            deliveryFreeOver = store.deliveryFreeOver.orEmpty(), deliveryProvider = store.deliveryProvider.orEmpty(),
            fastDeliveryFee = store.fastDeliveryFee.orEmpty(), fastDeliverySpeed = store.fastDeliverySpeed,
            ownDelivery = store.deliveryMode == "own", deliveryCourierId = store.deliveryCourierId,
            subscriptionPercent = store.subscriptionPercent.orEmpty(), payoutIban = store.payoutIban.orEmpty(),
            percent = store.commissionPercent, fixed = store.commissionFixed.orEmpty(),
        )
    }
}

/**
 * One store — the web's `/admin/vendors/:id` and the iPhone's
 * `PortalStoreView`: its figures, what it still lacks, and sections that each
 * save only their own fields, so fixing a phone number never rewrites the
 * payout account on the way past. Status, publishing without review and the
 * badge save as they change. Each section asks the capability its own save
 * asks, so a role that reads stores and edits none sees no Save the server
 * would refuse.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PortalStore(go: Go, vendorId: Int) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val stateAnswer = rememberOwn("PortalStore.state", vendorId) { Answer<StoreDetail?>() }
    val state by stateAnswer
    // Kept with the page: a look at the store's products, and what was typed is still in the boxes.
    var draft by rememberOwnState("PortalStore.draft", vendorId) { StoreDraft() }
    var saving by remember(vendorId) { mutableStateOf<String?>(null) }
    var tried by remember(vendorId) { mutableStateOf(setOf<String>()) }
    var companies by rememberOwnState<List<DeliveryCompany>>("PortalStore.companies", vendorId) { emptyList() }
    var warnings by rememberOwnState<StoreWarnings?>("PortalStore.warnings", vendorId) { null }
    var choosingDay by remember(vendorId) { mutableStateOf(false) }
    // What the saver types to say it is them when the payout account moves, and the server's refusal of it.
    var ibanConfirm by remember(vendorId) { mutableStateOf("") }
    var confirmRefusal by remember(vendorId) { mutableStateOf<String?>(null) }
    fun may(capability: String) = app.sellerCan(capability, vendorId)

    suspend fun load() {
        stateAnswer.ask {
            app.client.call(StoreApi.get, StoreApi.StoreId(vendorId)).also { if (state !is LoadState.Loaded && it != null) draft = StoreDraft.of(it) }
        }
        if (state is LoadState.Loaded && !may("vendor.approve")) warnings = runCatching { app.client.call(StoreApi.warnings, StoreApi.WarningScope(vendorId)) }.getOrNull() ?: warnings
    }
    // Who is asking can arrive after the page opens: what each section reads is asked again once it is known.
    LaunchedEffect(vendorId, app.seller) {
        load()
        if (may("delivery.view")) companies = runCatching { app.client.call(StoreApi.deliveryCompanies) }.getOrDefault(companies)
    }

    fun act(key: String, done: String = "admin.saved", work: suspend () -> Unit) {
        saving = key
        scope.launch {
            try {
                work()
                app.toast(app.t(done))
                load()
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
                app.toast(saveRefusal(app, failure))
            } finally { saving = null }
        }
    }
    fun save(key: String, fields: Map<String, Any?>) = act(key) { app.client.call(StoreApi.updateProfile, StoreApi.patch(vendorId, fields)) }
    fun said(section: String, problem: String?): String? = if (section in tried && problem != null) app.t(problem) else null

    val store = (state as? LoadState.Loaded)?.data
    PortalFrame(go, store?.let { "⁨${if (app.language.isRightToLeft) it.nameAr?.takeIf(String::isNotBlank) ?: it.name else it.name}⁩" } ?: app.t("admin.vendors"), null) {
        when (val current = state) {
            is LoadState.Loaded -> {
                val shown = current.data
                if (shown == null) {
                    item(key = "missing") {
                        Text(app.t("admin.storeNotFound"), style = inter(15.sp, 500, Brand.body), textAlign = TextAlign.Center, modifier = PortalCard.padding(20.dp))
                    }
                    return@PortalFrame
                }
                item(key = "header") { StoreHeader(app, shown, go, vendorId, ::may) }
                item(key = "stats") { StoreStats(app, shown, go, vendorId, ::may) }
                if (shown.missing.isNotEmpty()) item(key = "lacks") {
                    StoreNotice(app.t("admin.missingList", "fields" to shown.missing.joinToString(if (app.language.isRightToLeft) "، " else ", ") { app.t(it) }), warning = true)
                }
                item(key = "profile") {
                    val nameProblem = if (draft.name.isBlank()) "admin.storeNeedName" else null
                    val logoProblem = StoreRules.logoUrlProblem(draft.logoUrl)
                    Section(app.t("admin.sectionProfile"), app.t("admin.sectionProfileNote"), may("stores.manage"), saving, "profile", onSave = {
                        if (nameProblem != null || logoProblem != null) { tried = tried + "profile"; return@Section }
                        tried = tried - "profile"
                        save("profile", mapOf("name" to draft.name, "nameAr" to draft.nameAr, "logoUrl" to draft.logoUrl, "description" to draft.description, "descriptionAr" to draft.descriptionAr))
                    }) { editable ->
                        LabeledField(label = app.t("admin.storeName"), value = draft.name, onChange = { draft = draft.copy(name = it.take(255)) }, problem = said("profile", nameProblem), enabled = editable)
                        LabeledField(label = app.t("admin.storeNameAr"), value = draft.nameAr, onChange = { draft = draft.copy(nameAr = it.take(255)) }, enabled = editable)
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            LabeledField(
                                label = app.t("admin.logoUrl"), value = draft.logoUrl, onChange = { draft = draft.copy(logoUrl = it.take(2000)) },
                                keyboard = KeyboardType.Uri, placeholder = "https://", problem = said("profile", logoProblem), ltr = true, enabled = editable,
                                modifier = Modifier.weight(1f),
                            )
                            Box(Modifier.padding(bottom = 4.dp)) { StoreAvatar(draft.name.ifBlank { shown.name }, draft.logoUrl.trim().takeIf { logoProblem == null }) }
                        }
                        LabeledField(label = app.t("admin.storeDescription"), value = draft.description, onChange = { draft = draft.copy(description = it.take(4000)) }, enabled = editable)
                        LabeledField(label = app.t("admin.storeDescriptionAr"), value = draft.descriptionAr, onChange = { draft = draft.copy(descriptionAr = it.take(4000)) }, enabled = editable)
                    }
                }
                item(key = "contact") {
                    val phoneProblem = if (draft.contactPhone.isBlank() || StoreRules.isValidKuwaitPhone(draft.contactPhone)) null else "admin.invalidPhone"
                    val emailProblem = StoreRules.optionalEmailProblem(draft.contactEmail)
                    Section(app.t("admin.sectionContact"), app.t("admin.sectionContactNote"), may("stores.manage"), saving, "contact", onSave = {
                        if (phoneProblem != null || emailProblem != null) { tried = tried + "contact"; return@Section }
                        tried = tried - "contact"
                        save("contact", mapOf("contactEmail" to draft.contactEmail, "contactPhone" to draft.contactPhone, "governorate" to draft.governorate, "addressLine" to draft.addressLine))
                    }) { editable ->
                        LabeledField(label = app.t("admin.contactEmail"), value = draft.contactEmail, onChange = { draft = draft.copy(contactEmail = it.take(320)) }, keyboard = KeyboardType.Email, problem = said("contact", emailProblem), ltr = true, enabled = editable)
                        // A phone's problem is said as it is typed.
                        LabeledField(label = app.t("admin.contactPhone"), value = draft.contactPhone, onChange = { draft = draft.copy(contactPhone = it.take(32)) }, keyboard = KeyboardType.Phone, problem = phoneProblem?.let(app::t), ltr = true, enabled = editable)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(app.t("admin.governorate"), style = inter(14.sp, 600, Brand.ink))
                            val zones = listOf<Pair<String?, String>>(null to app.t("admin.notSet")) + app.kuwait.governorates.map { it.id to it.label(app.language) }
                            val shownZone = zones.firstOrNull { it.first == draft.governorate }?.second ?: app.t("admin.notSet")
                            if (editable) MenuChoice(shownZone, app.t("admin.governorate"), zones) { draft = draft.copy(governorate = it) }
                            else Text(shownZone, style = inter(14.sp, 400, Brand.body))
                        }
                        LabeledField(label = app.t("admin.addressLine"), value = draft.addressLine, onChange = { draft = draft.copy(addressLine = it.take(500)) }, enabled = editable)
                    }
                }
                item(key = "licences") {
                    Section(app.t("admin.sectionLicences"), app.t("admin.discountLicenceHint"), may("stores.manage"), saving, "licences", onSave = {
                        save(
                            "licences",
                            mapOf(
                                "licenceNumber" to draft.licenceNumber, "underPlatformLicence" to draft.underPlatformLicence,
                                "discountLicenceNumber" to draft.discountLicenceNumber, "discountLicenceExpiresAt" to draft.expires,
                            ),
                        )
                    }) { editable ->
                        PermitLine(app, shown)
                        LabeledField(label = app.t("admin.licenceNumber"), value = draft.licenceNumber, onChange = { draft = draft.copy(licenceNumber = it.take(60)) }, ltr = true, enabled = editable)
                        SwitchRow(app.t("admin.underPlatformLicence"), app.t("admin.underPlatformLicenceHint"), draft.underPlatformLicence, editable) { draft = draft.copy(underPlatformLicence = it) }
                        LabeledField(label = app.t("admin.discountLicence"), value = draft.discountLicenceNumber, onChange = { draft = draft.copy(discountLicenceNumber = it.take(120)) }, ltr = true, enabled = editable)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(app.t("admin.discountLicenceExpires"), style = inter(14.sp, 600, Brand.ink))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlineButton(draft.expires?.let { shopDay(it, app.language) } ?: app.t("admin.codeNoEnd"), enabled = editable) { choosingDay = true }
                                if (draft.expires != null && editable) OutlineButton(app.t("admin.codeNoEnd")) { draft = draft.copy(expires = null) }
                            }
                        }
                    }
                }
                // The papers themselves — the scans of what the card above records by number.
                if (may("vendor.editProfile")) item(key = "documents") { StoreDocumentsCard(vendorId, netletView = true) }
                item(key = "delivery") {
                    val amountProblems = listOf(draft.deliveryFlat, draft.deliveryFreeOver, draft.fastDeliveryFee).map(CommissionWords::fixedProblem)
                    Section(app.t("admin.sectionDelivery"), app.t("admin.sectionDeliveryNote"), may("stores.manage"), saving, "delivery", onSave = {
                        if (amountProblems.any { it != null }) { tried = tried + "delivery"; return@Section }
                        tried = tried - "delivery"
                        save(
                            "delivery",
                            mapOf(
                                "deliverySpeed" to draft.deliverySpeed, "deliveryFlat" to UploadPlan.figure(draft.deliveryFlat),
                                "deliveryFreeOver" to UploadPlan.figure(draft.deliveryFreeOver), "deliveryProvider" to draft.deliveryProvider,
                                "fastDeliveryFee" to UploadPlan.figure(draft.fastDeliveryFee), "fastDeliverySpeed" to draft.fastDeliverySpeed,
                                "deliveryMode" to if (draft.ownDelivery) "own" else "netlet",
                                "deliveryCourierId" to if (draft.ownDelivery) draft.deliveryCourierId else null,
                            ),
                        )
                    }) { editable ->
                        val speeds = app.reference.editor.deliverySpeeds
                        SpeedChoice(app, app.t("admin.fieldDeliverySpeed"), draft.deliverySpeed, speeds, editable) { draft = draft.copy(deliverySpeed = it) }
                        AmountField(app, app.t("admin.fieldDeliveryFlat"), app.t("admin.fieldDeliveryFlatHint"), draft.deliveryFlat, said("delivery", amountProblems[0]), editable) { draft = draft.copy(deliveryFlat = it) }
                        AmountField(app, app.t("admin.fieldDeliveryFreeOver"), app.t("admin.fieldDeliveryFreeOverHint"), draft.deliveryFreeOver, said("delivery", amountProblems[1]), editable) { draft = draft.copy(deliveryFreeOver = it) }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            LabeledField(label = app.t("admin.fieldDeliveryProvider"), value = draft.deliveryProvider, onChange = { draft = draft.copy(deliveryProvider = it.take(120)) }, enabled = editable)
                            Text(app.t("admin.fieldDeliveryProviderHint"), style = inter(12.sp, 400, Brand.muted))
                        }
                        // The fast trip (3.2.5): a fee of its own, charged per fast parcel, and the band it promises. Blank is no fast option.
                        AmountField(app, app.t("admin.fieldFastFee"), app.t("admin.fieldFastFeeHint"), draft.fastDeliveryFee, said("delivery", amountProblems[2]), editable) { draft = draft.copy(fastDeliveryFee = it) }
                        SpeedChoice(app, app.t("admin.fieldFastSpeed"), draft.fastDeliverySpeed, speeds.filter { it != "made_to_order" }, editable) { draft = draft.copy(fastDeliverySpeed = it) }
                        // Who carries this store's parcels (3.3.13).
                        Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
                        Text(app.t("admin.deliveryModeTitle"), style = inter(13.sp, 600, Brand.navy))
                        listOf(false, true).forEach { own ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                    .selectable(draft.ownDelivery == own, enabled = editable, role = Role.RadioButton) { draft = draft.copy(ownDelivery = own) }
                                    .padding(vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    Modifier.padding(top = 2.dp).size(20.dp).clip(CircleShape).border(2.dp, Brand.navy, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) { if (draft.ownDelivery == own) Box(Modifier.size(10.dp).clip(CircleShape).background(Brand.navy)) }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(app.t(if (own) "admin.deliveryModeOwn" else "admin.deliveryModeNetlet"), style = inter(14.sp, 600, Brand.navy))
                                    Text(app.t(if (own) "admin.deliveryModeOwnNote" else "admin.deliveryModeNetletNote"), style = inter(12.sp, 400, Brand.muted))
                                }
                            }
                        }
                        if (draft.ownDelivery) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(app.t("admin.deliveryCourier"), style = inter(14.sp, 600, Brand.ink))
                                val choices = listOf<Pair<Int?, String>>(null to app.t("admin.deliveryCourierNone")) +
                                    companies.filter { it.status == "active" || it.id == draft.deliveryCourierId }
                                        .map { it.id to (if (app.language.isRightToLeft) it.nameAr?.takeIf(String::isNotBlank) ?: it.name else it.name) }
                                val shownCompany = choices.firstOrNull { it.first == draft.deliveryCourierId }?.second ?: app.t("admin.deliveryCourierNone")
                                if (editable) MenuChoice(shownCompany, app.t("admin.deliveryCourier"), choices) { draft = draft.copy(deliveryCourierId = it) }
                                else Text(shownCompany, style = inter(14.sp, 400, Brand.body))
                                Text(app.t("admin.deliveryCourierHint"), style = inter(12.sp, 400, Brand.muted))
                            }
                        }
                    }
                }
                // How its shoppers pay it (`storePayments.set`), its own save.
                if (may("vendor.payments")) item(key = "payments") { StorePaymentsCard(vendorId, ownStore = false) }
                item(key = "payouts") {
                    val editable = may("stores.manage")
                    // Only an editor is checked: anybody else reads the account masked, which no IBAN rule would pass.
                    val ibanProblem = if (!editable || draft.payoutIban.isBlank() || StoreRules.isValidIban(draft.payoutIban)) null else "admin.invalidIban"
                    val percentProblem = CommissionWords.percentProblem(draft.subscriptionPercent)
                    // A valid IBAN other than the store's: the edit that sends its money somewhere else, which the saver confirms.
                    val ibanMoves = editable && StoreRules.isValidIban(draft.payoutIban) &&
                        StoreRules.normaliseIban(draft.payoutIban) != StoreRules.normaliseIban(shown.payoutIban.orEmpty())
                    Section(app.t("admin.sectionPayouts"), app.t("admin.sectionPayoutsNote"), editable, saving, "payments", onSave = {
                        if (ibanProblem != null || percentProblem != null) { tried = tried + "payments"; return@Section }
                        tried = tried - "payments"
                        val typed = ibanConfirm.trim()
                        if (ibanMoves && typed.isEmpty()) { confirmRefusal = "payout.confirmNeeded"; return@Section }
                        val fields = buildMap<String, Any?> {
                            put("subscriptionPercent", UploadPlan.figure(draft.subscriptionPercent))
                            put("payoutIban", draft.payoutIban)
                            // Sent only when the account moves: the server takes no null here.
                            if (ibanMoves) put("confirm", typed)
                        }
                        saving = "payments"
                        scope.launch {
                            try {
                                app.client.call(StoreApi.updateProfile, StoreApi.patch(vendorId, fields))
                                app.toast(app.t("admin.saved"))
                                ibanConfirm = ""
                                confirmRefusal = null
                                load()
                            } catch (failure: Throwable) {
                                if (failure is CancellationException) throw failure
                                // A refusal of the confirmation is said under its box, never only in a toast gone a moment later.
                                val key = (failure as? com.netlet.marketplace.net.ApiError)?.sayKey
                                if (key == "payout.confirmNeeded" || key == "payout.confirmWrong") confirmRefusal = key
                                else app.toast(saveRefusal(app, failure))
                            } finally { saving = null }
                        }
                    }) { canEdit ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            LabeledField(
                                label = app.t("admin.subscriptionPercent"), value = draft.subscriptionPercent, onChange = { draft = draft.copy(subscriptionPercent = it.take(8)) },
                                keyboard = KeyboardType.Decimal, problem = said("payments", percentProblem), ltr = true, enabled = canEdit,
                            )
                            Text(app.t("admin.subscriptionPercentHint"), style = inter(12.sp, 400, Brand.muted))
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            LabeledField(
                                label = app.t("admin.payoutIban"), value = draft.payoutIban, onChange = { draft = draft.copy(payoutIban = it.take(42)) },
                                problem = ibanProblem?.let(app::t), ltr = true, enabled = canEdit,
                            )
                            if (canEdit && ibanProblem == null && StoreRules.isValidIban(draft.payoutIban)) StoreRules.ibanReadAs(draft.payoutIban)?.let {
                                Text(app.t("admin.ibanReadAs", "iban" to latin(it)), style = inter(12.sp, 400, Brand.muted))
                            }
                        }
                        if (ibanMoves) Column(Modifier.testTag("store-iban-confirm"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            LabeledField(
                                label = app.t("payout.confirmLabel"), value = ibanConfirm, onChange = { ibanConfirm = it.take(200); confirmRefusal = null },
                                secret = true, problem = confirmRefusal?.let(app::t), ltr = true, enabled = canEdit,
                            )
                            Text(app.t("payout.confirmHint", "hours" to app.reference.portal.payoutHoldHours), style = inter(12.sp, 400, Brand.muted))
                        }
                    }
                }
                item(key = "terms") {
                    val percentProblem = CommissionWords.percentProblem(draft.percent) ?: if (draft.percent.isBlank()) "commission.badPercent" else null
                    val fixedProblem = CommissionWords.fixedProblem(draft.fixed)
                    Section(app.t("admin.commercialTerms"), app.t("admin.sectionTermsNote"), may("vendor.setCommission"), saving, "terms", onSave = {
                        if (percentProblem != null || fixedProblem != null) { tried = tried + "terms"; return@Section }
                        tried = tried - "terms"
                        act("terms") { app.client.call(StoreApi.setCommission, StoreApi.commission(vendorId, UploadPlan.figure(draft.percent).trim(), UploadPlan.figure(draft.fixed))) }
                    }) { canEdit ->
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(app.t("admin.vendorStatus"), style = inter(14.sp, 600, Brand.ink))
                            val statuses = StoreRules.statuses.map { it to app.t(StoreRules.statusKey(it)) }
                            val shownStatus = statuses.firstOrNull { it.first == shown.status }?.second ?: shown.status
                            if (may("vendor.approve") && saving == null) {
                                MenuChoice(shownStatus, app.t("admin.vendorStatus"), statuses) { chosen ->
                                    if (chosen != shown.status) act("status") { app.client.call(StoreApi.setStatus, StoreApi.Status(vendorId, chosen)) }
                                }
                            } else {
                                StatusPill(shownStatus, StoreRules.statusTone(shown.status))
                            }
                            Text(app.t("admin.statusHint"), style = inter(12.sp, 400, Brand.muted))
                        }
                        SwitchRow(app.t("admin.autoPublishLabel"), app.t("admin.autoPublishHint"), shown.autoPublish, saving == null && may("product.review")) { on ->
                            act("autoPublish") { app.client.call(StoreApi.setAutoPublish, StoreApi.AutoPublish(vendorId, on)) }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            LabeledField(
                                label = app.t("admin.commissionPercent"), value = draft.percent, onChange = { draft = draft.copy(percent = it.take(8)) },
                                keyboard = KeyboardType.Decimal, problem = said("terms", percentProblem), ltr = true, enabled = canEdit,
                            )
                            Text(app.t("admin.commissionPercentHint"), style = inter(12.sp, 400, Brand.muted))
                        }
                        LabeledField(
                            label = app.t("admin.commissionFixed"), value = draft.fixed, onChange = { draft = draft.copy(fixed = it.take(14)) },
                            keyboard = KeyboardType.Decimal, placeholder = "0.000", problem = said("terms", fixedProblem), ltr = true, enabled = canEdit,
                        )
                    }
                }
                item(key = "badges") { BadgesCard(app, shown, may("vendor.approve") && saving == null) { next -> act("badges") { app.client.call(StoreApi.setBadges, StoreApi.Badges(vendorId, next)) } } }
                if (may("vendor.approve")) item(key = "warnings") { StoreWarningsCard(vendorId, shown.name, manage = true) }
                else warnings?.takeIf { it.rows.isNotEmpty() }?.let { known -> item(key = "warnings") { StoreWarningsCard(vendorId, shown.name, manage = false, initial = known) } }
                if (may("vendor.viewMembers")) item(key = "team") { StoreTeamSection(vendorId) { scope.launch { load() } } }
            }
            is LoadState.Failed -> item { LoadFailed(current.error) { scope.launch { load() } } }
            else -> items(3) { Skeleton(Modifier.fillMaxWidth().height(160.dp)) }
        }
    }
    if (choosingDay) {
        ReleaseDayPicker(draft.expires, onDismiss = { choosingDay = false }, pastToo = true) { day -> choosingDay = false; draft = draft.copy(expires = day) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StoreHeader(app: AppModel, store: StoreDetail, go: Go, vendorId: Int, may: (String) -> Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StoreAvatar(if (app.language.isRightToLeft) store.nameAr?.takeIf(String::isNotBlank) ?: store.name else store.name, store.logoUrl, 56.dp)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    StatusPill(app.t(StoreRules.statusKey(store.status)), StoreRules.statusTone(store.status))
                    if (store.autoPublish) StatusPill(app.t("admin.autoPublish"), "navy")
                }
                Text(latin("/${store.slug}"), style = inter(12.sp, 400, Brand.muted))
            }
        }
        // Three buttons wrap on a narrow phone rather than squeezing their words.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (may("product.view")) OutlineButton(app.t("admin.viewStoreProducts")) { go.portal("/admin/products?vendor=$vendorId") }
            // What was done to this store and in it, on the trail narrowed to it.
            if (may("audit.view")) OutlineButton(app.t("admin.storeHistory")) { go.portal("/admin/audit?vendor=$vendorId") }
            if (may("product.create")) NavyButton(app.t("admin.addProductToStore")) { go.portal("/admin/products/new?vendor=$vendorId") }
        }
    }
}

@Composable
private fun StoreStats(app: AppModel, store: StoreDetail, go: Go, vendorId: Int, may: (String) -> Boolean) {
    val fixed = store.commissionFixed?.let { Money.parse(it) }?.takeIf { it.fils > 0 }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StoreStat(
                app.t("admin.statProducts"), store.stats.products.toString(), app.t("admin.statLive", "count" to store.stats.live.toString()), Modifier.weight(1f),
                open = if (may("product.view")) ({ go.portal("/admin/products?vendor=$vendorId") }) else null,
            )
            StoreStat(
                app.t("admin.statInReview"), store.stats.inReview.toString(), app.t("admin.statDrafts", "count" to store.stats.drafts.toString()), Modifier.weight(1f),
                open = if (store.stats.inReview > 0 && may("product.review")) ({ go.portal("/admin/review") }) else null,
            )
        }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StoreStat(app.t("admin.statTeam"), store.stats.members.toString(), null, Modifier.weight(1f))
            StoreStat(
                app.t("admin.statCommission"), latin(StoreRules.rateText(store.commissionPercent)),
                fixed?.let { app.t("admin.statCommissionFixed", "amount" to app.money(it)) }, Modifier.weight(1f),
            )
        }
    }
}

/** A figure on a store's page, with a line under it and somewhere to go. */
@Composable
private fun StoreStat(label: String, value: String, note: String?, modifier: Modifier, open: (() -> Unit)? = null) {
    Column(
        modifier.fillMaxWidth().fillMaxHeight().clip(RoundedCornerShape(12.dp)).background(Brand.surface)
            .border(1.dp, Brand.cardLine, RoundedCornerShape(12.dp))
            .then(if (open != null) Modifier.clickable(onClick = open).semantics { role = Role.Button } else Modifier)
            .heightIn(min = 86.dp).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(label, style = inter(12.sp, 600, Brand.muted))
        Text(value, style = inter(20.sp, 800, Brand.navy), maxLines = 1)
        note?.let { Text(it, style = inter(12.sp, 400, Brand.body), maxLines = 2) }
    }
}

/** The permit's state in words, because two boxes and a date are a sum somebody had to do. */
@Composable
private fun PermitLine(app: AppModel, store: StoreDetail) {
    val (text, tone) = when (val permit = StoreRules.permit(store.discountLicenceNumber, store.discountLicenceExpiresAt)) {
        is StoreRules.Permit.Valid -> app.t("admin.permitValid", "date" to shopDate(permit.until, app.language)) to "good"
        StoreRules.Permit.NoExpiry -> app.t("admin.permitNoExpiry") to "good"
        is StoreRules.Permit.Expired -> app.t("admin.permitExpired", "date" to shopDate(permit.on, app.language)) to "danger"
        StoreRules.Permit.Missing -> app.t("admin.permitMissing") to "info"
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(app.t("admin.permitState"), style = inter(12.sp, 600, Brand.muted))
        val (ink, ground) = when (tone) {
            "good" -> Brand.success to Brand.successFill
            "danger" -> Brand.danger to Brand.dangerWash
            else -> Brand.navy to Brand.tint
        }
        Text(text, style = inter(13.sp, 500, ink), modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(ground).padding(10.dp))
    }
}

/**
 * A section of the store's page: its name, what it is for, its boxes, and its
 * own Save, drawn only for somebody who may save it. Saving one section never
 * touches another's fields.
 */
@Composable
private fun Section(
    title: String,
    note: String?,
    editable: Boolean,
    saving: String?,
    key: String,
    onSave: () -> Unit,
    content: @Composable (editable: Boolean) -> Unit,
) {
    val app = LocalApp.current
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = inter(16.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        note?.let { Text(it, style = inter(13.sp, 400, Brand.muted)) }
        content(editable)
        if (editable) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                NavyButton(app.t(if (saving == key) "admin.saving" else "admin.save"), enabled = saving == null, onClick = onSave)
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, hint: String, on: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(on, enabled = enabled, role = Role.Switch, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = inter(14.sp, 600, Brand.ink))
            Text(hint, style = inter(12.sp, 400, Brand.muted))
        }
        Spacer(Modifier.width(10.dp))
        Switch(checked = on, onCheckedChange = null, enabled = enabled, colors = SwitchDefaults.colors(checkedTrackColor = Brand.control))
    }
}

@Composable
private fun SpeedChoice(app: AppModel, label: String, current: String?, speeds: List<String>, editable: Boolean, choose: (String?) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = inter(14.sp, 600, Brand.ink))
        val options = listOf<Pair<String?, String>>(null to app.t("admin.speedUnset")) + speeds.map { it to app.t(StoreRules.speedKey(it)) }
        val shown = options.firstOrNull { it.first == current }?.second ?: app.t("admin.speedUnset")
        if (editable) MenuChoice(shown, label, options, choose = choose) else Text(shown, style = inter(14.sp, 400, Brand.body))
    }
}

@Composable
private fun AmountField(app: AppModel, label: String, hint: String, value: String, problem: String?, editable: Boolean, change: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        LabeledField(label = label, value = value, onChange = { change(it.take(14)) }, keyboard = KeyboardType.Decimal, placeholder = "0.000", problem = problem, ltr = true, enabled = editable)
        Text(hint, style = inter(12.sp, 400, Brand.muted))
    }
}

/** The badge a person awards ("verified"), and the floors the two measured ones are earned by, in words. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BadgesCard(app: AppModel, store: StoreDetail, editable: Boolean, set: (List<String>) -> Unit) {
    val rules = app.reference.portal.badges
    val held = store.awarded(rules.awarded)
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(app.t("admin.badges"), style = inter(16.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        val floor = if (rules.highRatingFloor == Math.rint(rules.highRatingFloor)) rules.highRatingFloor.toInt().toString() else rules.highRatingFloor.toString()
        Text(
            app.t(
                "admin.badgesEarned",
                "rating" to floor, "reviews" to rules.highRatingMinReviews.toString(), "share" to Math.round(rules.fastShare * 100).toString(),
                "hours" to rules.fastHours.toString(), "days" to rules.fastWindowDays.toString(), "deliveries" to rules.fastMinDeliveries.toString(),
            ),
            style = inter(13.sp, 400, Brand.muted),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rules.awarded.forEach { badge ->
                val on = badge in held
                // Held is the navy fill, said to a screen reader as a switch's state; no mark glued to the words.
                val label = app.t(StoreRules.badgeKey(badge))
                val press = { set(if (on) held - badge else held + badge) }
                Box(Modifier.semantics { role = Role.Switch; stateDescription = app.t(if (on) "features.stateOn" else "features.stateOff") }) {
                    if (on) NavyButton(label, enabled = editable, onClick = press) else OutlineButton(label, enabled = editable, onClick = press)
                }
            }
        }
    }
}

@Composable
internal fun StoreNotice(text: String, warning: Boolean = false) {
    Text(
        text, style = inter(13.sp, 500, if (warning) Brand.warningInk else Brand.navy),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (warning) Brand.warningWash else Brand.tint).padding(10.dp),
    )
}

/** An "are you sure" with its verb on the confirm and Cancel the safe answer, the portal's way; an empty [cancel] draws none, for one that only tells. */
@Composable
internal fun AskFirst(title: String, body: String?, confirm: String, danger: Boolean, onDismiss: () -> Unit, cancel: String? = null, onConfirm: () -> Unit) {
    val app = LocalApp.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = inter(18.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() }) },
        text = body?.let { { Text(it, style = inter(15.sp, 400, Brand.body)) } },
        confirmButton = { TextButton(onConfirm) { Text(confirm, style = inter(15.sp, 600, if (danger) Brand.danger else Brand.navy)) } },
        dismissButton = if (cancel?.isEmpty() == true) null else {
            { TextButton(onDismiss) { Text(cancel ?: app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } }
        },
        containerColor = Brand.surface,
    )
}
