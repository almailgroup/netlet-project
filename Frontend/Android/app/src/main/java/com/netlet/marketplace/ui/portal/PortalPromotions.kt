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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.model.CodeRules
import com.netlet.marketplace.model.DiscountCode
import com.netlet.marketplace.model.GiftCardRow
import com.netlet.marketplace.model.ListingChecks
import com.netlet.marketplace.model.SellerProduct
import com.netlet.marketplace.model.StoreListRow
import com.netlet.marketplace.model.Vouchers
import com.netlet.marketplace.net.DeskApi
import com.netlet.marketplace.net.PortalApi
import com.netlet.marketplace.ui.Answer
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.shopDate
import com.netlet.marketplace.ui.account.shopDay
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.pausedWords
import com.netlet.marketplace.ui.rememberOwn
import com.netlet.marketplace.ui.rememberOwnState
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Discount codes and gift cards — the web's `/admin/promotions` and the
 * iPhone's `PortalPromotionsView`. NetLet makes any code (the whole order, a
 * store, or chosen products, paid by NetLet or the store) and mints gift
 * cards; a store makes codes on its own products alone, always paid by the
 * store. Each box's problem is the server's own rule (`CodeRules`), said under
 * it once Save is pressed. Each list is the newest hundred, searched on the
 * server, and says when there are more.
 */
@Composable
fun PortalPromotions(go: Go, start: String?) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val netlet = app.sellerCan("promotion.netlet", null)
    val ownStore = app.seller?.ownVendor
    var search by rememberOwnState("PortalPromotions.search") { start.orEmpty() }
    val stateAnswer = rememberOwn("PortalPromotions.state") { Answer<Vouchers>() }
    var state by stateAnswer
    var stores by rememberOwnState<List<StoreListRow>>("PortalPromotions.stores") { emptyList() }
    // The code being written, or the one being edited.
    var editing by rememberOwnState<String?>("PortalPromotions.editing") { null }
    var form by rememberOwnState("PortalPromotions.form", netlet) { CodeForm(scope = if (netlet) "order" else "store") }
    var codeTried by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val words by pausedWords(search)
    suspend fun load() {
        val term = words
        stateAnswer.ask(listOf(words, app.language)) { app.client.call(DeskApi.vouchers, DeskApi.VoucherQuery(term.ifEmpty { null })) }
        if (netlet && stores.isEmpty()) stores = runCatching { app.client.call(PortalApi.storeList, PortalApi.StoreQuery()).rows }.getOrDefault(emptyList())
    }
    // Who is asking can arrive after the page opens; NetLet's stores are read once it is known.
    LaunchedEffect(app.language, netlet, words) { load() }
    fun clearCode() {
        editing = null
        codeTried = false
        form = CodeForm(scope = if (netlet) "order" else "store")
    }
    PortalFrame(go, app.t(if (netlet) "admin.promotions" else "admin.codeOwnTitle"), app.t(if (netlet) "admin.promotionsNote" else "admin.codeStoreNote")) {
        item(key = "code-form") {
            CodeFormCard(
                form = form, editing = editing, netlet = netlet, ownStore = ownStore, stores = stores, tried = codeTried, busy = busy,
                change = { form = it }, startNew = { clearCode() },
            ) {
                codeTried = true
                val store = if (netlet) form.storeId else ownStore
                if (form.problems(netlet, store).isNotEmpty()) return@CodeFormCard
                busy = true
                scope.launch {
                    try {
                        val request = DeskApi.codeInput(
                            code = form.code.trim(), kind = form.kind, value = ListingChecks.fold(form.value).trim(),
                            minSpend = ListingChecks.fold(form.minSpend).trim(), endsOn = form.endsOn,
                            maxRedemptions = ListingChecks.fold(form.maxRedemptions).trim().toIntOrNull(),
                            perShopper = ListingChecks.fold(form.perShopper).trim().toIntOrNull()?.coerceAtLeast(1) ?: 1,
                            scope = form.scope, vendorId = if (form.scope == "order") null else store,
                            fundedBy = if (form.scope == "order") "netlet" else if (netlet) form.fundedBy else "store",
                            productIds = if (form.scope == "products") form.productIds else emptyList(),
                        )
                        app.client.call(DeskApi.saveDiscountCode, request)
                        app.toast(app.t("admin.codeSaved"))
                        clearCode()
                        load()
                    } catch (failure: Throwable) {
                        if (failure is kotlinx.coroutines.CancellationException) throw failure
                        app.toast(saveRefusal(app, failure))
                    } finally { busy = false }
                }
            }
        }
        if (netlet) item(key = "card-form") {
            if (app.isOn("giftCards")) GiftCardForm(busy) { done -> scope.launch { load(); done() } }
            else Text(app.t("admin.cardsOff"), style = inter(14.sp, 400, Brand.body), modifier = PortalCard.padding(14.dp))
        }
        item(key = "search") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LabeledField(label = app.t(if (netlet) "admin.codesSearch" else "admin.codesSearchStore"), value = search, onChange = { search = it }, ltr = true)
                Text(app.t(if (netlet) "admin.codesSearchHint" else "admin.codesSearchHintStore"), style = inter(13.sp, 400, Brand.muted))
            }
        }
        when (val current = state) {
            is LoadState.Loaded -> {
                val vouchers = current.data
                val searched = search.trim()
                item(key = "codes-title") { Title(app.t("admin.codesTitle")) }
                if (vouchers.codes.isEmpty()) item(key = "codes-empty") {
                    Empty(if (searched.isEmpty()) app.t("admin.codesEmpty") else app.t("admin.codesNoMatch", "query" to searched))
                } else {
                    vouchers.codeCount?.takeIf { it > vouchers.codes.size }?.let { total ->
                        item(key = "codes-capped") { Capped("admin.codesCapped", vouchers.codes.size, total) }
                    }
                    vouchers.codes.forEach { row ->
                        item(key = "code-${row.id}") {
                            CodeRow(row, netlet, stores) {
                                editing = row.code
                                codeTried = false
                                form = CodeForm.of(row)
                            }
                        }
                    }
                }
                if (netlet) {
                    item(key = "cards-title") { Title(app.t("admin.cardsTitle")) }
                    if (vouchers.cards.isEmpty()) item(key = "cards-empty") {
                        Empty(if (searched.isEmpty()) app.t("admin.cardsEmpty") else app.t("admin.cardsNoMatch", "query" to searched))
                    } else {
                        vouchers.cardCount?.takeIf { it > vouchers.cards.size }?.let { total ->
                            item(key = "cards-capped") { Capped("admin.cardsCapped", vouchers.cards.size, total) }
                        }
                        vouchers.cards.forEach { row -> item(key = "card-${row.id}") { CardRow(row) } }
                    }
                }
            }
            is LoadState.Failed -> item { LoadFailed(current.error) { scope.launch { load() } } }
            else -> items(2) { Skeleton(Modifier.fillMaxWidth().height(100.dp)) }
        }
    }
}

