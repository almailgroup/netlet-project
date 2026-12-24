package com.netlet.marketplace.ui.account

import com.netlet.marketplace.ui.Answer
import com.netlet.marketplace.ui.components.arrives
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.OrderFacets
import com.netlet.marketplace.model.OrderFilterRules
import com.netlet.marketplace.model.OrderFilters
import com.netlet.marketplace.model.OrderSummary
import com.netlet.marketplace.model.ShopperReturn
import com.netlet.marketplace.model.withFirstPage
import com.netlet.marketplace.net.AccountApi
import com.netlet.marketplace.net.AfterSalesApi
import com.netlet.marketplace.ui.BackChevron
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.SearchGlyph
import com.netlet.marketplace.ui.TAB_BAR_ROOM
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.product.kuwaitToday
import com.netlet.marketplace.ui.rememberOwn
import com.netlet.marketplace.ui.rememberOwnState
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

private const val PAGE_SIZE = 20

/**
 * My orders, the iPhone's `OrdersView`: the way back and "Your orders", then
 * the search bar with the filter button beside it — no tabs and no sort, on
 * the owner's word — and each filter that is on as a chip with a cross, then
 * Clear all. The search finds an order by its number, anything in it or its
 * store, sent once typing pauses; the filter page (`OrderFilterPage`) is the
 * status or the returns, and the dates. The server filters over every order
 * (`orders.list`), a page at a time, and a part that could not be read is said
 * at the list's foot with Try again, never taken for its end.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OrdersScreen(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val rules = app.reference.rules.orders
    var filters by rememberOwnState("OrdersScreen.filters") { OrderFilters() }
    /** The status or list chosen: a view of the orders, or "returns". */
    var tab by rememberOwnState("OrdersScreen.tab") { "all" }
    var typed by rememberOwnState("OrdersScreen.typed") { "" }
    var orders by rememberOwnState<LoadState<List<OrderSummary>>>("OrdersScreen.orders", app.language) { LoadState.Loading }
    /** What the orders drawn answer: a refresh that fails keeps them, and a filter that could not be asked says so. */
    var ordersFor by rememberOwnState<OrderFilters?>("OrdersScreen.ordersFor", app.language) { null }
    var total by rememberOwnState("OrdersScreen.total") { 0 }
    var page by rememberOwnState("OrdersScreen.page") { 1 }
    var atCeiling by rememberOwnState("OrdersScreen.atCeiling") { false }
    var facets by rememberOwnState<OrderFacets?>("OrdersScreen.facets") { null }
    var moreFailed by rememberOwnState("OrdersScreen.moreFailed") { false }
    var loadingMore by remember { mutableStateOf(false) }
    val returnsAnswer = rememberOwn("OrdersScreen.returns", app.language) { Answer<List<ShopperReturn>>() }
    var returns by returnsAnswer
    var filtering by remember { mutableStateOf(false) }
    // Which answer is the latest: a filter changed mid-flight leaves the old answer unread.
    var asked by rememberOwnState("OrdersScreen.asked") { 0 }
    val onReturns = OrderFilterRules.isList(tab)

    suspend fun load() {
        val mine = ++asked
        try {
            val first = app.client.call(AccountApi.orders, OrderFilterRules.input(filters, 1, PAGE_SIZE))
            if (mine != asked) return
            // Back on the page, or after an act: the older pages already read stay under the first.
            val held = orders.value.orEmpty().takeIf { ordersFor == filters }.orEmpty()
            val rows = withFirstPage(held, first.rows) { it.id }
            if (rows.size == first.rows.size) page = 1
            moreFailed = false
            total = first.total
            atCeiling = first.atCeiling == true
            first.facets?.let { facets = it }
            orders = LoadState.Loaded(rows)
            ordersFor = filters
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (mine == asked && (orders !is LoadState.Loaded || ordersFor != filters)) orders = LoadState.Failed(failure.asApiError())
        }
    }

    suspend fun loadMore() {
        val shown = (orders as? LoadState.Loaded)?.data ?: return
        if (loadingMore || moreFailed || shown.size >= total) return
        loadingMore = true
        val mine = asked
        try {
            val next = app.client.call(AccountApi.orders, OrderFilterRules.input(filters, page + 1, PAGE_SIZE))
            if (mine != asked) return
            page += 1
            val known = shown.map { it.id }.toSet()
            val fresh = next.rows.filter { it.id !in known }
            orders = LoadState.Loaded(shown + fresh)
            // A page that adds nothing is the end, whatever the count said.
            total = if (fresh.isEmpty()) shown.size else next.total
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (mine == asked) moreFailed = true
        } finally {
            loadingMore = false
        }
    }

    suspend fun loadReturns() {
        returnsAnswer.ask { app.client.call(AfterSalesApi.myReturns) }
    }

    LaunchedEffect(filters, app.language) { load() }
    LaunchedEffect(onReturns, app.language) { if (onReturns) loadReturns() }
    // The search is sent once typing pauses. A search is of the orders: from the returns it goes back to them.
    LaunchedEffect(typed) {
        val value = typed.trim().take(rules.searchMax)
        if (value == filters.q) return@LaunchedEffect
        delay(350)
        if (OrderFilterRules.isList(tab) && value.isNotEmpty()) tab = "all"
        filters = filters.copy(q = value)
    }

    val narrowed = filters.view != "all" || filters.q.isNotEmpty() || OrderFilterRules.narrowingCount(filters, tab) > 0
    fun clearFilters() {
        tab = "all"
        typed = ""
        filters = OrderFilters()
    }

    LazyColumn(
        Modifier.fillMaxSize().background(Brand.ground),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = TAB_BAR_ROOM),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(Modifier.statusBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    BackChevron { go.back() }
                    Spacer(Modifier.width(12.dp))
                    Text(app.t("orders.pageTitle"), style = inter(22.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OrderSearchBox(typed, { typed = it }, Modifier.weight(1f))
                    OrderFilterButton(OrderFilterRules.narrowingCount(filters, tab)) { filtering = true }
                }
                OrderFilterTokens(
                    tab = tab,
                    filters = filters,
                    onClearTab = { tab = "all"; filters = filters.copy(view = "all") },
                    onClearWhen = { filters = filters.copy(period = "all", from = null, to = null) },
                    onClearAll = { tab = "all"; filters = filters.copy(view = "all", period = "all", from = null, to = null) },
                )
            }
        }
        if (onReturns) {
            when (val current = returns) {
                is LoadState.Loaded -> {
                    if (current.data.isEmpty()) item {
                        Column(Card, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(app.t("returns.mineEmpty"), style = inter(17.sp, 700, Brand.ink))
                            Text(app.t("returns.mineEmptyNote"), style = inter(14.sp, 400, Brand.body))
                        }
                    }
                    items(current.data, key = { "return-${it.id}" }) { request -> Box(arrives()) { ReturnRequestRow(request, go) } }
                }
                is LoadState.Failed -> item { LoadFailed(current.error) { scope.launch { loadReturns() } } }
                else -> items(2) { Skeleton(Modifier.fillMaxWidth().height(110.dp)) }
            }
        } else when (val current = orders) {
            is LoadState.Loaded -> {
                if (current.data.isEmpty()) item {
                    Column(Card, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (narrowed) {
                            Text(app.t("orders.noMatchTitle"), style = inter(18.sp, 700, Brand.ink))
                            Text(app.t("orders.noMatchBody"), style = inter(14.sp, 400, Brand.body))
                            OutlineButton(app.t("orders.clearFilters")) { clearFilters() }
                        } else {
                            Text(app.t("orders.emptyTitle"), style = inter(18.sp, 700, Brand.ink))
                            Text(app.t("orders.emptyBody"), style = inter(14.sp, 400, Brand.body))
                            OutlineButton(app.t("cart.keepBrowsing")) { go.tab(com.netlet.marketplace.ui.Tab.HOME) }
                        }
                    }
                }
                items(current.data, key = { it.id }) { order -> Box(arrives()) { OrderListRow(order, go) } }
                if (current.data.size < total) item {
                    if (moreFailed) {
                        Column(Modifier.fillMaxWidth().heightIn(min = 60.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(app.t("account.sectionFailed"), style = inter(13.sp, 400, Brand.muted))
                            OutlineButton(app.t("home.refreshCatalog")) { moreFailed = false; scope.launch { loadMore() } }
                        }
                    } else {
                        LaunchedEffect(current.data.size) { loadMore() }
                        Skeleton(Modifier.fillMaxWidth().height(60.dp))
                    }
                }
                if (atCeiling) item { Text(app.t("orders.atCeiling"), style = inter(13.sp, 400, Brand.muted)) }
            }
            is LoadState.Failed -> item { LoadFailed(current.error) { scope.launch { load() } } }
            else -> items(3) { Skeleton(Modifier.fillMaxWidth().height(150.dp)) }
        }
    }

    if (filtering) {
        OrderFilterPage(
            tab = tab,
            filters = filters,
            facets = facets,
            onClose = { filtering = false },
            onApply = { nextTab, period, from, to ->
                filtering = false
                tab = nextTab
                filters = filters.copy(
                    view = if (OrderFilterRules.isList(nextTab)) "all" else nextTab,
                    period = if (from != null || to != null) "all" else period,
                    from = from,
                    to = to,
                )
            },
        )
    }
}

