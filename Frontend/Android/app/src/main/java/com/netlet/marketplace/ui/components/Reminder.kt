package com.netlet.marketplace.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.RemindersModel
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.net.FollowApi
import com.netlet.marketplace.ui.LocalGo
import com.netlet.marketplace.ui.Tab
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/**
 * A press on Notify me: on or off for somebody signed in; a guest signs in
 * first, and the reminder is set once they have (`AppModel.settleReminder`).
 */
private fun pressReminder(app: AppModel, product: Product, signIn: () -> Unit) {
    if (app.session.user == null) {
        app.reminders.afterSignIn = RemindersModel.Pending(product.id, product.title)
        signIn()
        return
    }
    if (product.id in app.reminders.working) return
    val next = !app.reminders.isOn(product.id)
    app.scope.launch { app.setReminder(product.id, product.title, next) }
}

/**
 * The product page's "Notify me when back in stock", where Add to cart would
 * be on a product nothing of which can be bought: a navy capsule, white once
 * it is on ("We'll notify you"), with a line saying how it will arrive and how
 * many are waiting.
 */
@Composable
fun ReminderButton(product: Product, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val go = LocalGo.current
    val haptics = LocalHapticFeedback.current
    val on = app.reminders.isOn(product.id)
    val signedIn = app.session.user != null
    var waiting by remember(product.id) { mutableIntStateOf(0) }
    LaunchedEffect(product.id, signedIn) {
        if (signedIn) app.reminders.load()
        waiting = runCatching { app.client.call(FollowApi.demand, FollowApi.ProductId(product.id)) }.getOrDefault(0)
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 50.dp).clip(RoundedCornerShape(50))
                .background(if (on) Brand.surface else Brand.navyFill)
                .then(if (on) Modifier.border(1.dp, Brand.navy, RoundedCornerShape(50)) else Modifier)
                .clickable {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    pressReminder(app, product) { go?.tab(Tab.PROFILE) }
                }
                .semantics {
                    role = Role.Switch
                    selected = on
                    contentDescription = app.t(if (on) "remind.setName" else "remind.name", "name" to product.title)
                }
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(
                (if (on) "✓  " else "") + app.t(if (on) "remind.set" else "remind.button"),
                style = inter(15.sp, 600, if (on) Brand.navy else Color.White),
                textAlign = TextAlign.Center,
            )
        }
        val note = when {
            !signedIn -> "remind.noteGuest"
            app.reminders.byEmail -> "remind.noteEmail"
            else -> "remind.noteInbox"
        }
        Text(app.t(note), style = inter(13.sp, 400, Brand.muted), textAlign = TextAlign.Center)
        if (waiting > 0) {
            Text(
                if (waiting == 1) app.t("follow.waitingOne") else app.t("follow.waiting", "count" to waiting),
                style = inter(13.sp, 500, Brand.body),
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** A card's Notify me: the short words, navy while off, white with a navy rim while on ("Notifying"). */
@Composable
fun ReminderPill(product: Product, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val go = LocalGo.current
    val haptics = LocalHapticFeedback.current
    val on = app.reminders.isOn(product.id)
    Text(
        app.t(if (on) "remind.setShort" else "remind.short"),
        style = inter(13.sp, 600, if (on) Brand.navy else Color.White),
        textAlign = TextAlign.Center,
        maxLines = 1,
        modifier = modifier.fillMaxWidth().heightIn(min = 40.dp).clip(RoundedCornerShape(50))
            .background(if (on) Brand.surface else Brand.navyFill)
            .then(if (on) Modifier.border(1.dp, Brand.navy, RoundedCornerShape(50)) else Modifier)
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                pressReminder(app, product) { go?.tab(Tab.PROFILE) }
            }
            .semantics {
                role = Role.Switch
                selected = on
                contentDescription = app.t(if (on) "remind.setShortName" else "remind.shortName", "name" to product.title)
            }
            .padding(horizontal = 12.dp, vertical = 10.dp),
    )
}
