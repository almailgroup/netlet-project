package com.netlet.marketplace.ui.account

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.model.CardBrand
import com.netlet.marketplace.model.CardNumber
import com.netlet.marketplace.ui.components.CalmField
import com.netlet.marketplace.ui.components.CalmRim
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LockGlyph
import com.netlet.marketplace.ui.components.TabPaths
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import java.util.Calendar

/** The two ways to save, on the owner's word: a card or PayPal, never KNET or Apple Pay. */
internal enum class AddWay(val title: String, val tag: String) {
    CARD("payments.add.typeCard", "card"),
    PAYPAL("payments.add.typePaypal", "paypal"),
}

/** The marks a saved payment carries: the three card networks NetLet takes and PayPal. */
internal enum class PaymentNetwork(val tag: String) {
    VISA("visa"), MASTERCARD("mastercard"), AMEX("amex"), PAYPAL("paypal");

    companion object {
        fun of(brand: CardBrand): PaymentNetwork = when (brand) {
            CardBrand.VISA -> VISA
            CardBrand.MASTERCARD -> MASTERCARD
            CardBrand.AMEX -> AMEX
        }
    }
}

/**
 * "Add a payment method", drawn ahead of the payment provider — the web's
 * `AddPaymentMethod` and the iPhone's `AddPaymentMethodSheet`, on the owner's
 * word ("add a mockup design for adding your payment method … so do the
 * design for now for it to be ready for future"). The saved cards' Add opens
 * it.
 *
 * **A card or PayPal, on the owner's word** ("there shouldn't be KNET or
 * Apple Pay. There should be credit card and PayPal"). **The card's number is
 * recognised as it is typed** (`CardNumber`, the web's `cardNumber.ts`): the
 * face turns the network's colour and carries its official mark (drawn from
 * `paymentMarks.json`), the mark shows at the box's end, the other two fade
 * in the row of the cards taken, and TalkBack is told once. The number is
 * grouped as the card prints it, the security code asks four digits of an
 * American Express, and a number none of the three could be, a check digit
 * that does not add up, a month that is not one and a card that has expired
 * are each said under their box.
 *
 * It says it is a preview before anything else. The boxes take typing so the
 * card can be recognised, and nothing typed is sent or kept; Save card and
 * Connect PayPal stay off with "Coming soon" until a payment provider takes
 * the number itself.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddPaymentMethodSheet(onClose: () -> Unit) {
    val app = LocalApp.current
    var way by remember { mutableStateOf(AddWay.CARD) }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Brand.ground) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().testTag("add-payment-method")) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(app.t("payments.addCard"), style = inter(18.sp, 800, Brand.navy), modifier = Modifier.weight(1f).semantics { heading() })
                Spacer(Modifier.size(8.dp))
                Text(
                    app.t("common.close"), style = inter(15.sp, 600, Brand.navy),
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClose)
                        .semantics { role = Role.Button }.padding(horizontal = 10.dp, vertical = 10.dp).testTag("add-payment-close"),
                )
            }
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                PreviewNotice()
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(app.t("payments.add.chooseType"), style = inter(14.sp, 800, Brand.navy), modifier = Modifier.semantics { heading() })
                    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (entry in AddWay.entries) {
                            WayTile(entry, chosen = entry == way, modifier = Modifier.weight(1f)) { way = entry }
                        }
                    }
                }
                when (way) {
                    AddWay.CARD -> CardPreview()
                    AddWay.PAYPAL -> PaypalPreview()
                }
            }
            when (way) {
                AddWay.CARD -> Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp).heightIn(min = 50.dp)
                        .clip(RoundedCornerShape(50)).background(Brand.well)
                        .testTag("add-payment-save")
                        .clearAndSetSemantics { role = Role.Button; disabled(); contentDescription = app.t("payments.add.save") + ", " + app.t("checkout.paySoon") },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                ) {
                    LockGlyph(14.dp, Brand.muted)
                    Text(app.t("payments.add.save"), style = inter(15.sp, 700, Brand.muted))
                    ComingSoonChip()
                }
                // PayPal's own gold button with its mark, off with the rest of the preview.
                AddWay.PAYPAL -> Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp).heightIn(min = 50.dp)
                        .clip(RoundedCornerShape(50)).background(Color(0xFFFFC439)).alpha(0.6f)
                        .testTag("add-payment-paypal-connect")
                        .clearAndSetSemantics { role = Role.Button; disabled(); contentDescription = app.t("payments.add.connectPaypal") + ", " + app.t("checkout.paySoon") },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                ) {
                    PaypalWordmark(20.dp)
                    ComingSoonChip()
                }
            }
        }
    }
}

/** A dashed hairline round a rounded box, the web's `border-dashed`. */
private fun Modifier.dashedRim(colour: Color, radius: Float): Modifier = drawWithContent {
    drawContent()
    drawRoundRect(
        colour, cornerRadius = CornerRadius(radius * density),
        style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))),
    )
}

