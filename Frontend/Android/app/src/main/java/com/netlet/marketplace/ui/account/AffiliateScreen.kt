package com.netlet.marketplace.ui.account

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.model.AffiliateDashboard
import com.netlet.marketplace.model.AffiliateProductPage
import com.netlet.marketplace.model.Rewards
import com.netlet.marketplace.net.AffiliateApi
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.net.WishApi
import com.netlet.marketplace.ui.BackChevron
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.TAB_BAR_ROOM
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.ShareGlyph
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.components.productLink
import com.netlet.marketplace.ui.components.shareProduct
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/**
 * Affiliate marketing — the web's `AccountAffiliate`, the iPhone's
 * `AffiliateView`: join in one press, share products, earn NetLet points on
 * what sells. Somebody not in sees the join card; a member, how their links
 * are doing, the balance and converting it, the products whose stores pay
 * extra, and their sales one by one.
 */
@Composable
fun AffiliateScreen(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<LoadState<AffiliateDashboard?>>(LoadState.Loading) }
    suspend fun load() {
        state = try { LoadState.Loaded(app.client.call(AffiliateApi.mine)) } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (state is LoadState.Loaded) return
            LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(Unit) { load() }
    Column(
        Modifier.fillMaxSize().background(Brand.ground).verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = TAB_BAR_ROOM),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.statusBarsPadding().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BackChevron { go.back() }
                Spacer(Modifier.width(12.dp))
                Text(app.t("affiliate.section"), style = inter(22.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
            }
            Text(app.t("account.hint.affiliate"), style = inter(14.sp, 400, Brand.muted))
        }
        when (val current = state) {
            is LoadState.Loaded -> {
                val view = current.data
                when {
                    view != null -> MemberPage(view, go)
                    app.isOn("affiliates") -> JoinAffiliates {
                        scope.launch {
                            app.refreshMemberCode()
                            load()
                        }
                    }
                    else -> Text(app.t("affiliate.switchedOff"), style = inter(14.sp, 400, Brand.muted), modifier = Card)
                }
            }
            is LoadState.Failed -> LoadFailed(current.error) { scope.launch { load() } }
            else -> Skeleton(Modifier.fillMaxWidth().height(220.dp))
        }
    }
}

