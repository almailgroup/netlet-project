package com.netlet.marketplace.ui.account

import com.netlet.marketplace.ui.components.tilePress
import com.netlet.marketplace.ui.components.ChevronGlyph
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.SessionModel
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.OrderDetail
import com.netlet.marketplace.model.OrderPage
import com.netlet.marketplace.model.OrderProgress
import com.netlet.marketplace.model.ReceiptRules
import com.netlet.marketplace.net.AccountApi
import com.netlet.marketplace.ui.BackChevron
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.TAB_BAR_ROOM
import com.netlet.marketplace.ui.ridesTabBar
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.role
import com.netlet.marketplace.core.CurrencyTable

/** The Profile tab: the sign-in for a guest, the account for somebody signed in. */
@Composable
fun ProfileTab(go: Go) {
    val app = LocalApp.current
    when (val state = app.session.state) {
        is SessionModel.State.SignedIn -> AccountHome(go)
        SessionModel.State.SignedOut -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = TAB_BAR_ROOM)) {
            AuthScreen()
            LanguageCard(Modifier.padding(horizontal = 16.dp))
            CurrencyCard(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp))
            Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) { HelpAndInformation(go) }
        }
        SessionModel.State.Unreachable -> {
            val scope = rememberCoroutineScope()
            Column(Modifier.fillMaxSize().statusBarsPadding().padding(16.dp)) {
                LoadFailed(com.netlet.marketplace.net.ApiError.Offline(null), title = app.t("ios.error.network")) { scope.launch { app.session.restore() } }
            }
        }
        SessionModel.State.Checking -> Box(Modifier.fillMaxSize().statusBarsPadding().padding(16.dp)) { Skeleton(Modifier.fillMaxWidth().height(120.dp)) }
    }
}

