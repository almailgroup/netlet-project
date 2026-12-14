package com.netlet.marketplace.ui.portal

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.AccountTyped
import com.netlet.marketplace.model.PeoplePage
import com.netlet.marketplace.model.PortalPage
import com.netlet.marketplace.model.PortalPerson
import com.netlet.marketplace.model.StoreListRow
import com.netlet.marketplace.model.TeamWords
import com.netlet.marketplace.net.PeopleApi
import com.netlet.marketplace.net.PortalApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.shopDate
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What a press on the People desk asks before it is done. */
private sealed interface Asking {
    data class Grant(val person: PortalPerson) : Asking
    data class Revoke(val person: PortalPerson) : Asking
    data class Remove(val person: PortalPerson, val membership: PortalPerson.Membership) : Asking
    data class TakeGrant(val person: PortalPerson) : Asking
}

/**
 * Everybody with an account — the web's `/admin/people` and the iPhone's
 * `PortalPeopleView`: searched on the server after a pause by email, name or
 * number, each with when they joined and last signed in, whether they
 * administer NetLet, the stores they belong to (each removable after a
 * question), and for a full administrator Make or Revoke administrator and
 * the one permission granted on its own, setting commission. Somebody with
 * an account is added to a store at a rank by their email or number.
 */
@Composable
fun PortalPeople(go: Go, initialQuery: String?) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var search by remember { mutableStateOf(initialQuery.orEmpty()) }
    var page by remember { mutableStateOf(1) }
    var state by remember { mutableStateOf<LoadState<PeoplePage>>(LoadState.Loading) }
    var stores by remember { mutableStateOf<List<StoreListRow>>(emptyList()) }
    var asking by remember { mutableStateOf<Asking?>(null) }
    var busy by remember { mutableStateOf(false) }
    // A full administrator alone makes or revokes one, and grants (`platform.manageUsers`).
    val full = app.sellerCan("platform.manageUsers", null)

    suspend fun load() {
        state = try {
            LoadState.Loaded(app.client.call(PeopleApi.list, PeopleApi.Query(search.trim().ifEmpty { null }, page)))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (state is LoadState.Loaded) state else LoadState.Failed(failure.asApiError())
        }
        if (stores.isEmpty()) stores = try {
            app.client.call(PortalApi.storeList, PortalApi.StoreQuery(pageSize = 200)).rows
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            emptyList()
        }
    }
    LaunchedEffect(page, app.language) { load() }
    LaunchedEffect(search) {
        // A search waits for typing to pause, and starts again at the first page.
        if (state !is LoadState.Loaded) return@LaunchedEffect
        delay(300)
        if (page != 1) page = 1 else load()
    }

    fun act(done: String = "admin.saved", work: suspend () -> Unit) {
        busy = true
        asking = null
        scope.launch {
            try {
                work()
                app.toast(app.t(done))
                load()
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                app.toast(app.t(failure.asApiError().sayKey))
            } finally {
                busy = false
            }
        }
    }

    PortalFrame(go, app.t("admin.people"), app.t("admin.adminNote")) {
        (state as? LoadState.Loaded)?.let { loaded ->
            item(key = "count") { Text(app.t("admin.peopleCount", "count" to loaded.data.total), style = inter(13.sp, 600, Brand.muted)) }
        }
        if (stores.isNotEmpty()) item(key = "add") { AddToStoreForm(stores) { scope.launch { load() } } }
        item(key = "search") {
            LabeledField(label = app.t("admin.searchPeopleNumber"), value = search, onChange = { search = it.take(160) }, keyboard = KeyboardType.Email)
        }
        when (val current = state) {
            is LoadState.Loaded -> {
                if (current.data.rows.isEmpty()) item(key = "none") {
                    Column(PortalCard.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(app.t("admin.noPeople"), style = inter(15.sp, 500, Brand.body))
                    }
                } else {
                    items(current.data.rows, key = { it.id }) { person ->
                        PersonCard(app, person, full, busy, go) { asking = it }
                    }
                    item(key = "pager") { Pager(current.data.page, current.data.pageSize, current.data.total) { page = it } }
                }
            }
            is LoadState.Failed -> item { LoadFailed(current.error) { scope.launch { load() } } }
            else -> items(3) { Skeleton(Modifier.fillMaxWidth().height(150.dp)) }
        }
    }

    asking?.let { question ->
        val (title, body, confirm, danger) = when (question) {
            is Asking.Grant -> Quad(app.t("admin.makeAdminTitle", "name" to shownName(question.person)), app.t("admin.makeAdminBody"), app.t("admin.makeAdmin"), false)
            is Asking.Revoke -> Quad(app.t("admin.revokeAdminTitle", "name" to shownName(question.person)), app.t("admin.revokeAdminBody"), app.t("admin.revokeAdmin"), true)
            is Asking.Remove -> Quad(
                app.t("admin.removeFromTitle", "name" to shownName(question.person), "vendor" to "\u2068${question.membership.vendorName}\u2069"),
                app.t("admin.removeMemberBody"), app.t("admin.removeMember"), true,
            )
            is Asking.TakeGrant -> Quad(app.t("remove.grantTitle", "name" to shownName(question.person)), app.t("remove.grantBody"), app.t("remove.grantConfirm"), true)
        }
        AlertDialog(
            onDismissRequest = { asking = null },
            title = { Text(title, style = inter(18.sp, 700, Brand.ink)) },
            text = { Text(body, style = inter(15.sp, 400, Brand.body)) },
            confirmButton = {
                TextButton(onClick = {
                    when (question) {
                        is Asking.Grant -> act { app.client.call(PeopleApi.setAdmin, PeopleApi.SetAdmin(question.person.id, true)) }
                        is Asking.Revoke -> act { app.client.call(PeopleApi.setAdmin, PeopleApi.SetAdmin(question.person.id, false)) }
                        is Asking.Remove -> act { app.client.call(PeopleApi.removeFromStore, PeopleApi.Membership(question.membership.vendorId, question.person.id)) }
                        is Asking.TakeGrant -> act("grants.revoked") {
                            app.client.call(PeopleApi.setGrant, PeopleApi.SetGrant(question.person.id, "vendor.setCommission", false))
                        }
                    }
                }) { Text(confirm, style = inter(15.sp, 700, if (danger) Brand.danger else Brand.navy)) }
            },
            dismissButton = { TextButton(onClick = { asking = null }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
            containerColor = Brand.surface,
        )
    }
}

/** A typed name isolated for the page's direction; a number or an email arrives ready (`displayNumber`, `latin`). */
private fun shownName(person: PortalPerson) =
    if (person.name?.isNotBlank() == true) "\u2068${person.name.trim()}\u2069" else if (person.email.isNullOrEmpty()) person.shownName else latin(person.shownName)

private data class Quad(val title: String, val body: String, val confirm: String, val danger: Boolean)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PersonCard(app: AppModel, person: PortalPerson, full: Boolean, busy: Boolean, go: Go, ask: (Asking) -> Unit) {
    val scope = rememberCoroutineScope()
    val isSelf = person.id == app.session.user?.id
    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(shownName(person), style = inter(16.sp, 700, Brand.navy))
            if (person.role == "admin") StatusPill(app.t("admin.isAdmin"), "navy")
            if (person.owner == true) StatusPill(app.t("admin.ownerBadge"), "navy")
            if (isSelf) Text(app.t("admin.you"), style = inter(13.sp, 600, Brand.muted))
        }
        // An email is isolated here; a number arrives isolated already (`displayNumber`), and isolating it twice breaks its run.
        person.contact?.let { Text(if (person.email.isNullOrEmpty()) it else latin(it), style = inter(14.sp, 400, Brand.body), maxLines = 1) }
        Text(
            listOfNotNull(
                "${app.t("admin.joined")} ${shopDate(person.createdAt, app.language)}",
                person.lastSignedIn?.let { "${app.t("admin.lastSeen")} ${shopDate(it, app.language)}" },
            ).joinToString(" · "),
            style = inter(12.sp, 400, Brand.muted),
        )
        when {
            // The shop's owner stays an administrator: a line saying so, never a button the server would refuse.
            person.owner == true -> Text(app.t("admin.ownerStays"), style = inter(13.sp, 400, Brand.muted))
            !full -> if (person.role == "admin" && app.sellerCan("team.manage", null) && PortalPage.parse("/admin/staff") != null) {
                OutlineButton(app.t("team.manageLink")) { go.portal("/admin/staff") }
            }
            person.role == "admin" -> OutlineButton(app.t("admin.revokeAdmin"), enabled = !busy) { ask(Asking.Revoke(person)) }
            else -> {
                OutlineButton(app.t("admin.makeAdmin"), enabled = !busy) { ask(Asking.Grant(person)) }
                // One permission on its own (3.3.9): giving it is one press, taking it back asks first.
                val granted = person.hasGrant("vendor.setCommission")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(app.t("grants.setCommission"), style = inter(14.sp, 600, Brand.navy))
                        Text(app.t("grants.setCommissionNote"), style = inter(12.sp, 400, Brand.muted))
                    }
                    Spacer(Modifier.width(10.dp))
                    Switch(
                        checked = granted,
                        enabled = !busy,
                        onCheckedChange = { on ->
                            if (!on) ask(Asking.TakeGrant(person))
                            else scope.launch {
                                try {
                                    app.client.call(PeopleApi.setGrant, PeopleApi.SetGrant(person.id, "vendor.setCommission", true))
                                    app.toast(app.t("grants.granted"))
                                } catch (failure: Throwable) {
                                    if (failure is kotlinx.coroutines.CancellationException) throw failure
                                    app.toast(app.t(failure.asApiError().sayKey))
                                }
                            }
                        },
                        colors = SwitchDefaults.colors(checkedTrackColor = Brand.control),
                        modifier = Modifier.semantics { contentDescription = app.t("grants.setCommission") },
                    )
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
        Text(app.t("admin.memberOf"), style = inter(12.sp, 600, Brand.muted))
        if (person.vendors.isEmpty()) Text(app.t("admin.noVendorMemberships"), style = inter(13.sp, 400, Brand.body))
        else FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            person.vendors.forEach { membership ->
                Row(
                    Modifier.clip(RoundedCornerShape(50)).background(Brand.navy.copy(alpha = 0.06f)).padding(start = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("⁨${membership.vendorName}⁩", style = inter(13.sp, 600, Brand.ink))
                    Text(" · ${app.t(TeamWords.role(membership.role))}", style = inter(12.sp, 400, Brand.muted))
                    Box(
                        Modifier.size(40.dp).clip(RoundedCornerShape(50)).clickable(enabled = !busy) { ask(Asking.Remove(person, membership)) }
                            .semantics { role = Role.Button; contentDescription = app.t("admin.removeFrom", "vendor" to membership.vendorName) },
                        contentAlignment = Alignment.Center,
                    ) { Text("✕", style = inter(13.sp, 700, Brand.danger)) }
                }
            }
        }
    }
}

