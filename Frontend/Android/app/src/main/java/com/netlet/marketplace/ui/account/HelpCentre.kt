package com.netlet.marketplace.ui.account

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.model.AppLink
import com.netlet.marketplace.model.HelpEntry
import com.netlet.marketplace.model.HelpIssues
import com.netlet.marketplace.model.HelpOffer
import com.netlet.marketplace.model.LookedUpOrder
import com.netlet.marketplace.model.OrderSummary
import com.netlet.marketplace.model.SelfHelpAnswer
import com.netlet.marketplace.net.AccountApi
import com.netlet.marketplace.net.AfterSalesApi
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.net.SelfHelpApi
import com.netlet.marketplace.net.SupportApi
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.ui.rememberOwnState
import com.netlet.marketplace.ui.rememberOwn
import com.netlet.marketplace.ui.BackChevron
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.TAB_BAR_ROOM
import com.netlet.marketplace.ui.Tab
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * The help centre (the web's `/help`, the iPhone's `HelpCentreView`): what
 * happened, answered from the shopper's own order before anybody is asked;
 * finding an order by its number and email; how to reach a person; the
 * answers to what people ask most; and the guides. Help from NetLet — the
 * conversations — is one press away under every answer and in the contact card.
 */
@Composable
fun HelpCentreScreen(go: Go) {
    val app = LocalApp.current
    var days by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(Unit) {
        days = try { app.client.call(Api.returnPolicy).returnWindowDays } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            null
        }
    }
    Column(
        Modifier.fillMaxSize().background(Brand.ground).verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = TAB_BAR_ROOM),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(Modifier.statusBarsPadding().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            BackChevron { go.back() }
            Spacer(Modifier.width(12.dp))
            Text(app.t("help.title"), style = inter(22.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
        }
        Text(app.t("help.intro"), style = inter(15.sp, 400, Brand.body, lineHeight = 22.sp))
        IssueCentre(go)
        com.netlet.marketplace.ui.assistant.HelpAskBox()
        OrderLookupCard(go)
        ContactCard(go)
        for (group in app.reference.help.groups) {
            Text(app.t(group.title), style = inter(19.sp, 700, Brand.ink), modifier = Modifier.padding(top = 4.dp).semantics { heading() })
            Column(HelpCard) {
                group.entries.forEachIndexed { index, entry ->
                    HelpAnswerRow(entry, days, go)
                    if (index < group.entries.lastIndex) Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
                }
            }
        }
        if (app.isOn("articles")) GuidesShelf(go)
    }
}

private val HelpCard: Modifier
    get() = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brand.surface)
        .border(1.dp, Brand.cardLine, RoundedCornerShape(18.dp)).padding(horizontal = 16.dp, vertical = 6.dp)

