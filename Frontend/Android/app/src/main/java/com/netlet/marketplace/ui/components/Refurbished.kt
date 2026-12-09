package com.netlet.marketplace.ui.components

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter

/*
 * The refurbished section's marks, in its own green (the iPhone's `renewed`):
 * the badge on a card, the note on its page and a refurbished product's, and
 * the card that leads to it from Categories.
 */

/** Two arrows chasing round a circle: used, checked and restored. */
@Composable
fun RenewedGlyph(size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size).clearAndSetSemantics { }) {
        val stroke = this.size.width * 0.13f
        val inset = stroke
        val box = Size(this.size.width - inset * 2, this.size.height - inset * 2)
        val topLeft = Offset(inset, inset)
        drawArc(Brand.renewed, 200f, 130f, false, topLeft, box, style = Stroke(stroke, cap = StrokeCap.Round))
        drawArc(Brand.renewed, 20f, 130f, false, topLeft, box, style = Stroke(stroke, cap = StrokeCap.Round))
        val r = this.size.width / 2 - inset
        val c = Offset(this.size.width / 2, this.size.height / 2)
        // Each arc ends on a small head, pointing round the circle.
        for (end in listOf(330.0, 150.0)) {
            val a = Math.toRadians(end)
            val tip = Offset(c.x + (r * kotlin.math.cos(a)).toFloat(), c.y + (r * kotlin.math.sin(a)).toFloat())
            drawCircle(Brand.renewed, stroke * 0.95f, tip)
        }
    }
}

/** "Refurbished" on a card, under its name. */
@Composable
fun RefurbishedBadge(modifier: Modifier = Modifier) {
    val app = LocalApp.current
    Row(
        modifier.clip(RoundedCornerShape(6.dp)).background(Brand.renewedFill).padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RenewedGlyph(10.dp)
        Spacer(Modifier.width(4.dp))
        Text(app.t("refurbished.badge"), style = inter(11.sp, 700, Brand.renewed))
    }
}

/** The section's note: on its page, and on a refurbished product's own. */
@Composable
fun RefurbishedNote(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Brand.renewedWash)
            .border(1.dp, Brand.renewedFill, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        RenewedGlyph(16.dp, Modifier.padding(top = 2.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = inter(14.sp, 400, Brand.renewed), modifier = Modifier.weight(1f))
    }
}

/** The way into the refurbished section: a card the width of the page saying what the section is. */
@Composable
fun RefurbishedEntry(modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val app = LocalApp.current
    val title = app.t("refurbished.title")
    val note = app.t("refurbished.entryNote")
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brand.renewedWash)
            .border(1.dp, Brand.renewedFill, RoundedCornerShape(18.dp)).clickable(onClick = onOpen)
            .semantics(mergeDescendants = true) { role = Role.Button; contentDescription = "$title, $note" }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(Brand.surface), contentAlignment = Alignment.Center) { RenewedGlyph(24.dp) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = inter(16.sp, 800, Brand.renewed))
            Text(note, style = inter(14.sp, 400, Brand.renewed))
        }
        Text(if (app.language.isRightToLeft) "‹" else "›", style = inter(20.sp, 700, Brand.renewed))
    }
}
