package com.netlet.marketplace.ui.checkout

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.model.AddressParts
import com.netlet.marketplace.model.Pin
import com.netlet.marketplace.model.line
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.PinGlyph
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter

/**
 * "Is this your address?" — the web's `AddressConfirm`, the iPhone's
 * `AddressConfirmSheet`: the pin on a still map, the label with its area and
 * governorate, the rest of the parts in a driver's order, who the driver calls
 * and the notes, read back before a new address is saved. "Edit address" goes
 * back to the form as it was.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddressConfirmSheet(
    label: String,
    governorate: String?,
    parts: AddressParts,
    pin: Pin?,
    contactName: String,
    contactPhone: String,
    notes: String,
    saving: Boolean,
    refusal: String?,
    onEdit: () -> Unit,
    onConfirm: () -> Unit,
) {
    val app = LocalApp.current
    val kuwait = app.kuwait
    val comma = if (app.language == Language.AR) "، " else ", "
    val zone = kuwait.governorates.firstOrNull { it.id == governorate }?.label(app.language)
    val area = parts.area?.trim()?.takeIf { it.isNotEmpty() }?.let { kuwait.areaName(it, app.language) }
    val place = listOfNotNull(area, zone).joinToString(comma)
    // The area is said in the pill beside the label, so the line goes on from the block.
    val line = parts.copy(area = null).line(app.language, kuwait)
    val contact = listOf(contactName, contactPhone).map { it.trim() }.filter { it.isNotEmpty() }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onEdit, sheetState = sheet, containerColor = Brand.ground) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(app.t("address.confirmTitle"), style = inter(22.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
                Text(app.t("address.confirmBody"), style = inter(14.sp, 400, Brand.muted))
            }
            if (pin != null) {
                StillPinMap(pin, Modifier.fillMaxWidth().height(170.dp))
            } else {
                Text(
                    app.t("address.confirmNoPin"), style = inter(13.sp, 400, Brand.muted),
                    modifier = Modifier.fillMaxWidth().background(Brand.tint, RoundedCornerShape(14.dp)).padding(12.dp),
                )
            }
            Column(
                Modifier.fillMaxWidth().background(Brand.surface, RoundedCornerShape(16.dp)).border(1.dp, Brand.cardLine, RoundedCornerShape(16.dp)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(36.dp).background(Brand.accentWash, CircleShape), contentAlignment = Alignment.Center) { PinGlyph(18.dp) }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(label.trim(), style = inter(16.sp, 700, Brand.navy))
                            if (place.isNotEmpty()) {
                                Text(place, style = inter(12.sp, 700, Brand.navy), modifier = Modifier.background(Brand.tint, CircleShape).padding(horizontal = 8.dp, vertical = 3.dp))
                            }
                        }
                        if (line.isNotEmpty()) Text(line, style = inter(15.sp, 400, Brand.ink))
                    }
                }
                if (contact.isNotEmpty()) {
                    HorizontalDivider(color = Brand.cardLine)
                    Text("${app.t("address.confirmCall")} ${contact.joinToString(" · ") { "⁨$it⁩" }}", style = inter(14.sp, 400, Brand.ink))
                }
                if (notes.isNotBlank()) {
                    HorizontalDivider(color = Brand.cardLine)
                    Text(notes.trim(), style = inter(14.sp, 400, Brand.ink))
                }
            }
            refusal?.let { Text(it, style = inter(14.sp, 500, Brand.danger)) }
            NavyButton(app.t("address.confirmYes"), Modifier.fillMaxWidth(), enabled = !saving, onClick = onConfirm)
            OutlineButton(app.t("address.confirmEdit"), Modifier.fillMaxWidth(), enabled = !saving, onClick = onEdit)
        }
    }
}
