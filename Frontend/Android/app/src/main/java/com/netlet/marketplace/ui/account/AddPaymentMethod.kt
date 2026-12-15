package com.netlet.marketplace.ui.account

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LockGlyph
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter

/** The three ways the preview shows, in checkout's order of the online ways. */
internal enum class AddWay(val title: String, val tag: String) {
    CARD("payments.add.typeCard", "card"),
    KNET("checkout.payKnet", "knet"),
    APPLE("checkout.payApple", "apple"),
}

/**
 * "Add a payment method", drawn ahead of the payment provider — the web's
 * `AddPaymentMethod` and the iPhone's `AddPaymentMethodSheet`, on the owner's
 * word ("add a mockup design for adding your payment method … later on we
 * will integrate the payment methods … so do the design for now for it to be
 * ready for future"). The saved cards' Add opens it.
 *
 * It says it is a preview before anything else. Choosing Card shows a card's
 * face, its four boxes, a switch to make it the default and Save card, all
 * switched off: a box that took a real card number and could not keep it
 * would be a form that lies. KNET is paid on the bank's own page and saves
 * nothing; Apple Pay uses the cards in the shopper's Apple Wallet.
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
                    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (entry in AddWay.entries) {
                            val chosen = entry == way
                            Column(
                                Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                                    .selectable(selected = chosen, role = Role.RadioButton) { way = entry }
                                    .padding(vertical = 6.dp).testTag("add-payment-way-${entry.tag}"),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                WayFace(entry, chosen)
                                Text(app.t(entry.title), style = inter(12.sp, 700, Brand.navy), modifier = Modifier.padding(top = 6.dp))
                            }
                        }
                    }
                }
                when (way) {
                    AddWay.CARD -> CardPreview()
                    AddWay.KNET -> KnetPreview()
                    AddWay.APPLE -> ApplePreview()
                }
            }
            if (way == AddWay.CARD) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp).heightIn(min = 50.dp)
                        .clip(RoundedCornerShape(50)).background(Brand.well)
                        .testTag("add-payment-save")
                        .clearAndSetSemantics { role = Role.Button; disabled(); contentDescription = app.t("payments.add.save") + ", " + app.t("checkout.paySoon") },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                ) {
                    LockGlyph(14.dp, Brand.muted)
                    Text(app.t("payments.add.save"), style = inter(15.sp, 700, Brand.muted))
                    Text(
                        app.t("checkout.paySoon"), style = inter(12.sp, 700, Brand.muted),
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(Brand.surface).padding(horizontal = 8.dp, vertical = 2.dp),
                    )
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

/** A way's round face, checkout's mockups on the web and the iPhone: never a brand's own file. */
@Composable
private fun WayFace(way: AddWay, chosen: Boolean) {
    val fill = if (way == AddWay.APPLE) Color.Black else Color.White
    Box(
        Modifier.size(62.dp).clip(CircleShape)
            .border(if (chosen) 2.dp else 1.dp, if (chosen) Brand.deepNavy else Brand.cardLine, CircleShape)
            .padding(3.dp).clip(CircleShape).background(fill).clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            when (way) {
                AddWay.CARD -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("VISA", style = inter(11.sp, 900, Color(0xFF1A1F71)).copy(fontStyle = FontStyle.Italic))
                    MastercardMark(Modifier.size(width = 24.dp, height = 15.dp))
                }
                AddWay.KNET -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("KNET", style = inter(13.sp, 900, Color(0xFF0B4EA2)))
                    Box(Modifier.padding(top = 3.dp).size(width = 26.dp, height = 3.dp).clip(RoundedCornerShape(50)).background(Color(0xFF2FA84F)))
                }
                AddWay.APPLE -> ApplePayMark(Color.White)
            }
        }
    }
}

@Composable
private fun MastercardMark(modifier: Modifier) {
    Canvas(modifier) {
        val r = size.height / 2
        drawCircle(Color(0xFFEB001B), r, Offset(r, r))
        drawCircle(Color(0xFFF79E1B).copy(alpha = 0.92f), r, Offset(size.width - r, r))
    }
}

/** The Apple mark (the web's own path, in its 814 × 1000 box) and "Pay", read left to right. */
private val APPLE_PATH by lazy {
    PathParser().parsePathString(
        "M788.1 340.9c-5.8 4.5-108.2 62.2-108.2 190.5 0 148.4 130.3 200.9 134.2 202.2-.6 3.2-20.7 71.9-68.7 141.9-42.8 61.6-87.5 123.1-155.5 123.1s-85.5-39.5-164-39.5c-76.5 0-103.7 40.8-165.9 40.8s-105.6-57-155.5-127C46.7 790.7 0 663 0 541.8c0-194.4 126.4-297.5 250.8-297.5 66.1 0 121.2 43.4 162.7 43.4 39.5 0 101.1-46 176.3-46 28.5 0 130.9 2.6 198.3 99.2zm-234-181.5c31.1-36.9 53.1-88.1 53.1-139.3 0-7.1-.6-14.3-1.9-20.1-50.6 1.9-110.8 33.7-147.1 75.8-28.5 32.4-55.1 83.6-55.1 135.5 0 7.8 1.3 15.6 1.9 18.1 3.2.6 8.4 1.3 13.6 1.3 45.4 0 102.5-30.4 135.5-71.3z",
    ).toPath()
}