@Composable
private fun PreviewNotice() {
    val app = LocalApp.current
    val ink = Brand.of(0xFF7A3B1D, 0xFFF3C7A6)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.of(0xFFFFF7EF, 0xFF2B1E14))
            .dashedRim(Brand.of(0xFFE8B98F, 0xFF6B4A2E), 16f).padding(14.dp)
            .semantics(mergeDescendants = true) { }.testTag("add-payment-preview"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            app.t("checkout.paySoon"), style = inter(11.sp, 700, Color.White),
            modifier = Modifier.clip(RoundedCornerShape(50)).background(Brand.of(0xFF7A3B1D, 0xFF9A4E28)).padding(horizontal = 8.dp, vertical = 2.dp),
        )
        Text(app.t("payments.add.preview"), style = inter(13.sp, 400, ink))
    }
}

@Composable
private fun ComingSoonChip() {
    Text(
        LocalApp.current.t("checkout.paySoon"), style = inter(12.sp, 700, Color(0xFF4A5A72)),
        modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.75f)).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/** A way to save, as a tile: its marks, its name, a navy rim and a tick while it is chosen. */
@Composable
private fun WayTile(way: AddWay, chosen: Boolean, modifier: Modifier, onChoose: () -> Unit) {
    val app = LocalApp.current
    val shape = RoundedCornerShape(16.dp)
    Box(modifier) {
        Column(
            Modifier.fillMaxWidth().heightIn(min = 92.dp).clip(shape)
                .background(if (chosen) Brand.of(0xFFF3F7FC, 0xFF1A293D) else Brand.surface)
                .border(if (chosen) 2.dp else 1.dp, if (chosen) Brand.navy else CalmRim, shape)
                .selectable(selected = chosen, role = Role.RadioButton, onClick = onChoose)
                .padding(horizontal = 8.dp, vertical = 12.dp).testTag("add-payment-way-${way.tag}"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
        ) {
            Box(Modifier.clearAndSetSemantics { }) {
                when (way) {
                    AddWay.CARD -> CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (brand in CardBrand.entries) NetworkBadge(PaymentNetwork.of(brand), width = 36.dp, height = 24.dp)
                        }
                    }
                    AddWay.PAYPAL -> PaypalWordmark(22.dp)
                }
            }
            Text(app.t(way.title), style = inter(13.sp, 700, Brand.navy).copy(textAlign = TextAlign.Center))
        }
        if (chosen) {
            Box(
                Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-6).dp).size(20.dp).clip(CircleShape)
                    .background(Color.White).padding(2.dp).clip(CircleShape).background(Brand.navyFill).clearAndSetSemantics { },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(9.dp)) {
                    val stroke = Stroke(2.dp.toPx(), cap = StrokeCap.Round)
                    val path = androidx.compose.ui.graphics.Path().apply {
                        moveTo(size.width * 0.1f, size.height * 0.55f)
                        lineTo(size.width * 0.4f, size.height * 0.85f)
                        lineTo(size.width * 0.92f, size.height * 0.15f)
                    }
                    drawPath(path, Color.White, style = stroke)
                }
            }
        }
    }
}

/**
 * A network's own mark, drawn from its published artwork — the web's
 * `content/paymentMarks.ts`, exported to `paymentMarks.json` — in its own
 * colours, or its white on a dark card face; never tinted, never mirrored.
 */
@Composable
internal fun NetworkMark(network: PaymentNetwork, modifier: Modifier = Modifier, onDark: Boolean = false) {
    val art = LocalApp.current.reference.paymentMarks[network.tag] ?: return
    if (art.box.size != 4 || art.box[2] <= 0.0 || art.box[3] <= 0.0) return
    val paths = remember(network) {
        art.layers.map { layer -> TabPaths.parse(layer.d).apply { fillType = PathFillType.EvenOdd } to layer }
    }
    val (bx, by, bw, bh) = art.box.map { it.toFloat() }
    Canvas(modifier.aspectRatio(bw / bh).clearAndSetSemantics { }) {
        val scaleBy = minOf(size.width / bw, size.height / bh)
        translate(left = (size.width - bw * scaleBy) / 2 - bx * scaleBy, top = (size.height - bh * scaleBy) / 2 - by * scaleBy) {
            scale(scaleBy, pivot = Offset.Zero) {
                for ((path, layer) in paths) drawPath(path, hexColour(if (onDark) layer.onDark ?: layer.fill else layer.fill))
            }
        }
    }
}

