package com.netlet.marketplace.ui.portal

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.model.PortalHit
import com.netlet.marketplace.model.PortalRules
import com.netlet.marketplace.model.PortalSearchAnswer
import com.netlet.marketplace.model.PortalSearchRules
import com.netlet.marketplace.model.SellerIdentity
import com.netlet.marketplace.net.PortalApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.SearchGlyph
import com.netlet.marketplace.ui.account.shopDate
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.delay

/**
 * The magnifier at the end of a portal page's title row, which opens the
 * portal's search — drawn only for somebody the portal is open to, since the
 * menu it searches is theirs.
 */
@Composable
internal fun PortalSearchButton(go: Go) {
    val app = LocalApp.current
    val actor = app.seller?.takeIf { it.inPortal && it.adminLocked != true } ?: return
    var open by remember { mutableStateOf(false) }
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(Brand.surface).border(1.dp, Brand.cardLine, CircleShape)
            .clickable { open = true }
            .semantics { role = Role.Button; contentDescription = app.t("portalSearch.label") }
            .testTag("portal-search-button"),
        contentAlignment = Alignment.Center,
    ) { SearchGlyph(Brand.navy) }
    if (open) PortalSearchSheet(actor, go) { open = false }
}

/**
 * The portal's search, the iPhone's `PortalSearchSheet` and the website's
 * `PortalSearch`: the menu's pages narrowed at once as the words are typed,
 * and — once typing pauses, from two letters — every desk this person opens
 * searched on the server (`portal.search`), the first five of each kind
 * under its name with how many there are and "See all". A press opens the
 * thing itself, on the page the server named.
 */
@Composable
internal fun PortalSearchSheet(actor: SellerIdentity, go: Go, onClose: () -> Unit) {
    val app = LocalApp.current
    val rules = app.reference.portal
    var typed by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf<PortalSearchAnswer?>(null) }
    var answeredFor by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var asked by remember { mutableIntStateOf(0) }
    val term = PortalSearchRules.term(typed, rules.searchMax)
    val asks = PortalSearchRules.asksServer(typed, rules.searchMin, rules.searchMax)
    val pages = remember(term, app.language) {
        searchPages(actor, rules, term, words = { app.t(it) }, fold = { app.reference.search.fold(it) }).let { if (term.isEmpty()) it else it.take(5) }
    }
    val sections = if (asks && answeredFor == term) answer?.sections.orEmpty() else emptyList()
    val nothing = asks && answeredFor == term && !searching && sections.isEmpty() && pages.isEmpty()

    // Asked once typing has paused; the next letter cancels the wait, so an answer for "lam" never lands over "lamp".
    LaunchedEffect(term, asked) {
        if (!asks) { searching = false; failed = false; return@LaunchedEffect }
        searching = true
        delay(300)
        try {
            answer = app.client.call(PortalApi.search, PortalApi.SearchInput(term))
            answeredFor = term
            failed = false
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            failed = true
        }
        searching = false
    }

    fun open(path: String) {
        onClose()
        go.portal(path)
    }

    val things = (listOf("page") + rules.searchableKinds(actor)).map { app.t("portalSearch.thing.$it") }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(PortalGround).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().background(Brand.surface).padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(app.t("portalSearch.label"), style = inter(17.sp, 800, Brand.navy), maxLines = 1, modifier = Modifier.weight(1f).semantics { heading() })
                Box(
                    Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClose).semantics { role = Role.Button; contentDescription = app.t("common.close") },
                    contentAlignment = Alignment.Center,
                ) { Text("×", style = inter(24.sp, 600, Brand.navy)) }
            }
            Column(Modifier.fillMaxWidth().background(Brand.surface).padding(start = 16.dp, end = 16.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SearchField(typed, { typed = it }, app.t("portalSearch.label"))
                // What it finds is a line under the box, never a placeholder a phone would cut.
                Text(app.t("portalSearch.placeholder", "things" to app.list(things)), style = inter(12.sp, 400, Brand.muted))
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (term.isEmpty()) item { Text(app.t("portalSearch.hint"), style = inter(13.sp, 400, Brand.muted)) }
                if (pages.isNotEmpty()) item(key = "pages") {
                    SearchSection(app.t("portalSearch.section.page"), null) {
                        pages.forEachIndexed { index, link ->
                            if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { open(link.href) }
                                    .semantics(mergeDescendants = true) { role = Role.Button }.padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(app.t(link.label), style = inter(15.sp, 600, Brand.ink), modifier = Modifier.weight(1f))
                                com.netlet.marketplace.ui.components.ChevronGlyph(14.dp, Brand.muted)
                            }
                        }
                    }
                }
                items(sections, key = { "kind-${it.kind}" }) { section ->
                    SearchSection(app.t("portalSearch.section.${section.kind}"), section.total) {
                        section.hits.forEachIndexed { index, hit ->
                            if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
                            HitRow(hit) { open(hit.path) }
                        }
                        if (section.total > section.hits.size) {
                            Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
                            Text(
                                app.t("portalSearch.seeAll", "count" to latin("${section.total}"), "things" to app.t("portalSearch.thing.${section.kind}")),
                                style = inter(14.sp, 600, Brand.navy),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { open(section.seeAll) }
                                    .semantics { role = Role.Button }.padding(horizontal = 14.dp, vertical = 14.dp),
                            )
                        }
                    }
                }
                if (searching && sections.isEmpty() && asks) item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = Brand.navy, strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(app.t("admin.loading"), style = inter(14.sp, 400, Brand.muted))
                    }
                }
                if (term.isNotEmpty() && !asks && pages.isEmpty()) item { Text(app.t("portalSearch.tooShort"), style = inter(14.sp, 400, Brand.muted)) }
                if (nothing) item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(app.t("portalSearch.none", "term" to "⁨$term⁩"), style = inter(15.sp, 600, Brand.ink))
                        Text(app.t("portalSearch.noneHint"), style = inter(13.sp, 400, Brand.muted))
                    }
                }
                if (failed && !searching && asks) item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(app.t("portalSearch.failed"), style = inter(14.sp, 400, Brand.danger))
                        com.netlet.marketplace.ui.components.OutlineButton(app.t("admin.retry")) { asked += 1 }
                    }
                }
            }
        }
    }
}

