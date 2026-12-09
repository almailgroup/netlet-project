package com.netlet.marketplace.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.core.PasswordRules
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter

/**
 * The password's two rules as ticks on one line, from the start, and once
 * something is typed a thin strength bar and its word — the web's
 * `PasswordChecklist` and the iPhone's `PasswordMeter`, over the server's own
 * rule (`PasswordRules`). Only these two block; nothing asks for a case, a
 * number or a symbol, which only raise the score.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PasswordMeter(password: String, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val verdict = app.passwords.check(password)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Tick(app.t("auth.ruleLength"), PasswordRules.Rule.LENGTH !in verdict.unmet)
            Tick(app.t("auth.ruleNotCommon"), password.isNotEmpty() && PasswordRules.Rule.NOT_COMMON !in verdict.unmet)
        }
        if (password.isNotEmpty()) {
            val (word, colour) = when (verdict.band) {
                PasswordRules.Band.WEAK -> "auth.strengthWeak" to Brand.danger
                PasswordRules.Band.FAIR -> "auth.strengthFair" to Brand.accentInk
                PasswordRules.Band.GOOD -> "auth.strengthGood" to Brand.success
                PasswordRules.Band.STRONG -> "auth.strengthStrong" to Brand.success
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = "${app.t("auth.strength")}: ${app.t(word)}" },
            ) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (step in 1..4) {
                        Box(Modifier.weight(1f).height(4.dp).background(if (step <= verdict.score.coerceAtLeast(1)) colour else Brand.cardLine, RoundedCornerShape(50)))
                    }
                }
                Text(app.t(word), style = inter(12.sp, 600, colour))
            }
        }
    }
}

@Composable
private fun Tick(label: String, met: Boolean) {
    val app = LocalApp.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = "$label, ${app.t(if (met) "auth.ruleMet" else "auth.ruleNotMet")}" },
    ) {
        Text(if (met) "✓" else "○", style = inter(13.sp, 700, if (met) Brand.success else Brand.muted))
        Text(label, style = inter(13.sp, 500, if (met) Brand.success else Brand.body))
    }
}
