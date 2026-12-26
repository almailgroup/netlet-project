package com.netlet.marketplace.ui.portal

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.netlet.marketplace.app.CopilotChat
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.model.CopilotAction
import com.netlet.marketplace.model.CopilotBrief
import com.netlet.marketplace.model.CopilotInsight
import com.netlet.marketplace.model.CopilotRules
import com.netlet.marketplace.model.PortalPage
import com.netlet.marketplace.model.SellerIdentity
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.net.PortalApi
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.assistant.FollowNewestWords
import com.netlet.marketplace.ui.assistant.ThinkingLine
import com.netlet.marketplace.ui.assistant.WrittenText
import com.netlet.marketplace.ui.assistant.answerGlass
import com.netlet.marketplace.ui.components.ChevronGlyph
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.components.SparkleGlyph
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Who the co-pilot is for: somebody the portal is open to who reads the
 * shelf, never a driver — the iPhone's rule for its sparkle beside the search.
 */
internal fun copilotFor(actor: SellerIdentity?, can: (SellerIdentity, String, Int?) -> Boolean): Boolean =
    actor != null && actor.inPortal && !actor.heldBack && actor.kind != "courier" && can(actor, "product.view", actor.ownVendor)

/** The sparkle beside the portal's search, which opens the co-pilot. */
@Composable
internal fun CopilotButton(go: Go) {
    val app = LocalApp.current
    if (!copilotFor(app.seller) { actor, capability, vendor -> app.reference.portal.can(actor, capability, vendor) }) return
    var open by remember { mutableStateOf(false) }
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(Brand.surface).border(1.dp, Brand.cardLine, CircleShape)
            .clickable { open = true }
            .semantics { role = Role.Button; contentDescription = app.t("shell.copilot") }
            .testTag("portal-copilot-button"),
        contentAlignment = Alignment.Center,
    ) { SparkleGlyph(18.dp, Series.indigo) }
    if (open) CopilotSheet(go) { open = false }
}