/** What the code form holds, as typed. */
internal data class CodeForm(
    val code: String = "",
    val kind: String = "percent",
    val value: String = "",
    val minSpend: String = "",
    /** The last Kuwaiti day, or none for no end. */
    val endsOn: String? = null,
    val maxRedemptions: String = "",
    val perShopper: String = "1",
    val scope: String = "order",
    val storeId: Int? = null,
    val fundedBy: String = "netlet",
    val productIds: List<Int> = emptyList(),
) {
    /** Each box's problem by its name, the server's own rules. */
    fun problems(netlet: Boolean, store: Int?): Map<String, String> = buildMap {
        CodeRules.codeProblem(code)?.let { put("code", it) }
        CodeRules.valueProblem(kind, value)?.let { put("value", it) }
        CodeRules.minSpendProblem(minSpend)?.let { put("minSpend", it) }
        CodeRules.limitProblem(maxRedemptions, CodeRules.MAX_CODE_REDEMPTIONS, optional = true)?.let { put("maxRedemptions", it) }
        CodeRules.limitProblem(perShopper, CodeRules.MAX_PER_SHOPPER, optional = false)?.let { put("perShopper", it) }
        CodeRules.shapeProblem(scope, netlet, store, productIds)?.let { put("shape", it) }
    }

    companion object {
        /** A saved code back in the form, its percentage without the server's trailing zeros. */
        fun of(row: DiscountCode) = CodeForm(
            code = row.code, kind = row.kind,
            value = if (row.kind == "percent") CodeRules.trimmedRate(row.value) else row.value,
            minSpend = row.minSpend.orEmpty(), endsOn = row.endsAt?.let { CodeRules.kuwaitDay(it) },
            maxRedemptions = row.maxRedemptions?.toString().orEmpty(), perShopper = row.perShopper.toString(),
            scope = row.scope, storeId = row.vendorId, fundedBy = row.fundedBy, productIds = row.productIds,
        )
    }
}