/** One order: its pictures, where it is, its number, its date, what it comes to and how it is paid, then Track order. */
@Composable
private fun OrderListRow(order: OrderSummary, go: Go) {
    val app = LocalApp.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brand.surface).border(1.dp, Brand.cardLine, RoundedCornerShape(18.dp))) {
        Column(Modifier.fillMaxWidth().clickable { go.order(order.reference) }.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val shown = order.summary.photos.take(4)
                for (photo in shown) RemotePhoto(photo, null, Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).border(1.dp, Brand.cardLine, RoundedCornerShape(10.dp)))
                // The rest counted in a tile, the iPhone's `OrderPhotoStrip`.
                val more = (order.summary.lineCount - maxOf(shown.size, 1)).coerceAtLeast(0)
                if (more > 0) {
                    Box(Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).background(Brand.tint), contentAlignment = Alignment.Center) {
                        Text("⁦+$more⁩", style = inter(14.sp, 700, Brand.navy))
                    }
                }
            }
            Text(progressWords(app, order.summary.progress), style = inter(15.sp, 700, Brand.navy))
            Text("⁦${order.reference}⁩", style = inter(15.sp, 600, Brand.ink))
            Text(app.t("orders.orderedOn", "date" to shopDate(order.placedAt, app.language)), style = inter(13.sp, 400, Brand.muted))
            Row {
                Text(app.money(order.grandTotal), style = inter(15.sp, 700, Brand.ink), modifier = Modifier.weight(1f))
                if (order.paymentMethod == "cod") Text(app.t("orders.payOnDelivery"), style = inter(13.sp, 500, Brand.body))
            }
        }
        // Track order, the one press on the list besides the order itself: an order
        // cancelled whole has nothing to follow.
        if (order.summary.progress.kind != "cancelled") {
            Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { go.order(order.reference) }
                    .semantics(mergeDescendants = true) { role = Role.Button; contentDescription = app.t("orders.track") + ": " + order.reference },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TruckGlyph()
                Spacer(Modifier.width(8.dp))
                Text(app.t("orders.track"), style = inter(14.sp, 700, Brand.navy))
            }
        }
    }
}

