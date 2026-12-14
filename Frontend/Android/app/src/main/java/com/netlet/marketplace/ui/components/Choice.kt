package com.netlet.marketplace.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter

/** How much of a set is chosen: none, some or all. */
enum class Chosen { NONE, SOME, ALL }

/**
 * The cart's choice circle (`ChoiceCircle` on the web and in the iPhone app):
 * navy with a tick once chosen, a minus for "some", an empty ring otherwise.
 * The whole 44 square is the press, and its word, when there is one, is part
 * of it ("All"); the label it is named by starts with that word, so somebody
 * driving the phone by voice says what they see.
 */
@Composable
fun ChoiceCircle(state: Chosen, label: String, word: String? = null, onToggle: (Boolean) -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(12.dp))
            .toggleable(value = state == Chosen.ALL, role = Role.Checkbox) { onToggle(it) }
            .semantics { contentDescription = label; if (state == Chosen.SOME) stateDescription = "−" }
            .padding(end = if (word != null) 8.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(22.dp).clip(CircleShape)
                    .background(if (state == Chosen.NONE) Color.Transparent else Brand.navyFill)
                    .border(2.dp, if (state == Chosen.NONE) Brand.line else Brand.navyFill, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (state != Chosen.NONE) Canvas(Modifier.size(12.dp)) {
                    val w = size.width
                    if (state == Chosen.ALL) {
                        drawLine(Color.White, Offset(w * 0.1f, w * 0.55f), Offset(w * 0.4f, w * 0.82f), 2.2.dp.toPx(), StrokeCap.Round)
                        drawLine(Color.White, Offset(w * 0.4f, w * 0.82f), Offset(w * 0.92f, w * 0.2f), 2.2.dp.toPx(), StrokeCap.Round)
                    } else {
                        drawLine(Color.White, Offset(w * 0.15f, w * 0.5f), Offset(w * 0.85f, w * 0.5f), 2.2.dp.toPx(), StrokeCap.Round)
                    }
                }
            }
        }
        word?.let { Text(it, style = inter(14.sp, 600, Brand.ink)) }
    }
}
