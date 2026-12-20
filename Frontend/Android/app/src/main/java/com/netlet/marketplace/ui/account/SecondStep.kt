package com.netlet.marketplace.ui.account

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.model.User
import com.netlet.marketplace.net.AccountApi
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/**
 * What the second step sends and what it says before sending, the iPhone's
 * `SecondStepModel`: six digits from the authenticator app (Arabic-Indic
 * digits read as digits), or one of the ten backup codes as typed.
 */
object SecondStepRules {
    /** The app's code as digits, at most six. */
    fun appCode(typed: String): String =
        typed.map { if (it in '٠'..'٩') '0' + (it - '٠') else it }.filter { it.isDigit() }.joinToString("").take(6)

    /** What to send: the app's six digits, or the backup code trimmed. */
    fun sent(code: String, usesBackup: Boolean): String = if (usesBackup) code.trim() else appCode(code)

    /** The key of what is wrong with the box before anything is sent, or null. */
    fun problem(code: String, usesBackup: Boolean): String? = when {
        usesBackup -> if (code.isBlank()) "twoStep.backupRequired" else null
        // The authenticator's code, not the email's: "Enter the 6 digits the app shows."
        appCode(code).length != 6 -> "twoStep.codeShape"
        else -> null
    }
}

/**
 * The second step of signing in to an account with two-step on, on every
 * door — the password, an emailed code, Google, a fingerprint, a reset — the
 * website's `SecondStep` and the iPhone's `SecondStepPanel`: the app's code
 * (sent by itself on the sixth digit) or a backup code, Verify, and a way
 * back while the five-minute ticket lasts. Nobody is signed in until it
 * passes; a backup code spent is said in the toast.
 */
@Composable
fun SecondStep(ticket: String, onBack: (() -> Unit)?, onSignedIn: suspend (User) -> Unit) {
    val app = LocalApp.current
    var code by rememberSaveable(ticket) { mutableStateOf("") }
    var usesBackup by rememberSaveable(ticket) { mutableStateOf(false) }
    var tried by remember(ticket) { mutableStateOf(false) }
    var busy by remember(ticket) { mutableStateOf(false) }
    var refusal by remember(ticket) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val expired = refusal == "auth.twoStepExpired"

    fun verify() {
        tried = true
        if (busy || SecondStepRules.problem(code, usesBackup) != null) return
        busy = true
        refusal = null
        scope.launch {
            try {
                val answer = app.client.call(AccountApi.twoStepVerify, AccountApi.TwoStepVerify(ticket, SecondStepRules.sent(code, usesBackup)))
                if (answer.usedBackupCode) app.toast(app.t("twoStep.backupUsed"))
                onSignedIn(answer.user)
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                refusal = (failure as? ApiError)?.sayKey ?: "error.serverProblem"
                code = ""
                tried = false
            } finally {
                busy = false
            }
        }
    }

    Column(Modifier.fillMaxWidth().testTag("second-step"), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (onBack != null) {
            Text(
                app.t("auth.resetBack"),
                style = inter(15.sp, 600, Brand.navy),
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onBack).padding(vertical = 6.dp, horizontal = 4.dp),
            )
        }
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(Brand.tint), contentAlignment = Alignment.Center) {
            AccountGlyphMark(AccountGlyph.Shield, size = 26.dp, tint = Brand.navy)
        }
        Text(app.t("twoStep.stepTitle"), style = inter(26.sp, 700, Brand.ink))
        Text(app.t(if (usesBackup) "twoStep.backupBody" else "twoStep.stepBody"), style = inter(15.sp, 400, Brand.body))
        val problem = when {
            refusal != null -> app.t(refusal!!)
            tried -> SecondStepRules.problem(code, usesBackup)?.let { app.t(it) }
            else -> null
        }
        if (usesBackup) {
            LabeledField(
                app.t("twoStep.backupLabel"),
                code,
                { typed -> code = typed.take(40); refusal = null },
                modifier = Modifier.testTag("second-step-backup"),
                problem = problem,
                ltr = true,
            )
        } else {
            LabeledField(
                app.t("twoStep.codeLabel"),
                code,
                { typed ->
                    code = SecondStepRules.appCode(typed)
                    refusal = null
                    if (code.length == 6 && !busy) verify()
                },
                modifier = Modifier.testTag("second-step-code"),
                keyboard = KeyboardType.NumberPassword,
                problem = problem,
                ltr = true,
            )
        }
        NavyButton(
            if (busy) app.t("auth.verifying") else app.t("twoStep.verify"),
            Modifier.fillMaxWidth().testTag("second-step-verify"),
            enabled = !busy && !expired,
            onClick = ::verify,
        )
        if (!expired) {
            Text(
                app.t(if (usesBackup) "twoStep.useApp" else "twoStep.useBackup"),
                style = inter(15.sp, 600, Brand.navy),
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                    usesBackup = !usesBackup
                    code = ""
                    tried = false
                    refusal = null
                }.padding(8.dp).testTag("second-step-switch"),
            )
        }
    }
}