@Composable
private fun AccountHome(go: Go) {
    val app = LocalApp.current
    val user = app.session.user ?: return
    var asking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // What the tiles and the profile card show, read as the page appears.
    val data = remember(user.id) { AccountHomeData() }
    LaunchedEffect(user.id, app.language) { data.load(app) }
    Column(
        Modifier.fillMaxSize().background(Brand.ground).verticalScroll(rememberScrollState()).statusBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = TAB_BAR_ROOM),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        var unread by remember { mutableStateOf(0) }
        // Price requests and Subscribe & Save are rows only for somebody who has one: for anybody else they open an empty page.
        var priceRequests by remember { mutableStateOf(0) }
        var standingOrders by remember { mutableStateOf(0) }
        // Auto purchase is a row while NetLet offers it, and for somebody who still has a plan after it stops.
        var autoPlans by remember { mutableStateOf(0) }
        LaunchedEffect(user.id) {
            unread = runCatching { app.client.call(com.netlet.marketplace.net.MoreAccountApi.unread) }.getOrDefault(0)
            priceRequests = runCatching { app.client.call(com.netlet.marketplace.net.OffersApi.list).size }.getOrDefault(0)
            standingOrders = runCatching { app.client.call(com.netlet.marketplace.net.SubscriptionsApi.mine).size }.getOrDefault(0)
            if (!app.isOn("autoPurchase")) autoPlans = runCatching { app.client.call(com.netlet.marketplace.net.AutoPurchaseApi.mine).plans.size }.getOrDefault(0)
        }
        // The page's name, and the notifications as a bell with what is unread counted on it.
        AccountTop(unread) { go.notices() }
        // The account searches itself: every place on it answering the words, never the shop's suggestions.
        var term by rememberSaveable { mutableStateOf("") }
        com.netlet.marketplace.ui.components.PageSearchField(term, { term = it }, app.t("search.inAccount"))
        if (app.reference.search.queryWords(term).isNotEmpty()) {
            AccountSearchResults(term, go, signOut = { asking = true }) { needs ->
                when (needs) {
                    "offers" -> priceRequests > 0
                    "subscriptions" -> standingOrders > 0
                    "auto-purchase" -> app.isOn("autoPurchase") || autoPlans > 0
                    "affiliate" -> app.memberCode?.joined == true || app.isOn("affiliates")
                    "frequent", "haptics" -> true
                    else -> false
                }
            }
            return@Column
        }
        // The whole card is one press that opens "Your profile", on the owner's word.
        ProfileCard(user, data.phone) { go.profileDetails() }
        // Four tiles, two by two, every one the height of the taller beside it.
        TilePair(
            { modifier ->
                PreviewTile(
                    app.t("account.myOrders"), data.orderPhotos, "orders" in data.failed, app.t("orders.emptyTitle"),
                    data.onTheWay.takeIf { it > 0 }?.let { app.t("header.onTheWay", "count" to it) }, modifier,
                ) { go.orders() }
            },
            { modifier ->
                PreviewTile(
                    app.t("saved.andWishlists"), data.savedPhotos, "saved" in data.failed || (app.saved.unread && data.savedPhotos.isNullOrEmpty()),
                    app.t("saved.emptyTitle"), null, modifier,
                ) { go.saved() }
            },
        )
        TilePair(
            { modifier -> PreviewTile(app.t("frequent.section"), data.frequentPhotos, "frequent" in data.failed, app.t("frequent.emptyTitle"), null, modifier) { go.frequent() } },
            { modifier -> WalletTile(data.points, modifier) { go.wallet() } },
        )
        // Country, currency and language on the page itself, on the owner's word.
        QuickSettingsCard()
        MembershipCard(user.id)
        // Only the rows somebody needs, in pairs the owner asked for: where it goes with how it is paid, and the settings with the history.
        RowsCard(listOf(
            { IconRow(AccountGlyph.Pin, app.t("address.book")) { go.addresses() } },
            { IconRow(AccountGlyph.Card, app.t("account.paymentMethods")) { go.payments() } },
        ))
        RowsCard(buildList {
            if (priceRequests > 0) add { IconRow(AccountGlyph.Tag, app.t("offers.mine")) { go.priceRequests() } }
            if (standingOrders > 0) add { IconRow(AccountGlyph.Repeat, app.t("subscriptions.section")) { go.subscriptions() } }
            if (app.isOn("autoPurchase") || autoPlans > 0) add { IconRow(AccountGlyph.CalendarClock, app.t("auto.section")) { go.autoPurchases() } }
        })
        RowsCard(listOf(
            { IconRow(AccountGlyph.Sliders, app.t("account.sectionPreferences")) { go.preferences() } },
            { IconRow(AccountGlyph.History, app.t("history.title")) { go.history() } },
        ))
        // What the footer carried: the help centre, the guides, the tutorial and the terms.
        HelpAndInformation(go)
        // The seller portal's door and the affiliate programme at the foot, on the owner's word.
        SellerCard(go)
        AffiliateCard(go)
        // Signing out is the page's last thing, a card of its own, and asks first.
        RowsCard(listOf({ IconRow(AccountGlyph.SignOut, app.t("header.signOut"), ink = AccountInk.signOut, chevron = false) { asking = true } }))
        // Who the shop is, under everything.
        ShopCopyright()
    }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(app.t("account.signOutTitle"), style = inter(18.sp, 700, Brand.ink)) },
            text = { Text(app.t("account.signOutBody"), style = inter(15.sp, 400, Brand.body)) },
            confirmButton = { TextButton({ asking = false; scope.launch { app.session.signOut() } }) { Text(app.t("header.signOut"), style = inter(15.sp, 600, Brand.danger)) } },
            dismissButton = { TextButton({ asking = false }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
            containerColor = Brand.surface,
        )
    }
}

/**
 * The affiliate card, an offer rather than the account: joining for somebody
 * not in, Open for a member — or for somebody who joined while the switch is
 * off, whose points stay theirs. Nothing for anybody else while it is off.
 */