/** The menu's pages this person may open whose name holds every word typed, folded as the shop's search folds. */
internal fun searchPages(actor: SellerIdentity, rules: PortalRules, term: String, words: (String) -> String, fold: (String) -> String): List<PortalRules.Link> {
    val links = rules.menu(actor).flatMap { it.links }
    val wanted = fold(term).split(' ').filter { it.isNotBlank() }
    if (wanted.isEmpty()) return links
    return links.filter { link -> val name = fold(words(link.label)); wanted.all { name.contains(it) } }
}

@Composable
private fun SearchField(text: String, onText: (String) -> Unit, name: String) {
    val focus = LocalFocusManager.current
    val requester = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { requester.requestFocus() } }
    Row(
        Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(50)).background(PortalGround)
            .border(1.dp, Brand.line, RoundedCornerShape(50)).padding(start = 14.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SearchGlyph(Brand.muted)
        Spacer(Modifier.width(10.dp))
        BasicTextField(
            value = text,
            onValueChange = onText,
            singleLine = true,
            textStyle = inter(15.sp, 400, Brand.ink),
            cursorBrush = SolidColor(Brand.navy),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            modifier = Modifier.weight(1f).focusRequester(requester).semantics { contentDescription = name }.testTag("portal-search-field"),
        )
    }
}

@Composable
private fun SearchSection(title: String, total: Int?, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = inter(13.sp, 700, Brand.muted), modifier = Modifier.semantics { heading() })
            if (total != null) {
                Spacer(Modifier.width(6.dp))
                Text(latin("$total"), style = inter(11.sp, 600, Brand.body), modifier = Modifier.clip(RoundedCornerShape(50)).background(Brand.wash).padding(horizontal = 7.dp, vertical = 1.dp))
            }
        }
        Column(PortalCard) { content() }
    }
}

/** One thing found: its picture, its name, a line under it, and its status and money at the end. */
@Composable
private fun HitRow(hit: PortalHit, onOpen: () -> Unit) {
    val app = LocalApp.current
    val title = (if (app.language == com.netlet.marketplace.core.Language.AR) hit.titleAr else null) ?: hit.title
    // Each piece its own text, laid out in the page's direction: joined in one line, a Latin name beside an
    // Arabic date pulled the date's day from its month ("29 2026 نوفمبر").
    val under = listOfNotNull(hit.detail?.takeIf { it.isNotBlank() }, hit.date?.let { shopDate(it, app.language) })
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(onClick = onOpen)
            .semantics(mergeDescendants = true) { role = Role.Button }.testTag("portal-search-hit").padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HitPicture(hit)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = inter(15.sp, 600, Brand.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (under.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                under.forEachIndexed { index, piece ->
                    if (index > 0) Text(" · ", style = inter(12.sp, 400, Brand.muted))
                    Text(piece, style = inter(12.sp, 400, Brand.muted), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            PortalSearchWords.status(hit)?.let { (key, tone) -> StatusPill(app.t(key), tone) }
            hit.amount?.let { Money.parse(it) }?.let { amount ->
                Text(
                    app.money(amount),
                    style = inter(12.sp, 600, if (hit.struck) Brand.muted else Brand.navy).copy(textDecoration = if (hit.struck) TextDecoration.LineThrough else null),
                )
            }
        }
    }
}

@Composable
private fun HitPicture(hit: PortalHit) {
    when (hit.kind) {
        "store" -> StoreAvatar(hit.title, hit.photoUrl, 40.dp)
        "product" -> Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).border(1.dp, Brand.line, RoundedCornerShape(10.dp))) {
            if (!hit.photoUrl.isNullOrEmpty()) RemotePhoto(hit.photoUrl, null, Modifier.size(40.dp))
            else Box(Modifier.size(40.dp).background(Brand.photoFrame), contentAlignment = Alignment.Center) { KindGlyph("product") }
        }
        else -> Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(PortalGround), contentAlignment = Alignment.Center) { KindGlyph(hit.kind) }
    }
}

