package com.netlet.marketplace.ui.portal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.AuditEntry
import com.netlet.marketplace.model.AuditWords
import com.netlet.marketplace.model.StoreListRow
import com.netlet.marketplace.model.TeamWords
import com.netlet.marketplace.net.AuditApi
import com.netlet.marketplace.net.PortalApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.shopDateTime
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The audit trail — the web's `/admin/audit` and the iPhone's
 * `PortalAuditView`: every sensitive act, a page at a time with how many
 * there are, narrowed on the server by the kind of act, the store and words
 * in who did it or what it was done to; or what the sellers changed that
 * this administrator has not read, with Mark as read. Each row says the act,
 * what it was done to, the change in the page's words, who did it with the
 * rank they held, and who authorised them.
 */
@Composable
fun PortalAudit(go: Go, vendorId: Int?) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var sellersOnly by remember { mutableStateOf(false) }
    var area by remember { mutableStateOf<String?>(null) }
    var store by remember { mutableStateOf(vendorId) }
    var search by remember { mutableStateOf("") }
    var page by remember { mutableStateOf(1) }
    var state by remember { mutableStateOf<LoadState<List<AuditEntry>>>(LoadState.Loading) }
    var paging by remember { mutableStateOf<Triple<Int, Int, Int>?>(null) }
    var unseen by remember { mutableStateOf<Int?>(null) }
    var stores by remember { mutableStateOf<List<StoreListRow>>(emptyList()) }
    var marking by remember { mutableStateOf(false) }
    val seesStores = app.sellerCan("stores.view", null)
    val narrowed = area != null || store != null || search.isNotBlank()

    suspend fun load() {
        state = try {
            val changes = app.client.call(AuditApi.sellerChanges, AuditApi.Limit(100))
            unseen = changes.unseen
            if (sellersOnly) {
                LoadState.Loaded(changes.rows)
            } else {
                val answer = app.client.call(AuditApi.page, AuditApi.Query(area, store, search.trim().ifEmpty { null }, page))
                paging = Triple(answer.page, answer.pageSize, answer.total)
                LoadState.Loaded(answer.rows)
            }
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (state is LoadState.Loaded) state else LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(sellersOnly, area, store, page, app.language) { load() }
    LaunchedEffect(search) {
        // A search waits for typing to pause, and starts again at the first page.
        if (state !is LoadState.Loaded) return@LaunchedEffect
        delay(300)
        if (page != 1) page = 1 else load()
    }
    LaunchedEffect(seesStores) {
        if (seesStores && stores.isEmpty()) stores = try {
            app.client.call(PortalApi.storeList, PortalApi.StoreQuery(pageSize = 200)).rows
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            emptyList()
        }
    }

    PortalFrame(go, app.t("admin.audit"), app.t("admin.auditNote")) {
        item(key = "views") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(app.t("admin.auditEverything"), !sellersOnly) { sellersOnly = false }
                val count = unseen ?: 0
                Chip(if (count > 0) "${app.t("admin.sellerChanges")} ($count)" else app.t("admin.sellerChanges"), sellersOnly) { sellersOnly = true }
            }
        }
        unseen?.let { count ->
            item(key = "unseen") {
                if (count > 0) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(app.t("admin.auditUnseen", "count" to count), style = inter(14.sp, 600, Brand.accentInk), modifier = Modifier.weight(1f))
                    OutlineButton(app.t("admin.auditMarkSeen"), enabled = !marking) {
                        marking = true
                        scope.launch {
                            try {
                                app.client.call(AuditApi.markSeen)
                                load()
                            } catch (failure: Throwable) {
                                if (failure is kotlinx.coroutines.CancellationException) throw failure
                                app.toast(app.t("admin.saveFailed"))
                            } finally {
                                marking = false
                            }
                        }
                    }
                } else Text(app.t("admin.auditAllRead"), style = inter(13.sp, 400, Brand.muted))
            }
        }
        if (!sellersOnly) item(key = "filters") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LabeledField(label = app.t("admin.auditSearch"), value = search, onChange = { search = it.take(160) })
                Text(app.t("admin.auditSearchHint"), style = inter(13.sp, 400, Brand.muted))
                val areas = app.reference.portal.auditAreas
                MenuChoice(
                    shown = area?.let { app.t("admin.auditArea.$it") } ?: app.t("admin.auditAreaAll"),
                    label = app.t("admin.auditAreaLabel"),
                    options = listOf<Pair<String?, String>>(null to app.t("admin.auditAreaAll")) + areas.map { it to app.t("admin.auditArea.$it") },
                ) { area = it; page = 1 }
                if (seesStores && stores.size > 1) MenuChoice(
                    shown = store?.let { id -> stores.firstOrNull { it.id == id }?.let { storeName(app, it) } } ?: app.t("admin.statusAllStores"),
                    label = app.t("admin.filterStore"),
                    options = listOf<Pair<Int?, String>>(null to app.t("admin.statusAllStores")) + stores.map { it.id to storeName(app, it) },
                ) { store = it; page = 1 }
            }
        }
        when (val current = state) {
            is LoadState.Loaded -> {
                if (current.data.isEmpty()) item(key = "none") {
                    Column(PortalCard.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(app.t(if (narrowed && !sellersOnly) "admin.auditNoMatch" else "admin.noAudit"), style = inter(15.sp, 500, Brand.body))
                    }
                } else {
                    items(current.data, key = { it.id }) { entry -> AuditRow(entry) }
                    if (!sellersOnly) paging?.let { (number, size, total) ->
                        item(key = "pager") { Pager(number, size, total) { page = it } }
                    }
                }
            }
            is LoadState.Failed -> item { LoadFailed(current.error) { scope.launch { load() } } }
            else -> items(4) { Skeleton(Modifier.fillMaxWidth().height(96.dp)) }
        }
    }
}

