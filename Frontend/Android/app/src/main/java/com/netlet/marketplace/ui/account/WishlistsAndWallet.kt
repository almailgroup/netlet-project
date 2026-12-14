package com.netlet.marketplace.ui.account

import com.netlet.marketplace.ui.components.ChevronGlyph
import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.NoticeChannels
import com.netlet.marketplace.model.NoticePreference
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.model.Rewards
import com.netlet.marketplace.model.WishlistDetail
import com.netlet.marketplace.model.WishlistSummary
import com.netlet.marketplace.net.MoreAccountApi
import com.netlet.marketplace.net.WishApi
import com.netlet.marketplace.ui.BackChevron
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.TAB_BAR_ROOM
import com.netlet.marketplace.ui.Tab
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch
import java.util.Locale


private suspend fun <T> read(call: suspend () -> T): LoadState<T> = try {
    LoadState.Loaded(call())
} catch (failure: Throwable) {
    if (failure is kotlinx.coroutines.CancellationException) throw failure
    LoadState.Failed(failure.asApiError())
}

@Composable
private fun Top(title: String, go: Go, note: String? = null) {
    Column(Modifier.statusBarsPadding().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackChevron { go.back() }
            Spacer(Modifier.width(12.dp))
            Text(title, style = inter(22.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
        }
        note?.let { Text(it, style = inter(14.sp, 400, Brand.body)) }
    }
}

/**
 * A points entry's figure with its sign, read left to right on either page:
 * isolated, or the Arabic page drew "+899" as "899+".
 */
fun signedPoints(points: Int): String = "\u2066" + (if (points > 0) "+" else "−") + countText(kotlin.math.abs(points)) + "\u2069"

/** A count in Latin digits, grouped, on either page (the web's `formatCount`). */
fun countText(value: Int): String = String.format(Locale.US, "%,d", value)

/** The Wishlists tab of Saved items: the public lists, then the private, each opening its page. */
@Composable
fun WishlistsTab(go: Go) {
    val app = LocalApp.current
    if (app.session.user == null) {
        Column(Card, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(app.t("wish.guestTitle"), style = inter(18.sp, 700, Brand.ink))
            Text(app.t("wish.guestNote"), style = inter(14.sp, 400, Brand.body))
            NavyButton(app.t("header.signIn"), Modifier.fillMaxWidth()) { go.tab(Tab.PROFILE) }
        }
        // Somebody looking for a relative's list looks where their own are — the web's Wishlists tab.
        if (app.isOn("wishlists")) GiftFinderCard(go)
        return
    }
    var state by remember { mutableStateOf<LoadState<List<WishlistSummary>>>(LoadState.Loading) }
    val scope = rememberCoroutineScope()
    suspend fun load() { state = read { app.client.call(WishApi.mine) } }
    LaunchedEffect(app.saved.wished) { load() }
    when (val current = state) {
        is LoadState.Loaded -> Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            for (public in listOf(true, false)) {
                val lists = current.data.filter { it.isPublic == public }
                Column(Card, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(app.t(if (public) "wish.publicGroup" else "wish.privateGroup"), style = inter(17.sp, 700, Brand.ink))
                    Text(app.t(if (public) "wish.publicGroupNote" else "wish.privateGroupNote"), style = inter(13.sp, 400, Brand.body))
                    if (lists.isEmpty()) Text(app.t(if (public) "wish.noPublic" else "wish.noPrivate"), style = inter(14.sp, 400, Brand.muted), modifier = Modifier.padding(top = 6.dp))
                    for (list in lists) {
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { go.wishlist(list.id) }.padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(list.title, style = inter(16.sp, 600, Brand.navy))
                                Text(if (list.itemCount == 1) app.t("wish.itemCountOne") else app.t("wish.itemCount", "count" to list.itemCount), style = inter(13.sp, 400, Brand.muted))
                            }
                            ChevronGlyph(12.dp, Brand.muted)
                        }
                    }
                }
            }
        }
        is LoadState.Failed -> LoadFailed(current.error) { scope.launch { load() } }
        else -> Skeleton(Modifier.fillMaxWidth().height(160.dp))
    }
    if (app.isOn("wishlists")) GiftFinderCard(go)
}