/**
 * The portal's co-pilot, the iPhone's `CopilotSheet` and the website's
 * `CopilotPanel`: the brief first, which needs no model — what has run out,
 * what runs out this week, what waits, how sales are going, each with the one
 * act that answers it — then, while NetLet AI is on, a question box with a
 * few questions to start from. **A proposal is done only on Confirm**:
 * opening a page is a press; a reorder point asks first, saying what will
 * change, then calls the stock page's own procedure, which asks its
 * permission again.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CopilotSheet(go: Go, onClose: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val chat = remember { CopilotChat(app.client) { app.showsAnswersAtOnce() } }
    var brief by remember { mutableStateOf<CopilotBrief?>(null) }
    var briefFailed by remember { mutableStateOf<ApiError?>(null) }
    var briefTries by remember { mutableIntStateOf(0) }
    var draft by remember { mutableStateOf("") }
    val box = remember { FocusRequester() }
    val list = rememberLazyListState()
    LaunchedEffect(briefTries) {
        try {
            brief = app.client.call(PortalApi.copilotBrief)
            briefFailed = null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            if (brief == null) briefFailed = failure.asApiError()
        }
    }
    // The newest words in view as a question and its answer arrive.
    val newest = chat.turns.lastOrNull()
    if (newest != null) FollowNewestWords(list, chat.turns.size, newest.text.length, newest.writing to chat.asking)
    // With the keyboard up the questions to ask step aside: the box and the answer need the room.
    val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    fun send(text: String) {
        scope.launch {
            if (chat.send(text, app.language.code)) draft = "" else if (chat.problem != null) runCatching { box.requestFocus() }
        }
    }

    fun leave(path: String) {
        onClose()
        go.portal(path)
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(PortalGround).statusBarsPadding().navigationBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().background(Brand.surface).padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(app.t("copilot.title"), style = inter(17.sp, 800, Brand.navy), maxLines = 1, modifier = Modifier.weight(1f).semantics { heading() })
                if (chat.turns.isNotEmpty()) {
                    Text(
                        app.t("copilot.newChat"), style = inter(14.sp, 600, Brand.navy),
                        modifier = Modifier.clip(RoundedCornerShape(50)).clickable { chat.clear() }
                            .semantics { role = Role.Button }.padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
                Box(
                    Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClose).semantics { role = Role.Button; contentDescription = app.t("copilot.close") },
                    contentAlignment = Alignment.Center,
                ) { Text("×", style = inter(24.sp, 600, Brand.navy)) }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth().testTag("copilot-list"),
                state = list,
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item { Text(app.t("copilot.intro"), style = inter(13.sp, 400, Brand.body)) }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics { heading() }) {
                        SparkleGlyph(16.dp, Series.indigo)
                        Spacer(Modifier.width(8.dp))
                        Text(app.t("copilot.briefTitle"), style = inter(15.sp, 700, Brand.navy))
                    }
                }
                val shown = brief
                val failed = briefFailed
                when {
                    shown != null -> items(shown.insights) { insight -> InsightRow(insight, ::leave) }
                    failed != null -> item { LoadFailed(failed) { briefTries++ } }
                    else -> items(3) { Skeleton(Modifier.fillMaxWidth().height(62.dp).clip(RoundedCornerShape(14.dp))) }
                }
                if (shown != null && !shown.ask) item { NoModelNotice(app.t("copilot.noModel")) }
                if (shown?.ask == true) {
                    item { Text(app.t("copilot.askTitle"), style = inter(15.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() }) }
                    itemsIndexed(chat.turns) { _, turn -> TurnView(turn, ::leave) }
                    if (chat.asking) item {
                        ThinkingLine(app.t("copilot.thinking"))
                    }
                    if (chat.turns.isEmpty() && !chat.asking && !typing) item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            CopilotRules.suggestions(shown).forEach { key ->
                                Text(
                                    app.t(key), style = inter(13.sp, 600, Brand.navy),
                                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Brand.surface)
                                        .border(1.dp, Brand.cardLine, RoundedCornerShape(50)).clickable { send(app.t(key)) }
                                        .semantics { role = Role.Button }.padding(horizontal = 12.dp, vertical = 9.dp),
                                )
                            }
                        }
                    }
                }
            }
            if (brief?.ask == true) {
                Column(
                    Modifier.fillMaxWidth().background(Brand.surface).padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
                    chat.problem?.let { Text(app.t(it), style = inter(12.sp, 600, Brand.danger), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                    Row(verticalAlignment = Alignment.Bottom) {
                        BasicTextField(
                            value = draft,
                            onValueChange = { draft = it; if (chat.problem != null) chat.problem = null },
                            textStyle = inter(15.sp, 400, Brand.ink),
                            cursorBrush = SolidColor(Brand.navy),
                            maxLines = 4,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = { send(draft) }),
                            modifier = Modifier.weight(1f).focusRequester(box).testTag("copilot-box")
                                .semantics { contentDescription = app.t("copilot.placeholder") },
                            decorationBox = { field ->
                                Box(
                                    Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(18.dp)).background(Brand.surface)
                                        .border(1.dp, if (chat.problem != null) Brand.danger else Brand.cardLine, RoundedCornerShape(18.dp))
                                        .padding(horizontal = 12.dp, vertical = 11.dp),
                                ) {
                                    // The hint wraps rather than being cut on a phone (the portal search boxes' rule).
                                    if (draft.isEmpty()) Text(app.t("copilot.placeholder"), style = inter(15.sp, 400, Brand.muted))
                                    field()
                                }
                            },
                        )
                        Spacer(Modifier.width(8.dp))
                        val ready = draft.isNotBlank() && !chat.busy
                        Box(
                            Modifier.size(44.dp).clip(CircleShape).background(if (ready) Brand.navyFill else Brand.chevron)
                                .clickable(enabled = !chat.busy) { send(draft) }
                                .semantics { role = Role.Button; contentDescription = app.t("copilot.send") }
                                .testTag("copilot-send"),
                            contentAlignment = Alignment.Center,
                        ) { Text("↑", style = inter(19.sp, 800, Color.White)) }
                    }
                }
            }
        }
    }
}

/** A note in the portal's quiet panel. */
@Composable
private fun NoModelNotice(text: String) {
    Text(
        text, style = inter(13.sp, 400, Brand.body),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.tint).padding(12.dp),
    )
}

/** A tone's mark, ink and plate (`PortalLook.insight`). */
private data class InsightTone(val mark: String, val ink: Color, val plate: Color)

private fun toneOf(tone: String): InsightTone = when (tone) {
    "good" -> InsightTone("✓", Brand.of(0xFF006300, 0xFFA5E9A5), Brand.of(0xFFE3F5E3, 0xFF1A3A1E))
    "warning" -> InsightTone("!", Brand.of(0xFF8A5A00, 0xFFE9D1A5), Brand.of(0xFFFFF4DC, 0xFF3D321A))
    "critical" -> InsightTone("!", Brand.of(0xFFB42318, 0xFFE9AAA5), Brand.of(0xFFFDECEA, 0xFF3D1E1A))
    else -> InsightTone("i", Brand.of(0xFF4338CA, 0xFFB7B4F5), Brand.of(0xFFEEF0FF, 0xFF20224A))
}

/** What a line of the brief says, its numbers and words filled in, an amount said as money. */
@Composable
internal fun insightWords(insight: CopilotInsight): String {
    val app = LocalApp.current
    val params = mutableListOf<Pair<String, Any>>()
    insight.params.forEach { (name, value) ->
        val text = value.content
        params += name to if (name == "amount") (Money.parse(text)?.let { app.money(it) } ?: text) else text
    }
    insight.words.orEmpty().forEach { (name, key) -> params += name to app.t(key) }
    return app.t(insight.key, *params.toTypedArray())
}

