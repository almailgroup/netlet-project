package com.netlet.marketplace.ui.account

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.model.OrderDetail
import com.netlet.marketplace.model.OrderHandover
import com.netlet.marketplace.model.PaidOnline
import com.netlet.marketplace.model.StartedPayment
import com.netlet.marketplace.net.AccountApi
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** What each online way is called (the web's `METHOD_NAME`). */
object OnlineMethodWords {
    fun title(method: String?): String = when (method) {
        "knet" -> "checkout.payKnet"
        "apple_pay" -> "checkout.payApple"
        else -> "checkout.payCard"
    }
}

/** "Paid online with KNET": the driver collects nothing (0086). */
@Composable
fun PaidOnlineNote(paid: PaidOnline) {
    val app = LocalApp.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Brand.successFill.copy(alpha = 0.6f))
            .border(1.dp, Brand.successFill, RoundedCornerShape(14.dp)).padding(12.dp).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("✓", style = inter(16.sp, 800, Brand.success))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(app.t("orders.paidOnlineWith", "method" to app.t(OnlineMethodWords.title(paid.method)), "amount" to app.money(paid.amount)), style = inter(13.sp, 700, Brand.success))
            Text(app.t("orders.paidOnlineNothing"), style = inter(13.sp, 400, Brand.success))
            if (paid.test) Text(app.t("orders.paidOnTestPage"), style = inter(12.sp, 400, Brand.testInk))
        }
    }
}

/**
 * How the whole order is paid, and the one place it is changed — drawn while
 * the way to pay may still change (`paymentChange.open`); the press opens the
 * order's payment sheet.
 */
@Composable
fun OrderPaymentLine(onChange: () -> Unit) {
    val app = LocalApp.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Brand.surface)
            .border(1.dp, Brand.cardLine, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PayMark(null, on = false, size = 28)
        Text(app.t("orders.payOnDelivery"), style = inter(13.sp, 700, Brand.navy), modifier = Modifier.weight(1f))
        OutlineButton(app.t("orders.changePayment"), onClick = onChange)
    }
}

/**
 * "Show this to your driver": the QR, the code, and what the driver will ask
 * for — drawn while a parcel is on its way (the server's `handover`). The QR
 * holds the delivery portal's scan address, which a driver's camera opens and
 * the app's own reader reads; the eight characters under it are for a camera
 * that cannot.
 */
@Composable
fun HandoverCard(handover: OrderHandover, paidOnline: Boolean, owed: Money) {
    val app = LocalApp.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.surface)
            .border(1.dp, Brand.line, RoundedCornerShape(16.dp)).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(184.dp).clip(RoundedCornerShape(14.dp)).background(Color.White)
                .border(1.dp, Brand.cardLine, RoundedCornerShape(14.dp)).padding(10.dp),
        ) {
            QrCode(handover.qrText, Modifier.fillMaxSize().semantics { contentDescription = app.t("orders.handoverQrAlt") })
        }
        Text(app.t("orders.handoverTitle"), style = inter(15.sp, 800, Brand.navy), modifier = Modifier.semantics { heading() })
        Text(
            if (paidOnline) app.t("orders.handoverPaid") else app.t("orders.handoverCash", "amount" to app.money(owed)),
            style = inter(13.sp, 400, Brand.body).copy(textAlign = TextAlign.Center),
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(app.t("orders.handoverCodeLabel"), style = inter(12.sp, 600, Brand.muted))
            // Eight characters read aloud left to right on either page.
            Text("⁦${handover.spacedCode}⁩", style = inter(24.sp, 800, Brand.navy).copy(letterSpacing = 2.5.sp))
        }
    }
}

/** The amber line that says this is NetLet's test page and takes no money. */
@Composable
fun TestPaymentNote(text: String) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.testWash)
            .dashedRim(Brand.testRim, 12f).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("⚗", style = inter(13.sp, 600, Brand.testInk), modifier = Modifier.clearAndSetSemantics {})
        Text(text, style = inter(13.sp, 400, Brand.testInk))
    }
}

/** The test page's dashed amber rim, drawn over the note's own shape. */
private fun Modifier.dashedRim(color: Color, radius: Float): Modifier = drawWithContent {
    drawContent()
    val stroke = 1.dp.toPx()
    drawRoundRect(
        color, topLeft = Offset(stroke / 2, stroke / 2), size = Size(size.width - stroke, size.height - stroke),
        cornerRadius = CornerRadius(radius.dp.toPx()), style = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))),
    )
}

/** One way to pay, as the sheet offers it. */
private data class Way(val id: String, val method: String?, val title: String, val note: String, val preview: String?)

