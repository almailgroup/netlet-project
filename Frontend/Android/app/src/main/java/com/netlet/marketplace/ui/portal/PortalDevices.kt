package com.netlet.marketplace.ui.portal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.AdminDevice
import com.netlet.marketplace.model.DeviceDesk
import com.netlet.marketplace.model.DeviceWords
import com.netlet.marketplace.net.DeviceApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.shopDateTime
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * The owner's Devices page — the iPhone's `PortalDevicesView` and the web's
 * `/admin/devices`: under their counts, every device waiting (Approve, or
 * Decline), every one authorised (Rename, or Remove) and every one blocked
 * (Unblock, or Authorise), then the recent sign-ins to the admin side.
 *
 * Taking a device off asks what happens afterwards, on the owner's word: it
 * may ask again, or it is blocked for good. The device this page is read on
 * can be removed and never blocked, a block there being something only
 * another device could undo.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PortalDevices(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var desk by remember { mutableStateOf<DeviceDesk?>(null) }
    var failure by remember { mutableStateOf<Throwable?>(null) }
    var busy by remember { mutableStateOf(false) }
    var declining by remember { mutableStateOf<AdminDevice?>(null) }
    var removing by remember { mutableStateOf<AdminDevice?>(null) }
    var authorising by remember { mutableStateOf<AdminDevice?>(null) }
    var clearing by remember { mutableStateOf(false) }
    var clearingSignIns by remember { mutableStateOf(false) }

    suspend fun load() {
        try {
            desk = app.client.call(DeviceApi.desk)
            failure = null
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            if (desk == null) failure = error
        }
    }

    /** One decision about one device, said when it lands; the list is read again either way. */
    fun decide(row: AdminDevice, decision: String, done: String) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                app.client.call(DeviceApi.decide, DeviceApi.Decision(row.id, decision))
                app.toast(app.t(done))
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                app.toast(saveRefusal(app, error))
            } finally {
                busy = false
                declining = null
                removing = null
                authorising = null
            }
            load()
        }
    }

    fun removeOthers() {
        if (busy) return
        busy = true
        clearing = false
        scope.launch {
            try {
                val answer = app.client.call(DeviceApi.removeOthers)
                app.toast(app.t(if (answer.removed > 0) "devices.removedOthersToast" else "devices.noOthersToast"))
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                app.toast(saveRefusal(app, error))
            } finally { busy = false }
            load()
        }
    }

    /** Hides the sign-ins shown so far from this list; the audit trail keeps every one. */
    fun clearSignIns() {
        if (busy) return
        busy = true
        clearingSignIns = false
        scope.launch {
            try {
                val answer = app.client.call(DeviceApi.clearSignIns)
                app.toast(app.t(if (answer.hidden > 0) "devices.signInsClearedToast" else "devices.signInsNothingToClear"))
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                app.toast(saveRefusal(app, error))
            } finally { busy = false }
            load()
        }
    }

    LaunchedEffect(Unit) { load() }

    PortalFrame(go, app.t("devices.title"), app.t("devices.intro")) {
        val shown = desk
        when {
            shown == null && failure != null -> item(key = "failed") { LoadFailed(failure!!.asApiError()) { scope.launch { load() } } }
            shown == null -> items(3) { Skeleton(Modifier.fillMaxWidth().height(120.dp)) }
            !shown.ready -> item(key = "closed") { Plain(app.t("devices.closedDesk")) }
            else -> {
                val waiting = shown.waiting
                val authorised = shown.authorised
                val blocked = shown.blocked
                val blockedTotal = shown.blockedTotal ?: blocked.size
                item(key = "counts") {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Count(app.t("devices.waitingHeading"), waiting.size, Modifier.weight(1f))
                        Count(app.t("devices.authorisedHeading"), authorised.size, Modifier.weight(1f))
                        Count(app.t("devices.endedHeading"), blockedTotal, Modifier.weight(1f))
                    }
                }
                if (shown.othersToRemove) item(key = "remove-others") {
                    DangerButton(app.t("devices.removeOthers"), enabled = !busy) { clearing = true }
                }

                item(key = "waiting-heading") { Heading(app.t("devices.waitingHeading")) }
                if (waiting.isEmpty()) item(key = "waiting-none") { Plain(app.t("devices.noneWaiting")) }
                else items(waiting, key = { "w${it.id}" }) { row ->
                    DeviceCard(row) {
                        row.warnings.mapNotNull(DeviceWords::warningKey).forEach { StoreNotice(app.t(it), warning = true) }
                        Facts(app, listOf("devices.askedAt" to shopDateTime(row.createdAt, app.language), "devices.address" to row.requestedIp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            NavyButton(app.t("devices.approve"), enabled = !busy) { decide(row, "approve", "devices.approvedToast") }
                            DangerButton(app.t("devices.deny"), enabled = !busy) { declining = row }
                        }
                    }
                }

                item(key = "authorised-heading") { Heading(app.t("devices.authorisedHeading"), app.t("devices.authorisedNote")) }
                if (authorised.isEmpty()) item(key = "authorised-none") { Plain(app.t("devices.noneAuthorised")) }
                else items(authorised, key = { "a${it.id}" }) { row ->
                    AuthorisedCard(row, busy, remove = { removing = row }) { scope.launch { load() } }
                }

                item(key = "blocked-heading") { Heading(app.t("devices.endedHeading"), app.t("devices.blockedNote")) }
                if (blocked.isEmpty()) item(key = "blocked-none") { Plain(app.t("devices.noneBlocked")) }
                else {
                    items(blocked, key = { "b${it.id}" }) { row ->
                        DeviceCard(row) {
                            Text(app.t(if (row.status == "revoked") "devices.hadAccess" else "devices.neverHadAccess"), style = inter(13.sp, 400, Brand.body))
                            Facts(app, listOf(
                                "devices.deniedAt" to row.decidedAt?.let { shopDateTime(it, app.language) },
                                "devices.triedAt" to row.triedAt?.let { shopDateTime(it, app.language) },
                                "devices.address" to (row.lastIp ?: row.requestedIp),
                            ))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlineButton(app.t("devices.unblock"), enabled = !busy) { decide(row, "remove", "devices.unblockedToast") }
                                OutlineButton(app.t("devices.allowAgain"), enabled = !busy) { authorising = row }
                            }
                        }
                    }
                    if (blockedTotal > blocked.size) item(key = "blocked-more") {
                        Text(app.t("devices.blockedMore", "shown" to blocked.size.toString(), "total" to blockedTotal.toString()), style = inter(13.sp, 400, Brand.muted))
                    }
                }

                item(key = "signins-heading") { Heading(app.t("devices.signInsHeading"), app.t("devices.signInsNote")) }
                if (shown.signIns.isNotEmpty()) item(key = "signins-clear") {
                    OutlineButton(app.t("devices.clearSignIns"), enabled = !busy) { clearingSignIns = true }
                }
                if (shown.signIns.isEmpty()) item(key = "signins-none") {
                    Plain(app.t(if (shown.signInsClearedAt == null) "devices.noSignIns" else "devices.noSignInsSince"))
                }
                else item(key = "signins") {
                    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        shown.signIns.forEachIndexed { index, entry ->
                            if (index > 0) HorizontalDivider(color = Brand.cardLine)
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(entry.account?.let(::latin) ?: "—", style = inter(14.sp, 600, Brand.navy), modifier = Modifier.weight(1f))
                                    StatusPill(app.t(DeviceWords.outcomeKey(entry.outcome)), DeviceWords.outcomeTone(entry.outcome))
                                }
                                Text(
                                    listOfNotNull(shopDateTime(entry.at, app.language), entry.device?.let { "⁨$it⁩" }, entry.address?.let(::latin)).joinToString(" · "),
                                    style = inter(12.sp, 400, Brand.muted),
                                )
                            }
                        }
                    }
                }
                shown.signInsClearedAt?.let { cleared ->
                    item(key = "signins-cleared") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(app.t("devices.signInsClearedOn", "date" to shopDateTime(cleared, app.language)), style = inter(13.sp, 400, Brand.muted))
                            OutlineButton(app.t("devices.signInsInTrail")) { go.portal("/admin/audit") }
                        }
                    }
                }
            }
        }
    }

    declining?.let { row ->
        Afterwards(
            title = app.t("devices.declineTitle"),
            body = app.t("devices.declineBody", "device" to "⁨${row.label(app.t("devices.unnamed"))}⁩"),
            plain = "devices.deny", block = "devices.declineAndBlock", current = false, busy = busy,
            onDismiss = { declining = null },
        ) { blockIt -> decide(row, if (blockIt) "block" else "remove", if (blockIt) "devices.blockedToast" else "devices.deniedToast") }
    }
    removing?.let { row ->
        Afterwards(
            title = app.t("devices.revokeTitle"),
            body = app.t(if (row.current) "devices.revokeBodyCurrent" else "devices.revokeBody", "device" to "⁨${row.label(app.t("devices.unnamed"))}⁩"),
            plain = "devices.revoke", block = "devices.removeAndBlock", current = row.current, busy = busy,
            onDismiss = { removing = null },
        ) { blockIt -> decide(row, if (blockIt) "block" else "remove", if (blockIt) "devices.blockedToast" else "devices.revokedToast") }
    }
    authorising?.let { row ->
        AskFirst(
            app.t("devices.authoriseTitle"),
            app.t("devices.authoriseBody", "device" to "⁨${row.label(app.t("devices.unnamed"))}⁩"),
            app.t("devices.allowAgain"), danger = false, onDismiss = { authorising = null },
        ) { decide(row, "approve", "devices.approvedToast") }
    }
    if (clearingSignIns) {
        AskFirst(app.t("devices.clearSignInsTitle"), app.t("devices.clearSignInsBody"), app.t("devices.clearSignIns"), danger = false, onDismiss = { clearingSignIns = false }) { clearSignIns() }
    }
    if (clearing) {
        AskFirst(app.t("devices.removeOthersTitle"), app.t("devices.removeOthersBody"), app.t("devices.removeOthers"), danger = true, onDismiss = { clearing = false }) { removeOthers() }
    }
}