@Composable
private fun AffiliateCard(go: Go) {
    val app = LocalApp.current
    val joined = app.memberCode?.joined == true
    if (!joined && !app.isOn("affiliates")) return
    // The iPhone's navy card: a megaphone, what the programme is, and Join or Open.
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brand.navyFill).clickable { go.affiliate() }
            .semantics { role = androidx.compose.ui.semantics.Role.Button }.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
            AccountGlyphMark(AccountGlyph.Megaphone, 22.dp, androidx.compose.ui.graphics.Color(0xFFFFAB85))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(app.t("affiliate.section"), style = inter(16.sp, 700, androidx.compose.ui.graphics.Color.White))
            Text(app.t(if (joined) "affiliate.promoMemberBody" else "affiliate.promoBody"), style = inter(13.sp, 400, androidx.compose.ui.graphics.Color(0xFFD6DEEA)))
        }
        Text(
            app.t(if (joined) "affiliate.promoOpen" else "affiliate.promoJoin"),
            style = inter(13.sp, 700, Brand.deepNavy),
            modifier = Modifier.clip(RoundedCornerShape(50)).background(androidx.compose.ui.graphics.Color.White).padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

/**
 * The seller portal's door, the iPhone's `SellerEntryCard`: somebody who runs
 * a store is named it and taken to the portal, which has its own way back;
 * NetLet's own people are taken there too; anybody else is offered Sell with
 * us, the application. The server decides who (`inventory.me`).
 */
@Composable
private fun SellerCard(go: Go) {
    val app = LocalApp.current
    val seller = app.seller ?: return
    if (seller.kind == "courier") return
    if (!seller.inPortal) {
        Row(
            Panel.clickable { go.sell() }.semantics { role = androidx.compose.ui.semantics.Role.Button },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(app.t("seller.becomeTitle"), style = inter(16.sp, 700, Brand.navy))
                Text(app.t("seller.becomeBody"), style = inter(13.sp, 400, Brand.muted))
            }
            ChevronGlyph(12.dp, Brand.muted)
        }
        return
    }
    var store by remember(seller.vendorId) { mutableStateOf<String?>(null) }
    LaunchedEffect(seller.vendorId) {
        if (seller.ownVendor != null) store = runCatching { app.client.call(com.netlet.marketplace.net.PortalApi.myStore) }.getOrNull()
            ?.let { own -> if (app.language.isRightToLeft) own.nameAr?.takeIf { it.isNotBlank() } ?: own.name else own.name }
    }
    Row(
        Panel.clickable { go.portal() }.semantics { role = androidx.compose.ui.semantics.Role.Button },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(app.t("seller.cardTitle"), style = inter(16.sp, 700, Brand.navy))
            Text(app.t("seller.cardBody", "store" to (store?.let { "\u2068$it\u2069" } ?: app.t("account.sellerPlatform"))), style = inter(13.sp, 400, Brand.muted))
        }
        Text(
            app.t("seller.open"),
            style = inter(13.sp, 700, androidx.compose.ui.graphics.Color.White),
            modifier = Modifier.clip(RoundedCornerShape(50)).background(Brand.navyFill).padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

/**
 * What the shop owes a shopper to read (the iPhone's "Help and information"
 * card): what happens to a return, the terms and the privacy policy — for a
 * guest too, who has no other way to them.
 */
@Composable
private fun HelpAndInformation(go: Go) {
    val app = LocalApp.current
    Column(Panel) {
        Text(app.t("ios.account.moreTitle"), style = inter(15.sp, 700, Brand.navy), modifier = Modifier.padding(bottom = 4.dp).semantics { heading() })
        AccountRow(app.t("footer.helpCentre")) { go.helpCentre() }
        if (app.isOn("articles")) AccountRow(app.t("guides.title")) { go.guides() }
        AccountRow(app.t("ios.tutorial.open")) { app.tutorialShowing = true }
        AccountRow(app.t("footer.terms")) { go.legal("terms") }
        AccountRow(app.t("footer.privacy"), last = true) { go.legal("privacy") }
    }
}

/** One row of the account's card: its name, what is waiting, and a chevron that turns with the page. */
@Composable
private fun AccountRow(label: String, count: String? = null, last: Boolean = false, note: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().tilePress(RoundedCornerShape(12.dp), onClick = onClick).padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (note == null) {
            Text(label, style = inter(16.sp, 600, Brand.ink), modifier = Modifier.weight(1f))
        } else {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(label, style = inter(16.sp, 600, Brand.ink))
                Text(note, style = inter(13.sp, 400, Brand.muted))
            }
        }
        count?.let { Text(it, style = inter(13.sp, 600, Brand.navy), modifier = Modifier.padding(horizontal = 8.dp)) }
        ChevronGlyph(12.dp, Brand.muted)
    }
    if (!last) Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
}

/**
 * The account searched — the iPhone's `AccountSearchResults`: every place
 * answering the words (`AccountSearch`, over the exported `ACCOUNT_PLACES`),
 * each a row opening it and saying which page it is on; the language and the
 * currency, the seller's door and signing out are drawn as the page draws
 * them, each doing its work in place. Places this app has no page for (the
 * saved cards, storage, haptics, the country) are left out before matching, so
 * nothing found is said truthfully, with no shop-wide search: the shop does
 * not sell a password.
 */