private fun storeName(app: AppModel, row: StoreListRow): String =
    if (app.language.isRightToLeft) row.nameAr?.takeIf { it.isNotBlank() } ?: row.name else row.name

@Composable
private fun AuditRow(entry: AuditEntry) {
    val app = LocalApp.current
    // The act's own words when the dictionary has them, its name otherwise.
    val action = "action.${entry.action}".let { key -> if (app.isWord(key)) app.t(key) else entry.action }
    Column(PortalCard.padding(14.dp).semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(action, style = inter(15.sp, 700, Brand.navy))
                entry.subjectLabel?.takeIf { it.isNotBlank() }?.let { Text("⁨$it⁩", style = inter(14.sp, 400, Brand.ink), maxLines = 2) }
            }
            Text(shopDateTime(entry.createdAt, app.language), style = inter(12.sp, 400, Brand.muted))
        }
        entry.change?.let { (field, was, now) ->
            Text(
                changeLine(app, entry, field, was, now),
                style = inter(13.sp, 400, Brand.ink),
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Brand.well).padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
        Text(
            if (entry.automatic || entry.actorEmail == null) app.t("admin.auditAutomatic") else app.t("admin.auditBy", "name" to latin(entry.actorEmail)),
            style = inter(13.sp, 400, Brand.body),
        )
        val role = entry.actorRole
        val authorised = entry.authorisedByEmail
        if (role != null || authorised != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            role?.let { StatusPill(app.t(if (it == "admin") "admin.roleAdmin" else TeamWords.role(it)), "neutral") }
            authorised?.let { Text(app.t("admin.auditAuthorisedBy", "name" to latin(it)), style = inter(12.sp, 400, Brand.muted)) }
        }
    }
}

/**
 * "Draft → Live", each value isolated so a Latin figure keeps its order inside
 * an Arabic line, the line marked with the page's direction and the arrow
 * pointing the way the page reads — the iPhone's `changeLine`.
 */
internal fun changeLine(app: AppModel, entry: AuditEntry, field: String, was: kotlinx.serialization.json.JsonElement?, now: kotlinx.serialization.json.JsonElement?): String {
    val arabic = app.language.isRightToLeft
    fun shown(value: kotlinx.serialization.json.JsonElement?) =
        AuditWords.shown(field, value, entry.action, entry.subjectType, app.language, { app.isWord(it) }, { app.t(it) })
    return "${if (arabic) "‏" else "‎"}⁨${shown(was)}⁩ ${if (arabic) "←" else "→"} ⁨${shown(now)}⁩"
}
