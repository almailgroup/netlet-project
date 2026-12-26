package com.netlet.marketplace.ui.assistant

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AnswerReader
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.ChatModel
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.model.ChatPiece
import com.netlet.marketplace.model.ChatText
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.net.GatewayRefusal
import com.netlet.marketplace.ui.LocalGo
import com.netlet.marketplace.ui.components.BulbGlyph
import com.netlet.marketplace.ui.components.CardGlyph
import com.netlet.marketplace.ui.components.CopyGlyph
import com.netlet.marketplace.ui.components.PencilGlyph
import com.netlet.marketplace.ui.components.RefreshGlyph
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.ScaleGlyph
import com.netlet.marketplace.ui.components.SearchGlyph
import com.netlet.marketplace.ui.components.ShareGlyph
import com.netlet.marketplace.ui.components.SparkleGlyph
import com.netlet.marketplace.ui.components.SpeakerGlyph
import com.netlet.marketplace.ui.components.TickGlyph
import com.netlet.marketplace.ui.components.TruckGlyph
import com.netlet.marketplace.ui.components.UndoGlyph
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** NetLet's assistant: a navy disc with a sparkle, the web's and the iPhone's mark. */
@Composable
fun AssistantMark(size: Dp = 40.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size).clearAndSetSemantics { }) {
        drawCircle(Brand.navyFill)
        val c = Offset(this.size.width / 2, this.size.height / 2)
        val r = this.size.minDimension * 0.25f
        fun star(centre: Offset, reach: Float) = Path().apply {
            moveTo(centre.x, centre.y - reach)
            quadraticTo(centre.x, centre.y, centre.x + reach, centre.y)
            quadraticTo(centre.x, centre.y, centre.x, centre.y + reach)
            quadraticTo(centre.x, centre.y, centre.x - reach, centre.y)
            quadraticTo(centre.x, centre.y, centre.x, centre.y - reach)
            close()
        }
        drawPath(star(Offset(c.x - r * 0.25f, c.y + r * 0.2f), r), Color.White)
        drawPath(star(Offset(c.x + r * 0.75f, c.y - r * 0.75f), r * 0.42f), Color.White)
    }
}

/**
 * "Need help?", floating at the page's end corner above the tab bar — the
 * web's and the iPhone's `ShopAssistantButton`: drawn only while the shop's
 * conversations are on, folded to its mark where a page wants the corner, a
 * dot while an answer waits unread.
 */
@Composable
fun ShopAssistantButton(product: Product?, folded: Boolean, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    if (!app.aiChat || app.chatOpen) return
    val name = app.t("shopChat.needHelpName") + if (app.chatUnread) ", " + app.t("shopChat.unread") else ""
    Row(
        modifier.shadow(8.dp, CircleShape).clip(CircleShape).background(Brand.surface).border(1.dp, Brand.cardLine, CircleShape)
            .clickable { app.openChat(product) }
            .semantics(mergeDescendants = true) { role = Role.Button; contentDescription = name }
            .padding(start = 5.dp, top = 5.dp, bottom = 5.dp, end = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            AssistantMark(40.dp)
            if (app.chatUnread) Box(Modifier.align(Alignment.TopEnd).size(11.dp).background(Brand.orange, CircleShape).border(1.5.dp, Brand.navy, CircleShape))
        }
        // "Need help?" narrows to nothing and fades as the pill folds to its mark,
        // going out toward the screen's end edge it is held at (the web's `.assistant-label`).
        androidx.compose.animation.AnimatedVisibility(
            // Read here, so the tab bar's flip redraws this button and not the shell.
            visible = !folded && !app.tabBarAway,
            enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.expandHorizontally(expandFrom = Alignment.Start),
            exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.shrinkHorizontally(shrinkTowards = Alignment.Start),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(10.dp))
                Text(app.t("shopChat.needHelp"), style = inter(15.sp, 700, Brand.navy), maxLines = 1, modifier = Modifier.clearAndSetSemantics { })
                Spacer(Modifier.width(11.dp))
            }
        }
    }
}