@Composable
private fun AccountSearchResults(term: String, go: Go, signOut: () -> Unit, has: (String) -> Boolean) {
    val app = LocalApp.current
    val opens: Map<String, () -> Unit> = mapOf(
        "orders" to go::orders, "returns" to go::returns, "saved" to { go.saved() }, "wishlists" to { go.saved(wishlists = true) },
        "frequent" to go::frequent, "wallet" to go::wallet, "points" to go::wallet, "notifications" to go::notices,
        "profile" to go::profileDetails, "name" to go::profileDetails, "email" to go::profileDetails, "phone" to go::profileDetails,
        "password" to go::profileDetails, "about" to go::profileDetails, "photo" to go::profileDetails, "deleteAccount" to go::profileDetails,
        "addresses" to go::addresses, "offers" to go::priceRequests, "subscriptions" to go::subscriptions, "auto-purchase" to go::autoPurchases,
        "preferences" to go::preferences, "noticeSettings" to go::preferences, "history" to go::history, "help" to go::helpCentre,
        "affiliate" to go::affiliate, "cards" to go::payments, "storage" to go::preferences, "haptics" to go::preferences,
    )
    val drawnInPlace = setOf("country", "currency", "language", "selling", "signOut")
    val places = app.reference.rules.account.accountPlaces.filter { it.id in opens || it.id in drawnInPlace }
    val found = com.netlet.marketplace.model.AccountSearch.matching(app.reference.search, term, places, has) { key, language -> app.tIn(language, key) }
    val rows = found.filter { it.id in opens }
    if (found.isEmpty()) com.netlet.marketplace.ui.components.PageSearchMissed(term.trim(), go, shopWide = false)
    if (rows.isNotEmpty()) {
        Column(Panel.semantics { contentDescription = app.t("account.searchFound") }) {
            rows.forEachIndexed { index, place ->
                AccountRow(
                    app.t(place.label),
                    note = place.within?.let { app.t("search.within", "place" to app.t(it)) },
                    last = index == rows.lastIndex,
                ) { opens[place.id]?.invoke() }
            }
        }
    }
    if (found.any { it.id in setOf("country", "currency", "language") }) QuickSettingsCard()
    if (found.any { it.id == "selling" }) SellerCard(go)
    if (found.any { it.id == "signOut" }) {
        Row(Panel.clickable(onClick = signOut)) {
            Text(app.t("header.signOut"), style = inter(16.sp, 600, Brand.danger))
        }
    }
}

private val Panel: Modifier
    get() = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brand.surface).border(1.dp, Brand.cardLine, RoundedCornerShape(18.dp)).padding(16.dp)

@Composable
fun LanguageCard(modifier: Modifier = Modifier) {
    val app = LocalApp.current
    Row(modifier.then(Panel), verticalAlignment = Alignment.CenterVertically) {
        Text(app.t("header.changeLanguage"), style = inter(15.sp, 500, Brand.ink), modifier = Modifier.weight(1f))
        OutlineButton(app.t("header.language")) { app.choose(app.language.other) }
    }
}

/**
 * The currency prices are read in, on the owner's word: the dinar, the US
 * dollar, the pound, the euro and the Gulf's, each named by the phone in the
 * page's language — the web's `CurrencySelect`, the iPhone's `CurrencyRow`.
 * The row is its name and the choice alone; the credit the rates' feed asks
 * for heads the list the choice opens.
 */
@Composable
fun CurrencyCard(modifier: Modifier = Modifier) {
    val app = LocalApp.current
    var open by remember { mutableStateOf(false) }
    val table = app.reference.currency
    Row(modifier.then(Panel), verticalAlignment = Alignment.CenterVertically) {
        Text(app.t("currency.title"), style = inter(15.sp, 500, Brand.ink), modifier = Modifier.weight(1f))
        Box {
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(Brand.tint).clickable { open = true }
                    .semantics { contentDescription = app.t("currency.title") + ", " + CurrencyTable.name(app.currency, app.language) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("\u2066${app.currency}\u2069", style = inter(15.sp, 600, Brand.ink))
                Text(" ▾", style = inter(12.sp, 600, Brand.muted))
            }
            DropdownMenu(open, onDismissRequest = { open = false }, containerColor = Brand.surface) {
                Text(
                    app.t("currency.source"),
                    style = inter(12.sp, 400, Brand.muted),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).widthIn(max = 280.dp),
                )
                for (code in table.currencies) {
                    val chosen = code == app.currency
                    DropdownMenuItem(
                        text = { Text(CurrencyTable.name(code, app.language), style = inter(15.sp, if (chosen) 700 else 400, Brand.ink)) },
                        trailingIcon = if (chosen) ({ Text("✓", style = inter(15.sp, 700, Brand.navy)) }) else null,
                        onClick = { open = false; app.chooseCurrency(code) },
                        modifier = Modifier.semantics { selected = chosen },
                    )
                }
            }
        }
    }
}

/** A date as the shop writes it, on Kuwait's clock (UTC+3) whoever is reading. */
fun shopDate(iso: String, language: com.netlet.marketplace.core.Language): String = runCatching {
    val instant = OffsetDateTime.parse(iso).withOffsetSameInstant(ZoneOffset.ofHours(3))
    DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(Locale.forLanguageTag(if (language.isRightToLeft) "ar-KW-u-nu-latn" else "en-GB")).format(instant)
}.getOrElse { iso.take(10) }