/** Finding a relative's or a friend's list, under the shopper's own: its heading, then the finder. */
@Composable
private fun GiftFinderCard(go: Go) {
    val app = LocalApp.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(app.t("gift.title"), style = inter(19.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
        Text(app.t("gift.intro"), style = inter(13.sp, 400, Brand.body))
        GiftFinder(go)
    }
}

/** One of the shopper's lists: what is on it, each read back by id, each able to come off after a question. */
@Composable
fun WishlistScreen(go: Go, id: Int) {
    val app = LocalApp.current
    var state by remember { mutableStateOf<LoadState<Pair<WishlistDetail, List<Product>>>>(LoadState.Loading) }
    var removing by remember { mutableStateOf<Pair<WishlistDetail.Item, String>?>(null) }
    val scope = rememberCoroutineScope()
    suspend fun load() {
        state = read {
            val detail = app.client.call(WishApi.get, WishApi.ListId(id))
            val ids = detail.items.map { it.productId }
            detail to if (ids.isEmpty()) emptyList() else app.client.call(MoreAccountApi.productsByIds, MoreAccountApi.Ids(ids, app.language.code))
        }
    }
    LaunchedEffect(id, app.language) { load() }
    LazyColumn(
        Modifier.fillMaxSize().background(Brand.ground),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = TAB_BAR_ROOM),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when (val current = state) {
            is LoadState.Loaded -> {
                val (detail, products) = current.data
                item { Top(detail.list.title, go, note = app.t(if (detail.list.visibility == "public") "wish.publicNote" else "wish.privateNote")) }
                if (detail.items.isEmpty()) item { Text(app.t("wish.listEmpty"), style = inter(15.sp, 400, Brand.body), modifier = Card) }
                items(detail.items, key = { it.id }) { entry ->
                    val product = products.firstOrNull { it.id == entry.productId }
                    val name = product?.title ?: app.t("saved.unavailableOne")
                    Row(Card, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        RemotePhoto(
                            product?.images?.firstOrNull()?.url, null,
                            Modifier.size(76.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, Brand.cardLine, RoundedCornerShape(12.dp))
                                .clickable(enabled = product != null) { product?.let { go.product(it.handle) } },
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(name, style = inter(15.sp, 600, Brand.ink), maxLines = 2)
                            product?.let { Text(app.price(it.priceRange.min), style = inter(15.sp, 700, Brand.ink)) }
                            entry.note?.let { Text(it, style = inter(13.sp, 400, Brand.body)) }
                            TextButton({ removing = entry to name }, contentPadding = PaddingValues(0.dp)) {
                                Text(app.t("wish.removeConfirm"), style = inter(14.sp, 600, Brand.danger))
                            }
                        }
                    }
                }
            }
            is LoadState.Failed -> {
                item { Top(app.t("saved.tabWishlists"), go) }
                item { LoadFailed(current.error) { scope.launch { load() } } }
            }
            else -> {
                item { Top(app.t("saved.tabWishlists"), go) }
                items(3) { Skeleton(Modifier.fillMaxWidth().height(110.dp)) }
            }
        }
    }
    removing?.let { (entry, name) ->
        val list = state.value?.first?.list?.title.orEmpty()
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(app.t("wish.removeAsk"), style = inter(18.sp, 700, Brand.ink)) },
            text = { Text(app.t("wish.removeAskBody", "name" to name, "list" to list), style = inter(15.sp, 400, Brand.body)) },
            confirmButton = {
                TextButton({
                    removing = null
                    scope.launch {
                        try {
                            app.client.call(WishApi.removeItem, WishApi.ListItemId(id, entry.id))
                            app.toast(app.t("wish.removed"))
                            app.saved.rereadWished()
                            load()
                        } catch (failure: Throwable) {
                            if (failure is kotlinx.coroutines.CancellationException) throw failure
                            app.toast(app.t(failure.asApiError().sayKey))
                        }
                    }
                }) { Text(app.t("wish.removeConfirm"), style = inter(15.sp, 600, Brand.danger)) }
            },
            dismissButton = { TextButton({ removing = null }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
            containerColor = Brand.surface,
        )
    }
}

