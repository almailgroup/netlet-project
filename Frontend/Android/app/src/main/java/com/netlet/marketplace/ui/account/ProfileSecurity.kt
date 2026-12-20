package com.netlet.marketplace.ui.account

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.DeletionCheck
import com.netlet.marketplace.model.SignInWays
import com.netlet.marketplace.model.User
import com.netlet.marketplace.net.SecurityApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.Tab
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/**
 * How this account signs in, read once for the password card and the delete
 * card together. Until it is read the password is never said to be set: an
 * Apple, Google or phone account has none, and its Change would ask for a
 * current password it never had (`waysUnknown` on the web).
 */
class SecurityState {
    var ways by mutableStateOf<LoadState<SignInWays>>(LoadState.Loading)
}

/**
 * "Your profile"'s password, the web's and the iPhone's: Change asks for the
 * current one and the new one twice, held to the server's floor
 * (`PasswordRules`); "Forgot your current password?" emails a code, and the
 * code and the new password set it and sign in again. An account with no
 * password yet (Apple, Google or a phone) sets one by the same code.
 */
@Composable
fun PasswordCard(user: User, security: SecurityState, open: Boolean, onOpen: (Boolean) -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var current by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var tried by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var refusal by remember { mutableStateOf<String?>(null) }
    /** The emailed code is on its way: the code, the new password and again. */
    var recovering by remember { mutableStateOf(false) }
    /** The new password is set and the account has two-step on: the authenticator's code signs this phone in again. */
    var secondTicket by remember { mutableStateOf<String?>(null) }
    suspend fun readWays() {
        security.ways = try { LoadState.Loaded(app.client.call(SecurityApi.ways)) } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (security.ways is LoadState.Loaded) return else LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(user.id) { readWays() }
    fun reset() {
        current = ""; next = ""; again = ""; code = ""; tried = false; refusal = null; recovering = false; secondTicket = null
    }
    val verdict = app.passwords.check(next)
    val nextProblem = when {
        !tried -> null
        com.netlet.marketplace.core.PasswordRules.Rule.LENGTH in verdict.unmet -> app.t("auth.passwordNeedsRules")
        !verdict.acceptable -> app.t("auth.passwordTooWeak")
        else -> null
    }
    val againProblem = if (tried && nextProblem == null) app.passwords.againProblem(next, again)?.let { app.t(it) } else null

    fun sendCode() {
        val email = user.email ?: return
        busy = true
        refusal = null
        scope.launch {
            try {
                app.client.call(SecurityApi.requestReset, com.netlet.marketplace.net.AccountApi.Email(email))
                recovering = true
                tried = false
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                app.toast(app.t(failure.asApiError().sayKey))
            } finally { busy = false }
        }
    }

    Column(Card, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(app.t("account.password"), style = inter(13.sp, 500, Brand.muted))
                when (val ways = security.ways) {
                    is LoadState.Loaded -> Text(
                        if (ways.data.noPassword) app.t("profile.notAdded") else "••••••••",
                        style = inter(15.sp, 500, if (ways.data.noPassword) Brand.muted else Brand.ink),
                    )
                    is LoadState.Failed -> Text(app.t("account.sectionFailed"), style = inter(14.sp, 400, Brand.body))
                    else -> Skeleton(Modifier.fillMaxWidth(0.4f).heightIn(min = 18.dp))
                }
            }
            when (val ways = security.ways) {
                is LoadState.Loaded -> if (!open) TextButton({ reset(); onOpen(true) }) {
                    Text(app.t(if (ways.data.noPassword) "account.setPassword" else "profile.change"), style = inter(14.sp, 600, Brand.navy))
                }
                is LoadState.Failed -> TextButton({ scope.launch { readWays() } }) { Text(app.t("home.refreshCatalog"), style = inter(14.sp, 600, Brand.navy)) }
                else -> Unit
            }
        }
        val ways = (security.ways as? LoadState.Loaded)?.data
        if (open && ways != null) {
            val ticket = secondTicket
            when {
                ticket != null -> SecondStep(ticket, onBack = null) { signedIn ->
                    app.session.signedIn(signedIn)
                    readWays()
                    reset()
                    onOpen(false)
                    app.toast(app.t("account.passwordChanged"))
                }
                recovering -> {
                    Text(app.t("account.recoverSent", "email" to "⁨${user.email.orEmpty()}⁩"), style = inter(14.sp, 400, Brand.ink))
                    val digits = SecurityApi.codeDigits(code)
                    val codeProblem = when {
                        !tried -> null
                        digits.isEmpty() -> app.t("auth.codeRequired")
                        digits.length != 6 -> app.t("auth.codeShape")
                        else -> null
                    }
                    LabeledField(app.t("auth.codeLabel"), code, { code = it; refusal = null }, keyboard = KeyboardType.Number, problem = codeProblem, ltr = true)
                    LabeledField(app.t("account.newPassword"), next, { next = it }, keyboard = KeyboardType.Password, secret = true, problem = nextProblem, ltr = true)
                    com.netlet.marketplace.ui.components.PasswordMeter(next)
                    LabeledField(app.t("auth.passwordAgainLabel"), again, { again = it }, keyboard = KeyboardType.Password, secret = true, problem = againProblem, ltr = true)
                    refusal?.let { Text(it, style = inter(13.sp, 500, Brand.danger)) }
                    NavyButton(if (busy) app.t("auth.signingIn") else app.t("auth.newPasswordSave"), Modifier.fillMaxWidth(), enabled = !busy) {
                        tried = true
                        if (digits.length != 6 || !verdict.acceptable || app.passwords.againProblem(next, again) != null) return@NavyButton
                        busy = true
                        scope.launch {
                            try {
                                val answer = app.client.call(SecurityApi.resetWithCode, SecurityApi.ResetWithCode(user.email.orEmpty(), digits, next, remember = true))
                                answer.user?.let { app.session.renamed(it) }
                                readWays()
                                reset()
                                onOpen(false)
                                app.toast(app.t("account.passwordChanged"))
                            } catch (failure: com.netlet.marketplace.net.ApiError.TwoStepNeeded) {
                                secondTicket = failure.ticket
                            } catch (failure: Throwable) {
                                if (failure is kotlinx.coroutines.CancellationException) throw failure
                                refusal = app.t(failure.asApiError().sayKey)
                            } finally { busy = false }
                        }
                    }
                    OutlineButton(app.t("common.cancel"), Modifier.fillMaxWidth()) { reset(); onOpen(false) }
                }
                ways.noPassword -> {
                    val note = when {
                        ways.apple -> "account.passwordAppleNote"
                        ways.google == true -> "account.passwordGoogleNote"
                        else -> "account.passwordPhoneNote"
                    }
                    Text(app.t(note), style = inter(13.sp, 400, Brand.body))
                    if (user.email != null) NavyButton(app.t("auth.sendSignInCode"), Modifier.fillMaxWidth(), enabled = !busy) { sendCode() }
                    OutlineButton(app.t("common.cancel"), Modifier.fillMaxWidth()) { reset(); onOpen(false) }
                }
                else -> {
                    val currentProblem = if (tried && current.isEmpty()) app.t("account.currentPasswordRequired") else refusal
                    LabeledField(app.t("account.currentPassword"), current, { current = it; refusal = null }, keyboard = KeyboardType.Password, secret = true, problem = currentProblem, ltr = true)
                    LabeledField(app.t("account.newPassword"), next, { next = it }, keyboard = KeyboardType.Password, secret = true, problem = nextProblem, ltr = true)
                    com.netlet.marketplace.ui.components.PasswordMeter(next)
                    LabeledField(app.t("auth.passwordAgainLabel"), again, { again = it }, keyboard = KeyboardType.Password, secret = true, problem = againProblem, ltr = true)
                    Text(app.t("account.passwordNote"), style = inter(13.sp, 400, Brand.muted))
                    Text(
                        app.t("account.forgotCurrent"),
                        style = inter(14.sp, 700, Brand.navy).copy(textDecoration = TextDecoration.Underline),
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = !busy && user.email != null) { sendCode() }.padding(vertical = 10.dp),
                    )
                    NavyButton(app.t("account.changePassword"), Modifier.fillMaxWidth(), enabled = !busy) {
                        tried = true
                        if (current.isEmpty() || !verdict.acceptable || app.passwords.againProblem(next, again) != null) return@NavyButton
                        busy = true
                        scope.launch {
                            try {
                                app.client.call(SecurityApi.changePassword, SecurityApi.ChangePassword(current, next))
                                reset()
                                onOpen(false)
                                app.toast(app.t("account.passwordChanged"))
                            } catch (failure: Throwable) {
                                if (failure is kotlinx.coroutines.CancellationException) throw failure
                                refusal = app.t(failure.asApiError().sayKey)
                            } finally { busy = false }
                        }
                    }
                    OutlineButton(app.t("common.cancel"), Modifier.fillMaxWidth()) { reset(); onOpen(false) }
                }
            }
        }
    }
}

