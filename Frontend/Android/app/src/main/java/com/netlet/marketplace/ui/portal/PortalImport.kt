package com.netlet.marketplace.ui.portal

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.model.StoreListRow
import com.netlet.marketplace.model.UploadPlan
import com.netlet.marketplace.net.DeskApi
import com.netlet.marketplace.net.PortalApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.shareFile
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** The most rows the preview draws; the rest are counted. */
private const val PREVIEW_ROWS = 50

/**
 * Many products from a spreadsheet — the web's `/admin/import` and the
 * iPhone's `PortalImportView`. The file is read on the phone, every row that
 * would be refused is named with its line, the rows the words could not file
 * go to NetLet AI, and nothing is made until Create; what is made is drafts.
 */
@Composable
fun PortalImport(go: Go, preread: Pair<String, String>? = null) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val actor = app.seller
    val admin = actor?.kind == "admin"
    val rules = app.reference.portal.upload
    var stores by remember { mutableStateOf<List<StoreListRow>>(emptyList()) }
    var store by remember { mutableStateOf<Int?>(null) }
    var plan by remember { mutableStateOf<UploadPlan?>(null) }
    var fileName by remember { mutableStateOf("") }
    var modelFiled by remember { mutableIntStateOf(0) }
    var filing by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    val vendorId = if (admin) store else actor?.ownVendor
    // A file already read — a screen test's, which no system file picker can hand over.
    LaunchedEffect(preread) {
        val (name, text) = preread ?: return@LaunchedEffect
        fileName = name
        plan = UploadPlan.plan(text, rules, app.reference.departments)
    }
    LaunchedEffect(admin) {
        if (admin && stores.isEmpty()) stores = runCatching { app.client.call(PortalApi.storeList, PortalApi.StoreQuery(pageSize = 200)).rows }.getOrDefault(emptyList())
    }
    /*
     * The rows the words could not place go to the model, a batch at a time,
     * and come back as guesses the preview tags like any other. A refusal or
     * nothing back leaves them as they were.
     */
    suspend fun file(read: UploadPlan) {
        if (!app.sellerCan("product.create", actor?.ownVendor)) return
        val unplaced = read.products.filter { it.category == null }
        if (unplaced.isEmpty()) return
        filing = true
        val filed = mutableMapOf<Int, String>()
        try {
            for (batch in unplaced.chunked(rules.categoriseBatch.coerceAtLeast(1))) {
                val rows = batch.map { DeskApi.CategoriseRow(it.line, "${it.title} ${it.description}".take(600)) }
                val reply = runCatching { app.client.call(DeskApi.categoriseImport, DeskApi.CategoriseInput(vendorId, rows)) }.getOrNull()
                if (reply == null || !reply.available) break
                reply.filed.forEach { (line, department) -> line.toIntOrNull()?.let { filed[it] = department } }
            }
        } finally {
            filing = false
        }
        // A file chosen again in the meantime keeps its own reading.
        if (filed.isNotEmpty() && plan == read) {
            plan = read.filing(filed)
            modelFiled = filed.size
        }
    }
    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val chosen = uri?.let { readChosen(context, it) } ?: return@rememberLauncherForActivityResult
        val text = decodeSheet(chosen.bytes)
        if (text == null) {
            app.toast(app.t("admin.saveFailed"))
            return@rememberLauncherForActivityResult
        }
        fileName = chosen.name
        val read = UploadPlan.plan(text, rules, app.reference.departments)
        plan = read
        modelFiled = 0
        scope.launch { file(read) }
    }
    PortalFrame(go, app.t("admin.import"), app.t("admin.importNote")) {
        item(key = "template") {
            OutlineButton(app.t("admin.importTemplate")) {
                if (!shareFile(context, app.t("admin.importTemplate"), "netlet-products.csv", "text/csv", "﻿" + rules.template)) app.toast(app.t("admin.saveFailed"))
            }
        }
        if (admin) item(key = "store") {
            Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(app.t("admin.importStoreTitle"), style = inter(15.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
                val arabic = app.language == Language.AR
                val named = stores.map { it.id to (if (arabic) it.nameAr?.takeIf(String::isNotBlank) ?: it.name else it.name) }
                MenuChoice(named.firstOrNull { it.first == store }?.second ?: app.t("admin.chooseStore"), app.t("admin.importStoreTitle"), named) { store = it }
                Text(app.t("admin.newStoreHint"), style = inter(12.sp, 400, Brand.muted))
            }
        }
        item(key = "file") {
            Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(app.t("admin.importFileTitle"), style = inter(15.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
                Text(app.t("admin.importFileHint"), style = inter(13.sp, 400, Brand.muted))
                NavyButton(app.t("admin.importChoose")) {
                    chooser.launch(arrayOf("text/csv", "text/comma-separated-values", "text/tab-separated-values", "text/plain", "application/csv", "application/vnd.ms-excel"))
                }
                if (fileName.isNotEmpty()) Text(latin(fileName), style = inter(12.sp, 400, Brand.muted))
            }
        }
        plan?.let { read ->
            item(key = "check") {
                CheckCard(read, modelFiled, filing, creating, needsStore = admin && vendorId == null) {
                    val target = vendorId ?: return@CheckCard
                    creating = true
                    scope.launch {
                        try {
                            val done = app.client.call(DeskApi.importProducts, DeskApi.importInput(target, read.products))
                            app.toast(app.t("admin.importDone", "count" to (done.created.takeIf { it > 0 } ?: read.products.size)))
                            go.back()
                        } catch (failure: Throwable) {
                            if (failure is kotlinx.coroutines.CancellationException) throw failure
                            app.toast(saveRefusal(app, failure))
                        } finally {
                            creating = false
                        }
                    }
                }
            }
        }
    }
}

/**
 * A sheet's text: UTF-8 when it is, else the code page an older Excel saves
 * an Arabic sheet in (Windows-1256) — never a guess that turns its letters
 * into question marks.
 */
internal fun decodeSheet(bytes: ByteArray): String? {
    fun strict(charset: Charset): String? = try {
        charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes)).toString()
    } catch (_: CharacterCodingException) {
        null
    }
    return strict(Charsets.UTF_8) ?: runCatching { strict(Charset.forName("windows-1256")) }.getOrNull()
}

