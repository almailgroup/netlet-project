package com.netlet.marketplace.ui.product

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.Shelves
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.net.FrequentApi
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.model.ProductVariant
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.ui.Answer
import com.netlet.marketplace.ui.BackChevron
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.rememberKept
import com.netlet.marketplace.ui.rememberKeptState
import com.netlet.marketplace.ui.shopFootRoom
import com.netlet.marketplace.ui.Tab
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.PlusMinus
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.SavingBadge
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.components.StarRow
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/**
 * A product's page: its photographs to swipe, the store, the name, the
 * stars, the price, the choice of option, how many, Add to cart, and what
 * the seller wrote. Once the option chosen is in the bag the stepper is the
 * bag's line (the website's rule), and Add to cart reads View cart.
 */
@Composable
fun ProductScreen(go: Go, handle: String, source: String = "other") {
    val app = LocalApp.current
    val language = app.language
    val stateAnswer = rememberKept("ProductScreen.state", handle, language) { Answer<Product?>() }
    var state by stateAnswer
    val scope = rememberCoroutineScope()
    suspend fun load() {
        stateAnswer.ask { app.client.call(Api.product, Api.ProductHandle(handle, language.code)) }
    }
    LaunchedEffect(handle, language) { load() }
    // An opening is remembered by the product's id once it has been found (the web's product page).
    val found = (state as? LoadState.Loaded)?.data?.id
    LaunchedEffect(found) {
        found?.let {
            app.viewed.remember(it)
            app.countView(it, source)
        }
    }
    Column(Modifier.fillMaxSize().background(Brand.ground)) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) { BackChevron { go.back() } }
        when (val current = state) {
            is LoadState.Loaded -> current.data?.let { ProductBody(go, it) }
                ?: Text(app.t("ios.error.notFound"), style = inter(16.sp, 600, Brand.ink), modifier = Modifier.padding(24.dp))
            is LoadState.Failed -> LoadFailed(current.error) { scope.launch { load() } }
            else -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Skeleton(Modifier.fillMaxWidth().aspectRatio(1f))
                Skeleton(Modifier.fillMaxWidth(0.8f).height(24.dp))
                Skeleton(Modifier.fillMaxWidth(0.4f).height(24.dp))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ProductBody(go: Go, product: Product) {
    val app = LocalApp.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var variant by rememberKeptState("ProductBody.variant", product.id) { product.variants.firstOrNull { it.availableForSale } ?: product.variants.firstOrNull() }
    var quantity by rememberKeptState("ProductBody.quantity", product.id) { 1 }
    var failed by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf(false) }
    var buying by remember { mutableStateOf(false) }
    // Add to cart's tick, for a moment after it took.
    var added by remember { mutableStateOf(false) }
    LaunchedEffect(added) { if (added) { kotlinx.coroutines.delay(ADDED_MS); added = false } }
    // The extras ticked for this purchase: none until the shopper picks one.
    var extras by rememberKeptState("ProductBody.extras", product.id) { emptySet<String>() }
    val chosen = variant
    // The stepper is the bag's plain line only while no extra is ticked: a line with extras is a line of its own.
    val line = chosen?.takeIf { extras.isEmpty() }?.let { app.cart.cart?.plainLine(it.id) }
    val photos = product.gallery.filterNot { it.isVideo }
    // The assistant's button asks about the product on screen.
    androidx.compose.runtime.DisposableEffect(product.id) {
        app.shownProduct = product
        onDispose { if (app.shownProduct?.id == product.id) app.shownProduct = null }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = shopFootRoom())) {
        val pager = rememberPagerState { photos.size.coerceAtLeast(1) }
        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
            HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                RemotePhoto(photos.getOrNull(page)?.url, photos.getOrNull(page)?.altText ?: product.title, Modifier.fillMaxSize())
            }
            if (photos.size > 1) {
                Text(
                    photoCounter(pager.currentPage, photos.size),
                    style = inter(12.sp, 600, Brand.photoInk),
                    modifier = Modifier.align(Alignment.BottomStart).padding(12.dp).background(Color.White.copy(alpha = 0.9f), RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
            val percent = chosen?.savingPercent ?: Shelves.bestSaving(product)
            if (percent > 0) SavingBadge(percent, Modifier.align(Alignment.TopStart).padding(12.dp))
            Column(Modifier.align(Alignment.TopEnd).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                com.netlet.marketplace.ui.components.HeartButton(product.id, product.title, size = 42.dp)
                com.netlet.marketplace.ui.components.ShareDisc(product.handle, product.title)
            }
            FindSimilarPill(product, go, Modifier.align(Alignment.BottomEnd).padding(12.dp))
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            product.vendor?.let { vendor ->
                // "Sold by" opens the store's own page, where the shopper can see the rest of its shelf.
                val slug = product.vendorSlug
                Text(
                    app.t("browse.soldBy", "name" to vendor),
                    style = inter(13.sp, 600, if (slug != null) Brand.navy else Brand.muted),
                    modifier = if (slug != null) {
                        Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp)).clickable { go.store(slug) }
                            .semantics { role = androidx.compose.ui.semantics.Role.Button }.padding(vertical = 4.dp)
                    } else Modifier,
                )
            }
            Text(product.title, style = inter(22.sp, 700, Brand.ink, lineHeight = 28.sp))
            product.reviewSummary?.takeIf { it.count > 0 }?.let { StarRow(it.average, it.count, size = 15.dp) }
            // The price for the quantity chosen, the extras ticked included (`priceForQuantity`).
            QuantityPriceBlock(
                com.netlet.marketplace.model.QuantityPrice.of(
                    price = chosen?.price ?: product.priceRange.min,
                    compareAt = chosen?.compareAtPrice,
                    quantity = line?.quantity ?: quantity,
                    extras = product.addons.filter { it.id in extras }.map { it.price },
                    measure = chosen?.measure,
                ),
            )
            Text(
                app.t(if (chosen?.availableForSale == true) "product.inStock" else "product.outOfStock"),
                style = inter(14.sp, 600, if (chosen?.availableForSale == true) Brand.success else Brand.danger),
            )
            // How its store lets a shopper pay (0093), as the website and the iPhone say it under the price.
            com.netlet.marketplace.ui.components.PayWithLine(product.payments)
            // A shop of its own: said plainly beside the name, the web's note.
            if (product.isRefurbished) com.netlet.marketplace.ui.components.RefurbishedNote(app.t("refurbished.productNote"))
            if (product.variants.size > 1) VariantChoice(product, chosen) { variant = it; quantity = 1 }
            // The fitting beside the choosing: the seller's chart and the size that fits, the iPhone's and the website's.
            product.sizeChart?.let { chart ->
                SizeGuideLink(product, chart) { size ->
                    val named = product.variants.filter { (it.value(chart.axis) ?: it.title).equals(size, ignoreCase = true) }
                    (named.firstOrNull { it.availableForSale } ?: named.firstOrNull())?.let { variant = it; quantity = 1 }
                }
            }
            // Seeing it on you, beside the size guide: drawn only where the server offers it.
            TryOnLink(product)
            if (chosen?.availableForSale == true) {
                // Warranty and installation sit with the quantity and the button: they are about this purchase.
                AddonPicker(product.addons, extras) { extras = it }
                // The sets it is part of, cheaper together, before how many.
                BundlesPanel(chosen.id)
                Text(app.t("product.quantity"), style = inter(14.sp, 600, Brand.ink))
                val shown = line?.quantity ?: quantity
                val ceiling = (line?.maxQuantity ?: chosen.maxQuantity).takeIf { it > 0 } ?: 99
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Stepper(shown, ceiling, binAtOne = line != null) { next ->
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        // The bin at one asks before the line leaves the bag.
                        if (line != null && next == 0) removing = true
                        else if (line != null) scope.launch {
                            val done = app.cart.setQuantity(line.lineId, next)
                            failed = done.exceptionOrNull()?.let { app.t((it as? com.netlet.marketplace.net.ApiError)?.sayKey ?: "error.serverProblem") }
                        } else quantity = next.coerceAtLeast(1)
                    }
                    if (removing && line != null) {
                        com.netlet.marketplace.ui.components.RemoveFromCartQuestion(product.title, { removing = false }) {
                            scope.launch {
                                val done = app.cart.setQuantity(line.lineId, 0)
                                failed = done.exceptionOrNull()?.let { app.t((it as? com.netlet.marketplace.net.ApiError)?.sayKey ?: "cart.updateFailed") }
                            }
                        }
                    }
                    if (line != null) {
                        Text(
                            if (line.quantity == 1) app.t("product.inYourCartOne") else app.t("product.inYourCartMany", "count" to line.quantity),
                            style = inter(13.sp, 500, Brand.navy),
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { go.tab(Tab.CART) }.padding(6.dp),
                        )
                    }
                }
                // Add to cart and Buy now side by side, the iPhone's pair. Buy now
                // puts the item in the bag like any other and opens checkout on it
                // alone; the rest of the bag stays in it.
                PurchasePair(
                    addLabel = addToCartLabel(line != null, chosen.preorder != null, quantity),
                    buyLabel = buyNowLabel(line?.quantity ?: quantity),
                    enabled = !buying,
                    added = added,
                    onAdd = {
                        if (line != null) go.tab(Tab.CART)
                        else {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            scope.launch {
                                val done = app.cart.add(chosen.id, quantity, extras.toList())
                                failed = done.exceptionOrNull()?.let { app.t((it as? com.netlet.marketplace.net.ApiError)?.sayKey ?: "error.serverProblem") }
                                if (done.isSuccess) added = true
                            }
                        }
                    },
                    onBuy = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        scope.launch {
                            buying = true
                            val refused = app.cart.buyNow(chosen.id, line?.quantity ?: quantity, extras.toList())
                            buying = false
                            if (refused == null) go.checkout() else failed = app.t(refused)
                        }
                    },
                )
                failed?.let { Text(it, style = inter(13.sp, 500, Brand.danger)) }
                // A member's links earn them points: Share says so, and carries their code.
                app.memberCode?.code?.let { code -> ShareAndEarn(product, code) }
                FrequentProductButton(product, chosen, line?.quantity ?: quantity)
                if (chosen.preorder == null && product.subscription != null && app.isOn("subscriptions")) {
                    SubscribePanel(product, chosen, line?.quantity ?: quantity)
                }
                if (chosen.preorder == null && app.isOn("autoPurchase")) {
                    AutoPurchasePanel(product, chosen, line?.quantity ?: quantity)
                }
                PriceRequestPanel(chosen)
            }
            // Nothing of it can be bought: the one action is to be told when it can.
            // One sold-out option of a product with others keeps its stock line alone.
            if (!product.isAvailable) com.netlet.marketplace.ui.components.ReminderButton(product)
            // Beside others like it (`/compare`).
            CompareButton(product)
            // Asking about it follows everything that buys, the web's place for it on a phone.
            com.netlet.marketplace.ui.assistant.ProductAssistantPanel(product)
            if (product.description.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(app.t("product.information"), style = inter(18.sp, 700, Brand.ink))
                Text(product.description, style = inter(15.sp, 400, Brand.body, lineHeight = 22.sp))
            }
            val specs = remember(product, app.language) { com.netlet.marketplace.model.SpecRules.rows(app.reference, product, app.language) }
            if (specs.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(app.t("product.specifications"), style = inter(18.sp, 700, Brand.ink))
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).border(1.dp, Brand.cardLine, RoundedCornerShape(14.dp)).background(Brand.surface)) {
                    specs.forEachIndexed { index, row ->
                        Row(Modifier.fillMaxWidth().background(if (index % 2 == 0) Brand.surface else Brand.well).padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text(row.label, style = inter(14.sp, 500, Brand.muted), modifier = Modifier.weight(0.42f))
                            Text(row.value, style = inter(14.sp, 500, Brand.ink), modifier = Modifier.weight(0.58f))
                        }
                    }
                }
            }
            ProductCatalogues(product)
            // What shoppers bought with it, before the reviews (the iPhone's order).
            BoughtTogetherShelf(product) { go.product(it.handle) }
            Spacer(Modifier.height(8.dp))
            ProductReviews(product)
            RelatedShelf(product) { go.product(it.handle) }
        }
    }
}