/** The points coin: an amber face, a darker edge and NetLet's N in navy, drawn the same way round in either language. */
@Composable
fun PointsCoin(size: androidx.compose.ui.unit.Dp = 28.dp) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            drawCircle(Color(0xFFD9822B))
            drawCircle(Color(0xFFF7B32B), radius = this.size.minDimension * 0.44f)
            drawCircle(Color(0xFFE29A2C), radius = this.size.minDimension * 0.34f, style = androidx.compose.ui.graphics.drawscope.Stroke(width = this.size.minDimension * 0.04f))
        }
        Text("N", style = inter((size.value * 0.42f).sp, 800, Brand.navy))
    }
}

/** The key a points entry's reason is said by — the web's `REASON_LABEL` (`AccountWallet.tsx`), word for word. */
val REASON_LABEL = mapOf(
    "referrer_bonus" to "rewards.reasonReferrerBonus",
    "referred_welcome" to "rewards.reasonReferredWelcome",
    "spent_on_order" to "rewards.reasonSpentOnOrder",
    "cashed_out" to "rewards.reasonCashedOut",
    "membership_bought" to "rewards.reasonMembership",
    "admin_adjustment" to "rewards.reasonAdminAdjustment",
    "order_cancelled" to "rewards.reasonOrderCancelled",
    "order_changed" to "rewards.reasonOrderChanged",
    "product_referral" to "rewards.reasonProductReferral",
    "invite_commission" to "rewards.reasonInviteCommission",
    "product_referral_reversal" to "rewards.reasonProductReferralReversal",
    "invite_commission_reversal" to "rewards.reasonInviteCommissionReversal",
)

/** A reason the table does not name is said as NetLet's own adjustment, never as its code. */
fun reasonKey(reason: String): String = REASON_LABEL[reason] ?: "rewards.reasonAdminAdjustment"

/** The Wallet: the NetLet points, what they are worth, turning them into money, and their history. */
@Composable
fun WalletScreen(go: Go) {
    val app = LocalApp.current
    var state by remember { mutableStateOf<LoadState<Rewards>>(LoadState.Loading) }
    val scope = rememberCoroutineScope()
    suspend fun load() { state = read { app.client.call(WishApi.rewards) } }
    LaunchedEffect(Unit) { load() }
    Column(
        Modifier.fillMaxSize().background(Brand.ground).verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = TAB_BAR_ROOM),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Top(app.t("account.wallet"), go)
        when (val current = state) {
            is LoadState.Loaded -> {
                val points = current.data
                PointsWallet(points) { load() }
                Text(app.t("rewards.rateNote"), style = inter(13.sp, 400, Brand.muted))
                Text(app.t("rewards.ledger"), style = inter(18.sp, 700, Brand.ink), modifier = Modifier.padding(top = 6.dp).semantics { heading() })
                if (points.entries.isEmpty()) Text(app.t("rewards.empty"), style = inter(14.sp, 400, Brand.body), modifier = Card)
                else Column(Card) {
                    points.entries.forEachIndexed { index, entry ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(app.t(reasonKey(entry.reason)), style = inter(14.sp, 600, Brand.ink))
                                entry.orderReference?.let { Text(app.t("rewards.onOrder", "reference" to it), style = inter(13.sp, 400, Brand.body)) }
                                Text(
                                    entry.availableAt?.let { app.t("rewards.availableFrom", "date" to shopDate(it, app.language)) } ?: shopDate(entry.createdAt, app.language),
                                    style = inter(12.sp, 400, Brand.muted),
                                )
                            }
                            Text(
                                signedPoints(entry.points),
                                style = inter(15.sp, 700, if (entry.points > 0) Brand.success else Brand.danger),
                                textAlign = TextAlign.End,
                            )
                        }
                        if (index < points.entries.lastIndex) Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
                    }
                }
            }
            is LoadState.Failed -> LoadFailed(current.error, title = app.t("account.sectionFailed")) { scope.launch { load() } }
            else -> Skeleton(Modifier.fillMaxWidth().height(180.dp))
        }
    }
}

