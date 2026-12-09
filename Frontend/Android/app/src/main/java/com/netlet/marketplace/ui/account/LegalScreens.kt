package com.netlet.marketplace.ui.account

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.model.LegalText
import com.netlet.marketplace.model.ShopContact
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.net.SupportApi
import com.netlet.marketplace.net.WishApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.BackChevron
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.TAB_BAR_ROOM
import com.netlet.marketplace.ui.theme.inter

/**
 * One of the three documents — the terms, the privacy policy or the seller
 * agreement (`legal/<doc>`, the iPhone's `LegalView`, the web's
 * `pages/Legal.tsx`): its sections in order, every sentence with the code's
 * own figures, and a paragraph about a service the shop does not run left out.
 */
@Composable
fun LegalScreen(go: Go, document: String) {
    val app = LocalApp.current
    Column(
        Modifier.fillMaxSize().background(Brand.ground).verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = TAB_BAR_ROOM),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.statusBarsPadding().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            BackChevron { go.back() }
        }
        LegalContentView(document)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
            Text(app.t("legal.questions"), style = inter(14.sp, 400, Brand.body))
            OnwardRow(app.t("legal.goToHelp")) { go.helpCentre() }
            if (document == "sellers") {
                OnwardRow(app.t("footer.sellWithUs")) { go.sell() }
                OnwardRow(app.t("footer.terms")) { go.legal("terms") }
            } else {
                OnwardRow(app.t(if (document == "terms") "footer.privacy" else "footer.terms")) { go.legal(if (document == "terms") "privacy" else "terms") }
                OnwardRow(app.t("footer.returns")) { go.returnsPolicy() }
            }
        }
    }
}

/**
 * The document's own words, drawn on a page or over the sign-up form: who
 * runs the shop when it is recorded, the day it last changed, and every
 * section with only the paragraphs about services the shop runs.
 */
@Composable
fun LegalContentView(document: String) {
    val app = LocalApp.current
    val legal = app.reference.legal
    val doc = legal.documents[document] ?: return
    var company by remember { mutableStateOf<ShopContact.Company?>(null) }
    var returnDays by remember { mutableStateOf<Int?>(null) }
    var running by remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(document) {
        suspend fun <T> quietly(read: suspend () -> T): T? = try { read() } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            null
        }
        company = quietly { app.client.call(SupportApi.channels) }?.company
        returnDays = quietly { app.client.call(Api.returnPolicy) }?.returnWindowDays
        running = buildSet {
            if (quietly { app.client.call(WishApi.channels) }?.email == true) add("email")
            // Off unless the shop has switched it on: it sends shoppers' photos to Google.
            if (app.isOn("tryOn")) add("tryOn")
            // Apple is asked for driving times only while a signing key is set up.
            if (quietly { app.client.call(Api.mapProviders) }?.drivingTimes == true) add("drivingTimes")
        }
    }
    val figures = LegalText.figures(legal, returnDays) { shopDay(it, app.language) }
    val intro = company?.let { app.t(doc.intro, *(figures + ("operator" to LegalText.operatorName(it, app.language))).toPairs()) }
        ?: app.t(doc.plain, *figures.toPairs())
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(app.t(doc.title), style = inter(26.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
        Text(intro, style = inter(15.sp, 400, Brand.body, lineHeight = 22.sp))
        if (legal.updated.isNotEmpty()) {
            Text(app.t("legal.updated", "date" to shopDay(legal.updated, app.language)), style = inter(12.sp, 400, Brand.muted))
        }
        HorizontalDivider(color = Brand.cardLine)
        for (section in doc.sections) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(app.t(section.title), style = inter(18.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
                for (paragraph in section.body.filter { LegalText.shown(it, running) }) {
                    Text(app.t(paragraph.key, *figures.toPairs()), style = inter(15.sp, 400, Brand.body, lineHeight = 22.sp))
                }
            }
        }
    }
}

/**
 * What happens to a return (`returns-policy`, the iPhone's
 * `ReturnsPolicyView`, the web's `/returns`): the window, how each reason is
 * decided, and what comes after, with the way to start one.
 */
@Composable
fun ReturnsPolicyScreen(go: Go) {
    val app = LocalApp.current
    var days by remember { mutableStateOf(app.reference.legal.figures["days"]?.content?.toIntOrNull() ?: 14) }
    LaunchedEffect(Unit) {
        try { days = app.client.call(Api.returnPolicy).returnWindowDays } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
        }
    }
    val decided = listOf(
        "returnsPage.faultTitle" to "returnsPage.faultBody",
        "returnsPage.mindTitle" to "returnsPage.mindBody",
        "returnsPage.otherTitle" to "returnsPage.otherBody",
    )
    val after = listOf(
        "returnsPage.exchangeTitle" to "returnsPage.exchangeBody",
        "returns.condition.title" to "returns.condition.body",
        "returns.refund.title" to "returns.refund.body",
    )
    Column(
        Modifier.fillMaxSize().background(Brand.ground).verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = TAB_BAR_ROOM),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.statusBarsPadding().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            BackChevron { go.back() }
            Spacer(Modifier.width(12.dp))
            Text(app.t("returnsPage.title"), style = inter(22.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
        }
        Text(app.t("returnsPage.intro", "days" to days), style = inter(15.sp, 400, Brand.body, lineHeight = 22.sp))
        NavyButton(app.t("returnsPage.start"), Modifier.fillMaxWidth()) { go.orders() }
        Text(app.t("returnsPage.startNote"), style = inter(13.sp, 400, Brand.muted))
        Text(app.t("returnsPage.howDecided"), style = inter(19.sp, 700, Brand.ink), modifier = Modifier.padding(top = 6.dp).semantics { heading() })
        PolicyRows(app, decided, days)
        Text(app.t("shipping.returns.title"), style = inter(19.sp, 700, Brand.ink), modifier = Modifier.padding(top = 6.dp).semantics { heading() })
        PolicyRows(app, after, days)
        OnwardRow("${app.t("returnsPage.questions")} ${app.t("support.section")}") { go.helpCentre() }
    }
}

@Composable
private fun PolicyRows(app: AppModel, rows: List<Pair<String, String>>, days: Int) {
    Column(Card, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        for ((title, body) in rows) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(app.t(title), style = inter(15.sp, 700, Brand.navy))
                Text(app.t(body, "days" to days), style = inter(14.sp, 400, Brand.body))
            }
        }
    }
}

/** A row that opens another page: its words and an onward arrow that turns with the page. */
@Composable
internal fun OnwardRow(title: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.surface)
            .border(1.dp, Brand.cardLine, RoundedCornerShape(16.dp)).clickable(onClick = onClick)
            .semantics { role = Role.Button }.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = inter(15.sp, 700, Brand.navy), modifier = Modifier.weight(1f))
        Text(if (LocalApp.current.language.isRightToLeft) "←" else "→", style = inter(15.sp, 700, Brand.navy))
    }
}

private fun Map<String, String>.toPairs(): Array<Pair<String, Any>> = entries.map { it.key to (it.value as Any) }.toTypedArray()
