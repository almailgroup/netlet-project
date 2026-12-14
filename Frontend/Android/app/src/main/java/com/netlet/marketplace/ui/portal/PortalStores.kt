package com.netlet.marketplace.ui.portal

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.ApplicationDesk
import com.netlet.marketplace.model.CommissionWords
import com.netlet.marketplace.model.PortalPage
import com.netlet.marketplace.model.StoreListPage
import com.netlet.marketplace.model.StoreListRow
import com.netlet.marketplace.model.StoreRules
import com.netlet.marketplace.model.TeamWords
import com.netlet.marketplace.model.UploadPlan
import com.netlet.marketplace.net.StoresApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A store's logo, or its initials on the portal's pale navy (`StoreAvatar`). */
@Composable
internal fun StoreAvatar(name: String, logoUrl: String?, size: Dp = 44.dp) {
    val shape = RoundedCornerShape(size * 0.28f)
    Box(Modifier.size(size).clip(shape).background(Brand.tint), contentAlignment = Alignment.Center) {
        if (!logoUrl.isNullOrBlank()) {
            RemotePhoto(logoUrl, null, Modifier.size(size).padding(size * 0.1f))
        } else {
            val letters = name.split(" ").filter { it.isNotBlank() }.take(2).mapNotNull { it.firstOrNull()?.toString() }.joinToString("").uppercase()
            Text(letters.ifEmpty { "·" }, style = inter((size.value * 0.36f).sp, 700, Brand.navy))
        }
    }
}

/**
 * Every store — the web's `/admin/vendors` and the iPhone's
 * `PortalStoresView`: searched and filtered on the server, each status saying
 * how many stores it holds before it is pressed, and each row its shelf, its
 * team, its rate and what it still lacks.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PortalStores(go: Go, start: PortalPage.Stores) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var filter by remember { mutableStateOf("all") }
    var search by remember { mutableStateOf(start.query.orEmpty()) }
    var page by remember { mutableStateOf(1) }
    var state by remember { mutableStateOf<LoadState<StoreListPage>>(LoadState.Loading) }

    suspend fun load() {
        state = try {
            LoadState.Loaded(app.client.call(StoresApi.list, StoresApi.DeskQuery(page, search.trim().ifEmpty { null }, filter.takeIf { it != "all" })))
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            if (state is LoadState.Loaded) state else LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(filter, page, app.language) { load() }
    LaunchedEffect(search) {
        // A search waits for typing to pause, and starts again at the first page.
        if (state !is LoadState.Loaded) return@LaunchedEffect
        delay(300)
        if (page != 1) page = 1 else load()
    }

    PortalFrame(go, app.t("admin.vendors"), app.t("admin.vendorsIntro")) {
        if (app.sellerCan("stores.manage", null)) item(key = "open") {
            NavyButton(app.t("admin.openStoreButton"), Modifier.fillMaxWidth()) { go.portal("/admin/vendors/new") }
        }
        item(key = "search") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LabeledField(label = app.t("admin.searchStores"), value = search, onChange = { search = it.take(160) })
                Text(app.t("admin.searchStoresHint"), style = inter(12.sp, 400, Brand.muted))
            }
        }
        item(key = "filters") {
            val counts = (state as? LoadState.Loaded)?.data?.counts.orEmpty()
            // The choices wrap onto a second line, never scroll sideways: a cut-off chip reads as broken.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("all", "approved", "pending", "suspended").forEach { option ->
                    val word = app.t(if (option == "all") "admin.statusAll" else StoreRules.statusKey(option))
                    Chip(counts[option]?.let { "$word $it" } ?: word, filter == option) {
                        if (filter != option) { filter = option; page = 1 }
                    }
                }
            }
        }
        when (val current = state) {
            is LoadState.Loaded -> {
                if (current.data.rows.isEmpty()) item(key = "none") {
                    Column(PortalCard.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            app.t(if (search.isBlank() && filter == "all") "admin.noVendors" else "admin.noMatches"),
                            style = inter(15.sp, 500, Brand.body), textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    items(current.data.rows, key = { it.id }) { row -> StoreRow(row) { go.portal("/admin/vendors/${row.id}") } }
                    item(key = "pager") { Pager(current.data.page, current.data.pageSize, current.data.total) { page = it } }
                }
            }
            is LoadState.Failed -> item { LoadFailed(current.error) { scope.launch { load() } } }
            else -> items(3) { Skeleton(Modifier.fillMaxWidth().height(150.dp)) }
        }
    }
}

@Composable
private fun StoreRow(row: StoreListRow, open: () -> Unit) {
    val app = LocalApp.current
    val name = if (app.language.isRightToLeft) row.nameAr?.takeIf { it.isNotBlank() } ?: row.name else row.name
    Column(
        PortalCard.clickable(onClick = open).semantics { role = Role.Button }.padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StoreAvatar(name, row.logoUrl)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("⁨$name⁩", style = inter(15.sp, 700, Brand.navy))
                Text(latin("/${row.slug}"), style = inter(12.sp, 400, Brand.muted))
            }
            StatusPill(app.t(StoreRules.statusKey(row.status)), StoreRules.statusTone(row.status))
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Fact(
                app.t("admin.columnProducts"),
                if (row.productCount == 0) app.t("admin.productsNone")
                else app.t("admin.productsLiveOf", "live" to row.liveCount.toString(), "total" to row.productCount.toString()),
            )
            Fact(app.t("admin.columnTeam"), if (row.memberCount == 0) app.t("admin.teamNone") else app.t("admin.teamCount", "count" to row.memberCount.toString()))
            Fact(app.t("admin.columnCommission"), latin(StoreRules.rateText(row.commissionPercent)))
            val missing = row.missing.size
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(app.t("admin.columnDetails"), style = inter(12.sp, 600, Brand.muted), modifier = Modifier.width(96.dp))
                // The mark is a slot of its own, placed by the layout's direction: glued to the sentence as a
                // neutral character, the Arabic line drew it at the far end.
                val (mark, words, ink) = if (missing == 0) {
                    Triple("✓", app.t("admin.complete"), Brand.success)
                } else {
                    Triple("!", app.t(if (missing == 1) "admin.incomplete" else "admin.incompletePlural", "count" to missing.toString()), Brand.of(0xFF8A4B00, 0xFFE9D1A5))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(mark, style = inter(13.sp, 700, ink), modifier = Modifier.clearAndSetSemantics { })
                    Text(words, style = inter(13.sp, 600, ink))
                }
            }
        }
    }
}

@Composable
private fun Fact(label: String, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, style = inter(12.sp, 600, Brand.muted), modifier = Modifier.width(96.dp))
        Text(value, style = inter(13.sp, 400, Brand.ink), modifier = Modifier.weight(1f))
    }
}

/**
 * Opening a store — the web's `/admin/vendors/new` and the iPhone's
 * `PortalNewStoreView`: the store, its first login and its terms in one call,
 * so a store is never left that nobody can sign in to. The owner is optional;
 * a store recorded today whose owner arrives next week is a real case. Each
 * box's problem is said under it once Create is pressed.
 */