/**
 * "Add to Frequently bought", the web's `FrequentButton`: keeps the option
 * chosen and the amount in the stepper, which is what a regular purchase is.
 * Pressed again it takes that option off, after a question; while it is on,
 * a link opens the list. A guest is taken to sign in, the list being the
 * account's, and before migration 0073 is pasted nothing is drawn.
 */
@Composable
private fun FrequentProductButton(product: Product, variant: ProductVariant, quantity: Int) {
    val app = LocalApp.current
    val go = com.netlet.marketplace.ui.LocalGo.current
    val scope = rememberCoroutineScope()
    val signedIn = app.session.user != null
    val productId = product.id.toIntOrNull()
    val variantId = variant.id.toIntOrNull()
    var answer by remember(product.id, signedIn) { mutableStateOf<com.netlet.marketplace.model.FrequentForProduct?>(null) }
    var working by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    suspend fun load() {
        answer = if (!signedIn || productId == null) null
        else runCatching { app.client.call(com.netlet.marketplace.net.FrequentProductApi.forProduct, com.netlet.marketplace.net.FrequentProductApi.Product(productId)) }.getOrNull()
    }
    LaunchedEffect(product.id, signedIn) { load() }
    if (productId == null || variantId == null || answer?.ready == false) return
    val entry = answer?.entries?.firstOrNull { it.variantId == variant.id }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp))
                .background(if (entry != null) Brand.navyFill else Brand.surface)
                .then(if (entry != null) Modifier else Modifier.border(1.dp, Brand.line, RoundedCornerShape(12.dp)))
                .clickable(enabled = !working) {
                    when {
                        !signedIn -> go?.tab(Tab.PROFILE)
                        entry != null -> asking = true
                        else -> scope.launch {
                            working = true
                            try {
                                app.client.call(FrequentApi.add, FrequentApi.Add(productId, variantId, quantity.coerceAtLeast(1)))
                                app.toast(app.t("frequent.addedToList"))
                                load()
                            } catch (failure: Throwable) {
                                if (failure is kotlinx.coroutines.CancellationException) throw failure
                                app.toast(app.t(failure.asApiError().sayKey))
                            } finally { working = false }
                        }
                    }
                }
                .semantics { role = Role.Switch; selected = entry != null }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                (if (entry != null) "✓  " else "↻  ") + app.t(if (entry != null) "frequent.productOn" else "frequent.productAdd"),
                style = inter(14.sp, 700, if (entry != null) Color.White else Brand.navy),
                textAlign = TextAlign.Center,
            )
        }
        if (entry != null) {
            Text(
                app.t("frequent.productOpen"),
                style = inter(12.sp, 600, Brand.navy),
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { go?.frequent() }.padding(horizontal = 8.dp, vertical = 8.dp),
            )
        } else {
            Text(app.t("frequent.productNote"), style = inter(12.sp, 400, Brand.muted), textAlign = TextAlign.Center)
        }
    }
    if (asking && entry != null) androidx.compose.material3.AlertDialog(
        onDismissRequest = { asking = false },
        title = { Text(app.t("frequent.removeTitle", "title" to "\u2068${product.title}\u2069"), style = inter(18.sp, 700, Brand.ink)) },
        text = { Text(app.t("frequent.removeBody"), style = inter(15.sp, 400, Brand.body)) },
        confirmButton = {
            androidx.compose.material3.TextButton({
                asking = false
                scope.launch {
                    working = true
                    try {
                        app.client.call(FrequentApi.remove, FrequentApi.RowId(entry.id))
                        app.toast(app.t("frequent.removed"))
                        load()
                    } catch (failure: Throwable) {
                        if (failure is kotlinx.coroutines.CancellationException) throw failure
                        app.toast(app.t(failure.asApiError().sayKey))
                    } finally { working = false }
                }
            }) { Text(app.t("frequent.removeConfirm"), style = inter(15.sp, 600, Brand.danger)) }
        },
        dismissButton = { androidx.compose.material3.TextButton({ asking = false }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
        containerColor = Brand.surface,
    )
}

/** How long Add to cart's tick stays: the iPhone's 1.6 seconds, longer under a test, which reads it. */
internal val ADDED_MS: Long get() = if (com.netlet.marketplace.ui.checkout.underTest) 8000L else 1600L

/**
 * "1 / 3" over the photos, isolated left to right: digits and a slash have
 * no direction of their own, so on the Arabic page they read "3 / 1".
 */
/**
 * "Find similar" (3.1.6: visual search "also from any product page"): the
 * server reads this product's photo and title and names the kind of thing,
 * and the press lands on a search for it within the department — or the
 * department alone when no model could read them. Words on it, not a bare
 * icon: nobody guesses what a magnifier on a photo of the thing they are
 * already looking at would do.
 */
@Composable
private fun FindSimilarPill(product: Product, go: Go, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    var finding by remember(product.id) { mutableStateOf(false) }
    val coroutines = rememberCoroutineScope()
    Row(
        modifier.height(40.dp).shadow(4.dp, RoundedCornerShape(50)).clip(RoundedCornerShape(50)).background(Color.White)
            .clickable(enabled = !finding) {
                finding = true
                coroutines.launch {
                    val reply = try {
                        app.client.call(Api.findSimilar, Api.SimilarInput(productId = product.id, locale = app.language.code))
                    } catch (failure: Throwable) {
                        if (failure is kotlinx.coroutines.CancellationException) throw failure
                        app.toast(app.t((failure as? ApiError)?.sayKey ?: "error.serverProblem"))
                        null
                    }
                    finding = false
                    reply?.let { similarDestination(it).open(go) }
                }
            }
            .semantics { role = androidx.compose.ui.semantics.Role.Button }
            .testTag("find-similar").padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (finding) {
            androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), color = Brand.deepNavy, strokeWidth = 2.dp)
        } else {
            com.netlet.marketplace.ui.components.ScanGlyph(16.dp, Brand.deepNavy)
        }
        Spacer(Modifier.width(6.dp))
        Text(app.t("product.findSimilar"), style = inter(14.sp, 500, Brand.deepNavy))
    }
}

