package com.netlet.marketplace.ui.cart

import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.core.CurrencyTable
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.model.BagGroup
import com.netlet.marketplace.model.Cart
import com.netlet.marketplace.model.CartDeliveryLine
import com.netlet.marketplace.model.CartItem
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.TAB_BAR_ROOM
import com.netlet.marketplace.ui.ridesTabBar
import com.netlet.marketplace.ui.Tab
import com.netlet.marketplace.ui.components.pastTheMargin
import com.netlet.marketplace.ui.components.ChevronGlyph
import com.netlet.marketplace.ui.components.CountBadge
import com.netlet.marketplace.ui.components.DotsGlyph
import com.netlet.marketplace.ui.components.HeartGlyph
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.RemoveFromCartQuestion
import com.netlet.marketplace.ui.components.StoreGlyph
import com.netlet.marketplace.ui.components.TickGlyph
import com.netlet.marketplace.ui.components.TruckGlyph
import com.netlet.marketplace.ui.product.Stepper
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/**
 * The bag, the iPhone's `CartView`: where the order goes, each store's lines
 * under "Sold by" with that store's delivery at the card's foot — the fee, or
 * Free in green, and how far it is to free delivery — then what it all comes
 * to, every figure the server's, Checkout, and Saved for later under it.
 * Each line has its menu (save for later, move to a wishlist, share, view,
 * remove), and nothing leaves the bag without being asked first.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CartScreen(go: Go) {
    val app = LocalApp.current
    val model = app.cart
    val cart = model.cart
    val scope = rememberCoroutineScope()
    // The cart draws no circles: whatever Buy now left out is chosen again as
    // it opens, so its totals and Checkout are all of what is shown.
    androidx.compose.runtime.LaunchedEffect(Unit) { model.forgetChoice() }
    val density = androidx.compose.ui.platform.LocalDensity.current
    // Whether any of the page's own Checkout is under the tab bar or below the
    // screen — its foot, so the bar leaves only once the whole button is in
    // view. Kept as the flip alone, so a scroll draws nothing again.
    var pageHeight by remember { mutableStateOf(0f) }
    var checkoutBelow by remember { mutableStateOf(false) }
    val tabBarTop = with(density) { (TAB_BAR_ROOM + androidx.compose.foundation.layout.WindowInsets.navigationBars.getBottom(this).toDp()).toPx() }
    val keyboardUp = androidx.compose.foundation.layout.WindowInsets.isImeVisible
    val footerShown = cart != null && !cart.isEmpty && checkoutBelow && !keyboardUp
    Box(Modifier.fillMaxSize().onGloballyPositioned { pageHeight = it.size.height.toFloat() }) {
    Column(
        Modifier.fillMaxSize().background(Brand.ground).verticalScroll(rememberScrollState()).statusBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = TAB_BAR_ROOM),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(app.t("cart.title"), style = inter(24.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
                if (cart != null && cart.itemCount > 0) Text(app.t("cart.itemCount", "count" to cart.itemCount), style = inter(14.sp, 500, Brand.muted))
            }
            SavedHeart(go)
        }
        // The cart searches itself: from five lines, or once words are typed, its own lines narrowed.
        var term by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
        val searching = app.reference.search.queryWords(term).isNotEmpty()
        if (cart != null && !cart.isEmpty && (cart.items.size >= SEARCH_FROM || term.isNotEmpty())) {
            com.netlet.marketplace.ui.components.PageSearchField(term, { term = it }, app.t("search.inCart"))
        }
        when {
            model.unread && cart == null -> Message(app.t("cart.loadFailed"), app.t("common.loadFailedNote"), app.t("home.refreshCatalog")) { scope.launch { model.restore() } }
            cart == null || cart.isEmpty -> {
                Message(app.t("cart.empty"), app.t("cart.emptyNote"), app.t("header.continueShopping")) { go.tab(Tab.HOME) }
                SavedForLaterRow(go)
                // An empty bag offers the way back to what was being looked at: the home page's own
                // shelf, from this phone's history. It runs to the screen's edges, past the page's margin.
                Column(Modifier.pastTheMargin(16.dp)) { com.netlet.marketplace.ui.home.PreviouslyViewed(go) }
            }
            else -> {
                DeliveryAddressCard(go)
                // While searching, each store keeps only its lines that answer, and a store with none is not drawn.
                val matches = { item: CartItem -> !searching || cartLineMatches(app.reference.search, item, term) }
                val found = cart.items.count(matches)
                if (searching) {
                    Text(
                        app.t("cart.searchShown", "term" to "\u2068${term.trim()}\u2069", "count" to found),
                        style = inter(14.sp, 700, Brand.navy),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                if (found == 0) com.netlet.marketplace.ui.components.PageSearchMissed(term.trim(), go, shopWide = false)
                // A bag somebody forgot, said where it is seen rather than in an email nobody can send.
                if (!searching) cart.recovery?.words()?.let { (title, note) ->
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.accentWash)
                            .border(1.dp, Brand.accentInk.copy(alpha = 0.18f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 16.dp, vertical = 12.dp).testTag("cart-recovery"),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(app.t(title.first, "count" to title.second), style = inter(13.sp, 800, Brand.navy))
                        Text(app.t(note.first, if (note.first == "cart.recoveryNoteDays") "days" to note.second else "hours" to note.second), style = inter(12.sp, 400, Brand.muted))
                    }
                }
                val groups = BagGroup.groups(cart)?.mapNotNull { group ->
                    group.items.filter(matches).takeIf { it.isNotEmpty() }?.let { group.copy(items = it) }
                }
                if (groups != null) for (group in groups) StoreCard(group, go)
                else cart.items.filter(matches).takeIf { it.isNotEmpty() }?.let { LinesCard(it, go) }
                Summary(cart, model.syncing)
                Text(app.t("cart.checkoutNote"), style = inter(13.sp, 400, Brand.body))
                // Checkout's words are navy on the brand orange (4.65:1), the shop's rule.
                Box(
                    Modifier.fillMaxWidth().onGloballyPositioned { button ->
                        val foot = button.positionInRoot().y + button.size.height
                        val below = pageHeight > 0f && foot > pageHeight - tabBarTop
                        if (below != checkoutBelow) checkoutBelow = below
                    }
                        // While the bar stands in for it, the bar's is the one TalkBack reads.
                        .then(if (footerShown) Modifier.clearAndSetSemantics {} else Modifier)
                        .clip(RoundedCornerShape(50)).background(Brand.orange).clickable(enabled = !model.syncing) { go.checkout() }
                        .semantics { role = Role.Button }.padding(vertical = 16.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(app.t("cart.checkoutCount", "count" to cart.itemCount), style = inter(16.sp, 700, Brand.deepNavy)) }
                if (!searching) SavedForLaterRow(go)
            }
        }
    }
        androidx.compose.animation.AnimatedVisibility(
            visible = footerShown,
            // Rides down with the tab bar into the room it left.
            modifier = Modifier.align(Alignment.BottomCenter).ridesTabBar(com.netlet.marketplace.ui.LocalTabBarSlide.current),
            enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { it / 3 },
            exit = androidx.compose.animation.fadeOut(),
        ) { cart?.let { CheckoutBar(it, model.syncing) { go.checkout() } } }
    }
}

/** The cart's own search shows from this many lines; a short bag is not pushed down by a field with nothing to search. */
internal const val SEARCH_FROM = 5