/** A kind's mark where it has no picture: an order's slip, a person, a return's way back, a code's ticket. */
@Composable
private fun KindGlyph(kind: String) {
    val app = LocalApp.current
    val rtl = app.language.isRightToLeft
    val ink = if (kind == "product") Brand.muted else Brand.navy
    Canvas(Modifier.size(18.dp)) {
        val w = size.width
        val line = Stroke(w * 0.1f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (kind) {
            "order" -> {
                drawRoundRect(ink, Offset(w * 0.18f, w * 0.08f), androidx.compose.ui.geometry.Size(w * 0.64f, w * 0.84f), androidx.compose.ui.geometry.CornerRadius(w * 0.1f), style = line)
                listOf(0.32f, 0.5f, 0.68f).forEach { y -> drawLine(ink, Offset(w * 0.34f, w * y), Offset(w * 0.66f, w * y), w * 0.09f, StrokeCap.Round) }
            }
            "person" -> {
                drawCircle(ink, w * 0.18f, Offset(w * 0.5f, w * 0.34f), style = line)
                drawPath(Path().apply { moveTo(w * 0.16f, w * 0.9f); cubicTo(w * 0.2f, w * 0.6f, w * 0.8f, w * 0.6f, w * 0.84f, w * 0.9f) }, ink, style = line)
            }
            "return" -> {
                val (a, b) = if (rtl) 0.8f to 0.2f else 0.2f to 0.8f
                drawPath(Path().apply { moveTo(w * a, w * 0.62f); lineTo(w * (a + (b - a) * 0.55f), w * 0.62f); cubicTo(w * b, w * 0.62f, w * b, w * 0.18f, w * (a + (b - a) * 0.55f), w * 0.18f); lineTo(w * a, w * 0.18f) }, ink, style = line)
                drawPath(Path().apply { moveTo(w * (a + (b - a) * 0.25f), w * 0.0f + w * 0.02f); lineTo(w * a, w * 0.18f); lineTo(w * (a + (b - a) * 0.25f), w * 0.34f) }, ink, style = line)
            }
            "code" -> {
                drawRoundRect(ink, Offset(w * 0.06f, w * 0.26f), androidx.compose.ui.geometry.Size(w * 0.88f, w * 0.48f), androidx.compose.ui.geometry.CornerRadius(w * 0.08f), style = line)
                drawLine(ink, Offset(w * 0.62f, w * 0.3f), Offset(w * 0.62f, w * 0.7f), w * 0.07f, StrokeCap.Round)
            }
            else -> {
                drawRoundRect(ink, Offset(w * 0.14f, w * 0.22f), androidx.compose.ui.geometry.Size(w * 0.72f, w * 0.62f), androidx.compose.ui.geometry.CornerRadius(w * 0.08f), style = line)
                drawLine(ink, Offset(w * 0.14f, w * 0.42f), Offset(w * 0.86f, w * 0.42f), w * 0.08f, StrokeCap.Round)
            }
        }
    }
}

/**
 * Each kind's own words for its status and how loud each is — the website's
 * `STATUS` in `PortalSearch.tsx` and the iPhone's `PortalSearchWords`.
 */
internal object PortalSearchWords {
    fun status(hit: PortalHit): Pair<String, String>? {
        val status = hit.status ?: return null
        return when (hit.kind to status) {
            "product" to "published" -> "status.published" to "good"
            "product" to "pending_review" -> "status.pending_review" to "warning"
            "product" to "draft" -> "status.draft" to ""
            "product" to "archived" -> "status.archived" to ""
            "order" to "toDo" -> "admin.deskToDo" to "warning"
            "order" to "onTheWay" -> "admin.deskOnTheWay" to "navy"
            "order" to "toCollect" -> "admin.deskToCollect" to "warning"
            "order" to "done" -> "admin.deskDone" to "good"
            "order" to "cancelled" -> "admin.deskCancelled" to "danger"
            "store" to "approved" -> "vendorStatus.approved" to "good"
            "store" to "pending" -> "vendorStatus.pending" to "warning"
            "store" to "suspended" -> "vendorStatus.suspended" to "danger"
            "person" to "admin" -> "portalSearch.person.admin" to "navy"
            "person" to "store" -> "portalSearch.person.store" to ""
            "person" to "shopper" -> "portalSearch.person.shopper" to ""
            "return" to "requested" -> "returns.statusRequested" to "warning"
            "return" to "review" -> "returns.statusReview" to "warning"
            "return" to "approved" -> "returns.statusApproved" to "navy"
            "return" to "declined" -> "returns.statusDeclined" to "danger"
            "return" to "collected" -> "returns.statusCollected" to "navy"
            "return" to "refunded" -> "returns.statusRefunded" to "good"
            "return" to "exchanged" -> "returns.statusExchanged" to "good"
            "return" to "cancelled" -> "returns.statusCancelled" to ""
            "code" to "code" -> "portalSearch.code.code" to ""
            "code" to "card" -> "portalSearch.code.card" to "navy"
            else -> null
        }
    }
}
