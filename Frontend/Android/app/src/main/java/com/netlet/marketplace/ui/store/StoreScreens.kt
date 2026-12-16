package com.netlet.marketplace.ui.store

import com.netlet.marketplace.ui.components.arrives
import com.netlet.marketplace.ui.components.tilePress
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.model.ProductSort
import com.netlet.marketplace.model.StoreCard
import com.netlet.marketplace.model.StorePage
import com.netlet.marketplace.model.StoreShelf
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.ui.BackChevron
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.shopFootRoom
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.PayWithLine
import com.netlet.marketplace.ui.components.ProductPair
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.components.StarRow
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Every store with something on sale, the busiest first — the web's
 * `/stores`, as rounded squares three to a row (the iPhone's `StoresView`).
 */
@Composable
fun StoresScreen(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var state by remember(app.language) { mutableStateOf<LoadState<List<StoreCard>>>(LoadState.Loading) }
    suspend fun load() {
        state = try {
            LoadState.Loaded(app.client.call(Api.stores, Api.StoreList(app.language.code)))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (state.value == null) LoadState.Failed(failure.asApiError()) else state
        }
    }
    LaunchedEffect(app.language) { load() }
    Column(
        Modifier.fillMaxSize().background(Brand.ground).verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = shopFootRoom()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.statusBarsPadding().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            BackChevron { go.back() }
            Spacer(Modifier.width(12.dp))
            Text(app.t("stores.title"), style = inter(24.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
        }
        when (val current = state) {
            is LoadState.Loaded -> {
                val list = current.data
                Text(
                    if (list.size == 1) app.t("stores.countOne") else app.t("stores.countMany", "count" to list.size),
                    style = inter(15.sp, 400, Brand.body),
                )
                if (list.isEmpty()) {
                    EmptyCard(app.t("stores.empty"), app.t("stores.emptyNote"))
                } else {
                    for (row in list.chunked(3)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            for (store in row) StoreTile(store, Modifier.weight(1f)) { go.store(store.slug) }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            is LoadState.Failed -> LoadFailed(current.error) { scope.launch { load() } }
            else -> repeat(2) { Skeleton(Modifier.fillMaxWidth().height(150.dp)) }
        }
    }
}

/**
 * One store as a shopper would ask about it — who it is, what it says about
 * itself, where it is, how it delivers, how its customers rated it — and its
 * whole live shelf, narrowed by its departments (the web's `/stores/<slug>`,
 * the iPhone's `StoreView`).
 */
@Composable
fun StoreScreen(go: Go, slug: String) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var state by remember(slug, app.language) { mutableStateOf<LoadState<StorePage?>>(LoadState.Loading) }
    var department by remember(slug) { mutableStateOf("") }
    var sort by remember(slug) { mutableStateOf(ProductSort.RELEVANCE) }
    var term by remember(slug) { mutableStateOf("") }
    suspend fun load() {
        state = try {
            LoadState.Loaded(app.client.call(Api.store, Api.StoreSlug(slug, app.language.code)))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (state.value == null) LoadState.Failed(failure.asApiError()) else state
        }
    }
    LaunchedEffect(slug, app.language) { load() }
    LazyVerticalGrid(
        GridCells.Fixed(2),
        Modifier.fillMaxSize().background(Brand.ground),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = shopFootRoom()),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(2) }) {
            Row(Modifier.statusBarsPadding().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                BackChevron { go.back() }
            }
        }
        when (val current = state) {
            is LoadState.Loaded -> {
                val found = current.data
                if (found == null) {
                    item(span = { GridItemSpan(2) }) {
                        EmptyCard(app.t("stores.notFound"), app.t("stores.notFoundNote"), app.t("stores.seeAll")) { go.stores() }
                    }
                } else {
                    item(span = { GridItemSpan(2) }) { Profile(found.store) }
                    val departments = StoreShelf.departments(found.products)
                    val shelf = StoreShelf.narrowed(found.products, department, term, sort, app.reference.search)
                    item(span = { GridItemSpan(2) }) {
                        ShelfHead(
                            found, departments, department, sort, term,
                            onDepartment = { department = it },
                            onSort = { sort = it },
                            onTerm = { term = it },
                        )
                    }
                    when {
                        found.products.isEmpty() -> item(span = { GridItemSpan(2) }) {
                            EmptyCard(app.t("stores.emptyShelf"), app.t("stores.emptyShelfNote"), app.t("stores.seeAll")) { go.stores() }
                        }
                        shelf.isEmpty() -> item(span = { GridItemSpan(2) }) {
                            EmptyCard(app.t("stores.noMatch"), app.t("stores.noMatchNote"), app.t("stores.showEverything")) {
                                department = ""
                                term = ""
                            }
                        }
                        else -> {
                            items(shelf.chunked(2).size, key = { "pair-${shelf[it * 2].id}" }, span = { GridItemSpan(2) }) { index ->
                                ProductPair(shelf.chunked(2)[index], modifier = arrives()) { go.product(it.handle) }
                            }
                            if (found.products.size < found.store.products) item(span = { GridItemSpan(2) }) {
                                Text(
                                    app.t("stores.newestOf", "shown" to found.products.size, "total" to found.store.products),
                                    style = inter(13.sp, 400, Brand.muted),
                                )
                            }
                        }
                    }
                    if (found.reviews.isNotEmpty()) item(span = { GridItemSpan(2) }) { Reviews(found.reviews, found.store.rating) }
                }
            }
            is LoadState.Failed -> item(span = { GridItemSpan(2) }) { LoadFailed(current.error) { scope.launch { load() } } }
            else -> {
                item(span = { GridItemSpan(2) }) { Skeleton(Modifier.fillMaxWidth().height(220.dp)) }
                items(4) { Skeleton(Modifier.fillMaxWidth().height(270.dp)) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Profile(store: StorePage.Profile) {
    val app = LocalApp.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brand.surface)
            .border(1.dp, Brand.cardLine, RoundedCornerShape(18.dp)).padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            StoreMark(store.name, store.logoUrl, large = true)
            Spacer(Modifier.width(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(store.name, style = inter(24.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
                // On a phone the facts stand one under another, with no "·" between them: a row that
                // wraps left "21 products ·" ending its first line (the web's `storeFacts.test.ts`).
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    store.rating?.let { StoreRating(it) }
                    Text(app.t(if (store.products == 1) "home.brandCountOne" else "home.brandCountMany", "count" to store.products), style = inter(14.sp, 400, Brand.muted))
                    governorateName(app, store.governorate)?.let { Text(it, style = inter(14.sp, 400, Brand.muted)) }
                    sinceMonth(store.since, app.language)?.let { Text(app.t("stores.since", "date" to it), style = inter(14.sp, 400, Brand.muted)) }
                }
                StoreBadges(store.badges)
            }
        }
        store.description?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = inter(15.sp, 400, Brand.ink, lineHeight = 22.sp), modifier = Modifier.padding(top = 20.dp))
        }
        Box(Modifier.padding(top = 20.dp).fillMaxWidth().height(1.dp).background(Brand.tint))
        FlowRow(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (fact in facts(app, store)) {
                Text(
                    fact,
                    style = inter(13.sp, 600, Brand.navy),
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Brand.of(0xFFF3F5F9, 0xFF1D273A)).padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
        // How the store lets its shoppers pay, on the owner's word (0093).
        PayWithLine(store.payments, Modifier.padding(top = 12.dp))
    }
}

/** The delivery the store charges, how fast it ships, and cash for a server from before the ways to pay. */
internal fun facts(app: AppModel, store: StorePage.Profile): List<String> = buildList {
    val fee = store.delivery.fee
    val threshold = store.delivery.threshold
    add(
        when {
            fee == null -> app.t("stores.deliveryFree")
            threshold != null -> app.t("stores.deliveryFeeFreeOver", "fee" to app.price(fee), "threshold" to app.price(threshold))
            else -> app.t("stores.deliveryFee", "fee" to app.price(fee))
        },
    )
    store.delivery.speed?.let { add(app.t("speed.$it")) }
    if (store.payments == null && store.delivery.cashOnDelivery) add(app.t("home.payOnDelivery"))
}

/** The store's governorate in the page's language, by its id or its English name. */
internal fun governorateName(app: AppModel, value: String?): String? {
    if (value.isNullOrBlank()) return null
    return app.reference.kuwait.governorates.firstOrNull { it.id.equals(value, ignoreCase = true) || it.label.equals(value, ignoreCase = true) }
        ?.label(app.language)
}

/** The month and year a store joined, on Kuwait's clock. */
internal fun sinceMonth(iso: String, language: Language): String? = runCatching {
    val moment = OffsetDateTime.parse(iso).withOffsetSameInstant(ZoneOffset.ofHours(3))
    DateTimeFormatter.ofPattern("LLLL yyyy").withLocale(Locale.forLanguageTag(if (language.isRightToLeft) "ar-KW-u-nu-latn" else "en-GB")).format(moment)
}.getOrNull()

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShelfHead(
    found: StorePage,
    departments: List<StoreShelf.DepartmentCount>,
    department: String,
    sort: ProductSort,
    term: String,
    onDepartment: (String) -> Unit,
    onSort: (ProductSort) -> Unit,
    onTerm: (String) -> Unit,
) {
    val app = LocalApp.current
    var sorting by remember { mutableStateOf(false) }
    Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(app.t("stores.products"), style = inter(20.sp, 700, Brand.ink), modifier = Modifier.weight(1f).semantics { heading() })
            Box {
                Text(
                    app.t(sort.labelKey),
                    style = inter(13.sp, 700, Brand.navy),
                    maxLines = 1,
                    modifier = Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(12.dp)).background(Brand.surface)
                        .border(1.dp, Brand.line, RoundedCornerShape(12.dp)).clickable { sorting = true }
                        .semantics { contentDescription = app.t("browse.sortBy") + ": " + app.t(sort.labelKey); role = Role.Button }
                        .padding(horizontal = 12.dp, vertical = 11.dp),
                )
                DropdownMenu(expanded = sorting, onDismissRequest = { sorting = false }) {
                    for (option in ProductSort.entries) {
                        DropdownMenuItem(
                            text = { Text(app.t(option.labelKey), style = inter(15.sp, if (option == sort) 700 else 400, Brand.ink)) },
                            onClick = { onSort(option); sorting = false },
                        )
                    }
                }
            }
        }
        if (found.products.size > StoreShelf.SEARCH_FROM) {
            Box(
                Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(12.dp)).background(Brand.surface)
                    .border(1.dp, Brand.line, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (term.isEmpty()) Text(app.t("stores.searchPlaceholder"), style = inter(16.sp, 400, Brand.muted), maxLines = 1)
                BasicTextField(
                    value = term,
                    onValueChange = onTerm,
                    singleLine = true,
                    textStyle = inter(16.sp, 400, Brand.navy),
                    cursorBrush = SolidColor(Brand.navy),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = app.t("stores.searchLabel", "name" to found.store.name) },
                )
            }
        }
        if (departments.size > 1) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.semantics { contentDescription = app.t("stores.departments") },
            ) {
                item { Chip(app.t("stores.allDepartments") + " · " + found.products.size, department.isEmpty()) { onDepartment("") } }
                items(departments, key = { it.name }) { entry ->
                    val label = app.reference.departmentNamed(entry.name)?.let { app.t(it.label) } ?: entry.name
                    Chip("$label · ${entry.count}", department == entry.name) { onDepartment(entry.name) }
                }
            }
        }
    }
}