/** Where "Find similar" lands: a search within the department, or the department (the whole shop when it has none). */
internal sealed interface SimilarDestination {
    data class Search(val query: String, val department: String?) : SimilarDestination
    data class Department(val slug: String) : SimilarDestination

    fun open(go: Go) = when (this) {
        is Search -> go.search(query, department)
        is Department -> go.department(slug)
    }
}

internal fun similarDestination(reply: Api.SimilarReply): SimilarDestination {
    val words = reply.query?.trim().orEmpty()
    return if (reply.kind == "query" && words.isNotEmpty()) SimilarDestination.Search(words, reply.department)
    else SimilarDestination.Department(reply.department ?: "all")
}

fun photoCounter(index: Int, count: Int): String = "\u2066${index + 1} / $count\u2069"

/** The options a shopper chooses between: by option values when they tell every variant apart, else by name. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun VariantChoice(product: Product, chosen: ProductVariant?, onChoose: (ProductVariant) -> Unit) {
    val app = LocalApp.current
    Text(app.t("product.chooseOption"), style = inter(14.sp, 600, Brand.ink))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (variant in product.variants) {
            val on = variant.id == chosen?.id
            Text(
                variant.title,
                style = inter(14.sp, 500, when { on -> Color.White; variant.availableForSale -> Brand.navy; else -> Brand.muted }),
                textAlign = TextAlign.Center,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(if (on) Brand.navyFill else Brand.surface)
                    .border(1.dp, if (on) Brand.navy else Brand.line, RoundedCornerShape(12.dp))
                    .clickable { onChoose(variant) }.semantics { role = Role.RadioButton; selected = on }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
    }
}

/**
 * Minus, the number and plus, 44 to press; the minus stops at one off the bag.
 * On a line in the bag (`binAtOne`) the minus at one is a bin, and the caller
 * asks before taking the line out (`RemoveFromCartQuestion`). `compact` is the
 * cart line's, 40 tall, so it sits beside the line's price.
 */
