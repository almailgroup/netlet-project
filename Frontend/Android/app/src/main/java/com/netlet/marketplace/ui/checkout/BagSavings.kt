package com.netlet.marketplace.ui.checkout

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.SavingsModel
import com.netlet.marketplace.app.SessionModel
import com.netlet.marketplace.model.Cart
import com.netlet.marketplace.model.Till
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.PointsCoin
import com.netlet.marketplace.ui.account.countText
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/** The three marks a checkout can take off with, in the iPhone's order. */
private enum class SavingsMark(private val light: Long, private val night: Long) {
    DISCOUNT(0xFFEAF1FB, 0xFF1A283D),
    GIFT(0xFFFDF0E8, 0xFF3A2219),
    POINTS(0xFFFFF6DF, 0xFF3A321A),
    ;

    /** Read as it is drawn, so the circle follows Light or Dark. */
    val fill: Color get() = Brand.of(light, night)
}

/** What a circle says under its name. */
private data class Summary(val text: String, val tone: Tone)
private enum class Tone { MUTED, GOOD, BAD }

/**
 * Checkout's three ways to pay less, the iPhone's `BagSavingsCard` and the
 * web's `BagSavings`, on the owner's word ("display three distinct options: a
 * discount code input, a gift card input, a NetLet points redemption toggle"
 * — "only in the checkout page, not cart"): three round icons, each folded
 * until it is pressed, saying under its name what it holds, with a green tick
 * once applied and a red "!" once refused; a press opens that one's box under
 * the row, one at a time.
 */
@Composable
fun BagSavings(cart: Cart, go: Go) {
    val app = LocalApp.current
    val savings = app.savings
    val bill = savings.bill(cart)
    val signedIn = app.session.state is SessionModel.State.SignedIn
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(cart.id, signedIn) {
        savings.follow(cart.id)
        savings.loadBalance(signedIn)
    }
    // A percentage and a minimum spend are of the goods: asked again when they change.
    LaunchedEffect(cart.subtotal) { savings.requote(cart.id) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brand.surface)
            .border(1.dp, Brand.cardLine, RoundedCornerShape(18.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(app.t("cart.savingsHeading"), style = inter(15.sp, 800, Brand.navy), modifier = Modifier.semantics { heading() })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (mark in SavingsMark.entries) {
                val summary = summaryOf(mark, cart, bill, signedIn)
                Circle(mark, title(mark), summary, open == mark.name, Modifier.weight(1f)) {
                    open = if (open == mark.name) null else mark.name
                }
            }
        }
        AnimatedVisibility(open != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            val mark = SavingsMark.entries.firstOrNull { it.name == open } ?: SavingsMark.DISCOUNT
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Brand.of(0xFFF6F8FB, 0xFF1B283C)).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // A code's box names itself; the points' heading is its own.
                if (mark == SavingsMark.POINTS) Text(title(mark), style = inter(13.sp, 700, Brand.navy))
                when (mark) {
                    SavingsMark.DISCOUNT -> CodeBox(cart, SavingsModel.Box.DISCOUNT)
                    SavingsMark.GIFT -> CodeBox(cart, SavingsModel.Box.GIFT)
                    SavingsMark.POINTS -> PointsBox(cart, go, signedIn)
                }
            }
        }
    }
}

@Composable
private fun title(mark: SavingsMark): String {
    val app = LocalApp.current
    return when (mark) {
        SavingsMark.DISCOUNT -> app.t("cart.discountCode")
        SavingsMark.GIFT -> app.t("cart.giftCard")
        SavingsMark.POINTS -> app.t("account.points")
    }
}

