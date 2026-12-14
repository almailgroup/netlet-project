package com.netlet.marketplace.ui.account

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.ChangeQuote
import com.netlet.marketplace.model.OrderDetail
import com.netlet.marketplace.model.OrderLine
import com.netlet.marketplace.model.OrderSelection
import com.netlet.marketplace.model.SavedAddress
import com.netlet.marketplace.net.AccountApi
import com.netlet.marketplace.net.AfterSalesApi
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.net.SelfHelpApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.components.ChoiceCircle
import com.netlet.marketplace.ui.components.Chosen
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.PinGlyph
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/*
 * Edit order, the iPhone's and the web's: an opened order shows its items
 * alone, with "Edit order" at the start of the row over them. Pressed, the
 * All circle and every item's circle come out and the button reads Done; once
 * anything is chosen a bar offers every act the chosen items allow
 * (`OrderSelection`), each the item's own procedure, which asks again under a
 * lock. Nothing on the page decides.
 */

/** The row over the items: the All circle while editing, then Edit order or Done, and what to do next. */
@Composable
fun EditOrderRow(detail: OrderDetail, editing: Boolean, chosen: Set<Int>, onEdit: () -> Unit, onChooseAll: (Boolean) -> Unit) {
    val app = LocalApp.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (editing) {
                val state = when (OrderSelection.state(detail.lines.map { it.id }, chosen)) {
                    OrderSelection.State.NONE -> Chosen.NONE
                    OrderSelection.State.SOME -> Chosen.SOME
                    OrderSelection.State.ALL -> Chosen.ALL
                }
                ChoiceCircle(state, app.t("orders.chooseAllItems"), word = app.t("cart.chooseAll")) { onChooseAll(it) }
            }
            EditOrderButton(editing, onEdit)
        }
        // The bar is the one way to the order's acts: said while editing and nothing is chosen yet.
        if (editing && chosen.isEmpty()) Text(app.t("orders.chooseHint"), style = inter(13.sp, 400, Brand.muted))
        detail.cancelRefusal?.let { Text(app.t(it), style = inter(13.sp, 400, Brand.muted)) }
    }
}

/** "Edit order" with a pencil, or "Done" with a tick on navy while editing. */
@Composable
fun EditOrderButton(editing: Boolean, onClick: () -> Unit) {
    val app = LocalApp.current
    val ink = if (editing) Color.White else Brand.navy
    Row(
        Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(50)).clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { role = Role.Button }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.heightIn(min = 36.dp).clip(RoundedCornerShape(50)).background(if (editing) Brand.navyFill else Brand.surface)
                .border(1.dp, if (editing) Brand.navyFill else Brand.line, RoundedCornerShape(50)).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Canvas(Modifier.size(15.dp)) {
                if (editing) {
                    tick(ink)
                } else {
                    pencil(ink)
                }
            }
            Text(app.t(if (editing) "orders.editDone" else "orders.editOrder"), style = inter(14.sp, 600, ink), maxLines = 1)
        }
    }
}

/**
 * The bar of the chosen items — the iPhone's `ChosenItemsBar`: how many are
 * chosen, Close, and every act they allow in rows of four, each saying how
 * many of the chosen it is about when that is not all of them. It sits over
 * the tab bar; the page keeps room under its last card for it.
 */