/** One question, opened to its answer and the page it is acted on; the return window read live. */
@Composable
private fun HelpAnswerRow(entry: HelpEntry, days: Int?, go: Go) {
    val app = LocalApp.current
    var open by remember { mutableStateOf(false) }
    val params = entry.params.map { (name, value) ->
        name to (if (name == "days" && days != null) days.toString() else value.content)
    }.toTypedArray<Pair<String, Any>>()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).clickable { open = !open }
                .semantics { role = Role.Button; selected = open }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(app.t(entry.question), style = inter(15.sp, 600, Brand.ink), modifier = Modifier.weight(1f))
            Text("⌄", style = inter(18.sp, 600, Brand.muted), modifier = Modifier.rotate(if (open) 180f else 0f).clearAndSetSemantics { })
        }
        if (open) {
            Text(app.t(entry.answer, *params), style = inter(14.sp, 400, Brand.body, lineHeight = 21.sp))
            entry.link?.let { link ->
                AppLink.parse(link.href) { app.reference.hiddenFromShop(it) }?.let { target ->
                    Text(
                        app.t(link.label) + if (app.language.isRightToLeft) "  ←" else "  →",
                        style = inter(14.sp, 700, Brand.navy),
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { go.open(target) }
                            .semantics { role = Role.Button }.padding(vertical = 10.dp),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

/**
 * The top of the help centre — the web's `IssueCentre`: what happened,
 * answered from the shopper's own order before anybody is asked. Choose the
 * issue, then the order and the item where it is about one; the answer is the
 * order page's own (`support.selfHelp`), its acts done on Confirm here. A
 * person is one press away under every answer, handed the issue, the item and
 * what was done. Signed out, a press asks to sign in.
 */
/** Kept with the page where `kept`, and otherwise as long as what draws it. */
@Composable
private fun <T> placeState(kept: Boolean, name: String, initial: () -> T): MutableState<T> =
    if (kept) rememberOwnState(name) { initial() } else remember { mutableStateOf(initial()) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IssueCentre(go: Go, presetReference: String? = null, presetLine: Int? = null) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val signedIn = app.session.user != null
    // The help page keeps where somebody had got to while they look at an order; a sheet over an order starts afresh.
    val kept = presetReference == null
    var issue by placeState<String?>(kept, "IssueCentre.issue") { null }
    var orders by placeState<List<OrderSummary>?>(kept, "IssueCentre.orders") { null }
    var ordersFailed by remember { mutableStateOf(false) }
    var reference by placeState(kept, "IssueCentre.reference") { presetReference }
    var lineId by placeState(kept, "IssueCentre.lineId") { presetLine }
    var answer by placeState<SelfHelpAnswer?>(kept, "IssueCentre.answer") { null }
    var answerFailed by remember { mutableStateOf<ApiError?>(null) }
    var loading by remember { mutableStateOf(false) }
    val done = if (kept) rememberOwn("IssueCentre.done") { mutableStateListOf<HelpIssues.Done>() } else remember { mutableStateListOf<HelpIssues.Done>() }
    val help = app.reference.rules.afterSales.help
    // Opened from an order, its issues are the order's (never the account's); from one item, that item's and a late parcel.
    val issues = when {
        presetReference == null -> help.issues
        presetLine == null -> help.issues.filter { it != "account" }
        else -> help.itemIssues + "late"
    }
    val aboutOrder = issue != null && issue != "account"

    suspend fun load() {
        val current = issue ?: return
        loading = true
        try {
            answer = app.client.call(SelfHelpApi.selfHelp, SelfHelpApi.Ask(current, reference, lineId, app.language.code))
            answerFailed = null
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            answer = null
            answerFailed = failure.asApiError()
        } finally { loading = false }
    }

    suspend fun readOrders() {
        try {
            orders = app.client.call(AccountApi.orders, AccountApi.OrderList(page = 1, pageSize = 10)).rows
            ordersFailed = false
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            ordersFailed = true
        }
    }

    fun choose(next: String?) {
        issue = next
        reference = presetReference
        lineId = presetLine
        answer = null
        answerFailed = null
        done.clear()
        if ((next == "account" || (next != null && presetReference != null)) && signedIn) scope.launch { load() }
    }

    LaunchedEffect(aboutOrder, signedIn) {
        if (aboutOrder && signedIn && orders == null && presetReference == null) readOrders()
    }

    Column(HelpCard.padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(app.t("help.issuesTitle"), style = inter(17.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        Text(app.t("help.issuesIntro"), style = inter(14.sp, 400, Brand.body))
        // Every tile as tall as the tallest in its row, its picture and words at its top.
        issues.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { each ->
                    IssueTile(each, issue == each, Modifier.weight(1f).fillMaxHeight()) { choose(if (issue == each) null else each) }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        if (issue != null) {
            when {
                !signedIn -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(app.t("help.signInForOrders"), style = inter(14.sp, 400, Brand.ink))
                    NavyButton(app.t("header.signIn"), Modifier.fillMaxWidth()) { go.tab(Tab.PROFILE) }
                }
                aboutOrder && reference == null -> OrderPicker(orders, ordersFailed, retry = { scope.launch { readOrders() } }) { picked ->
                    reference = picked
                    scope.launch { load() }
                }
            }
            if (signedIn) {
                if (loading) CircularProgressIndicator(Modifier.size(24.dp), color = Brand.navy, strokeWidth = 2.dp)
                val failed = answerFailed
                if (answer == null && !loading && failed != null) {
                    Text(app.t(failed.sayKey), style = inter(14.sp, 400, Brand.muted))
                    OutlineButton(app.t("home.refreshCatalog")) { scope.launch { load() } }
                    PersonCard(issue, reference, lineId, done, next = true, go = go)
                }
                answer?.let { current ->
                    if (current.picksItem) {
                        ItemPicker(current.items) { picked ->
                            lineId = picked
                            scope.launch { load() }
                        }
                    } else {
                        AnswerView(reference, current, go) { done.add(it) }
                        PersonCard(issue, reference, lineId, done, next = current.person == "next", go = go)
                    }
                }
            }
        }
    }
}

/**
 * Help with one order, or one item of it — the bar's Help: the help centre's
 * issues answered straight from this order, its acts done on Confirm, and a
 * person one press away, handed the issue, the item and what was done. The
 * order is read again once it is put away.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun OrderHelpSheet(reference: String, lineId: Int?, go: Go, onClose: () -> Unit) {
    val app = LocalApp.current
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onClose, containerColor = Brand.ground,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(app.t("orders.getHelp"), style = inter(20.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
            IssueCentre(go, reference, lineId)
        }
    }
}

/** One issue as a press: its picture and its words, rimmed in navy once chosen. */
@Composable
private fun IssueTile(issue: String, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val app = LocalApp.current
    Column(
        modifier.heightIn(min = 84.dp).clip(RoundedCornerShape(16.dp)).background(if (chosen) Brand.tint else Brand.surface)
            .border(if (chosen) 1.5.dp else 1.dp, if (chosen) Brand.navy else Brand.cardLine, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick).semantics { role = Role.Button; selected = chosen }.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(Brand.tint), contentAlignment = Alignment.Center) {
            IssueIcon(issue, app.language.isRightToLeft)
        }
        Text(app.t("help.issue.$issue"), style = inter(13.sp, 700, Brand.navy))
    }
}

/** Each issue's picture, drawn in the tile's navy on a 24 grid; the return arrow turns with the page. */
@Composable
private fun IssueIcon(issue: String, rightToLeft: Boolean) {
    Canvas(Modifier.size(20.dp).graphicsLayer { if (rightToLeft && issue == "return") scaleX = -1f }.clearAndSetSemantics { }) {
        val u = size.width / 24f
        val ink = Brand.navy
        val stroke = Stroke(width = 2f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun p(x: Float, y: Float) = Offset(x * u, y * u)
        fun line(a: Offset, b: Offset) = drawLine(ink, a, b, stroke.width, StrokeCap.Round)
        when (issue) {
            "late" -> {
                drawCircle(ink, 9f * u, p(12f, 12f), style = stroke)
                line(p(12f, 7f), p(12f, 12f))
                line(p(12f, 12f), p(15.5f, 14f))
            }
            "damaged" -> {
                drawRect(ink, p(3f, 7f), Size(18f * u, 13f * u), style = stroke)
                line(p(3f, 7f), p(6f, 3f)); line(p(21f, 7f), p(18f, 3f)); line(p(6f, 3f), p(18f, 3f))
                drawPath(Path().apply { moveTo(11f * u, 7f * u); lineTo(9.5f * u, 11f * u); lineTo(12.5f * u, 13f * u); lineTo(11f * u, 17f * u) }, ink, style = stroke)
            }
            "wrong" -> {
                drawRoundRect(ink, p(3f, 3f), Size(18f * u, 18f * u), androidx.compose.ui.geometry.CornerRadius(4f * u), style = stroke)
                drawPath(Path().apply { moveTo(9.5f * u, 9.5f * u); cubicTo(9.5f * u, 6.5f * u, 14.5f * u, 6.5f * u, 14.5f * u, 9.5f * u); cubicTo(14.5f * u, 11.5f * u, 12f * u, 11.8f * u, 12f * u, 14f * u) }, ink, style = stroke)
                drawCircle(ink, 1.2f * u, p(12f, 17.2f))
            }
            "return" -> {
                drawPath(Path().apply { moveTo(9f * u, 14f * u); lineTo(4f * u, 9f * u); lineTo(9f * u, 4f * u) }, ink, style = stroke)
                drawPath(Path().apply { moveTo(4f * u, 9f * u); lineTo(15f * u, 9f * u); cubicTo(18.5f * u, 9f * u, 20f * u, 11.5f * u, 20f * u, 14f * u); cubicTo(20f * u, 16.5f * u, 18.5f * u, 19f * u, 15f * u, 19f * u); lineTo(11f * u, 19f * u) }, ink, style = stroke)
            }
            "exchange" -> {
                line(p(4f, 8f), p(20f, 8f)); line(p(16f, 4f), p(20f, 8f)); line(p(16f, 12f), p(20f, 8f))
                line(p(20f, 16f), p(4f, 16f)); line(p(8f, 12f), p(4f, 16f)); line(p(8f, 20f), p(4f, 16f))
            }
            "warranty" -> {
                drawPath(Path().apply {
                    moveTo(12f * u, 2.5f * u); lineTo(20f * u, 5.5f * u)
                    cubicTo(20f * u, 13f * u, 17f * u, 18f * u, 12f * u, 21.5f * u)
                    cubicTo(7f * u, 18f * u, 4f * u, 13f * u, 4f * u, 5.5f * u); close()
                }, ink, style = stroke)
                drawPath(Path().apply { moveTo(8.5f * u, 12f * u); lineTo(11f * u, 14.5f * u); lineTo(15.5f * u, 9.5f * u) }, ink, style = stroke)
            }
            "payment" -> {
                drawRoundRect(ink, p(2.5f, 6f), Size(19f * u, 12f * u), androidx.compose.ui.geometry.CornerRadius(2f * u), style = stroke)
                drawCircle(ink, 2.6f * u, p(12f, 12f), style = stroke)
            }
            else -> {
                drawCircle(ink, 4f * u, p(12f, 8f), style = stroke)
                drawPath(Path().apply { moveTo(4.5f * u, 20.5f * u); cubicTo(5.5f * u, 15.5f * u, 18.5f * u, 15.5f * u, 19.5f * u, 20.5f * u) }, ink, style = stroke)
            }
        }
    }
}

/** The account's latest orders to choose from; a read that failed is said as one, never as an account with no orders. */
@Composable
private fun OrderPicker(orders: List<OrderSummary>?, failed: Boolean, retry: () -> Unit, pick: (String) -> Unit) {
    val app = LocalApp.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(app.t("help.chooseOrder"), style = inter(14.sp, 700, Brand.navy))
        when {
            orders == null && failed -> {
                Text(app.t("help.ordersFailed"), style = inter(14.sp, 400, Brand.muted))
                OutlineButton(app.t("home.refreshCatalog"), onClick = retry)
            }
            orders == null -> CircularProgressIndicator(Modifier.size(24.dp), color = Brand.navy, strokeWidth = 2.dp)
            orders.isEmpty() -> Text(app.t("help.noOrders"), style = inter(14.sp, 400, Brand.muted))
            else -> for (order in orders) {
                PickRow(order.summary.photos.firstOrNull(), order.summary.first?.title ?: order.reference, "⁦${order.reference}⁩") { pick(order.reference) }
            }
        }
    }
}

/** The order's items to choose from, for an issue about one of them. */
@Composable
private fun ItemPicker(items: List<SelfHelpAnswer.Item>, pick: (Int) -> Unit) {
    val app = LocalApp.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(app.t("help.chooseItem"), style = inter(14.sp, 700, Brand.navy))
        for (item in items) PickRow(item.photo, item.title, item.variant) { pick(item.id) }
    }
}

@Composable
private fun PickRow(photo: String?, title: String, line: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Brand.surface)
            .border(1.dp, Brand.cardLine, RoundedCornerShape(14.dp)).clickable(onClick = onClick)
            .semantics { role = Role.Button }.padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RemotePhoto(photo, null, Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = inter(14.sp, 700, Brand.navy), maxLines = 2)
            line?.let { Text(it, style = inter(12.sp, 400, Brand.muted)) }
        }
    }
}

/** The answer from the order: what is true now, then what would settle it — acts as cards, the rest as presses. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AnswerView(reference: String?, answer: SelfHelpAnswer, go: Go, record: (HelpIssues.Done) -> Unit) {
    val app = LocalApp.current
    val acts = answer.offers.filter { it.isAct }
    val links = answer.offers.filter { !it.isAct }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.surface)
            .border(1.dp, Brand.cardLine, RoundedCornerShape(16.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(app.t("help.fromOrder"), style = inter(11.sp, 700, Brand.muted))
        for (part in answer.say) {
            Text(app.t(part.key, *part.words.map { (name, value) -> name to (value as Any) }.toTypedArray()), style = inter(14.sp, 400, Brand.ink, lineHeight = 21.sp))
        }
        if (reference != null) for (offer in acts) ActCard(reference, offer, answer.items.firstOrNull { it.id == offer.lineId }, record)
        if (links.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (offer in links) {
                val to = offer.to
                val panel = offer.panel
                if (offer.kind == "page" && to != null) {
                    val (target, label) = HelpIssues.page(to)
                    Chip(app.t(label), false) { go.open(target) }
                } else if (panel != null && reference != null) {
                    // A panel that needs words or photos opens the order it is about.
                    Chip(app.t(HelpIssues.panelLabel(panel, offer.lineId != null)), false) { go.order(reference) }
                }
            }
        }
        if (acts.isNotEmpty() && reference != null) Text(app.t("help.offer.note"), style = inter(11.sp, 400, Brand.muted))
    }
}

/** One act, said in full, done on Confirm by the call the order's own panel makes; what happened replaces it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActCard(reference: String, offer: HelpOffer, item: SelfHelpAnswer.Item?, record: (HelpIssues.Done) -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var dismissed by remember { mutableStateOf(false) }
    var outcome by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var working by remember { mutableStateOf(false) }
    var kind by remember { mutableStateOf(offer.returnKinds?.firstOrNull() ?: "refund") }
    var reason by remember { mutableStateOf(offer.reasons?.firstOrNull() ?: "damaged") }
    var quote by remember { mutableStateOf<com.netlet.marketplace.model.ChangeQuote?>(null) }
    val title = item?.title.orEmpty()
    LaunchedEffect(offer) {
        val line = offer.lineId
        if (offer.kind == "cancelItem" && line != null) {
            quote = try {
                app.client.call(SelfHelpApi.changeQuote, SelfHelpApi.Quote(reference, listOf(SelfHelpApi.LineChange(line, 0))))
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
                null
            }
        }
    }
    if (dismissed) return
    outcome?.let { (ok, words) ->
        Text(
            (if (ok) "✓ " else "! ") + words,
            style = inter(13.sp, 600, if (ok) Brand.success else Brand.danger),
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .background(if (ok) Brand.success.copy(alpha = 0.1f) else Brand.danger.copy(alpha = 0.08f)).padding(12.dp),
        )
        return
    }
    val heading = when (offer.kind) {
        "return" -> app.t("help.offer.returnTitle", "item" to title)
        "cancelOrder" -> app.t("help.offer.cancelOrder")
        "cancelItem" -> app.t("help.offer.cancelItem", "item" to title)
        else -> app.t(if (offer.lineId == null) "help.offer.buyAgainAll" else "help.offer.buyAgain")
    }
    val body = when (offer.kind) {
        "return" -> app.t(if (kind == "exchange") "help.offer.exchangeBody" else "help.offer.returnBody")
        "cancelOrder" -> app.t("help.offer.cancelOrderBody")
        "cancelItem" -> quote?.let { app.t("help.offer.cancelItemBody", "owed" to app.money(it.owedAfter), "was" to app.money(it.owedBefore)) } ?: "…"
        else -> app.t("help.offer.buyAgainBody")
    }
    val confirm = if (offer.kind == "return") app.t(if (kind == "exchange") "help.offer.confirmExchange" else "help.offer.confirmReturn") else heading
    val ready = !working && !(offer.kind == "cancelItem" && quote == null) && !(offer.kind == "buyAgain" && offer.lineId != null && item?.variantId == null)

    fun run() {
        if (working) return
        working = true
        scope.launch {
            try {
                when (offer.kind) {
                    "return" -> {
                        val line = offer.lineId ?: return@launch
                        val reply = app.client.call(AfterSalesApi.requestReturn, AfterSalesApi.AskReturn(reference, line, kind, reason))
                        outcome = if (reply.status == "declined") {
                            false to app.t("help.result.declined", "reason" to (reply.declineReason?.let(app::t) ?: ""))
                        } else {
                            true to app.t(if (reply.status == "approved") "help.result.approved" else "help.result.waiting")
                        }
                        record(HelpIssues.Done(HelpIssues.doneForReturn(kind, reply.status), line))
                    }
                    "cancelOrder" -> {
                        app.client.call(AfterSalesApi.cancel, AfterSalesApi.Reference(reference))
                        outcome = true to app.t("help.result.cancelOrder")
                        record(HelpIssues.Done("cancelOrder", null))
                    }
                    "cancelItem" -> {
                        val line = offer.lineId ?: return@launch
                        val owed = quote ?: return@launch
                        app.client.call(SelfHelpApi.change, SelfHelpApi.Apply(reference, listOf(SelfHelpApi.LineChange(line, 0)), owed.owedAfter.amount))
                        outcome = true to app.t("help.result.cancelItem", "item" to title)
                        record(HelpIssues.Done("cancelItem", line))
                    }
                    else -> {
                        val variant = item?.variantId
                        if (offer.lineId == null) {
                            val answer = app.client.call(AfterSalesApi.buyAgain, AfterSalesApi.buyAgainInput(reference, app.cart.id))
                            answer.cartId?.let { app.cart.adopt(it) } ?: app.cart.restore()
                            if (answer.added == 0) throw ApiError.Server("orders.buyAgainNone", "CONFLICT", 409)
                        } else if (variant != null) {
                            app.cart.add(variant.toString(), item.quantity).getOrThrow()
                        }
                        outcome = true to app.t("help.result.buyAgain")
                        record(HelpIssues.Done("buyAgain", offer.lineId))
                    }
                }
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
                outcome = false to app.t(failure.asApiError().sayKey)
                record(HelpIssues.Done("failed", offer.lineId))
            } finally { working = false }
        }
    }

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Brand.surface)
            .border(1.dp, Brand.line, RoundedCornerShape(14.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(heading, style = inter(14.sp, 700, Brand.navy))
        Text(body, style = inter(13.sp, 400, Brand.body))
        if (offer.kind == "return") {
            offer.returnKinds?.takeIf { it.size > 1 }?.let { kinds ->
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (option in kinds) Chip(app.t(if (option == "exchange") "help.offer.exchange" else "help.offer.refund"), kind == option) { kind = option }
                }
            }
            offer.reasons?.takeIf { it.size > 1 }?.let { reasons ->
                Text(app.t("help.offer.why"), style = inter(12.sp, 700, Brand.muted))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (option in reasons) Chip(app.t("returns.reason" + option.replaceFirstChar { it.uppercase() }), reason == option) { reason = option }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NavyButton(if (working) "…" else confirm, Modifier.weight(1f), enabled = ready) { run() }
            OutlineButton(app.t("help.offer.notNow")) { dismissed = true }
        }
    }
}

/**
 * A person, one press away under every answer — the next step when the
 * answer says so — handed the issue, the item and everything the page did,
 * so the shopper never says it twice.
 */
@Composable
private fun PersonCard(issue: String?, reference: String?, lineId: Int?, done: List<HelpIssues.Done>, next: Boolean, go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var sentTo by remember(issue, reference, lineId) { mutableStateOf<Int?>(null) }
    var opening by remember { mutableStateOf(false) }
    val sent = sentTo
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (next) Brand.accentWash else Brand.tint).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (sent != null) {
            Text(app.t("orderHelp.personWill"), style = inter(14.sp, 600, Brand.success))
            OutlineButton(app.t("orderHelp.followThere")) { go.supportThread(sent) }
        } else {
            Text(app.t(if (next) "orderHelp.personNext" else "orderHelp.personAlways"), style = inter(13.sp, 400, Brand.ink))
            NavyButton(app.t("orderHelp.toPerson"), Modifier.fillMaxWidth(), enabled = !opening) {
                if (opening) return@NavyButton
                opening = true
                scope.launch {
                    try {
                        val body = issue?.let { app.t("help.issue.$it") }.orEmpty()
                        val opened = app.client.call(SelfHelpApi.open, SelfHelpApi.openInput(HelpIssues.topic(issue), reference, body, issue, lineId, done.toList()))
                        app.toast(app.t("orderHelp.sentToPerson"))
                        sentTo = opened.id
                    } catch (failure: Throwable) {
                        if (failure is CancellationException) throw failure
                        app.toast(app.t(failure.asApiError().sayKey))
                    } finally { opening = false }
                }
            }
        }
    }
}

