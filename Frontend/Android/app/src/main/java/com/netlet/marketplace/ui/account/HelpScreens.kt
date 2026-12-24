package com.netlet.marketplace.ui.account

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.OrderPage
import com.netlet.marketplace.model.ShopContact
import com.netlet.marketplace.model.SupportConversation
import com.netlet.marketplace.model.SupportThread
import com.netlet.marketplace.net.AccountApi
import com.netlet.marketplace.net.SupportApi
import com.netlet.marketplace.ui.Answer
import com.netlet.marketplace.ui.BackChevron
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.TAB_BAR_ROOM
import com.netlet.marketplace.ui.components.CalmField
import com.netlet.marketplace.ui.components.CalmRim
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.rememberOwn
import com.netlet.marketplace.ui.rememberOwnState
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch


@Composable
private fun Top(title: String, go: Go) {
    Row(Modifier.statusBarsPadding().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        BackChevron { go.back() }
        Spacer(Modifier.width(12.dp))
        Text(title, style = inter(22.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
    }
}

fun topicWords(app: AppModel, topic: String): String = app.t("support.topic" + topic.replaceFirstChar { it.uppercase() })

fun supportStatusWords(app: AppModel, status: String): String = app.t(
    when (status) {
        "resolved" -> "support.statusResolved"
        "waiting" -> "support.statusWaiting"
        else -> "support.statusOpen"
    },
)

/** A box of several lines, the shop's calm field: its problem said under it once the press has asked. */
@Composable
fun MessageBox(label: String, value: String, onChange: (String) -> Unit, problem: String?) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = inter(14.sp, 600, Brand.ink))
        BasicTextField(
            value = value,
            onValueChange = onChange,
            textStyle = inter(16.sp, 400, Brand.ink),
            cursorBrush = SolidColor(Brand.navy),
            modifier = Modifier.fillMaxWidth().height(130.dp).clip(RoundedCornerShape(14.dp)).background(CalmField)
                .border(1.dp, if (problem != null) Brand.danger else CalmRim, RoundedCornerShape(14.dp)).padding(14.dp)
                .semantics { contentDescription = label; if (problem != null) error(problem) },
        )
        problem?.let { Text(it, style = inter(13.sp, 500, Brand.danger)) }
    }
}

/**
 * Help: ask NetLet (a topic, the order it is about, the message — answered
 * at once from the order's own facts, and by a person after), the
 * conversations so far, and the other ways to reach a person.
 */