@Composable
private fun summaryOf(mark: SavingsMark, cart: Cart, bill: Till.Bill, signedIn: Boolean): Summary {
    val app = LocalApp.current
    val savings = app.savings
    val mine = savings.cartId == cart.id
    if (mark == SavingsMark.POINTS) {
        val balance = savings.balance
        if (!signedIn || balance == null) return Summary(app.t("cart.savingsOpen"), Tone.MUTED)
        if (savings.usePoints && !bill.points.isZero) return Summary("−" + app.money(bill.points), Tone.GOOD)
        if (balance <= 0 || Till.pointsSpendable(balance, cart.total, app.reference.rules.orders.filsPerPoint) <= 0) return Summary(app.t("cart.savingsOpen"), Tone.MUTED)
        return Summary(countText(balance), Tone.MUTED)
    }
    val gift = mark == SavingsMark.GIFT
    val held = if (!mine) "" else if (gift) savings.giftCard else savings.code
    val quote = if (gift) savings.giftQuote else savings.codeQuote
    if (held.isEmpty()) return Summary(app.t("cart.savingsOpen"), Tone.MUTED)
    if (quote?.ok == false) return Summary(app.t("cart.savingsNotApplied"), Tone.BAD)
    if (quote == null) return Summary("⁦${Till.normalise(held)}⁩", Tone.MUTED)
    return Summary("−" + app.money(if (gift) bill.giftCard else bill.discount), Tone.GOOD)
}

/** One circle: its mark, its name and what it holds; a press opens its box, or folds it. */
@Composable
private fun Circle(mark: SavingsMark, title: String, summary: Summary, isOpen: Boolean, modifier: Modifier, onPress: () -> Unit) {
    val app = LocalApp.current
    val haptics = LocalHapticFeedback.current
    Column(
        modifier.clip(RoundedCornerShape(14.dp))
            .clickable(onClickLabel = app.t(if (isOpen) "ios.savings.fold" else "ios.savings.open")) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onPress()
            }
            .semantics(mergeDescendants = true) { role = Role.Button; selected = isOpen; stateDescription = summary.text }
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(58.dp).border(if (isOpen) 3.dp else 0.dp, Brand.navy.copy(alpha = 0.18f), CircleShape).padding(if (isOpen) 3.dp else 0.dp)
                    .clip(CircleShape).background(mark.fill).border(if (isOpen) 2.dp else 1.dp, if (isOpen) Brand.navy else Brand.cardLine, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                when (mark) {
                    SavingsMark.DISCOUNT -> TicketGlyph()
                    SavingsMark.GIFT -> GiftGlyph()
                    SavingsMark.POINTS -> PointsCoin(30.dp)
                }
            }
            if (summary.tone != Tone.MUTED) {
                Box(
                    Modifier.align(Alignment.TopEnd).size(20.dp).clip(CircleShape)
                        .background(if (summary.tone == Tone.GOOD) Brand.successSolid else Brand.dangerSolid).border(2.dp, Brand.surface, CircleShape)
                        .clearAndSetSemantics {},
                    contentAlignment = Alignment.Center,
                ) {
                    if (summary.tone == Tone.GOOD) TickGlyph() else Text("!", style = inter(11.sp, 800, Color.White))
                }
            }
        }
        Text(title, style = inter(13.sp, 700, Brand.navy), textAlign = TextAlign.Center, maxLines = 2)
        Text(
            summary.text,
            style = inter(12.sp, 600, when (summary.tone) { Tone.GOOD -> Brand.success; Tone.BAD -> Brand.danger; Tone.MUTED -> Brand.muted }),
            textAlign = TextAlign.Center,
            maxLines = 2,
        )
    }
}

