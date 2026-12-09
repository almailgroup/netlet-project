package com.netlet.marketplace.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/**
 * The heart on a product's photo. An empty one saves it at once; a filled
 * one asks first, since it takes something the shopper kept away ("Removing
 * asks first"). Wishlists come with a later round, so for now the heart is
 * Saved alone — the website's rule while the `wishlists` switch is off.
 */
@Composable
fun HeartButton(productId: String, name: String, modifier: Modifier = Modifier, size: Dp = 36.dp) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val saved = app.saved.isSaved(productId)
    var asking by remember { mutableStateOf(false) }
    fun toggle() = scope.launch {
        val wasSaved = app.saved.isSaved(productId)
        if (app.saved.toggle(productId)) app.toast(if (wasSaved) app.t("saved.removed", "name" to name) else app.t("wish.savedToast"))
        else app.toast(app.t("error.serverProblem"))
    }
    Box(
        modifier.size(size).shadow(2.dp, CircleShape).clip(CircleShape).background(Color.White)
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                if (saved) asking = true else toggle()
            }
            .semantics {
                role = Role.Button
                contentDescription = app.t(if (saved) "product.removeSaved" else "product.save", "name" to name)
            },
        contentAlignment = Alignment.Center,
    ) { HeartGlyph(filled = saved, size = size * 0.5f) }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(app.t("remove.savedTitle"), style = inter(18.sp, 700, Brand.ink)) },
            text = { Text(app.t("remove.savedBody", "name" to name), style = inter(15.sp, 400, Brand.body)) },
            confirmButton = { TextButton({ asking = false; toggle() }) { Text(app.t("remove.confirm"), style = inter(15.sp, 600, Brand.danger)) } },
            dismissButton = { TextButton({ asking = false }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
            containerColor = Brand.surface,
        )
    }
}

/** A heart in the deals' red: an outline, or filled once saved. */
@Composable
fun HeartGlyph(filled: Boolean, size: Dp = 18.dp, color: Color = Brand.deals, outline: Color = Brand.nearBlack) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.5f, h * 0.9f)
            cubicTo(w * 0.1f, h * 0.62f, -w * 0.02f, h * 0.38f, w * 0.12f, h * 0.2f)
            cubicTo(w * 0.25f, h * 0.03f, w * 0.43f, h * 0.06f, w * 0.5f, h * 0.24f)
            cubicTo(w * 0.57f, h * 0.06f, w * 0.75f, h * 0.03f, w * 0.88f, h * 0.2f)
            cubicTo(w * 1.02f, h * 0.38f, w * 0.9f, h * 0.62f, w * 0.5f, h * 0.9f)
            close()
        }
        if (filled) drawPath(path, color)
        else drawPath(path, outline, style = Stroke(width = w * 0.1f, join = androidx.compose.ui.graphics.StrokeJoin.Round))
    }
}

/** The toast: NetLet's white card with navy words, at the top under the header. */
@Composable
fun ToastCard(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier.shadow(8.dp, androidx.compose.foundation.shape.RoundedCornerShape(16.dp)).clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
            .background(Brand.surface)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(horizontal = 18.dp, vertical = 12.dp),
    ) { Text(text, style = inter(14.sp, 600, Brand.navy)) }
}
