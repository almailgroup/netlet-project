package com.netlet.marketplace.ui.account

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.GiftList
import com.netlet.marketplace.model.GiftLookup
import com.netlet.marketplace.model.GiverName
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.model.ProductVariant
import com.netlet.marketplace.net.GiftApi
import com.netlet.marketplace.net.MoreAccountApi
import com.netlet.marketplace.ui.BackChevron
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.TAB_BAR_ROOM
import com.netlet.marketplace.ui.Tab
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/*
 * Buying somebody a present off their wishlist — the web's `/gifts` and
 * `/gifts/<token>`, the iPhone's `GiftLookupView` and `GiftListView`. A list is
 * found by its owner's number, the name they show on it, or its link; the
 * giver claims a present (one press with bagging, since they are one
 * intention), may let it go while signed in, and says who it is from.
 */

/** Finding somebody's list by their number or name (`/gifts`). */
@Composable
fun GiftLookupScreen(go: Go) {
    val app = LocalApp.current
    GiftPage(go, app.t("gift.heading"), app.t("gift.intro")) {
        if (!app.isOn("wishlists")) Text(app.t("gift.switchedOff"), style = inter(14.sp, 400, Brand.muted))
        else GiftFinder(go)
    }
}

/** One published list, opened by its link (`/gifts/<token>`). No finder's intro: the link has already found it. */
@Composable
fun GiftListScreen(go: Go, token: String) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var state by remember(token) { mutableStateOf<LoadState<GiftList?>>(LoadState.Loading) }
    suspend fun load() {
        state = try { LoadState.Loaded(app.client.call(GiftApi.byToken, GiftApi.Token(token))) } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(token, app.session.user?.id) { load() }
    GiftPage(go, app.t("gift.heading"), null) {
        if (!app.isOn("wishlists")) {
            Text(app.t("gift.switchedOff"), style = inter(14.sp, 400, Brand.muted))
        } else {
            when (val current = state) {
                is LoadState.Loaded -> current.data?.let { list -> GiftListCard(go, list) { load() } } ?: GiftNotFound(byLink = true)
                is LoadState.Failed -> LoadFailed(current.error, title = app.t("gift.loadFailed")) { scope.launch { load() } }
                else -> Skeleton(Modifier.fillMaxWidth().height(280.dp))
            }
        }
        Text(
            app.t("gift.backToLookup"),
            style = inter(14.sp, 700, Brand.navy),
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { go.gifts() }.padding(vertical = 12.dp),
        )
    }
}

@Composable
private fun GiftPage(go: Go, title: String, intro: String?, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Brand.ground).verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = TAB_BAR_ROOM),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.statusBarsPadding().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            BackChevron { go.back() }
            Spacer(Modifier.width(12.dp))
            Text(title, style = inter(22.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
        }
        if (intro != null) Text(intro, style = inter(14.sp, 400, Brand.body))
        content()
    }
}

/**
 * The lookup's box and what it found — on `/gifts` and on the Wishlists tab of
 * Saved items and wishlists, where somebody looking for a relative's list looks
 * for their own. "Nobody has that number" and "they publish nothing" are one
 * answer, so the lookup cannot be used to ask who shops here.
 */
@Composable
fun GiftFinder(go: Go, inset: Boolean = false) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var typed by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<List<GiftList>?>(null) }
    var refusal by remember { mutableStateOf<String?>(null) }
    suspend fun find() {
        val query = GiftLookup.read(typed)
        if (query == null) {
            invalid = true
            return
        }
        invalid = false
        searching = true
        refusal = null
        try {
            found = when (query) {
                is GiftLookup.Phone -> app.client.call(GiftApi.byPhone, GiftApi.Phone(query.phone))
                is GiftLookup.Name -> app.client.call(GiftApi.byName, GiftApi.Name(query.name))
            }
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            // The throttle is said as itself; anything else is the list that could not be loaded.
            val key = failure.asApiError().sayKey
            refusal = if (key.startsWith("error.")) "gift.loadFailed" else key
        } finally {
            searching = false
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(if (inset) Modifier else Card, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            LabeledField(
                app.t("gift.lookupLabel"),
                typed,
                { typed = it; if (invalid) invalid = false },
                placeholder = app.t("gift.lookupPlaceholder"),
                problem = if (invalid) app.t("gift.lookupInvalid") else null,
                onSearch = { scope.launch { find() } },
            )
            NavyButton(if (searching) "…" else app.t("gift.lookupSubmit"), Modifier.fillMaxWidth(), enabled = !searching) { scope.launch { find() } }
        }
        val shown = found
        when {
            refusal != null -> Text(app.t(refusal!!), style = inter(14.sp, 500, Brand.danger))
            shown == null -> Unit
            shown.isEmpty() -> GiftNotFound(byLink = false)
            else -> for (list in shown) GiftListCard(go, list) { find() }
        }
    }
}