@Composable
fun ChosenItemsBar(offers: List<OrderSelection.Offer>, chosenCount: Int, onClose: () -> Unit, run: (OrderSelection.Offer) -> Unit, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val barName = app.t("orders.chosenBar")
    Column(
        modifier.fillMaxWidth().shadow(10.dp, RoundedCornerShape(24.dp), clip = false).clip(RoundedCornerShape(24.dp))
            .background(Brand.surface).border(1.dp, Brand.cardLine, RoundedCornerShape(24.dp))
            .semantics { contentDescription = barName }.padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(app.t("orders.chosenCount", "count" to chosenCount), style = inter(13.sp, 800, Brand.navy), maxLines = 1, modifier = Modifier.weight(1f))
            Row(
                Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(50)).clickable(onClick = onClose)
                    .semantics(mergeDescendants = true) { role = Role.Button }.padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier.heightIn(min = 34.dp).clip(RoundedCornerShape(50)).background(Brand.tint).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Canvas(Modifier.size(12.dp)) { cross(Brand.navy) }
                    Text(app.t("orders.chosenClear"), style = inter(13.sp, 700, Brand.navy))
                }
            }
        }
        // Rows of four that wrap, never a sideways scroll: with every item chosen there can be eight.
        offers.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                row.forEach { offer -> Act(offer, chosenCount, Modifier.weight(1f)) { run(offer) } }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun Act(offer: OrderSelection.Offer, chosenCount: Int, modifier: Modifier, onClick: () -> Unit) {
    val app = LocalApp.current
    val some = chosenCount > 1 && offer.lineIds.size < chosenCount
    val danger = offer.action == OrderSelection.Action.CANCEL_ITEMS || offer.action == OrderSelection.Action.CANCEL_ORDER
    val label = app.t(OrderSelection.key(offer)) + if (some) " (${offer.lineIds.size})" else ""
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { role = Role.Button }.padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(if (danger) Brand.dangerSolid else Brand.tint),
            contentAlignment = Alignment.Center,
        ) { ActGlyph(offer.action, if (danger) Color.White else Brand.navy, app.language.isRightToLeft) }
        Text(label, style = inter(12.sp, 700, if (danger) Brand.danger else Brand.navy), textAlign = TextAlign.Center, maxLines = 2)
    }
}

private fun DrawScope.u(value: Float) = size.width * value / 24f
private fun DrawScope.pen() = Stroke(width = size.width * 2f / 24f, cap = StrokeCap.Round, join = StrokeJoin.Round)

private fun DrawScope.tick(ink: Color) {
    drawPath(Path().apply { moveTo(u(4f), u(12.5f)); lineTo(u(9.5f), u(18f)); lineTo(u(20f), u(6f)) }, ink, style = pen())
}

private fun DrawScope.cross(ink: Color) {
    drawLine(ink, Offset(u(5f), u(5f)), Offset(u(19f), u(19f)), u(2.6f), StrokeCap.Round)
    drawLine(ink, Offset(u(19f), u(5f)), Offset(u(5f), u(19f)), u(2.6f), StrokeCap.Round)
}

private fun DrawScope.pencil(ink: Color) {
    drawPath(
        Path().apply {
            moveTo(u(4f), u(20f)); lineTo(u(4.8f), u(16f)); lineTo(u(16f), u(4.8f)); lineTo(u(19.2f), u(8f)); lineTo(u(8f), u(19.2f)); close()
            moveTo(u(13.6f), u(7.2f)); lineTo(u(16.8f), u(10.4f))
        },
        ink, style = pen(),
    )
}

