package com.netlet.marketplace.ui.portal

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.model.BundleRow
import com.netlet.marketplace.model.BundleRules
import com.netlet.marketplace.model.ListingChecks
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.model.SellerProduct
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.net.DeskApi
import com.netlet.marketplace.net.PortalApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.components.TwoWaySwitch
import com.netlet.marketplace.ui.product.Stepper
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** One item of a set being made: what it is, where it came from and how many. */
private data class SetItem(
    val variantId: Int,
    val title: String,
    val option: String?,
    val price: Money,
    val image: String?,
    val quantity: Int = 1,
    /** Picked from another store's shelf, whose answer the set waits for. */
    val fromShop: Boolean = false,
    val vendorName: String? = null,
)

/**
 * Sets sold together for less — the web's `/admin/bundles` and the iPhone's
 * `PortalBundlesView`. A set saves something or it is refused; NetLet's own
 * sets may span two stores, and a store's may hold another store's product by
 * arrangement (3.3.11): that store agrees or declines under "Asked of your
 * store", and the set is on sale only once every store in it has agreed.
 */
@Composable
fun PortalBundles(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val actor = app.seller
    val ownVendor = if (actor?.kind == "vendor") actor.ownVendor else null
    var state by remember { mutableStateOf<LoadState<List<BundleRow>>>(LoadState.Loading) }
    var asked by remember { mutableStateOf<List<BundleRow>>(emptyList()) }
    suspend fun load() {
        state = try {
            LoadState.Loaded(app.client.call(DeskApi.bundles))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (state is LoadState.Loaded) state else LoadState.Failed(failure.asApiError())
        }
        // What other stores asked of this one: a store's alone, and never in the way of its own list.
        if (ownVendor != null) asked = runCatching { app.client.call(DeskApi.bundlesAsked) }.getOrDefault(asked)
    }
    LaunchedEffect(ownVendor, actor?.kind) { if (actor != null) load() }
    fun act(done: String, run: suspend () -> Unit) {
        scope.launch {
            try {
                run()
                app.toast(app.t(done))
                load()
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                app.toast(saveRefusal(app, failure))
            }
        }
    }
    // A store's own sets are `product.edit` for that store; NetLet's are `bundles.netlet`.
    fun mayChange(vendorId: Int?) = if (vendorId != null) app.sellerCan("product.edit", vendorId) else app.sellerCan("bundles.netlet", null)
    val mayMake = actor != null && mayChange(ownVendor)
    PortalFrame(go, app.t("admin.bundles"), app.t("admin.bundlesNote")) {
        if (mayMake) item(key = "builder") { SetBuilder(ownVendor) { scope.launch { load() } } }
        if (asked.isNotEmpty()) {
            item(key = "asked-title") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(app.t("admin.bundleAskedTitle"), style = inter(17.sp, 700, Brand.ink), modifier = Modifier.padding(top = 6.dp).semantics { heading() })
                    Text(app.t("admin.bundleAskedHint"), style = inter(13.sp, 400, Brand.muted))
                }
            }
            asked.forEach { bundle ->
                item(key = "asked-${bundle.id}") {
                    AskedCard(bundle, ownVendor, agree = {
                        act("admin.bundleYouAgreed") { app.client.call(DeskApi.answerBundle, DeskApi.BundleAnswer(bundle.id, "agreed")) }
                    }) { note ->
                        act("admin.bundleYouDeclined") { app.client.call(DeskApi.answerBundle, DeskApi.BundleAnswer(bundle.id, "declined", note)) }
                    }
                }
            }
        }
        item(key = "list-title") {
            Text(app.t("admin.bundleListTitle"), style = inter(17.sp, 700, Brand.ink), modifier = Modifier.padding(top = 6.dp).semantics { heading() })
        }
        when (val current = state) {
            is LoadState.Loaded -> {
                if (current.data.isEmpty()) item(key = "empty") {
                    Text(app.t("admin.bundlesEmpty"), style = inter(15.sp, 500, Brand.body), modifier = PortalCard.padding(18.dp))
                }
                current.data.forEach { bundle ->
                    item(key = "set-${bundle.id}") {
                        SetCard(bundle, mayChange(bundle.vendorId)) {
                            act("admin.saved") { app.client.call(DeskApi.setBundleActive, DeskApi.BundleActive(bundle.id, !bundle.active)) }
                        }
                    }
                }
            }
            is LoadState.Failed -> item { LoadFailed(current.error) { scope.launch { load() } } }
            else -> items(2) { Skeleton(Modifier.fillMaxWidth().height(120.dp)) }
        }
    }
}

