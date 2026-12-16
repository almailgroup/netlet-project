package com.netlet.marketplace.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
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
 * The heart on a product's photo. An empty one asks where it goes — Saved
 * items, or a wishlist (private or public) — on the owner's word: the two are
 * different things. A filled one asks before taking it back ("Removing asks
 * first"), off every list as well when it is on one.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun HeartButton(productId: String, name: String, modifier: Modifier = Modifier, size: Dp = 36.dp) {
    val app = LocalApp.current
    val go = com.netlet.marketplace.ui.LocalGo.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val hearted = app.saved.isHearted(productId)
    var asking by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf<HeartStep?>(null) }
    // When the shopper last pressed it: the heart beats once for its own answer.
    var pressedAt by remember { mutableStateOf<Long?>(null) }
    fun save() = scope.launch {
        if (app.saved.toggle(productId)) app.toast(app.t("wish.savedToast")) else app.toast(app.t("error.serverProblem"))
    }
    fun takeBack() = scope.launch {
        val onList = productId in app.saved.wished
        val done = if (onList) app.saved.unwish(productId) else app.saved.toggle(productId)
        app.toast(if (!done) app.t("error.serverProblem") else if (onList) app.t("wish.unwished", "name" to name) else app.t("saved.removed", "name" to name))
    }
    fun wish(public: Boolean) = scope.launch {
        val answer = app.saved.wish(productId, public, app.t(if (public) "wish.defaultPublic" else "wish.defaultPrivate"))
        app.toast(if (answer == null) app.t("error.serverProblem") else app.t(if (public) "wish.addedPublic" else "wish.addedPrivate", "list" to answer.title))
    }
    Box(
        modifier.size(size).shadow(2.dp, CircleShape).clip(CircleShape).background(Color.White)
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                pressedAt = System.currentTimeMillis()
                if (hearted) asking = true else choosing = HeartStep.Kind
            }
            .semantics {
                role = Role.Button
                contentDescription = app.t(if (hearted) "product.removeSaved" else "product.save", "name" to name)
            },
        contentAlignment = Alignment.Center,
    ) { Box(Modifier.beatsWhenPressed(hearted, pressedAt)) { HeartGlyph(filled = hearted, size = size * 0.5f, outline = Brand.photoInk) } }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(app.t("remove.savedTitle"), style = inter(18.sp, 700, Brand.ink)) },
            text = { Text(app.t(if (productId in app.saved.wished) "remove.heartWishedBody" else "remove.savedBody", "name" to name), style = inter(15.sp, 400, Brand.body)) },
            confirmButton = { TextButton({ asking = false; takeBack() }) { Text(app.t("remove.confirm"), style = inter(15.sp, 600, Brand.danger)) } },
            dismissButton = { TextButton({ asking = false }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
            containerColor = Brand.surface,
        )
    }
    choosing?.let { step ->
        androidx.compose.material3.ModalBottomSheet(onDismissRequest = { choosing = null }, containerColor = Brand.surface) {
            HeartQuestion(
                step = step,
                signedIn = app.session.user != null,
                onSaved = { choosing = null; save() },
                onWishlist = { choosing = if (app.session.user != null) HeartStep.Which else HeartStep.SignIn },
                onWish = { public -> choosing = null; wish(public) },
                onBack = { choosing = HeartStep.Kind },
                onSignIn = { choosing = null; go?.tab(com.netlet.marketplace.ui.Tab.PROFILE) },
            )
        }
    }
}

enum class HeartStep { Kind, Which, SignIn }

/** The heart's question, step by step: Saved items or a wishlist, then which wishlist. */
@Composable
fun HeartQuestion(
    step: HeartStep,
    signedIn: Boolean,
    onSaved: () -> Unit,
    onWishlist: () -> Unit,
    onWish: (Boolean) -> Unit,
    onBack: () -> Unit,
    onSignIn: () -> Unit,
) {
    val app = LocalApp.current
    androidx.compose.foundation.layout.Column(
        Modifier.padding(start = 20.dp, end = 20.dp, bottom = 32.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
    ) {
        when (step) {
            HeartStep.Kind -> {
                Text(app.t("wish.kindTitle"), style = inter(20.sp, 700, Brand.ink))
                Text(app.t("wish.kindNote"), style = inter(14.sp, 400, Brand.body))
                ChoiceRow(app.t("wish.savedChoice"), app.t("wish.savedChoiceNote"), onSaved)
                ChoiceRow(app.t("wish.wishlistChoice"), app.t("wish.wishlistChoiceNote"), onWishlist)
            }
            HeartStep.Which -> {
                Text(app.t("wish.chooseTitle"), style = inter(20.sp, 700, Brand.ink))
                Text(app.t("wish.chooseNote"), style = inter(14.sp, 400, Brand.body))
                ChoiceRow(app.t("wish.privateChoice"), app.t("wish.privateChoiceNote")) { onWish(false) }
                ChoiceRow(app.t("wish.publicChoice"), app.t("wish.publicChoiceNote")) { onWish(true) }
                TextButton(onBack) { Text(app.t("wish.backToKind"), style = inter(15.sp, 600, Brand.navy)) }
            }
            HeartStep.SignIn -> {
                Text(app.t("wish.guestTitle"), style = inter(20.sp, 700, Brand.ink))
                Text(app.t("wish.guestNote"), style = inter(14.sp, 400, Brand.body))
                NavyButton(app.t("header.signIn"), Modifier.fillMaxWidth(), onClick = onSignIn)
                TextButton(onBack) { Text(app.t("wish.backToKind"), style = inter(15.sp, 600, Brand.navy)) }
            }
        }
    }
}

@Composable
private fun ChoiceRow(title: String, note: String, onClick: () -> Unit) {
    androidx.compose.foundation.layout.Column(
        Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
            .border(1.dp, Brand.cardLine, androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
            .clickable(onClick = onClick).padding(16.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp),
    ) {
        Text(title, style = inter(16.sp, 700, Brand.navy))
        Text(note, style = inter(14.sp, 400, Brand.body))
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
fun ToastCard(text: String, modifier: Modifier = Modifier, undo: (() -> Unit)? = null) {
    val app = LocalApp.current
    androidx.compose.foundation.layout.Row(
        modifier.shadow(8.dp, androidx.compose.foundation.shape.RoundedCornerShape(16.dp)).clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
            .background(Brand.surface)
            .padding(start = 18.dp, end = if (undo != null) 6.dp else 18.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = inter(14.sp, 600, Brand.navy), modifier = Modifier.weight(1f, fill = false).padding(vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite })
        // Undo, after a move that can be taken back: the site's navy pill.
        undo?.let {
            androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
            Box(
                Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(50)).background(Brand.navyFill)
                    .clickable(onClick = it).semantics { role = Role.Button }.padding(horizontal = 14.dp, vertical = 8.dp),
            ) { Text(app.t("cart.undo"), style = inter(13.sp, 700, Color.White)) }
        }
    }
}
