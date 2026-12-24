package com.netlet.marketplace.ui.portal

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.BuildConfig
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.AccountTyped
import com.netlet.marketplace.model.MemberChange
import com.netlet.marketplace.model.TeamDesk
import com.netlet.marketplace.model.TeamMember
import com.netlet.marketplace.model.TeamRole
import com.netlet.marketplace.model.TeamRules
import com.netlet.marketplace.net.TeamApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.displayNumber
import com.netlet.marketplace.ui.account.shopDate
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.rememberOwnState
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * NetLet's team — the iPhone's `PortalStaffView` and the web's `/admin/staff`
 * (`Shared/inventory/team.ts`). **People** is everybody on NetLet's side: a
 * full administrator, or a member holding a role, with the role changed where
 * it is drawn and Take off the team asking first. **Roles** are the ready-made
 * ones and any NetLet made, each saying what it opens; only a full
 * administrator changes what a role opens or makes one.
 *
 * **Two-step sign-in for the team** is a full administrator's switch
 * (`team.setTwoStep`): required, or optional for members holding a role. **A
 * member's details** — name, email, a new password — are a full
 * administrator's to change too (`team.editMember`), never their own or the
 * owner's; a new email or password asks for the administrator's own password
 * or authenticator code first. Both are drawn on the page, never in a dialog,
 * whose text boxes never let the screen tests settle.
 *
 * Nothing here decides: every row carries what the server says this person
 * may do to it, and the server asks each question again when it is pressed.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PortalStaff(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var desk by rememberOwnState<TeamDesk?>("PortalStaff.desk") { null }
    var failure by remember { mutableStateOf<Throwable?>(null) }
    var roles by rememberOwnState("PortalStaff.roles") { false }
    var busy by remember { mutableStateOf(false) }
    // A role being written: a new one (`TeamRole` with id 0) or one NetLet has.
    var editing by remember { mutableStateOf<TeamRole?>(null) }
    var changing by remember { mutableStateOf<Pair<TeamMember, Int?>?>(null) }
    var removing by remember { mutableStateOf<TeamMember?>(null) }
    var deleting by remember { mutableStateOf<TeamRole?>(null) }
    // The team's two-step asked about: true for required, false for optional.
    var askingTwoStep by remember { mutableStateOf<Boolean?>(null) }
    // The member whose details are open under their card.
    var editingMember by remember { mutableStateOf<Int?>(null) }

    suspend fun load() {
        try {
            desk = app.client.call(TeamApi.desk)
            failure = null
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            if (desk == null) failure = error
        }
    }

    fun act(done: String, work: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                work()
                app.toast(app.t(done))
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                app.toast(saveRefusal(app, error))
            } finally { busy = false }
            load()
        }
    }

    LaunchedEffect(Unit) { load() }

    PortalFrame(go, app.t("team.title"), app.t("team.description")) {
        val shown = desk
        when {
            shown == null && failure != null -> item(key = "failed") { LoadFailed(failure!!.asApiError()) { scope.launch { load() } } }
            shown == null -> items(3) { Skeleton(Modifier.fillMaxWidth().height(120.dp)) }
            !shown.ready -> item(key = "closed") { Plain("${app.t("team.unavailableTitle")}. ${app.t("team.unavailableBody")}") }
            else -> {
                item(key = "views") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("${app.t("team.tabPeople")} (${shown.members.size})", !roles) { roles = false }
                        Chip("${app.t("team.tabRoles")} (${shown.roles.size})", roles) { roles = true }
                    }
                }
                if (!roles) {
                    item(key = "two-step") { TeamTwoStepCard(shown, busy) { askingTwoStep = it } }
                    item(key = "add") { AddToTeam(shown) { scope.launch { load() } } }
                    item(key = "members-heading") { Heading(app.t("team.membersTitle")) }
                    shown.members.forEach { member ->
                        item(key = "m${member.userId}") {
                            MemberCard(
                                member, shown, busy, editing = editingMember == member.userId,
                                change = { roleId -> changing = member to roleId },
                                edit = { editingMember = if (editingMember == member.userId) null else member.userId },
                            ) { removing = member }
                        }
                        if (editingMember == member.userId && member.mayEdit) {
                            item(key = "edit-${member.userId}") {
                                MemberDetailsForm(member) { saved -> editingMember = null; if (saved) scope.launch { load() } }
                            }
                        }
                    }
                } else {
                    val current = editing
                    if (current != null) {
                        item(key = "editor-${current.id}") {
                            RoleEditor(current, done = { saved -> editing = null; if (saved) scope.launch { load() } })
                        }
                    } else if (shown.mayEditRoles) {
                        item(key = "new-role") { NavyButton(app.t("team.newRole"), Modifier.fillMaxWidth()) { editing = TeamRole(id = 0) } }
                    } else {
                        item(key = "roles-note") { StoreNotice(app.t("team.rolesFullOnlyNote")) }
                    }
                    items(shown.roles, key = { "r${it.id}" }) { role ->
                        RoleCard(role, shown.mayEditRoles, busy, edit = { editing = role }) { deleting = role }
                    }
                }
            }
        }
    }

    changing?.let { (member, roleId) ->
        val name = isolate(memberName(member))
        val roleName = roleId?.let { id -> desk?.roles?.firstOrNull { it.id == id }?.let { roleName(app, it) } }.orEmpty()
        AskFirst(
            if (roleId == null) app.t("team.makeFullTitle", "name" to name) else app.t("team.changeRoleTitle", "name" to name, "role" to isolate(roleName)),
            if (roleId == null) app.t("team.makeFullBody") else app.t("team.changeRoleBody", "name" to name),
            app.t(if (roleId == null) "team.makeFullConfirm" else "team.changeRoleConfirm"), danger = false,
            onDismiss = { changing = null },
        ) {
            changing = null
            act("team.roleChanged") { app.client.call(TeamApi.setRole, TeamApi.setting(member.userId, roleId)) }
        }
    }
    removing?.let { member ->
        val name = isolate(memberName(member))
        AskFirst(app.t("team.removeTitle", "name" to name), app.t("team.removeBody", "name" to name), app.t("team.removeButton"), danger = true, onDismiss = { removing = null }) {
            removing = null
            act("team.removed") { app.client.call(TeamApi.remove, TeamApi.Member(member.userId)) }
        }
    }
    askingTwoStep?.let { required ->
        AskFirst(
            app.t(if (required) "team.twoStepRequiredTitle" else "team.twoStepOptionalTitle"),
            app.t(if (required) "team.twoStepRequiredBody" else "team.twoStepOptionalBody"),
            app.t(if (required) "team.twoStepRequiredConfirm" else "team.twoStepOptionalConfirm"), danger = false,
            onDismiss = { askingTwoStep = null },
        ) {
            askingTwoStep = null
            act("team.twoStepSaved") { app.client.call(TeamApi.setTwoStep, TeamApi.TwoStep(required)) }
        }
    }
    deleting?.let { role ->
        AskFirst(app.t("team.deleteRoleTitle", "name" to isolate(roleName(app, role))), app.t("team.deleteRoleBody"), app.t("team.deleteRoleConfirm"), danger = true, onDismiss = { deleting = null }) {
            deleting = null
            act("team.roleDeleted") { app.client.call(TeamApi.roleDelete, TeamApi.RoleId(role.id)) }
        }
    }
}