@Composable
private fun CodeFormCard(
    form: CodeForm, editing: String?, netlet: Boolean, ownStore: Int?, stores: List<StoreListRow>, tried: Boolean, busy: Boolean,
    change: (CodeForm) -> Unit, startNew: () -> Unit, save: () -> Unit,
) {
    val app = LocalApp.current
    val store = if (netlet) form.storeId else ownStore
    val problems = if (tried) form.problems(netlet, store) else emptyMap()
    fun said(name: String, max: Int? = null) = problems[name]?.let { key -> if (max != null) app.t(key, "max" to max) else app.t(key) }
    var choosingDay by remember { mutableStateOf(false) }
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(editing?.let { latin(it) } ?: app.t("admin.codeNew"), style = inter(16.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        editing?.let { Text(app.t("admin.codeEditing", "code" to latin(it)), style = inter(13.sp, 400, Brand.body), modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Brand.tint).padding(10.dp)) }
        if (editing == null) {
            LabeledField(label = app.t("admin.codeCode"), value = form.code, onChange = { change(form.copy(code = it.uppercase().take(40))) }, ltr = true, problem = said("code"))
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(app.t("admin.codeKind"), style = inter(14.sp, 600, Brand.ink))
            MenuChoice(app.t(if (form.kind == "percent") "admin.codePercent" else "admin.codeFixed"), app.t("admin.codeKind"), listOf("percent" to app.t("admin.codePercent"), "fixed" to app.t("admin.codeFixed"))) {
                change(form.copy(kind = it))
            }
        }
        LabeledField(
            label = app.t("admin.codeValue"), value = form.value, onChange = { change(form.copy(value = it)) },
            keyboard = KeyboardType.Decimal, ltr = true, placeholder = if (form.kind == "percent") "10" else "0.000", problem = said("value"),
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            LabeledField(label = app.t("admin.codeMinSpend"), value = form.minSpend, onChange = { change(form.copy(minSpend = it)) }, keyboard = KeyboardType.Decimal, ltr = true, placeholder = "0.000", problem = said("minSpend"))
            Text(app.t("admin.codeMinSpendHint"), style = inter(12.sp, 400, Brand.muted))
        }
        // The last day: off is no end, on is a Kuwaiti day chosen on the phone's calendar.
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(app.t("admin.codeEndsAt"), style = inter(14.sp, 600, Brand.ink))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlineButton(form.endsOn?.let { shopDay(it, app.language) } ?: app.t("admin.codeNoEnd")) { choosingDay = true }
                if (form.endsOn != null) OutlineButton(app.t("admin.codeNoEnd")) { change(form.copy(endsOn = null)) }
            }
            Text(app.t("admin.codeEndsHint"), style = inter(12.sp, 400, Brand.muted))
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            LabeledField(
                label = app.t("admin.codeMaxRedemptions"), value = form.maxRedemptions,
                onChange = { change(form.copy(maxRedemptions = ListingChecks.fold(it).filter(Char::isDigit))) },
                keyboard = KeyboardType.Number, ltr = true, problem = said("maxRedemptions", CodeRules.MAX_CODE_REDEMPTIONS),
            )
            Text(app.t("admin.codeLimitHint"), style = inter(12.sp, 400, Brand.muted))
        }
        LabeledField(
            label = app.t("admin.codePerShopper"), value = form.perShopper,
            onChange = { change(form.copy(perShopper = ListingChecks.fold(it).filter(Char::isDigit))) },
            keyboard = KeyboardType.Number, ltr = true, problem = said("perShopper", CodeRules.MAX_PER_SHOPPER),
        )
        // What it takes money off (0074): NetLet's whole order, a store, or chosen products — a store's own are only the last two.
        val scopes = (if (netlet) listOf("order" to app.t("admin.codeScopeOrder")) else emptyList()) +
            listOf("store" to app.t(if (netlet) "admin.codeScopeStore" else "admin.codeScopeStoreOwn"), "products" to app.t("admin.codeScopeProducts"))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(app.t("admin.codeScope"), style = inter(14.sp, 600, Brand.ink))
            MenuChoice(scopes.firstOrNull { it.first == form.scope }?.second ?: scopes.first().second, app.t("admin.codeScope"), scopes) {
                change(form.copy(scope = it, productIds = emptyList()))
            }
        }
        if (netlet && form.scope != "order") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(app.t("admin.codeStore"), style = inter(14.sp, 600, Brand.ink))
                val arabic = app.language == Language.AR
                val named = stores.map { it.id to (if (arabic) it.nameAr?.takeIf(String::isNotBlank) ?: it.name else it.name) }
                MenuChoice(named.firstOrNull { it.first == form.storeId }?.second ?: "—", app.t("admin.codeStore"), named) {
                    change(form.copy(storeId = it, productIds = emptyList()))
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(app.t("admin.codeFunder"), style = inter(14.sp, 600, Brand.ink))
                val funders = listOf("netlet" to app.t("admin.codeFundedNetlet"), "store" to app.t("admin.codeFundedStore"))
                MenuChoice(funders.first { it.first == form.fundedBy || it.first == "netlet" }.let { first -> funders.firstOrNull { it.first == form.fundedBy } ?: first }.second, app.t("admin.codeFunder"), funders) {
                    change(form.copy(fundedBy = it))
                }
            }
        }
        if (form.scope == "products" && store != null) {
            CodeProductPicker(store, form.productIds) { change(form.copy(productIds = it)) }
        }
        problems["shape"]?.let { Text(app.t(it), style = inter(13.sp, 600, Brand.danger)) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            if (editing != null) OutlineButton(app.t("admin.codeStartNew"), onClick = startNew)
            NavyButton(app.t("admin.codeSave"), enabled = !busy, onClick = save)
        }
    }
    if (choosingDay) {
        ReleaseDayPicker(form.endsOn, onDismiss = { choosingDay = false }) { day ->
            choosingDay = false
            change(form.copy(endsOn = day))
        }
    }
}