/** A new set: its name and price, its items from the store's own shelf or another store's, and Save. */
@Composable
private fun SetBuilder(ownVendor: Int?, saved: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    val items = remember { mutableStateListOf<SetItem>() }
    var fromShop by remember { mutableStateOf(false) }
    var tried by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<SetItem?>(null) }
    val separately = BundleRules.separately(items.map { it.price to it.quantity })
    val problems = BundleRules.problems(name, price, items.size, separately)
    val typedFils = ListingChecks.fold(price).trim().let { Money.parse(it)?.fils }
    // The saving is said as it is typed; the rest waits for Save.
    val shown = if (tried) problems else problems.filterValues { it == "bundle.noSaving" }
    fun add(item: SetItem) {
        val at = items.indexOfFirst { it.variantId == item.variantId }
        if (at >= 0) items[at] = items[at].copy(quantity = (items[at].quantity + 1).coerceAtMost(99)) else items += item
    }
    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(app.t("admin.bundleNew"), style = inter(15.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        LabeledField(label = app.t("admin.bundleName"), value = name, onChange = { name = it.take(200) }, problem = shown["name"]?.let { app.t(it) })
        val hint = if (items.isEmpty()) null else buildString {
            append(app.t("admin.bundleTotalSeparately", "amount" to app.money(Money(separately))))
            val saving = typedFils?.let { separately - it }
            if (saving != null && saving > 0) append(" · ").append(app.t("admin.bundleSavingLine", "amount" to app.money(Money(saving))))
        }
        LabeledField(
            label = app.t("admin.bundlePrice"), value = price, onChange = { typed -> price = typed.filter { it.isDigit() || it == '.' || it == '٫' } },
            placeholder = "0.000", problem = shown["price"]?.let { app.t(it) }, keyboard = androidx.compose.ui.text.input.KeyboardType.Decimal, ltr = true,
        )
        hint?.let { Text(it, style = inter(12.sp, 400, Brand.muted)) }
        Text(app.t("admin.bundleMembers"), style = inter(14.sp, 700, Brand.navy))
        if (items.isEmpty()) Text(app.t("admin.bundleNoItems"), style = inter(13.sp, 400, Brand.muted))
        items.forEach { item ->
            ItemRow(item, change = { quantity ->
                val at = items.indexOfFirst { it.variantId == item.variantId }
                if (at >= 0) items[at] = items[at].copy(quantity = quantity)
            }) { removing = item }
        }
        shown["items"]?.let { Text(app.t(it), style = inter(13.sp, 600, Brand.danger)) }
        val fromShops = items.filter { it.fromShop }.mapNotNull { it.vendorName }.distinct().sorted()
        if (fromShops.isNotEmpty()) {
            Text(
                app.t("admin.bundleAskedNote", "stores" to app.list(fromShops.map { "⁨$it⁩" })), style = inter(13.sp, 500, Brand.navy),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Brand.tint).padding(10.dp),
            )
        }
        // A store may also pick another store's product, whose answer the set then waits for; NetLet's own sets search every store's shelf.
        if (ownVendor != null) {
            TwoWaySwitch(app.t("admin.bundleSourceMine"), app.t("admin.bundleSourceShop"), fromShop) { fromShop = it }
        }
        if (fromShop) ShopFinder(ownVendor, items.map { it.variantId }) { add(it) } else OwnFinder(ownVendor, items.map { it.variantId }) { add(it) }
        NavyButton(app.t("admin.bundleSave"), modifier = Modifier.fillMaxWidth(), enabled = !busy) {
            tried = true
            if (problems.isNotEmpty()) return@NavyButton
            val amount = Money(typedFils ?: return@NavyButton).amount
            busy = true
            scope.launch {
                try {
                    app.client.call(DeskApi.saveBundle, DeskApi.bundleInput(name.trim(), ownVendor, amount, items.map { it.variantId to it.quantity }))
                    app.toast(app.t("admin.bundleSaved"))
                    name = ""
                    price = ""
                    items.clear()
                    tried = false
                    saved()
                } catch (failure: Throwable) {
                    if (failure is kotlinx.coroutines.CancellationException) throw failure
                    app.toast(saveRefusal(app, failure))
                } finally {
                    busy = false
                }
            }
        }
    }
    removing?.let { item ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(app.t("remove.formTitle"), style = inter(18.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() }) },
            text = { Text(app.t("remove.formBody"), style = inter(15.sp, 400, Brand.body)) },
            confirmButton = {
                TextButton({
                    removing = null
                    items.removeAll { it.variantId == item.variantId }
                }) { Text(app.t("remove.confirm"), style = inter(15.sp, 600, Brand.danger)) }
            },
            dismissButton = { TextButton({ removing = null }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
            containerColor = Brand.surface,
        )
    }
}

