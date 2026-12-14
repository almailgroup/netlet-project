package com.netlet.marketplace.ui.account

import com.netlet.marketplace.ui.components.ChevronGlyph
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.model.ItemJourney
import com.netlet.marketplace.model.OrderLine
import com.netlet.marketplace.model.OrderSteps
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter

/** How the band looks: where the item is, and for one that arrived, whether it can be or was rated. */
internal enum class BandLook { PROCESSING, ON_THE_WAY, DELIVERED, RATE, RATED, CANCELLED, RETURNED }

/** What a press on the band does. */
internal enum class BandAct { TRACK, RATE, EDIT }

internal fun bandLook(line: OrderLine): BandLook = when (ItemJourney.stage(ItemJourney.progress(line).kind)) {
    ItemJourney.Stage.PROCESSING -> BandLook.PROCESSING
    ItemJourney.Stage.ON_THE_WAY -> BandLook.ON_THE_WAY
    ItemJourney.Stage.DELIVERED -> when {
        line.review != null -> BandLook.RATED
        line.mayRate -> BandLook.RATE
        else -> BandLook.DELIVERED
    }
    ItemJourney.Stage.CANCELLED -> BandLook.CANCELLED
    ItemJourney.Stage.RETURNED -> BandLook.RETURNED
}

internal fun bandAct(look: BandLook, tracked: Boolean): BandAct? = when (look) {
    BandLook.RATE -> BandAct.RATE
    BandLook.RATED -> BandAct.EDIT
    else -> if (tracked) BandAct.TRACK else null
}

private val Gold: Color get() = Brand.of(0xFFB7791F, 0xFFFFC94A)
private val StarOnNavy = Color(0xFFFFD66B)
private val Arrived: Color get() = Brand.of(0xFF2F7D43, 0xFF5DBB72)
private val Ahead: Color get() = Brand.of(0xFFDBE3EE, 0xFF3A4458)

private fun fill(look: BandLook) = when (look) {
    BandLook.PROCESSING -> Brand.of(0xFFFFF8E9, 0xFF2E2614)
    BandLook.ON_THE_WAY -> Brand.of(0xFFF1F6FD, 0xFF172338)
    BandLook.DELIVERED, BandLook.RATE, BandLook.RATED -> Brand.of(0xFFEFF8F2, 0xFF15281C)
    BandLook.CANCELLED -> Brand.of(0xFFFDF2F1, 0xFF2E1816)
    BandLook.RETURNED -> Brand.of(0xFFF3F6FA, 0xFF1C222D)
}

private fun edge(look: BandLook) = when (look) {
    BandLook.PROCESSING -> Brand.of(0xFFF1DFB3, 0xFF4A3D1E)
    BandLook.ON_THE_WAY -> Brand.of(0xFFD6E3F5, 0xFF2A3A55)
    BandLook.DELIVERED, BandLook.RATE, BandLook.RATED -> Brand.of(0xFFCFE7D6, 0xFF24412D)
    BandLook.CANCELLED -> Brand.of(0xFFF2D2CD, 0xFF4D2622)
    BandLook.RETURNED -> Brand.of(0xFFDDE4EE, 0xFF323B4B)
}

private fun ink(look: BandLook) = when (look) {
    BandLook.DELIVERED, BandLook.RATE, BandLook.RATED -> Brand.success
    BandLook.CANCELLED -> Brand.of(0xFF8C2F22, 0xFFF2A79C)
    BandLook.RETURNED -> Brand.of(0xFF3D5170, 0xFFC4CBD7)
    else -> Brand.navy
}

/**
 * Where one item is, a band the item's full width under its row — the
 * iPhone's `ItemStatusBar`, the website's `ItemStatus`: a picture on a white
 * plate (the store getting it ready, the van, the house with a tick), where
 * it is in bold, the tracker's four steps as a strip, the store's estimate
 * while it is still coming, and at its end what a press does — Track order
 * while a parcel holds it, Rate once it arrived and may be rated, Edit your
 * review once rated. The whole band is that press; with nothing to do it is
 * the status alone.
 */