/** The search: a magnifier, the words, and a cross once there are some. */
@Composable
private fun OrderSearchBox(value: String, onChange: (String) -> Unit, modifier: Modifier) {
    val app = LocalApp.current
    val focus = LocalFocusManager.current
    Row(
        modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(Brand.surface).border(1.dp, Brand.line, RoundedCornerShape(24.dp))
            .padding(start = 14.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SearchGlyph(Brand.muted)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) Text(app.t("orders.searchPlaceholder"), style = inter(15.sp, 400, Brand.muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicTextField(
                value = value,
                onValueChange = { onChange(it.take(app.reference.rules.orders.searchMax)) },
                singleLine = true,
                textStyle = inter(15.sp, 400, Brand.ink),
                cursorBrush = SolidColor(Brand.navy),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = app.t("orders.searchLabel") },
            )
        }
        if (value.isNotEmpty()) {
            Box(
                Modifier.size(36.dp).clip(CircleShape).clickable { onChange("") }.semantics { role = Role.Button; contentDescription = app.t("orders.searchClear") },
                contentAlignment = Alignment.Center,
            ) { Text("×", style = inter(20.sp, 500, Brand.muted)) }
        }
    }
}

/** The round filter button, with how many filters are on in a navy disc. */
@Composable
private fun OrderFilterButton(on: Int, onClick: () -> Unit) {
    val app = LocalApp.current
    Box(Modifier.size(48.dp)) {
        Box(
            Modifier.size(48.dp).clip(CircleShape).background(if (on > 0) Brand.tint else Brand.surface)
                .border(if (on > 0) 1.5.dp else 1.dp, if (on > 0) Brand.navy else Brand.line, CircleShape)
                .clickable(onClick = onClick)
                .semantics { role = Role.Button; contentDescription = app.t("orders.filters") + if (on > 0) " ($on)" else "" },
            contentAlignment = Alignment.Center,
        ) { FilterGlyph() }
        if (on > 0) {
            Box(
                Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-4).dp).size(20.dp).clip(CircleShape).background(Brand.navyFill).border(2.dp, Brand.surface, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Text("$on", style = inter(11.sp, 700, Color.White)) }
        }
    }
}