/**
 * Deleting the account, the web's `DeleteAccount`: one folded row at the foot
 * of "Your profile", opening on what goes, the points that go with it and
 * what stands in the way, named, rather than a press the server would
 * refuse. The password is typed on the card (a phone account is sent a code
 * by text and types it there), and the dialog only asks whether for good. An Apple or Google account with no password sets one first (the
 * password card above), since Apple's and Google's own confirmations are the
 * iPhone's and the website's.
 */
@Composable
fun DeleteAccountCard(user: User, security: SecurityState, go: Go, onSetPassword: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var check by remember { mutableStateOf<LoadState<DeletionCheck>>(LoadState.Loading) }
    var asking by remember { mutableStateOf(false) }
    /** A phone account's code is on its way: its box is on the card. */
    var codeSent by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var phoneCode by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    suspend fun load() {
        check = try { LoadState.Loaded(app.client.call(SecurityApi.deletionCheck)) } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (check is LoadState.Loaded) return else LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(open) { if (open) load() }
    val ways = (security.ways as? LoadState.Loaded)?.data
    val phoneAccount = ways != null && ways.noPassword && !ways.apple && ways.google != true && user.phone != null

    suspend fun remove(input: SecurityApi.DeleteAccount) {
        busy = true
        try {
            app.client.call(SecurityApi.deleteAccount, input)
            app.session.signOut()
            app.toast(app.t("account.deleted"))
            go.tab(Tab.HOME)
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            problem = app.t(failure.asApiError().sayKey)
            load()
        } finally { busy = false }
    }

    Column(Card, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { open = !open }.heightIn(min = 44.dp).semantics { heading() },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(app.t("account.deleteTitle"), style = inter(15.sp, 600, Brand.danger), modifier = Modifier.weight(1f))
            Text(if (open) "▴" else "▾", style = inter(14.sp, 600, Brand.muted))
        }
        if (open) {
            Text(app.t("account.deleteNote"), style = inter(14.sp, 400, Brand.muted))
            when (val current = check) {
                is LoadState.Loaded -> {
                    val found = current.data
                    if (found.points > 0) {
                        Text(app.t("account.deletePoints", "points" to "%,d".format(java.util.Locale.ROOT, found.points)), style = inter(14.sp, 600, Brand.navy))
                    }
                    when {
                        found.blockers.isNotEmpty() -> Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).padding(vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(app.t("account.deleteBlockedTitle"), style = inter(14.sp, 700, Brand.accentInk))
                            for (blocker in found.blockers) {
                                Text(app.t(SecurityApi.BLOCKER[blocker] ?: "account.deleteFailed"), style = inter(14.sp, 400, Brand.body))
                            }
                        }
                        ways == null -> if (security.ways is LoadState.Failed) Text(app.t("account.sectionFailed"), style = inter(14.sp, 400, Brand.body)) else Skeleton(Modifier.fillMaxWidth().heightIn(min = 48.dp))
                        ways.noPassword && !phoneAccount -> {
                            Text(app.t(if (ways.apple) "account.passwordAppleNote" else "account.passwordGoogleNote"), style = inter(13.sp, 400, Brand.body))
                            OutlineButton(app.t("account.setPassword"), Modifier.fillMaxWidth(), onClick = onSetPassword)
                        }
                        phoneAccount && !codeSent -> {
                            Text(app.t("account.deletePhoneNote", "phone" to "\u2066${displayNumber(user.phone.orEmpty())}\u2069"), style = inter(13.sp, 400, Brand.body))
                            OutlineButton(app.t("account.deleteWithPhone"), Modifier.fillMaxWidth(), enabled = !busy) {
                                problem = null
                                scope.launch {
                                    busy = true
                                    try {
                                        app.client.call(SecurityApi.phoneStart, SecurityApi.Phone(user.phone.orEmpty()))
                                        phoneCode = ""
                                        codeSent = true
                                    } catch (failure: Throwable) {
                                        if (failure is kotlinx.coroutines.CancellationException) throw failure
                                        problem = app.t(failure.asApiError().sayKey)
                                    } finally { busy = false }
                                }
                            }
                        }
                        else -> {
                            // The password (or the texted code) is asked on the card; the dialog only asks "for good?".
                            if (phoneAccount) {
                                Text(app.t("auth.phoneCodeSent", "phone" to "\u2066${displayNumber(user.phone.orEmpty())}\u2069"), style = inter(13.sp, 400, Brand.body))
                                LabeledField(app.t("account.deletePhoneCode"), phoneCode, { phoneCode = it; problem = null }, keyboard = KeyboardType.Number, ltr = true)
                            } else {
                                Text(app.t("account.deletePasswordNote"), style = inter(13.sp, 400, Brand.body))
                                LabeledField(app.t("account.currentPassword"), password, { password = it; problem = null }, keyboard = KeyboardType.Password, secret = true, ltr = true)
                            }
                            OutlineButton(app.t("account.deleteStart"), Modifier.fillMaxWidth(), enabled = !busy) {
                                problem = when {
                                    phoneAccount && SecurityApi.codeDigits(phoneCode).length != 6 -> app.t("account.deleteNeedCode")
                                    !phoneAccount && password.isEmpty() -> app.t("account.currentPasswordRequired")
                                    else -> null
                                }
                                if (problem == null) asking = true
                            }
                        }
                    }
                }
                is LoadState.Failed -> {
                    Text(app.t("account.sectionFailed"), style = inter(14.sp, 400, Brand.body))
                    TextButton({ scope.launch { load() } }) { Text(app.t("home.refreshCatalog"), style = inter(14.sp, 600, Brand.navy)) }
                }
                else -> Skeleton(Modifier.fillMaxWidth().heightIn(min = 48.dp))
            }
            problem?.let { Text(it, style = inter(13.sp, 600, Brand.danger)) }
        }
    }
    if (asking) AlertDialog(
        onDismissRequest = { asking = false },
        title = { Text(app.t("account.deleteConfirmTitle"), style = inter(18.sp, 700, Brand.ink)) },
        text = { Text(app.t("account.deleteNote"), style = inter(15.sp, 400, Brand.body)) },
        confirmButton = {
            TextButton({
                asking = false
                val input = if (phoneAccount) SecurityApi.DeleteAccount(phoneCode = SecurityApi.codeDigits(phoneCode))
                else SecurityApi.DeleteAccount(currentPassword = password)
                password = ""
                phoneCode = ""
                scope.launch { remove(input) }
            }) { Text(app.t("account.deleteStart"), style = inter(15.sp, 600, Brand.danger)) }
        },
        dismissButton = { TextButton({ asking = false }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
        containerColor = Brand.surface,
    )
}
