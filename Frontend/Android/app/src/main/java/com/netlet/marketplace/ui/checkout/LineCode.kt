package com.netlet.marketplace.ui.checkout

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.model.CartItem
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/**
 * A store's or a product's discount code on one line at checkout (migration
 * 0074), the iPhone's `LineCodeRow` and the web's `LineCode`, on the owner's
 * word: "an Apply discount code option for each product … the discount
 * applies only to that product".
 *
 * Three states: "Apply discount code", which opens a box with Apply; the code
 * applied, with what it takes off this product and Remove; or a code that no
 * longer applies, with why and Remove — Place order then waits on it
 * (`checkout.codeProblem`). A refusal is said under the box and leaves the
 * line's earlier code on it. A line in a set takes none, its price being the
 * set's, and a line drawn before the server answered waits for its id.
 * Removing asks first, on the owner's word.
 */
@Composable
fun LineCodeRow(item: CartItem) {
    if (item.bundleName != null || item.lineId.startsWith("pending:")) return
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var open by remember(item.lineId) { mutableStateOf(false) }
    var draft by remember(item.lineId) { mutableStateOf("") }
    var busy by remember(item.lineId) { mutableStateOf(false) }
    var refusal by remember(item.lineId) { mutableStateOf<String?>(null) }
    var asking by remember(item.lineId) { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    fun say(key: String) = if (app.isWord(key)) app.t(key) else app.t("cart.updateFailed")
    fun apply() {
        if (busy) return
        val typed = draft.trim()
        if (typed.isEmpty()) {
            refusal = "checkout.lineCodeEmpty"
            runCatching { focus.requestFocus() }
            return
        }
        busy = true
        scope.launch {
            val reason = app.cart.setLineCode(item.lineId, typed)
            busy = false
            if (reason != null) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                refusal = reason
                runCatching { focus.requestFocus() }
            } else {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                open = false
                draft = ""
                refusal = null
            }
        }
    }
    val held = item.code
    val problem = item.codeProblem
    Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        when {
            held != null -> CodeChip(held.code, app.t("checkout.lineCodeOff", "amount" to app.money(held.amount)), false, busy) { asking = true }
            problem != null -> CodeChip(problem.code, say(problem.reason), true, busy) { asking = true }
            open -> {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LabeledField(
                        app.t("checkout.lineCodeLabel", "title" to item.title(app.language)),
                        draft,
                        { draft = it; refusal = null },
                        modifier = Modifier.weight(1f),
                        placeholder = app.t("checkout.lineCodeAdd"),
                        problem = refusal?.let { say(it) },
                        ltr = true,
                        focus = focus,
                        // The keyboard's own key applies it, as Apply does.
                        onSearch = { apply() },
                    )
                    Box(
                        Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).background(Brand.navyFill)
                            .clickable(enabled = !busy) { apply() }.semantics { role = Role.Button }.padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(app.t("checkout.lineCodeApply"), style = inter(14.sp, 700, Color.White))
                    }
                    Box(
                        Modifier.size(width = 40.dp, height = 48.dp).clip(RoundedCornerShape(12.dp))
                            .clickable { open = false; draft = ""; refusal = null }
                            .semantics { contentDescription = app.t("checkout.lineCodeCancel"); role = Role.Button },
                        contentAlignment = Alignment.Center,
                    ) { SmallCross(Brand.muted) }
                }
            }
            else -> Row(
                Modifier.heightIn(min = 36.dp).clip(RoundedCornerShape(8.dp))
                    .clickable { refusal = null; open = true }
                    .semantics(mergeDescendants = true) { role = Role.Button }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TicketGlyph(18.dp, Brand.accentInk)
                Text(app.t("checkout.lineCodeAdd"), style = inter(13.sp, 700, Brand.accentInk))
            }
        }
    }
    if (open && held == null && problem == null) {
        androidx.compose.runtime.LaunchedEffect(item.lineId) { runCatching { focus.requestFocus() } }
    }
    if (asking) {
        val code = held?.code ?: problem?.code.orEmpty()
        com.netlet.marketplace.ui.portal.AskFirst(
            title = app.t("remove.codeTitle"),
            body = app.t("remove.lineCodeBody", "code" to "⁦$code⁩"),
            confirm = app.t("remove.confirm"),
            danger = true,
            onDismiss = { asking = false },
        ) {
            asking = false
            busy = true
            scope.launch {
                val reason = app.cart.setLineCode(item.lineId, null)
                busy = false
                if (reason != null) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    app.toast(say(reason))
                }
            }
        }
    }
}

/** The code on the line: a tick or a cross, the code, what it does or why not, and Remove. */
@Composable
private fun CodeChip(code: String, text: String, problem: Boolean, busy: Boolean, onRemove: () -> Unit) {
    val app = LocalApp.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(if (problem) Brand.danger.copy(alpha = 0.08f) else Brand.successFill)
            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(20.dp).clip(CircleShape).background(if (problem) Brand.dangerSolid else Brand.successSolid).clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) { if (problem) SmallCross(Color.White, 8.dp) else SmallTick() }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("⁦$code⁩", style = inter(14.sp, 800, Brand.navy))
            Text(text, style = inter(12.sp, 600, if (problem) Brand.danger else Brand.success))
        }
        Box(
            Modifier.heightIn(min = 36.dp).widthIn(min = 44.dp).clip(RoundedCornerShape(10.dp))
                .clickable(enabled = !busy, onClickLabel = app.t("checkout.lineCodeRemoveName", "code" to code)) { onRemove() }
                .semantics { contentDescription = app.t("checkout.lineCodeRemoveName", "code" to code); role = Role.Button }
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(app.t("checkout.lineCodeRemove"), style = inter(13.sp, 700, Brand.navy))
        }
    }
}

/**
 * Each product's own code in the order's summary, named (the iPhone's
 * `codeRow`): "Code ⁦RICE10⁩" over the product, and what it takes off in green.
 */
@Composable
fun LineCodeSummaryRow(item: CartItem) {
    val app = LocalApp.current
    val code = item.code ?: return
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(app.t("checkout.lineCodeRow") + " ⁦${code.code}⁩", style = inter(14.sp, 400, Brand.body))
            Text(item.title(app.language), style = inter(12.sp, 400, Brand.muted), maxLines = 1)
        }
        Box(Modifier.width(8.dp))
        Text("−" + app.money(code.amount), style = inter(14.sp, 700, Brand.success))
    }
}

@Composable
private fun SmallTick() = Canvas(Modifier.size(10.dp)) {
    val p = Path().apply { moveTo(size.width * 0.15f, size.height * 0.55f); lineTo(size.width * 0.42f, size.height * 0.8f); lineTo(size.width * 0.88f, size.height * 0.22f) }
    drawPath(p, Color.White, style = Stroke(size.width * 0.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

@Composable
private fun SmallCross(ink: Color, edge: androidx.compose.ui.unit.Dp = 12.dp) = Canvas(Modifier.size(edge)) {
    val w = size.width * 0.16f
    drawLine(ink, Offset(size.width * 0.15f, size.height * 0.15f), Offset(size.width * 0.85f, size.height * 0.85f), w, StrokeCap.Round)
    drawLine(ink, Offset(size.width * 0.85f, size.height * 0.15f), Offset(size.width * 0.15f, size.height * 0.85f), w, StrokeCap.Round)
}