/** One item in the set being made: its photo, name and option, how many, and taking it out. */
@Composable
private fun ItemRow(item: SetItem, change: (Int) -> Unit, remove: () -> Unit) {
    val app = LocalApp.current
    val label = item.option?.let { "${item.title} — $it" } ?: item.title
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RemotePhoto(item.image, null, Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("⁨${item.title}⁩", style = inter(14.sp, 600, Brand.navy), maxLines = 2)
                Text(listOfNotNull(item.option?.let { "⁨$it⁩" }, app.money(item.price), item.vendorName?.takeIf { item.fromShop }?.let { "⁨$it⁩" }).joinToString(" · "), style = inter(12.sp, 400, Brand.muted))
            }
            TextButton(onClick = remove, modifier = Modifier.size(44.dp).semantics { contentDescription = app.t("admin.bundleRemoveItem", "name" to label) }) {
                Text("✕", style = inter(16.sp, 700, Brand.danger))
            }
        }
        Row(Modifier.semantics(mergeDescendants = false) { contentDescription = app.t("admin.bundleQuantity", "name" to label) }) {
            Stepper(item.quantity, ceiling = 99, floor = 1) { change(it) }
        }
    }
}

/** The store's own shelf, or every store's for NetLet, searched as typed. */
@Composable
private fun OwnFinder(ownVendor: Int?, chosen: List<Int>, add: (SetItem) -> Unit) {
    val app = LocalApp.current
    var term by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<SellerProduct>>(emptyList()) }
    LaunchedEffect(term) {
        val query = term.trim()
        if (query.length < 2) { rows = emptyList(); return@LaunchedEffect }
        delay(250)
        rows = runCatching { app.client.call(PortalApi.products, PortalApi.ProductList(vendorId = ownVendor, pageSize = 6, query = query)).rows }.getOrDefault(rows)
    }
    LabeledField(label = app.t("admin.bundleSearch"), value = term, onChange = { term = it })
    Text(app.t("admin.bundleSearchHint"), style = inter(12.sp, 400, Brand.muted))
    if (term.trim().length >= 2) {
        if (rows.isEmpty()) Text(app.t("admin.bundleNoResults"), style = inter(13.sp, 400, Brand.muted))
        rows.forEach { product ->
            val title = product.shownTitle(app.language == Language.AR)
            FoundProduct(title, product.vendorName.takeIf { ownVendor == null }, product.variants.map { variant ->
                val option = variant.title?.takeUnless { it == "Default" || it.isBlank() }
                Triple(variant.id, option, variant.price)
            }, chosen) { variantId, option, price ->
                add(SetItem(variantId, title, option, price, product.cover))
            }
        }
    }
}

/**
 * Another store's shelf, by the shop's own search: only what any shopper sees,
 * so a store never reads another's stock, costs or terms. The store's own
 * products are left to "Your products" — one of its own is nobody else's to agree to.
 */
