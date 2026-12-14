package com.netlet.marketplace.ui.account

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.model.MembershipRules
import com.netlet.marketplace.model.MyMembership
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.net.ShopperMembershipApi
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * The membership card on the account home — the iPhone's `MembershipCard`
 * and the web's, on the owner's word ("with NetLet points"): a member's last
 * day, what membership gives, and — while NetLet sells it — what a month costs
 * in points, how many months, what that comes to against the points the
 * account holds, and Buy with points behind a question naming the cost.
 *
 * The cost the question named is sent with the press (`expectPoints`), so a
 * price NetLet changed in between is refused (`membership.priceMoved`) rather
 * than charged; the card reads the account again after any answer, a failure
 * included, since a lost answer may have bought the months. Nothing is drawn
 * for somebody who is not a member while nothing is for sale.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MembershipCard(userId: Int) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var membership by remember(userId) { mutableStateOf<MyMembership?>(null) }
    var months by remember { mutableStateOf(1) }
    var asking by remember { mutableStateOf(false) }
    var buying by remember { mutableStateOf(false) }

    suspend fun load() {
        try {
            membership = app.client.call(ShopperMembershipApi.mine)
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
        }
    }

    LaunchedEffect(userId) { load() }

    val shown = membership ?: return
    val price = shown.pointsPerMonth ?: 0
    if (!((shown.member && shown.until != null) || price > 0)) return
    val balance = shown.points ?: 0
    val cost = MembershipRules.cost(price, months)
    val problem = if (price > 0) MembershipRules.buyProblem(price, months, balance) else null

    fun buy() {
        asking = false
        if (buying) return
        buying = true
        scope.launch {
            try {
                val answer = app.client.call(ShopperMembershipApi.buy, ShopperMembershipApi.Buy(months, cost))
                app.toast(app.t("membership.bought", "date" to shopDate(answer.endsAt, app.language)))
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                app.toast(app.t((error as? ApiError)?.sayKey ?: "admin.saveFailed"))
            } finally {
                buying = false
                // Read again either way: a failure may be an answer lost on its way back.
                load()
            }
        }
    }

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.of(0xFFE7EDF5, 0xFF1A293D)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            app.t(if (shown.member) "membership.cardTitle" else "membership.offerTitle"),
            style = inter(16.sp, 800, Brand.navy), modifier = Modifier.semantics { heading() },
        )
        if (shown.member && shown.until != null) {
            Text(app.t("membership.until", "date" to shopDate(shown.until, app.language)), style = inter(13.sp, 600, Brand.muted))
        }
        val delivery = shown.freeDeliveryOver?.let(Money::parse)?.let { app.t("membership.benefitDeliveryOver", "amount" to app.money(it)) }
            ?: app.t("membership.benefitDelivery")
        listOf(delivery, app.t("membership.benefitPrices"), app.t("membership.benefitPriority")).forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("•", style = inter(14.sp, 400, Brand.navy.copy(alpha = 0.4f)))
                Text(line, style = inter(14.sp, 400, Brand.body))
            }
        }
        if (price > 0) {
            HorizontalDivider(Modifier.padding(vertical = 4.dp), color = Brand.cardLine)
            Text(app.t("membership.pointsPerMonthLine", "points" to countText(price)), style = inter(13.sp, 600, Brand.navy))
            Text(app.t("membership.monthsLabel"), style = inter(13.sp, 600, Brand.ink))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MembershipRules.monthChoices.forEach { choice ->
                    Chip(app.t("membership.monthsOption", "months" to choice), choice == months) { months = choice }
                }
            }
            val short = problem == "membership.notEnoughPoints"
            Text(
                app.t(if (short) "membership.notEnoughPointsLine" else "membership.costLine", "cost" to countText(cost), "points" to countText(balance)),
                style = inter(12.sp, 400, if (short) Brand.danger else Brand.muted),
            )
            NavyButton(app.t(if (shown.member) "membership.addMonths" else "membership.buy"), Modifier.fillMaxWidth(), enabled = problem == null && !buying) {
                asking = true
            }
        }
    }

    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(app.t("membership.buyTitle"), style = inter(18.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() }) },
            text = { Text(app.t("membership.buyBody", "months" to months, "cost" to countText(cost)), style = inter(15.sp, 400, Brand.body)) },
            confirmButton = { TextButton(::buy) { Text(app.t("membership.buyConfirm", "cost" to countText(cost)), style = inter(15.sp, 600, Brand.navy)) } },
            dismissButton = { TextButton({ asking = false }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
            containerColor = Brand.surface,
        )
    }
}
