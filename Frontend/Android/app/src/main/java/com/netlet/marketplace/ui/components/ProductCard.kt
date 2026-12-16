package com.netlet.marketplace.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.Shelves
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * A product as a card — the website's phone card and the iPhone app's: a
 * square photograph fitted whole on white, the name, the stars, the price,
 * and the bag on the photo. A white plus in the photo's end corner adds one
 * at once and opens a navy stepper across its foot; once the presses stop
 * for `SETTLE_MS` it folds to the cart and the count, which opens it again.
 * A product with sizes gets a plus that opens its page, a sold-out one no
 * plus at all.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ProductCard(product: Product, modifier: Modifier = Modifier, note: String? = null, onOpen: (Product) -> Unit) {
    val app = LocalApp.current
    val variant = product.leadVariant
    val inBag = variant?.let { app.cart.quantityOf(it.id) } ?: 0
    val haptics = LocalHapticFeedback.current
    // The card gives under the finger and springs back as it lifts.
    val press = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Column(
        modifier.testTag("card-${product.id}").givesUnderFinger(press).clip(RoundedCornerShape(16.dp)).background(Brand.surface).border(1.dp, Brand.cardLine, RoundedCornerShape(16.dp))
            // A press opens the product; holding it opens the preview over the
            // page (the iPhone's). The plus, the stepper, the heart and Buy now
            // take their own presses, so a hold on them is theirs.
            .combinedClickable(
                interactionSource = press,
                indication = androidx.compose.foundation.LocalIndication.current,
                onLongClickLabel = app.t("quick.title"),
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    app.previewing = product
                },
                onClick = { onOpen(product) },
            ),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
            RemotePhoto(product.images.firstOrNull()?.url, product.images.firstOrNull()?.altText ?: product.title, Modifier.fillMaxWidth().aspectRatio(1f))
            val percent = Shelves.bestSaving(product)
            if (percent > 0) SavingBadge(percent, Modifier.align(Alignment.TopStart).padding(8.dp))
            if (!product.isAvailable) {
                Text(
                    app.t("product.soldOut"),
                    style = inter(12.sp, 600, Brand.photoInk),
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp).background(Color.White.copy(alpha = 0.92f), RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            } else {
                PhotoCartControl(product, inBag, Modifier.align(Alignment.BottomEnd).padding(8.dp), onOpen)
            }
            HeartButton(product.id, product.title, Modifier.align(Alignment.TopEnd).padding(8.dp), size = 34.dp)
        }
        Column(Modifier.padding(horizontal = 10.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(product.title, style = inter(14.sp, 500, Brand.ink, lineHeight = 19.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            // Why it is on this shelf: "Sponsored · the store", or what Picked for you learnt.
            if (note != null) Text(note, style = inter(12.sp, 500, Brand.muted), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (product.isRefurbished) RefurbishedBadge()
            product.reviewSummary?.takeIf { it.count > 0 }?.let { StarRow(it.average, it.count) }
            PriceLine(variant, product.priceRange.min, size = 15)
            // Nothing of it can be bought: the one action is to be told when it can.
            if (!product.isAvailable) ReminderPill(product, Modifier.padding(top = 4.dp))
            // Once the plus has put it in the bag, "Buy N now" buys that line
            // alone (the web's card rule); a product not in the bag has none.
            else if (variant != null && inBag > 0 && !product.needsChoice) BuyNowPill(product, variant.id, inBag, Modifier.padding(top = 4.dp))
        }
    }
}

const val SETTLE_MS = 2500L

/** "Buy N now" under a card's price: the bag's plain line, bought on its own. */
@Composable
private fun BuyNowPill(product: Product, variantId: String, inBag: Int, modifier: Modifier) {
    val app = LocalApp.current
    val go = com.netlet.marketplace.ui.LocalGo.current
    val scope = rememberCoroutineScope()
    var buying by remember { mutableStateOf(false) }
    val words = if (inBag > 1) app.t("product.buyNowCount", "count" to inBag) else app.t("product.buyNow")
    Box(
        modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(50)).background(Brand.surface)
            .border(1.dp, Brand.navy.copy(alpha = 0.22f), RoundedCornerShape(50))
            .clickable(enabled = !buying) {
                scope.launch {
                    buying = true
                    val refused = app.cart.buyNow(variantId, inBag)
                    buying = false
                    if (refused == null) go?.checkout() else app.toast(app.t(refused))
                }
            }
            // Its name starts with the words drawn, so a voice can say what it sees.
            .semantics { contentDescription = app.t("card.buyCountName", "count" to inBag, "name" to product.title); this[androidx.compose.ui.semantics.SemanticsProperties.Role] = androidx.compose.ui.semantics.Role.Button },
        contentAlignment = Alignment.Center,
    ) {
        Text(words, style = inter(14.sp, 500, Brand.navy), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PhotoCartControl(product: Product, inBag: Int, modifier: Modifier, onOpen: (Product) -> Unit) {
    val app = LocalApp.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var presses by remember { mutableIntStateOf(0) }
    var removing by remember { mutableStateOf(false) }
    val variant = product.leadVariant ?: return
    LaunchedEffect(open, presses) {
        if (open) {
            delay(SETTLE_MS)
            open = false
        }
    }
    fun press(change: Int) {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        presses += 1
        val next = (inBag + change).coerceAtLeast(0)
        scope.launch {
            val done = app.cart.setVariantQuantity(product, variant, next)
            if (done.isFailure) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }
    val glass = Modifier.shadow(4.dp, RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.94f), RoundedCornerShape(50))
    AnimatedContent(targetState = when {
        product.needsChoice || inBag == 0 -> 0
        open -> 2
        else -> 1
    }, modifier = modifier, label = "photo cart") { face ->
        when (face) {
            0 -> Box(
                glass.size(40.dp).clip(CircleShape).clickable {
                    if (product.needsChoice) onOpen(product) else { open = true; press(1) }
                }.semantics { contentDescription = if (product.needsChoice) app.t("card.chooseName", "name" to product.title) else app.t("card.addName", "name" to product.title) },
                contentAlignment = Alignment.Center,
            ) { PlusMinus(plus = true, color = Brand.photoInk) }
            1 -> Row(
                glass.height(40.dp).clip(RoundedCornerShape(50)).clickable { open = true; presses += 1 }.padding(horizontal = 12.dp)
                    .semantics(mergeDescendants = true) { contentDescription = app.t("card.changeQuantity", "count" to inBag, "name" to product.title) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CartGlyph(Brand.photoInk)
                Spacer(Modifier.width(6.dp))
                Text("$inBag", style = inter(16.sp, 700, Brand.photoInk))
            }
            else -> Row(
                Modifier.height(40.dp).background(Brand.navyFill, RoundedCornerShape(50)).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // At one the minus is a bin, and asks before the line leaves the bag.
                Box(
                    Modifier.size(36.dp).clip(CircleShape).clickable { if (inBag == 1) { presses += 1; removing = true } else press(-1) }
                        .then(if (inBag == 1) Modifier.semantics { contentDescription = app.t("cart.removeFromCart") } else Modifier),
                    contentAlignment = Alignment.Center,
                ) { if (inBag == 1) BinGlyph(16.dp, Color.White) else PlusMinus(plus = false, color = Color.White) }
                Text("$inBag", style = inter(15.sp, 700, Color.White), modifier = Modifier.width(28.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Box(Modifier.size(36.dp).clip(CircleShape).clickable { press(1) }, contentAlignment = Alignment.Center) { PlusMinus(plus = true, color = Color.White) }
            }
        }
    }
    if (removing) RemoveFromCartQuestion(product.title, { removing = false }) { press(-1) }
}

@Composable
fun PlusMinus(plus: Boolean, color: Color = Brand.nearBlack, size: androidx.compose.ui.unit.Dp = 16.dp) {
    androidx.compose.foundation.Canvas(Modifier.size(size)) {
        val w = this.size.width
        val stroke = w * 0.14f
        drawLine(color, androidx.compose.ui.geometry.Offset(w * 0.15f, w / 2), androidx.compose.ui.geometry.Offset(w * 0.85f, w / 2), stroke, androidx.compose.ui.graphics.StrokeCap.Round)
        if (plus) drawLine(color, androidx.compose.ui.geometry.Offset(w / 2, w * 0.15f), androidx.compose.ui.geometry.Offset(w / 2, w * 0.85f), stroke, androidx.compose.ui.graphics.StrokeCap.Round)
    }
}

/** The tab bar's own cart, drawn small. */
@Composable
fun CartGlyph(color: Color = Brand.nearBlack) {
    val app = LocalApp.current
    app.reference.tabIcons.icons["cart"]?.let { drawing ->
        Box(Modifier.size(20.dp)) {
            TabIconImage(drawing.copy(size = 20.0), filled = false, tint = color, defaultStroke = app.reference.tabIcons.strokeWidth, defaultSize = 20.0)
        }
    }
}

/**
 * Two cards side by side, each the row's height, as the website's grid and
 * the iPhone's draw them: a card with Notify me or stars under it no longer
 * leaves its neighbour stopping short. A grid lays its products out in these
 * pairs (`chunked(2)`), each spanning the grid's two columns.
 */
@Composable
fun ProductPair(pair: List<Product>, note: (Product) -> String? = { null }, modifier: Modifier = Modifier, onOpen: (Product) -> Unit) {
    Row(modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        for (product in pair) ProductCard(product, Modifier.weight(1f).fillMaxHeight(), note(product), onOpen)
        if (pair.size == 1) Spacer(Modifier.weight(1f))
    }
}