@Composable
private fun Reviews(reviews: List<StorePage.Review>, rating: StoreCard.Rating?) {
    val app = LocalApp.current
    Column(Modifier.padding(top = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(app.t("stores.reviewsTitle"), style = inter(20.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
            rating?.let {
                Spacer(Modifier.width(12.dp))
                StoreRating(it)
            }
        }
        for (review in reviews) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brand.surface)
                    .border(1.dp, Brand.cardLine, RoundedCornerShape(18.dp)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(Modifier.clearAndSetSemantics { contentDescription = app.t("product.ratingAria", "value" to review.rating, "max" to 5) }) {
                    StarRow(review.rating.toDouble(), 0, figures = false)
                }
                review.title?.takeIf { it.isNotBlank() }?.let { Text(it, style = inter(15.sp, 700, Brand.navy)) }
                review.body?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = inter(14.sp, 400, Brand.ink, lineHeight = 20.sp), maxLines = 4, overflow = TextOverflow.Ellipsis)
                }
                Text("${review.author} · ${review.productTitle}", style = inter(12.5.sp, 400, Brand.muted), modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
private fun EmptyCard(title: String, note: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brand.surface)
            .border(1.dp, Brand.cardLine, RoundedCornerShape(18.dp)).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, style = inter(17.sp, 700, Brand.ink), textAlign = TextAlign.Center)
        Text(note, style = inter(14.sp, 400, Brand.body), textAlign = TextAlign.Center)
        action?.let { NavyButton(it, onClick = onAction) }
    }
}

