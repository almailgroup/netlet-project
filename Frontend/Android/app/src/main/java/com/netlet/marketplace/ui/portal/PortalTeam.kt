package com.netlet.marketplace.ui.portal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.StoreMember
import com.netlet.marketplace.model.TeamWords
import com.netlet.marketplace.net.DeskApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/**
 * Who can sign in to the store, at which rank — the web's `/admin/team` and
 * the iPhone's `PortalTeamView`. An owner ranks and removes their own people,
 * removing after a question; a store always keeps an owner, which the server
 * holds under a lock and says when refused. An administrator belongs to no
 * store, so the page says where each store's people are instead.
 */
@Composable
fun PortalTeam(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val actor = app.seller
    val vendorId = actor?.ownVendor
    var state by remember { mutableStateOf<LoadState<List<StoreMember>>>(LoadState.Loading) }
    var removing by remember { mutableStateOf<StoreMember?>(null) }
    suspend fun load() {
        val store = vendorId ?: return
        state = try {
            LoadState.Loaded(app.client.call(DeskApi.storeMembers, DeskApi.StoreId(store)))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (state is LoadState.Loaded) state else LoadState.Failed(failure.asApiError())
        }
    }
    // Who is asking can arrive after the page opens: the team is read once the store is known.
    LaunchedEffect(vendorId, app.language) { load() }
    fun act(run: suspend () -> Unit) {
        scope.launch {
            try {
                run()
                app.toast(app.t("admin.saved"))
                load()
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                app.toast(saveRefusal(app, failure))
            }
        }
    }
    PortalFrame(go, app.t(if (actor != null && vendorId == null) "admin.team" else "admin.teamTitle"), if (vendorId == null) null else app.t("admin.teamIntro")) {
        if (actor != null && vendorId == null) {
            item(key = "admin-note") {
                Text(app.t("admin.teamAdminNote"), style = inter(14.sp, 400, Brand.body), modifier = PortalCard.padding(14.dp))
            }
            return@PortalFrame
        }
        when (val current = state) {
            is LoadState.Loaded -> {
                val store = vendorId ?: 0
                val manages = app.sellerCan("vendor.manageMembers", store)
                if (current.data.isEmpty()) {
                    item(key = "empty") { Text(app.t("admin.noMembers"), style = inter(15.sp, 500, Brand.body), modifier = PortalCard.padding(18.dp)) }
                }
                current.data.forEach { member ->
                    item(key = "member-${member.userId}") {
                        MemberRow(member, isYou = member.userId == actor?.userId, manages = manages, rank = { role ->
                            if (role != member.role) act { app.client.call(DeskApi.setMemberRole, DeskApi.MemberRole(store, member.userId, role)) }
                        }) { removing = member }
                    }
                }
                item(key = "ranks") { RanksCard() }
            }
            is LoadState.Failed -> item { LoadFailed(current.error) { scope.launch { load() } } }
            else -> items(3) { Skeleton(Modifier.fillMaxWidth().height(72.dp)) }
        }
    }
    removing?.let { member ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(app.t("admin.removeMemberTitle", "name" to "⁨${member.shownName}⁩"), style = inter(18.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() }) },
            text = { Text(app.t("admin.removeMemberBody"), style = inter(15.sp, 400, Brand.body)) },
            confirmButton = {
                TextButton({
                    removing = null
                    val store = vendorId ?: return@TextButton
                    act { app.client.call(DeskApi.removeMember, DeskApi.MemberRef(store, member.userId)) }
                }) { Text(app.t("admin.removeMember"), style = inter(15.sp, 600, Brand.danger)) }
            },
            dismissButton = { TextButton({ removing = null }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
            containerColor = Brand.surface,
        )
    }
}

/** One person: their name and how to reach them, and — for an owner — their rank to change and a way to remove them. */
@Composable
private fun MemberRow(member: StoreMember, isYou: Boolean, manages: Boolean, rank: (String) -> Unit, remove: () -> Unit) {
    val app = LocalApp.current
    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("⁨${member.shownName}⁩", style = inter(15.sp, 600, Brand.navy))
                    if (isYou) Text(app.t("admin.you"), style = inter(12.sp, 400, Brand.muted))
                }
                // A number is already isolated as a run that reads left to right; an email is isolated here.
                member.contact?.takeIf { it != member.shownName }?.let { Text(if (it.startsWith("\u2066")) it else latin(it), style = inter(13.sp, 400, Brand.muted)) }
            }
            if (!manages) {
                Spacer(Modifier.width(6.dp))
                StatusPill(app.t(TeamWords.role(member.role)), "navy")
            }
        }
        if (manages) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                MenuChoice(app.t(TeamWords.role(member.role)), app.t("admin.memberRole"), TeamWords.RANKS.map { it to app.t(TeamWords.role(it)) }, Modifier.weight(1f)) { rank(it) }
                TextButton(
                    onClick = remove,
                    modifier = Modifier.size(48.dp).semantics { contentDescription = "${app.t("admin.remove")}: ${member.shownName}" },
                ) { Text("✕", style = inter(16.sp, 700, Brand.danger)) }
            }
        }
    }
}

/** What each rank lets somebody do, so an owner choosing one knows what it gives. */
@Composable
private fun RanksCard() {
    val app = LocalApp.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(app.t("admin.rolesTitle"), style = inter(17.sp, 700, Brand.ink), modifier = Modifier.padding(top = 8.dp).semantics { heading() })
        Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TeamWords.RANKS.forEach { role ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(app.t(TeamWords.role(role)), style = inter(14.sp, 700, Brand.navy))
                    Text(app.t(TeamWords.note(role)), style = inter(13.sp, 400, Brand.body))
                }
            }
        }
    }
}