/**
 * Where an order is, for somebody who has its number and email but no
 * session — or, signed in, the way to the orders themselves. Its problems are
 * said under the boxes with the press, and a request that failed says so:
 * only the server's null is "no order".
 */
@Composable
private fun OrderLookupCard(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var reference by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var tried by remember { mutableStateOf(false) }
    var finding by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<LookedUpOrder?>(null) }
    var missed by remember { mutableStateOf<String?>(null) }
    val referenceProblem = if (reference.isBlank()) "help.lookupReferenceRequired" else null
    val emailProblem = HelpIssues.emailProblem(email)
    Column(HelpCard.padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(app.t("help.lookupTitle"), style = inter(17.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        if (app.session.user != null) {
            Text(app.t("help.lookupSignedIn"), style = inter(14.sp, 400, Brand.body))
            NavyButton(app.t("help.lookupOpenOrders"), Modifier.fillMaxWidth()) { go.orders() }
        } else {
            LabeledField(app.t("help.lookupReference"), reference, { reference = it }, problem = if (tried) referenceProblem?.let(app::t) else null, placeholder = "NL-…", ltr = true)
            Text(app.t("help.lookupNote"), style = inter(12.sp, 400, Brand.muted))
            LabeledField(app.t("help.lookupEmail"), email, { email = it }, keyboard = KeyboardType.Email, problem = if (tried) emailProblem?.let(app::t) else null, ltr = true)
            NavyButton(if (finding) "…" else app.t("help.lookupButton"), Modifier.fillMaxWidth(), enabled = !finding) {
                tried = true
                if (referenceProblem != null || emailProblem != null) return@NavyButton
                finding = true
                missed = null
                found = null
                scope.launch {
                    try {
                        found = app.client.call(SelfHelpApi.lookupOrder, SelfHelpApi.Lookup(reference.trim(), email.trim()))
                        if (found == null) missed = "help.lookupNone"
                    } catch (failure: Throwable) {
                        if (failure is CancellationException) throw failure
                        val key = failure.asApiError().sayKey
                        // A number too long for the shape is no order; anything else is what happened.
                        missed = if (key == "error.invalidInput") "help.lookupNone" else key
                    } finally { finding = false }
                }
            }
            missed?.let { Text(app.t(it), style = inter(13.sp, 500, Brand.danger)) }
            found?.let { LookedUp(it) }
        }
    }
}

@Composable
private fun LookedUp(order: LookedUpOrder) {
    val app = LocalApp.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.tint).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("⁦${order.reference}⁩", style = inter(15.sp, 800, Brand.navy), modifier = Modifier.weight(1f))
            Text(app.t(HelpIssues.payment(order.status)), style = inter(12.sp, 700, Brand.navy))
        }
        Text(app.t("help.lookupPlaced", "date" to shopDate(order.placedAt, app.language)), style = inter(13.sp, 400, Brand.muted))
        for (line in order.lines) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${line.title} × ${line.quantity}", style = inter(14.sp, 400, Brand.ink), modifier = Modifier.weight(1f))
                Text(app.t(HelpIssues.line(line.fulfilment)), style = inter(12.sp, 700, Brand.navy))
            }
        }
    }
}