/**
 * A store on the stores' page: a rounded square with its logo — or its
 * initial on the pale field — and under it its name, how many products it has
 * on sale and its measured rating. A store NetLet verified carries the seal on
 * its square; what else it earned is on its own page.
 */
@Composable
fun StoreTile(store: StoreCard, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val app = LocalApp.current
    val logo = store.logoUrl?.takeIf { it.isNotEmpty() }
    val verified = "verified" in store.badges
    val count = store.matching?.let { productCount(app, it) }
        ?: app.t(if (store.products == 1) "home.brandCountOne" else "home.brandCountMany", "count" to store.products)
    val spoken = buildList {
        add(store.name)
        add(count)
        store.rating?.let { add(app.t("product.ratingAriaCount", "value" to it.average, "max" to 5, "count" to it.count)) }
        if (verified) add(app.t("badge.verified"))
    }.joinToString(", ")
    Column(
        modifier.tilePress(RoundedCornerShape(20.dp), onClick = onOpen)
            .clearAndSetSemantics { contentDescription = spoken; role = Role.Button },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(20.dp))
                .background(if (logo == null) Brand.tileField else Color.White)
                .border(1.5.dp, Brand.cardLine, RoundedCornerShape(20.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (logo != null) {
                RemotePhoto(logo, null, Modifier.fillMaxSize().padding(12.dp))
            } else {
                Text(initial(store.name), style = inter(34.sp, 800, Brand.navy))
            }
            if (verified) {
                Box(Modifier.align(Alignment.TopEnd).padding(7.dp).size(22.dp).clip(CircleShape).background(Brand.surface), contentAlignment = Alignment.Center) {
                    Text("✓", style = inter(13.sp, 800, Brand.success))
                }
            }
        }
        Text(store.name, style = inter(13.sp, 700, Brand.navy), textAlign = TextAlign.Center, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(count, style = inter(12.sp, 400, Brand.muted), maxLines = 1)
            store.rating?.let { StoreRating(it) }
        }
    }
}