@Composable
private fun MemberPage(view: AffiliateDashboard, go: Go) {
    val app = LocalApp.current
    val days = app.reference.rules.account.productLinkDays
    var rewards by remember { mutableStateOf<Rewards?>(null) }
    suspend fun loadRewards() { rewards = runCatching { app.client.call(WishApi.rewards) }.getOrNull() }
    LaunchedEffect(Unit) { loadRewards() }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Card, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(app.t("affiliate.section"), style = inter(17.sp, 800, Brand.navy), modifier = Modifier.weight(1f))
                Text(
                    app.t(if (view.active) "affiliate.statusActive" else "affiliate.statusSuspended"),
                    style = inter(12.sp, 800, if (view.active) Brand.success else Brand.danger),
                    modifier = Modifier.clip(RoundedCornerShape(50))
                        .background(if (view.active) Brand.successFill else androidx.compose.ui.graphics.Color(0xFFFDECEA))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
            Text(
                "${app.t("affiliate.memberSince", "date" to shopDate(view.joinedAt, app.language))} · ${app.t("affiliate.shownAs", "name" to "⁨${view.displayName}⁩")}",
                style = inter(13.sp, 400, Brand.muted),
            )
            if (view.active) {
                Text(app.t("affiliate.howToShare", "days" to days), style = inter(14.sp, 400, Brand.body))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(app.t("affiliate.yourCode"), style = inter(12.sp, 600, Brand.muted))
                    Text(
                        "⁦${view.code}⁩",
                        style = inter(18.sp, 800, Brand.navy).copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Brand.pearl).padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(50)).background(Brand.tint)
                        .clickable { go.department("all") },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    ShareGlyph(Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(app.t("affiliate.findProducts"), style = inter(14.sp, 700, Brand.navy))
                }
            } else {
                Text(app.t("affiliate.suspendedNote"), style = inter(14.sp, 400, Brand.body))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat(app.t("affiliate.paidOrders"), countText(view.paidOrders), coin = false, Modifier.weight(1f))
            Stat(app.t("affiliate.waitingOrders"), countText(view.waitingOrders), coin = false, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat(app.t("affiliate.pointsEarned"), countText(view.netEarned), coin = true, Modifier.weight(1f))
            Stat(app.t("affiliate.pointsHeld"), countText(view.heldPoints), coin = true, Modifier.weight(1f))
        }
        rewards?.let { PointsWallet(it) { loadRewards() } }
        if (view.active) ProductsPayingExtra(view.code)
        Column(Card, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(app.t("affiliate.salesTitle"), style = inter(15.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
            if (view.sales.isEmpty()) {
                Text(app.t("affiliate.salesEmpty"), style = inter(13.sp, 400, Brand.muted))
            } else view.sales.forEachIndexed { index, sale ->
                Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PointsCoin(22.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            sale.productTitle?.let { "⁨$it⁩" } ?: app.t(if (sale.reversed) "rewards.reasonProductReferralReversal" else "rewards.reasonProductReferral"),
                            style = inter(14.sp, 600, Brand.ink),
                            maxLines = 1,
                        )
                        Text(saleLine(sale, app), style = inter(12.sp, 400, Brand.muted))
                    }
                    Text(signedPoints(sale.points), style = inter(15.sp, 800, if (sale.points > 0) Brand.success else Brand.muted))
                }
                if (index < view.sales.lastIndex) Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
            }
        }
        view.earlier?.let { EarlierEarnings(it) }
    }
}

private fun saleLine(sale: AffiliateDashboard.Sale, app: com.netlet.marketplace.app.AppModel): String = buildList {
    if (sale.reversed) add(app.t("affiliate.saleReturned"))
    add(shopDate(sale.createdAt, app.language))
    sale.orderReference?.let { add("⁦$it⁩") }
    sale.availableAt?.let { add(app.t("rewards.availableFrom", "date" to shopDate(it, app.language))) }
}.joinToString(" · ")

@Composable
private fun Stat(label: String, value: String, coin: Boolean, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(Brand.surface).border(1.dp, Brand.cardLine, RoundedCornerShape(18.dp))
            .padding(14.dp).semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(label, style = inter(12.sp, 700, Brand.muted), maxLines = 2)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (coin) PointsCoin(20.dp)
            Text("⁦$value⁩", style = inter(20.sp, 800, Brand.navy), maxLines = 1)
        }
    }
}