private fun hexColour(hex: String): Color {
    val digits = hex.removePrefix("#")
    return digits.toLongOrNull(16)?.takeIf { digits.length == 6 }?.let { Color(0xFF000000 or it) } ?: Color.Black
}

/**
 * A mark on a small white badge with a hairline rim — the web's `MarkBadge`.
 * American Express's badge is its own blue with its words in white, as its
 * acceptance mark is drawn: its mark is a blue box with the words cut out, so
 * it sits on a white square the badge's height, inside the blue. Faded while
 * the number typed is another network's. With [spoken] it is the network's
 * name to TalkBack (the box's mark, which says which card was typed);
 * otherwise it is for the eye alone.
 */
@Composable
internal fun NetworkBadge(network: PaymentNetwork, dim: Boolean = false, width: Dp = 44.dp, height: Dp = 28.dp, spoken: String? = null, modifier: Modifier = Modifier) {
    val fade by animateFloatAsState(if (dim) 0.35f else 1f, label = "badge")
    val shape = RoundedCornerShape(6.dp)
    val amex = network == PaymentNetwork.AMEX
    Box(
        modifier.size(width, height).alpha(fade).clip(shape).background(if (amex) Color(0xFF006FCF) else Color.White)
            .let { if (amex) it else it.border(1.dp, Color(0xFFDFE5EE), shape) }
            .clearAndSetSemantics { if (spoken != null) contentDescription = spoken },
        contentAlignment = Alignment.Center,
    ) {
        when (network) {
            PaymentNetwork.AMEX -> Box(Modifier.size(height)) {
                Box(Modifier.fillMaxSize().padding(height * 0.01f).background(Color.White))
                NetworkMark(network, Modifier.fillMaxSize())
            }
            PaymentNetwork.VISA -> NetworkMark(network, Modifier.height(height * 0.46f))
            else -> NetworkMark(network, Modifier.height(height * 0.62f))
        }
    }
}

/** PayPal's mark and its name in its two blues, drawn left to right in either language. */
@Composable
private fun PaypalWordmark(height: Dp) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(Modifier.clearAndSetSemantics { }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            NetworkMark(PaymentNetwork.PAYPAL, Modifier.height(height))
            val size = (height.value * 0.8f).sp
            Text("Pay", style = inter(size, 800, Color(0xFF003087)).copy(fontStyle = FontStyle.Italic))
            Text("Pal", style = inter(size, 800, Color(0xFF003087)).copy(fontStyle = FontStyle.Italic))
        }
    }
}

/**
 * A box for the card's numbers: typed left to right in either language, what
 * is typed written as the card prints it (`shape`), the cursor kept at the
 * end, an optional mark at its end and its problem under it.
 */
@Composable
private fun CardBox(
    label: String,
    text: String,
    shape: (String) -> String,
    tag: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    problem: String? = null,
    hint: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    var field by remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    var focused by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = inter(14.sp, 600, Brand.ink))
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(
                Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(14.dp))
                    .background(if (focused) Brand.surface else CalmField)
                    .border(if (focused || problem != null) 2.dp else 1.dp, when { problem != null -> Brand.danger; focused -> Brand.navy; else -> CalmRim }, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (field.text.isEmpty() && placeholder != null) Text(placeholder, style = inter(16.sp, 400, Brand.muted), maxLines = 1)
                    BasicTextField(
                        value = field,
                        onValueChange = { typed ->
                            val shown = shape(typed.text)
                            field = TextFieldValue(shown, TextRange(shown.length))
                        },
                        singleLine = true,
                        textStyle = inter(16.sp, 500, Brand.ink).copy(textDirection = TextDirection.Ltr, textAlign = TextAlign.Left, letterSpacing = 0.5.sp),
                        cursorBrush = SolidColor(Brand.navy),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }.testTag(tag)
                            .semantics { contentDescription = label; if (problem != null) error(problem) },
                    )
                }
                trailing?.invoke()
            }
        }
        when {
            problem != null -> Text(problem, style = inter(13.sp, 500, Brand.danger), modifier = Modifier.testTag("$tag-problem"))
            hint != null -> Text(hint, style = inter(12.sp, 500, Brand.muted))
        }
    }
}