/** Nothing to show. From a link the words are about the link, which the person holding it used. */
@Composable
private fun GiftNotFound(byLink: Boolean) {
    val app = LocalApp.current
    Column(Card, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LockGlyph(Modifier.size(28.dp))
        Text(app.t(if (byLink) "gift.linkGone" else "gift.none"), style = inter(15.sp, 700, Brand.ink).copy(textAlign = TextAlign.Center))
        Text(app.t(if (byLink) "gift.linkGoneNote" else "gift.noneNote"), style = inter(13.sp, 400, Brand.muted).copy(textAlign = TextAlign.Center))
    }
}

/** A padlock, the gift page's mark for "it stays a surprise" and "nothing here". */
@Composable
private fun LockGlyph(modifier: Modifier) {
    Canvas(modifier.clearAndSetSemantics { }) {
        val stroke = size.width * 0.1f
        val bodyTop = size.height * 0.44f
        drawArc(
            Brand.muted, 180f, 180f, false,
            topLeft = Offset(size.width * 0.28f, size.height * 0.1f),
            size = Size(size.width * 0.44f, size.height * 0.56f),
            style = Stroke(stroke),
        )
        drawRoundRect(
            Brand.muted,
            topLeft = Offset(size.width * 0.18f, bodyTop),
            size = Size(size.width * 0.64f, size.height * 0.48f),
            cornerRadius = CornerRadius(size.width * 0.08f),
        )
    }
}

/** What a claim pressed on the gift page says it is from: the name to show, null to stay anonymous — or refused, said under the box. */
private sealed class GiverChoice {
    data class From(val name: String?) : GiverChoice()
    data object Refused : GiverChoice()
}

/**
 * A list as a giver sees it: whose it is, each present and whether it is still
 * free, and — once migration 0092 is in — who the gift is from, one choice for
 * the page: the account's first name to start, or anonymous.
 */