/** NetLet's gift card: an amount, an optional last day and what it is for; the code is generated, and is the whole credential. */
@Composable
private fun GiftCardForm(busy: Boolean, made: (done: () -> Unit) -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var expiresOn by remember { mutableStateOf<String?>(null) }
    var tried by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var choosingDay by remember { mutableStateOf(false) }
    val amountProblem = if (CodeRules.isAmount(ListingChecks.fold(amount))) null else "admin.cardNeedAmount"
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(app.t("admin.cardNew"), style = inter(16.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        LabeledField(
            label = app.t("admin.cardAmount"), value = amount, onChange = { amount = it }, keyboard = KeyboardType.Decimal, ltr = true,
            placeholder = "0.000", problem = if (tried) amountProblem?.let { app.t(it) } else null,
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(app.t("admin.cardExpires"), style = inter(14.sp, 600, Brand.ink))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlineButton(expiresOn?.let { shopDay(it, app.language) } ?: app.t("admin.codeNoEnd")) { choosingDay = true }
                if (expiresOn != null) OutlineButton(app.t("admin.codeNoEnd")) { expiresOn = null }
            }
            Text(app.t("admin.cardExpiresHint"), style = inter(12.sp, 400, Brand.muted))
        }
        LabeledField(label = app.t("admin.cardNote"), value = note, onChange = { note = it.take(200) })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            NavyButton(app.t("admin.cardCreate"), enabled = !busy && !working) {
                tried = true
                if (amountProblem != null) return@NavyButton
                working = true
                scope.launch {
                    try {
                        val minted = app.client.call(DeskApi.createGiftCard, DeskApi.cardInput(ListingChecks.fold(amount).trim(), note, expiresOn))
                        app.toast(app.t("admin.cardCreated", "code" to latin(minted.code)))
                        amount = ""; note = ""; expiresOn = null; tried = false
                        made { }
                    } catch (failure: Throwable) {
                        if (failure is kotlinx.coroutines.CancellationException) throw failure
                        app.toast(saveRefusal(app, failure))
                    } finally { working = false }
                }
            }
        }
    }
    if (choosingDay) {
        ReleaseDayPicker(expiresOn, onDismiss = { choosingDay = false }) { day -> choosingDay = false; expiresOn = day }
    }
}