/** A moment as the shop writes it, a day and a time on Kuwait's clock (UTC+3) — the iPhone's `OrderWording.dateTime`. */
fun shopDateTime(iso: String, language: com.netlet.marketplace.core.Language): String = runCatching {
    val instant = OffsetDateTime.parse(iso).withOffsetSameInstant(ZoneOffset.ofHours(3))
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .withLocale(Locale.forLanguageTag(if (language.isRightToLeft) "ar-KW-u-nu-latn" else "en-GB")).format(instant)
}.getOrElse { iso.take(16).replace('T', ' ') }

/** A Kuwaiti day the server keeps as "2026-12-10" (a standing order's next run), written as the shop writes a date. */
fun shopDay(day: String, language: com.netlet.marketplace.core.Language): String = runCatching {
    val date = java.time.LocalDate.parse(day.take(10))
    DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(Locale.forLanguageTag(if (language.isRightToLeft) "ar-KW-u-nu-latn" else "en-GB")).format(date)
}.getOrElse { day }

/** A month the report groups by ("2026-10", in UTC), said by its name and year. */
fun shopMonth(month: String, language: com.netlet.marketplace.core.Language): String = runCatching {
    val date = java.time.YearMonth.parse(month.take(7))
    DateTimeFormatter.ofPattern("LLLL yyyy").withLocale(Locale.forLanguageTag(if (language.isRightToLeft) "ar-KW-u-nu-latn" else "en-GB")).format(date)
}.getOrElse { month }

/** Where an order is, in the shop's words (`orderProgress`). */
fun progressWords(app: com.netlet.marketplace.app.AppModel, progress: OrderProgress): String = when (progress.kind) {
    "cancelled" -> app.t("orders.progressCancelled")
    "returned" -> app.t("orders.progressReturned")
    "delivered" -> progress.at?.let { app.t("orders.progressDeliveredOn", "date" to shopDate(it, app.language)) } ?: app.t("orders.progressDelivered")
    "partlyDelivered" -> app.t("orders.progressPartly", "delivered" to (progress.delivered ?: 0), "of" to (progress.of ?: 0))
    "onTheWay" -> app.t("orders.progressOnTheWay")
    "preparing" -> app.t("orders.progressPreparing")
    else -> app.t(if (progress.preordered) "orders.progressPreordered" else "orders.progressReceived")
}