@Composable
internal fun ItemStatusBand(line: OrderLine, steps: OrderSteps?, onTrack: () -> Unit, onRate: () -> Unit) {
    val app = LocalApp.current
    val progress = ItemJourney.progress(line)
    val look = bandLook(line)
    val act = bandAct(look, ItemJourney.tracks(steps, line.id))
    val phrase = progressWords(app, progress)
    val parcel = ItemJourney.parcelOf(steps, line.id)
    val expected = parcel?.takeIf { look == BandLook.PROCESSING || look == BandLook.ON_THE_WAY }?.let { promiseWords(app, it) }
    val late = parcel?.promise?.late == true
    val press = when (act) {
        BandAct.TRACK -> app.t("orders.track") + ": " + line.productTitle
        BandAct.RATE -> app.t("review.dialogTitle", "name" to line.productTitle)
        BandAct.EDIT -> app.t("review.edit") + ": " + line.productTitle
        null -> null
    }
    val spoken = listOfNotNull(phrase, expected, press).joinToString(", ")
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(fill(look)).border(1.dp, edge(look), shape)
            .then(if (act != null) Modifier.clickable { if (act == BandAct.TRACK) onTrack() else onRate() } else Modifier)
            .semantics(mergeDescendants = true) {
                contentDescription = spoken
                if (act != null) role = Role.Button
            }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(44.dp, 40.dp).clip(RoundedCornerShape(10.dp)).background(Color.White), contentAlignment = Alignment.Center) {
            BandPicture(look)
        }
        Column(Modifier.weight(1f)) {
            Text(phrase, style = inter(14.sp, 800, ink(look)))
            ItemJourney.step(progress.kind)?.let { at -> StepStrip(at, Modifier.padding(top = 6.dp)) }
            if (look == BandLook.RATED) {
                Row(Modifier.padding(top = 5.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    for (star in 1..5) Text(if (star <= (line.review?.rating ?: 0)) "★" else "☆", style = inter(12.sp, 700, Gold))
                }
            }
            expected?.let { Text(it, style = inter(12.sp, 600, if (late) Brand.accentInk else Brand.success), modifier = Modifier.padding(top = 4.dp)) }
        }
        act?.let { BandPill(it) }
    }
}

/** The tracker's four steps: done in navy, the one it is at in orange, ahead pale; all green at the door. */
@Composable
private fun StepStrip(at: Int, modifier: Modifier) {
    Row(modifier.widthIn(max = 136.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        for (index in 0 until 4) {
            val colour = when {
                at == 3 -> Arrived
                index < at -> Brand.navy
                index == at -> Brand.orange
                else -> Ahead
            }
            Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(colour))
        }
    }
}

@Composable
private fun BandPill(act: BandAct) {
    val app = LocalApp.current
    val edit = act == BandAct.EDIT
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.heightIn(min = 36.dp).clip(shape).background(if (edit) Brand.surface else Brand.navyFill)
            .then(if (edit) Modifier.border(1.dp, Brand.line, shape) else Modifier)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (act == BandAct.RATE) {
            Text("★", style = inter(13.sp, 700, StarOnNavy))
            Spacer(Modifier.width(4.dp))
        }
        Text(
            app.t(when (act) { BandAct.TRACK -> "orders.track"; BandAct.RATE -> "orders.pickRate"; BandAct.EDIT -> "review.edit" }),
            style = inter(13.sp, 700, if (edit) Brand.navy else Color.White),
            maxLines = 1,
        )
        if (act == BandAct.TRACK) {
            Spacer(Modifier.width(4.dp))
            ChevronGlyph(11.dp, Color.White)
        }
    }
}

/** The plate's picture: NetLet's store, its van facing the page's end, the house with a green tick, or a stop or a way back. */
@Composable
private fun BandPicture(look: BandLook) {
    val rtl = LocalApp.current.language.isRightToLeft
    Canvas(Modifier.size(28.dp)) {
        when (look) {
            BandLook.PROCESSING -> store()
            BandLook.ON_THE_WAY -> if (rtl) scale(-1f, 1f) { van() } else van()
            BandLook.DELIVERED, BandLook.RATE, BandLook.RATED -> house()
            BandLook.CANCELLED -> stopped()
            BandLook.RETURNED -> returned()
        }
    }
}

private fun DrawScope.store() {
    val w = size.width
    val line = Stroke(w * 0.07f, join = StrokeJoin.Round)
    // The walls and the door.
    drawRect(Color.White, Offset(w * 0.14f, w * 0.38f), Size(w * 0.72f, w * 0.5f))
    drawRect(Brand.deepNavy, Offset(w * 0.14f, w * 0.38f), Size(w * 0.72f, w * 0.5f), style = line)
    drawRect(Brand.deepNavy, Offset(w * 0.42f, w * 0.6f), Size(w * 0.16f, w * 0.28f))
    // The orange-and-white awning.
    for (i in 0 until 4) {
        drawRect(if (i % 2 == 0) Brand.orange else Color.White, Offset(w * (0.08f + i * 0.21f), w * 0.18f), Size(w * 0.21f, w * 0.2f))
    }
    drawRoundRect(Brand.deepNavy, Offset(w * 0.08f, w * 0.18f), Size(w * 0.84f, w * 0.2f), CornerRadius(w * 0.03f), style = line)
}