/**
 * The conversation, a sheet over the page — the iPhone's `ShopChatSheet`: a
 * header saying the answers are a model's, a welcome before anything is
 * asked, each answer as it streams with its shelves once it is whole, the
 * questions to ask next above the box, and the box.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ShopChatSheet() {
    val app = LocalApp.current
    if (!app.chatOpen) return
    val chat = app.shopChat
    var draft by rememberSaveable { mutableStateOf("") }
    /* The shopper's question being edited: sending replaces it and what follows. */
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val list = rememberLazyListState()
    val reader = AnswerReader.of(LocalContext.current)
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(Unit) { app.chatUnread = false }
    DisposableEffect(Unit) { onDispose { reader.stop() } }
    val last = chat.messages.lastOrNull()
    FollowNewestWords(list, chat.messages.size, last?.text?.length ?: 0, last?.state)
    // With the keyboard up the questions to ask step aside: the box and the answer need the room.
    val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    // An answer that comes whole is felt, as on the iPhone.
    LaunchedEffect(last?.id, last?.state) {
        if (last != null && !last.fromShopper && last.state == "done" && last.text.isNotEmpty()) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }
    // The question being edited went with the conversation it was in.
    LaunchedEffect(chat.messages.map { it.id }) {
        if (editing != null && chat.messages.none { it.id == editing }) editing = null
    }
    fun send(text: String) {
        if (chat.busy) return
        val target = editing
        val sent = if (target != null) chat.resend(target, text) else chat.send(text)
        if (sent) {
            draft = ""
            editing = null
            reader.stop()
        }
    }
    val starterKeys = if (chat.product != null) listOf("shopChat.askProduct", "shopChat.askUse", "shopChat.askCompare", "shopChat.askDelivery")
    else listOf("shopChat.askFind", "shopChat.askDelivery", "shopChat.askReturns", "shopChat.askPay")
    val starters = starterKeys.map { app.t(it) }
    ModalBottomSheet(onDismissRequest = { app.chatOpen = false }, sheetState = sheet, containerColor = Brand.ground) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f).imePadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                AssistantMark(36.dp)
                Column(Modifier.weight(1f).padding(horizontal = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(app.t("shopChat.title"), style = inter(16.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
                    Text(app.t("shopChat.note"), style = inter(12.sp, 400, Brand.body))
                }
                if (chat.messages.isNotEmpty()) {
                    HeaderButton(app.t("shopChat.newChat")) { reader.stop(); chat.reset(); draft = ""; editing = null }
                }
                HeaderButton(app.t("common.close"), app.t("shopChat.close")) { app.chatOpen = false }
            }
            HorizontalDivider(color = Brand.cardLine)
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                state = list,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                chat.product?.let { brief ->
                    item(key = "product") {
                        Row(
                            Modifier.background(Brand.surface, CircleShape).padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(app.t("shopChat.aboutProduct"), style = inter(12.sp, 600, Brand.muted))
                            Text(brief.title, style = inter(13.sp, 600, Brand.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (chat.messages.isEmpty()) {
                    item(key = "welcome") {
                        Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            AssistantMark(58.dp)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                greeting(app, app.session.user?.name),
                                style = inter(21.sp, 700, Brand.navy), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier.semantics { heading() },
                            )
                            Text(app.t("shopChat.welcome"), style = inter(16.sp, 600, Brand.navy))
                            Text(app.t("shopChat.greeting"), style = inter(13.sp, 400, Brand.body), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    }
                }
                items(chat.messages, key = { it.id }) { message ->
                    MessageRow(
                        chat, message, editing = editing,
                        onEdit = { editing = message.id; draft = message.text },
                    )
                }
            }
            Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!chat.busy && !typing) {
                    if (chat.messages.isEmpty()) {
                        StarterCards(starterKeys.zip(starters), app.t("shopChat.suggestions")) { send(it) }
                    } else {
                        val (questions, followUps) = chat.offer(starters)
                        SuggestionsRow(questions, app.t(if (followUps) "shopChat.followUps" else "shopChat.suggestions")) { send(it) }
                    }
                }
                if (editing != null) {
                    Row(
                        Modifier.fillMaxWidth().background(Brand.surface, RoundedCornerShape(14.dp)).border(1.dp, Brand.cardLine, RoundedCornerShape(14.dp))
                            .padding(start = 12.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PencilGlyph(14.dp, Brand.navy)
                        Text(app.t("shopChat.editing"), style = inter(13.sp, 600, Brand.navy), modifier = Modifier.weight(1f))
                        Text(
                            app.t("common.cancel"), style = inter(13.sp, 700, Brand.navy),
                            modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { editing = null; draft = "" }
                                .semantics { role = Role.Button }.heightIn(min = 44.dp).padding(horizontal = 10.dp, vertical = 12.dp),
                        )
                    }
                }
                Composer(chat, draft, app.t("shopChat.placeholder"), app.t("shopChat.inputLabel"), { draft = it; if (chat.error != null && chat.failed == null) chat.dismissError() }) { send(draft) }
            }
        }
    }
}

/**
 * Keeps the newest words in view while the reader is at the foot, and lets go
 * the moment they drag up — typed a letter at a time, an answer that always
 * followed could never be scrolled back through. Back at the foot it follows
 * again, and a new question always goes to its own answer.
 */
@Composable
internal fun FollowNewestWords(list: LazyListState, turns: Int, letters: Int, state: Any?) {
    val foot = remember { booleanArrayOf(true) }
    LaunchedEffect(list) {
        list.interactionSource.interactions.collect { if (it is DragInteraction.Start) foot[0] = false }
    }
    LaunchedEffect(list) {
        snapshotFlow { !list.isScrollInProgress && !list.canScrollForward }.collect { if (it) foot[0] = true }
    }
    LaunchedEffect(turns) { foot[0] = true }
    LaunchedEffect(turns, letters, state) {
        val end = list.layoutInfo.totalItemsCount - 1
        // Past the last item's own height: its foot is what is being written.
        if (foot[0] && end >= 0) list.scrollToItem(end, 100_000)
    }
}

/**
 * "Good evening, Noura" by the shopper's own clock and first name, or the
 * plain greeting with none (`partOfDay`, `greetingName`).
 */
internal fun greeting(app: AppModel, name: String?): String {
    val part = ChatText.partOfDay(java.time.LocalTime.now().hour)
    val first = ChatText.greetingName(name)
    val key = when (part) { "morning" -> "shopChat.goodMorning"; "afternoon" -> "shopChat.goodAfternoon"; else -> "shopChat.goodEvening" }
    return if (first != null) app.t(key, "name" to "\u2068$first\u2069") else app.t(key + "Plain")
}

/** The welcome's four questions to start from, two by two, each with its picture. */
@Composable
internal fun StarterCards(cards: List<Pair<String, String>>, label: String, onAsk: (String) -> Unit) {
    Column(Modifier.semantics { contentDescription = label }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in cards.chunked(2)) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((key, text) in row) {
                    Row(
                        Modifier.weight(1f).fillMaxHeight().heightIn(min = 58.dp).clip(RoundedCornerShape(18.dp))
                            .background(Brand.surface).border(1.dp, Brand.cardLine, RoundedCornerShape(18.dp))
                            .clickable { onAsk(text) }.semantics(mergeDescendants = true) { role = Role.Button }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(Modifier.size(32.dp).background(Brand.tint, CircleShape), contentAlignment = Alignment.Center) { StarterGlyph(key) }
                        Text(text, style = inter(13.sp, 600, Brand.navy))
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun StarterGlyph(key: String) = when (key) {
    "shopChat.askProduct" -> SparkleGlyph(16.dp, Brand.navy)
    "shopChat.askUse" -> BulbGlyph(16.dp)
    "shopChat.askCompare" -> ScaleGlyph(16.dp)
    "shopChat.askDelivery" -> TruckGlyph(16.dp, Brand.navy)
    "shopChat.askReturns" -> UndoGlyph(16.dp)
    "shopChat.askPay" -> CardGlyph(16.dp)
    else -> SearchGlyph(16.dp)
}

/** The questions to ask, one row above the box (`ChatSuggestions`). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SuggestionsRow(questions: List<String>, label: String, onAsk: (String) -> Unit) {
    if (questions.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = inter(12.sp, 600, Brand.muted))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (question in questions) {
                Text(
                    question, style = inter(13.sp, 500, Brand.navy),
                    modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(Brand.surface).border(1.dp, Brand.line, RoundedCornerShape(18.dp))
                        .clickable { onAsk(question) }.semantics { role = Role.Button }.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun HeaderButton(label: String, description: String = label, onClick: () -> Unit) {
    Text(
        label, style = inter(14.sp, 600, Brand.navy),
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick)
            .semantics { role = Role.Button; contentDescription = description }
            .heightIn(min = 44.dp).padding(horizontal = 10.dp, vertical = 12.dp),
    )
}

/** The box, its line saying what is wrong with a draft, and Send or Stop. */
@Composable
internal fun Composer(chat: ChatModel, draft: String, placeholder: String, label: String, onDraft: (String) -> Unit, onSend: () -> Unit) {
    val app = LocalApp.current
    val problem = chat.draftProblem(draft)
    val line = when {
        problem == "contact_details" -> app.t("ai.error.contact")
        problem == "too_large" -> app.t("ai.error.tooLarge")
        chat.error != null && chat.failed == null -> app.t(GatewayRefusal.keyFor(chat.error!!))
        else -> null
    }
    line?.let { Text(it, style = inter(13.sp, 500, Brand.danger)) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Brand.surface).border(1.dp, Brand.line, RoundedCornerShape(22.dp))
            .padding(start = 14.dp, end = 5.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f).padding(vertical = 8.dp)) {
            if (draft.isEmpty()) Text(placeholder, style = inter(15.sp, 400, Brand.muted), maxLines = 1)
            BasicTextField(
                value = draft, onValueChange = onDraft,
                textStyle = inter(15.sp, 400, Brand.ink).copy(textDirection = androidx.compose.ui.text.style.TextDirection.Content),
                maxLines = 5,
                cursorBrush = SolidColor(Brand.navy),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSend() }),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
            )
        }
        val stopping = chat.busy
        Box(contentAlignment = Alignment.Center) {
            if (stopping) ThinkingRing(40.dp)
            Box(
                Modifier.size(if (stopping) 31.dp else 40.dp).clip(CircleShape).background(if (stopping || problem == null) Brand.navyFill else Brand.line)
                    .clickable(enabled = stopping || problem == null) { if (stopping) chat.stop() else onSend() }
                    .semantics { role = Role.Button; contentDescription = app.t(if (stopping) "assistant.stop" else "shopChat.send") },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(18.dp)) {
                    if (stopping) {
                        drawRoundRect(Color.White, topLeft = Offset(size.width * 0.22f, size.height * 0.22f), size = androidx.compose.ui.geometry.Size(size.width * 0.56f, size.height * 0.56f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f))
                    } else {
                        val u = size.width / 24f
                        val path = Path().apply { moveTo(12f * u, 19f * u); lineTo(12f * u, 5f * u); moveTo(5.5f * u, 11f * u); lineTo(12f * u, 4.5f * u); lineTo(18.5f * u, 11f * u) }
                        drawPath(path, Color.White, style = Stroke(2.4f * u, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageRow(chat: ChatModel, message: ChatModel.Message, editing: Int?, onEdit: () -> Unit) {
    val app = LocalApp.current
    if (message.fromShopper) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Spacer(Modifier.weight(1f).widthIn(min = 40.dp))
                Text(
                    message.text, style = inter(15.sp, 400, Color.White),
                    modifier = Modifier.background(Brand.navyFill, RoundedCornerShape(20.dp))
                        .then(if (editing == message.id) Modifier.border(2.dp, Brand.orange, RoundedCornerShape(20.dp)) else Modifier)
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .semantics { contentDescription = app.t("shopChat.you") + " " + message.text },
                )
            }
            // The last question can be put back in the box and asked again, changed.
            if (message.id == chat.messages.lastOrNull { it.fromShopper }?.id && !chat.busy && editing == null) {
                Row(
                    Modifier.clip(CircleShape).background(Brand.surface).border(1.dp, Brand.cardLine, CircleShape).clickable(onClick = onEdit)
                        .semantics(mergeDescendants = true) { role = Role.Button }.heightIn(min = 36.dp).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PencilGlyph(13.dp, Brand.navy)
                    Text(app.t("shopChat.edit"), style = inter(12.sp, 600, Brand.navy))
                }
            }
        }
        return
    }
    val failed = chat.failed?.id == message.id
    if (message.text.isEmpty()) {
        // The ball stands where the assistant's mark will.
        if (message.state == "streaming") ThinkingLine(app.t("shopChat.thinking"))
        if (message.state == "streaming" || !failed) return
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AssistantMark(28.dp)
        Column(
            Modifier.weight(1f).answerGlass().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (message.text.isNotEmpty()) {
                ChatAnswer(
                    message,
                    onRegenerate = if (message.id == chat.messages.lastOrNull()?.id && !chat.busy && message.state == "done") ({ chat.retry() }) else null,
                )
            }
            if (failed) {
                Text(app.t(GatewayRefusal.keyFor(chat.error ?: "model_unavailable")), style = inter(13.sp, 500, Brand.danger))
                Text(
                    app.t("shopChat.retry"), style = inter(13.sp, 600, Brand.navy),
                    modifier = Modifier.clip(CircleShape).border(1.dp, Brand.line, CircleShape).clickable { chat.retry() }
                        .semantics { role = Role.Button }.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
    }
}

/** An answer: its words, its shelves once it is whole, and that it came from a model, with Copy. */
@Composable
internal fun ChatAnswer(message: ChatModel.Message, note: String = "shopChat.generated", onRegenerate: (() -> Unit)? = null) {
    val app = LocalApp.current
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val reader = AnswerReader.of(context)
    val scope = rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }
    val streaming = message.state == "streaming"
    val pieces = ChatText.pieces(message.text, streaming)
    val searches = pieces.filterIsInstance<ChatPiece.Search>().map { it.term }
    val words = pieces.filterIsInstance<ChatPiece.Text>().joinToString("\n\n") { it.text }
    val blocks = words.split(Regex("\\n{2,}")).map { it.trim() }.filter { it.isNotEmpty() }
    blocks.forEachIndexed { at, block ->
        val writing = streaming && at == blocks.lastIndex
        val lines = block.lines()
        if (lines.all { it.trimStart().startsWith("- ") || it.trimStart().startsWith("• ") || it.trimStart().startsWith("* ") }) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                lines.forEachIndexed { line, item ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("•", style = inter(15.sp, 400, Brand.body))
                        WrittenText(item.trimStart().drop(2), writing && line == lines.lastIndex, inter(15.sp, 400, Brand.ink))
                    }
                }
            }
        } else {
            WrittenText(block, writing, inter(15.sp, 400, Brand.ink))
        }
    }
    if (searches.isNotEmpty() && !streaming) {
        Column(Modifier.semantics { contentDescription = app.t("assistant.searchesLabel") }, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (term in searches) SearchShelf(term)
        }
    }
    if (message.state == "blocked") Text(app.t("assistant.blocked"), style = inter(13.sp, 400, Brand.body))
    if (message.state == "stopped") Text(app.t("assistant.stopped"), style = inter(13.sp, 400, Brand.body))
    if (!streaming) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(app.t(note), style = inter(12.sp, 400, Brand.body), modifier = Modifier.weight(1f))
            if (words.isNotEmpty()) {
                // Read aloud only with a voice on the phone for the page's language.
                if (reader.available(app.language)) {
                    val reading = reader.speaking == message.id
                    AnswerAction(app.t(if (reading) "shopChat.stopReading" else "shopChat.readAloud"), filled = reading, onClick = {
                        reader.toggle(message.id, ChatText.spokenAnswer(message.text), app.language)
                    }) {
                        if (reading) Box(Modifier.size(10.dp).background(Color.White, RoundedCornerShape(2.dp))) else SpeakerGlyph(16.dp)
                    }
                }
                AnswerAction(app.t("shopChat.share"), onClick = {
                    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(android.content.Intent.EXTRA_TEXT, words) }
                    runCatching { context.startActivity(android.content.Intent.createChooser(send, app.t("shopChat.share")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }) { ShareGlyph(16.dp) }
                AnswerAction(app.t(if (copied) "shopChat.copied" else "shopChat.copy"), onClick = {
                    clipboard.setText(AnnotatedString(words))
                    copied = true
                    scope.launch { delay(1600); copied = false }
                }) { if (copied) TickGlyph(16.dp, Brand.navy) else CopyGlyph(16.dp) }
                if (onRegenerate != null) {
                    AnswerAction(app.t("shopChat.regenerate"), onClick = { reader.stop(); onRegenerate() }) { RefreshGlyph(16.dp) }
                }
            }
        }
    }
}

/** An answer's small round action, named for TalkBack. */
@Composable
private fun AnswerAction(name: String, filled: Boolean = false, onClick: () -> Unit, glyph: @Composable () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onClick).semantics { role = Role.Button; contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            if (filled) Modifier.size(32.dp).background(Brand.navyFill, CircleShape) else Modifier.size(32.dp).answerGlass(16.dp),
            contentAlignment = Alignment.Center,
        ) { glyph() }
    }
}

/**
 * A search the model suggested, shown as NetLet's own shelf — never a product
 * the model named: the first four the shop's search finds, each opening its
 * page, with "See all"; one with nothing to choose goes in the bag from here.
 */
@Composable
private fun SearchShelf(term: String) {
    val app = LocalApp.current
    val go = LocalGo.current ?: return
    var products by remember(term) { mutableStateOf<List<Product>?>(null) }
    LaunchedEffect(term) {
        products = runCatching { app.client.call(Api.search, Api.Search(q = term, locale = app.language.code, limit = 4)).products }.getOrElse { emptyList() }
    }
    fun follow(open: () -> Unit) { app.chatOpen = false; open() }
    Column(
        Modifier.fillMaxWidth().answerGlass(16.dp).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "⁨$term⁩", style = inter(14.sp, 600, Brand.navy), maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable { follow { go.search(term) } }.semantics { role = Role.Button }.padding(vertical = 6.dp),
            )
            if (products?.isNotEmpty() == true) {
                Text(
                    app.t("shopChat.seeAll"), style = inter(13.sp, 600, Brand.accentInk),
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { follow { go.search(term) } }.semantics { role = Role.Button }.padding(6.dp),
                )
            }
        }
        val found = products
        when {
            found == null -> Row(Modifier.heightIn(min = 150.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                ThinkingBall(30.dp, searching = true)
                ThinkingWord(app.t("shopChat.searching"), after = 0)
            }
            found.isNotEmpty() -> LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(found, key = { it.id }) { product -> ShelfCard(product) { follow { go.product(product.handle) } } }
            }
        }
    }
}

@Composable
private fun ShelfCard(product: Product, open: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    Box {
        Column(Modifier.width(120.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = open), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            RemotePhoto(product.images.firstOrNull()?.url, null, Modifier.size(120.dp).clip(RoundedCornerShape(10.dp)).background(Color.White))
            Text(product.title, style = inter(12.sp, 600, Brand.ink), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(app.price(product.priceRange.min), style = inter(12.sp, 700, Brand.navy))
        }
        val variant = product.variants.singleOrNull()?.takeIf { it.availableForSale }
        if (variant != null) {
            val count = app.cart.quantityOf(variant.id)
            Box(
                Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-4).dp).size(44.dp).clickable {
                    scope.launch {
                        if (app.cart.add(variant).isFailure) app.toast(app.t("cart.addFailed"))
                    }
                }.semantics { role = Role.Button; contentDescription = app.t("card.addName", "name" to product.title) },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(30.dp).background(if (count > 0) Brand.navyFill else Brand.surface, CircleShape).border(if (count > 0) 0.dp else 1.dp, Brand.line, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (count > 0) Text(if (count > 99) "99+" else "$count", style = inter(12.sp, 700, Color.White))
                    else Text("+", style = inter(17.sp, 700, Brand.navy))
                }
            }
        }
    }
}