@Composable
private fun ApplePayMark(ink: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        Canvas(Modifier.size(width = 12.dp, height = 14.dp)) {
            scale(size.height / 1000f, pivot = Offset.Zero) { drawPath(APPLE_PATH, ink) }
        }
        Text("Pay", style = inter(13.sp, 600, ink))
    }
}

@Composable
private fun CardPreview() {
    val app = LocalApp.current
    Column(Modifier.testTag("add-payment-card"), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CardFace(app.t("payments.add.nameOnCard")) }
        Text(app.t("payments.add.accepts"), style = inter(13.sp, 400, Brand.muted))
        LabeledField(app.t("payments.add.cardNumber"), "", {}, keyboard = KeyboardType.Number, placeholder = "1234 5678 9012 3456", ltr = true, enabled = false)
        LabeledField(app.t("payments.add.nameOnCard"), "", {}, placeholder = app.t("payments.add.nameHint"), enabled = false)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LabeledField(app.t("payments.add.expiry"), "", {}, Modifier.weight(1f), keyboard = KeyboardType.Number, placeholder = app.t("payments.add.expiryHint"), ltr = true, enabled = false)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LabeledField(app.t("payments.add.cvv"), "", {}, keyboard = KeyboardType.Number, placeholder = "123", ltr = true, enabled = false)
                Text(app.t("payments.add.cvvHint"), style = inter(12.sp, 500, Brand.muted))
            }
        }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).border(1.dp, Brand.cardLine, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(app.t("payments.add.makeDefault"), style = inter(14.sp, 700, Brand.navy), modifier = Modifier.weight(1f))
            Switch(checked = false, onCheckedChange = null, enabled = false, colors = SwitchDefaults.colors(checkedTrackColor = Brand.control))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.padding(top = 2.dp)) { LockGlyph(13.dp, Brand.muted) }
            Text(app.t("payments.add.tokenNote"), style = inter(13.sp, 400, Brand.muted))
        }
    }
}

/**
 * A card's face as the boxes would fill it, for the eye alone. A card is
 * printed left to right in either language, so it is laid out that way on
 * the Arabic page too.
 */
@Composable
private fun CardFace(nameLabel: String) {
    val navy = Color(0xFF0A285A)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            Modifier.widthIn(max = 340.dp).fillMaxWidth().aspectRatio(1.586f)
                .shadow(14.dp, RoundedCornerShape(20.dp), ambientColor = navy, spotColor = navy)
                .clip(RoundedCornerShape(20.dp)).background(navy).clearAndSetSemantics { },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(Color(0xFF123A78), size.width * 0.33f, Offset(size.width * 0.88f, size.height * 0.08f))
                drawCircle(Color(0xFF0D3372), size.width * 0.3f, Offset(size.width * 0.18f, size.height * 1.05f))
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
                        val stroke = Stroke(2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                        val centre = Offset(size.width * 0.1f, size.height / 2)
                        for (r in listOf(0.35f, 0.6f, 0.85f).map { it * size.width }) {
                            drawArc(Color.White.copy(alpha = 0.8f), -45f, 90f, false, topLeft = Offset(centre.x - r, centre.y - r), size = Size(r * 2, r * 2), style = stroke)
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                Text("•••• •••• •••• ••••", style = inter(20.sp, 600, Color.White.copy(alpha = 0.9f)).copy(letterSpacing = 2.sp), maxLines = 1)
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f)) {
                        Text(nameLabel, style = inter(12.sp, 400, Color.White.copy(alpha = 0.65f)), maxLines = 1)
                        Text("MM/YY", style = inter(13.sp, 600, Color.White.copy(alpha = 0.85f)))
                    }
                    Text("VISA", style = inter(18.sp, 900, Color.White).copy(fontStyle = FontStyle.Italic))
                    Spacer(Modifier.size(8.dp))
                    MastercardMark(Modifier.size(width = 36.dp, height = 22.dp))
                }
            }
        }
    }
}

@Composable
private fun KnetPreview() {
    val app = LocalApp.current
    Column(Modifier.testTag("add-payment-knet"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(app.t("payments.add.knetBody"), style = inter(14.sp, 400, Brand.body))
        for ((index, step) in listOf("payments.add.knetStep1", "payments.add.knetStep2", "payments.add.knetStep3").withIndex()) {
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

@Composable
private fun ApplePreview() {
    val app = LocalApp.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).border(1.dp, Brand.cardLine, RoundedCornerShape(16.dp)).padding(14.dp)
            .semantics(mergeDescendants = true) { }.testTag("add-payment-apple"),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(56.dp).clip(CircleShape).background(Color.Black).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { ApplePayMark(Color.White) }
        }
        Text(app.t("payments.add.appleBody"), style = inter(14.sp, 400, Brand.body), modifier = Modifier.weight(1f))
    }
}