/** A line answers the cart's search by its name in either language, its option, its set and its store — the web's `matches`. */
internal fun cartLineMatches(search: com.netlet.marketplace.core.SearchRank, item: CartItem, term: String): Boolean =
    search.textsMatch(
        listOf(item.productTitle, item.productTitleAr, item.variantTitle, item.bundleName, item.vendor?.name, item.vendor?.nameAr),
        term,
    )

/**
 * The total and Checkout over the tab bar while the page's own Checkout is out
 * of reach (the iPhone's footer): solid, and reaching down behind the tab bar
 * so nothing scrolling shows through between them.
 */
@Composable
private fun CheckoutBar(cart: Cart, syncing: Boolean, onCheckout: () -> Unit) {
    val app = LocalApp.current
    val saved = cart.savings
    Column(
        Modifier.fillMaxWidth().shadow(6.dp).background(Brand.ground)
            .border(androidx.compose.foundation.BorderStroke(0.5.dp, Brand.cardLine), androidx.compose.ui.graphics.RectangleShape),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).testTag("cart-checkout-bar"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f).alpha(if (syncing) 0.5f else 1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(app.t("cart.total"), style = inter(12.sp, 400, Brand.ink))
                Text(app.price(cart.total), style = inter(17.sp, 800, Brand.navy), maxLines = 1)
                if (saved.fils > 0) Text(app.t("ios.cart.savingShort", "amount" to app.price(saved)), style = inter(11.sp, 700, Brand.success), maxLines = 1)
            }
            // Navy on the brand orange (4.65:1), the shop's rule.
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(Brand.orange).clickable(enabled = !syncing, onClick = onCheckout)
                    .semantics { role = Role.Button }.padding(horizontal = 22.dp, vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) { Text(app.t("cart.checkoutCount", "count" to cart.itemCount), style = inter(15.sp, 700, Brand.deepNavy)) }
        }
        // Under the floating tab bar: the bar's height, its gap and the system's own bar.
        Spacer(Modifier.fillMaxWidth().navigationBarsPadding().height(72.dp))
    }
}