@Composable
fun HelpScreen(go: Go) {
    val app = LocalApp.current
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val conversationsAnswer = rememberOwn("HelpScreen.conversations") { Answer<List<SupportConversation>>() }
    var conversations by conversationsAnswer
    var orders by rememberOwnState<OrderPage?>("HelpScreen.orders") { null }
    var contact by rememberOwnState<ShopContact?>("HelpScreen.contact") { null }
    var topic by rememberOwnState("HelpScreen.topic") { "order" }
    var orderReference by rememberOwnState<String?>("HelpScreen.orderReference") { null }
    var body by rememberOwnState("HelpScreen.body") { "" }
    var tried by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    suspend fun load() {
        conversationsAnswer.ask { app.client.call(SupportApi.mine) }
    }
    LaunchedEffect(Unit) {
        load()
        orders = runCatching { app.client.call(AccountApi.orders, AccountApi.OrderList(page = 1, pageSize = 10)) }.getOrNull()
        contact = runCatching { app.client.call(SupportApi.channels) }.getOrNull()
    }
    val problem = if (tried) SupportApi.messageProblem(body)?.let { app.t(it) } else null
    Column(
        Modifier.fillMaxSize().background(Brand.ground).verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = TAB_BAR_ROOM),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Top(app.t("support.section"), go)
        Column(Card, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(app.t("support.askTitle"), style = inter(18.sp, 700, Brand.ink))
            Text(app.t("support.askNote"), style = inter(14.sp, 400, Brand.body))
            Text(app.t("support.about"), style = inter(14.sp, 600, Brand.ink))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (choice in SupportApi.TOPICS) Pill(topicWords(app, choice), topic == choice) { topic = choice }
            }
            orders?.rows?.takeIf { it.isNotEmpty() }?.let { rows ->
                Text(app.t("support.whichOrder"), style = inter(14.sp, 600, Brand.ink))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill(app.t("support.noOrder"), orderReference == null) { orderReference = null }
                    for (order in rows) Pill(order.reference, orderReference == order.reference) { orderReference = order.reference }
                }
            }
            MessageBox(app.t("support.message"), body, { body = it }, problem)
            NavyButton(app.t("support.send"), Modifier.fillMaxWidth(), enabled = !busy) {
                tried = true
                if (SupportApi.messageProblem(body) != null) return@NavyButton
                busy = true
                scope.launch {
                    try {
                        val opened = app.client.call(SupportApi.open, SupportApi.Open(topic, orderReference, body.trim()))
                        body = ""
                        tried = false
                        go.supportThread(opened.id)
                    } catch (failure: Throwable) {
                        if (failure is kotlinx.coroutines.CancellationException) throw failure
                        app.toast(app.t(failure.asApiError().sayKey))
                    } finally { busy = false }
                }
            }
        }
        when (val current = conversations) {
            is LoadState.Loaded -> Column(Card) {
                if (current.data.isEmpty()) Text(app.t("support.none"), style = inter(14.sp, 400, Brand.body))
                current.data.forEachIndexed { index, conversation ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { go.supportThread(conversation.id) }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(topicWords(app, conversation.topic), style = inter(15.sp, 600, Brand.ink))
                            Text(supportStatusWords(app, conversation.status), style = inter(13.sp, 500, if (conversation.status == "resolved") Brand.success else Brand.navy))
                            Text(listOfNotNull(conversation.orderReference?.let { "⁦$it⁩" }, shopDate(conversation.lastMessageAt, app.language)).joinToString(" · "), style = inter(12.sp, 400, Brand.muted))
                        }
                        if (conversation.unread) Text(
                            app.t("support.newReply"),
                            style = inter(12.sp, 700, Color.White),
                            modifier = Modifier.background(Brand.navyFill, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 3.dp),
                        )
                    }
                    if (index < current.data.lastIndex) Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
                }
            }
            is LoadState.Failed -> LoadFailed(current.error) { scope.launch { load() } }
            else -> Skeleton(Modifier.fillMaxWidth().height(120.dp))
        }
        contact?.let { channels ->
            if (channels.phone != null || channels.email != null || channels.whatsapp != null) {
                Column(Card, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(app.t("support.otherChannels"), style = inter(16.sp, 700, Brand.ink))
                    channels.whatsapp?.let { number -> OutlineButton(app.t("support.whatsapp"), Modifier.fillMaxWidth()) { uri.openUri("https://wa.me/${number.filter(Char::isDigit)}") } }
                    channels.phone?.let { number -> OutlineButton(app.t("support.call") + " " + displayNumber(number), Modifier.fillMaxWidth()) { uri.openUri("tel:+${number.filter(Char::isDigit)}") } }
                    channels.email?.let { address -> OutlineButton(address, Modifier.fillMaxWidth()) { uri.openUri("mailto:$address") } }
                }
            }
        }
        if (app.isOn("articles")) GuidesShelf(go)
    }
}

/**
 * A number written the way it is read out: "+965 5080 8606" (the web's
 * `displayNumber`, the iPhone's `AccountNaming.readable`), a Kuwaiti number
 * with or without its country code. Any other number that starts with "+" is
 * isolated left to right, or the Arabic page put its "+" at the far end.
 */
fun displayNumber(raw: String): String {
    val digits = raw.filter(Char::isDigit)
    val kuwaiti = when {
        digits.length == 11 && digits.startsWith("965") -> digits.substring(3)
        digits.length == 8 && !raw.trim().startsWith("+") -> digits
        else -> null
    }
    if (kuwaiti != null) return "\u2066+965 ${kuwaiti.substring(0, 4)} ${kuwaiti.substring(4)}\u2069"
    val typed = raw.trim()
    return if (typed.startsWith("+")) "\u2066$typed\u2069" else typed
}

/**
 * A door and who is at it in one line, as the returns and dispatch desks
 * write it — `doorLine` in `Shared/commerce/orderReceipt.ts`: each piece kept
 * to itself and the number read out, or an Arabic desk read "96555512345+".
 */
