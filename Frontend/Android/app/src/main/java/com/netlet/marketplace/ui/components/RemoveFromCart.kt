package com.netlet.marketplace.ui.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter

/**
 * "Remove from your cart?" — asked before any line leaves the bag, on the
 * owner's word: the bin at one on every stepper and Remove in a line's menu
 * (the web's `useAskRemoveFromCart`, the iPhone's `RemovalQuestion.cart`).
 * Saving for later and moving to a wishlist do not ask, being moves.
 */
@Composable
fun RemoveFromCartQuestion(name: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val app = LocalApp.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(app.t("remove.cartTitle"), style = inter(18.sp, 700, Brand.ink)) },
        text = { Text(app.t("remove.cartBody", "name" to "⁨$name⁩"), style = inter(15.sp, 400, Brand.body)) },
        confirmButton = { TextButton({ onDismiss(); onConfirm() }) { Text(app.t("remove.confirm"), style = inter(15.sp, 600, Brand.danger)) } },
        dismissButton = { TextButton(onDismiss) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
        containerColor = Brand.surface,
    )
}
