package com.netlet.marketplace.ui.cart

import com.netlet.marketplace.ui.account.displayNumber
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.model.CartItem
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.net.MoreAccountApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.Tab
import com.netlet.marketplace.ui.components.BinGlyph
import com.netlet.marketplace.ui.components.BookmarkGlyph
import com.netlet.marketplace.ui.components.ChevronGlyph
import com.netlet.marketplace.ui.components.GiftGlyph
import com.netlet.marketplace.ui.components.HeartQuestion
import com.netlet.marketplace.ui.components.HeartStep
import com.netlet.marketplace.ui.components.PinGlyph
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.ShareGlyph
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.components.TagGlyph
import com.netlet.marketplace.ui.components.TickGlyph
import com.netlet.marketplace.ui.components.TruckGlyph
import com.netlet.marketplace.ui.components.productLink
import com.netlet.marketplace.ui.components.shareProduct
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

private val CardShape = RoundedCornerShape(16.dp)
private fun Modifier.card() = this.fillMaxWidth().clip(CardShape).background(Brand.surface).border(1.dp, Brand.cardLine, CardShape)

/**
 * Where the order goes, as the cart's first card (the iPhone's
 * `DeliveryAddressCard`): the address in use with its name, number and line,
 * and Change; the question when there is none; and for a guest, a way to sign
 * in to deliver to an address they saved. Checkout starts from the same one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DeliveryAddressCard(go: Go) {
    val app = LocalApp.current
    val delivery = app.delivery
    val user = app.session.user
    val signedIn = user != null
    var choosing by remember { mutableStateOf(false) }
    LaunchedEffect(user?.id) { if (signedIn) delivery.refresh() }
    val book = delivery.book
    val address = if (signedIn) delivery.inUse else null
    Row(Modifier.card().padding(16.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(Brand.accentWash), contentAlignment = Alignment.Center) { PinGlyph(18.dp, Brand.accentInk) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(app.t("home.deliverTo"), style = inter(12.sp, 600, Brand.muted))
            when {
                signedIn && book.value == null && book !is LoadState.Failed -> {
                    Skeleton(Modifier.width(110.dp).height(15.dp))
                    Skeleton(Modifier.width(190.dp).height(12.dp))
                }
                address != null -> {
                    Text(address.label, style = inter(15.sp, 700, Brand.navy))
                    val name = address.contactName?.trim()?.takeIf { it.isNotEmpty() } ?: user?.name?.trim()?.takeIf { it.isNotEmpty() }
                    val phone = (address.contactPhone ?: user?.phone)?.trim()?.takeIf { it.isNotEmpty() }
                    val who = listOfNotNull(name?.let { "⁨$it⁩" }, phone?.let { displayNumber(it).let { shown -> if (shown.startsWith("\u2066")) shown else "\u2066$shown\u2069" } }).joinToString(" · ")
                    if (who.isNotEmpty()) Text(who, style = inter(13.sp, 600, Brand.body))
                    val zone = app.kuwait.governorates.firstOrNull { it.id == address.governorate }?.label(app.language)
                    // The line is typed in either language: isolated, it keeps its own order beside the governorate's name.
                    val place = listOfNotNull(zone, address.addressLine?.takeIf { it.isNotBlank() }?.let { "\u2068$it\u2069" }).joinToString(" · ")
                    if (place.isNotEmpty()) Text(place, style = inter(13.sp, 400, Brand.muted), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                signedIn && book is LoadState.Failed -> {
                    Text(app.t("delivery.loadFailed"), style = inter(15.sp, 700, Brand.navy))
                    Text(app.t("common.loadFailedNote"), style = inter(13.sp, 400, Brand.muted))
                }
                signedIn -> {
                    Text(app.t("cart.chooseAddress"), style = inter(15.sp, 700, Brand.navy))
                    Text(app.t("cart.chooseAddressNote"), style = inter(13.sp, 400, Brand.muted))
                }
                else -> {
                    Text(app.t("cart.chooseAddress"), style = inter(15.sp, 700, Brand.navy))
                    Text(app.t("cart.guestAddressNote"), style = inter(13.sp, 400, Brand.muted))
                }
            }
        }
        val label = when {
            !signedIn -> app.t("header.signIn")
            book is LoadState.Failed && address == null -> app.t("home.refreshCatalog")
            address == null -> app.t("cart.choose")
            else -> app.t("cart.change")
        }
        Box(
            Modifier.heightIn(min = 36.dp).clip(RoundedCornerShape(50))
                .then(if (address == null) Modifier.background(Brand.navyFill) else Modifier.border(1.dp, Brand.line, RoundedCornerShape(50)))
                .clickable {
                    when {
                        !signedIn -> go.tab(Tab.PROFILE)
                        book is LoadState.Failed && address == null -> app.scope.launch { delivery.refresh() }
                        book.value.isNullOrEmpty() -> go.addresses()
                        else -> choosing = true
                    }
                }
                .semantics { role = Role.Button; if (address != null) contentDescription = app.t("cart.changeAddress") }
                .padding(horizontal = 16.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) { Text(label, style = inter(13.sp, 700, if (address == null) Color.White else Brand.navy)) }
    }
    if (choosing) {
        ModalBottomSheet(onDismissRequest = { choosing = false }, containerColor = Brand.surface) {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(app.t("home.deliverTo"), style = inter(20.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
                for (saved in book.value.orEmpty()) {
                    val chosen = saved.id == address?.id
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (chosen) Brand.tint else Brand.surface)
                            .border(1.dp, if (chosen) Brand.navy else Brand.cardLine, RoundedCornerShape(14.dp))
                            .clickable { delivery.choose(saved.id); choosing = false }.semantics { role = Role.RadioButton }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(saved.label, style = inter(15.sp, 700, Brand.navy))
                            saved.addressLine?.let { Text(it, style = inter(13.sp, 400, Brand.body), maxLines = 2, overflow = TextOverflow.Ellipsis) }
                        }
                        if (chosen) TickGlyph(16.dp, Brand.navy)
                    }
                }
                Text(
                    app.t("address.add"), style = inter(15.sp, 600, Brand.navy),
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { choosing = false; go.addresses() }
                        .semantics { role = Role.Button }.padding(14.dp),
                )
            }
        }
    }
}

/**
 * A line's menu, a sheet naming the product (the iPhone's `LineMenuSheet`):
 * Save for later — into Saved, out of the bag only once it is there, with Undo
 * for a plain line — Move to wishlist (signed in, the heart's second
 * question), Share and Remove, which asks first. No View product, on the
 * owner's word: the line's photo and name already open it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LineMenu(
    line: CartItem,
    title: String,
    onClose: () -> Unit,
    onRemove: () -> Unit,
    go: Go,
    onAddress: (() -> Unit)? = null,
    onPrice: (() -> Unit)? = null,
) {
    val app = LocalApp.current
    val context = LocalContext.current
    var wishing by remember { mutableStateOf(false) }
    val productId = line.productId
    val named = "⁨$title⁩"
    fun later() = app.scope.launch {
        val id = productId ?: return@launch
        val wasSaved = app.saved.isSaved(id)
        // Out of the bag only once it is in Saved: a save that failed must not take the line away.
        if (!app.saved.save(id)) return@launch app.toast(app.t("cart.updateFailed"))
        if (app.cart.setQuantity(line.lineId, 0).isFailure) return@launch app.toast(app.t("cart.updateFailed"))
        // A plain line can be put straight back; one with extras or a set's price cannot.
        val plain = line.addons.isNullOrEmpty() && line.bundleName == null
        app.toast(app.t("cart.savedForLater", "name" to named), undo = if (!plain) null else {
            {
                app.scope.launch {
                    if (app.cart.add(line.variantId, line.quantity).isFailure) app.toast(app.t("cart.addFailed"))
                    if (!wasSaved) app.saved.unsave(id)
                }
            }
        })
    }
    fun toWishlist(public: Boolean) = app.scope.launch {
        val id = productId ?: return@launch
        val answer = app.saved.wish(id, public, app.t(if (public) "wish.defaultPublic" else "wish.defaultPrivate"))
            ?: return@launch app.toast(app.t("cart.updateFailed"))
        if (app.cart.setQuantity(line.lineId, 0).isFailure) return@launch app.toast(app.t("cart.updateFailed"))
        app.toast(app.t(if (public) "wish.addedPublic" else "wish.addedPrivate", "list" to answer.title))
    }
    if (wishing) {
        ModalBottomSheet(onDismissRequest = { wishing = false; onClose() }, containerColor = Brand.surface) {
            HeartQuestion(
                step = HeartStep.Which,
                signedIn = true,
                onSaved = {},
                onWishlist = {},
                onWish = { public -> wishing = false; onClose(); toWishlist(public) },
                onBack = { wishing = false },
                onSignIn = {},
            )
        }
        return
    }
    ModalBottomSheet(onDismissRequest = onClose, containerColor = Brand.surface) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Row(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RemotePhoto(line.image?.url, null, Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(Brand.surface))
                Text(title, style = inter(15.sp, 700, Brand.navy), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).semantics { heading() })
            }
            HorizontalDivider(color = Brand.cardLine)
            Spacer(Modifier.height(6.dp))
            if (productId != null) MenuRow({ BookmarkGlyph() }, app.t("cart.saveForLater")) { onClose(); later() }
            if (productId != null && app.session.user != null && app.isOn("wishlists")) MenuRow({ GiftGlyph() }, app.t("cart.moveToWishlist")) { wishing = true }
            // Where this line goes, for somebody with an address book; a better price, where the seller takes requests.
            onAddress?.let { open -> MenuRow({ TruckGlyph(18.dp, Brand.navy) }, app.t("address.lineShort")) { onClose(); open() } }
            onPrice?.let { open -> MenuRow({ TagGlyph() }, app.t("offers.heading")) { onClose(); open() } }
            MenuRow({ ShareGlyph(Modifier.size(20.dp)) }, app.t("cart.shareItem")) {
                onClose()
                shareProduct(context, app.t("product.share", "name" to title), title, productLink(line.productHandle, app.memberCode?.code))
            }
            MenuRow({ BinGlyph(18.dp, Brand.danger) }, app.t("cart.removeFromCart"), danger = true) { onRemove() }
        }
    }
}

/**
 * Where one line goes (the web's `LineDestination`, the iPhone's
 * `LineDestinationSheet`): every line goes where the order goes — the address
 * in use, the cart's first card — until it is told otherwise here. The choice
 * is the line's own (`commerce.setDestination`, kept on the bag's line and
 * frozen on the order's), said on the line as "Going to …".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LineDestinationSheet(line: CartItem, title: String, onClose: () -> Unit, go: Go) {
    val app = LocalApp.current
    val main = app.delivery.inUse
    val current = line.destination?.id
    val others = app.cart.cart?.addresses.orEmpty().filter { it.id != main?.id }
    fun choose(id: Int?) {
        onClose()
        app.scope.launch { if (!app.cart.setDestination(line.lineId, id)) app.toast(app.t("cart.updateFailed")) }
    }
    ModalBottomSheet(onDismissRequest = onClose, containerColor = Brand.surface) {
        Column(Modifier.padding(bottom = 24.dp)) {
            LineSheetHead(line, title, app.t("address.lineIntro"))
            HorizontalDivider(color = Brand.cardLine)
            Spacer(Modifier.height(6.dp))
            DoorRow({ PinGlyph(18.dp, Brand.navy) }, app.t("address.orderAddress"), main?.label, current == null || current == main?.id) { choose(null) }
            for (address in others) DoorRow({ PinGlyph(18.dp, Brand.navy) }, address.label, null, current == address.id) { choose(address.id) }
            DoorRow({ Text("+", style = inter(20.sp, 600, Brand.navy)) }, app.t("address.add"), null, null) { onClose(); go.addresses() }
        }
    }
}

/**
 * A better price for one line (the web's `LineDiscount`, the iPhone's
 * `LineDiscountSheet`): the price request asked from the line — what the
 * seller agrees is this shopper's price for that variant, so it lowers that
 * line alone. A guest is offered the sign-in.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LinePriceSheet(line: CartItem, title: String, onClose: () -> Unit, go: Go) {
    val app = LocalApp.current
    val listed = line.agreedFrom ?: line.unitPrice
    ModalBottomSheet(onDismissRequest = onClose, containerColor = Brand.surface, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Text(app.t("offers.heading"), style = inter(18.sp, 700, Brand.ink), modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp).semantics { heading() })
            LineSheetHead(line, title, app.t("offers.lineNote", "price" to app.money(listed)))
            HorizontalDivider(color = Brand.cardLine)
            Box(Modifier.padding(20.dp)) {
                com.netlet.marketplace.ui.product.PriceRequestPanel(
                    com.netlet.marketplace.model.ProductVariant(id = line.variantId, title = line.variantTitle, price = listed, availableForSale = true),
                    embedded = true,
                    onSignIn = { onClose(); go.tab(com.netlet.marketplace.ui.Tab.PROFILE) },
                )
            }
        }
    }
}

/** A line's sheet starts with what it is about: its photo, its name and a line saying what the sheet does. */
@Composable
private fun LineSheetHead(line: CartItem, title: String, note: String) {
    Row(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 14.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        RemotePhoto(line.image?.url, null, Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(Brand.surface))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = inter(15.sp, 700, Brand.navy), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(note, style = inter(12.sp, 400, Brand.muted))
        }
    }
}

