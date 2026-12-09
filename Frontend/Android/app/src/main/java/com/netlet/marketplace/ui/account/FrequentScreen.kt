package com.netlet.marketplace.ui.account

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.FrequentEntry
import com.netlet.marketplace.model.FrequentList
import com.netlet.marketplace.model.FrequentRules
import com.netlet.marketplace.model.FrequentSuggestion
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.net.FrequentApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.TAB_BAR_ROOM
import com.netlet.marketplace.ui.Tab
import com.netlet.marketplace.ui.components.ChoiceCircle
import com.netlet.marketplace.ui.components.Chosen
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.product.Stepper
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Frequently bought, the web's `AccountFrequent`: what the shopper buys again
 * and again, each at the option they buy and the amount they usually take.
 * It fills the bag and never orders: a row's Add to cart puts its usual
 * amount in, held to what there is (`FrequentRules.addable`), and the chosen
 * rows go in together; checkout is still the shopper's own press. The usual
 * amount is written once the presses stop; what has not been left out is
 * chosen, so a row added later is chosen without anybody choosing it.
 * "From your past orders" offers what was bought before and not put on.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FrequentScreen(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<LoadState<FrequentList>>(LoadState.Loading) }
    var suggestions by remember { mutableStateOf<List<FrequentSuggestion>>(emptyList()) }
    var left by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var status by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    var removingChosen by remember { mutableStateOf(false) }
    val ceiling = app.reference.rules.maxLineQuantity
    suspend fun load() {
        val locale = Api.LocaleOnly(app.language.code)
        state = try { LoadState.Loaded(app.client.call(FrequentApi.list, locale)) } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (state is LoadState.Loaded) return else LoadState.Failed(failure.asApiError())
        }
        suggestions = runCatching { app.client.call(FrequentApi.suggestions, locale) }.getOrDefault(emptyList())
    }
    fun addable(item: FrequentEntry, usual: Int = item.quantity): Int {
        if (FrequentRules.state(item.product, item.variantId) != FrequentRules.State.READY) return 0
        val variant = item.product?.variants?.firstOrNull { it.id == item.variantId } ?: return 0
        return FrequentRules.addable(usual, variant.maxQuantity, app.cart.quantityOf(item.variantId), ceiling)
    }
    LaunchedEffect(app.language) { load() }
    Column(
        Modifier.fillMaxSize().background(Brand.ground).verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = TAB_BAR_ROOM),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PageTop(app.t("frequent.section"), go, app.t("frequent.intro"))
        when (val current = state) {
            is LoadState.Loaded -> {
                val list = current.data
                when {
                    !list.ready -> Text(app.t("frequent.unavailable"), style = inter(14.sp, 400, Brand.ink), modifier = Card)
                    list.items.isEmpty() -> Column(Card, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(app.t("frequent.emptyTitle"), style = inter(17.sp, 700, Brand.ink))
                        Text(app.t("frequent.emptyNote"), style = inter(14.sp, 400, Brand.body))
                    }
                    else -> {
                        val chosen = list.items.filter { it.id !in left }
                        val canAdd = chosen.any { addable(it) > 0 }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                            ChoiceCircle(
                                state = when { chosen.isEmpty() -> Chosen.NONE; chosen.size == list.items.size -> Chosen.ALL; else -> Chosen.SOME },
                                label = app.t("select.all"),
                                word = app.t("cart.chooseAll"),
                            ) { all -> left = if (all) emptySet() else list.items.map { it.id }.toSet() }
                            NavyButton(
                                if (chosen.size == list.items.size) app.t("frequent.addAll") else app.t("frequent.addChosen", "count" to chosen.size),
                                enabled = canAdd && !adding,
                            ) {
                                adding = true
                                scope.launch {
                                    var refused = false
                                    for (item in chosen) {
                                        val count = addable(item)
                                        val variant = item.product?.variants?.firstOrNull { it.id == item.variantId } ?: continue
                                        if (count > 0 && app.cart.add(variant, count).isFailure) refused = true
                                    }
                                    adding = false
                                    if (refused) { app.toast(app.t("cart.updateFailed")); return@launch }
                                    val skipped = chosen.any { FrequentRules.state(it.product, it.variantId) != FrequentRules.State.READY }
                                    status = app.t("frequent.allAdded") + if (skipped) " " + app.t("frequent.someSkipped") else ""
                                }
                            }
                            if (chosen.isNotEmpty()) OutlineButton(app.t("frequent.removeChosen", "count" to chosen.size)) { removingChosen = true }
                        }
                        Column(Card) {
                            list.items.forEachIndexed { index, item ->
                                if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
                                FrequentRow(
                                    item = item,
                                    chosen = item.id !in left,
                                    addableFor = { usual -> addable(item, usual) },
                                    onChoose = { yes -> left = if (yes) left - item.id else left + item.id },
                                    onAdded = { status = app.t("frequent.allAdded") },
                                    onChanged = { scope.launch { load() } },
                                    go = go,
                                )
                            }
                        }
                        status?.let { said ->
                            Text(said, style = inter(14.sp, 500, Brand.success), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                            TextButton({ go.tab(Tab.CART) }) { Text(app.t("product.viewCart"), style = inter(14.sp, 600, Brand.navy)) }
                        }
                        if (removingChosen) AlertDialog(
                            onDismissRequest = { removingChosen = false },
                            title = { Text(app.t("frequent.removeChosenTitle"), style = inter(18.sp, 700, Brand.ink)) },
                            text = { Text(app.t("frequent.removeChosenBody"), style = inter(15.sp, 400, Brand.body)) },
                            confirmButton = {
                                TextButton({
                                    removingChosen = false
                                    scope.launch {
                                        try {
                                            for (item in chosen) app.client.call(FrequentApi.remove, FrequentApi.RowId(item.id))
                                            app.toast(app.t("frequent.removedChosen"))
                                        } catch (failure: Throwable) {
                                            if (failure is kotlinx.coroutines.CancellationException) throw failure
                                            app.toast(app.t(failure.asApiError().sayKey))
                                        }
                                        left = emptySet()
                                        load()
                                    }
                                }) { Text(app.t("frequent.removeChosen", "count" to chosen.size), style = inter(15.sp, 600, Brand.danger)) }
                            },
                            dismissButton = { TextButton({ removingChosen = false }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
                            containerColor = Brand.surface,
                        )
                    }
                }
                if (list.ready && suggestions.isNotEmpty()) FrequentSuggestions(suggestions) { scope.launch { load() } }
            }
            is LoadState.Failed -> LoadFailed(current.error) { scope.launch { load() } }
            else -> Skeleton(Modifier.fillMaxWidth().height(240.dp))
        }
    }
}