/**
 * The points as the Wallet and the affiliate page draw them (`PointsWallet`):
 * the balance with the coin on navy, what it is worth spent and converted,
 * what is held and when it frees, and Convert behind its question — the
 * account read again after any answer, since a lost one may have converted them.
 */
@Composable
fun PointsWallet(points: Rewards, reload: suspend () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var converting by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Brand.navy).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(app.t("rewards.yourPoints"), style = inter(15.sp, 600, Color.White.copy(alpha = 0.85f)))
            Row(verticalAlignment = Alignment.CenterVertically) {
                PointsCoin(36.dp)
                Spacer(Modifier.width(10.dp))
                Text(app.t("rewards.balance", "points" to countText(points.balance)), style = inter(28.sp, 800, Color.White))
            }
            Text(app.t("rewards.worthInShop", "value" to app.money(points.spendValue)), style = inter(15.sp, 500, Color.White))
            Text(app.t("rewards.worthInCash", "value" to points.cashOutValue.exact(app.language)), style = inter(14.sp, 400, Color(0xFFFFAB85)))
        }
        Text(app.t("rewards.pointValue", "value" to com.netlet.marketplace.core.Money(1000).exact(app.language)), style = inter(14.sp, 400, Brand.body))
        points.held?.takeIf { it > 0 }?.let { held ->
            Column(Card, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(app.t("rewards.held", "points" to countText(held)), style = inter(14.sp, 500, Brand.ink))
                points.nextRelease?.let { Text(app.t("rewards.nextRelease", "date" to shopDate(it, app.language)), style = inter(13.sp, 400, Brand.body)) }
            }
        }
        if (points.cashOut.ok) NavyButton(app.t("rewards.convert"), Modifier.fillMaxWidth(), enabled = !busy) { converting = true }
        else Text(
            app.t("rewards.cashOutFloor", "minimum" to countText(points.minimumCashOut), "short" to countText(points.cashOut.shortBy ?: (points.minimumCashOut - points.balance).coerceAtLeast(0))),
            style = inter(14.sp, 400, Brand.body),
            modifier = Card,
        )
    }
    if (converting) AlertDialog(
        onDismissRequest = { converting = false },
        title = { Text(app.t("rewards.convertTitle"), style = inter(18.sp, 700, Brand.ink)) },
        text = { Text(app.t("rewards.convertBody", "points" to countText(points.balance), "value" to points.cashOutValue.exact(app.language)), style = inter(15.sp, 400, Brand.body)) },
        confirmButton = {
            TextButton({
                converting = false
                busy = true
                scope.launch {
                    try {
                        app.client.call(WishApi.cashOut)
                        app.toast(app.t("rewards.cashOutRequested"))
                    } catch (failure: Throwable) {
                        if (failure is kotlinx.coroutines.CancellationException) throw failure
                        app.toast(app.t(failure.asApiError().sayKey))
                    } finally {
                        busy = false
                        // Asked again after any failure too: a lost answer may have converted them.
                        reload()
                    }
                }
            }) { Text(app.t("rewards.convert"), style = inter(15.sp, 600, Brand.navy)) }
        },
        dismissButton = { TextButton({ converting = false }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
        containerColor = Brand.surface,
    )
}

/**
 * Preferences: the five groups of notices, each switched by the preference it
 * reads (account and security always on), the email switch where the shop
 * sends email, and this device's language. A switch is drawn only once the
 * shopper's own choices are read — never the defaults over a choice nobody read.
 */
@Composable
fun PreferencesScreen(go: Go) {
    val app = LocalApp.current
    var switches by remember { mutableStateOf<LoadState<List<NoticePreference>>>(LoadState.Loading) }
    var channels by remember { mutableStateOf<NoticeChannels?>(null) }
    var email by remember { mutableStateOf<Boolean?>(null) }
    val scope = rememberCoroutineScope()
    suspend fun load() {
        switches = read { app.client.call(WishApi.noticeSwitches) }
        channels = runCatching { app.client.call(WishApi.channels) }.getOrNull()
        if (channels?.email == true) email = runCatching { app.client.call(WishApi.email) }.getOrNull()
    }
    LaunchedEffect(Unit) { load() }
    val rules = app.reference.rules.account
    Column(
        Modifier.fillMaxSize().background(Brand.ground).verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = TAB_BAR_ROOM),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Top(app.t("account.sectionPreferences"), go)
        Text(app.t("notify.title"), style = inter(18.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
        Text(app.t("notify.intro"), style = inter(14.sp, 400, Brand.body))
        when (val current = switches) {
            is LoadState.Loaded -> Column(Card) {
                rules.noticeCategories.forEachIndexed { index, group ->
                    val preference = group.preference
                    val on = preference?.let { kind -> current.data.firstOrNull { it.kind == kind }?.enabled ?: rules.notificationKinds.firstOrNull { it.kind == kind }?.enabledByDefault ?: true }
                    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(app.t(group.title), style = inter(15.sp, 600, Brand.ink))
                            Text(app.t(group.body), style = inter(13.sp, 400, Brand.body))
                            if (preference == null) Text(app.t("notify.alwaysOn"), style = inter(12.sp, 600, Brand.muted))
                        }
                        if (preference != null && on != null) {
                            Spacer(Modifier.width(12.dp))
                            Switch(
                                checked = on,
                                onCheckedChange = { next ->
                                    switches = LoadState.Loaded(current.data.filterNot { it.kind == preference } + NoticePreference(preference, next))
                                    scope.launch {
                                        try { app.client.call(WishApi.setNoticeSwitch, WishApi.NoticeSwitch(preference, next)) } catch (failure: Throwable) {
                                            if (failure is kotlinx.coroutines.CancellationException) throw failure
                                            switches = LoadState.Loaded(current.data)
                                            app.toast(app.t(failure.asApiError().sayKey))
                                        }
                                    }
                                },
                                colors = SwitchDefaults.colors(checkedTrackColor = Brand.navy),
                            )
                        }
                    }
                    if (index < rules.noticeCategories.lastIndex) Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
                }
            }
            is LoadState.Failed -> LoadFailed(current.error, title = app.t("account.sectionFailed")) { scope.launch { load() } }
            else -> Skeleton(Modifier.fillMaxWidth().height(260.dp))
        }
        if (channels?.email == true) email?.let { allows ->
            Row(Card, verticalAlignment = Alignment.CenterVertically) {
                Text(app.t("notices.email"), style = inter(15.sp, 600, Brand.ink), modifier = Modifier.weight(1f))
                Switch(
                    checked = allows,
                    onCheckedChange = { next ->
                        email = next
                        scope.launch {
                            try { app.client.call(WishApi.setEmail, WishApi.EmailChoice(next)) } catch (failure: Throwable) {
                                if (failure is kotlinx.coroutines.CancellationException) throw failure
                                email = allows
                                app.toast(app.t(failure.asApiError().sayKey))
                            }
                        }
                    },
                    colors = SwitchDefaults.colors(checkedTrackColor = Brand.navy),
                )
            }
        }
        Text(app.t("prefs.thisDevice"), style = inter(18.sp, 700, Brand.ink), modifier = Modifier.padding(top = 6.dp).semantics { heading() })
        LanguageCard()
        CurrencyCard()
        DeviceSettingsCard()
    }
}