/** An authorised device: its facts, and Rename on the card itself (a box in a dialog never lets the screen tests settle) or Remove. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AuthorisedCard(row: AdminDevice, busy: Boolean, remove: () -> Unit, renamed: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var renaming by remember { mutableStateOf(false) }
    var name by remember(row.id) { mutableStateOf(row.name.orEmpty()) }
    var problem by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    DeviceCard(row) {
        val how = DeviceWords.howKey(row.approvedHow)?.let { app.t(it) }
        Facts(app, listOf(
            "devices.authorisedAt" to row.decidedAt?.let { listOfNotNull(shopDateTime(it, app.language), how).joinToString(" · ") },
            "devices.lastSignIn" to (row.lastSignInAt?.let { shopDateTime(it, app.language) } ?: app.t("devices.never")),
            "devices.lastActive" to (row.lastSeenAt?.let { shopDateTime(it, app.language) } ?: app.t("devices.never")),
            "devices.address" to (row.lastIp ?: row.requestedIp),
        ))
        if (renaming) {
            Text(app.t("devices.renameBody"), style = inter(13.sp, 400, Brand.muted))
            LabeledField(app.t("devices.nameLabel"), name, { name = it.take(DeviceWords.NAME_MAX); problem = null }, problem = problem)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NavyButton(app.t("devices.save"), enabled = !saving) {
                    val clean = DeviceWords.name(name)
                    if (clean == null) { problem = app.t("devices.nameEmpty"); return@NavyButton }
                    saving = true
                    scope.launch {
                        try {
                            app.client.call(DeviceApi.rename, DeviceApi.Rename(row.id, clean))
                            app.toast(app.t("devices.renamedToast"))
                            renaming = false
                            renamed()
                        } catch (error: Throwable) {
                            if (error is CancellationException) throw error
                            app.toast(saveRefusal(app, error))
                        } finally { saving = false }
                    }
                }
                OutlineButton(app.t("common.cancel")) { renaming = false; name = row.name.orEmpty(); problem = null }
            }
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlineButton(app.t("devices.rename"), enabled = !busy) { renaming = true }
                DangerButton(app.t("devices.revoke"), enabled = !busy, onClick = remove)
            }
        }
    }
}

/** A device's head: its name, this one or active now, and whose it is. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeviceCard(row: AdminDevice, content: @Composable () -> Unit) {
    val app = LocalApp.current
    val ring = if (row.current) Modifier.border(2.dp, Brand.navy, RoundedCornerShape(16.dp)) else Modifier
    Column(PortalCard.then(ring).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            // A phone or a computer, by the name it gave; a blocked one in red.
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(if (row.blocked) Brand.danger.copy(alpha = 0.1f) else Brand.tint),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(if (DeviceWords.isPhone(row.name)) 12.dp else 18.dp, if (DeviceWords.isPhone(row.name)) 20.dp else 13.dp)
                        .border(2.dp, if (row.blocked) Brand.danger else Brand.navy, RoundedCornerShape(3.dp)),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(row.name?.let { "⁨$it⁩" } ?: app.t("devices.unnamed"), style = inter(15.sp, 700, Brand.navy))
                if (row.current || row.active()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (row.current) StatusPill(app.t("devices.thisOne"), "navy")
                        if (row.active()) StatusPill(app.t("devices.activeNow"), "good")
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    Text(row.account?.let(::latin) ?: "#${row.userId}", style = inter(13.sp, 400, Brand.body))
                    if (row.owner) StatusPill(app.t("devices.yourAccount"), "neutral")
                }
            }
        }
        content()
    }
}

/** What a device's facts say, a line each, the ones it has. */
@Composable
private fun Facts(app: AppModel, rows: List<Pair<String, String?>>) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        rows.forEach { (key, value) ->
            if (value != null) Text("${app.t(key)}: ${if (key == "devices.address") latin(value) else value}", style = inter(13.sp, 400, Brand.body))
        }
    }
}

