package com.netlet.marketplace.ui.product

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.model.Complement
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.model.ProductBundle
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.ProductCard
import com.netlet.marketplace.ui.rememberKeptState
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/**
 * The sets this variant is part of, cheaper together — the iPhone's
 * `BundlesPanel` and the web's `BundleOffer`: each set's name, its items (and
 * whose, for a set across stores), its price beside what they come to apart
 * and what it saves, and "Add the set to your cart". A set goes into the bag
 * whole, each line carrying the set, or not at all. Nothing is drawn for a
 * variant in no set, and a read that fails draws nothing either: it is an
 * offer, never something the page is for.
 */
@Composable
fun BundlesPanel(variantId: String) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val language = app.language
    // Kept with the page, as the other two shelves here are: gone on Back, the page under them was shorter and lost its place.
    var sets by rememberKeptState<List<ProductBundle>>("BundlesPanel.sets", variantId) { emptyList() }
    var adding by remember(variantId) { mutableStateOf<Int?>(null) }
    // The set just added, said under its button (and to TalkBack) as it lands.
    var added by remember(variantId) { mutableStateOf<Int?>(null) }
    LaunchedEffect(variantId) {
        sets = runCatching { app.client.call(Api.bundles, Api.VariantText(variantId)) }.getOrElse {
            if (it is kotlinx.coroutines.CancellationException) throw it
            sets
        }
    }
    if (sets.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(app.t("bundle.heading"), style = inter(17.sp, 800, Brand.navy), modifier = Modifier.semantics { heading() })
        for (set in sets) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Brand.surface)
                    .border(1.dp, Brand.line, RoundedCornerShape(14.dp)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(set.name(language), style = inter(15.sp, 700, Brand.ink))
                for (member in set.members) {
                    val count = if (member.quantity > 1) " ×${member.quantity}" else ""
                    val store = if (set.crossVendor) member.store(language)?.let { " · ⁨$it⁩" }.orEmpty() else ""
                    Text("· ⁨${member.title(language)}⁩$count$store", style = inter(13.sp, 400, Brand.body))
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(app.price(set.bundlePrice), style = inter(17.sp, 800, Brand.ink))
                    Text(app.price(set.separately), style = inter(13.sp, 400, Brand.muted).copy(textDecoration = TextDecoration.LineThrough))
                    Text(app.t("bundle.saving", "amount" to app.price(set.saving)), style = inter(12.sp, 700, Brand.success))
                }
                NavyButton(
                    app.t("bundle.add"),
                    Modifier.fillMaxWidth(),
                    enabled = adding == null,
                ) {
                    if (adding != null) return@NavyButton
                    adding = set.id
                    scope.launch {
                        val lines = set.members.map { Api.CartLine(it.variantId.toString(), it.quantity, bundleId = set.id) }
                        val took = app.cart.addSet(lines).isSuccess
                        adding = null
                        if (took) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            added = set.id
                            app.toast(app.t("bundle.added", "name" to set.name(language)))
                        } else {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            app.toast(app.t("cart.addFailed"))
                        }
                    }
                }
                if (added == set.id) {
                    Text(
                        app.t("bundle.added", "name" to set.name(language)),
                        style = inter(13.sp, 600, Brand.success),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                Text(app.t("bundle.allOrNothing"), style = inter(12.sp, 400, Brand.muted))
            }
        }
    }
}

/**
 * What shoppers bought with this product — the iPhone's `BoughtTogetherShelf`
 * and the web's `BoughtTogether`: up to four cards, two to a row, each under
 * the line that says why, "Another seller" winning over the percentage (the
 * fact that changes what the shopper signs up for), and a share under a fifth
 * saying nothing, being a number pretending to be a reason. Only while the
 * `boughtTogether` switch is on; nothing is drawn with nothing to show.
 */
@Composable
fun BoughtTogetherShelf(product: Product, onOpen: (Product) -> Unit) {
    val app = LocalApp.current
    var items by rememberKeptState<List<Complement>>("BoughtTogetherShelf.items", product.id) { emptyList() }
    val on = app.isOn("boughtTogether")
    LaunchedEffect(product.id, app.language, on) {
        if (!on) { items = emptyList(); return@LaunchedEffect }
        items = runCatching { app.client.call(Api.boughtTogether, Api.TogetherInput(product.id, 4, app.language.code)) }.getOrElse {
            if (it is kotlinx.coroutines.CancellationException) throw it
            items
        }
    }
    if (items.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // The page's own heading, on the page's edge with its note (a shelf's heading has a gutter of its own).
        Text(app.t("together.heading"), style = inter(18.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
        Text(app.t("together.note"), style = inter(13.sp, 400, Brand.muted))
        for (pair in items.chunked(2)) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (item in pair) {
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        ProductCard(item.product, Modifier.weight(1f), onOpen = onOpen)
                        togetherReason(item)?.let { Text(it, style = inter(12.sp, 600, if (item.crossVendor) Brand.accentInk else Brand.muted)) }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/**
 * Others of the same kind at the foot of the page (`commerce.products.related`,
 * the web's and the iPhone's "Related products"), chosen by the server over
 * everything on sale. Nothing is drawn with none, nor when they could not be read.
 */
@Composable
fun RelatedShelf(product: Product, onOpen: (Product) -> Unit) {
    val app = LocalApp.current
    var items by rememberKeptState<List<Product>>("RelatedShelf.items", product.id) { emptyList() }
    LaunchedEffect(product.id, app.language) {
        items = runCatching { app.client.call(Api.related, Api.RelatedTo(product.id, app.language.code)) }.getOrElse {
            if (it is kotlinx.coroutines.CancellationException) throw it
            items
        }
    }
    if (items.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(app.t("product.relatedTitle"), style = inter(18.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
        for (pair in items.chunked(2)) com.netlet.marketplace.ui.components.ProductPair(pair, onOpen = onOpen)
    }
}

/** Why a card is there: another seller, or how many also took it, from a fifth. */
@Composable
private fun togetherReason(item: Complement): String? {
    val app = LocalApp.current
    return when {
        item.crossVendor -> app.t("together.otherSeller")
        item.confidence >= 0.2 -> app.t("together.confidence", "percent" to Math.round(item.confidence * 100).toInt())
        else -> null
    }
}