/** Adding somebody who already has an account to a store, at a rank — the problems said under their boxes with Add. */
@Composable
private fun AddToStoreForm(stores: List<StoreListRow>, added: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var account by remember { mutableStateOf("") }
    var vendorId by remember { mutableStateOf<Int?>(null) }
    var role by remember { mutableStateOf("staff") }
    var tried by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    fun storeName(row: StoreListRow) = if (app.language.isRightToLeft) row.nameAr?.takeIf { it.isNotBlank() } ?: row.name else row.name
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(app.t("admin.addToVendor"), style = inter(17.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        LabeledField(
            label = app.t("admin.accountField"),
            value = account,
            onChange = { account = it.take(254) },
            keyboard = KeyboardType.Email,
            ltr = true,
            problem = if (tried) AccountTyped.problem(account)?.let { app.t(it) } else null,
        )
        Text(app.t("admin.newStore"), style = inter(14.sp, 600, Brand.ink))
        MenuChoice(
            shown = stores.firstOrNull { it.id == vendorId }?.let(::storeName) ?: app.t("admin.chooseStore"),
            label = app.t("admin.newStore"),
            options = stores.map { it.id to storeName(it) },
        ) { vendorId = it }
        if (tried && vendorId == null) Text(app.t("admin.formNeedStore"), style = inter(13.sp, 600, Brand.danger))
        Text(app.t("admin.memberRole"), style = inter(14.sp, 600, Brand.ink))
        MenuChoice(
            shown = app.t(TeamWords.role(role)),
            label = app.t("admin.memberRole"),
            options = TeamWords.RANKS.map { it to app.t(TeamWords.role(it)) },
        ) { role = it }
        NavyButton(app.t("admin.addMember"), Modifier.fillMaxWidth(), enabled = !busy) {
            tried = true
            val store = vendorId
            if (AccountTyped.problem(account) != null || store == null) return@NavyButton
            busy = true
            scope.launch {
                try {
                    app.client.call(PeopleApi.addToStore, PeopleApi.AddToStore(store, account.trim(), role))
                    app.toast(app.t("admin.saved"))
                    account = ""
                    tried = false
                    added()
                } catch (failure: Throwable) {
                    if (failure is kotlinx.coroutines.CancellationException) throw failure
                    app.toast(app.t(failure.asApiError().sayKey))
                } finally {
                    busy = false
                }
            }
        }
    }
}