/** Each filter that is on, as a chip whose cross takes it off, then Clear all. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OrderFilterTokens(tab: String, filters: OrderFilters, onClearTab: () -> Unit, onClearWhen: () -> Unit, onClearAll: () -> Unit) {
    val app = LocalApp.current
    val status = if (tab != "all") app.t(OrderFilterRules.statusKey(tab)) else null
    val whenWords = whenWords(app, filters)
    if (status == null && whenWords == null) return
    FlowRow(
        Modifier.semantics { contentDescription = app.t("orders.filtersOnLabel") },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        status?.let { FilterToken(it, onClearTab) }
        whenWords?.let { FilterToken(it, onClearWhen) }
        Text(
            app.t("orders.clearAll"),
            style = inter(14.sp, 700, Brand.accentInk),
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClearAll).semantics { role = Role.Button }
                .padding(horizontal = 8.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun FilterToken(words: String, onRemove: () -> Unit) {
    val app = LocalApp.current
    Row(
        Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(20.dp)).background(Brand.tint).border(1.dp, Brand.navy, RoundedCornerShape(20.dp))
            .clickable(onClick = onRemove)
            .semantics(mergeDescendants = true) { role = Role.Button; contentDescription = app.t("orders.removeFilter", "name" to words) }
            .padding(start = 14.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(words, style = inter(14.sp, 600, Brand.navy), maxLines = 1)
        Spacer(Modifier.width(6.dp))
        Text("×", style = inter(17.sp, 600, Brand.navy))
    }
}

/** What the date chip says: a period, a year, or the days chosen. */
private fun whenWords(app: com.netlet.marketplace.app.AppModel, filters: OrderFilters): String? {
    if (filters.from != null || filters.to != null) {
        OrderFilterRules.yearOfRange(filters.from, filters.to)?.let { return "$it" }
        val from = filters.from?.let { shopDay(it, app.language) }
        val to = filters.to?.let { shopDay(it, app.language) }
        return when {
            from != null && to != null -> app.t("orders.whenBetween", "from" to from, "to" to to)
            from != null -> app.t("orders.whenSince", "date" to from)
            else -> app.t("orders.whenUntil", "date" to to!!)
        }
    }
    return OrderFilterRules.periodKey(filters.period)?.let { app.t(it) }
}