/** A name isolated for the page's direction, the web's `isolate`. */
private fun isolate(text: String) = "⁨$text⁩"

/** A person by their name, else their email or number, else their account's number. */
private fun memberName(member: TeamMember): String =
    member.name?.trim()?.takeIf(String::isNotEmpty)
        ?: member.email?.takeIf(String::isNotEmpty)
        ?: member.phone?.takeIf(String::isNotEmpty)?.let(::displayNumber)
        ?: "#${member.userId}"

/** How to reach them, when that is not already their name. */
private fun memberContact(member: TeamMember): String? =
    member.email?.takeIf(String::isNotEmpty)?.let(::latin)
        ?: member.phone?.takeIf(String::isNotEmpty)?.let(::displayNumber)

/** `roleName`: its own name in this language, the other language's, or the ready-made one's. */
internal fun roleName(app: AppModel, role: TeamRole): String =
    role.ownName(app.language) ?: role.slug?.let { app.t("team.role.$it") }.orEmpty()

/** What a role opens, in the menu's order, as the website says it; a full administrator's is its own sentence. */
private fun opens(app: AppModel, areas: List<String>?): String {
    if (areas == null) return app.t("team.fullAdminNote")
    val order = app.reference.portal.teamAreas.ifEmpty { areas }
    return app.t("team.opens", "areas" to app.list(order.filter { it in areas }.map { app.t("team.area.$it") }))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MemberCard(member: TeamMember, desk: TeamDesk, busy: Boolean, editing: Boolean, change: (Int?) -> Unit, edit: () -> Unit, remove: () -> Unit) {
    val app = LocalApp.current
    val role = member.roleId?.let { id -> desk.roles.firstOrNull { it.id == id } }
    val ring = if (member.you) Modifier.border(2.dp, Brand.navy, RoundedCornerShape(16.dp)) else Modifier
    Column(PortalCard.then(ring).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            val name = memberName(member)
            Text(if (member.name.isNullOrBlank() && member.email != null) latin(name) else isolate(name), style = inter(15.sp, 700, Brand.navy))
            StatusPill(role?.let { roleName(app, it) } ?: app.t("team.fullAdmin"), if (role == null) "navy" else "neutral")
            if (member.owner) StatusPill(app.t("team.owner"), "good")
            if (member.you) StatusPill(app.t("team.you"), "neutral")
            val twoStepOn = member.twoStepOn
            if (desk.twoStep?.ready == true && twoStepOn != null) {
                StatusPill(app.t(if (twoStepOn) "team.twoStepOn" else "team.twoStepOff"), if (twoStepOn) "good" else "warning")
            }
        }
        if (!member.name.isNullOrBlank()) memberContact(member)?.let { Text(it, style = inter(13.sp, 400, Brand.body), maxLines = 1) }
        Text(opens(app, role?.areas), style = inter(13.sp, 400, Brand.body))
        val dates = buildList {
            member.addedAt?.let { added ->
                val day = shopDate(added, app.language)
                add(member.addedBy?.let { app.t("team.addedBy", "date" to day, "name" to isolate(it)) } ?: app.t("team.addedOn", "date" to day))
            }
            add(member.lastSignedIn?.let { app.t("team.lastIn", "date" to shopDate(it, app.language)) } ?: app.t("team.neverIn"))
        }
        Text(dates.joinToString(" · "), style = inter(12.sp, 400, Brand.muted))
        if (member.owner) {
            Text(app.t("team.ownerNote"), style = inter(13.sp, 400, Brand.muted))
        } else {
            if (member.mayChange) {
                val options = desk.roles.map { it.id as Int? to roleName(app, it) } + if (member.mayMakeFull) listOf<Pair<Int?, String>>(null to app.t("team.fullAdmin")) else emptyList()
                MenuChoice(role?.let { roleName(app, it) } ?: app.t("team.fullAdmin"), app.t("team.changeRoleLabel", "name" to isolate(memberName(member))), options) { chosen ->
                    if (!busy && chosen != member.roleId) change(chosen)
                }
            }
            if (member.mayRemove || member.mayEdit) {
                // Side by side where they fit, the second under the first where not.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (member.mayRemove) DangerButton(app.t("team.removeButton"), enabled = !busy, onClick = remove)
                    if (member.mayEdit) {
                        val said = "${app.t("team.editDetails")}: ${isolate(memberName(member))}"
                        OutlineButton(
                            app.t("team.editDetails"),
                            Modifier.semantics { contentDescription = said },
                            enabled = !busy, onClick = edit,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Whether members holding a role must use two-step sign-in: a full
 * administrator changes it behind a question, anybody else reads it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TeamTwoStepCard(desk: TeamDesk, busy: Boolean, ask: (Boolean) -> Unit) {
    val app = LocalApp.current
    val twoStep = desk.twoStep
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(app.t("team.twoStepTitle"), style = inter(17.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        if (twoStep == null || !twoStep.ready) {
            StoreNotice(app.t("team.twoStepClosed"))
            return@Column
        }
        if (twoStep.mayChange) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(app.t("team.twoStepRequired"), twoStep.teamRequired) { if (!busy && !twoStep.teamRequired) ask(true) }
                Chip(app.t("team.twoStepOptional"), !twoStep.teamRequired) { if (!busy && twoStep.teamRequired) ask(false) }
            }
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                StatusPill(app.t(if (twoStep.teamRequired) "team.twoStepRequired" else "team.twoStepOptional"), if (twoStep.teamRequired) "navy" else "warning")
                Text(app.t("team.twoStepOnlyFull"), style = inter(13.sp, 400, Brand.muted))
            }
        }
        Text(app.t(if (twoStep.teamRequired) "team.twoStepRequiredNote" else "team.twoStepOptionalNote"), style = inter(14.sp, 400, Brand.body))
        Text(app.t("team.twoStepAlways"), style = inter(13.sp, 400, Brand.muted))
    }
}

/**
 * A member's name, email and a new password, changed by a full
 * administrator. Only what changed is sent; a new email or password asks for
 * the administrator's own password or code, each problem said under its box
 * with the press.
 */
@Composable
private fun MemberDetailsForm(member: TeamMember, done: (Boolean) -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var name by remember(member.userId) { mutableStateOf(member.name.orEmpty()) }
    var email by remember(member.userId) { mutableStateOf(member.email.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var problems by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var refusal by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val change = MemberChange.of(member, name, email, password)
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(app.t("team.editDetailsTitle", "name" to isolate(memberName(member))), style = inter(17.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        LabeledField(app.t("team.name"), name, { name = it; problems = problems - "name" }, problem = problems["name"]?.let { app.t(it) })
        LabeledField(app.t("team.email"), email, { email = it; problems = problems - "email" }, keyboard = KeyboardType.Email, ltr = true, problem = problems["email"]?.let { app.t(it) })
        LabeledField("${app.t("team.newPassword")} (${app.t("admin.optional")})", password, { password = it; problems = problems - "password" }, secret = true, problem = problems["password"]?.let { app.t(it) })
        Text(app.t("team.newPasswordHint"), style = inter(13.sp, 400, Brand.muted))
        if (change.asksConfirm) {
            LabeledField(app.t("payout.confirmLabel"), confirm, { confirm = it; problems = problems - "confirm" }, secret = true, problem = problems["confirm"]?.let { app.t(it) })
            Text(app.t("team.confirmHint"), style = inter(13.sp, 400, Brand.muted))
        }
        refusal?.let { StoreNotice(it, warning = true) }
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            NavyButton(app.t(if (saving) "team.saving" else "team.saveDetails"), enabled = !saving) {
                refusal = null
                problems = TeamRules.detailsProblems(
                    change, email, confirm, app.reference.portal.memberNameMax,
                    emailShaped = AccountTyped::isEmail, passwordAcceptable = { app.passwords.check(it).acceptable },
                )
                if (problems.isNotEmpty()) return@NavyButton
                if (!change.any) { app.toast(app.t("team.nothingChanged")); done(false); return@NavyButton }
                saving = true
                scope.launch {
                    try {
                        val answer = app.client.call(TeamApi.editMember, TeamApi.editing(member.userId, change, confirm))
                        app.toast(app.t(if (answer.changed.isEmpty()) "team.nothingChanged" else "team.detailsSaved"))
                        done(true)
                    } catch (error: Throwable) {
                        if (error is CancellationException) throw error
                        val key = error.asApiError().sayKey
                        if (key == "payout.confirmWrong" || key == "team.confirmNeeded") problems = mapOf("confirm" to key)
                        else refusal = saveRefusal(app, error)
                    } finally { saving = false }
                }
            }
            OutlineButton(app.t("team.cancel")) { done(false) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoleCard(role: TeamRole, mayEdit: Boolean, busy: Boolean, edit: () -> Unit, delete: () -> Unit) {
    val app = LocalApp.current
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Text(isolate(roleName(app, role)), style = inter(15.sp, 700, Brand.navy))
            if (role.slug != null) StatusPill(app.t("team.readyMade"), "neutral")
        }
        Text(app.t("team.membersCount", "count" to role.members.toString()), style = inter(12.sp, 600, Brand.muted))
        Text(opens(app, role.areas), style = inter(13.sp, 400, Brand.body))
        if (mayEdit) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlineButton(app.t("team.edit"), enabled = !busy, onClick = edit)
                if (role.deletable) DangerButton(app.t("team.deleteRole"), enabled = !busy, onClick = delete)
            }
        }
    }
}

/**
 * Somebody put on the team: by the email or mobile of an account they have,
 * or with a new account and the password they sign in with, and the role to
 * hold (the first chosen to start with). Each problem is said under its box
 * with the press.
 */
@Composable
private fun AddToTeam(desk: TeamDesk, reload: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var fresh by remember { mutableStateOf(false) }
    var account by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val firstChoice: Int? = desk.roles.firstOrNull()?.id ?: if (desk.mayMakeFull) FULL else null
    var roleId by remember { mutableStateOf(firstChoice) }
    var problems by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var refusal by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    // Where a member signs in: the admin portal on the shop's own domain.
    val portalHost = "admin." + BuildConfig.API_BASE_URL.substringAfter("://").substringBefore('/').removePrefix("www.")

    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(app.t("team.addTitle"), style = inter(17.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        Text(app.t("team.signInNote", "portal" to latin(portalHost)), style = inter(13.sp, 400, Brand.muted))
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(app.t("team.addHas"), !fresh) { fresh = false; problems = emptyMap() }
            Chip(app.t("team.addNew"), fresh) { fresh = true; problems = emptyMap() }
        }
        LabeledField(
            app.t(if (fresh) "team.email" else "admin.accountField"), account, { account = it; problems = problems - "email" },
            keyboard = KeyboardType.Email, problem = problems["email"]?.let { app.t(it) },
        )
        if (fresh) {
            LabeledField("${app.t("team.name")} (${app.t("admin.optional")})", name, { name = it })
            LabeledField(app.t("team.password"), password, { password = it; problems = problems - "password" }, secret = true, problem = problems["password"]?.let { app.t(it) })
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(app.t("team.role"), style = inter(14.sp, 600, Brand.ink))
            val options = desk.roles.map { it.id to roleName(app, it) } + if (desk.mayMakeFull) listOf(FULL to app.t("team.fullAdmin")) else emptyList()
            MenuChoice(options.firstOrNull { it.first == roleId }?.second ?: app.t("team.role"), app.t("team.role"), options) { roleId = it }
            roleId?.let { id ->
                val areas = if (id == FULL) null else desk.roles.firstOrNull { it.id == id }?.areas.orEmpty()
                Text(opens(app, areas), style = inter(13.sp, 400, Brand.body))
            }
        }
        refusal?.let { StoreNotice(it, warning = true) }
        NavyButton(app.t(if (adding) "team.adding" else "team.addButton"), Modifier.fillMaxWidth(), enabled = !adding && roleId != null) {
            val address = account.trim()
            val found = mutableMapOf<String, String>()
            if (fresh) {
                if (!AccountTyped.isEmail(address)) found["email"] = "team.emailNeeded"
                if (!app.passwords.check(password).acceptable) found["password"] = "team.passwordNeeded"
            } else {
                AccountTyped.problem(address)?.let { found["email"] = it }
            }
            problems = found
            refusal = null
            val chosen = roleId
            if (found.isNotEmpty() || chosen == null) return@NavyButton
            val role = chosen.takeIf { it != FULL }
            adding = true
            scope.launch {
                try {
                    if (fresh) app.client.call(TeamApi.create, TeamApi.creating(address, password, name.trim().takeIf(String::isNotEmpty), role))
                    else app.client.call(TeamApi.add, TeamApi.adding(address, role))
                    app.toast(app.t("team.added"))
                    account = ""; name = ""; password = ""; roleId = firstChoice
                    reload()
                } catch (error: Throwable) {
                    if (error is CancellationException) throw error
                    refusal = saveRefusal(app, error)
                } finally { adding = false }
            }
        }
    }
}

/** The choice that makes a full administrator, apart from every role's id. */
private const val FULL = -1

/**
 * A role's names and what it opens — a full administrator's alone, on the
 * page rather than in a sheet. Each problem is said under its box with Save
 * (`roleProblems`, the server's own); a ready-made role may keep its name.
 */
@Composable
private fun RoleEditor(role: TeamRole, done: (Boolean) -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val rules = app.reference.portal
    val ready = role.slug != null
    var name by remember(role.id) { mutableStateOf(role.name.orEmpty()) }
    var nameAr by remember(role.id) { mutableStateOf(role.nameAr.orEmpty()) }
    var areas by remember(role.id) { mutableStateOf(role.areas.toSet()) }
    var problems by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var saving by remember { mutableStateOf(false) }
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            if (role.id == 0) app.t("team.newRole") else app.t("team.editRole", "name" to isolate(roleName(app, role))),
            style = inter(17.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() },
        )
        if (ready) Text(app.t("team.roleNameHint"), style = inter(13.sp, 400, Brand.muted))
        LabeledField(app.t("team.roleNameEn"), name, { name = it; problems = problems - "name" }, problem = problems["name"]?.let { app.t(it) })
        LabeledField(app.t("team.roleNameAr"), nameAr, { nameAr = it; problems = problems - "nameAr" }, problem = problems["nameAr"]?.let { app.t(it) })
        Text(app.t("team.areasLabel"), style = inter(14.sp, 600, Brand.ink))
        rules.teamAreas.forEach { area ->
            val on = area in areas
            Row(
                Modifier.fillMaxWidth().toggleable(value = on, role = Role.Switch) { areas = if (it) areas + area else areas - area; problems = problems - "areas" }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(app.t("team.area.$area"), style = inter(14.sp, 600, Brand.navy))
                    Text(app.t("team.area.${area}Note"), style = inter(12.sp, 400, Brand.muted))
                }
                Spacer(Modifier.width(10.dp))
                // The row is the control; the switch only shows its state.
                Switch(checked = on, onCheckedChange = null, colors = SwitchDefaults.colors(checkedTrackColor = Brand.control))
            }
        }
        problems["areas"]?.let { Text(app.t(it), style = inter(13.sp, 500, Brand.danger)) }
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            NavyButton(app.t("team.saveRole"), enabled = !saving) {
                val chosen = TeamRules.cleanAreas(areas, rules.teamAreas)
                problems = TeamRules.problems(name, nameAr, chosen, ready, rules.teamAreas, rules.roleNameMax)
                if (problems.isNotEmpty()) return@NavyButton
                saving = true
                scope.launch {
                    try {
                        if (role.id == 0) app.client.call(TeamApi.roleCreate, TeamApi.Role(name, nameAr, chosen))
                        else app.client.call(TeamApi.roleUpdate, TeamApi.RoleUpdate(role.id, name, nameAr, chosen))
                        app.toast(app.t(if (role.id == 0) "team.roleCreated" else "team.roleSaved"))
                        done(true)
                    } catch (error: Throwable) {
                        if (error is CancellationException) throw error
                        app.toast(saveRefusal(app, error))
                    } finally { saving = false }
                }
            }
            OutlineButton(app.t("team.cancel")) { done(false) }
        }
    }
}

@Composable
private fun Heading(title: String) {
    Text(title, style = inter(17.sp, 700, Brand.navy), modifier = Modifier.padding(top = 8.dp).semantics { heading() })
}

@Composable
private fun Plain(text: String) {
    Column(PortalCard.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, style = inter(15.sp, 500, Brand.body))
    }
}