@Composable
private fun ShopFinder(ownVendor: Int?, chosen: List<Int>, add: (SetItem) -> Unit) {
    val app = LocalApp.current
    var term by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<Product>>(emptyList()) }
    var ownSlug by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(term) {
        val query = term.trim()
        if (query.length < 2) { rows = emptyList(); return@LaunchedEffect }
        delay(250)
        if (ownSlug == null && ownVendor != null) ownSlug = runCatching { app.client.call(PortalApi.myStore)?.slug }.getOrNull()
        val found = runCatching { app.client.call(Api.search, Api.Search(q = query, locale = app.language.code, limit = 8)).products }.getOrNull()
        if (found != null) rows = found.filter { ownSlug == null || it.vendorSlug != ownSlug }.take(6)
    }
    LabeledField(label = app.t("admin.bundleSearchShop"), value = term, onChange = { term = it })
    Text(app.t("admin.bundleSearchShopHint"), style = inter(12.sp, 400, Brand.muted))
    if (term.trim().length >= 2) {
        if (rows.isEmpty()) Text(app.t("admin.bundleNoResults"), style = inter(13.sp, 400, Brand.muted))
        rows.forEach { product ->
            FoundProduct(product.title, product.vendor, product.variants.filter { it.availableForSale }.mapNotNull { variant ->
                val id = variant.id.toIntOrNull() ?: return@mapNotNull null
                Triple(id, variant.title.takeUnless { it == "Default" || it.isBlank() }, variant.price)
            }, chosen) { variantId, option, price ->
                add(SetItem(variantId, product.title, option, price, product.images.firstOrNull()?.url, fromShop = true, vendorName = product.vendor))
            }
        }
    }
}

/** A product found, with a press per option that puts it in the set. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FoundProduct(title: String, store: String?, options: List<Triple<Int, String?, Money>>, chosen: List<Int>, add: (Int, String?, Money) -> Unit) {
    val app = LocalApp.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(PortalGround).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("⁨$title⁩", style = inter(14.sp, 600, Brand.navy))
        store?.let { Text("⁨$it⁩", style = inter(12.sp, 400, Brand.muted)) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { (variantId, option, price) ->
                val words = listOfNotNull("+", option?.let { "⁨$it⁩" }, app.money(price), if (variantId in chosen) "(${app.t("admin.bundleInSet")})" else null).joinToString(" ")
                Text(
                    words, style = inter(13.sp, 600, Brand.navy),
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Brand.surface).heightIn(min = 40.dp)
                        .clickable { add(variantId, option, price) }
                        .semantics { role = Role.Button; contentDescription = app.t("admin.bundleAddThis", "name" to title) + (option?.let { ", $it" } ?: "") }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
        }
    }
}

/** A set another store made with this store's products: its share, and Agree or Decline. */
@Composable
private fun AskedCard(bundle: BundleRow, ownVendor: Int?, agree: () -> Unit, decline: (String) -> Unit) {
    val app = LocalApp.current
    // Declining asks for the store's words on the card itself: a box in a dialog never lets the screen tests settle.
    var declining by remember(bundle.id) { mutableStateOf(false) }
    var note by remember(bundle.id) { mutableStateOf("") }
    var tried by remember(bundle.id) { mutableStateOf(false) }
    val noteMax = app.reference.portal.bundleNoteMax
    val arabic = app.language == Language.AR
    val state = bundle.myState ?: "waiting"
    val mayAnswer = ownVendor != null && app.sellerCan("product.edit", ownVendor)
    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("⁨${bundle.shownName(arabic)}⁩", style = inter(15.sp, 700, Brand.navy))
                val owner = if (arabic) bundle.ownerNameAr?.takeIf(String::isNotBlank) ?: bundle.ownerName else bundle.ownerName
                Text(app.t("admin.bundleMadeBy", "store" to "⁨${owner.orEmpty()}⁩"), style = inter(13.sp, 400, Brand.muted))
                Text("${app.money(bundle.bundlePrice)} · ${app.t("admin.bundleSeparately", "amount" to app.money(bundle.separately))}", style = inter(13.sp, 400, Brand.body))
            }
            Spacer(Modifier.width(8.dp))
            when (state) {
                "agreed" -> StatusPill(app.t("admin.bundleYouHaveAgreed"), "good")
                "declined" -> StatusPill(app.t("admin.bundleYouHaveDeclined"), "danger")
                else -> StatusPill(app.t("admin.bundleWaitingOnYou"), "warning")
            }
        }
        bundle.members.filter { it.vendorId == ownVendor }.forEach { member ->
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                val quantity = member.quantity ?: 1
                val title = if (arabic) member.productTitleAr?.takeIf(String::isNotBlank) ?: member.productTitle else member.productTitle
                Text((if (quantity > 1) "$quantity × " else "") + "⁨$title⁩", style = inter(13.sp, 600, Brand.navy))
                val price = member.unitPrice
                val share = member.bundleUnitPrice
                if (price != null && share != null) {
                    Text(app.t("admin.bundleYourShare", "price" to app.money(price), "share" to app.money(share)), style = inter(12.sp, 400, Brand.muted))
                }
            }
        }
        if (mayAnswer && declining) {
            Text(app.t("admin.bundleDeclineBody", "name" to "\u2068${bundle.shownName(arabic)}\u2069"), style = inter(14.sp, 400, Brand.body))
            val problem = if (tried) BundleRules.answerProblem("declined", note, noteMax) else null
            LabeledField(label = app.t("admin.bundleDeclineNote"), value = note, onChange = { note = it.take(noteMax) }, problem = problem?.let { app.t(it) })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // Pressable always: a decline with no words says so under its box rather than greying out.
                NavyButton(app.t("admin.bundleDecline")) {
                    tried = true
                    if (BundleRules.answerProblem("declined", note, noteMax) != null) return@NavyButton
                    declining = false
                    decline(note.trim())
                }
                OutlineButton(app.t("common.cancel")) { declining = false }
            }
        } else if (mayAnswer) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state != "agreed") NavyButton(app.t("admin.bundleAgree"), onClick = agree)
                if (state != "declined") OutlineButton(app.t("admin.bundleDecline")) {
                    note = ""
                    tried = false
                    declining = true
                }
            }
        }
    }
}