/** A code box: the field and Apply, or the code held with what it does and a cross that asks first. */
@Composable
private fun CodeBox(cart: Cart, box: SavingsModel.Box) {
    val app = LocalApp.current
    val savings = app.savings
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var draft by remember(box) { mutableStateOf("") }
    var asking by remember { mutableStateOf(false) }
    val gift = box == SavingsModel.Box.GIFT
    val held = if (savings.cartId != cart.id) "" else if (gift) savings.giftCard else savings.code
    val quote = if (gift) savings.giftQuote else savings.codeQuote
    val bill = savings.bill(cart)
    fun apply() {
        if (draft.isBlank() || savings.asking[box] == true) return
        scope.launch {
            val took = savings.apply(draft, box, cart.id)
            haptics.performHapticFeedback(if (took) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove)
            if (took) draft = ""
        }
    }
    if (held.isNotEmpty()) {
        val refused = if (quote?.ok == false) quote.reason ?: "voucher.unknown" else null
        val shown = Till.normalise(held)
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .background(if (refused == null) Brand.success.copy(alpha = 0.08f) else Brand.danger.copy(alpha = 0.08f)).padding(start = 12.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("⁦$shown⁩", style = inter(14.sp, 800, Brand.navy))
                val note = refused?.let { app.t(it) } ?: when {
                    quote == null || !quote.ok -> ""
                    quote.kind == "gift" -> {
                        val remaining = quote.remaining ?: quote.amount ?: com.netlet.marketplace.core.Money.ZERO
                        app.t("cart.giftPays", "amount" to app.money(bill.giftCard), "left" to app.money(remaining - bill.giftCard))
                    }
                    else -> app.t("cart.codeTakesOff", "amount" to app.money(bill.discount))
                }
                if (note.isNotEmpty()) Text(note, style = inter(12.sp, 600, if (refused == null) Brand.success else Brand.danger))
            }
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = app.t("cart.removeCode", "code" to shown)) { asking = true }
                    .semantics { contentDescription = app.t("cart.removeCode", "code" to shown); role = Role.Button },
                contentAlignment = Alignment.Center,
            ) { CrossGlyph() }
        }
    } else {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LabeledField(
                app.t(if (gift) "cart.giftCard" else "cart.discountCode"),
                draft,
                { draft = it },
                modifier = Modifier.weight(1f),
                placeholder = app.t(if (gift) "cart.giftCardPlaceholder" else "checkout.voucherPlaceholder"),
                ltr = true,
                // The keyboard's own key applies it, as Apply does.
                onSearch = { apply() },
            )
            Box(
                Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).background(Brand.navyFill)
                    .clickable { apply() }.semantics { role = Role.Button }.padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(app.t("checkout.voucherApply"), style = inter(14.sp, 700, Color.White))
            }
        }
    }
    savings.notes[box]?.let { note ->
        Text(app.t(note.key), style = inter(13.sp, 600, if (note.good) Brand.success else Brand.danger))
    }
    if (asking) {
        val shown = Till.normalise(held)
        com.netlet.marketplace.ui.portal.AskFirst(
            title = app.t(if (gift) "remove.giftTitle" else "remove.codeTitle"),
            body = app.t(if (gift) "remove.giftBody" else "remove.orderCodeBody", "code" to "⁦$shown⁩"),
            confirm = app.t("remove.confirm"),
            danger = true,
            onDismiss = { asking = false },
        ) {
            asking = false
            savings.remove(box)
        }
    }
}

/** The points: a switch for a balance that has some, the sign-in for a guest, and where they come from for none. */
@Composable
private fun PointsBox(cart: Cart, go: Go, signedIn: Boolean) {
    val app = LocalApp.current
    val savings = app.savings
    val scope = rememberCoroutineScope()
    val perPoint = app.reference.rules.orders.filsPerPoint
    val balance = savings.balance
    when {
        !signedIn -> {
            Text(app.t("cart.pointsSignIn"), style = inter(13.sp, 400, Brand.muted))
            Text(app.t("header.signIn"), style = inter(13.sp, 700, Brand.navy), modifier = Modifier.heightIn(min = 36.dp).clickable { go.tab(com.netlet.marketplace.ui.Tab.PROFILE) }.padding(vertical = 8.dp))
        }
        balance != null -> {
            val offer = Till.pointsSpendable(balance, cart.total, perPoint)
            if (offer > 0) {
                val words = app.t("checkout.usePoints", "points" to countText(offer), "value" to app.money(Till.spendValue(offer, perPoint)))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                        .clickable { savings.usePoints = !savings.usePoints }
                        .semantics(mergeDescendants = true) { role = Role.Switch },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(words, style = inter(13.sp, 400, Brand.body), modifier = Modifier.weight(1f).padding(end = 8.dp))
                    Switch(savings.usePoints, null, colors = SwitchDefaults.colors(checkedTrackColor = Brand.control))
                }
            } else {
                Text(app.t("cart.noPoints"), style = inter(13.sp, 400, Brand.muted))
                Text(app.t("cart.howToEarn"), style = inter(13.sp, 700, Brand.navy), modifier = Modifier.heightIn(min = 36.dp).clickable { go.wallet() }.padding(vertical = 8.dp))
            }
        }
        savings.balanceFailed -> {
            Text(app.t("account.sectionFailed"), style = inter(13.sp, 400, Brand.muted))
            Text(app.t("home.refreshCatalog"), style = inter(13.sp, 700, Brand.navy), modifier = Modifier.heightIn(min = 36.dp).clickable { scope.launch { savings.loadBalance(true) } }.padding(vertical = 8.dp))
        }
        else -> Box(Modifier.height(20.dp))
    }
}