/** A heart at the end of the title's line: Saved items, the hearts counted (the iPhone's `CartSavedButton`). */
@Composable
private fun SavedHeart(go: Go) {
    val app = LocalApp.current
    val count = (app.saved.ids + app.saved.wished).size
    Box(
        Modifier.size(44.dp).clip(CircleShape).clickable { go.saved() }
            .semantics { role = Role.Button; contentDescription = app.t("header.savedItems", "count" to count) },
        contentAlignment = Alignment.Center,
    ) {
        HeartGlyph(filled = false, size = 22.dp, outline = Brand.navy)
        if (count > 0) CountBadge(count, Modifier.align(Alignment.TopEnd))
    }
}

/** A store's lines and, at the card's foot, how they travel: the store's own delivery. */
@Composable
private fun StoreCard(group: BagGroup, go: Go) {
    val app = LocalApp.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.surface).border(1.dp, Brand.cardLine, RoundedCornerShape(16.dp))) {
        // "Sold by …" opens the store's page.
        Row(
            Modifier.fillMaxWidth().clickable { go.store(group.store.slug) }.semantics(mergeDescendants = true) { role = Role.Button }
                .padding(horizontal = 16.dp, vertical = 12.dp).heightIn(min = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StoreGlyph(16.dp, Brand.navy)
            Text(
                app.t("browse.soldBy", "name" to "⁨${group.store.name(app.language)}⁩"),
                style = inter(14.sp, 700, Brand.navy), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
            )
            ChevronGlyph(12.dp, Brand.muted)
        }
        HorizontalDivider(color = Brand.cardLine)
        Column(Modifier.padding(horizontal = 16.dp)) {
            group.items.forEachIndexed { index, item ->
                Box(Modifier.padding(vertical = 14.dp)) { Line(item, go) }
                if (index < group.items.lastIndex) HorizontalDivider(color = Brand.cardLine)
            }
        }
        if (group.delivery.isNotEmpty()) {
            HorizontalDivider(color = Brand.cardLine)
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // The store's delivery as the server answers it (0085), or from a
                // server from before it, each parcel's line.
                val store = app.cart.cart?.store(group.store.id)
                if (store != null) StoreDeliveryRow(group, store, go) else for (parcel in group.delivery) ParcelLine(parcel)
            }
        }
    }
}

/** A bag any of whose lines names no store: one list, as before. */
@Composable
private fun LinesCard(items: List<CartItem>, go: Go) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.surface).border(1.dp, Brand.cardLine, RoundedCornerShape(16.dp)).padding(horizontal = 16.dp)) {
        items.forEachIndexed { index, item ->
            Box(Modifier.padding(vertical = 14.dp)) { Line(item, go) }
            if (index < items.lastIndex) HorizontalDivider(color = Brand.cardLine)
        }
    }
}