/**
 * Declining or removing a device asks what happens afterwards — the web's
 * `AfterwardsChoice`: it may ask again (chosen to start), or it is blocked for
 * good. The device being used offers the block drawn off, with the reason.
 */
@Composable
private fun Afterwards(title: String, body: String, plain: String, block: String, current: Boolean, busy: Boolean, onDismiss: () -> Unit, confirm: (Boolean) -> Unit) {
    val app = LocalApp.current
    var blockIt by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = inter(18.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() }) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(body, style = inter(15.sp, 400, Brand.body))
                Text(app.t("devices.afterwards"), style = inter(13.sp, 600, Brand.navy))
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(false to ("devices.choiceAskAgain" to "devices.choiceAskAgainNote"), true to ("devices.choiceBlock" to "devices.choiceBlockNote")).forEach { (blocks, words) ->
                        val off = blocks && current
                        val chosen = blockIt == blocks
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .border(1.dp, if (chosen) Brand.navy else Brand.cardLine, RoundedCornerShape(12.dp))
                                .selectable(chosen, enabled = !off, role = Role.RadioButton) { blockIt = blocks }
                                .alpha(if (off) 0.6f else 1f)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                Modifier.padding(top = 2.dp).size(20.dp).clip(CircleShape).border(2.dp, Brand.navy, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) { if (chosen) Box(Modifier.size(10.dp).clip(CircleShape).background(Brand.navy)) }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(app.t(words.first), style = inter(14.sp, 700, Brand.navy))
                                Text(app.t(words.second), style = inter(13.sp, 400, Brand.muted))
                            }
                        }
                    }
                }
                if (current) Text(app.t("devices.blockCurrentNote"), style = inter(13.sp, 400, Brand.body))
            }
        },
        confirmButton = {
            TextButton({ if (!busy) confirm(blockIt) }) {
                Text(app.t(if (blockIt) block else plain), style = inter(15.sp, 600, Brand.danger))
            }
        },
        dismissButton = { TextButton(onDismiss) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
        containerColor = Brand.surface,
    )
}

@Composable
private fun Count(label: String, value: Int, modifier: Modifier) {
    Column(PortalCard.then(modifier).fillMaxHeight().padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(value.toString(), style = inter(20.sp, 700, Brand.navy))
        Text(label, style = inter(13.sp, 500, Brand.body))
    }
}

@Composable
private fun Heading(title: String, note: String? = null) {
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = inter(17.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        note?.let { Text(it, style = inter(13.sp, 400, Brand.muted)) }
    }
}

@Composable
private fun Plain(text: String) {
    Column(PortalCard.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, style = inter(15.sp, 500, Brand.body))
    }
}