/** A ticket, its notches either side: the discount code's mark. */
@Composable
internal fun TicketGlyph(edge: androidx.compose.ui.unit.Dp = 26.dp, ink: Color = Brand.navy) = Canvas(Modifier.size(edge)) {
    val u = size.width / 24f
    val stroke = Stroke(1.8f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val body = Path().apply {
        moveTo(3 * u, 7 * u); lineTo(21 * u, 7 * u); lineTo(21 * u, 10 * u)
        cubicTo(19.3f * u, 10 * u, 19.3f * u, 14 * u, 21 * u, 14 * u); lineTo(21 * u, 17 * u); lineTo(3 * u, 17 * u); lineTo(3 * u, 14 * u)
        cubicTo(4.7f * u, 14 * u, 4.7f * u, 10 * u, 3 * u, 10 * u); close()
    }
    drawPath(body, ink, style = stroke)
    for (y in listOf(9.5f, 12f, 14.5f)) drawLine(ink, Offset(14.5f * u, (y - 0.6f) * u), Offset(14.5f * u, (y + 0.6f) * u), 1.8f * u, StrokeCap.Round)
}

/** A present with its bow: the gift card's mark. */
@Composable
private fun GiftGlyph() = Canvas(Modifier.size(26.dp)) {
    val u = size.width / 24f
    val ink = Brand.accentInk
    val stroke = Stroke(1.8f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
    drawRoundRect(ink, Offset(4 * u, 11 * u), Size(16 * u, 9 * u), CornerRadius(1.5f * u), style = stroke)
    drawRoundRect(ink, Offset(3 * u, 7.5f * u), Size(18 * u, 3.5f * u), CornerRadius(1.2f * u), style = stroke)
    drawLine(ink, Offset(12 * u, 7.5f * u), Offset(12 * u, 20 * u), 1.8f * u)
    val bow = Path().apply {
        moveTo(12 * u, 7.5f * u); cubicTo(9 * u, 3 * u, 5.5f * u, 5.5f * u, 8.5f * u, 7.5f * u)
        moveTo(12 * u, 7.5f * u); cubicTo(15 * u, 3 * u, 18.5f * u, 5.5f * u, 15.5f * u, 7.5f * u)
    }
    drawPath(bow, ink, style = stroke)
}

@Composable
private fun TickGlyph() = Canvas(Modifier.size(10.dp)) {
    val p = Path().apply { moveTo(size.width * 0.15f, size.height * 0.55f); lineTo(size.width * 0.42f, size.height * 0.8f); lineTo(size.width * 0.88f, size.height * 0.22f) }
    drawPath(p, Color.White, style = Stroke(size.width * 0.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

@Composable
private fun CrossGlyph() = Canvas(Modifier.size(12.dp)) {
    drawLine(Brand.muted, Offset(0f, 0f), Offset(size.width, size.height), size.width * 0.18f, StrokeCap.Round)
    drawLine(Brand.muted, Offset(size.width, 0f), Offset(0f, size.height), size.width * 0.18f, StrokeCap.Round)
}