/** The store's products to tick, searched on the server as typing pauses. */
@Composable
private fun CodeProductPicker(vendorId: Int, chosen: List<Int>, change: (List<Int>) -> Unit) {
    val app = LocalApp.current
    var query by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<SellerProduct>?>(null) }
    LaunchedEffect(vendorId, query) {
        delay(250)
        val term = query.trim()
        rows = runCatching { app.client.call(PortalApi.products, PortalApi.ProductList(vendorId = vendorId, pageSize = 50, query = term.ifEmpty { null })).rows }.getOrDefault(rows ?: emptyList())
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(app.t("admin.codeProducts"), style = inter(14.sp, 600, Brand.ink), modifier = Modifier.weight(1f))
            Text(app.t("admin.codeChosenCount", "count" to chosen.size), style = inter(13.sp, 700, Brand.navy))
        }
        Text(app.t("admin.codeProductsHint"), style = inter(12.sp, 400, Brand.muted))
        LabeledField(label = app.t("admin.codeProductsSearch"), value = query, onChange = { query = it })
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).border(1.dp, Brand.cardLine, RoundedCornerShape(12.dp))) {
            val list = rows
            when {
                list == null -> Skeleton(Modifier.fillMaxWidth().height(60.dp))
                list.isEmpty() -> Text(app.t("admin.codeNoProducts"), style = inter(13.sp, 400, Brand.muted), modifier = Modifier.padding(12.dp))
                else -> list.forEachIndexed { index, row ->
                    if (index > 0) HorizontalDivider(color = Brand.cardLine)
                    val ticked = row.id in chosen
                    val title = if (app.language == Language.AR) row.titleAr?.takeIf(String::isNotBlank) ?: row.title else row.title
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { change(if (ticked) chosen - row.id else chosen + row.id) }
                            .semantics { role = Role.Checkbox; selected = ticked; contentDescription = title }
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("⁨$title⁩", style = inter(14.sp, 400, Brand.ink), maxLines = 1, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        Box(
                            Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)).background(if (ticked) Brand.navyFill else Brand.surface)
                                .border(2.dp, if (ticked) Brand.navy else Brand.line, RoundedCornerShape(6.dp)),
                            contentAlignment = Alignment.Center,
                        ) { if (ticked) Text("✓", style = inter(13.sp, 700, Color.White)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Title(text: String) {
    Text(text, style = inter(17.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
}

@Composable
private fun Empty(text: String) {
    Column(PortalCard.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) { Text(text, style = inter(15.sp, 500, Brand.body)) }
}

@Composable
private fun Capped(key: String, shown: Int, total: Int) {
    val app = LocalApp.current
    Text(app.t(key, "shown" to shown, "total" to total), style = inter(13.sp, 400, Brand.body))
}

/** One code: what it takes off, what it covers and who pays, how often it was used, and when it ends. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CodeRow(row: DiscountCode, netlet: Boolean, stores: List<StoreListRow>, edit: () -> Unit) {
    val app = LocalApp.current
    val ended = row.endsAt?.let { runCatching { java.time.Instant.parse(it).isBefore(java.time.Instant.now()) }.getOrNull() } ?: false
    val shownValue = if (row.kind == "percent") latin("${CodeRules.trimmedRate(row.value)}%") else Money.parse(row.value)?.let { app.money(it) } ?: row.value
    val storeName = stores.firstOrNull { it.id == row.vendorId }?.let { if (app.language == Language.AR) it.nameAr?.takeIf(String::isNotBlank) ?: it.name else it.name } ?: row.vendorName.orEmpty()
    val reach = when (row.scope) {
        "store" -> app.t("admin.codeForStore", "name" to "⁨$storeName⁩")
        "products" -> app.t("admin.codeForProducts", "name" to "⁨$storeName⁩", "count" to row.productIds.size)
        else -> app.t("admin.codeForOrder")
    }
    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text(latin(row.code), style = inter(15.sp, 700, Brand.navy))
                StatusPill(shownValue, "navy")
                if (ended) StatusPill(app.t("admin.codeExpired"), "warning")
                StatusPill(reach, "neutral")
                if (row.scope != "order" && netlet) StatusPill(app.t(if (row.fundedBy == "store") "admin.codePaidByStore" else "admin.codePaidByNetlet"), "neutral")
            }
            Spacer(Modifier.width(8.dp))
            OutlineButton(app.t("admin.codeEdit"), onClick = edit)
        }
        val parts = buildList {
            add(row.maxRedemptions?.let { app.t("admin.codeUsedOf", "used" to row.used, "max" to it) } ?: app.t("admin.codeUsed", "used" to row.used))
            add(row.endsAt?.let { app.t("admin.codeEnds", "date" to shopDate(it, app.language)) } ?: app.t("admin.codeNoEnd"))
            row.minSpend?.let { Money.parse(it) }?.let { add("${app.t("admin.codeMinSpend")}: ${app.money(it)}") }
        }
        Text(parts.joinToString(" · "), style = inter(12.sp, 400, Brand.body))
    }
}

@Composable
private fun CardRow(row: GiftCardRow) {
    val app = LocalApp.current
    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Text(latin(row.code), style = inter(14.sp, 700, Brand.navy), modifier = Modifier.weight(1f))
            Text(app.t("admin.cardRemaining", "remaining" to app.money(row.remaining), "initial" to app.money(row.initialBalance)), style = inter(12.sp, 600, Brand.navy))
        }
        row.note?.takeIf { it.isNotBlank() }?.let { Text("⁨$it⁩", style = inter(12.sp, 400, Brand.body)) }
        row.expiresAt?.let { Text(app.t("admin.cardExpiresOn", "date" to shopDate(it, app.language)), style = inter(12.sp, 400, Brand.muted)) }
    }
}
