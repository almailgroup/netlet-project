package com.netlet.marketplace.ui.portal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.FeatureSwitch
import com.netlet.marketplace.model.FeatureWords
import com.netlet.marketplace.model.InvoiceWording
import com.netlet.marketplace.model.PlatformSetting
import com.netlet.marketplace.net.FeatureApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.shopDate
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/**
 * The switchboard — the web's `/admin/features` and the iPhone's
 * `PortalFeaturesView`: every advanced feature in its group, each saying what
 * turning it off does and, while it is on, why it may still show nothing.
 * Turning one off asks first; turning tax on asks too, saying the rate. Under
 * them the numbers set without a deploy — the tax rate, the return window and
 * the referral rates — each held to its range and saved on its own.
 */
@Composable
fun PortalFeatures(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<LoadState<List<FeatureSwitch>>>(LoadState.Loading) }
    var settings by remember { mutableStateOf<List<PlatformSetting>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var turningOff by remember { mutableStateOf<String?>(null) }
    var turningTaxOn by remember { mutableStateOf(false) }

    suspend fun load() {
        state = try {
            // Only switches this app can name: a stored switch for a feature the shop no longer has is not drawn.
            LoadState.Loaded(app.client.call(FeatureApi.list).filter { app.isWord(FeatureWords.name(it.key)) })
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (state is LoadState.Loaded) state else LoadState.Failed(failure.asApiError())
        }
        settings = try {
            app.client.call(FeatureApi.settings)
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            settings
        }
    }
    LaunchedEffect(Unit) { load() }

    fun set(key: String, enabled: Boolean) {
        busy = true
        turningOff = null
        turningTaxOn = false
        val name = app.t(FeatureWords.name(key))
        scope.launch {
            try {
                app.client.call(FeatureApi.set, FeatureApi.SetSwitch(key, enabled))
                app.toast(app.t(if (enabled) "features.turnedOn" else "features.turnedOff", "name" to name))
                load()
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                app.toast(app.t("admin.saveFailed"))
            } finally {
                busy = false
            }
        }
    }

    PortalFrame(go, app.t("admin.features"), app.t("features.note")) {
        when (val current = state) {
            is LoadState.Loaded -> {
                val rows = current.data
                item(key = "summary") {
                    Text(app.t("features.summary", "on" to rows.count { it.enabled }, "total" to rows.size), style = inter(13.sp, 600, Brand.muted))
                }
                FeatureWords.GROUPS.forEach { (group, title) ->
                    val members = rows.filter { FeatureWords.group(it.key) == group }
                    if (members.isNotEmpty()) item(key = "group-$group") {
                        Column(PortalCard.padding(16.dp)) {
                            Text(app.t(title), style = inter(17.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
                            members.forEach { row ->
                                Box(Modifier.padding(vertical = 10.dp).fillMaxWidth().height(1.dp).background(Brand.cardLine))
                                FeatureRow(app, row, busy) { on ->
                                    when {
                                        !on -> turningOff = row.key
                                        row.key == "tax" -> turningTaxOn = true
                                        else -> set(row.key, true)
                                    }
                                }
                            }
                        }
                    }
                }
                FeatureWords.CARDS.forEach { (title, intro, keys) ->
                    val held = settings.filter { it.key in keys }
                    if (held.isNotEmpty()) item(key = "card-$title") { SettingsCard(title, intro, held) { scope.launch { load() } } }
                }
            }
            is LoadState.Failed -> item { LoadFailed(current.error) { scope.launch { load() } } }
            else -> items(4) { Skeleton(Modifier.fillMaxWidth().height(140.dp)) }
        }
    }

    turningOff?.let { key ->
        AlertDialog(
            onDismissRequest = { turningOff = null },
            title = { Text(app.t("features.confirmTitle", "name" to app.t(FeatureWords.name(key))), style = inter(18.sp, 700, Brand.ink)) },
            text = { Text(app.t(FeatureWords.whenOff(key)), style = inter(15.sp, 400, Brand.body)) },
            confirmButton = { TextButton(onClick = { set(key, false) }) { Text(app.t("features.turnOff"), style = inter(15.sp, 700, Brand.danger)) } },
            dismissButton = { TextButton(onClick = { turningOff = null }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
            containerColor = Brand.surface,
        )
    }
    if (turningTaxOn) {
        val rate = settings.firstOrNull { it.key == "tax.ratePercent" }?.value ?: "5.00"
        AlertDialog(
            onDismissRequest = { turningTaxOn = false },
            title = { Text(app.t("features.taxConfirmOnTitle"), style = inter(18.sp, 700, Brand.ink)) },
            text = { Text(app.t("features.taxConfirmOnBody", "rate" to InvoiceWording.rateLabel(rate)), style = inter(15.sp, 400, Brand.body)) },
            confirmButton = { TextButton(onClick = { set("tax", true) }) { Text(app.t("features.turnOn"), style = inter(15.sp, 700, Brand.navy)) } },
            dismissButton = { TextButton(onClick = { turningTaxOn = false }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
            containerColor = Brand.surface,
        )
    }
}

@Composable
private fun FeatureRow(app: AppModel, row: FeatureSwitch, busy: Boolean, change: (Boolean) -> Unit) {
    val name = app.t(FeatureWords.name(row.key))
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(name, style = inter(15.sp, 700, Brand.ink))
                Text(app.t(FeatureWords.whenOff(row.key)), style = inter(13.sp, 400, Brand.muted))
            }
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = row.enabled,
                onCheckedChange = change,
                enabled = !busy,
                colors = SwitchDefaults.colors(checkedTrackColor = Brand.control),
                modifier = Modifier.semantics { contentDescription = name },
            )
        }
        if (row.enabled) row.why?.let { why ->
            if (app.isWord(why.reason)) Text(
                (if (why.kind == "blocked") "⚠ " else "ⓘ ") + app.t(why.reason),
                style = inter(13.sp, 600, if (why.kind == "blocked") Brand.accentInk else Brand.navy),
            )
        }
        row.updatedAt?.let { ChangedLine(app, it, row.updatedByEmail) }
    }
}

@Composable
private fun ChangedLine(app: AppModel, updatedAt: String, email: String?) {
    Text(
        "${app.t("features.changedBy", "date" to shopDate(updatedAt, app.language))} ${email?.let(::latin) ?: app.t("features.someone")}",
        style = inter(12.sp, 400, Brand.muted),
    )
}

/** The numbers beside the switches, each saved on its own — the web's `SettingsCard`; the box says what the server would refuse. */
@Composable
private fun SettingsCard(title: String, intro: String, rows: List<PlatformSetting>, saved: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var drafts by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var tried by remember { mutableStateOf<Set<String>>(emptySet()) }
    var saving by remember { mutableStateOf<String?>(null) }
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(app.t(title), style = inter(17.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        Text(app.t(intro), style = inter(13.sp, 400, Brand.muted))
        rows.forEach { row ->
            Box(Modifier.padding(vertical = 4.dp).fillMaxWidth().height(1.dp).background(Brand.cardLine))
            val draft = drafts[row.key] ?: row.value
            // Arabic-Indic digits and the Arabic decimal mark read as the server reads them.
            val folded = draft.map { if (it in '٠'..'٩') '0' + (it - '٠') else if (it == '٫') '.' else it }.joinToString("")
            val normalised = row.normalise(folded)
            LabeledField(
                label = app.t(FeatureWords.settingLabel(row.key)),
                value = draft,
                onChange = { drafts = drafts + (row.key to it.take(12)); tried = tried - row.key },
                keyboard = if (row.isDays) KeyboardType.Number else KeyboardType.Decimal,
                ltr = true,
                problem = if (row.key in tried && normalised == null) app.t(if (row.isDays) "settings.badDays" else "settings.badValue") else null,
            )
            Text(
                app.t(if (row.isDays) "settings.rangeDays" else "settings.range", "min" to row.minText, "max" to row.maxText, "default" to row.defaultValue),
                style = inter(12.sp, 400, Brand.muted),
            )
            Text(app.t(FeatureWords.settingHint(row.key)), style = inter(12.sp, 400, Brand.muted))
            row.updatedAt?.let { ChangedLine(app, it, row.updatedByEmail) }
            NavyButton(app.t("admin.save"), enabled = saving == null && normalised != row.value) {
                if (normalised == null) {
                    tried = tried + row.key
                    return@NavyButton
                }
                saving = row.key
                scope.launch {
                    try {
                        app.client.call(FeatureApi.setSetting, FeatureApi.SetSetting(row.key, normalised))
                        app.toast(app.t(if (row.isDays) "settings.savedDays" else "settings.saved"))
                        drafts = drafts - row.key
                        saved()
                    } catch (failure: Throwable) {
                        if (failure is kotlinx.coroutines.CancellationException) throw failure
                        app.toast(app.t(failure.asApiError().sayKey))
                    } finally {
                        saving = null
                    }
                }
            }
        }
    }
}