/** One door a line may go to, ticked where it goes now. */
@Composable
private fun DoorRow(glyph: @Composable () -> Unit, text: String, note: String?, checked: Boolean?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { if (checked != null) { role = Role.RadioButton; selected = checked } else role = Role.Button }
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { glyph() }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text, style = inter(15.sp, 600, Brand.navy))
            note?.takeIf { it.isNotBlank() }?.let { Text(it, style = inter(13.sp, 400, Brand.muted)) }
        }
        if (checked == true) TickGlyph(16.dp, Brand.navy)
    }
}

@Composable
private fun MenuRow(glyph: @Composable () -> Unit, text: String, danger: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onClick).semantics(mergeDescendants = true) { role = Role.Button }.padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { glyph() }
        Text(text, style = inter(15.sp, 600, if (danger) Brand.danger else Brand.navy))
    }
}

/**
 * Saved for later, under Checkout (the iPhone's `SavedForLaterRow`): Saved,
 * newest first, less what is in the bag, read by id, a sideways row with Move
 * to cart, Choose an option for one with sizes, or Sold out. Moving one in
 * takes it out of Saved.
 */
@Composable
internal fun SavedForLaterRow(go: Go) {
    val app = LocalApp.current
    val inBag = app.cart.cart?.items.orEmpty().mapNotNull { it.productId }.toSet()
    val wanted = app.saved.ids.toList().reversed().filter { it !in inBag }.take(MOST_SAVED)
    val key = wanted.joinToString(",") + "|" + app.language.code
    var products by remember { mutableStateOf<List<Product>>(emptyList()) }
    var loadedFor by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(key) {
        if (wanted.isEmpty()) { products = emptyList(); loadedFor = key; return@LaunchedEffect }
        try {
            products = app.client.call(MoreAccountApi.productsByIds, MoreAccountApi.Ids(wanted, app.language.code))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
        }
        loadedFor = key
    }
    val shown = wanted.mapNotNull { id -> products.firstOrNull { it.id == id } }
    val waiting = shown.isEmpty() && wanted.isNotEmpty() && loadedFor != key
    if (shown.isEmpty() && !waiting) return
    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(app.t("cart.savedTitle"), style = inter(17.sp, 700, Brand.navy), modifier = Modifier.weight(1f).semantics { heading() })
            Row(
                Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).clickable { go.saved() }.semantics(mergeDescendants = true) { role = Role.Button }.padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(app.t("home.viewAll"), style = inter(14.sp, 700, Brand.accentInk))
                ChevronGlyph(12.dp, Brand.accentInk)
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (waiting) repeat(minOf(wanted.size, 3)) { Skeleton(Modifier.width(152.dp).height(250.dp).clip(CardShape)) }
            else for (product in shown) SavedCard(product, go)
        }
    }
}