/** One order: where each item is, what it came to, where it goes and how it is paid. */
@Composable
fun OrderScreen(go: Go, reference: String) {
    val app = LocalApp.current
    var state by remember(reference, app.language) { mutableStateOf<LoadState<OrderDetail?>>(LoadState.Loading) }
    var returning by remember { mutableStateOf<com.netlet.marketplace.model.OrderLine?>(null) }
    var reviewing by remember { mutableStateOf<com.netlet.marketplace.model.OrderLine?>(null) }
    var claiming by remember { mutableStateOf<com.netlet.marketplace.model.OrderLine?>(null) }
    var paying by remember { mutableStateOf(false) }
    var tracking by remember { mutableStateOf<com.netlet.marketplace.model.OrderSteps.Parcel?>(null) }
    // Edit order: the circles are out only while editing, and the bar offers what the chosen items allow.
    var editing by remember(reference) { mutableStateOf(false) }
    var chosen by remember(reference) { mutableStateOf(setOf<Int>()) }
    var editSheet by remember { mutableStateOf<EditSheet?>(null) }
    var askingCancel by remember { mutableStateOf(false) }
    var rebuying by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    suspend fun load() {
        state = try { LoadState.Loaded(app.client.call(AccountApi.order, AccountApi.Reference(reference))) } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(reference, app.language) { load() }
    val shownDetail = (state as? LoadState.Loaded)?.data
    val offers = shownDetail?.let {
        com.netlet.marketplace.model.OrderSelection.offers(it, chosen, app.isOn("returns"), app.reference.rules.orders.openReturnStatuses)
    }.orEmpty()

    /** What was done takes the choice with it; closing a sheet keeps it. */
    fun finished() {
        editSheet = null
        chosen = emptySet()
        scope.launch { load() }
    }

    fun run(detail: OrderDetail, offer: com.netlet.marketplace.model.OrderSelection.Offer) {
        val ids = offer.lineIds
        val first = detail.lines.firstOrNull { it.id == ids.firstOrNull() }
        when (offer.action) {
            com.netlet.marketplace.model.OrderSelection.Action.VIEW -> first?.productHandle?.let { go.product(it) }
            com.netlet.marketplace.model.OrderSelection.Action.RETURN -> returning = first
            com.netlet.marketplace.model.OrderSelection.Action.REFUND -> editSheet = EditSheet.Refund(ids)
            com.netlet.marketplace.model.OrderSelection.Action.WARRANTY -> claiming = first
            com.netlet.marketplace.model.OrderSelection.Action.QUANTITY -> editSheet = EditSheet.Modify(ids, remove = false)
            com.netlet.marketplace.model.OrderSelection.Action.CANCEL_ITEMS -> editSheet = EditSheet.Modify(ids, remove = true)
            com.netlet.marketplace.model.OrderSelection.Action.MODIFY -> editSheet = EditSheet.Modify(null, remove = false)
            com.netlet.marketplace.model.OrderSelection.Action.ADDRESS -> editSheet = EditSheet.Address
            com.netlet.marketplace.model.OrderSelection.Action.CANCEL_ORDER -> askingCancel = true
            com.netlet.marketplace.model.OrderSelection.Action.HELP -> editSheet = EditSheet.Help(chosen.singleOrNull())
            com.netlet.marketplace.model.OrderSelection.Action.RATE -> {
                val pick = com.netlet.marketplace.model.OrderSelection.firstToRate(detail.lines.map { it.id to (it.review != null) }, ids)
                reviewing = detail.lines.firstOrNull { it.id == pick }
            }
            com.netlet.marketplace.model.OrderSelection.Action.BUY_AGAIN -> {
                // One at a time: a second press while they are still going would put each in twice.
                if (rebuying) return
                rebuying = true
                scope.launch {
                    val lines = detail.lines.filter { it.id in ids && it.variantId != null }
                    var added = 0
                    for (line in lines) if (app.cart.add(line.variantId.toString(), line.quantity).isSuccess) added += 1
                    rebuying = false
                    if (added == 0) {
                        app.toast(app.t("orders.buyAgainNone"))
                        return@launch
                    }
                    chosen = chosen - ids.toSet()
                    var said = app.t("orders.buyAgainDone", "count" to added)
                    if (added < ids.size) said += "\n" + app.t("orders.buyAgainSomeLeft")
                    app.toast(said)
                }
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
    Column(
        Modifier.fillMaxSize().background(Brand.ground).verticalScroll(rememberScrollState()).statusBarsPadding()
            .padding(start = 16.dp, end = 16.dp, bottom = TAB_BAR_ROOM),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            BackChevron { go.back() }
            Spacer(Modifier.width(12.dp))
            Text(reference, style = inter(20.sp, 700, Brand.ink), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            (state as? LoadState.Loaded)?.data?.let { detail ->
                Spacer(Modifier.width(8.dp))
                ReceiptButton(detail)
            }
        }
        when (val current = state) {
            is LoadState.Loaded -> {
                val detail = current.data
                if (detail == null) {
                    Text(app.t("ios.error.notFound"), style = inter(16.sp, 600, Brand.ink))
                } else {
                    Text(app.t("orders.orderedOn", "date" to shopDate(detail.order.placedAt, app.language)), style = inter(14.sp, 400, Brand.muted))
                    // Paid online (0086), how the whole order is paid and the one place it is
                    // changed, and the code the driver scans at the door while a parcel is on its way.
                    detail.paymentChange.paidOnline?.let { PaidOnlineNote(it) }
                    if (detail.paymentChange.open) OrderPaymentLine { paying = true }
                    detail.handover?.let { handover ->
                        HandoverCard(handover, paidOnline = detail.paymentChange.paidOnline != null, owed = detail.owedNow ?: detail.order.grandTotal)
                    }
                    detail.steps?.takeIf { !it.cancelled }?.parcels?.forEach { ParcelTrack(it) }
                    EditOrderRow(
                        detail, editing, chosen,
                        onEdit = {
                            if (editing) chosen = emptySet()
                            editing = !editing
                        },
                        onChooseAll = { on -> chosen = if (on) detail.lines.map { it.id }.toSet() else emptySet() },
                    )
                    Column(Panel, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        for (line in detail.lines) {
                          val picked = line.id in chosen
                          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            // While editing, a press anywhere on the item chooses it or puts it back; the circle is the one control the keyboard and TalkBack meet.
                            Row(verticalAlignment = Alignment.Top) {
                            if (editing) {
                                com.netlet.marketplace.ui.components.ChoiceCircle(
                                    if (picked) com.netlet.marketplace.ui.components.Chosen.ALL else com.netlet.marketplace.ui.components.Chosen.NONE,
                                    app.t("select.item", "name" to line.productTitle),
                                ) { on -> chosen = if (on) chosen + line.id else chosen - line.id }
                            }
                            Row(
                                Modifier.weight(1f).let { m ->
                                    if (!editing) m else m.clip(RoundedCornerShape(14.dp)).background(if (picked) Brand.navy.copy(alpha = 0.05f) else androidx.compose.ui.graphics.Color.Transparent)
                                        .clickable { chosen = if (picked) chosen - line.id else chosen + line.id }
                                        .clearAndSetSemantics { }
                                },
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                RemotePhoto(line.photo, null, Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)).let { m -> if (editing) m else line.productHandle?.let { h -> m.clickable { go.product(h) } } ?: m })
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(line.productTitle, style = inter(14.sp, 500, Brand.ink), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    line.variantLabel?.let { Text(it, style = inter(12.sp, 400, Brand.muted)) }
                                    Text("${line.quantity} × ${app.money(line.unitPrice)}", style = inter(13.sp, 400, Brand.body))
                                    // The review keeps only where it stands here: its stars and Edit are the band's.
                                    line.review?.let { ReviewStatePill(it.state) }
                                }
                                Text(app.money(line.lineTotal), style = inter(14.sp, 700, Brand.ink))
                            }
                            }
                            ItemStatusBand(
                                line, detail.steps,
                                onTrack = { tracking = com.netlet.marketplace.model.ItemJourney.parcelOf(detail.steps, line.id) },
                                onRate = { reviewing = line },
                            )
                            LineReturnWindow(line)
                            LineReturnStatus(detail, line) { scope.launch { load() } }
                          }
                        }
                        // How to start a return names Edit order first: there is no circle until it is pressed.
                        Text(
                            app.t(if (app.isOn("returns")) "returns.howTo" else "returns.howToPaused", "days" to detail.windowDays),
                            style = inter(12.sp, 400, Brand.muted),
                        )
                        if (detail.lines.any { it.fulfilment == "cancelled" }) Text(app.t("orders.cancelledNotCharged"), style = inter(12.sp, 400, Brand.muted))
                    }
                    Column(Panel, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        // The till's sum in its own order, as the receipt prints it (`receiptRows`).
                        ReceiptRules.rows(detail.order.receiptFigures, detail.tax).forEach { row ->
                            val label = when (row.kind) {
                                ReceiptRules.RowKind.SUBTOTAL -> app.t("cart.subtotal")
                                ReceiptRules.RowKind.DELIVERY -> app.t("cart.delivery")
                                ReceiptRules.RowKind.TOTAL -> app.t("cart.total")
                                ReceiptRules.RowKind.TAX -> app.t("receipt.tax", "rate" to com.netlet.marketplace.model.InvoiceWording.rateLabel(row.params["rate"] ?: "0"))
                                else -> app.t(OrderReceiptPdf.rowWord(row.kind), *row.params.map { it.key to it.value }.toTypedArray())
                            }
                            val value = when {
                                row.free -> app.t("cart.deliveryFree")
                                row.minus -> "−" + app.money(row.amount)
                                else -> app.money(row.amount)
                            }
                            SumRow(label, value, bold = row.strong)
                        }
                        if (detail.order.paymentMethod == "cod" && !detail.paymentChange.open) Text(app.t("orders.payOnDelivery"), style = inter(13.sp, 500, Brand.body))
                    }
                    detail.order.addressLine?.let { line ->
                        Column(Panel, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            detail.order.contactName?.let { Text(it, style = inter(15.sp, 600, Brand.ink)) }
                            Text(line, style = inter(14.sp, 400, Brand.body))
                            detail.order.contactPhone?.takeIf { it.isNotBlank() }?.let { Text(displayNumber(it), style = inter(14.sp, 400, Brand.body)) }
                        }
                    }
                    WarrantyClaimsList(detail) { scope.launch { load() } }
                    // Each parcel that arrived, rated and reported for damage (the iPhone's `ParcelCareSection`).
                    ParcelCareSection(reference, detail) { scope.launch { load() } }
                    if (detail.documents.isNotEmpty()) OrderDocumentsList(detail.documents) { go.invoice(it) }
                    // Following the driver while a parcel is on the road (the iPhone's `TrackingPanel`).
                    if (detail.lines.any { it.fulfilment == "shipped" }) TrackingPanel(reference)
                    // Following it on the lock screen, where the phone keeps NetLet's notifications out.
                    LiveOrderAsk(detail)
                    reviewing?.let { line ->
                        ReviewSheet(line, onClose = { reviewing = null }) {
                            reviewing = null
                            scope.launch { load() }
                        }
                    }
                    returning?.let { line ->
                        ReturnSheet(reference, line, onClose = { returning = null }) {
                            returning = null
                            scope.launch { load() }
                        }
                    }
                    tracking?.let { parcel -> TrackItemSheet(reference, parcel) { tracking = null } }
                    if (paying) {
                        OrderPaymentSheet(reference, detail, onClose = { paying = false }) { scope.launch { load() } }
                    }
                    claiming?.let { line ->
                        WarrantySheet(reference, line, onClose = { claiming = null }) {
                            claiming = null
                            chosen = emptySet()
                            scope.launch { load() }
                        }
                    }
                    when (val open = editSheet) {
                        is EditSheet.Modify -> OrderModifySheet(reference, detail, open.lineIds, open.remove, onClose = { editSheet = null }, onDone = { finished() })
                        EditSheet.Address -> OrderAddressSheet(reference, detail, go, onClose = { editSheet = null }, onDone = { finished() })
                        is EditSheet.Refund -> RefundSheet(
                            reference, detail.lines.filter { detail.mayAskReturn(it, app.reference.rules.orders.openReturnStatuses) }, open.lineIds,
                            onClose = { editSheet = null }, onDone = { finished() },
                        )
                        is EditSheet.Help -> OrderHelpSheet(reference, open.lineId, go) {
                            editSheet = null
                            scope.launch { load() }
                        }
                        null -> Unit
                    }
                    if (askingCancel) CancelOrderDialog(reference, onDismiss = { askingCancel = false }) {
                        askingCancel = false
                        chosen = emptySet()
                        scope.launch { load() }
                    }
                    // Room under the last card while the bar of the chosen items is up.
                    if (chosen.isNotEmpty()) ChosenBarRoom(offers.size)
                }
            }
            is LoadState.Failed -> LoadFailed(current.error) { scope.launch { load() } }
            else -> Skeleton(Modifier.fillMaxWidth().height(220.dp))
        }
    }
        if (shownDetail != null && chosen.isNotEmpty()) {
            ChosenItemsBar(
                offers, chosen.size,
                onClose = {
                    chosen = emptySet()
                    editing = false
                },
                run = { run(shownDetail, it) },
                modifier = Modifier.align(Alignment.BottomCenter).ridesTabBar(com.netlet.marketplace.ui.LocalTabBarSlide.current).navigationBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = 80.dp),
            )
        }
    }
}