/** One parcel's delivery: what it costs, to which door when not the order's own, and how far to free delivery. */
@Composable
private fun ParcelLine(parcel: CartDeliveryLine) {
    val app = LocalApp.current
    val fast = parcel.choice == "fast"
    val free = parcel.free || parcel.fee.isZero
    val cost = if (free) app.t(if (fast) "cart.storeFastDeliveryFree" else "cart.storeDeliveryFree")
    else app.t(if (fast) "cart.storeFastDelivery" else "cart.storeDelivery", "fee" to app.price(parcel.fee))
    val door = parcel.destinationLabel?.let { app.t("address.sendingTo", "label" to "⁨$it⁩") + " · " }.orEmpty()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (free) TickGlyph(14.dp, Brand.success) else TruckGlyph(16.dp, Brand.body)
            Text(door + cost, style = inter(13.sp, 600, if (free) Brand.success else Brand.body))
        }
        val toFree = parcel.toFree?.takeIf { !it.isZero }
        val progress = BagGroup.freeProgress(parcel)
        if (toFree != null && progress != null) {
            Text(app.t("cart.storeToFree", "amount" to app.price(toFree)), style = inter(12.sp, 700, Brand.accentInk))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50)),
                color = Brand.navy,
                trackColor = Brand.tint,
                drawStopIndicator = {},
            )
        }
    }
}

/**
 * One line: its photo and name (both to the product), what it is, its badges,
 * what it costs and its stepper, whose minus at one is a bin that asks first.
 * The name's row holds the "⋯" and nothing else.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Line(line: CartItem, go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val title = line.title(app.language)
    var refusal by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    var choosingAddress by remember { mutableStateOf(false) }
    var askingPrice by remember { mutableStateOf(false) }
    // Whether the seller takes price requests on this line's option: the one
    // question that decides whether its menu offers a better price.
    var takesRequests by remember(line.variantId) { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(line.variantId, app.features) {
        val id = line.variantId.toIntOrNull()
        takesRequests = id != null && id > 0 && app.isOn("priceOffers") && try {
            app.client.call(com.netlet.marketplace.net.OffersApi.openOn, com.netlet.marketplace.net.OffersApi.VariantIds(listOf(id))).contains(id)
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            false
        }
    }
    // A guest has no address book, so a line's own door is for somebody signed in.
    val hasBook = app.session.user != null
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        RemotePhoto(line.image?.url, null, Modifier.size(84.dp).clip(RoundedCornerShape(12.dp)).background(Brand.surface).clickable { go.product(line.productHandle) })
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    title, style = inter(14.sp, 500, Brand.ink), maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).clickable { go.product(line.productHandle) },
                )
                Box(
                    Modifier.size(width = 44.dp, height = 36.dp).clip(RoundedCornerShape(12.dp)).clickable { menu = true }
                        .semantics { role = Role.Button; contentDescription = app.t("cart.lineMenu", "name" to title) },
                    contentAlignment = Alignment.Center,
                ) { DotsGlyph(18.dp, Brand.navy) }
            }
            line.variantLabel?.let { Text(it, style = inter(12.sp, 400, Brand.muted)) }
            LineBadges(line, onGoing = { choosingAddress = true }.takeIf { hasBook }, onAgreed = { askingPrice = true })
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.Start),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(app.price(line.lineTotal), style = inter(15.sp, 700, Brand.ink), modifier = Modifier.weight(1f, fill = true))
                Stepper(line.quantity, (line.maxQuantity ?: 99).coerceAtLeast(line.quantity), binAtOne = true, compact = true) { next ->
                    if (next == 0) removing = true
                    else scope.launch {
                        val done = app.cart.setQuantity(line.lineId, next)
                        refusal = done.exceptionOrNull()?.let { app.t((it as? ApiError)?.sayKey ?: "cart.updateFailed") }
                    }
                }
            }
            refusal?.let { Text(it, style = inter(12.sp, 500, Brand.danger)) }
        }
    }
    if (menu) LineMenu(
        line, title, onClose = { menu = false }, onRemove = { menu = false; removing = true }, go = go,
        onAddress = { choosingAddress = true }.takeIf { hasBook },
        onPrice = { askingPrice = true }.takeIf { takesRequests },
    )
    if (choosingAddress) LineDestinationSheet(line, title, onClose = { choosingAddress = false }, go = go)
    if (askingPrice) LinePriceSheet(line, title, onClose = { askingPrice = false }, go = go)
    if (removing) RemoveFromCartQuestion(title, { removing = false }) {
        scope.launch {
            val done = app.cart.setQuantity(line.lineId, 0)
            app.toast(if (done.isFailure) app.t("cart.updateFailed") else app.t("cart.removedName", "name" to "⁨$title⁩"))
        }
    }
}

/** What a line has that the line's price does not say: where it goes, and an agreed price. */
@Composable
private fun LineBadges(line: CartItem, onGoing: (() -> Unit)?, onAgreed: () -> Unit) {
    val app = LocalApp.current
    val going = line.destination?.label?.takeIf { it.isNotBlank() }
    val agreed = line.agreedFrom.takeIf { line.priceReason != "member" }
    if (going == null && agreed == null) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // Each badge opens what it is about: where the line goes, and the agreed price.
        going?.let { Badge(app.t("address.sendingTo", "label" to "⁨$it⁩"), onGoing) }
        agreed?.let { Badge(app.t(if (line.agreedByStore == true) "offers.storeFrom" else "offers.agreedFrom", "price" to app.price(it)), onAgreed) }
    }
}