@Composable
private fun InsightRow(insight: CopilotInsight, leave: (String) -> Unit) {
    val app = LocalApp.current
    val tone = toneOf(insight.tone)
    Column(Modifier.fillMaxWidth().then(PortalCard).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.Top, modifier = Modifier.semantics(mergeDescendants = true) { }) {
            Box(Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(tone.plate), contentAlignment = Alignment.Center) {
                Text(tone.mark, style = inter(14.sp, 800, tone.ink))
            }
            Spacer(Modifier.width(10.dp))
            Text(insightWords(insight), style = inter(14.sp, 400, Brand.navy), modifier = Modifier.weight(1f).padding(top = 5.dp))
            insight.count?.let { count ->
                Spacer(Modifier.width(6.dp))
                Text(
                    latin("$count"), style = inter(12.sp, 700, Color.White),
                    modifier = Modifier.padding(top = 5.dp).clip(RoundedCornerShape(50)).background(Brand.navyFill).padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
        insight.action?.let { action -> Box(Modifier.padding(start = 40.dp)) { Proposal(action, leave) } }
    }
}

@Composable
private fun TurnView(turn: CopilotChat.Turn, leave: (String) -> Unit) {
    val app = LocalApp.current
    if (turn.role == "admin") {
        Row(Modifier.fillMaxWidth()) {
            Spacer(Modifier.weight(1f).widthIn(min = 40.dp))
            Text(
                turn.text, style = inter(14.sp, 400, Color.White),
                modifier = Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(16.dp)).background(Brand.navyFill)
                    .padding(horizontal = 12.dp, vertical = 9.dp)
                    .semantics { contentDescription = "${app.t("copilot.you")}: ${turn.text}" },
            )
        }
    } else {
        Column(
            Modifier.fillMaxWidth().answerGlass(18.dp).padding(horizontal = 14.dp, vertical = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val failed = turn.failedKey
            WrittenText(if (failed != null) app.t(failed) else turn.text, turn.writing, inter(14.sp, 400, if (failed != null) Brand.danger else Brand.navy))
            // What it proposes and where it came from follow the last letter.
            if (turn.writing) return@Column
            turn.actions.forEach { action -> Proposal(action, leave) }
            if (failed == null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SparkleGlyph(12.dp, Brand.muted)
                    Spacer(Modifier.width(6.dp))
                    Text(app.t("copilot.aiNote"), style = inter(11.sp, 400, Brand.muted))
                }
            }
        }
    }
}

/** A portal page's name from the menu, for "Open …". */
@Composable
private fun pageName(href: String): String {
    val app = LocalApp.current
    if (href == "/admin") return app.t("admin.overview")
    return app.reference.portal.menu.flatMap { it.links }.firstOrNull { it.href == href }?.let { app.t(it.label) } ?: href
}

/** One proposal: a page to open, or a reorder point set only after a second press. */
@Composable
private fun Proposal(action: CopilotAction, leave: (String) -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var asking by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val page = action.page
    if (action.kind == "open" && page != null) {
        val drawn = PortalPage.parse(page) != null
        SmallAct(app.t("copilot.actionOpen", "page" to pageName(page)), enabled = drawn, onward = true) { leave(page) }
        return
    }
    val variant = action.variantId
    val level = action.level
    if (action.kind != "reorder" || variant == null || level == null) return
    val params = arrayOf<Pair<String, Any>>("product" to (action.product ?: ""), "level" to latin("$level"))
    when {
        done -> Text(
            "✓ " + app.t("copilot.reorderDone", *params), style = inter(13.sp, 600, Brand.of(0xFF006300, 0xFFA5E9A5)),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        !asking -> SmallAct(app.t("copilot.actionReorder", *params)) { asking = true }
        else -> Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.of(0xFFEEF0FF, 0xFF20224A))
                .border(1.dp, Series.indigo.copy(alpha = 0.25f), RoundedCornerShape(12.dp)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(app.t("copilot.confirmReorder", *params), style = inter(13.sp, 400, Brand.navy))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAct(app.t("copilot.confirm"), primary = true, enabled = !busy) {
                    busy = true
                    scope.launch {
                        try {
                            app.client.call(PortalApi.setReorderPoint, PortalApi.reorderInput(variant, level))
                            done = true
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Throwable) {
                            app.toast(app.t(failure.asApiError().sayKey.takeIf { it != "error.serverProblem" } ?: "copilot.unavailable"))
                        } finally {
                            busy = false
                        }
                    }
                }
                SmallAct(app.t("common.cancel")) { asking = false }
            }
        }
    }
}

/** A small press; `onward` draws the chevron after its words (never typed, so the Arabic page turns it). */
@Composable
private fun SmallAct(label: String, primary: Boolean = false, enabled: Boolean = true, onward: Boolean = false, onClick: () -> Unit) {
    val ink = if (primary) Color.White else Brand.navy
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(if (primary) Brand.navyFill else Brand.tint)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics(mergeDescendants = true) { role = Role.Button }.padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = inter(13.sp, 600, ink))
        if (onward) {
            Spacer(Modifier.width(6.dp))
            ChevronGlyph(11.dp, ink)
        }
    }
}