/** What the bar of the chosen items has open over the order. */
sealed interface EditSheet {
    data class Modify(val lineIds: List<Int>?, val remove: Boolean) : EditSheet
    data object Address : EditSheet
    data class Refund(val lineIds: List<Int>) : EditSheet
    data class Help(val lineId: Int?) : EditSheet
}


@Composable
fun SumRow(label: String, value: String, bold: Boolean = false, good: Boolean = false) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, style = inter(if (bold) 17.sp else 14.sp, if (bold) 700 else 400, Brand.body), modifier = Modifier.weight(1f))
        // A saving is said in green, as the iPhone's summary says it.
        Text(value, style = inter(if (bold) 17.sp else 14.sp, if (bold) 700 else 500, if (good) Brand.success else Brand.ink))
    }
}

/**
 * "Download receipt (PDF)" at the order's top, beside its number — the web's
 * `OrderReceipt` pill and the iPhone's round button: a drawn PDF file and
 * "Receipt", made on the phone and handed to the share sheet, where Save to
 * Files, print and send are. "Making the receipt…" while it is drawn; the
 * press does nothing twice at once.
 */
@Composable
fun ReceiptButton(detail: OrderDetail) {
    val app = LocalApp.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var making by remember { mutableStateOf(false) }
    val name = app.t(if (making) "receipt.making" else "receipt.download")
    Row(
        Modifier.clip(RoundedCornerShape(999.dp)).background(Brand.surface)
            .border(1.dp, Brand.cardLine, RoundedCornerShape(999.dp))
            .clickable(enabled = !making) {
                making = true
                scope.launch {
                    val words = OrderReceiptPdf.words(app, detail)
                    val bytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { OrderReceiptPdf.write(words, app.language) }
                    making = false
                    if (bytes == null || !com.netlet.marketplace.ui.components.shareBytes(context, app.t("receipt.download"), words.fileName, "application/pdf", bytes)) {
                        app.toast(app.t("receipt.failed"))
                    }
                }
            }
            .semantics(mergeDescendants = true) { contentDescription = name; role = androidx.compose.ui.semantics.Role.Button }
            .padding(start = 8.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        com.netlet.marketplace.ui.components.PdfFileMark(app.t("receipt.pdf"), height = 26.dp)
        Text(app.t(if (making) "receipt.preparing" else "receipt.button"), style = inter(13.sp, 600, Brand.navy), maxLines = 1)
    }
}