@Composable
fun Stepper(value: Int, ceiling: Int, floor: Int = 0, binAtOne: Boolean = false, compact: Boolean = false, onChange: (Int) -> Unit) {
    val app = LocalApp.current
    val edge = if (compact) 40.dp else 48.dp
    val bin = binAtOne && value == 1
    Row(
        Modifier.height(edge).clip(RoundedCornerShape(50)).border(1.dp, Brand.line, RoundedCornerShape(50)).background(Brand.surface),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(edge).clip(CircleShape).clickable(enabled = value > floor) { onChange(value - 1) }
                .then(if (bin) Modifier.semantics { contentDescription = app.t("cart.removeFromCart") } else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            // The minus turns into the bin at one, rather than swapping in a frame.
            androidx.compose.animation.Crossfade(bin, animationSpec = androidx.compose.animation.core.tween(200), label = "bin") { showBin ->
                if (showBin) com.netlet.marketplace.ui.components.BinGlyph(if (compact) 16.dp else 18.dp, Brand.navy)
                else PlusMinus(plus = false, color = if (value > floor) Brand.navy else Brand.muted)
            }
        }
        com.netlet.marketplace.ui.components.RollingCount(
            value, inter(if (compact) 15.sp else 16.sp, 700, Brand.ink),
            Modifier.width(if (compact) 32.dp else 40.dp).semantics { contentDescription = app.t("product.quantity") + " $value" },
        )
        Box(Modifier.size(edge).clip(CircleShape).clickable(enabled = value < ceiling) { onChange(value + 1) }, contentAlignment = Alignment.Center) {
            PlusMinus(plus = true, color = if (value < ceiling) Brand.navy else Brand.muted)
        }
    }
}

/** Under the buy buttons for an affiliate member: Share, with the member's code in the link, and what it earns. */
@Composable
private fun ShareAndEarn(product: Product, code: String) {
    val app = LocalApp.current
    val context = androidx.compose.ui.platform.LocalContext.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Brand.tint.copy(alpha = 0.6f)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(Brand.surface)
                .clickable {
                    shareProductLink(context, app.t("product.share", "name" to product.title), product.title, com.netlet.marketplace.ui.components.productLink(product.handle, code))
                }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            com.netlet.marketplace.ui.components.ShareGlyph(Modifier.size(18.dp))
            Text(app.t("affiliate.shareAndEarn"), style = inter(14.sp, 700, Brand.navy))
        }
        Text(app.t("affiliate.shareAndEarnHint"), style = inter(12.sp, 400, Brand.muted))
    }
}

private fun shareProductLink(context: android.content.Context, sheetTitle: String, title: String, link: String) =
    com.netlet.marketplace.ui.components.shareProduct(context, sheetTitle, title, link)