/**
 * The filter page, the whole screen: its title and Close, the order's status
 * and the returns, then when it was placed — the last 30 days or 3 months, two
 * days of the shopper's own, or a year — applied together by "Show orders" so
 * somebody choosing a status and a year chooses both before the list moves.
 * Reset empties the draft; nothing changes until Show orders.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OrderFilterPage(
    tab: String,
    filters: OrderFilters,
    facets: OrderFacets?,
    onClose: () -> Unit,
    onApply: (tab: String, period: String, from: String?, to: String?) -> Unit,
) {
    val app = LocalApp.current
    val rules = app.reference.rules.orders
    var draftTab by remember { mutableStateOf(if (tab == "processing" || tab == "reviews") "all" else tab) }
    var period by remember { mutableStateOf(filters.period) }
    var from by remember { mutableStateOf(filters.from) }
    var to by remember { mutableStateOf(filters.to) }
    var custom by remember { mutableStateOf((filters.from != null || filters.to != null) && OrderFilterRules.yearOfRange(filters.from, filters.to) == null) }
    var allYears by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf<String?>(null) }
    val undated = !custom && from == null && to == null
    val chosenYear = if (custom) null else OrderFilterRules.yearOfRange(from, to)
    val years = facets?.years.orEmpty()

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(Brand.surface).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(app.t("orders.filtersLabel"), style = inter(17.sp, 800, Brand.navy), maxLines = 1, modifier = Modifier.weight(1f).semantics { heading() })
                Box(
                    Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClose).semantics { role = Role.Button; contentDescription = app.t("common.close") },
                    contentAlignment = Alignment.Center,
                ) { Text("×", style = inter(24.sp, 600, Brand.navy)) }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                FilterSection(app.t("orders.statusTitle"), last = false) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        (rules.filterStatuses + rules.filterLists).forEach { status ->
                            FilterPill(app.t(OrderFilterRules.statusKey(status)), draftTab == status) {
                                draftTab = if (draftTab == status) "all" else status
                            }
                        }
                    }
                }
                FilterSection(app.t("orders.whenTitle"), last = true) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        rules.filterDates.forEach { each ->
                            OrderFilterRules.periodKey(each)?.let { key ->
                                FilterPill(app.t(key), undated && period == each) {
                                    if (undated && period == each) period = "all" else { period = each; from = null; to = null; custom = false }
                                }
                            }
                        }
                        FilterPill(app.t("orders.whenChoose"), custom) {
                            if (custom) {
                                custom = false; from = null; to = null
                            } else {
                                val today = kuwaitToday()
                                period = "all"
                                to = today.toString()
                                from = today.minusDays(30).toString()
                                custom = true
                            }
                        }
                    }
                    if (custom) {
                        Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(app.t("orders.whenCustomHint"), style = inter(13.sp, 400, Brand.muted))
                            DayBox(app.t("orders.whenFrom"), from, onPick = { picking = "from" }, onClear = { from = null })
                            DayBox(app.t("orders.whenTo"), to, onPick = { picking = "to" }, onClear = { to = null })
                        }
                    }
                    if (years.isNotEmpty()) {
                        Text(app.t("orders.whenYears"), style = inter(13.sp, 700, Brand.body), modifier = Modifier.padding(top = 16.dp).semantics { heading() })
                        val shown = if (allYears) years else (years.take(1) + listOfNotNull(chosenYear?.takeIf { it !in years.take(1) }))
                        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                            shown.forEach { year ->
                                FilterPill("$year", chosenYear == year) {
                                    if (chosenYear == year) { from = null; to = null } else {
                                        val (first, last) = OrderFilterRules.yearRange(year)
                                        period = "all"; from = first; to = last; custom = false
                                    }
                                }
                            }
                            if (!allYears && years.size > 1) {
                                Text(
                                    app.t("orders.moreYears") + " ▾",
                                    style = inter(14.sp, 700, Brand.accentInk),
                                    modifier = Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).clickable { allYears = true }
                                        .semantics { role = Role.Button }.padding(horizontal = 12.dp, vertical = 12.dp),
                                )
                            }
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlineButton(app.t("orders.reset")) {
                    draftTab = "all"; period = "all"; from = null; to = null; custom = false
                }
                NavyButton(app.t("orders.whenApply"), Modifier.weight(1f)) { onApply(draftTab, period, from, to) }
            }
        }
    }
    picking?.let { which ->
        val today = kuwaitToday()
        val earliest = facets?.firstDay?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }
        // From is never after To, nor To before From; neither is after today.
        val low = if (which == "to") from?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: earliest else earliest
        val high = if (which == "from") to?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.coerceAtMost(today) ?: today else today
        BoundedDayPicker(if (which == "from") from else to, low, high, onDismiss = { picking = null }) { day ->
            if (which == "from") from = day else to = day
            picking = null
        }
    }
}

@Composable
private fun FilterSection(title: String, last: Boolean, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = inter(15.sp, 800, Brand.navy), modifier = Modifier.semantics { heading() })
        content()
    }
    if (!last) Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
}

@Composable
private fun FilterPill(title: String, chosen: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp)).background(if (chosen) Brand.tint else Brand.surface)
            .border(if (chosen) 1.5.dp else 1.dp, if (chosen) Brand.navy else Brand.line, RoundedCornerShape(22.dp))
            .clickable(onClick = onClick).semantics(mergeDescendants = true) { role = Role.Button; selected = chosen }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (chosen) {
            Text("✓", style = inter(13.sp, 800, Brand.navy))
            Spacer(Modifier.width(6.dp))
        }
        Text(title, style = inter(14.sp, if (chosen) 700 else 600, Brand.navy), maxLines = 1)
    }
}

/** One of the two days: its name, the day chosen or nothing, a press for the calendar and a cross to empty it. */
@Composable
private fun DayBox(label: String, day: String?, onPick: () -> Unit, onClear: () -> Unit) {
    val app = LocalApp.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(14.dp)).background(Brand.surface).border(1.dp, Brand.line, RoundedCornerShape(14.dp))
            .clickable(onClick = onPick).semantics(mergeDescendants = true) { role = Role.Button }
            .padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = inter(14.sp, 600, Brand.body), modifier = Modifier.width(64.dp))
        Text(day?.let { shopDay(it, app.language) } ?: "—", style = inter(15.sp, 600, Brand.ink), modifier = Modifier.weight(1f))
        if (day != null) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onClear).semantics { role = Role.Button; contentDescription = app.t("orders.removeFilter", "name" to label) },
                contentAlignment = Alignment.Center,
            ) { Text("×", style = inter(18.sp, 600, Brand.muted)) }
        }
    }
}

