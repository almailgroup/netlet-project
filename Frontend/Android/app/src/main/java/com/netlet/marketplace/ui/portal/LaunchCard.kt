package com.netlet.marketplace.ui.portal

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.model.LaunchList
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.listText
import com.netlet.marketplace.ui.components.ChevronGlyph
import com.netlet.marketplace.ui.components.ListGlyph
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.TickGlyph
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter

/** Where the phone keeps that the list was put away, the iPhone's key. */
private const val LAUNCH_HIDDEN = "netlet.portalLaunchHidden"

/**
 * What to do first, at the top of the portal's front page until it is done —
 * the web's `LaunchList` and the iPhone's `LaunchCard`. The step to do next is
 * open, with its words and its button; the rest are a line each, still
 * pressable, so nothing has to be done in this order. A step waiting on
 * NetLet says so rather than asking twice. It can be put away on this phone,
 * and the line it leaves brings it back.
 */
@Composable
internal fun LaunchCard(list: LaunchList, go: Go) {
    val app = LocalApp.current
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("netlet", Context.MODE_PRIVATE) }
    var hidden by remember { mutableStateOf(prefs.getBoolean(LAUNCH_HIDDEN, false)) }
    fun put(away: Boolean) {
        hidden = away
        prefs.edit().putBoolean(LAUNCH_HIDDEN, away).apply()
    }
    val progress = app.t("launch.progress", "done" to list.doneCount, "total" to list.steps.size)
    if (hidden) {
        Row(
            Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { put(false) }.heightIn(min = 48.dp).padding(horizontal = 4.dp).testTag("launch-show"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ListGlyph(18.dp, Brand.navy)
            Text(app.t("launch.show"), style = inter(14.sp, 600, Brand.navy))
            Text(progress, style = inter(14.sp, 400, Brand.muted))
        }
        return
    }
    Column(PortalCard) {
        Column(Modifier.fillMaxWidth().background(Brand.navyFill).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                app.t(if (list.audience == "store") "launch.titleStore" else "launch.titleNetlet"),
                style = inter(18.sp, 700, Color.White), modifier = Modifier.semantics { heading() }.testTag("launch-title"),
            )
            Text(progress, style = inter(14.sp, 400, Color.White.copy(alpha = 0.85f)))
            Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(8.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.2f))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(list.doneCount.toFloat() / list.steps.size.coerceAtLeast(1)).clip(CircleShape).background(Brand.orange))
            }
        }
        for (step in list.steps) {
            Step(step, next = step == list.next, go)
            HorizontalDivider(color = Brand.cardLine)
        }
        Text(
            app.t("launch.hide"), style = inter(13.sp, 600, Brand.muted),
            modifier = Modifier.clickable(role = Role.Button) { put(true) }.testTag("launch-hide").padding(horizontal = 16.dp, vertical = 15.dp),
        )
    }
}

@Composable
private fun Step(step: LaunchList.Step, next: Boolean, go: Go) {
    val app = LocalApp.current
    val name = app.t("launch.step.${step.key}")
    val open = { step.href?.let(go::portal) ?: Unit }
    when {
        step.done -> Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
                .clearAndSetSemantics { contentDescription = listText(app, listOf(name, app.t("launch.doneMark"))) },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StepMark(step, next = false)
            Text(name, style = inter(14.sp, 400, Brand.muted))
        }
        step.waiting -> Words(step, next = false, name, app.t("launch.waiting.goLive"), app.t("launch.waitingMark"))
        // The next one is open. So is one with no page of its own: its words are all there is of it.
        next || !step.opens -> Column(Modifier.fillMaxWidth().background(if (next) Brand.accentWash else Color.Transparent)) {
            Words(step, next, name, app.t("launch.note.${step.key}"), if (next) app.t("launch.next") else null)
            if (step.opens) NavyButton(
                app.t("launch.act.${step.key}"),
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp).testTag("launch-act-${step.key}"),
            ) { open() }
        }
        else -> Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { open() }.heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 12.dp).testTag("launch-step-${step.key}"),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StepMark(step, next = false)
            Text(name, style = inter(15.sp, 600, Brand.navy), modifier = Modifier.weight(1f))
            ChevronGlyph(12.dp, Brand.chevron)
        }
    }
}

/** A step's name over what it needs, read as one. */
@Composable
private fun Words(step: LaunchList.Step, next: Boolean, name: String, note: String, said: String?) {
    val app = LocalApp.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
            .clearAndSetSemantics { contentDescription = listText(app, listOfNotNull(name, said)) + ". " + note },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StepMark(step, next)
        Column(Modifier.weight(1f).padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(name, style = inter(15.sp, 600, Brand.navy))
            Text(note, style = inter(14.sp, 400, Brand.body))
        }
    }
}

@Composable
private fun StepMark(step: LaunchList.Step, next: Boolean) {
    val plate = Modifier.size(26.dp).clip(CircleShape)
    when {
        step.done -> Box(plate.background(Brand.successFill), contentAlignment = Alignment.Center) { TickGlyph(14.dp, Brand.success) }
        // Three dots, as a message on its way is drawn: somebody else's turn.
        step.waiting -> Row(plate.background(Brand.warningWash), horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            repeat(3) { Box(Modifier.size(4.dp).clip(CircleShape).background(Brand.warningInk)) }
        }
        else -> Box(plate.border(2.dp, if (next) Brand.orange else Brand.line, CircleShape))
    }
}
