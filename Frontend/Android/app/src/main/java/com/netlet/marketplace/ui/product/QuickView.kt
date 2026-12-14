package com.netlet.marketplace.ui.product

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.Shelves
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.model.ProductVariant
import com.netlet.marketplace.model.QuantityPrice
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.ui.LocalGo
import com.netlet.marketplace.ui.Tab
import com.netlet.marketplace.ui.components.HeartButton
import com.netlet.marketplace.ui.components.ReminderButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.RemoveFromCartQuestion
import com.netlet.marketplace.ui.components.SavingBadge
import com.netlet.marketplace.ui.components.ShareDisc
import com.netlet.marketplace.ui.components.StarRow
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/**
 * The preview a card opens when it is held — the iPhone's `QuickViewSheet`
 * and the website's Quick view: a navy band (Quick view, the heart, Share,
 * Close), the photographs to swipe with their thumbnails, the store, the name
 * (which opens the page), the stars, the price for the quantity chosen, the
 * stock, a few lines of what the seller wrote, the choice of option, how
 * many — the bag's line once it is in — and Add to cart and Buy now. It
 * starts on the card's copy and asks for the product again behind it, so the
 * two cannot answer differently. Nothing of it can be bought: Notify me.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickViewSheet() {
    val app = LocalApp.current
    val shown = app.previewing ?: return
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = { app.previewing = null },
        sheetState = sheet,
        containerColor = Brand.surface,
        dragHandle = null,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        QuickViewBody(shown)
    }
}

@OptIn(ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun QuickViewBody(shown: Product) {
    val app = LocalApp.current
    val go = LocalGo.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    // The card's copy first, the server's answer behind it.
    var fresh by remember(shown.handle) { mutableStateOf<Product?>(null) }
    LaunchedEffect(shown.handle, app.language) {
        fresh = runCatching { app.client.call(Api.product, Api.ProductHandle(shown.handle, app.language.code)) }.getOrNull() ?: fresh
    }
    val product = fresh ?: shown
    // One option chosen to start where there is one to buy; with several, the
    // shopper chooses (Add to cart then says which first).
    var variant by remember(product.id) {
        mutableStateOf(if (product.variants.size == 1) product.variants.first() else product.variants.firstOrNull { it.availableForSale })
    }
    var quantity by remember(product.id) { mutableIntStateOf(1) }
    var failed by remember(product.id) { mutableStateOf<String?>(null) }
    var added by remember { mutableStateOf(false) }
    var buying by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    LaunchedEffect(added) { if (added) { kotlinx.coroutines.delay(ADDED_MS); added = false } }
    val chosen = variant
    val line = chosen?.let { app.cart.cart?.plainLine(it.id) }
    val inBag = chosen?.let { id -> app.cart.cart?.items.orEmpty().filter { it.variantId == id.id }.sumOf { it.quantity } } ?: 0
    val ceiling = chosen?.maxQuantity?.takeIf { it > 0 } ?: 99
    val room = (ceiling - inBag).coerceAtLeast(0)
    val ready = line != null || (chosen?.availableForSale == true && room > 0)
    val stills = product.images.take(8)
    fun close() { app.previewing = null }
    fun openFull() { close(); go?.product(product.handle) }

    Column(Modifier.fillMaxWidth()) {
        // The band: what this is, the heart, Share and Close.
        Row(
            Modifier.fillMaxWidth().background(Brand.navyFill).padding(start = 20.dp, end = 8.dp, top = 14.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(app.t("quick.title"), style = inter(15.sp, 700, Color.White), modifier = Modifier.weight(1f).semantics { heading() })
            HeartButton(product.id, product.title, size = 38.dp)
            ShareDisc(product.handle, product.title, size = 38.dp)
            Box(
                Modifier.size(44.dp).clip(CircleShape).clickable { close() }
                    .semantics { contentDescription = app.t("quick.close"); role = Role.Button },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(34.dp).border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape), contentAlignment = Alignment.Center) {
                    Text("✕", style = inter(15.sp, 700, Color.White))
                }
            }
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            // The photographs, a 4:3 window to swipe, and their thumbnails.
            val pager = rememberPagerState { stills.size.coerceAtLeast(1) }
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(20.dp)).background(Color.White)) {
                    HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                        Box(Modifier.fillMaxSize().clickable { openFull() }.padding(12.dp)) {
                            RemotePhoto(stills.getOrNull(page)?.url, stills.getOrNull(page)?.altText ?: product.title, Modifier.fillMaxSize())
                        }
                    }
                    val percent = chosen?.savingPercent ?: Shelves.bestSaving(product)
                    if (percent > 0) SavingBadge(percent, Modifier.align(Alignment.TopStart).padding(12.dp))
                    if (stills.size > 1) {
                        Text(
                            photoCounter(pager.currentPage, stills.size),
                            style = inter(12.sp, 700, Brand.deepNavy),
                            modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp).background(Color.White.copy(alpha = 0.92f), RoundedCornerShape(50))
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
                if (stills.size > 1) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        stills.forEachIndexed { index, image ->
                            val current = index == pager.currentPage
                            Box(
                                Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(Color.White)
                                    .border(if (current) 2.dp else 1.dp, if (current) Brand.navy else Brand.cardLine, RoundedCornerShape(12.dp))
                                    .clickable { scope.launch { pager.animateScrollToPage(index) } }
                                    .semantics {
                                        contentDescription = app.t("product.showImage", "index" to (index + 1), "total" to stills.size)
                                        selected = current
                                    }
                                    .padding(4.dp),
                            ) { RemotePhoto(image.url, null, Modifier.fillMaxSize()) }
                        }
                    }
                }
            }
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                product.vendor?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = inter(13.sp, 600, Brand.muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    product.title,
                    style = inter(22.sp, 800, Brand.navy, lineHeight = 28.sp),
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { openFull() }.semantics { role = Role.Button },
                )
                product.reviewSummary?.takeIf { it.count > 0 }?.let { StarRow(it.average, it.count, size = 14.dp) }
                QuantityPriceBlock(
                    QuantityPrice.of(
                        price = chosen?.price ?: product.priceRange.min,
                        compareAt = chosen?.compareAtPrice,
                        quantity = line?.quantity ?: quantity.coerceAtMost(room.coerceAtLeast(1)),
                        measure = chosen?.measure,
                    ),
                )
                Availability(product, chosen)
                summaryOf(product.description)?.let {
                    Text(it, style = inter(14.sp, 400, Brand.body, lineHeight = 21.sp), maxLines = 4, overflow = TextOverflow.Ellipsis)
                }
                if (product.variants.size > 1) {
                    Spacer(Modifier.heightIn(min = 4.dp))
                    VariantChoice(product, chosen) { variant = it; quantity = 1; failed = null }
                }
                // How many: the bag's line once it is in, else what Add to cart will put in.
                if (chosen?.availableForSale == true) {
                    if (line != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(app.t("product.quantity"), style = inter(14.sp, 600, Brand.muted))
                            Stepper(line.quantity, (line.maxQuantity ?: ceiling).coerceAtLeast(1), binAtOne = true, compact = true) { next ->
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (next == 0) removing = true
                                else scope.launch {
                                    val done = app.cart.setQuantity(line.lineId, next)
                                    failed = done.exceptionOrNull()?.let { app.t("cart.updateFailed") }
                                }
                            }
                            Text(app.t("product.inYourCartNow"), style = inter(13.sp, 600, Brand.navy))
                        }
                    } else if (room > 0) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(app.t("product.quantity"), style = inter(14.sp, 600, Brand.muted))
                            Stepper(quantity.coerceAtMost(room), room, floor = 1, compact = true) { quantity = it.coerceIn(1, room) }
                        }
                    }
                    if (inBag > 0 && line == null) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                if (inBag == 1) app.t("product.inYourCartOne") else app.t("product.inYourCartMany", "count" to inBag),
                                style = inter(13.sp, 600, Brand.body),
                            )
                            Text(
                                app.t("ios.quick.viewCart"),
                                style = inter(13.sp, 700, Brand.navy).copy(textDecoration = TextDecoration.Underline),
                                modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { close(); go?.tab(Tab.CART) }.heightIn(min = 44.dp).padding(6.dp),
                            )
                        }
                    }
                }
                failed?.let { Text(it, style = inter(13.sp, 600, Brand.danger)) }
                Row(
                    Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(6.dp)).clickable { openFull() }.semantics { role = Role.Button }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(app.t("quick.fullDetails"), style = inter(15.sp, 700, Brand.navy).copy(textDecoration = TextDecoration.Underline))
                }
            }
        }
        // The buttons, under a shadow at the sheet's foot.
        Box(Modifier.fillMaxWidth().background(Brand.surface).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
            if (!product.isAvailable && line == null) {
                ReminderButton(product, Modifier.fillMaxWidth())
            } else {
                PurchasePair(
                    addLabel = if (chosen == null && product.isAvailable) app.t("product.chooseOption") else addToCartLabel(line != null, chosen?.preorder != null, quantity.coerceAtMost(room.coerceAtLeast(1))),
                    buyLabel = buyNowLabel(line?.quantity ?: quantity.coerceAtMost(room.coerceAtLeast(1))),
                    enabled = !buying && (chosen == null || ready),
                    added = added,
                    onAdd = {
                        failed = null
                        val picked = chosen
                        when {
                            picked == null -> { haptics.performHapticFeedback(HapticFeedbackType.LongPress); failed = app.t("product.chooseOption") }
                            line != null -> { close(); go?.tab(Tab.CART) }
                            else -> {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                added = true
                                scope.launch {
                                    val done = app.cart.add(picked.id, quantity.coerceIn(1, room.coerceAtLeast(1)))
                                    if (done.isFailure) {
                                        added = false
                                        failed = app.t("cart.addFailed")
                                    }
                                }
                            }
                        }
                    },
                    onBuy = {
                        failed = null
                        val picked = chosen
                        if (picked == null) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            failed = app.t("product.chooseOption")
                        } else scope.launch {
                            buying = true
                            val refused = app.cart.buyNow(picked.id, line?.quantity ?: quantity.coerceIn(1, room.coerceAtLeast(1)))
                            buying = false
                            if (refused == null) { close(); go?.checkout() } else failed = app.t(refused)
                        }
                    },
                )
            }
        }
    }
    if (removing && line != null) {
        RemoveFromCartQuestion(product.title, { removing = false }) {
            scope.launch {
                val done = app.cart.setQuantity(line.lineId, 0)
                failed = done.exceptionOrNull()?.let { app.t("cart.updateFailed") }
            }
        }
    }
}

/** In stock, sold out, or when a pre-order ships, for the option chosen. */
@Composable
private fun Availability(product: Product, chosen: ProductVariant?) {
    val app = LocalApp.current
    val (words, color) = when {
        chosen == null -> if (product.isAvailable) return else app.t("product.soldOut") to Brand.danger
        !chosen.availableForSale -> app.t("product.outOfStock") to Brand.danger
        chosen.preorder != null -> (chosen.preorder.releaseAt?.let { app.t("product.preorderShips", "date" to com.netlet.marketplace.ui.account.shopDay(it.take(10), app.language)) }
            ?: app.t("product.preorderShipsUnknown")) to Brand.navy
        else -> app.t("product.inStock") to Brand.success
    }
    Text(words, style = inter(14.sp, 700, color))
}

/**
 * A few lines of what the seller wrote: the first paragraph, or the first
 * three points of a list (the iPhone's `summary`).
 */
internal fun summaryOf(description: String): String? {
    val blocks = description.split(Regex("\\n\\s*\\n")).map { it.trim() }.filter { it.isNotEmpty() }
    val first = blocks.firstOrNull() ?: return null
    val lines = first.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val points = lines.filter { it.startsWith("- ") || it.startsWith("• ") || it.startsWith("* ") }
    return if (points.size == lines.size) points.take(3).joinToString("\n") { "• " + it.drop(2).trim() } else lines.joinToString(" ")
}
