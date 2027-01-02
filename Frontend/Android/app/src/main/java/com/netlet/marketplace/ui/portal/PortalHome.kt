package com.netlet.marketplace.ui.portal

import com.netlet.marketplace.ui.rememberOwnState
import com.netlet.marketplace.ui.rememberOwn
import com.netlet.marketplace.ui.Answer
import com.netlet.marketplace.ui.components.ChevronGlyph
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.PortalCounts
import com.netlet.marketplace.model.DashboardRules
import com.netlet.marketplace.model.PortalDashboard
import com.netlet.marketplace.model.PortalMenuBadges
import com.netlet.marketplace.model.PortalPage
import com.netlet.marketplace.model.SellerIdentity
import com.netlet.marketplace.net.CommissionDeskApi
import com.netlet.marketplace.net.DeskApi
import com.netlet.marketplace.net.ApplicationsApi
import com.netlet.marketplace.net.HelpDeskApi
import com.netlet.marketplace.net.PortalApi
import com.netlet.marketplace.ui.BackChevron
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.TAB_BAR_ROOM
import com.netlet.marketplace.ui.components.FoldChevron
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.keepUsed
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * The portal a web address names (`/admin/...`), drawn natively, the way the
 * web's route table and the iPhone's `PortalRouter` draw it; an address the
 * app does not draw yet opens the overview, which offers only what it does.
 */
@Composable
fun PortalScreen(go: Go, path: String) {
    when (val page = PortalPage.parse(path) ?: PortalPage.Home) {
        is PortalPage.Home -> PortalHome(go)
        is PortalPage.Orders -> PortalOrders(go, page)
        is PortalPage.Products -> PortalProducts(go, page)
        is PortalPage.Stock -> PortalStock(go)
        is PortalPage.Editor -> PortalProductEditor(go, page.productId)
        is PortalPage.NewProduct -> PortalNewProduct(go, page.vendorId)
        is PortalPage.Returns -> PortalReturns(go, page.query)
        is PortalPage.Offers -> PortalOffers(go, page.inCarts)
        is PortalPage.Payouts -> PortalPayouts(go)
        is PortalPage.Promotions -> PortalPromotions(go, page.query)
        PortalPage.Team -> PortalTeam(go)
        PortalPage.PaymentMethods -> PortalPaymentMethods(go)
        PortalPage.StoreDocuments -> PortalStoreDocuments(go)
        PortalPage.Views -> PortalViews(go)
        PortalPage.Bundles -> PortalBundles(go)
        PortalPage.Import -> PortalImport(go)
        is PortalPage.Warranty -> PortalWarranty(go, page.query)
        PortalPage.Claims -> PortalClaims(go)
        PortalPage.Review -> PortalReview(go)
        PortalPage.Commission -> PortalCommission(go)
        PortalPage.Support -> PortalSupport(go)
        is PortalPage.SupportThread -> PortalSupportThread(go, page.id)
        PortalPage.Finance -> PortalFinance(go)
        PortalPage.Invoices -> PortalInvoices(go)
        is PortalPage.Audit -> PortalAudit(go, page.vendorId)
        PortalPage.Features -> PortalFeatures(go)
        PortalPage.Subscriptions -> PortalSubscriptions(go)
        is PortalPage.People -> PortalPeople(go, page.query)
        PortalPage.Membership -> PortalMembership(go)
        is PortalPage.Affiliates -> PortalAffiliates(go, page)
        PortalPage.Fraud -> PortalFraud(go)
        is PortalPage.Applications -> PortalApplications(go, page)
        is PortalPage.Stores -> PortalStores(go, page)
        PortalPage.NewStore -> PortalNewStore(go)
        is PortalPage.Store -> PortalStore(go, page.vendorId)
        PortalPage.Fulfilment -> PortalFulfilment(go)
        PortalPage.Ads -> PortalPlacements(go)
        PortalPage.Sponsored -> PortalSponsored(go)
        is PortalPage.Dispatch -> PortalDispatch(go, scanFirst = page.scan)
        is PortalPage.Devices -> PortalDevices(go)
        is PortalPage.Staff -> PortalStaff(go)
        is PortalPage.SubcategoryPictures -> PortalSubcategoryPictures(go)
        is PortalPage.FrontBanner -> PortalFrontBanner(go)
        is PortalPage.Occasions -> PortalOccasions(go)
        is PortalPage.OccasionEditor -> PortalOccasionEditor(go, page.id, page.from)
        is PortalPage.Guides -> PortalGuides(go)
        is PortalPage.GuideEditor -> PortalGuideEditor(go, page.id)
        is PortalPage.Couriers -> PortalCouriers(go)
    }
}