/** One item: its choice, photo and name, the usual amount, Add to cart and the bin. */
@Composable
private fun FrequentRow(
    item: FrequentEntry,
    chosen: Boolean,
    addableFor: (Int) -> Int,
    onChoose: (Boolean) -> Unit,
    onAdded: () -> Unit,
    onChanged: () -> Unit,
    go: Go,
) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val ceiling = app.reference.rules.maxLineQuantity
    var usual by remember(item.id, item.quantity) { mutableIntStateOf(item.quantity) }
    var saving by remember { mutableStateOf<Job?>(null) }
    var asking by remember { mutableStateOf(false) }
    val variant = item.product?.variants?.firstOrNull { it.id == item.variantId }
    val state = FrequentRules.state(item.product, item.variantId)
    val title = item.product?.title ?: app.t("frequent.gone")
    // What one press adds follows the amount on screen, not the one last saved.
    val addable = addableFor(usual)
    Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ChoiceCircle(if (chosen) Chosen.ALL else Chosen.NONE, app.t("select.item", "name" to title)) { onChoose(it) }
            RemotePhoto(
                item.product?.images?.firstOrNull()?.url, null,
                Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)).let { m -> item.product?.let { product -> m.clickable { go.product(product.handle) } } ?: m },
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = inter(15.sp, 700, if (item.product == null) Brand.muted else Brand.navy), maxLines = 2, overflow = TextOverflow.Ellipsis)
                variant?.let { v ->
                    val price = app.money(v.price)
                    Text(if (v.title.isBlank() || v.title == "Default") price else "${v.title} · $price", style = inter(13.sp, 400, Brand.muted))
                }
                when {
                    state == FrequentRules.State.SOLD_OUT -> Text(app.t("product.soldOut"), style = inter(13.sp, 600, Brand.danger))
                    state == FrequentRules.State.READY && addable == 0 -> Text(app.t("frequent.noRoom"), style = inter(13.sp, 400, Brand.muted))
                }
            }
            TextButton({ asking = true }, Modifier.semantics { contentDescription = app.t("frequent.remove") }) {
                Text("✕", style = inter(16.sp, 600, Brand.muted))
            }
        }
        if (state != FrequentRules.State.GONE) {
            FlowRowOf {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.semantics(mergeDescendants = false) { contentDescription = app.t("frequent.usualOf", "title" to title) }) {
                    Text(app.t("frequent.usual"), style = inter(13.sp, 600, Brand.ink))
                    Stepper(usual, ceiling, floor = 1) { next ->
                        usual = FrequentRules.quantity(next, ceiling)
                        val value = usual
                        // The account's: written once the presses stop, so five quick presses are one write.
                        saving?.cancel()
                        saving = scope.launch {
                            delay(500)
                            try { app.client.call(FrequentApi.setQuantity, FrequentApi.SetQuantity(item.id, value)) } catch (failure: Throwable) {
                                if (failure is kotlinx.coroutines.CancellationException) throw failure
                                app.toast(app.t(failure.asApiError().sayKey))
                            }
                        }
                    }
                }
                NavyButton(app.t("product.addToCart"), Modifier.semantics { contentDescription = app.t("frequent.addToCartOf", "title" to title) }, enabled = state == FrequentRules.State.READY && addable > 0) {
                    val chosenVariant = variant ?: return@NavyButton
                    scope.launch {
                        if (app.cart.add(chosenVariant, addable).isSuccess) onAdded() else app.toast(app.t("cart.updateFailed"))
                    }
                }
            }
        }
    }
    if (asking) AlertDialog(
        onDismissRequest = { asking = false },
        title = { Text(app.t("frequent.removeTitle", "title" to title), style = inter(18.sp, 700, Brand.ink)) },
        text = { Text(app.t("frequent.removeBody"), style = inter(15.sp, 400, Brand.body)) },
        confirmButton = {
            TextButton({
                asking = false
                scope.launch {
                    try {
                        app.client.call(FrequentApi.remove, FrequentApi.RowId(item.id))
                        app.toast(app.t("frequent.removed"))
                        onChanged()
                    } catch (failure: Throwable) {
                        if (failure is kotlinx.coroutines.CancellationException) throw failure
                        app.toast(app.t(failure.asApiError().sayKey))
                    }
                }
            }) { Text(app.t("frequent.removeConfirm"), style = inter(15.sp, 600, Brand.danger)) }
        },
        dismissButton = { TextButton({ asking = false }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
        containerColor = Brand.surface,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowRowOf(content: @Composable () -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

/** What the shopper has bought before and not put on the list — each one press away from it. */
@Composable
private fun FrequentSuggestions(entries: List<FrequentSuggestion>, onChanged: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var adding by remember { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(app.t("frequent.suggestTitle"), style = inter(18.sp, 700, Brand.navy), modifier = Modifier.padding(top = 8.dp).semantics { heading() })
        Text(app.t("frequent.suggestNote"), style = inter(13.sp, 400, Brand.muted))
        Column(Card) {
            entries.forEachIndexed { index, entry ->
                if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
                val variant = entry.product.variants.firstOrNull { it.id == entry.variantId }
                val line = buildList {
                    variant?.let { v ->
                        if (v.title.isNotBlank() && v.title != "Default") add(v.title)
                        add(app.money(v.price))
                    }
                    add(app.t("frequent.boughtTimes", "count" to entry.timesBought))
                }.joinToString(" · ")
                Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    RemotePhoto(entry.product.images.firstOrNull()?.url, null, Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(entry.product.title, style = inter(14.sp, 700, Brand.navy), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(line, style = inter(12.sp, 400, Brand.muted))
                    }
                    OutlineButton(app.t("frequent.add"), Modifier.semantics { contentDescription = app.t("frequent.addOf", "title" to entry.product.title) }, enabled = adding != entry.id) {
                        val productId = entry.productId.toIntOrNull() ?: return@OutlineButton
                        val variantId = entry.variantId.toIntOrNull() ?: return@OutlineButton
                        adding = entry.id
                        scope.launch {
                            try {
                                app.client.call(FrequentApi.add, FrequentApi.Add(productId, variantId, entry.lastQuantity))
                                app.toast(app.t("frequent.addedToList"))
                                onChanged()
                            } catch (failure: Throwable) {
                                if (failure is kotlinx.coroutines.CancellationException) throw failure
                                app.toast(app.t(failure.asApiError().sayKey))
                            } finally { adding = null }
                        }
                    }
                }
            }
        }
    }
}