/** Money from the programme before it paid in points, and its payout. */
@Composable
private fun EarlierEarnings(earlier: AffiliateDashboard.Earlier) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    val minimum = Money(app.reference.rules.account.minAffiliatePayoutFils)
    Column(Card, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(app.t("affiliate.earlierTitle"), style = inter(15.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        Text(app.t("affiliate.earlierNote", "amount" to app.money(earlier.balance)), style = inter(13.sp, 400, Brand.muted))
        NavyButton(app.t("affiliate.requestPayout"), enabled = earlier.payout.ok && !working) {
            if (working) return@NavyButton
            working = true
            scope.launch {
                try {
                    val asked = app.client.call(AffiliateApi.payout)
                    app.toast(app.t("affiliate.payoutRequested", "amount" to app.money(asked.amount)))
                } catch (failure: Throwable) {
                    if (failure is kotlinx.coroutines.CancellationException) throw failure
                    app.toast(app.t((failure as? ApiError)?.sayKey ?: "error.serverProblem"))
                } finally {
                    working = false
                }
            }
        }
        Text(
            if (earlier.payout.ok) app.t("affiliate.payoutNote")
            else app.t("affiliate.payoutShort", "minimum" to app.money(minimum), "short" to app.money(earlier.payout.shortBy ?: Money.ZERO)),
            style = inter(12.sp, 400, Brand.muted),
        )
        for (entry in earlier.entries) {
            Row {
                Text(
                    app.t(when (entry.reason) { "affiliate_reversal" -> "affiliate.reasonReversal"; "cashed_out" -> "affiliate.reasonPayout"; else -> "affiliate.reasonCommission" }),
                    style = inter(13.sp, 400, Brand.ink),
                    modifier = Modifier.weight(1f),
                )
                Text("⁦${app.money(entry.amount)}⁩", style = inter(13.sp, 700, Brand.navy))
            }
        }
    }
}

/**
 * The products whose stores pay a share of the sale on top (3.7.1), each with
 * a link carrying this member's code — highest rate first, a page at a time.
 */
@Composable
private fun ProductsPayingExtra(code: String) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var page by remember { mutableIntStateOf(1) }
    var state by remember { mutableStateOf<LoadState<AffiliateProductPage>>(LoadState.Loading) }
    suspend fun load() {
        state = try {
            // Null is somebody the server no longer counts as a member, which has nothing to list.
            LoadState.Loaded(app.client.call(AffiliateApi.products, AffiliateApi.PageOnly(page)) ?: AffiliateProductPage())
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(page) { load() }
    Column(Card, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(app.t("affiliate.productsTitle"), style = inter(15.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        Text(app.t("affiliate.productsNote"), style = inter(13.sp, 400, Brand.muted))
        when (val current = state) {
            is LoadState.Loaded -> {
                val result = current.data
                if (result.rows.isEmpty()) Text(app.t("affiliate.productsEmpty"), style = inter(13.sp, 400, Brand.muted))
                result.rows.forEachIndexed { index, row ->
                    val title = if (app.language.isRightToLeft && !row.titleAr.isNullOrBlank()) row.titleAr else row.title
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        RemotePhoto(row.image, null, Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("⁨$title⁩", style = inter(14.sp, 700, Brand.navy), maxLines = 2)
                            Text(
                                "⁨${row.vendorName}⁩ · ${app.money(row.price)} · ${app.t("affiliate.productRate", "rate" to row.percent)}",
                                style = inter(12.sp, 400, Brand.muted),
                            )
                        }
                        val label = "${app.t("affiliate.copyProductLink")}: $title"
                        Box(
                            Modifier.size(44.dp).clip(CircleShape).background(Brand.tint)
                                .clickable { shareProduct(context, label, title, productLink(row.handle, code)) }
                                .semantics { contentDescription = label; role = Role.Button },
                            contentAlignment = Alignment.Center,
                        ) { ShareGlyph(Modifier.size(20.dp)) }
                    }
                    if (index < result.rows.lastIndex) Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
                }
                if (result.total > result.pageSize) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (result.page > 1) OutlineButton(app.t("admin.previousPage")) { page = result.page - 1 }
                        if (result.page * result.pageSize < result.total) OutlineButton(app.t("admin.nextPage")) { page = result.page + 1 }
                    }
                }
            }
            is LoadState.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(app.t("account.sectionFailed"), style = inter(13.sp, 400, Brand.body), modifier = Modifier.weight(1f))
                Text(
                    app.t("home.refreshCatalog"),
                    style = inter(13.sp, 700, Brand.navy),
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { scope.launch { load() } }.padding(6.dp),
                )
            }
            else -> Skeleton(Modifier.fillMaxWidth().height(56.dp))
        }
    }
}

/**
 * Joining — the web's join card: what the programme is, how it works in three
 * steps, what a point is worth, the name shoppers see (the account's first
 * name, ready to change) and the one condition, saying the links are paid.
 * Each problem is said with the press, under what it is about.
 */