private val WAYS = listOf(
    Way("cod", null, "checkout.payCod", "checkout.payCodNote", null),
    Way("knet", "knet", "checkout.payKnet", "checkout.payKnetNote", "orders.payPreviewKnet"),
    Way("card", "card", "checkout.payCard", "checkout.payCardNote", "orders.payPreviewCard"),
    Way("apple", "apple_pay", "checkout.payApple", "checkout.payAppleNote", "orders.payPreviewApple"),
)

/**
 * "Change payment method" — paying a cash order online instead, until it is
 * delivered (0086, on the owner's word); the iPhone's `OrderPaymentSheet`.
 * **Two states, by the server's word** (`paymentChange.live`): with no gateway
 * and the `testPayments` switch off it is the mockup, KNET, a card and Apple
 * Pay drawn as coming over a button that cannot be pressed; with the switch on,
 * choosing one and pressing Pay opens NetLet's own test page in the sheet — it
 * takes no money and says so — and the order then reads paid online. The
 * figure sent is the one the sheet shows; the server refuses another.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrderPaymentSheet(reference: String, detail: OrderDetail, onClose: () -> Unit, onDone: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var chosen by remember { mutableStateOf("cod") }
    var starting by remember { mutableStateOf(false) }
    var started by remember { mutableStateOf<StartedPayment?>(null) }
    val live = detail.paymentChange.live
    val owed = detail.owedNow ?: detail.order.grandTotal
    val amount = app.money(owed)
    val picked = WAYS.firstOrNull { it.id == chosen } ?: WAYS[0]

    fun start(method: String) {
        if (starting) return
        starting = true
        scope.launch {
            try {
                started = app.client.call(AccountApi.paymentStart, AccountApi.PayStart(reference, method, owed.amount))
            } catch (failed: Throwable) {
                if (failed is CancellationException) throw failed
                val key = failed.asApiError().sayKey
                app.toast(app.t(key))
                // The order owes something else now: read it again, so the figure is today's.
                if (key == "orders.payMoved") onDone()
            } finally { starting = false }
        }
    }

    ModalBottomSheet(onDismissRequest = onClose, containerColor = Brand.ground, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(app.t(if (started == null) "orders.changePayment" else "pay.title"), style = inter(20.sp, 700, Brand.ink), modifier = Modifier.weight(1f).semantics { heading() })
                OutlineButton(app.t("common.close"), onClick = onClose)
            }
            val payment = started
            if (payment != null) {
                TestPaymentPane(
                    payment,
                    close = { paid -> if (paid) { onDone(); onClose() } else started = null },
                    moved = { onDone(); started = null },
                )
            } else {
                Text(app.t("orders.payNowCod", "amount" to amount), style = inter(14.sp, 400, Brand.ink))
                WAYS.forEach { way -> WayChoice(way, chosen == way.id, live) { chosen = way.id } }
                val method = picked.method
                if (picked.preview != null && method != null) {
                    if (live) {
                        TestPaymentNote(app.t("orders.payTestNote"))
                        NavyButton(
                            app.t(if (starting) "orders.payOpening" else "orders.payNow", "amount" to amount),
                            Modifier.fillMaxWidth(), enabled = !starting,
                        ) { start(method) }
                    } else {
                        Text(
                            app.t(picked.preview, "amount" to amount), style = inter(14.sp, 400, Brand.navy),
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.tint).padding(12.dp),
                        )
                        NavyButton(app.t("orders.paySwitch", "method" to app.t(picked.title)), Modifier.fillMaxWidth(), enabled = false) {}
                        Text(app.t("orders.paySoonNote"), style = inter(13.sp, 400, Brand.muted))
                    }
                } else {
                    Text(app.t("orders.payWindow"), style = inter(13.sp, 400, Brand.muted))
                }
            }
        }
    }
}

@Composable
private fun WayChoice(way: Way, on: Boolean, live: Boolean, onChoose: () -> Unit) {
    val app = LocalApp.current
    val current = way.id == "cod"
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (on) Brand.of(0xFFF6F8FB, 0xFF1B283C) else Brand.surface)
            .border(if (on) 2.dp else 1.dp, if (on) Brand.navy else Brand.cardLine, RoundedCornerShape(14.dp))
            .selectable(on, role = Role.RadioButton, onClick = onChoose).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PayMark(way.method, on, size = 40)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(app.t(way.title), style = inter(14.sp, 700, Brand.navy), modifier = Modifier.weight(1f, fill = false))
                Text(
                    app.t(if (current) "orders.payCurrent" else if (live) "orders.payTest" else "checkout.paySoon"),
                    style = inter(11.sp, 700, if (current) Brand.success else Brand.muted),
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (current) Brand.successFill else Brand.tint).padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            Text(app.t(way.note), style = inter(12.sp, 400, Brand.muted))
        }
    }
}

/**
 * A way to pay's mark, drawn: the word KNET, a card, a phone for Apple Pay, a
 * banknote for cash — white on navy when chosen, the muted ink on the pale
 * tint otherwise. Never a brand's own file.
 */