/** Each act's picture, drawn on a 24 grid in the bar's navy (white on red for a cancel); the way back turns with the page. */
@Composable
private fun ActGlyph(action: OrderSelection.Action, ink: Color, rightToLeft: Boolean) {
    val turns = rightToLeft && (action == OrderSelection.Action.RETURN || action == OrderSelection.Action.REFUND)
    if (action == OrderSelection.Action.ADDRESS) {
        PinGlyph(20.dp, ink)
        return
    }
    Canvas(Modifier.size(20.dp).graphicsLayer { if (turns) scaleX = -1f }.clearAndSetSemantics { }) {
        val pen = pen()
        when (action) {
            OrderSelection.Action.VIEW -> {
                drawPath(Path().apply { moveTo(u(2f), u(12f)); cubicTo(u(5f), u(6f), u(19f), u(6f), u(22f), u(12f)); cubicTo(u(19f), u(18f), u(5f), u(18f), u(2f), u(12f)); close() }, ink, style = pen)
                drawCircle(ink, u(3f), Offset(u(12f), u(12f)), style = pen)
            }
            OrderSelection.Action.RETURN, OrderSelection.Action.REFUND -> drawPath(
                Path().apply {
                    moveTo(u(9f), u(5f)); lineTo(u(4f), u(10f)); lineTo(u(9f), u(15f))
                    moveTo(u(4f), u(10f)); lineTo(u(14f), u(10f)); cubicTo(u(18f), u(10f), u(20f), u(12.5f), u(20f), u(15f)); cubicTo(u(20f), u(17.5f), u(18f), u(20f), u(14f), u(20f)); lineTo(u(11f), u(20f))
                },
                ink, style = pen,
            )
            OrderSelection.Action.WARRANTY -> {
                drawPath(Path().apply { moveTo(u(12f), u(3f)); lineTo(u(19.5f), u(6f)); lineTo(u(19.5f), u(11.5f)); cubicTo(u(19.5f), u(16f), u(16f), u(19.5f), u(12f), u(21f)); cubicTo(u(8f), u(19.5f), u(4.5f), u(16f), u(4.5f), u(11.5f)); lineTo(u(4.5f), u(6f)); close() }, ink, style = pen)
                drawPath(Path().apply { moveTo(u(8.5f), u(12f)); lineTo(u(11f), u(14.5f)); lineTo(u(15.5f), u(9.5f)) }, ink, style = pen)
            }
            OrderSelection.Action.QUANTITY, OrderSelection.Action.MODIFY -> {
                drawRoundRect(ink, topLeft = Offset(u(3.5f), u(5f)), size = androidx.compose.ui.geometry.Size(u(15f), u(15.5f)), cornerRadius = androidx.compose.ui.geometry.CornerRadius(u(2.5f)), style = pen)
                drawPath(Path().apply { moveTo(u(10f), u(14f)); lineTo(u(10.6f), u(11.4f)); lineTo(u(18.5f), u(3.5f)); lineTo(u(20.5f), u(5.5f)); lineTo(u(12.6f), u(13.4f)); close() }, ink, style = pen)
            }
            OrderSelection.Action.RATE -> drawPath(
                Path().apply {
                    moveTo(u(12f), u(3f)); lineTo(u(14.7f), u(8.7f)); lineTo(u(21f), u(9.4f)); lineTo(u(16.3f), u(13.7f)); lineTo(u(17.6f), u(20f))
                    lineTo(u(12f), u(16.9f)); lineTo(u(6.4f), u(20f)); lineTo(u(7.7f), u(13.7f)); lineTo(u(3f), u(9.4f)); lineTo(u(9.3f), u(8.7f)); close()
                },
                ink, style = pen,
            )
            OrderSelection.Action.BUY_AGAIN -> {
                drawPath(Path().apply { moveTo(u(5f), u(8f)); lineTo(u(19f), u(8f)); lineTo(u(18f), u(21f)); lineTo(u(6f), u(21f)); close() }, ink, style = pen)
                drawPath(Path().apply { moveTo(u(8.5f), u(8f)); lineTo(u(8.5f), u(6.5f)); cubicTo(u(8.5f), u(2f), u(15.5f), u(2f), u(15.5f), u(6.5f)); lineTo(u(15.5f), u(8f)) }, ink, style = pen)
            }
            OrderSelection.Action.HELP -> {
                drawCircle(ink, u(9.5f), Offset(u(12f), u(12f)), style = pen)
                drawPath(Path().apply { moveTo(u(9.3f), u(9.3f)); cubicTo(u(9.3f), u(5.8f), u(14.8f), u(5.8f), u(14.8f), u(9.3f)); cubicTo(u(14.8f), u(11.6f), u(12f), u(11.8f), u(12f), u(14f)) }, ink, style = pen)
                drawCircle(ink, u(1.3f), Offset(u(12f), u(17.3f)))
            }
            OrderSelection.Action.CANCEL_ITEMS, OrderSelection.Action.CANCEL_ORDER -> {
                drawCircle(ink, u(9.5f), Offset(u(12f), u(12f)), style = pen)
                drawLine(ink, Offset(u(8.5f), u(8.5f)), Offset(u(15.5f), u(15.5f)), u(2f), StrokeCap.Round)
                drawLine(ink, Offset(u(15.5f), u(8.5f)), Offset(u(8.5f), u(15.5f)), u(2f), StrokeCap.Round)
            }
            OrderSelection.Action.ADDRESS -> Unit
        }
    }
}

/** What a failure is said as; a cancelled call says nothing. */
private fun Throwable.sayOrNull(): String? = if (this is CancellationException) throw this else asApiError().sayKey

