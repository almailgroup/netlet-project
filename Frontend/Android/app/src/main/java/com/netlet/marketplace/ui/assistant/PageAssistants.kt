package com.netlet.marketplace.ui.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.ChatModel
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.model.ChatText
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.net.GatewayRefusal
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter

private val PanelShape = RoundedCornerShape(18.dp)

private fun Modifier.panel() =
    fillMaxWidth().clip(PanelShape).background(Brand.surface).border(1.dp, Brand.cardLine, PanelShape).padding(16.dp)

/**
 * "Ask about this product", after everything that buys — the web's
 * `ProductAssistant`, the iPhone's `ProductAssistantPanel`: answers from this
 * listing alone, its questions fitted to the product (what it is, the two its
 * department's shoppers ask first, the specifications where there are rows,
 * who it is for), the model's own follow-ups after an answer, and the box.
 */
@Composable
fun ProductAssistantPanel(product: Product) {
    val app = LocalApp.current
    if (!app.aiChat) return
    val chat = remember(product.id) { app.productChat(product) }
    var draft by rememberSaveable(product.id) { mutableStateOf("") }
    fun send(text: String) { if (chat.send(text)) draft = "" }
    Column(Modifier.panel(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            AssistantMark(32.dp)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(app.t("assistant.heading"), style = inter(16.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
                Text(app.t("assistant.note"), style = inter(12.sp, 400, Brand.muted))
            }
        }
        for (message in chat.messages) {
            when {
                message.fromShopper -> Text(
                    message.text, style = inter(14.sp, 600, Brand.navy),
                    modifier = Modifier.semantics { contentDescription = app.t("shopChat.you") + " " + message.text },
                )
                message.text.isNotEmpty() -> Column(
                    Modifier.fillMaxWidth().answerGlass(18.dp).padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ChatAnswer(
                        message, note = "assistant.generated",
                        onRegenerate = if (message.id == chat.messages.lastOrNull()?.id && !chat.busy && message.state == "done") ({ chat.retry() }) else null,
                    )
                }
                message.state == "streaming" -> ThinkingLine(app.t("assistant.thinking"))
            }
            if (message.id == chat.failed?.id) FailedLine(chat)
        }
        // With the keyboard up the questions to ask step aside.
        if (!chat.busy && WindowInsets.ime.getBottom(LocalDensity.current) == 0) {
            val brief = chat.product
            val starters = ChatText.suggestedQuestions(product.productType, brief?.specs?.isNotEmpty() == true, app.reference.rules.ai).map { app.t(it) }
            val (questions, followUps) = chat.offer(starters)
            SuggestionsRow(questions, app.t(if (followUps) "shopChat.followUps" else "assistant.suggestions")) { send(it) }
        }
        Composer(
            chat, draft, app.t("assistant.placeholder"), app.t("assistant.inputLabel"),
            { draft = it; if (chat.error != null && chat.failed == null) chat.dismissError() },
        ) { send(draft) }
    }
}

/**
 * The help page's box — the web's help assistant, the iPhone's `HelpAskBox`:
 * one question, one answer, from the help page's own answers and never from
 * the shopper's account.
 */
@Composable
fun HelpAskBox() {
    val app = LocalApp.current
    if (!app.aiChat) return
    val chat = remember { app.helpChat() }
    var draft by rememberSaveable { mutableStateOf("") }
    Column(Modifier.panel(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            AssistantMark(28.dp)
            Text(app.t("help.askTitle"), style = inter(17.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        }
        Text(app.t("help.askNote"), style = inter(13.sp, 400, Brand.body))
        Composer(
            chat, draft, app.t("help.askLabel"), app.t("help.askLabel"),
            { draft = it; if (chat.error != null && chat.failed == null) chat.dismissError() },
        ) { if (chat.send(draft)) draft = "" }
        chat.messages.lastOrNull { !it.fromShopper }?.let { answer ->
            when {
                answer.text.isNotEmpty() -> Column(
                    Modifier.fillMaxWidth().answerGlass(18.dp).padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ChatAnswer(
                        answer, note = "help.askAnswerNote",
                        onRegenerate = if (!chat.busy && answer.state == "done") ({ chat.retry() }) else null,
                    )
                }
                answer.state == "streaming" -> ThinkingLine(app.t("shopChat.thinking"))
                answer.state == "failed" -> FailedLine(chat)
            }
        }
    }
}

/** An answer that did not come: what went wrong, and Try again in its place. */
@Composable
private fun FailedLine(chat: ChatModel) {
    val app = LocalApp.current
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(app.t(GatewayRefusal.keyFor(chat.error ?: "model_unavailable")), style = inter(13.sp, 500, Brand.danger), modifier = Modifier.weight(1f))
        Text(
            app.t("shopChat.retry"), style = inter(13.sp, 600, Brand.navy),
            modifier = Modifier.clip(CircleShape).border(1.dp, Brand.line, CircleShape).clickable { chat.retry() }
                .semantics { role = Role.Button }.padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}
