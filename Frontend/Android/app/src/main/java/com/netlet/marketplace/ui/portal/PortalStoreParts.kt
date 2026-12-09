package com.netlet.marketplace.ui.portal

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.model.AccountTyped
import com.netlet.marketplace.model.SellerProduct
import com.netlet.marketplace.model.StoreMember
import com.netlet.marketplace.model.StoreRules
import com.netlet.marketplace.model.StoreWarning
import com.netlet.marketplace.model.StoreWarnings
import com.netlet.marketplace.model.TeamWords
import com.netlet.marketplace.model.WarningRules
import com.netlet.marketplace.net.DeskApi
import com.netlet.marketplace.net.PeopleApi
import com.netlet.marketplace.net.PortalApi
import com.netlet.marketplace.net.StoreApi
import com.netlet.marketplace.ui.account.shopDate
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * A store's warnings (3.3.18) — the web's `StoreWarnings` and the iPhone's
 * `StoreWarningsCard`: each one's reason, the product it names and the day it
 * stops counting, under "1 of 3 standing". NetLet's people issue one behind a
 * question that says when it would suspend the store, and withdraw a standing
 * one behind another; anybody else reads.
 */
@Composable
internal fun StoreWarningsCard(vendorId: Int?, storeName: String?, manage: Boolean, initial: StoreWarnings? = null) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var summary by remember(vendorId) { mutableStateOf(initial) }
    var products by remember(vendorId) { mutableStateOf<List<SellerProduct>>(emptyList()) }
    var reason by remember(vendorId) { mutableStateOf("") }
    var productId by remember(vendorId) { mutableStateOf<Int?>(null) }
    var tried by remember(vendorId) { mutableStateOf(false) }
    var confirming by remember(vendorId) { mutableStateOf(false) }
    var withdrawing by remember(vendorId) { mutableStateOf<StoreWarning?>(null) }
    var busy by remember(vendorId) { mutableStateOf(false) }

    suspend fun load() {
        try {
            summary = app.client.call(StoreApi.warnings, StoreApi.WarningScope(vendorId))
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
        }
        if (manage && vendorId != null && products.isEmpty()) {
            try {
                products = app.client.call(PortalApi.products, PortalApi.ProductList(vendorId = vendorId, page = 1)).rows
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
            }
        }
    }
    LaunchedEffect(vendorId, manage) { load() }

    fun act(done: (Boolean) -> String, work: suspend () -> Boolean) {
        busy = true
        scope.launch {
            try {
                val suspended = work()
                app.toast(done(suspended))
                load()
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
                app.toast(saveRefusal(app, failure))
            } finally { busy = false }
        }
    }

    val problem = WarningRules.reasonProblem(reason)
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(app.t("warnings.title"), style = inter(16.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        Text(
            app.t(if (manage) "warnings.noteAdmin" else "warnings.noteStore", "suspendAt" to WarningRules.SUSPEND_AT.toString(), "days" to WarningRules.DAYS.toString()),
            style = inter(13.sp, 400, Brand.muted),
        )
        val known = summary
        if (known == null) {
            Skeleton(Modifier.fillMaxWidth().height(40.dp))
        } else {
            val ink = if (known.standing > 0) Brand.danger else Brand.navy
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("⚠", style = inter(14.sp, 600, ink), modifier = Modifier.clearAndSetSemantics { })
                Text(app.t("warnings.standing", "count" to known.standing.toString(), "suspendAt" to known.suspendAt.toString()), style = inter(14.sp, 600, ink))
            }
            if (known.rows.isEmpty()) Text(app.t("warnings.none"), style = inter(13.sp, 400, Brand.muted))
            known.rows.forEach { row ->
                Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(row.reason, style = inter(14.sp, 400, Brand.ink))
                        Text(details(app, row), style = inter(12.sp, 400, Brand.muted))
                    }
                    Spacer(Modifier.width(8.dp))
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatusPill(app.t(WarningRules.stateKey(row.state)), if (row.state == "standing") "danger" else if (row.state == "cleared") "navy" else "warning")
                        if (manage && row.state == "standing") OutlineButton(app.t("warnings.withdraw"), enabled = !busy) { withdrawing = row }
                    }
                }
            }
        }
        if (manage) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
            Text(app.t("warnings.issue"), style = inter(14.sp, 700, Brand.navy))
            LabeledField(
                label = app.t("warnings.reason"), value = reason, onChange = { reason = it.take(WarningRules.MAX_REASON) },
                problem = if (tried) problem?.let(app::t) else null,
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(app.t("warnings.product"), style = inter(14.sp, 600, Brand.ink))
                val options = listOf<Pair<Int?, String>>(null to app.t("warnings.noProduct")) +
                    products.map { it.id to (if (app.language.isRightToLeft) it.titleAr?.takeIf(String::isNotBlank) ?: it.title else it.title) }
                MenuChoice(options.firstOrNull { it.first == productId }?.second ?: app.t("warnings.noProduct"), app.t("warnings.product"), options) { productId = it }
            }
            DangerButton(app.t("warnings.issue"), enabled = !busy) {
                tried = true
                if (problem == null) confirming = true
            }
        }
    }
    if (confirming) {
        val next = (summary?.standing ?: 0) + 1
        AskFirst(
            title = app.t("warnings.issueTitle", "store" to "⁨${storeName.orEmpty()}⁩"),
            body = app.t(if (next >= WarningRules.SUSPEND_AT) "warnings.issueBodySuspends" else "warnings.issueBody", "count" to next.toString(), "suspendAt" to WarningRules.SUSPEND_AT.toString()),
            confirm = app.t("warnings.issue"), danger = true, onDismiss = { confirming = false },
        ) {
            confirming = false
            val shop = vendorId ?: return@AskFirst
            val words = reason.trim()
            act({ suspended -> app.t(if (suspended) "warnings.issuedSuspended" else "warnings.issued") }) {
                val answer = app.client.call(StoreApi.issueWarning, StoreApi.Warning(shop, productId, words))
                reason = ""
                productId = null
                tried = false
                answer.suspended
            }
        }
    }
    withdrawing?.let { row ->
        AskFirst(app.t("warnings.withdrawTitle"), app.t("warnings.withdrawBody"), app.t("warnings.withdraw"), danger = false, onDismiss = { withdrawing = null }) {
            withdrawing = null
            act({ app.t("warnings.withdrawn") }) { app.client.call(StoreApi.withdrawWarning, StoreApi.WarningId(row.id)); false }
        }
    }
}