/** The card: its face as the boxes fill it, the networks taken, the boxes, the default switch and how the number will be kept. */
@Composable
private fun CardPreview() {
    val app = LocalApp.current
    val view = LocalView.current
    var number by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var expiry by remember { mutableStateOf("") }
    var cvc by remember { mutableStateOf("") }
    var makeDefault by remember { mutableStateOf(false) }
    val brand = CardNumber.brand(number)
    val now = remember { Calendar.getInstance() }
    val numberProblem = when (CardNumber.problem(number)) {
        CardNumber.NumberProblem.UNSUPPORTED -> app.t("payments.add.unsupported")
        CardNumber.NumberProblem.INVALID -> app.t("payments.add.invalidNumber")
        null -> null
    }
    val expiryProblem = when (CardNumber.expiryProblem(expiry, now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1)) {
        CardNumber.ExpiryProblem.MONTH -> app.t("payments.add.badMonth")
        CardNumber.ExpiryProblem.PAST -> app.t("payments.add.expired")
        null -> null
    }
    // Said once, as the network becomes known.
    LaunchedEffect(brand) {
        if (brand != null) view.announceForAccessibility(app.t("payments.add.detected", "brand" to app.t("payments.brand.${brand.tag}")))
    }
    Column(Modifier.testTag("add-payment-card"), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            CardFace(number, brand, name, expiry, app.t("payments.add.nameOnCard"))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (network in CardBrand.entries) {
                        NetworkBadge(PaymentNetwork.of(network), dim = brand != null && brand != network, modifier = Modifier.testTag("add-payment-network-${network.tag}"))
                    }
                }
            }
            Text(app.t("payments.add.accepts"), style = inter(13.sp, 400, Brand.muted), modifier = Modifier.weight(1f))
        }
        CardBox(
            app.t("payments.add.cardNumber"), CardNumber.formatted(number),
            shape = { typed ->
                val digits = CardNumber.digits(typed)
                number = digits.take(CardNumber.maxDigits(CardNumber.brand(digits)))
                CardNumber.formatted(number)
            },
            tag = "add-payment-number",
            placeholder = if (brand == CardBrand.AMEX) "3782 822463 10005" else "1234 5678 9012 3456",
            problem = numberProblem,
            trailing = {
                Box(Modifier.size(width = 44.dp, height = 28.dp), contentAlignment = Alignment.Center) {
                    if (brand != null) {
                        NetworkBadge(PaymentNetwork.of(brand), spoken = app.t("payments.brand.${brand.tag}"), modifier = Modifier.testTag("add-payment-brand-${brand.tag}"))
                    } else {
                        CardOutline(Modifier.size(width = 22.dp, height = 16.dp))
                    }
                }
            },
        )
        LabeledField(app.t("payments.add.nameOnCard"), name, { name = it.take(60) }, placeholder = app.t("payments.add.nameHint"))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CardBox(
                app.t("payments.add.expiry"), expiry,
                shape = { typed -> expiry = CardNumber.formatExpiry(typed); expiry },
                tag = "add-payment-expiry", modifier = Modifier.weight(1f),
                placeholder = app.t("payments.add.expiryHint"), problem = expiryProblem,
            )
            CardBox(
                app.t("payments.add.cvv"), cvc,
                shape = { typed -> cvc = CardNumber.cvcDigits(typed, CardNumber.brand(number)); cvc },
                tag = "add-payment-cvv", modifier = Modifier.weight(1f),
                placeholder = if (brand == CardBrand.AMEX) "1234" else "123",
                hint = app.t(if (brand == CardBrand.AMEX) "payments.add.cvvHintAmex" else "payments.add.cvvHint"),
            )
        }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).border(1.dp, Brand.cardLine, RoundedCornerShape(16.dp))
                .clickable { makeDefault = !makeDefault }.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(app.t("payments.add.makeDefault"), style = inter(14.sp, 700, Brand.navy), modifier = Modifier.weight(1f))
            Switch(checked = makeDefault, onCheckedChange = { makeDefault = it }, colors = SwitchDefaults.colors(checkedTrackColor = Brand.control))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.padding(top = 2.dp)) { LockGlyph(13.dp, Brand.muted) }
            Text(app.t("payments.add.tokenNote"), style = inter(13.sp, 400, Brand.muted))
        }
    }
}

/** A plain card's outline, in the box until the number says which network. */
@Composable
private fun CardOutline(modifier: Modifier) {
    val ink = Color(0xFF8693A6)
    Canvas(modifier.clearAndSetSemantics { }) {
        val stroke = 1.6.dp.toPx()
        drawRoundRect(ink, cornerRadius = CornerRadius(3.dp.toPx()), style = Stroke(stroke))
        drawLine(ink, Offset(0f, size.height * 0.36f), Offset(size.width, size.height * 0.36f), stroke)
    }
}