/** What was read: how many rows, which were refused and why, what was guessed, and the first rows as drafts-to-be. */
@Composable
private fun CheckCard(plan: UploadPlan, modelFiled: Int, filing: Boolean, creating: Boolean, needsStore: Boolean, create: () -> Unit) {
    val app = LocalApp.current
    val rules = app.reference.portal.upload
    val tooMany = plan.products.size > rules.limit
    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(app.t("admin.importCheckTitle"), style = inter(15.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        Text(app.t("admin.importSummary", "rows" to plan.products.size, "problems" to plan.problems.size), style = inter(13.sp, 400, Brand.body))
        if (plan.guessed > 0) {
            Text(app.t("admin.importGuessed", "count" to plan.guessed), style = inter(13.sp, 500, Brand.navy))
            if (modelFiled > 0) Text(app.t("admin.importModelFiled", "count" to modelFiled), style = inter(13.sp, 500, Brand.navy))
        }
        if (filing) Text(app.t("admin.importFiling"), style = inter(13.sp, 400, Brand.muted))
        if (plan.problems.isNotEmpty()) {
            Text(app.t("admin.importProblems"), style = inter(14.sp, 700, Brand.danger))
            plan.problems.forEach { problem ->
                Text("${app.t("admin.importLine", "line" to problem.line)} · ${app.t(problem.reason)}", style = inter(13.sp, 400, Brand.body))
            }
        }
        if (plan.products.isNotEmpty()) {
            Text(app.t("admin.importPreview"), style = inter(14.sp, 700, Brand.navy))
            plan.products.take(PREVIEW_ROWS).forEach { row -> PreviewRow(app, row) }
            if (plan.products.size > PREVIEW_ROWS) {
                Text(app.t("admin.importMore", "count" to plan.products.size - PREVIEW_ROWS), style = inter(12.sp, 400, Brand.muted))
            }
        }
        if (tooMany) Text(app.t("admin.importTooMany", "limit" to rules.limit), style = inter(13.sp, 600, Brand.danger))
        if (needsStore && plan.products.isNotEmpty()) Text(app.t("admin.importStoreNeeded"), style = inter(13.sp, 500, Brand.accentInk))
        Text(app.t("admin.importDrafts"), style = inter(12.sp, 400, Brand.muted))
        if (app.sellerCan("product.create", app.seller?.ownVendor)) {
            NavyButton(
                app.t("admin.importCreate", "count" to plan.products.size), modifier = Modifier.fillMaxWidth(),
                enabled = !creating && plan.products.isNotEmpty() && !tooMany && !needsStore, onClick = create,
            )
        }
    }
}

@Composable
private fun PreviewRow(app: AppModel, row: UploadPlan.Row) {
    val department = row.category?.let { name -> app.reference.departments.firstOrNull { it.name == name }?.let { app.t(it.label) } ?: "⁨$name⁩" }
        ?: app.t("admin.importNoCategory")
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Text(row.line.toString(), style = inter(12.sp, 400, Brand.muted), modifier = Modifier.width(30.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("⁨${row.title}⁩", style = inter(13.sp, 600, Brand.navy))
                Text(listOfNotNull(department, if (row.categoryGuessed) app.t("admin.importGuessTag") else null).joinToString(" · "), style = inter(12.sp, 400, Brand.muted))
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(latin(row.price), style = inter(13.sp, 600, Brand.navy))
                Text("${app.t("admin.stock")}: ${row.stock}", style = inter(12.sp, 400, Brand.muted))
            }
        }
        HorizontalDivider(color = Brand.cardLine)
    }
}