@Composable
private fun PayMark(method: String?, on: Boolean, size: Int) {
    val ink = if (on) Color.White else Brand.muted
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape((size * 0.3f).dp)).background(if (on) Brand.navyFill else Brand.tint).clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        if (method == "knet") {
            Text("KNET", style = inter((size * 0.27f).sp, 800, ink))
        } else {
            Canvas(Modifier.size((size * 0.55f).dp)) {
                val stroke = Stroke(1.8.dp.toPx())
                when (method) {
                    "apple_pay" -> {
                        val w = this.size.width * 0.55f
                        drawRoundRect(ink, topLeft = Offset((this.size.width - w) / 2, 0f), size = Size(w, this.size.height), cornerRadius = CornerRadius(3.dp.toPx()), style = stroke)
                        drawLine(ink, Offset(this.size.width / 2 - 2.dp.toPx(), this.size.height - 3.dp.toPx()), Offset(this.size.width / 2 + 2.dp.toPx(), this.size.height - 3.dp.toPx()), 1.8.dp.toPx())
                    }
                    "card" -> {
                        val h = this.size.height * 0.7f
                        val top = (this.size.height - h) / 2
                        drawRoundRect(ink, topLeft = Offset(0f, top), size = Size(this.size.width, h), cornerRadius = CornerRadius(3.dp.toPx()), style = stroke)
                        drawLine(ink, Offset(0f, top + h * 0.32f), Offset(this.size.width, top + h * 0.32f), 2.5.dp.toPx())
                    }
                    else -> {
                        val h = this.size.height * 0.6f
                        val top = (this.size.height - h) / 2
                        drawRoundRect(ink, topLeft = Offset(0f, top), size = Size(this.size.width, h), cornerRadius = CornerRadius(2.dp.toPx()), style = stroke)
                        drawCircle(ink, radius = h * 0.22f, center = Offset(this.size.width / 2, this.size.height / 2), style = stroke)
                    }
                }
            }
        }
    }
}

/**
 * NetLet's own test payment page (0086) — the web's `/pay/test/:id`, drawn in
 * the sheet: it says before anything else that it takes no money and asks for
 * no card, then the method, the amount and Pay or Cancel. The server asks the
 * window and the figure again under a lock on the order.
 */
@Composable
private fun TestPaymentPane(payment: StartedPayment, close: (Boolean) -> Unit, moved: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }

    fun finish(outcome: String) {
        if (busy != null) return
        busy = outcome
        scope.launch {
            try {
                val answer = app.client.call(AccountApi.paymentTest, AccountApi.PayFinish(payment.paymentId, outcome))
                if (outcome == "paid" && answer.status == "paid") {
                    app.toast(app.t("pay.paidToast"))
                    close(true)
                } else close(false)
            } catch (failed: Throwable) {
                if (failed is CancellationException) throw failed
                val key = failed.asApiError().sayKey
                app.toast(app.t(key))
                if (key == "orders.payMoved") moved() else close(false)
            } finally { busy = null }
        }
    }

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.surface)
            .border(1.dp, Brand.cardLine, RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        TestPaymentNote(app.t("pay.testNote"))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PayMark(payment.method, on = true, size = 48)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(app.t(OnlineMethodWords.title(payment.method)), style = inter(15.sp, 700, Brand.navy))
                Text(app.t("pay.toNetLet"), style = inter(13.sp, 400, Brand.muted))
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(app.t("pay.amount"), style = inter(13.sp, 600, Brand.muted))
            Text(app.money(payment.amount), style = inter(32.sp, 800, Brand.navy))
            Text(app.t("pay.forOrder") + " ⁦${payment.reference}⁩", style = inter(13.sp, 400, Brand.muted))
        }
        NavyButton(
            app.t(if (busy == "paid") "pay.paying" else "pay.pay", "amount" to app.money(payment.amount)),
            Modifier.fillMaxWidth(), enabled = busy == null,
        ) { finish("paid") }
        OutlineButton(app.t("pay.cancel"), Modifier.fillMaxWidth(), enabled = busy == null) { finish("cancelled") }
    }
}
