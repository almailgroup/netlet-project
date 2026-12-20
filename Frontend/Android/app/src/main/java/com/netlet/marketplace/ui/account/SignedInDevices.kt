package com.netlet.marketplace.ui.account

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.net.AccountApi
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.portal.AskFirst
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/**
 * "Where you're signed in", on Your profile, as the website's
 * (`SignedInDevices` in `SignInSecurity.tsx`) and the iPhone's
 * (`SignedInDevicesCard`): every place the account is signed in that NetLet
 * can end (`auth.sessions`, migration 0098), this phone first, each with what
 * it is, when it was last used and from where, and Sign out behind a
 * question; "Sign out everywhere else" while there is another. Not drawn until
 * 0098 is pasted (`ready`). Ending this phone's own session signs the app out
 * here too.
 */
@Composable
fun SignedInDevicesCard() {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<AccountApi.SignedInSessions?>(null) }
    var ending by remember { mutableStateOf<AccountApi.SignedInSession?>(null) }
    var endingAll by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    suspend fun load() {
        list = try { app.client.call(AccountApi.sessions) } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            list
        }
    }
    LaunchedEffect(Unit) { load() }
    val shown = list ?: return
    if (!shown.ready) return
    val others = shown.sessions.count { !it.current }

    fun deviceName(session: AccountApi.SignedInSession) =
        session.device?.trim()?.takeIf { it.isNotEmpty() }?.let { "⁨$it⁩" } ?: app.t("sessions.unknownDevice")

    fun signOutLabel(session: AccountApi.SignedInSession) = app.t(if (session.current) "sessions.signOutHere" else "sessions.signOut")

    Column(Card.testTag("signed-in-devices"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(Brand.wash), contentAlignment = Alignment.Center) {
                AccountGlyphMark(AccountGlyph.Laptop, size = 22.dp, tint = Brand.navy)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(app.t("sessions.title"), style = inter(17.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
                Text(app.t("sessions.note"), style = inter(14.sp, 400, Brand.muted))
            }
        }
        Column {
            shown.sessions.forEachIndexed { index, session ->
                if (index > 0) HorizontalDivider(color = Brand.cardLine)
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 10.dp).testTag(if (session.current) "session-this-device" else "session-row"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AccountGlyphMark(if (onPhone(session.device)) AccountGlyph.Smartphone else AccountGlyph.Laptop, size = 20.dp, tint = Brand.muted)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(deviceName(session), style = inter(15.sp, 600, Brand.ink))
                        if (session.current) {
                            Text(
                                app.t("sessions.thisDevice"),
                                style = inter(12.sp, 700, Brand.success),
                                modifier = Modifier.clip(RoundedCornerShape(50)).background(Brand.success.copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                        val when_ = app.t("sessions.lastUsed", "when" to shopDateTime(session.lastSeenAt, app.language))
                        Text(
                            session.address?.takeIf { it.isNotEmpty() }?.let { "$when_ · ⁦$it⁩" } ?: when_,
                            style = inter(13.sp, 400, Brand.muted),
                        )
                    }
                    Text(
                        signOutLabel(session),
                        style = inter(14.sp, 700, Brand.danger),
                        modifier = Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = !working, role = Role.Button, onClickLabel = "${signOutLabel(session)}: ${deviceName(session)}") { ending = session }
                            .padding(vertical = 12.dp, horizontal = 6.dp),
                    )
                }
            }
        }
        if (others > 0) {
            OutlineButton(app.t("sessions.signOutOthers"), Modifier.fillMaxWidth().testTag("sessions-sign-out-others"), enabled = !working) { endingAll = true }
        }
    }

    ending?.let { session ->
        AskFirst(
            title = app.t(if (session.current) "sessions.endHereTitle" else "sessions.endTitle"),
            body = app.t(if (session.current) "sessions.endHereBody" else "sessions.endBody"),
            confirm = signOutLabel(session),
            danger = true,
            onDismiss = { ending = null },
        ) {
            ending = null
            if (working) return@AskFirst
            working = true
            scope.launch {
                try {
                    val answer = app.client.call(AccountApi.endSession, AccountApi.SessionInput(session.id))
                    if (answer.signedOut || session.current) {
                        // The server ended this phone's own session and its cookie: the app forgets the account here as Sign out does.
                        app.session.signOut()
                        return@launch
                    }
                    app.toast(app.t("sessions.ended"))
                } catch (failure: Throwable) {
                    if (failure is kotlinx.coroutines.CancellationException) throw failure
                    app.toast(app.t(failure.asApiError().sayKey))
                } finally {
                    working = false
                }
                load()
            }
        }
    }
    if (endingAll) {
        AskFirst(
            title = app.t("sessions.endOthersTitle"),
            body = app.t("sessions.endOthersBody", "count" to "$others"),
            confirm = app.t("sessions.signOutOthers"),
            danger = true,
            onDismiss = { endingAll = false },
        ) {
            endingAll = false
            if (working) return@AskFirst
            working = true
            scope.launch {
                try {
                    val answer = app.client.call(AccountApi.endOtherSessions)
                    app.toast(app.t("sessions.endedOthers", "count" to "${answer.ended}"))
                } catch (failure: Throwable) {
                    if (failure is kotlinx.coroutines.CancellationException) throw failure
                    app.toast(app.t(failure.asApiError().sayKey))
                } finally {
                    working = false
                }
                load()
            }
        }
    }
}

/** A phone's or a tablet's sign-in is drawn as one, the website's rule. */
internal fun onPhone(device: String?): Boolean =
    device != null && Regex("iPhone|Android|iPad|NetLet/", RegexOption.IGNORE_CASE).containsMatchIn(device)