/** The portal's surface: white, one hairline, round corners — the website's `surfaceClass`. */
internal val PortalCard: Modifier
    get() = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.surface).border(1.dp, Brand.cardLine, RoundedCornerShape(16.dp))

/** The portal's cool ground (`#f4f6fb`), so a desk reads apart from the shop. */
internal val PortalGround: Color get() = Brand.of(0xFFF4F6FB, 0xFF0E121B)

/** A portal page: the way back, its title, a line on what it is for, and its content. */
@Composable
internal fun PortalFrame(
    go: Go,
    title: String,
    intro: String?,
    state: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
    content: LazyListScope.() -> Unit,
) {
    LazyColumn(
        Modifier.fillMaxSize().background(PortalGround),
        state = state,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = TAB_BAR_ROOM),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(Modifier.statusBarsPadding().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BackChevron { go.back() }
                    Spacer(Modifier.width(12.dp))
                    Text(title, style = inter(22.sp, 700, Brand.ink), modifier = Modifier.weight(1f).semantics { heading() })
                    Spacer(Modifier.width(8.dp))
                    CopilotButton(go)
                    Spacer(Modifier.width(6.dp))
                    PortalSearchButton(go)
                    Spacer(Modifier.width(6.dp))
                    PortalBellButton(go)
                }
                intro?.let { Text(it, style = inter(14.sp, 400, Brand.body)) }
            }
        }
        // What is typed on a desk and not yet saved is there after a scroll away and back.
        keepUsed(content)
    }
}

/** A word on a coloured plate: what a line or an order is, at a glance. */
@Composable
internal fun StatusPill(label: String, tone: String) {
    val (fill, ink) = when (tone) {
        "warning" -> Brand.warningWash to Brand.warningInk
        "navy" -> Brand.tint to Brand.navy
        "good" -> Brand.successFill to Brand.success
        "danger" -> Brand.dangerWash to Brand.danger
        else -> Brand.wash to Brand.body
    }
    Text(label, style = inter(12.sp, 600, ink), modifier = Modifier.clip(RoundedCornerShape(50)).background(fill).padding(horizontal = 10.dp, vertical = 4.dp))
}

/**
 * The portal's front page — the web's `/admin` overview and the iPhone's
 * `PortalHomeView`: what waits on this person (a zero is not drawn), the
 * shelf at a glance, and the menu of every page this person may open that
 * the app draws. Who is asking is asked afresh as it opens: a store's rank
 * may have changed since sign-in.
 */