/** One of this person's sets: its price against bought separately, its items, the stores' answers, and on or off the shelf. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SetCard(bundle: BundleRow, mayChange: Boolean, toggle: () -> Unit) {
    val app = LocalApp.current
    val arabic = app.language == Language.AR
    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("⁨${bundle.shownName(arabic)}⁩", style = inter(15.sp, 700, Brand.navy))
                Text("${app.money(bundle.bundlePrice)} · ${app.t("admin.bundleSeparately", "amount" to app.money(bundle.separately))}", style = inter(13.sp, 400, Brand.body))
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (bundle.crossVendor) StatusPill(app.t("admin.bundleCrossVendor", "count" to bundle.members.mapNotNull { it.vendorId }.toSet().size), "navy")
                // A set the other stores have not all agreed to is not on sale, whatever its own switch says.
                when {
                    bundle.active && bundle.agreement?.agreed == false -> StatusPill(app.t("admin.bundleAwaitingPill"), "warning")
                    bundle.active -> StatusPill(app.t("admin.bundleActive"), "good")
                    else -> StatusPill(app.t("admin.bundleInactive"), "neutral")
                }
            }
        }
        bundle.members.forEach { member ->
            val title = if (arabic) member.productTitleAr?.takeIf(String::isNotBlank) ?: member.productTitle else member.productTitle
            val quantity = member.quantity ?: 1
            Text("· " + (if (quantity > 1) "$quantity × " else "") + "⁨$title⁩", style = inter(13.sp, 400, Brand.body))
        }
        bundle.agreement?.takeIf { it.asked.isNotEmpty() }?.let { agreement ->
            Text(app.t(if (agreement.agreed) "admin.bundleAllAgreed" else "admin.bundleNotYetAgreed"), style = inter(13.sp, 600, Brand.navy))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                agreement.asked.forEach { entry ->
                    val store = "⁨${(if (arabic) entry.vendorNameAr?.takeIf(String::isNotBlank) ?: entry.vendorName else entry.vendorName).orEmpty()}⁩"
                    when (entry.state) {
                        "agreed" -> StatusPill(app.t("admin.bundleStoreAgreed", "store" to store), "good")
                        "declined" -> StatusPill(app.t("admin.bundleStoreDeclined", "store" to store), "danger")
                        else -> StatusPill(app.t("admin.bundleStoreWaiting", "store" to store), "warning")
                    }
                }
            }
            agreement.asked.filter { it.state == "declined" && !it.note.isNullOrBlank() }.forEach { entry ->
                val store = "⁨${(if (arabic) entry.vendorNameAr?.takeIf(String::isNotBlank) ?: entry.vendorName else entry.vendorName).orEmpty()}⁩"
                Text(app.t("admin.bundleTheirWords", "store" to store) + " ⁨${entry.note}⁩", style = inter(13.sp, 400, Brand.body))
            }
        }
        if (mayChange) {
            OutlineButton(app.t(if (bundle.active) "admin.bundleTakeOff" else "admin.bundlePutOn"), onClick = toggle)
        }
    }
}