/** A Kuwaiti day on the phone's own calendar, between two days (either open). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun BoundedDayPicker(current: String?, earliest: LocalDate?, latest: LocalDate, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val app = LocalApp.current
    val dayMs = 86_400_000L
    val start = current?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: latest
    val state = androidx.compose.material3.rememberDatePickerState(
        initialSelectedDateMillis = start.toEpochDay() * dayMs,
        selectableDates = object : androidx.compose.material3.SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                val day = utcTimeMillis / dayMs
                return day <= latest.toEpochDay() && (earliest == null || day >= earliest.toEpochDay())
            }
        },
    )
    androidx.compose.material3.DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton({ state.selectedDateMillis?.let { onPick(LocalDate.ofEpochDay(it / dayMs).toString()) } ?: onDismiss() }) {
                Text(app.t("cart.choose"), style = inter(15.sp, 600, Brand.navy))
            }
        },
        dismissButton = { TextButton(onDismiss) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
    ) {
        androidx.compose.material3.DatePicker(state)
    }
}

/** Three sliders, the filter page's mark. */
@Composable
private fun FilterGlyph() {
    Canvas(Modifier.size(20.dp)) {
        val w = size.width
        val stroke = w * 0.1f
        listOf(0.22f to 0.68f, 0.5f to 0.32f, 0.78f to 0.6f).forEach { (y, knob) ->
            drawLine(Brand.navy, Offset(w * 0.08f, w * y), Offset(w * 0.92f, w * y), stroke, StrokeCap.Round)
            drawCircle(Brand.surface, radius = w * 0.11f, center = Offset(w * knob, w * y))
            drawCircle(Brand.navy, radius = w * 0.11f, center = Offset(w * knob, w * y), style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
        }
    }
}

/** A small van, beside Track order. */
@Composable
private fun TruckGlyph() {
    Canvas(Modifier.size(20.dp)) {
        val w = size.width
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.09f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
        val body = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.06f, w * 0.25f); lineTo(w * 0.6f, w * 0.25f); lineTo(w * 0.6f, w * 0.72f); lineTo(w * 0.06f, w * 0.72f); close()
            moveTo(w * 0.6f, w * 0.4f); lineTo(w * 0.8f, w * 0.4f); lineTo(w * 0.94f, w * 0.56f); lineTo(w * 0.94f, w * 0.72f); lineTo(w * 0.6f, w * 0.72f)
        }
        drawPath(body, Brand.navy, style = stroke)
        drawCircle(Brand.surface, radius = w * 0.09f, center = Offset(w * 0.25f, w * 0.76f))
        drawCircle(Brand.navy, radius = w * 0.09f, center = Offset(w * 0.25f, w * 0.76f), style = stroke)
        drawCircle(Brand.surface, radius = w * 0.09f, center = Offset(w * 0.77f, w * 0.76f))
        drawCircle(Brand.navy, radius = w * 0.09f, center = Offset(w * 0.77f, w * 0.76f), style = stroke)
    }
}