private fun DrawScope.van() {
    val w = size.width
    val line = Stroke(w * 0.06f, join = StrokeJoin.Round)
    val body = Path().apply {
        moveTo(w * 0.04f, w * 0.26f); lineTo(w * 0.62f, w * 0.26f); lineTo(w * 0.62f, w * 0.36f)
        lineTo(w * 0.8f, w * 0.36f); lineTo(w * 0.96f, w * 0.54f); lineTo(w * 0.96f, w * 0.74f); lineTo(w * 0.04f, w * 0.74f); close()
    }
    drawPath(body, Brand.deepNavy)
    // The orange stripe along its side, and the window.
    drawRect(Brand.orange, Offset(w * 0.04f, w * 0.5f), Size(w * 0.58f, w * 0.08f))
    drawPath(Path().apply { moveTo(w * 0.68f, w * 0.42f); lineTo(w * 0.78f, w * 0.42f); lineTo(w * 0.88f, w * 0.54f); lineTo(w * 0.68f, w * 0.54f); close() }, Color.White)
    for (x in listOf(0.26f, 0.76f)) {
        drawCircle(Color.White, w * 0.12f, Offset(w * x, w * 0.76f))
        drawCircle(Color(0xFF1F2229), w * 0.1f, Offset(w * x, w * 0.76f))
        drawCircle(Color.White, w * 0.035f, Offset(w * x, w * 0.76f))
    }
    drawPath(body, Brand.deepNavy, style = line)
}

private fun DrawScope.house() {
    val w = size.width
    val line = Stroke(w * 0.07f, join = StrokeJoin.Round)
    drawRect(Color.White, Offset(w * 0.2f, w * 0.46f), Size(w * 0.56f, w * 0.42f))
    drawRect(Brand.deepNavy, Offset(w * 0.2f, w * 0.46f), Size(w * 0.56f, w * 0.42f), style = line)
    drawRect(Brand.deepNavy, Offset(w * 0.4f, w * 0.62f), Size(w * 0.16f, w * 0.26f))
    // NetLet's orange roof.
    val roof = Path().apply { moveTo(w * 0.08f, w * 0.5f); lineTo(w * 0.48f, w * 0.14f); lineTo(w * 0.88f, w * 0.5f) }
    drawPath(roof, Brand.orange, style = Stroke(w * 0.12f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    // The green tick on its corner.
    drawCircle(Arrived, w * 0.17f, Offset(w * 0.82f, w * 0.2f))
    drawCircle(Color.White, w * 0.17f, Offset(w * 0.82f, w * 0.2f), style = Stroke(w * 0.04f))
    val tick = Path().apply { moveTo(w * 0.74f, w * 0.2f); lineTo(w * 0.8f, w * 0.26f); lineTo(w * 0.9f, w * 0.14f) }
    drawPath(tick, Color.White, style = Stroke(w * 0.05f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.stopped() {
    val w = size.width
    val colour = Color(0xFF8C2F22)
    drawCircle(colour, w * 0.36f, Offset(w * 0.5f, w * 0.5f), style = Stroke(w * 0.08f))
    drawLine(colour, Offset(w * 0.36f, w * 0.36f), Offset(w * 0.64f, w * 0.64f), w * 0.08f, StrokeCap.Round)
    drawLine(colour, Offset(w * 0.64f, w * 0.36f), Offset(w * 0.36f, w * 0.64f), w * 0.08f, StrokeCap.Round)
}

private fun DrawScope.returned() {
    val w = size.width
    val colour = Color(0xFF3D5170)
    val path = Path().apply {
        moveTo(w * 0.3f, w * 0.3f); lineTo(w * 0.62f, w * 0.3f)
        cubicTo(w * 0.86f, w * 0.3f, w * 0.86f, w * 0.72f, w * 0.62f, w * 0.72f); lineTo(w * 0.24f, w * 0.72f)
    }
    drawPath(path, colour, style = Stroke(w * 0.08f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(Path().apply { moveTo(w * 0.4f, w * 0.18f); lineTo(w * 0.26f, w * 0.3f); lineTo(w * 0.4f, w * 0.42f) }, colour, style = Stroke(w * 0.08f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** Where one item is: its parcel's tracker in a sheet, as the iPhone's `TrackOrderSheet` opens with the item's line. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TrackItemSheet(reference: String, parcel: OrderSteps.Parcel, onClose: () -> Unit) {
    val app = LocalApp.current
    ModalBottomSheet(onDismissRequest = onClose, containerColor = Brand.surface, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(app.t("track.title"), style = inter(20.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
            ParcelTrack(parcel)
            // On the road, the driver too while they share where they are.
            if (stepKey(parcel.step) == "track.onTheWay") TrackingPanel(reference)
        }
    }
}