/** "Shop by store": the stores that sell what the page holds, a sideways row of circles, the one selling the most first. */
@Composable
fun StoresSellingRow(stores: List<StoreCard>, go: Go, modifier: Modifier = Modifier) {
    if (stores.isEmpty()) return
    val app = LocalApp.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(app.t("browse.shopByStore"), style = inter(19.sp, 800, Brand.navy), modifier = Modifier.semantics { heading() })
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(stores, key = { it.slug }) { store ->
                val count = productCount(app, store.matching ?: store.products)
                Column(
                    Modifier.width(84.dp).clip(RoundedCornerShape(16.dp)).clickable { go.store(store.slug) }
                        .clearAndSetSemantics { contentDescription = "${store.name}, $count"; role = Role.Button },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.size(84.dp).clip(CircleShape).background(Brand.wash), contentAlignment = Alignment.Center) {
                        val logo = store.logoUrl?.takeIf { it.isNotEmpty() }
                        if (logo != null) RemotePhoto(logo, null, Modifier.fillMaxSize().padding(14.dp))
                        else Text(initial(store.name), style = inter(30.sp, 700, Brand.navy))
                    }
                    Text(store.name, style = inter(13.sp, 600, Brand.ink), textAlign = TextAlign.Center, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** A store's logo, or its initial on the portal's pale navy. */
@Composable
fun StoreMark(name: String, logoUrl: String?, large: Boolean = false) {
    val side = if (large) 64.dp else 48.dp
    val shape = RoundedCornerShape(if (large) 16.dp else 12.dp)
    Box(
        Modifier.size(side).clip(shape).background(if (logoUrl.isNullOrEmpty()) Brand.of(0xFFE7EDF5, 0xFF1A293D) else Brand.photoFrame)
            .border(1.dp, Brand.of(0xFFE1E7EF, 0xFF344256), shape).clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        if (!logoUrl.isNullOrEmpty()) RemotePhoto(logoUrl, null, Modifier.fillMaxSize().padding(4.dp))
        else Text(initial(name), style = inter(if (large) 24.sp else 18.sp, 700, Brand.navy))
    }
}

/** A store's rating: a star, the figure and how many reviews it is over. */
@Composable
fun StoreRating(rating: StoreCard.Rating) {
    val app = LocalApp.current
    val figure = if (rating.average % 1.0 == 0.0) rating.average.toInt().toString() else String.format(Locale.ROOT, "%.1f", rating.average)
    Row(
        Modifier.clearAndSetSemantics { contentDescription = app.t("product.ratingAriaCount", "value" to rating.average, "max" to 5, "count" to rating.count) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text("★", style = inter(12.sp, 400, Brand.star))
        Text(figure, style = inter(12.5.sp, 600, Brand.ink))
        Text("(${rating.count})", style = inter(12.5.sp, 400, Brand.muted))
    }
}

/** The badges a store has earned, as small green chips. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StoreBadges(badges: List<String>) {
    val app = LocalApp.current
    val known = badges.mapNotNull { BADGE_LABELS[it] }
    if (known.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (key in known) {
            Text(
                app.t(key),
                style = inter(12.sp, 700, Brand.success),
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Brand.successFill).padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}

private val BADGE_LABELS = mapOf("verified" to "badge.verified", "highRating" to "badge.highRating", "fastShipping" to "badge.fastShipping")

private fun initial(name: String) = name.trim().firstOrNull()?.uppercase() ?: "·"

private fun productCount(app: AppModel, count: Int) = when (count) {
    0 -> app.t("browse.countNone")
    1 -> app.t("browse.countOne")
    else -> app.t("browse.countMany", "count" to count)
}