const val MOST_SAVED = 12

@Composable
private fun SavedCard(product: Product, go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val title = product.title
    val variant = product.leadVariant
    Column(Modifier.width(152.dp).clip(CardShape).background(Brand.surface).border(1.dp, Brand.cardLine, CardShape).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        RemotePhoto(product.images.firstOrNull()?.url, null, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(Color.White).clickable { go.product(product.handle) })
        Text(title, style = inter(13.sp, 500, Brand.ink), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.heightIn(min = 34.dp).clickable { go.product(product.handle) })
        variant?.let { Text(app.price(it.price), style = inter(15.sp, 700, Brand.ink)) }
        val face = when {
            !product.isAvailable -> app.t("product.soldOut")
            product.needsChoice -> app.t("product.chooseOption")
            else -> app.t("cart.moveToCart")
        }
        val active = product.isAvailable
        Box(
            Modifier.fillMaxWidth().heightIn(min = 36.dp).clip(RoundedCornerShape(50))
                .then(if (active) Modifier.border(1.dp, Brand.line, RoundedCornerShape(50)) else Modifier.background(Brand.tint))
                .clickable(enabled = active) {
                    if (product.needsChoice) go.product(product.handle)
                    else scope.launch {
                        val lead = variant ?: return@launch
                        if (app.cart.add(lead.id, 1).isFailure) return@launch app.toast(app.t("cart.addFailed"))
                        app.saved.unsave(product.id)
                        app.toast(app.t("cart.movedToCart", "name" to "⁨$title⁩"))
                    }
                }
                .semantics {
                    role = Role.Button
                    if (active && !product.needsChoice) contentDescription = app.t("cart.moveToCartName", "name" to title)
                },
            contentAlignment = Alignment.Center,
        ) { Text(face, style = inter(13.sp, 700, if (active) Brand.navy else Brand.muted)) }
    }
}