@Composable
private fun JoinAffiliates(joined: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val days = app.reference.rules.account.productLinkDays
    var name by remember { mutableStateOf(app.session.user?.name?.trim()?.split(Regex("\\s+"))?.firstOrNull()?.take(80).orEmpty()) }
    var agreed by remember { mutableStateOf(false) }
    var nameUnsaid by remember { mutableStateOf(false) }
    var refused by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Brand.pearl).border(1.dp, Brand.cardLine, RoundedCornerShape(22.dp)).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
                PointsCoin(52.dp)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(app.t("affiliate.title"), style = inter(20.sp, 800, Brand.navy))
                    Text(app.t("affiliate.pitch"), style = inter(14.sp, 400, Brand.body))
                }
            }
            Step(1, glyph = true, app.t("affiliate.step1Title"), app.t("affiliate.step1", "days" to days))
            Step(2, glyph = false, app.t("affiliate.step2Title"), app.t("affiliate.step2", "days" to days))
            Step(3, glyph = false, app.t("affiliate.step3Title"), app.t("affiliate.step3", "days" to days), coin = true)
            Text(
                "${app.t("affiliate.free")} · ${app.t("rewards.pointValue", "value" to Money(1000).exact(app.language))}",
                style = inter(13.sp, 600, Brand.navy),
            )
        }
        Column(Card, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LabeledField(
                    label = app.t("affiliate.displayName"),
                    value = name,
                    onChange = { name = it.take(80) },
                    problem = if (nameUnsaid && name.isBlank()) app.t("affiliate.badName") else null,
                )
                Text(app.t("affiliate.displayNameHint"), style = inter(12.sp, 400, Brand.muted))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(app.t("affiliate.disclosure"), style = inter(14.sp, 400, Brand.ink), modifier = Modifier.weight(1f))
                Switch(
                    checked = agreed,
                    onCheckedChange = { agreed = it; refused = false },
                    colors = SwitchDefaults.colors(checkedTrackColor = Brand.navy),
                    modifier = Modifier.semantics { contentDescription = app.t("affiliate.disclosure") },
                )
            }
            if (refused) Text(app.t("affiliate.disclosureRequired"), style = inter(13.sp, 600, Brand.danger))
            failure?.let { Text(it, style = inter(13.sp, 500, Brand.danger)) }
            NavyButton(app.t(if (sending) "affiliate.joining" else "affiliate.joinNow"), Modifier.fillMaxWidth(), enabled = !sending) {
                if (sending) return@NavyButton
                if (name.isBlank()) { nameUnsaid = true; return@NavyButton }
                if (!agreed) { refused = true; return@NavyButton }
                sending = true
                failure = null
                scope.launch {
                    try {
                        app.client.call(AffiliateApi.join, AffiliateApi.Join(name.trim().ifEmpty { null }, acceptDisclosure = true))
                        app.toast(app.t("affiliate.joined"))
                        joined()
                    } catch (error: Throwable) {
                        if (error is kotlinx.coroutines.CancellationException) throw error
                        failure = app.t((error as? ApiError)?.sayKey ?: "error.serverProblem")
                    } finally {
                        sending = false
                    }
                }
            }
        }
    }
}

@Composable
private fun Step(number: Int, glyph: Boolean, title: String, body: String, coin: Boolean = false) {
    val app = LocalApp.current
    Row(Modifier.semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(Brand.surface), contentAlignment = Alignment.Center) {
            when {
                coin -> PointsCoin(24.dp)
                glyph -> ShareGlyph(Modifier.size(20.dp))
                else -> com.netlet.marketplace.ui.components.CartGlyph(Brand.navy)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(app.t("affiliate.stepNumber", "number" to number), style = inter(12.sp, 700, Brand.muted))
            Text(title, style = inter(15.sp, 700, Brand.navy))
            Text(body, style = inter(13.sp, 400, Brand.body))
        }
    }
}