/**
 * Changing the order before a driver has it — the iPhone's
 * `OrderModifySheet`: each item that may still change, its quantity lowered
 * or taken out (never raised: a new order does that at today's price), then
 * what it costs, quoted by the server, and only then Confirm, which sends the
 * figure shown. A figure that moved is asked again rather than applied.
 * Opened for chosen items it holds only those; to cancel them, each starts at
 * none.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrderModifySheet(reference: String, detail: OrderDetail, lineIds: List<Int>?, remove: Boolean, onClose: () -> Unit, onDone: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val lines = if (!detail.change.changeable) emptyList() else detail.changeableLines.filter { lineIds == null || it.id in lineIds }
    val wanted = remember { mutableStateMapOf<Int, Int>().apply { if (remove && lineIds != null) lines.forEach { put(it.id, 0) } } }
    var quote by remember { mutableStateOf<ChangeQuote?>(null) }
    var asking by remember { mutableStateOf(false) }
    var applying by remember { mutableStateOf(false) }
    val changes = lines.mapNotNull { line -> wanted[line.id]?.takeIf { it != line.quantity }?.let { SelfHelpApi.LineChange(line.id, it) } }
    val title = when {
        lineIds == null -> "orders.modify"
        remove -> if (lines.size > 1) "orders.chosenCancelTitle" else "orders.cancelItem"
        else -> "orders.changeQuantity"
    }

    suspend fun review() {
        if (changes.isEmpty()) return
        asking = true
        try {
            quote = app.client.call(SelfHelpApi.changeQuote, SelfHelpApi.Quote(reference, changes))
        } catch (failure: Throwable) {
            failure.sayOrNull()?.let { app.toast(app.t(it)) }
        } finally { asking = false }
    }

    suspend fun apply(shown: ChangeQuote) {
        applying = true
        try {
            app.client.call(SelfHelpApi.change, SelfHelpApi.Apply(reference, changes, shown.owedAfter.amount))
            app.toast(app.t("orders.changeDone"))
            onDone()
        } catch (failure: Throwable) {
            val key = failure.sayOrNull() ?: return
            app.toast(app.t(key))
            // The figure moved between the quote and the press: ask again rather than apply a price nobody saw.
            if ((failure as? ApiError.Server)?.key == "orders.changeMoved") {
                quote = null
                review()
            }
        } finally { applying = false }
    }

    ModalBottomSheet(onDismissRequest = onClose, containerColor = Brand.ground, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(app.t(title), style = inter(20.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
            Text(app.t("orders.modifyNote"), style = inter(13.sp, 400, Brand.muted))
            for (line in lines) {
                val now = wanted[line.id] ?: line.quantity
                ModifyRow(line, now) { next ->
                    quote = null
                    wanted[line.id] = next
                }
            }
            val shown = quote
            when {
                shown != null -> QuoteCard(shown, detail)
                changes.isEmpty() -> Text(app.t("orders.modifyNothingYet"), style = inter(13.sp, 400, Brand.muted))
            }
            if (shown != null) {
                NavyButton(app.t("orders.changeConfirm"), Modifier.fillMaxWidth(), enabled = !applying) { scope.launch { apply(shown) } }
            } else {
                NavyButton(app.t("orders.changeReview"), Modifier.fillMaxWidth(), enabled = changes.isNotEmpty() && !asking) { scope.launch { review() } }
            }
            if (asking || applying) CircularProgressIndicator(Modifier.size(22.dp).align(Alignment.CenterHorizontally), color = Brand.navy, strokeWidth = 2.dp)
            OutlineButton(app.t("orders.keepOrder"), Modifier.fillMaxWidth(), onClick = onClose)
        }
    }
}

@Composable
private fun ModifyRow(line: OrderLine, now: Int, set: (Int) -> Unit) {
    val app = LocalApp.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Brand.surface)
            .border(1.dp, Brand.cardLine, RoundedCornerShape(14.dp)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RemotePhoto(line.photo, null, Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(line.productTitle, style = inter(14.sp, 600, Brand.ink), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                if (now == 0) app.t("orders.modifyRemoving") else app.t("orders.modifyOrdered", "count" to line.quantity),
                style = inter(12.sp, 400, if (now == 0) Brand.danger else Brand.muted),
            )
        }
        Row(
            Modifier.semantics { contentDescription = app.t("orders.modifyQuantity", "item" to line.productTitle) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            StepDisc(if (now == 1) app.t("orders.modifyRemove") else app.t("orders.modifyLess"), enabled = now > 0, bin = now == 1) { set(maxOf(0, now - 1)) }
            Text("$now", style = inter(16.sp, 800, Brand.navy), textAlign = TextAlign.Center, modifier = Modifier.widthIn(min = 26.dp))
            StepDisc(app.t("orders.modifyMore"), enabled = now < line.quantity, plus = true) { set(minOf(line.quantity, now + 1)) }
        }
    }
}

@Composable
private fun StepDisc(name: String, enabled: Boolean, bin: Boolean = false, plus: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).graphicsLayer { alpha = if (enabled) 1f else 0.4f }.clip(CircleShape).background(Brand.surface)
            .border(1.dp, Brand.line, CircleShape).clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = name; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) {
        if (bin) {
            com.netlet.marketplace.ui.components.BinGlyph(18.dp, Brand.navy)
        } else {
            Canvas(Modifier.size(14.dp)) {
                drawLine(Brand.navy, Offset(u(4f), u(12f)), Offset(u(20f), u(12f)), u(2.6f), StrokeCap.Round)
                if (plus) drawLine(Brand.navy, Offset(u(12f), u(4f)), Offset(u(12f), u(20f)), u(2.6f), StrokeCap.Round)
            }
        }
    }
}

/** What the change does, in the server's figures: each item, a fee it brings back, the code, the card and the points, and what the driver collects. */
@Composable
private fun QuoteCard(quote: ChangeQuote, detail: OrderDetail) {
    val app = LocalApp.current
    val text = inter(13.sp, 400, Brand.ink)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Brand.tint).padding(14.dp)
            .semantics(mergeDescendants = true) { },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(app.t("orders.quoteTitle"), style = inter(15.sp, 800, Brand.navy))
        for (line in quote.lines) {
            val title = detail.lines.firstOrNull { it.id == line.lineId }?.productTitle.orEmpty()
            val what = if (line.to == 0) app.t("orders.quoteRemoved") else app.t("orders.quoteFromTo", "from" to line.from, "to" to line.to)
            Text("⁨$title⁩: $what", style = text)
        }
        for (fee in quote.addedFees) {
            val store = "⁨${fee.vendorName}⁩"
            Text(if (fee.waived) app.t("orders.quoteFeeWaived", "store" to store) else app.t("orders.quoteFee", "store" to store, "fee" to app.money(fee.fee)), style = text)
        }
        if (quote.codeLost) {
            Text(app.t("orders.quoteCodeLost", "amount" to app.money(quote.discountBefore)), style = text)
        } else if (quote.discountAfter != quote.discountBefore) {
            Text(app.t("orders.quoteCodeLess", "amount" to app.money(quote.discountAfter)), style = text)
        }
        if (quote.giftCardBack.fils > 0) Text(app.t("orders.quoteGiftBack", "amount" to app.money(quote.giftCardBack)), style = text)
        if (quote.pointsBack.fils > 0) {
            val points = (quote.pointsBack.fils / maxOf(1, app.reference.rules.orders.filsPerPoint)).toInt()
            Text(app.t("orders.quotePointsBack", "points" to countText(points)), style = text)
        }
        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(app.t("orders.quoteOwed"), style = inter(15.sp, 800, Brand.navy))
            Text(app.money(quote.owedBefore), style = inter(14.sp, 400, Brand.muted).copy(textDecoration = TextDecoration.LineThrough))
            Text(if (app.language.isRightToLeft) "←" else "→", style = inter(14.sp, 700, Brand.navy), modifier = Modifier.clearAndSetSemantics { })
            Text(app.money(quote.owedAfter), style = inter(15.sp, 800, Brand.navy))
        }
        Text(app.t("orders.quoteStock"), style = inter(12.sp, 400, Brand.muted))
    }
}