@Composable
private fun GiftListCard(go: Go, list: GiftList, changed: suspend () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val products = remember(list.token) { mutableStateMapOf<String, Product>() }
    var settled by remember(list.token) { mutableStateOf(false) }
    var productsFailed by remember(list.token) { mutableStateOf(false) }
    var showName by remember { mutableStateOf(true) }
    var typed by remember { mutableStateOf<String?>(null) }
    var nameProblem by remember { mutableStateOf<String?>(null) }
    val nameFocus = remember { FocusRequester() }
    val signedIn = app.session.user != null
    val namesOpen = list.namesOpen == true
    val max = app.reference.rules.account.giverNameMax
    val shownName = typed ?: GiverName.suggested(app.session.user?.name, max)
    val ids = list.items.map { it.productId }

    suspend fun readProducts() {
        if (ids.isEmpty()) { settled = true; return }
        try {
            for (product in app.client.call(MoreAccountApi.productsByIds, MoreAccountApi.Ids(ids, app.language.code))) products[product.id] = product
            settled = true
            productsFailed = false
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            // A present whose product could not be read is not one the shop no longer shows.
            productsFailed = true
        }
    }
    LaunchedEffect(ids, app.language) { readProducts() }

    fun giverFor(): GiverChoice {
        if (!namesOpen || !signedIn || !showName) return GiverChoice.From(null)
        val problem = GiverName.problem(shownName, max)
        if (problem != null) {
            nameProblem = problem
            runCatching { nameFocus.requestFocus() }
            return GiverChoice.Refused
        }
        nameProblem = null
        return GiverChoice.From(GiverName.clean(shownName))
    }

    Column(Card, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(list.ownerName?.let { app.t("gift.listOf", "name" to it) } ?: app.t("gift.listPlain"), style = inter(13.sp, 600, Brand.accentInk))
        Text(list.title, style = inter(20.sp, 800, Brand.navy), modifier = Modifier.semantics { heading() })
        Row(verticalAlignment = Alignment.Top) {
            LockGlyph(Modifier.padding(top = 2.dp).size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text(app.t(if (namesOpen) "gift.secretUntilArrival" else "gift.secret"), style = inter(12.sp, 400, Brand.muted))
        }
        if (!signedIn && list.anyAvailable) Text(app.t("gift.signInToRelease"), style = inter(12.sp, 400, Brand.muted))
        if (namesOpen && list.anyAvailable) {
            GiverChoiceCard(
                ownerName = list.ownerName,
                signedIn = signedIn,
                showName = showName,
                onShowName = { showName = it; nameProblem = null },
                name = shownName,
                onName = { value -> typed = value; if (nameProblem != null) nameProblem = GiverName.problem(value, max) },
                problem = nameProblem?.let { app.t("wishlist.$it") },
                focus = nameFocus,
                onSignIn = { go.tab(Tab.PROFILE) },
            )
        }
        if (list.items.isEmpty()) {
            Text(app.t("gift.emptyList"), style = inter(14.sp, 400, Brand.muted))
        } else {
            if (productsFailed) {
                Column {
                    Text(app.t("account.sectionFailed"), style = inter(13.sp, 400, Brand.body))
                    Text(
                        app.t("home.refreshCatalog"),
                        style = inter(13.sp, 700, Brand.navy),
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { scope.launch { readProducts() } }.padding(vertical = 12.dp),
                    )
                }
            }
            list.items.forEachIndexed { index, item ->
                if (index > 0) HorizontalDivider(color = Brand.cardLine)
                GiftRow(go, list.token, item, products[item.productId], settled, namesOpen, ::giverFor, changed)
            }
        }
    }
}

/** "Who is it from?" — Show my name, with the name to show, or Stay anonymous; a signed-out giver is told they stay anonymous. */
@Composable
private fun GiverChoiceCard(
    ownerName: String?,
    signedIn: Boolean,
    showName: Boolean,
    onShowName: (Boolean) -> Unit,
    name: String,
    onName: (String) -> Unit,
    problem: String?,
    focus: FocusRequester,
    onSignIn: () -> Unit,
) {
    val app = LocalApp.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.tint.copy(alpha = 0.5f)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(app.t("gift.fromTitle"), style = inter(15.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        Text(ownerName?.let { app.t("gift.fromIntroNamed", "name" to it) } ?: app.t("gift.fromIntro"), style = inter(12.sp, 400, Brand.muted))
        if (signedIn) {
            ChoiceTile(showName, app.t("gift.fromName"), app.t("gift.fromNameNote")) { onShowName(true) }
            ChoiceTile(!showName, app.t("gift.fromAnonymous"), app.t("gift.fromAnonymousNote")) { onShowName(false) }
            if (showName) LabeledField(app.t("gift.fromNameLabel"), name, onName, problem = problem, focus = focus)
        } else {
            Text(app.t("gift.fromSignedOut"), style = inter(12.sp, 400, Brand.body))
            Text(
                app.t("gift.fromSignIn"),
                style = inter(13.sp, 700, Brand.navy),
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onSignIn).padding(vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun ChoiceTile(chosen: Boolean, title: String, note: String, onChoose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Brand.surface)
            .border(if (chosen) 2.dp else 1.dp, if (chosen) Brand.navy else Brand.cardLine, RoundedCornerShape(14.dp))
            .selectable(chosen, role = Role.RadioButton, onClick = onChoose).padding(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier.padding(top = 2.dp).size(18.dp).border(2.dp, if (chosen) Brand.navy else Brand.muted, CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (chosen) Box(Modifier.size(9.dp).background(Brand.navy, CircleShape)) }
        Spacer(Modifier.width(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = inter(14.sp, 700, Brand.navy))
            Text(note, style = inter(12.sp, 400, Brand.muted))
        }
    }
}

/** A variant by its options ("M · Navy"), or its name when it has none. */
internal fun giftVariantLabel(variant: ProductVariant): String =
    variant.selectedOptions.map { it.value }.filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { variant.title }

@Composable
private fun GiftRow(
    go: Go,
    token: String,
    item: GiftList.Item,
    product: Product?,
    settled: Boolean,
    namesOpen: Boolean,
    giverFor: () -> GiverChoice,
    changed: suspend () -> Unit,
) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var chosen by remember(item.productId) { mutableStateOf<String?>(null) }
    var askChoice by remember(item.productId) { mutableStateOf(false) }
    var took by remember(item.productId) { mutableStateOf(false) }
    var working by remember(item.productId) { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val buyable = product?.variants?.filter { it.availableForSale }.orEmpty()
    val choosing = (product?.variants?.size ?: 0) > 1 && buyable.isNotEmpty()
    val variant = if (choosing) buyable.firstOrNull { it.id == chosen } else buyable.firstOrNull()
    val yours = item.state != "bought" &&
        (item.claimedByYou || took || (item.state == "claimed" && app.heldGifts.holds(token, item.productId)))

    suspend fun claim() {
        val picked = variant
        if (picked == null) { askChoice = true; return }
        val choice = giverFor()
        if (choice !is GiverChoice.From) return
        // Once: a second press can arrive before the first has set this.
        if (working) return
        working = true
        try {
            app.client.call(GiftApi.claim, GiftApi.Claim(token, item.productId, choice.name))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            val key = failure.asApiError().sayKey
            app.toast(app.t(if (key.startsWith("error.")) "gift.loadFailed" else key))
            working = false
            changed()
            return
        }
        app.toast(app.t("gift.claimed_toast"))
        if (app.session.user == null) app.heldGifts.remember(token, item.productId)
        took = true
        app.cart.add(picked.id, item.quantity)
        working = false
        changed()
    }

    suspend fun release() {
        if (working) return
        working = true
        try {
            app.client.call(GiftApi.release, GiftApi.Release(token, item.productId))
            app.toast(app.t("gift.released"))
            took = false
            changed()
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            val key = failure.asApiError().sayKey
            app.toast(app.t(if (key.startsWith("error.")) "gift.loadFailed" else key))
        } finally {
            working = false
        }
    }

    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
        RemotePhoto(
            product?.images?.firstOrNull()?.url, product?.title,
            Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(Brand.tint),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            when {
                product != null -> Text(
                    product.title,
                    style = inter(15.sp, 700, Brand.navy),
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { go.product(product.handle) },
                )
                settled -> Text(app.t("product.unavailable"), style = inter(14.sp, 600, Brand.muted))
                else -> Skeleton(Modifier.fillMaxWidth(0.6f).height(16.dp))
            }
            item.note?.takeIf { it.isNotBlank() }?.let { Text(it, style = inter(13.sp, 400, Brand.body)) }
            (variant?.price ?: product?.priceRange?.min)?.let { Text(app.price(it), style = inter(14.sp, 600, Brand.ink)) }
            when {
                item.state == "bought" -> GiftTag(app.t("gift.bought"), success = true)
                yours -> {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        GiftTag(app.t("gift.yours"), success = true)
                        Text(
                            app.t("cart.title"),
                            style = inter(13.sp, 700, Brand.navy),
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { go.tab(Tab.CART) }.padding(vertical = 4.dp),
                        )
                        if (item.claimedByYou) Text(
                            app.t("gift.release"),
                            style = inter(13.sp, 700, Brand.danger),
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(enabled = !working) { scope.launch { release() } }.padding(vertical = 4.dp),
                        )
                    }
                    // Who the giver said it is from, a fact about them alone.
                    if (namesOpen) {
                        val name = if (item.claimedByYou) item.yourName else null
                        Text(
                            name?.let { app.t("gift.yourFromName", "name" to it) } ?: app.t("gift.yourFromAnonymous"),
                            style = inter(12.sp, 400, Brand.muted),
                        )
                    }
                }
                item.state == "claimed" -> GiftTag(app.t("gift.claimed"), success = false)
                product != null && buyable.isEmpty() -> GiftTag(app.t("gift.soldOut"), success = false)
                product != null -> {
                    if (choosing) {
                        Box {
                            val label = product.variants.firstOrNull { it.id == chosen }?.let(::giftVariantLabel)
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).background(Brand.surface)
                                    .border(1.dp, if (askChoice && variant == null) Brand.danger else Brand.cardLine, RoundedCornerShape(12.dp))
                                    .clickable { menu = true }
                                    .semantics { contentDescription = app.t("product.chooseOption") + ": " + product.title + (label?.let { ", $it" } ?: "") }
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(label ?: app.t("product.chooseOption"), style = inter(14.sp, 500, if (label == null) Brand.muted else Brand.ink), modifier = Modifier.weight(1f))
                                Text("▾", style = inter(12.sp, 600, Brand.muted))
                            }
                            DropdownMenu(menu, onDismissRequest = { menu = false }, containerColor = Brand.surface) {
                                for (option in product.variants) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (option.availableForSale) giftVariantLabel(option) else giftVariantLabel(option) + " — " + app.t("gift.soldOut"),
                                                style = inter(15.sp, if (option.id == chosen) 700 else 400, if (option.availableForSale) Brand.ink else Brand.muted),
                                            )
                                        },
                                        enabled = option.availableForSale,
                                        onClick = { chosen = option.id; askChoice = false; menu = false },
                                    )
                                }
                            }
                        }
                    }
                    NavyButton(app.t("gift.claim"), enabled = !working) { scope.launch { claim() } }
                    if (askChoice && variant == null) Text(app.t("gift.chooseFirst"), style = inter(13.sp, 500, Brand.danger))
                }
            }
        }
    }
}

@Composable
private fun GiftTag(text: String, success: Boolean) {
    Text(
        "✓ $text",
        style = inter(12.sp, 700, if (success) Brand.success else Brand.muted),
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (success) Brand.successFill else Brand.tint).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}