@Composable
fun PortalNewStore(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val standard = app.reference.selling.defaultCommission
    var name by remember { mutableStateOf("") }
    var nameAr by remember { mutableStateOf("") }
    var slug by remember { mutableStateOf("") }
    var slugTouched by remember { mutableStateOf(false) }
    var logoUrl by remember { mutableStateOf("") }
    var contactEmail by remember { mutableStateOf("") }
    var contactPhone by remember { mutableStateOf("") }
    var governorate by remember { mutableStateOf<String?>(null) }
    var addressLine by remember { mutableStateOf("") }
    var licenceNumber by remember { mutableStateOf("") }
    var payoutIban by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var descriptionAr by remember { mutableStateOf("") }
    var ownerName by remember { mutableStateOf("") }
    var ownerEmail by remember { mutableStateOf("") }
    var ownerPassword by remember { mutableStateOf("") }
    var ownerRole by remember { mutableStateOf("owner") }
    var status by remember { mutableStateOf("approved") }
    var commissionPercent by remember { mutableStateOf(ApplicationDesk.trimmedRate(standard)) }
    var commissionFixed by remember { mutableStateOf("") }
    var autoPublish by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var tried by remember { mutableStateOf(false) }

    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    val shownSlug = if (slugTouched) slug else StoreRules.slug(name)
    val wantsOwner = ownerEmail.isNotBlank() || ownerPassword.isNotEmpty()
    // The phone and the IBAN say theirs as they are typed; the rest once Create is pressed.
    val phoneProblem = if (contactPhone.isBlank() || StoreRules.isValidKuwaitPhone(contactPhone)) null else "admin.invalidPhone"
    val ibanProblem = if (payoutIban.isBlank() || StoreRules.isValidIban(payoutIban)) null else "admin.invalidIban"
    val problems = buildMap {
        if (name.isBlank()) put("name", "admin.storeNeedName")
        if (shownSlug.isEmpty()) put("slug", "admin.slugRequired")
        StoreRules.logoUrlProblem(logoUrl)?.let { put("logo", it) }
        StoreRules.optionalEmailProblem(contactEmail)?.let { put("contactEmail", it) }
        if (wantsOwner) {
            StoreRules.requiredEmailProblem(ownerEmail)?.let { put("ownerEmail", it) }
            if (!app.passwords.check(ownerPassword).acceptable) put("ownerPassword", "admin.formNeedPassword")
        }
        CommissionWords.percentProblem(commissionPercent)?.let { put("percent", it) }
        CommissionWords.fixedProblem(commissionFixed)?.let { put("fixed", it) }
    }
    fun said(key: String): String? =
        if (tried) problems[key]?.let { app.t(it, "min" to app.reference.rules.minPasswordLength.toString()) } else null

    fun create() {
        tried = true
        if (problems.isNotEmpty() || phoneProblem != null || ibanProblem != null) {
            // The problems are said under their boxes; the first card holding one is brought into view, as the web focuses its box.
            val card = when {
                listOf("name", "slug", "logo", "contactEmail").any { it in problems } || phoneProblem != null || ibanProblem != null -> 1
                "ownerEmail" in problems || "ownerPassword" in problems -> 2
                else -> 3
            }
            scope.launch { list.scrollToItem(card) }
            return
        }
        busy = true
        scope.launch {
            fun blank(value: String) = value.trim().ifEmpty { null }
            try {
                val created = app.client.call(
                    StoresApi.create,
                    StoresApi.NewStore(
                        name = name.trim(),
                        slug = shownSlug,
                        status = status,
                        commissionPercent = blank(UploadPlan.figure(commissionPercent)) ?: standard,
                        commissionFixed = blank(UploadPlan.figure(commissionFixed)),
                        autoPublish = autoPublish,
                        nameAr = blank(nameAr),
                        contactEmail = blank(contactEmail),
                        contactPhone = blank(contactPhone),
                        governorate = governorate,
                        addressLine = blank(addressLine),
                        licenceNumber = blank(licenceNumber),
                        payoutIban = blank(payoutIban),
                        description = blank(description),
                        descriptionAr = blank(descriptionAr),
                        logoUrl = blank(logoUrl),
                        owner = if (wantsOwner) StoresApi.Owner(ownerEmail.trim(), ownerPassword, blank(ownerName), ownerRole) else null,
                    ),
                )
                app.toast(app.t("admin.storeOpened"))
                go.replacePortal("/admin/vendors/${created.vendor.id}")
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
                app.toast(app.t(failure.asApiError().sayKey))
            } finally { busy = false }
        }
    }

    PortalFrame(go, app.t("admin.openStoreButton"), app.t("admin.newStoreIntro"), state = list) {
        item(key = "details") {
            Step(1, app.t("admin.storeDetails")) {
                LabeledField(label = app.t("admin.storeName"), value = name, onChange = { name = it.take(255) }, problem = said("name"))
                LabeledField(label = app.t("admin.storeNameAr"), value = nameAr, onChange = { nameAr = it.take(255) })
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LabeledField(
                        label = app.t("admin.storeSlug"), value = shownSlug, onChange = { slugTouched = true; slug = it.take(120) },
                        problem = said("slug"), ltr = true,
                    )
                    Text(app.t("admin.storeSlugHint"), style = inter(12.sp, 400, Brand.muted))
                }
                LabeledField(label = app.t("admin.logoUrl"), value = logoUrl, onChange = { logoUrl = it.take(2000) }, keyboard = KeyboardType.Uri, placeholder = "https://", problem = said("logo"), ltr = true)
                LabeledField(label = app.t("admin.contactEmail"), value = contactEmail, onChange = { contactEmail = it.take(320) }, keyboard = KeyboardType.Email, problem = said("contactEmail"), ltr = true)
                LabeledField(label = app.t("admin.contactPhone"), value = contactPhone, onChange = { contactPhone = it.take(32) }, keyboard = KeyboardType.Phone, problem = phoneProblem?.let(app::t), ltr = true)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(app.t("admin.governorate"), style = inter(14.sp, 600, Brand.ink))
                    val zones = listOf<Pair<String?, String>>(null to app.t("admin.notSet")) + app.kuwait.governorates.map { it.id to it.label(app.language) }
                    MenuChoice(zones.firstOrNull { it.first == governorate }?.second ?: app.t("admin.notSet"), app.t("admin.governorate"), zones) { governorate = it }
                }
                LabeledField(label = app.t("admin.addressLine"), value = addressLine, onChange = { addressLine = it.take(500) })
                LabeledField(label = app.t("admin.licenceNumber"), value = licenceNumber, onChange = { licenceNumber = it.take(60) }, ltr = true)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LabeledField(label = app.t("admin.payoutIban"), value = payoutIban, onChange = { payoutIban = it.take(42) }, problem = ibanProblem?.let(app::t), ltr = true)
                    // "Saved as KW…NBOK…" when the bank code was typed with a 0 or a 1.
                    if (ibanProblem == null && StoreRules.isValidIban(payoutIban)) StoreRules.ibanReadAs(payoutIban)?.let {
                        Text(app.t("admin.ibanReadAs", "iban" to latin(it)), style = inter(12.sp, 400, Brand.muted))
                    }
                }
                LabeledField(label = app.t("admin.storeDescription"), value = description, onChange = { description = it.take(4000) })
                LabeledField(label = app.t("admin.storeDescriptionAr"), value = descriptionAr, onChange = { descriptionAr = it.take(4000) })
            }
        }
        item(key = "owner") {
            Step(2, app.t("admin.ownerAccount"), app.t("admin.ownerAccountNote")) {
                LabeledField(label = app.t("admin.ownerName"), value = ownerName, onChange = { ownerName = it.take(120) })
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(app.t("admin.ownerRole"), style = inter(14.sp, 600, Brand.ink))
                    val roles = listOf("owner", "manager", "staff").map { it to app.t(TeamWords.role(it)) }
                    MenuChoice(roles.first { it.first == ownerRole }.second, app.t("admin.ownerRole"), roles) { ownerRole = it }
                }
                LabeledField(label = app.t("admin.ownerEmail"), value = ownerEmail, onChange = { ownerEmail = it.take(320) }, keyboard = KeyboardType.Email, problem = said("ownerEmail"), ltr = true)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LabeledField(label = app.t("admin.ownerPassword"), value = ownerPassword, onChange = { ownerPassword = it.take(200) }, secret = true, problem = said("ownerPassword"), ltr = true)
                    Text(app.t("admin.ownerPasswordHint"), style = inter(12.sp, 400, Brand.muted))
                }
            }
        }
        item(key = "terms") {
            Step(3, app.t("admin.commercialTerms")) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(app.t("admin.vendorStatus"), style = inter(14.sp, 600, Brand.ink))
                    val statuses = StoreRules.statuses.map { it to app.t(StoreRules.statusKey(it)) }
                    MenuChoice(statuses.first { it.first == status }.second, app.t("admin.vendorStatus"), statuses) { status = it }
                    Text(app.t("admin.statusHint"), style = inter(12.sp, 400, Brand.muted))
                }
                Row(
                    Modifier.fillMaxWidth().toggleable(autoPublish, role = Role.Switch) { autoPublish = it },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(app.t("admin.autoPublishLabel"), style = inter(14.sp, 600, Brand.ink))
                        Text(app.t("admin.autoPublishHint"), style = inter(12.sp, 400, Brand.muted))
                    }
                    Spacer(Modifier.width(10.dp))
                    Switch(checked = autoPublish, onCheckedChange = null, colors = SwitchDefaults.colors(checkedTrackColor = Brand.control))
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LabeledField(
                        label = app.t("admin.commissionPercent"), value = commissionPercent, onChange = { commissionPercent = it.take(8) },
                        keyboard = KeyboardType.Decimal, problem = said("percent"), ltr = true,
                    )
                    Text(app.t("admin.commissionPercentHint"), style = inter(12.sp, 400, Brand.muted))
                }
                LabeledField(
                    label = app.t("admin.commissionFixed"), value = commissionFixed, onChange = { commissionFixed = it.take(14) },
                    keyboard = KeyboardType.Decimal, placeholder = "0.000", problem = said("fixed"), ltr = true,
                )
            }
        }
        item(key = "create") {
            NavyButton(app.t("admin.createStore"), Modifier.fillMaxWidth(), enabled = !busy) { create() }
        }
    }
}

/** A numbered step of the form: its number on a navy disc, its name, a note, then its boxes. */
@Composable
private fun Step(number: Int, title: String, note: String? = null, content: @Composable () -> Unit) {
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(24.dp).clip(CircleShape).background(Brand.navyFill), contentAlignment = Alignment.Center) {
                Text(number.toString(), style = inter(13.sp, 700, Color.White))
            }
            Text(title, style = inter(16.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        }
        note?.let { Text(it, style = inter(13.sp, 400, Brand.muted)) }
        content()
    }
}
