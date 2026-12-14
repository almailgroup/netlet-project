package com.netlet.marketplace.ui.product

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.model.ListingChecks
import com.netlet.marketplace.model.ProductAddon
import com.netlet.marketplace.model.QuantityPrice
import com.netlet.marketplace.ui.components.TickGlyph
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter

/**
 * Warranty and installation, as the shopper chooses them (3.1.2) — the web's
 * and the iPhone's `AddonPicker`: installation and any other extra are ticks;
 * **the warranty plans are one choice**, radios under "Extended warranty" with
 * "No extended warranty" first and chosen until another is, since a line
 * carries one plan at most and the server keeps one. Each says what it costs
 * per unit — two fridges need two fittings. **Nothing is chosen by default.**
 * Absent when the seller offers none.
 */
@Composable
fun AddonPicker(addons: List<ProductAddon>, chosen: Set<String>, onChange: (Set<String>) -> Unit) {
    if (addons.isEmpty()) return
    val app = LocalApp.current
    val plans = addons.filter { it.isWarranty }
    val planIds = plans.map { it.id }.toSet()
    val plan = chosen.firstOrNull { it in planIds }
    val installs = addons.filter { it.kind == "installation" }
    val others = addons.filter { it.kind != "installation" && !it.isWarranty }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brand.surface)
            .border(1.dp, Brand.cardLine, RoundedCornerShape(18.dp)).padding(vertical = 10.dp, horizontal = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(app.t("product.addons"), style = inter(13.sp, 600, Brand.muted), modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
        installs.forEach { addon -> Tick(addon, addon.id in chosen) { onChange(if (addon.id in chosen) chosen - addon.id else chosen + addon.id) } }
        if (plans.isNotEmpty()) {
            if (installs.isNotEmpty()) Divider()
            Text(
                app.t("product.warrantyPlans"),
                style = inter(14.sp, 700, Brand.navy),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp).semantics { heading() },
            )
            Plan(null, plan == null) { onChange(chosen - planIds) }
            plans.forEach { addon -> Plan(addon, plan == addon.id) { onChange(chosen - planIds + addon.id) } }
        }
        if (others.isNotEmpty()) {
            if (installs.isNotEmpty() || plans.isNotEmpty()) Divider()
            others.forEach { addon -> Tick(addon, addon.id in chosen) { onChange(if (addon.id in chosen) chosen - addon.id else chosen + addon.id) } }
        }
    }
}

@Composable
private fun Divider() = Box(Modifier.fillMaxWidth().padding(vertical = 6.dp, horizontal = 8.dp).height(1.dp).background(Brand.cardLine))

/** A tick: installation or another extra, chosen on its own. */
@Composable
private fun Tick(addon: ProductAddon, on: Boolean, onPress: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .toggleable(value = on, role = Role.Checkbox, onValueChange = { onPress() })
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier.padding(top = 1.dp).size(20.dp).clip(RoundedCornerShape(5.dp))
                .background(if (on) Brand.navyFill else Brand.surface)
                .border(1.5.dp, Brand.navy, RoundedCornerShape(5.dp)),
            contentAlignment = Alignment.Center,
        ) { if (on) TickGlyph(14.dp, androidx.compose.ui.graphics.Color.White) }
        Words(addon.label, addon.price)
    }
}

/** A warranty plan, or none: choosing it unchooses every other plan. */
@Composable
private fun Plan(addon: ProductAddon?, on: Boolean, onPress: () -> Unit) {
    val app = LocalApp.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .selectable(selected = on, role = Role.RadioButton, onClick = onPress)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.padding(top = 1.dp).size(20.dp).clip(CircleShape).border(1.5.dp, Brand.navy, CircleShape), contentAlignment = Alignment.Center) {
            if (on) Box(Modifier.size(10.dp).clip(CircleShape).background(Brand.navy))
        }
        if (addon == null) Text(app.t("product.noWarrantyPlan"), style = inter(14.sp, 500, Brand.navy))
        else Words(addon.label, addon.price)
    }
}

@Composable
private fun Words(label: String, price: com.netlet.marketplace.core.Money) {
    val app = LocalApp.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = inter(14.sp, 700, Brand.navy))
        Text(app.t("product.addonPerUnit", "price" to app.price(price)), style = inter(12.sp, 400, Brand.muted))
    }
}

/**
 * The price for the quantity chosen, extras included — the web's
 * `QuantityPriceBlock` and the iPhone's `QuantityPriceView`: the total large,
 * the was-price for the same many struck beside it, and the unit line always
 * there, so the stepper under it never moves at the first press. TalkBack
 * hears the new total as it changes.
 */
@Composable
fun QuantityPriceBlock(quote: QuantityPrice) {
    val app = LocalApp.current
    val total = app.price(quote.total)
    val step = quote.step?.let { "${ListingChecks.stepText(it.value)} ${app.t(ListingChecks.unitKey(it.unit))}" } ?: ""
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                total,
                style = inter(if (total.length > 16) 22.sp else 26.sp, 800, Brand.ink),
                modifier = Modifier.semantics {
                    liveRegion = LiveRegionMode.Polite
                    this.contentDescription = app.t("product.totalFor", "count" to quote.quantity, "price" to total)
                },
            )
            quote.wasTotal?.let { Text(app.price(it), style = inter(16.sp, 400, Brand.muted).copy(textDecoration = TextDecoration.LineThrough)) }
        }
        Text(
            app.t(quote.unitLineKey, "count" to quote.quantity, "price" to app.price(quote.unit), "step" to step),
            style = inter(14.sp, 600, Brand.muted),
        )
    }
}
