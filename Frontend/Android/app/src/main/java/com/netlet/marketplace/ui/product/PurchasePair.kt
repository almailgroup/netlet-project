package com.netlet.marketplace.ui.product

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter

/**
 * Add to cart and Buy now side by side, the iPhone's `PurchaseButtons` and
 * the website's preview pair (`PREVIEW_TONE`): Add to cart navy, Buy now
 * white with a navy rim. Add to cart turns green with a tick and "Added" for
 * a moment once it took (`added`), where the finger is.
 */
@Composable
fun PurchasePair(
    addLabel: String,
    buyLabel: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    added: Boolean = false,
    onAdd: () -> Unit,
    onBuy: () -> Unit,
) {
    val app = LocalApp.current
    val fill by animateColorAsState(if (added) Brand.successSolid else Brand.navyFill, label = "add to cart")
    Row(modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.5f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier.weight(1f).height(50.dp).clip(RoundedCornerShape(50)).background(fill)
                .clickable(enabled = enabled, onClick = onAdd).semantics { role = Role.Button }.padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (added) "✓  " + app.t("ios.product.added") else addLabel,
                style = inter(15.sp, 700, Color.White),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                // The tick is said too, where the finger is.
                modifier = if (added) Modifier.semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite } else Modifier,
            )
        }
        Box(
            Modifier.weight(1f).height(50.dp).clip(RoundedCornerShape(50)).background(Brand.surface)
                .border(1.5.dp, Brand.navy, RoundedCornerShape(50))
                .clickable(enabled = enabled, onClick = onBuy).semantics { role = Role.Button }.padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(buyLabel, style = inter(15.sp, 700, Brand.navy), textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** What Add to cart says: View cart once the line is in the bag, a pre-order's own words, and the quantity past one. */
@Composable
fun addToCartLabel(inBag: Boolean, preorder: Boolean, quantity: Int): String {
    val app = LocalApp.current
    return when {
        inBag -> app.t("product.viewCart")
        preorder -> if (quantity > 1) app.t("product.preorderCount", "count" to quantity) else app.t("product.preorderAction")
        quantity > 1 -> app.t("product.addToCartCount", "count" to quantity)
        else -> app.t("product.addToCart")
    }
}

/** What Buy now says: the quantity it will buy, past one. */
@Composable
fun buyNowLabel(quantity: Int): String {
    val app = LocalApp.current
    return if (quantity > 1) app.t("product.buyNowCount", "count" to quantity) else app.t("product.buyNow")
}