/**
 * The card as the boxes fill it, for the eye alone: NetLet's navy until the
 * number says which network, then that network's colour and mark. A card is
 * printed left to right in either language, so it is laid out that way on
 * the Arabic page too.
 */
@Composable
private fun CardFace(digits: String, brand: CardBrand?, name: String, expiry: String, nameLabel: String) {
    val fill by animateColorAsState(
        when (brand) {
            CardBrand.VISA -> Color(0xFF1A1F71)
            CardBrand.MASTERCARD -> Color(0xFF1D1D1F)
            CardBrand.AMEX -> Color(0xFF006FCF)
            null -> Color(0xFF0A285A)
        },
        label = "face",
    )
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            Modifier.widthIn(max = 340.dp).fillMaxWidth().aspectRatio(1.586f)
                .shadow(14.dp, RoundedCornerShape(20.dp), ambientColor = fill, spotColor = fill)
                .clip(RoundedCornerShape(20.dp)).background(fill)
                .testTag("add-payment-face-${brand?.tag ?: "none"}").clearAndSetSemantics { },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(Color.White.copy(alpha = 0.07f), size.width * 0.33f, Offset(size.width * 0.88f, size.height * 0.08f))
                drawCircle(Color.White.copy(alpha = 0.05f), size.width * 0.3f, Offset(size.width * 0.18f, size.height * 1.05f))
            }
            Column(Modifier.fillMaxSize().padding(20.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(width = 44.dp, height = 32.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFFE2C27A))
                            .border(2.dp, Color(0xFFC9A24E), RoundedCornerShape(6.dp)),
                    )
                    Spacer(Modifier.weight(1f))
                    // The contactless mark: three arcs opening to the right.
                    Canvas(Modifier.size(22.dp)) {
                        val stroke = Stroke(2.dp.toPx(), cap = StrokeCap.Round)
                        val centre = Offset(size.width * 0.1f, size.height / 2)
                        for (r in listOf(0.35f, 0.6f, 0.85f).map { it * size.width }) {
                            drawArc(Color.White.copy(alpha = 0.8f), -45f, 90f, false, topLeft = Offset(centre.x - r, centre.y - r), size = Size(r * 2, r * 2), style = stroke)
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                Text(CardNumber.face(digits, brand), style = inter(19.sp, 600, Color.White).copy(letterSpacing = 1.5.sp), maxLines = 1)
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f)) {
                        Text(name.trim().uppercase().ifEmpty { nameLabel }, style = inter(12.sp, 400, Color.White), maxLines = 1)
                        Text(expiry.ifEmpty { "MM/YY" }, style = inter(13.sp, 600, Color.White))
                    }
                    Box(Modifier.height(40.dp), contentAlignment = Alignment.CenterEnd) {
                        when (brand) {
                            CardBrand.VISA -> NetworkMark(PaymentNetwork.VISA, Modifier.height(18.dp), onDark = true)
                            CardBrand.MASTERCARD -> NetworkMark(PaymentNetwork.MASTERCARD, Modifier.height(34.dp))
                            CardBrand.AMEX -> NetworkMark(PaymentNetwork.AMEX, Modifier.height(40.dp), onDark = true)
                            null -> Spacer(Modifier.width(1.dp))
                        }
                    }
                }
            }
        }
    }
}

/** PayPal: what connecting will be, in three steps. Nothing to type. */
@Composable
private fun PaypalPreview() {
    val app = LocalApp.current
    Column(Modifier.testTag("add-payment-paypal"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.well).padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(Color.White).border(1.dp, Brand.cardLine, CircleShape).clearAndSetSemantics { },
                contentAlignment = Alignment.Center,
            ) { NetworkMark(PaymentNetwork.PAYPAL, Modifier.height(24.dp)) }
            Text(app.t("payments.add.paypalBody"), style = inter(14.sp, 400, Brand.body), modifier = Modifier.weight(1f))
        }
        for ((index, step) in listOf("payments.add.paypalStep1", "payments.add.paypalStep2", "payments.add.paypalStep3").withIndex()) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).border(1.dp, Brand.cardLine, RoundedCornerShape(16.dp)).padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(28.dp).clip(CircleShape).background(Brand.tint).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
                    Text("${index + 1}", style = inter(13.sp, 800, Brand.navy))
                }
                Text(app.t(step), style = inter(14.sp, 400, Brand.navy), modifier = Modifier.weight(1f).padding(top = 3.dp))
            }
        }
    }
}