fun doorLine(name: String?, phone: String?, address: String?, contactFirst: Boolean = false): String {
    fun own(text: String?) = text?.trim()?.takeIf { it.isNotEmpty() }?.let { "\u2068$it\u2069" }
    val number = phone?.takeIf { it.isNotBlank() }?.let { typed -> displayNumber(typed).let { if (it.startsWith("\u2066")) it else "\u2066$it\u2069" } }
    val contact = listOfNotNull(own(name), number)
    return (if (contactFirst) contact + listOfNotNull(own(address)) else listOfNotNull(own(address)) + contact).joinToString(" · ")
}

@Composable
private fun Pill(label: String, chosen: Boolean, onClick: () -> Unit) {
    Text(
        label,
        style = inter(14.sp, 600, if (chosen) Color.White else Brand.navy),
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (chosen) Brand.navyFill else Brand.surface)
            .border(1.dp, if (chosen) Brand.navyFill else Brand.line, RoundedCornerShape(50)).clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    )
}

/** One conversation: the shopper's words, the automatic answer said from its keys, NetLet's replies, and the reply box. */
@Composable
fun SupportThreadScreen(go: Go, id: Int) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val stateAnswer = rememberOwn("SupportThreadScreen.state") { Answer<SupportThread>() }
    var state by stateAnswer
    var body by rememberOwnState("SupportThreadScreen.body") { "" }
    var tried by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    suspend fun load() {
        stateAnswer.ask(id) { app.client.call(SupportApi.thread, SupportApi.RowId(id)) }
    }
    LaunchedEffect(id) { load() }
    val problem = if (tried) SupportApi.messageProblem(body)?.let { app.t(it) } else null
    Column(
        Modifier.fillMaxSize().background(Brand.ground).verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = TAB_BAR_ROOM),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Top(app.t("support.thread"), go)
        when (val current = state) {
            is LoadState.Loaded -> {
                val thread = current.data
                Text(
                    listOfNotNull(topicWords(app, thread.topic), thread.orderReference?.let { "⁦$it⁩" }, supportStatusWords(app, thread.status)).joinToString(" · "),
                    style = inter(14.sp, 500, Brand.body),
                )
                for (message in thread.messages) SupportBubble(app, message)
                MessageBox(app.t("support.reply"), body, { body = it }, problem)
                NavyButton(app.t("support.send"), Modifier.fillMaxWidth(), enabled = !busy) {
                    tried = true
                    if (SupportApi.messageProblem(body) != null) return@NavyButton
                    busy = true
                    scope.launch {
                        try {
                            app.client.call(SupportApi.reply, SupportApi.Reply(id, body.trim()))
                            body = ""
                            tried = false
                            app.toast(app.t("support.sent"))
                        } catch (failure: Throwable) {
                            if (failure is kotlinx.coroutines.CancellationException) throw failure
                            app.toast(app.t(failure.asApiError().sayKey))
                        } finally {
                            busy = false
                            load()
                        }
                    }
                }
            }
            is LoadState.Failed -> LoadFailed(current.error) { scope.launch { load() } }
            else -> Skeleton(Modifier.fillMaxWidth().height(200.dp))
        }
    }
}

/** One message of a conversation; `staffSide` draws it as NetLet reads it, NetLet's own replies on the reading side's end. */
@Composable
fun SupportBubble(app: AppModel, message: SupportThread.Message, staffSide: Boolean = false) {
    val mine = message.author == if (staffSide) "staff" else "shopper"
    val who = when (message.author) {
        "shopper" -> app.t(if (staffSide) "support.shopper" else "support.you")
        "automatic" -> app.t(if (staffSide) "support.automaticSent" else "support.automatic")
        "handover" -> app.t("support.handover.label")
        else -> app.t("support.netlet")
    }
    val words = message.body ?: message.answer.orEmpty().joinToString("\n\n") { part -> app.said(part.key, part.words) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        Column(
            Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(16.dp))
                .background(if (mine) Brand.navyFill else Brand.surface)
                .border(1.dp, if (mine) Brand.navyFill else Brand.cardLine, RoundedCornerShape(16.dp)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(who, style = inter(12.sp, 700, if (mine) Color.White.copy(alpha = 0.8f) else Brand.muted))
            Text(words, style = inter(15.sp, 400, if (mine) Color.White else Brand.ink))
            Text(shopDate(message.createdAt, app.language), style = inter(11.sp, 400, if (mine) Color.White.copy(alpha = 0.7f) else Brand.muted))
        }
    }
}