/**
 * Sending the order somewhere else while nothing going there has left — the
 * iPhone's `OrderAddressSheet`: the address book as choices, and Deliver here
 * instead. A store charges the same anywhere in Kuwait, so what the driver
 * collects does not move, and the answer says so.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrderAddressSheet(reference: String, detail: OrderDetail, go: Go, onClose: () -> Unit, onDone: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var addresses by remember { mutableStateOf<List<SavedAddress>?>(null) }
    var bookFailed by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf<Int?>(null) }
    var moving by remember { mutableStateOf(false) }

    suspend fun readBook() {
        bookFailed = false
        try {
            addresses = app.client.call(AccountApi.addresses)
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            bookFailed = true
        }
    }
    LaunchedEffect(Unit) { readBook() }

    ModalBottomSheet(onDismissRequest = onClose, containerColor = Brand.ground, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(app.t("orders.changeAddress"), style = inter(20.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
            Text(app.t("orders.addressNow") + " " + (detail.order.addressLine ?: "—"), style = inter(14.sp, 500, Brand.ink))
            val book = addresses
            when {
                bookFailed && book == null -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(app.t("delivery.loadFailed"), style = inter(14.sp, 600, Brand.ink))
                    OutlineButton(app.t("home.refreshCatalog")) { scope.launch { readBook() } }
                }
                book == null -> CircularProgressIndicator(Modifier.size(24.dp).align(Alignment.CenterHorizontally), color = Brand.navy, strokeWidth = 2.dp)
                book.isEmpty() -> Text(app.t("orders.addressNone"), style = inter(14.sp, 400, Brand.muted))
                else -> book.forEach { address ->
                    val on = chosen == address.id
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp)).background(Brand.surface)
                            .border(1.dp, if (on) Brand.navy else Brand.cardLine, RoundedCornerShape(12.dp))
                            .selectable(on, role = Role.RadioButton) { chosen = address.id }.padding(12.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            Modifier.size(22.dp).clip(CircleShape).border(2.dp, if (on) Brand.navy else Brand.line, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { if (on) Box(Modifier.size(11.dp).clip(CircleShape).background(Brand.navy)) }
                        PinGlyph(16.dp, Brand.muted)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(address.label, style = inter(14.sp, 700, Brand.navy))
                            address.addressLine?.let { Text(it, style = inter(13.sp, 400, Brand.muted)) }
                        }
                    }
                }
            }
            Text(app.t("orders.addressFees"), style = inter(13.sp, 400, Brand.muted))
            NavyButton(app.t("orders.addressSend"), Modifier.fillMaxWidth(), enabled = chosen != null && !moving) {
                val addressId = chosen ?: return@NavyButton
                moving = true
                scope.launch {
                    try {
                        val moved = app.client.call(AfterSalesApi.changeAddress, AfterSalesApi.MoveAddress(reference, addressId))
                        app.toast(app.t("orders.addressDone", "amount" to app.money(moved.owed)))
                        onDone()
                    } catch (failure: Throwable) {
                        failure.sayOrNull()?.let { app.toast(app.t(it)) }
                    } finally { moving = false }
                }
            }
            OutlineButton(app.t("orders.addressAdd"), Modifier.fillMaxWidth()) {
                onClose()
                go.addresses()
            }
        }
    }
}

/**
 * One refund across several items — the iPhone's `RefundSheet`: which items,
 * why and a note, sent as each item's own return request, decided as the
 * per-item form's is. "Choose at least one item." comes with the press.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RefundSheet(reference: String, lines: List<OrderLine>, initial: List<Int>?, onClose: () -> Unit, onDone: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val rules = app.reference.rules.orders
    val chosen = remember {
        mutableStateMapOf<Int, Boolean>().apply {
            val start = initial?.filter { id -> lines.any { it.id == id } } ?: if (lines.size == 1) listOf(lines[0].id) else emptyList()
            start.forEach { put(it, true) }
        }
    }
    var reason by remember { mutableStateOf("damaged") }
    var note by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    var noteProblem by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    var reasons by remember { mutableStateOf(false) }
    val reasonKey = { r: String -> "returns.reason" + r.replaceFirstChar { it.uppercase() } }

    ModalBottomSheet(onDismissRequest = onClose, containerColor = Brand.ground, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(app.t("orders.requestRefund"), style = inter(20.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
            Text(app.t("orders.refundWhich"), style = inter(14.sp, 600, Brand.ink))
            for (line in lines) {
                val on = chosen[line.id] == true
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp)).background(Brand.surface)
                        .border(1.dp, if (on) Brand.navy else Brand.cardLine, RoundedCornerShape(12.dp))
                        .toggleable(on, role = Role.Checkbox) {
                            if (it) chosen[line.id] = true else chosen.remove(line.id)
                            problem = null
                        }.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier.size(22.dp).clip(RoundedCornerShape(5.dp)).background(if (on) Brand.navyFill else Color.Transparent)
                            .border(2.dp, if (on) Brand.navyFill else Brand.line, RoundedCornerShape(5.dp)),
                        contentAlignment = Alignment.Center,
                    ) { if (on) Canvas(Modifier.size(13.dp)) { tick(Color.White) } }
                    RemotePhoto(line.photo, null, Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(line.productTitle, style = inter(14.sp, 600, Brand.ink), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        line.variantLabel?.let { Text(it, style = inter(13.sp, 400, Brand.muted)) }
                    }
                }
            }
            problem?.let { Text(it, style = inter(13.sp, 600, Brand.danger)) }
            Text(app.t("returns.why"), style = inter(14.sp, 600, Brand.ink))
            Box {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp)).background(Brand.surface)
                        .border(1.dp, Brand.line, RoundedCornerShape(12.dp)).clickable { reasons = true }
                        .semantics(mergeDescendants = true) { role = Role.Button }.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(app.t(reasonKey(reason)), style = inter(15.sp, 500, Brand.ink), modifier = Modifier.weight(1f))
                    Text("⌄", style = inter(18.sp, 600, Brand.muted), modifier = Modifier.clearAndSetSemantics { })
                }
                DropdownMenu(reasons, onDismissRequest = { reasons = false }, containerColor = Brand.surface) {
                    for (option in rules.returnReasons) {
                        DropdownMenuItem(
                            text = { Text(app.t(reasonKey(option)), style = inter(15.sp, if (option == reason) 700 else 400, Brand.ink)) },
                            onClick = {
                                reason = option
                                reasons = false
                                noteProblem = null
                            },
                            modifier = Modifier.semantics { selected = option == reason },
                        )
                    }
                }
            }
            LabeledField(
                app.t(if (reason == "other") "returns.noteRequired" else "returns.noteOptional"), note,
                {
                    note = it
                    noteProblem = null
                },
                problem = noteProblem ?: if (note.length > rules.maxReturnNote) app.t("ios.tooLong", "max" to rules.maxReturnNote) else null,
            )
            Text(app.t("returns.howItWorks"), style = inter(13.sp, 400, Brand.muted))
            NavyButton(app.t("orders.refundSend"), Modifier.fillMaxWidth(), enabled = !sending) {
                val ids = lines.map { it.id }.filter { chosen[it] == true }
                if (ids.isEmpty()) {
                    problem = app.t("orders.refundPickOne")
                    return@NavyButton
                }
                val words = note.trim()
                if (reason == "other" && words.isEmpty()) {
                    noteProblem = app.t("returns.needsReason")
                    return@NavyButton
                }
                if (note.length > rules.maxReturnNote) return@NavyButton
                sending = true
                scope.launch {
                    var sent = 0
                    for (id in ids) {
                        try {
                            app.client.call(AfterSalesApi.requestReturn, AfterSalesApi.AskReturn(reference, id, "refund", reason, words.ifEmpty { null }))
                            sent += 1
                        } catch (failure: Throwable) {
                            failure.sayOrNull()?.let { app.toast(app.t(it)) }
                        }
                    }
                    sending = false
                    if (sent > 0) {
                        app.toast(app.t("orders.refundSent"))
                        onDone()
                    }
                }
            }
        }
    }
}

/** "Cancel this order?" with Keep order the safe answer; the order is read again after any answer, since a lost one may have cancelled it. */
@Composable
fun CancelOrderDialog(reference: String, onDismiss: () -> Unit, onAnswered: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(app.t("orders.cancelAsk"), style = inter(18.sp, 700, Brand.ink)) },
        text = { Text(app.t("orders.cancelBody"), style = inter(15.sp, 400, Brand.body)) },
        confirmButton = {
            TextButton(
                {
                    busy = true
                    scope.launch {
                        try {
                            app.client.call(AfterSalesApi.cancel, AfterSalesApi.Reference(reference))
                            app.toast(app.t("orders.cancelDone"))
                        } catch (failure: Throwable) {
                            failure.sayOrNull()?.let { app.toast(app.t(it)) }
                        } finally {
                            busy = false
                            onAnswered()
                        }
                    }
                },
                enabled = !busy,
            ) { Text(app.t("orders.cancelOrder"), style = inter(15.sp, 600, Brand.danger)) }
        },
        dismissButton = { TextButton(onDismiss, enabled = !busy) { Text(app.t("orders.keepOrder"), style = inter(15.sp, 600, Brand.navy)) } },
        containerColor = Brand.surface,
    )
}

/** The bar's room under the last card: its head and a row of acts per four. */
fun chosenBarRoom(offers: Int): androidx.compose.ui.unit.Dp = (64 + ((offers + 3) / 4) * 80).dp

/** Spacer for the bar's room. */
@Composable
fun ChosenBarRoom(offers: Int) = Spacer(Modifier.height(chosenBarRoom(offers)).width(1.dp))