/** How to reach a person: a message in the app, WhatsApp and the phone where set. */
@Composable
private fun ContactCard(go: Go) {
    val app = LocalApp.current
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    var contact by remember { mutableStateOf<com.netlet.marketplace.model.ShopContact?>(null) }
    LaunchedEffect(Unit) {
        contact = try { app.client.call(SupportApi.channels) } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            null
        }
    }
    val signedIn = app.session.user != null
    Column(HelpCard.padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(app.t("help.contactTitle"), style = inter(17.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        NavyButton(app.t("help.contactMessage"), Modifier.fillMaxWidth()) { if (signedIn) go.help() else go.tab(Tab.PROFILE) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            contact?.whatsapp?.let { number ->
                OutlineButton(app.t("support.whatsapp"), Modifier.weight(1f)) {
                    runCatching { uri.openUri("https://wa.me/${number.filter(Char::isDigit)}?text=" + android.net.Uri.encode(app.t("support.whatsappHello"))) }
                }
            }
            contact?.phone?.let { number ->
                OutlineButton(app.t("support.call"), Modifier.weight(1f)) { runCatching { uri.openUri("tel:+$number") } }
            }
        }
        if (!signedIn) Text(app.t("help.contactMessageNote"), style = inter(12.sp, 400, Brand.muted))
    }
}