@Composable
private fun Badge(text: String, onClick: (() -> Unit)? = null) {
    Text(
        text, style = inter(12.sp, 600, Brand.navy),
        modifier = Modifier.clip(RoundedCornerShape(50)).background(Brand.tint)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick).semantics { role = Role.Button } else Modifier)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

@Composable
private fun Summary(cart: Cart, syncing: Boolean) {
    val app = LocalApp.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.surface).border(1.dp, Brand.cardLine, RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(app.t("checkout.orderSummary"), style = inter(16.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
        SummaryRow(app.t("cart.subtotal"), app.price(cart.subtotal))
        cart.codeDiscount?.takeIf { it.fils > 0 }?.let { SummaryRow(app.t("checkout.lineCodesTitle"), app.priceOff(it), free = true) }
        val delivery = cart.delivery.total
        SummaryRow(app.t("cart.delivery"), if (delivery.fils == 0L) app.t("cart.deliveryFree") else app.price(delivery), free = delivery.fils == 0L, faint = syncing)
        cart.delivery.memberWaived?.takeIf { it.fils > 0 }?.let {
            Text(app.t("membership.deliveryWaived", "amount" to app.price(it)), style = inter(12.sp, 600, Brand.success))
        }
        val tax = cart.tax
        SummaryRow(
            if (tax != null) app.t("summary.tax", "rate" to "${tax.ratePercent}%") else app.t("summary.taxNone"),
            // No tax is said as KWD 0.000, the summary's rule, never a bare "KWD 0".
            (tax?.amount ?: Money.ZERO).let { if (app.currency == CurrencyTable.SHOP) it.exact(app.language) else app.price(it) },
            faint = syncing,
        )
        Spacer(Modifier.size(2.dp))
        SummaryRow(app.t("cart.total"), app.price(cart.total), bold = true, faint = syncing)
        // What the bag saves, from figures each line already shows, only added up.
        val savings = cart.savings
        if (savings.fils > 0) {
            Text(
                app.t("ios.cart.savingTotal", "amount" to app.price(savings)),
                style = inter(13.sp, 700, Brand.success),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Brand.successFill).padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
        // Read in another currency, the cart still says what is paid: dinars.
        if (app.currency != CurrencyTable.SHOP) {
            Text(
                app.t("currency.paidInDinars", "amount" to cart.total.formatted(app.language)),
                style = inter(12.sp, 600, Brand.navy),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String, bold: Boolean = false, free: Boolean = false, faint: Boolean = false) {
    Row(Modifier.fillMaxWidth().alpha(if (faint) 0.5f else 1f)) {
        Text(label, style = inter(if (bold) 17.sp else 14.sp, if (bold) 700 else 400, Brand.body), modifier = Modifier.weight(1f))
        Text(value, style = inter(if (bold) 17.sp else 14.sp, if (bold) 700 else 500, if (free) Brand.success else Brand.ink))
    }
}

@Composable
private fun Message(title: String, note: String, action: String, onAction: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brand.surface).border(1.dp, Brand.cardLine, RoundedCornerShape(18.dp)).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, style = inter(18.sp, 700, Brand.ink), textAlign = TextAlign.Center)
        Text(note, style = inter(14.sp, 400, Brand.body), textAlign = TextAlign.Center)
        Spacer(Modifier.width(4.dp))
        NavyButton(action, onClick = onAction)
    }
}