@Composable
fun PortalHome(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val whoAnswer = rememberOwn("PortalHome.who") { Answer<SellerIdentity>() }
    val who by whoAnswer
    var counts by rememberOwnState<PortalCounts?>("PortalHome.counts") { null }
    /** What to do first, until it is done (`LaunchCard`). */
    var launchList by rememberOwnState<com.netlet.marketplace.model.LaunchList?>("PortalHome.launch") { null }
    var desk by rememberOwnState<Map<String, Int>>("PortalHome.desk") { emptyMap() }
    var waiting by rememberOwnState<Map<String, Int>>("PortalHome.waiting") { emptyMap() }
    /** The store's own warnings (3.3.18), read with the rest of the front page; drawn only when it has any. */
    var warnings by rememberOwnState<com.netlet.marketplace.model.StoreWarnings?>("PortalHome.warnings") { null }
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("netlet", android.content.Context.MODE_PRIVATE) }
    /** The dashboard's period, kept on the phone under the iPhone's key. */
    var range by remember { mutableStateOf(prefs.getInt(DashboardRules.RANGE_KEY, 30).takeIf { it in DashboardRules.ranges } ?: 30) }
    val board = rememberOwn("PortalHome.board") { Answer<PortalDashboard>() }
    /** The shelf's four states for a rank that reads the shelf and not the money. */
    var shelf by rememberOwnState<com.netlet.marketplace.model.ShelfHealth?>("PortalHome.shelf") { null }
    /** For a rank that reads the money the front page is the dashboard. */
    fun mayMoney(actor: SellerIdentity) = actor.kind != "courier" && app.reference.portal.can(actor, "payouts.view", actor.ownVendor)
    /**
     * The dashboard alone, for a new period; the last one stays drawn while it
     * is read. A period that could not be read says so with Try again: the
     * old one's figures stood under the new one's choice.
     */
    suspend fun loadBoard(period: Int) = board.ask(period) { app.client.call(PortalApi.dashboard, PortalApi.DashboardRange(period)) }
    suspend fun load() {
        whoAnswer.ask {
            val actor = app.client.call(PortalApi.me)
            // An administrator here for the first time: carry the install's secret and ask again with it.
            if (app.carryDeviceSecret(actor)) app.client.call(PortalApi.me) else actor
        }
        val actor = (who as? LoadState.Loaded)?.data ?: return
        if (!actor.inPortal || actor.heldBack) return
        try {
            coroutineScope {
                val own = actor.ownVendor
                // What to do first leads the page, so it is in before the figures under it are.
                val first = async {
                    if (actor.kind == "courier") null
                    else try { app.client.call(PortalApi.launchList) } catch (failure: Throwable) {
                        if (failure is kotlinx.coroutines.CancellationException) throw failure
                        null
                    }
                }
                val dashboard = async { if (mayMoney(actor)) loadBoard(range) }
                val shelfHealth = async {
                    if (!mayMoney(actor) && actor.kind != "courier" && app.reference.portal.can(actor, "product.view", own)) {
                        runCatching { app.client.call(PortalApi.stockHealth) }.getOrNull()
                    } else null
                }
                val overview = async {
                    if (app.reference.portal.can(actor, "product.view", own)) runCatching { app.client.call(PortalApi.overview) }.getOrNull() else null
                }
                val stages = async {
                    if (app.reference.portal.can(actor, "orders.view", own)) runCatching { app.client.call(PortalApi.deskCounts) }.getOrDefault(desk) else emptyMap()
                }
                // A count this person may not read is never asked; one that fails stays what it was, or is simply not drawn.
                suspend fun quietly(name: String, capability: String, read: suspend () -> Int): Int? =
                    if (!app.reference.portal.can(actor, capability, own)) null
                    else try { read() } catch (failure: Throwable) {
                        if (failure is kotlinx.coroutines.CancellationException) throw failure
                        waiting[name]
                    }
                val returns = async { quietly("returns", "returns.handle") { app.client.call(DeskApi.returnsWaiting) } }
                val asks = async { quietly("offers", "offer.answer") { app.client.call(DeskApi.asksWaiting) } }
                val warranty = async { quietly("warranty", "returns.handle") { app.client.call(DeskApi.warrantyWaiting) } }
                val claims = async { quietly("claims", "delivery.view") { app.client.call(DeskApi.claimsOpen) } }
                val proposals = async { quietly("proposals", "vendor.setCommission") { app.client.call(CommissionDeskApi.waiting) } }
                val support = async { quietly("support", "support.answer") { app.client.call(HelpDeskApi.waiting) } }
                val applications = async { quietly("applications", "stores.manage") { app.client.call(ApplicationsApi.waiting) } }
                val devices = async { quietly("devices", "platform.devices") { app.client.call(com.netlet.marketplace.net.DeviceApi.waiting) } }
                // Catalogues a store put under a product, waiting on NetLet before they show.
                val catalogues = async { quietly("catalogues", "product.review") { app.client.call(com.netlet.marketplace.net.CatalogueApi.waitingCount) } }
                val standing = async {
                    if (actor.kind != "vendor") null
                    else try { app.client.call(com.netlet.marketplace.net.StoreApi.warnings, com.netlet.marketplace.net.StoreApi.WarningScope(null)) } catch (failure: Throwable) {
                        if (failure is kotlinx.coroutines.CancellationException) throw failure
                        null
                    }
                }
                val bundles = async {
                    if (actor.kind == "vendor") quietly("bundlesAsked", "product.edit") { app.client.call(DeskApi.bundlesWaiting).count } else null
                }
                launchList = first.await() ?: launchList
                counts = overview.await() ?: counts
                dashboard.await()
                shelf = shelfHealth.await() ?: shelf
                warnings = standing.await() ?: warnings
                desk = stages.await()
                waiting = listOf(
                    "offers" to asks.await(), "returns" to returns.await(), "warranty" to warranty.await(),
                    "claims" to claims.await(), "proposals" to proposals.await(), "support" to support.await(),
                    "bundlesAsked" to bundles.await(), "applications" to applications.await(), "devices" to devices.await(),
                    "catalogues" to catalogues.await(),
                ).mapNotNull { (name, value) -> value?.let { name to it } }.toMap()
            }
        } catch (failure: Throwable) {
            // Each count above keeps its own failure; whatever else went wrong leaves the page as it was.
            if (failure is kotlinx.coroutines.CancellationException) throw failure
        }
    }
    LaunchedEffect(app.session.user?.id) { load() }
    val loaded = (who as? LoadState.Loaded)?.data
    val money = loaded != null && loaded.inPortal && !loaded.heldBack && mayMoney(loaded)
    val intro = if (money) app.t("dashboard.asOf", "date" to dashboardToday(app.language)) else app.t("admin.overviewIntro")
    PortalFrame(go, app.t("admin.overview"), intro) {
        when (val state = who) {
            is LoadState.Loaded -> {
                val actor = state.data
                when {
                    // This install is not one the owner authorised: nothing of the portal, only where it stands.
                    actor.adminLocked == true -> item(key = "device-gate") {
                        DeviceGate(onAuthorised = {
                            app.refreshSeller()
                            load()
                        })
                    }
                    // Required to sign in in two steps and not set up yet: where to set it up, and nothing else.
                    actor.twoStepNeeded != null -> item(key = "two-step-held") { TwoStepHeld(actor.twoStepNeeded) }
                    !actor.inPortal -> item { Notice(app.t("admin.noAccess"), app.t("admin.noAccessNote")) }
                    else -> {
                        // One list feeds the page's tiles and the menu's counts, so the two cannot disagree.
                        val tiles = waitingTiles(actor, counts, desk, app.reference.portal, waiting)
                        val needs: @Composable () -> Unit = { Waiting(tiles, go, allClear = app.t("admin.allClear")) }
                        // What has to be done first leads the page until it is: a
                        // store with nothing on sale has no figures to read.
                        launchList?.takeIf { it.isLeft }?.let { list -> item(key = "launch") { LaunchCard(list, go) } }
                        if (mayMoney(actor)) {
                            item(key = "range") {
                                DashboardRangeChoice(range) { days ->
                                    range = days
                                    prefs.edit().putInt(DashboardRules.RANGE_KEY, days).apply()
                                    scope.launch { loadBoard(days) }
                                }
                            }
                            val shown = board.value.value
                            val failedBoard = (board.value as? LoadState.Failed)?.error
                            when {
                                shown != null -> {
                                    if (shown.truncated) item(key = "truncated") {
                                        Text(app.t("dashboard.truncated"), style = inter(13.sp, 500, Brand.warningInk), modifier = PortalCard.background(Brand.warningWash).padding(14.dp))
                                    }
                                    item(key = "figures") { DashboardFigures(shown) }
                                    item(key = "trend-${shown.range}") { DashboardTrend(shown) }
                                    item(key = "needs") { needs() }
                                    item(key = "shelf") { DashboardShelf(shown.stock, go) }
                                    item(key = "departments") { DashboardDepartments(shown) }
                                    item(key = "activity") { DashboardActivity(shown) }
                                    item(key = "top") { DashboardTop(shown, go) }
                                }
                                failedBoard != null -> item(key = "board-failed") { LoadFailed(failedBoard) { scope.launch { loadBoard(range) } } }
                                else -> item(key = "board-loading") { DashboardSkeleton() }
                            }
                        } else {
                            item(key = "needs") { needs() }
                            shelf?.takeIf { actor.kind != "courier" }?.let { health -> item(key = "shelf") { DashboardShelf(health, go) } }
                        }
                        warnings?.takeIf { actor.kind == "vendor" && it.rows.isNotEmpty() }?.let { standing ->
                            item(key = "warnings") { StoreWarningsCard(vendorId = null, storeName = null, manage = false, initial = standing) }
                        }
                        counts?.let { shelf ->
                            if (app.reference.portal.can(actor, "product.view", actor.ownVendor)) item {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(app.t("admin.atAGlance"), style = inter(16.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Glance(shelf.published, app.t("admin.countPublished"), Modifier.weight(1f))
                                        Glance(shelf.draft, app.t("admin.countDraft"), Modifier.weight(1f))
                                        Glance(shelf.archived, app.t("admin.countArchived"), Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                        item(key = "menu") { PortalMenu(actor, go, tiles.map { PortalMenuBadges.Queue(it.href, it.value, it.menu) }) }
                    }
                }
            }
            is LoadState.Failed -> item { LoadFailed(state.error) { scope.launch { load() } } }
            else -> items(3) { Skeleton(Modifier.fillMaxWidth().height(96.dp)) }
        }
    }
}

/** One thing waiting: what it is, how many, and the page that acts on it. */
internal data class WaitingTile(
    val label: String,
    val value: Int,
    val href: String,
    /** False for a standing level (a shelf sold out): listed on the page, never a count in the menu. */
    val menu: Boolean = true,
)

/**
 * What waits on this person, the iPhone's `waitingTiles` for the counts the
 * app reads so far: the desk's stages and the shelf. A zero is never drawn —
 * an alert that never stops firing teaches somebody to ignore the place.
 */
internal fun waitingTiles(
    actor: SellerIdentity,
    counts: PortalCounts?,
    desk: Map<String, Int>,
    rules: com.netlet.marketplace.model.PortalRules,
    waiting: Map<String, Int> = emptyMap(),
): List<WaitingTile> {
    val tiles = mutableListOf<WaitingTile>()
    fun add(label: String, value: Int?, href: String, menu: Boolean = true) { if (value != null && value > 0) tiles += WaitingTile(label, value, href, menu) }
    add("devices.waitingTile", waiting["devices"], "/admin/devices")
    add("admin.deskToDoTile", desk["toDo"], "/admin/orders?view=toDo")
    add("admin.deskToCollectTile", desk["toCollect"], "/admin/orders?view=toCollect")
    if (counts != null) {
        if (rules.can(actor, "product.review")) add("admin.countPendingReview", counts.pendingReview, "/admin/review")
        add("admin.countOutOfStock", counts.outOfStock, "/admin/stock", menu = false)
        add("admin.countLowStock", counts.lowStock, "/admin/stock", menu = false)
    }
    add("admin.offersWaiting", waiting["offers"], "/admin/offers")
    add("admin.claimsOpenTile", waiting["claims"], "/admin/claims")
    add("admin.returnsWaiting", waiting["returns"], "/admin/returns")
    add("warranty.waitingTile", waiting["warranty"], "/admin/warranty")
    add("commission.waitingTile", waiting["proposals"], "/admin/commission")
    add("admin.bundlesAskedTile", waiting["bundlesAsked"], "/admin/bundles")
    add("support.waitingTile", waiting["support"], "/admin/support")
    add("admin.applications", waiting["applications"], "/admin/applications")
    add("catalogue.waitingTile", waiting["catalogues"], "/admin/review")
    return tiles
}

@Composable
private fun Waiting(tiles: List<WaitingTile>, go: Go, allClear: String) {
    val app = LocalApp.current
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(app.t("admin.needsYou"), style = inter(16.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
        if (tiles.isEmpty()) Text(allClear, style = inter(14.sp, 400, Brand.body))
        tiles.forEach { tile ->
            // A tile opens its page where the app draws it; one it does not draw yet still says what waits.
            val opens = PortalPage.parse(tile.href) != null
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.of(0xFFFFF7EC, 0xFF3D291A))
                    .then(if (opens) Modifier.clickable { go.portal(tile.href) }.semantics { role = Role.Button } else Modifier)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(Brand.orange), contentAlignment = Alignment.Center) {
                    Text(tile.value.toString(), style = inter(14.sp, 700, Brand.deepNavy))
                }
                Text(app.t(tile.label), style = inter(15.sp, 600, Brand.ink), modifier = Modifier.weight(1f))
                if (opens) ChevronGlyph(14.dp, Brand.muted)
            }
        }
    }
}

@Composable
private fun Glance(value: Int, label: String, modifier: Modifier) {
    Column(modifier.then(PortalCard).padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(value.toString(), style = inter(22.sp, 700, Brand.navy))
        Text(label, style = inter(13.sp, 500, Brand.body))
    }
}

/**
 * An account two-step sign-in is required of and not set up yet: it is a
 * shopper until it is, so the portal says where to set it up and draws
 * nothing else (the website's `TwoStepGate`, the iPhone's `TwoStepHeldNote`).
 * The app does not set it up itself: the QR and the backup codes are the
 * website's, on the side this account signs in on.
 */
@Composable
private fun TwoStepHeld(side: String) {
    val app = LocalApp.current
    val address = "\u2068${if (side == "admin") "admin" else "vendor"}.netlet.net\u2069"
    Column(
        PortalCard.padding(20.dp).testTag("portal-two-step-held"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(Brand.tint), contentAlignment = Alignment.Center) {
            com.netlet.marketplace.ui.account.AccountGlyphMark(com.netlet.marketplace.ui.account.AccountGlyph.Shield, size = 26.dp, tint = Brand.navy)
        }
        Text(app.t("twoStep.gateTitle"), style = inter(17.sp, 700, Brand.navy), textAlign = TextAlign.Center)
        Text(app.t(if (side == "admin") "twoStep.gateBodyAdmin" else "twoStep.gateBodyStore"), style = inter(14.sp, 400, Brand.body), textAlign = TextAlign.Center)
        Text(app.t("ios.twoStep.setUpOnWebsite", "address" to address), style = inter(14.sp, 500, Brand.ink), textAlign = TextAlign.Center)
    }
}

@Composable
private fun Notice(title: String, body: String) {
    Column(PortalCard.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, style = inter(17.sp, 700, Brand.navy), textAlign = TextAlign.Center)
        Text(body, style = inter(14.sp, 400, Brand.body), textAlign = TextAlign.Center)
    }
}

/**
 * The menu this person may use, grouped as the website's side column is
 * (`ADMIN_MENU`), keeping only the pages the app draws. **Each page says what
 * waits behind it** — the count its own desk would show, from the front
 * page's own list (`PortalMenuBadges`) — and **a group folds** on a press of
 * its name, the choice kept on the phone, a folded group still saying the sum
 * of what waits inside it (the website's `frame.tsx`, the iPhone's `PortalMenu`).
 */
@Composable
internal fun PortalMenu(actor: SellerIdentity, go: Go, queues: List<PortalMenuBadges.Queue> = emptyList()) {
    val app = LocalApp.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("netlet", android.content.Context.MODE_PRIVATE) }
    var stored by remember { mutableStateOf(prefs.getString(PortalMenuBadges.FOLDED_KEY, null).orEmpty()) }
    val folded = PortalMenuBadges.parseFolded(stored)
    val groups = app.reference.portal.menu(actor)
        .map { group -> group.copy(links = group.links.filter { it.href != PortalMenuBadges.FRONT }) }
        .filter { it.links.isNotEmpty() }
    val badges = PortalMenuBadges.badgesFor(queues, groups.flatMap { it.links }.map { it.href })
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        groups.forEach { group ->
            val shut = group.label != null && group.label in folded
            val inside = group.links.sumOf { badges[it.href] ?: 0 }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                group.label?.let { label ->
                    val name = app.t(label)
                    val spoken = if (shut && inside > 0) app.list(listOf(name, app.t("shell.waitingCount", "count" to inside))) else name
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 40.dp).clip(RoundedCornerShape(10.dp))
                            .clickable {
                                val next = if (shut) folded - label else folded + label
                                stored = PortalMenuBadges.serialiseFolded(next)
                                prefs.edit().putString(PortalMenuBadges.FOLDED_KEY, stored).apply()
                            }
                            .semantics {
                                role = Role.Button
                                contentDescription = spoken
                                stateDescription = app.t(if (shut) "ios.portal.menuFolded" else "ios.portal.menuOpen")
                            }
                            .padding(horizontal = 4.dp)
                            .testTag("portal-menu-group-$label"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(name, style = inter(13.sp, 600, Brand.muted), modifier = Modifier.weight(1f))
                        // Folded, the group still says what waits inside it.
                        if (shut) PortalWaitingBadge(inside)
                        FoldChevron(open = !shut)
                    }
                }
                AnimatedVisibility(visible = !shut, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                    Column(PortalCard) {
                        group.links.forEachIndexed { index, link ->
                            if (index > 0) HorizontalDivider(color = Brand.cardLine)
                            val waits = badges[link.href] ?: 0
                            val name = app.t(link.label)
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 54.dp).clickable { go.portal(link.href) }
                                    .semantics {
                                        role = Role.Button
                                        if (waits > 0) contentDescription = app.list(listOf(name, app.t("shell.waitingCount", "count" to waits)))
                                    }
                                    .padding(horizontal = 16.dp)
                                    .testTag("portal-menu-${link.href}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(name, style = inter(15.sp, 600, Brand.ink), modifier = Modifier.weight(1f))
                                PortalWaitingBadge(waits)
                                ChevronGlyph(14.dp, Brand.muted)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * How much waits behind a menu page: navy on the brand's orange, the
 * website's badge, still. For the eye: the row's own name says the count.
 */
@Composable
internal fun PortalWaitingBadge(count: Int, modifier: Modifier = Modifier) {
    if (count <= 0) return
    val text = PortalMenuBadges.text(count)
    Box(
        modifier.heightIn(min = 20.dp).widthIn(min = 20.dp).clip(RoundedCornerShape(50)).background(Brand.orange)
            .padding(horizontal = if (text.length > 1) 6.dp else 0.dp).clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = inter(11.sp, 800, Brand.deepNavy), maxLines = 1)
    }
}