private fun details(app: com.netlet.marketplace.app.AppModel, row: StoreWarning): String {
    val parts = mutableListOf(shopDate(row.createdAt, app.language))
    row.productTitle?.let { title ->
        val shown = if (app.language.isRightToLeft) row.productTitleAr?.takeIf(String::isNotBlank) ?: title else title
        parts += app.t("warnings.aboutProduct", "product" to "⁨$shown⁩")
    }
    if (row.state == "standing") parts += app.t("warnings.until", "date" to shopDate(row.expiresAt, app.language))
    row.issuedBy?.let { parts += app.t("warnings.issuedBy", "email" to latin(it)) }
    return parts.joinToString(" · ")
}

/** A button whose act cannot be taken back, in the refusal red. */
@Composable
internal fun DangerButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    androidx.compose.material3.OutlinedButton(
        onClick = onClick, enabled = enabled,
        border = androidx.compose.foundation.BorderStroke(1.dp, Brand.danger.copy(alpha = if (enabled) 0.6f else 0.3f)),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
        modifier = Modifier.height(44.dp),
    ) { Text(label, style = inter(14.sp, 600, Brand.danger), maxLines = 1) }
}

/**
 * Who signs in for a store, on its page — the iPhone's `StoreTeamSection`:
 * each person with how to reach them, their rank to change, a password reset
 * link (only for somebody with an email to send it to) and Remove behind a
 * question; then a login made for somebody new, or an account that exists
 * added by its email or Kuwaiti mobile. What a form is missing is said under
 * its box once its button is pressed. A store always keeps an owner, which
 * the server holds and says when it refuses.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StoreTeamSection(vendorId: Int, changed: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var members by remember(vendorId) { mutableStateOf<List<StoreMember>?>(null) }
    var removing by remember(vendorId) { mutableStateOf<StoreMember?>(null) }
    var busy by remember(vendorId) { mutableStateOf(false) }
    var newName by remember(vendorId) { mutableStateOf("") }
    var newEmail by remember(vendorId) { mutableStateOf("") }
    var newPassword by remember(vendorId) { mutableStateOf("") }
    var newRole by remember(vendorId) { mutableStateOf("manager") }
    var newTried by remember(vendorId) { mutableStateOf(false) }
    var existing by remember(vendorId) { mutableStateOf("") }
    var existingRole by remember(vendorId) { mutableStateOf("manager") }
    var existingTried by remember(vendorId) { mutableStateOf(false) }

    suspend fun load() {
        try {
            members = app.client.call(DeskApi.storeMembers, DeskApi.StoreId(vendorId))
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            if (members == null) members = emptyList()
        }
    }
    LaunchedEffect(vendorId) { load() }

    fun act(done: String, after: () -> Unit = {}, work: suspend () -> Unit) {
        busy = true
        scope.launch {
            try {
                work()
                app.toast(app.t(done))
                after()
                load()
                changed()
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
                app.toast(saveRefusal(app, failure))
            } finally { busy = false }
        }
    }

    val roleOptions = TeamWords.RANKS.map { it to app.t(TeamWords.role(it)) }
    val emailProblem = StoreRules.requiredEmailProblem(newEmail)
    val passwordOk = app.passwords.check(newPassword).acceptable
    val accountProblem = AccountTyped.problem(existing)
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(app.t("admin.storeTeam"), style = inter(16.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        Text(app.t("admin.storeTeamNote"), style = inter(13.sp, 400, Brand.muted))
        val shown = members
        when {
            shown == null -> Skeleton(Modifier.fillMaxWidth().height(60.dp))
            shown.isEmpty() -> Text(app.t("admin.noStoreMembers"), style = inter(13.sp, 400, Brand.body))
            else -> shown.forEach { member ->
                Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(member.contact?.let { if (it.startsWith("⁦")) it else latin(it) } ?: "⁨${member.shownName}⁩", style = inter(14.sp, 600, Brand.ink), maxLines = 1)
                    if (member.email == null) member.name?.takeIf(String::isNotEmpty)?.let { Text("⁨$it⁩", style = inter(13.sp, 400, Brand.body)) }
                    Text(app.t(StoreRules.roleWhat(member.role)), style = inter(12.sp, 400, Brand.muted))
                    MenuChoice(app.t(TeamWords.role(member.role)), app.t("admin.memberRole"), roleOptions) { role ->
                        if (role != member.role && !busy) act("admin.saved") { app.client.call(DeskApi.setMemberRole, DeskApi.MemberRole(vendorId, member.userId, role)) }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        // An account made with a phone has no password to reset and no address to send a link to.
                        if (member.email != null) OutlineButton(app.t("admin.sendReset"), enabled = !busy) {
                            busy = true
                            scope.launch {
                                try {
                                    val answer = app.client.call(StoreApi.sendReset, StoreApi.ResetFor(member.userId, app.language.code))
                                    app.toast(if (answer.sent) app.t("admin.resetSentTo", "email" to latin(answer.email ?: member.email)) else app.t("admin.resetNotConfigured"))
                                } catch (failure: Throwable) {
                                    if (failure is CancellationException) throw failure
                                    app.toast(saveRefusal(app, failure))
                                } finally { busy = false }
                            }
                        }
                        DangerButton(app.t("admin.removeMember"), enabled = !busy) { removing = member }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
        Text(app.t("admin.createLogin"), style = inter(14.sp, 700, Brand.ink))
        LabeledField(label = app.t("admin.ownerName"), value = newName, onChange = { newName = it.take(120) })
        LabeledField(
            label = app.t("admin.emailAddress"), value = newEmail, onChange = { newEmail = it.take(320) }, keyboard = KeyboardType.Email,
            problem = if (newTried) emailProblem?.let(app::t) else null, ltr = true,
        )
        // Held to sign-up's floor, as the server holds a password an administrator sets.
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            LabeledField(
                label = app.t("admin.ownerPassword"), value = newPassword, onChange = { newPassword = it.take(200) }, secret = true,
                problem = if (newTried && !passwordOk) app.t("admin.formNeedPassword", "min" to app.reference.rules.minPasswordLength.toString()) else null, ltr = true,
            )
            Text(app.t("admin.ownerPasswordHint"), style = inter(12.sp, 400, Brand.muted))
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(app.t("admin.memberRole"), style = inter(14.sp, 600, Brand.ink))
            MenuChoice(app.t(TeamWords.role(newRole)), app.t("admin.memberRole"), roleOptions) { newRole = it }
            Text(app.t(StoreRules.roleWhat(newRole)), style = inter(12.sp, 400, Brand.muted))
        }
        NavyButton(app.t("admin.createLogin"), enabled = !busy) {
            newTried = true
            if (emailProblem != null || !passwordOk) return@NavyButton
            val request = StoreApi.NewLogin(vendorId, newEmail.trim(), newPassword, newName.trim().ifEmpty { null }, newRole)
            act("admin.loginCreated", after = { newName = ""; newEmail = ""; newPassword = ""; newRole = "manager"; newTried = false }) {
                app.client.call(StoreApi.addNewMember, request)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
        Text(app.t("admin.addExisting"), style = inter(14.sp, 700, Brand.ink))
        // An email, or the number of an account made with a phone.
        LabeledField(
            label = app.t("admin.accountField"), value = existing, onChange = { existing = it.take(320) }, keyboard = KeyboardType.Email,
            problem = if (existingTried) accountProblem?.let(app::t) else null, ltr = true,
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(app.t("admin.memberRole"), style = inter(14.sp, 600, Brand.ink))
            MenuChoice(app.t(TeamWords.role(existingRole)), app.t("admin.memberRole"), roleOptions) { existingRole = it }
        }
        OutlineButton(app.t("admin.addMember"), enabled = !busy) {
            existingTried = true
            if (accountProblem != null) return@OutlineButton
            val request = PeopleApi.AddToStore(vendorId, existing.trim(), existingRole)
            act("admin.memberAdded", after = { existing = ""; existingRole = "manager"; existingTried = false }) { app.client.call(PeopleApi.addToStore, request) }
        }
    }
    removing?.let { member ->
        AskFirst(
            app.t("admin.removeMemberTitle", "name" to "⁨${member.shownName}⁩"), app.t("admin.removeMemberBody"), app.t("admin.removeMember"),
            danger = true, onDismiss = { removing = null },
        ) {
            removing = null
            act("admin.saved") { app.client.call(DeskApi.removeMember, DeskApi.MemberRef(vendorId, member.userId)) }
        }
    }
}
