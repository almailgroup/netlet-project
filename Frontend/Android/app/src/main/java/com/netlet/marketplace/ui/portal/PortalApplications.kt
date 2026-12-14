package com.netlet.marketplace.ui.portal

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.model.ApplicationDesk
import com.netlet.marketplace.model.ApplicationDocument
import com.netlet.marketplace.model.ApplicationPage
import com.netlet.marketplace.model.CommissionWords
import com.netlet.marketplace.model.FileSize
import com.netlet.marketplace.model.PendingApplication
import com.netlet.marketplace.model.PortalPage
import com.netlet.marketplace.model.UploadPlan
import com.netlet.marketplace.net.ApplicationsApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.shopDate
import com.netlet.marketplace.ui.account.shopDay
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.components.openFile
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Seller applications — the web's `/admin/applications` and the iPhone's
 * `PortalApplicationsView`. Each card is what the applicant gave, their
 * papers to accept or turn down one by one, the rate NetLet sets (the
 * standard one unless somebody changes it), and approving, which waits on
 * every detail and every paper. The desk shows what was sent back or decided
 * too, and searches them all: an applicant who rang about one NetLet turned
 * down was nowhere on a desk of the waiting.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PortalApplications(go: Go, start: PortalPage.Applications) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var view by remember { mutableStateOf(start.view) }
    var search by remember { mutableStateOf(start.query.orEmpty()) }
    var page by remember { mutableStateOf(1) }
    var state by remember { mutableStateOf<LoadState<ApplicationPage>>(LoadState.Loading) }

    suspend fun load() {
        state = try {
            LoadState.Loaded(app.client.call(ApplicationsApi.list, ApplicationsApi.Query(view, search.trim().ifEmpty { null }, page)))
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            if (state is LoadState.Loaded) state else LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(view, page, app.language) { load() }
    LaunchedEffect(search) {
        // A search waits for typing to pause, and starts again at the first page.
        if (state !is LoadState.Loaded) return@LaunchedEffect
        delay(300)
        if (page != 1) page = 1 else load()
    }

    PortalFrame(go, app.t("admin.applications"), app.t("admin.applicationsNote")) {
        item(key = "search") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LabeledField(label = app.t("admin.applicationsSearch"), value = search, onChange = { search = it.take(160) }, keyboard = KeyboardType.Email)
                Text(app.t("admin.applicationsSearchHint"), style = inter(12.sp, 400, Brand.muted))
            }
        }
        item(key = "views") {
            val counts = (state as? LoadState.Loaded)?.data?.counts
            // The choices wrap onto a second line, never scroll sideways: a cut-off chip reads as broken.
            FlowRow(
                Modifier.semantics { contentDescription = app.t("admin.applicationsView") },
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ApplicationDesk.views.forEach { option ->
                    val word = app.t(ApplicationDesk.label(option))
                    val count = counts?.get(option)
                    Chip(if (count == null) word else "$word $count", view == option) {
                        if (view != option) { view = option; page = 1 }
                    }
                }
            }
        }
        when (val current = state) {
            is LoadState.Loaded -> {
                if (current.data.rows.isEmpty()) item(key = "none") {
                    Column(PortalCard.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            app.t(
                                when {
                                    search.isNotBlank() -> "admin.applicationsNoMatch"
                                    view == "submitted" -> "admin.applicationsEmpty"
                                    else -> "admin.applicationsNoneHere"
                                },
                            ),
                            style = inter(15.sp, 500, Brand.body), textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    items(current.data.rows, key = { it.id }) { row -> ApplicationCard(row, go) { scope.launch { load() } } }
                    item(key = "pager") { Pager(current.data.page, current.data.pageSize, current.data.total) { page = it } }
                }
            }
            is LoadState.Failed -> item { LoadFailed(current.error) { scope.launch { load() } } }
            else -> items(3) { Skeleton(Modifier.fillMaxWidth().height(180.dp)) }
        }
    }
}

/** One application: who it is, what they gave, and — while it waits — the papers, the rate and the three answers. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ApplicationCard(row: PendingApplication, go: Go, changed: () -> Unit) {
    val app = LocalApp.current
    val agreement = app.reference.selling.agreementVersion
    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("⁨${row.storeName}⁩", style = inter(16.sp, 700, Brand.navy))
                Text(
                    listOfNotNull(row.applicantEmail?.let(::latin), shopDate(row.createdAt, app.language)).joinToString(" · "),
                    style = inter(12.sp, 400, Brand.muted),
                )
            }
            StatusPill(app.t(ApplicationDesk.label(row.status)), ApplicationDesk.tone(row.status))
        }
        Details(app, row)
        PaperLinks(app, row)
        row.agreementVersion?.let { version ->
            val stale = version != agreement
            Text(
                app.t("admin.applicationAgreed", "version" to shopDay(version, app.language)) + if (stale) " ⚠" else "",
                style = inter(12.sp, if (stale) 600 else 400, if (stale) Brand.of(0xFF8A4B00, 0xFFE9D1A5) else Brand.muted),
            )
        }
        if (row.status == "submitted") Review(row, changed) else Decided(row, go)
    }
}

@Composable
private fun Details(app: AppModel, row: PendingApplication) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Detail(app.t("sell.fieldEmail"), row.contactEmail?.let(::latin))
        Detail(app.t("sell.fieldPhone"), row.contactPhone?.let(::latin))
        Detail(app.t("sell.fieldGovernorate"), row.governorate?.let { id -> app.kuwait.governorates.firstOrNull { it.id == id }?.label(app.language) ?: id })
        Detail(app.t("sell.fieldAddress"), row.addressLine?.let { "⁨$it⁩" })
        Detail(app.t("sell.fieldLicence"), if (row.underPlatformLicence) app.t("admin.underPlatformLicence") else row.licenceNumber?.let(::latin))
        Detail(app.t("sell.fieldIban"), row.payoutIban?.let(::latin))
    }
}

@Composable
private fun Detail(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = inter(12.sp, 600, Brand.muted), modifier = Modifier.width(110.dp))
        Text(value, style = inter(13.sp, 400, Brand.ink), modifier = Modifier.weight(1f))
    }
}

/** Papers given as links before uploads existed — web addresses only. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PaperLinks(app: AppModel, row: PendingApplication) {
    val licence = ApplicationDesk.webAddress(row.licenceDocUrl)
    val identity = ApplicationDesk.webAddress(row.identityDocUrl)
    if (licence == null && identity == null) return
    val uri = LocalUriHandler.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        Text(app.t("admin.applicationDocs"), style = inter(12.sp, 600, Brand.muted))
        licence?.let { OutlineButton(app.t("admin.applicationLicenceDoc")) { runCatching { uri.openUri(it) } } }
        identity?.let { OutlineButton(app.t("admin.applicationIdentityDoc")) { runCatching { uri.openUri(it) } } }
    }
}

/** What became of a decided one, and NetLet's last word to the applicant. */
@Composable
private fun Decided(row: PendingApplication, go: Go) {
    val app = LocalApp.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.tint).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        row.reviewedAt?.let { Text(app.t("admin.applicationReviewedOn", "date" to shopDate(it, app.language)), style = inter(12.sp, 400, Brand.muted)) }
        row.rejectionReason?.takeIf { it.isNotBlank() }?.let { note ->
            Text(app.t("admin.applicationNoteSent"), style = inter(13.sp, 600, Brand.navy))
            Text("“⁨$note⁩”", style = inter(13.sp, 400, Brand.body))
        }
        if (row.status == "approved") row.vendorId?.let { store ->
            // The store's own page is not in the app yet: it opens in the portal once it is.
            val href = "/admin/vendors/$store"
            if (PortalPage.parse(href) != null) OutlineButton(app.t("admin.applicationOpenStore")) { go.portal(href) }
        }
    }
}

/** A waiting one: its papers, the rate, and the three answers, each word to the applicant said under its box. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Review(row: PendingApplication, changed: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val standard = ApplicationDesk.trimmedRate(app.reference.selling.defaultCommission)
    var rate by remember(row.id) { mutableStateOf(standard) }
    var fixed by remember(row.id) { mutableStateOf("") }
    var reason by remember(row.id) { mutableStateOf("") }
    // Reject or Ask for more pressed over an empty reason: said under the box.
    var unsaid by remember(row.id) { mutableStateOf(false) }
    // Approve pressed over a rate the server would refuse: said under its box.
    var triedApprove by remember(row.id) { mutableStateOf(false) }
    var deciding by remember(row.id) { mutableStateOf(false) }
    val missing = row.missing(app.reference.selling.agreementVersion)

    fun decide(done: String, send: suspend () -> Unit) {
        deciding = true
        scope.launch {
            try {
                send()
                app.toast(app.t(done))
                changed()
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
                app.toast(app.t(failure.asApiError().sayKey))
            } finally { deciding = false }
        }
    }

    DocumentReview(row.id, changed)

    // The rate is NetLet's to set here: the standard one unless somebody changes it.
    val rateProblem = if (triedApprove) CommissionWords.percentProblem(rate) else null
    val fixedProblem = if (triedApprove) CommissionWords.fixedProblem(fixed) else null
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.tint).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val proposedFixed = row.proposedCommissionFixed?.let { Money.parse(it) }
        Text(
            when {
                row.proposedCommissionPercent != null ->
                    app.t("admin.applicationProposed", "rate" to ApplicationDesk.trimmedRate(row.proposedCommissionPercent), "standard" to standard)
                proposedFixed != null -> app.t("admin.applicationProposedFixed", "amount" to app.money(proposedFixed), "standard" to standard)
                else -> app.t("admin.applicationNoProposal", "standard" to standard)
            },
            style = inter(13.sp, 600, Brand.navy),
        )
        row.commissionNote?.takeIf { it.isNotBlank() }?.let { Text("“⁨$it⁩”", style = inter(13.sp, 400, Brand.body)) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LabeledField(
                label = app.t("admin.applicationRate"), value = rate, onChange = { rate = it.take(8) },
                keyboard = KeyboardType.Decimal, problem = rateProblem?.let(app::t), ltr = true, modifier = Modifier.weight(1f),
            )
            LabeledField(
                label = app.t("admin.applicationFixed"), value = fixed, onChange = { fixed = it.take(14) },
                keyboard = KeyboardType.Decimal, problem = fixedProblem?.let(app::t), placeholder = "0.000", ltr = true, modifier = Modifier.weight(1f),
            )
        }
        if (row.proposedCommissionPercent != null || row.proposedCommissionFixed != null) {
            OutlineButton(app.t("admin.applicationUseProposed")) {
                if (row.proposedCommissionPercent != null) rate = ApplicationDesk.trimmedRate(row.proposedCommissionPercent)
                else { rate = "0"; fixed = row.proposedCommissionFixed.orEmpty() }
            }
        }
    }
    if (missing.isNotEmpty()) {
        ReviewNotice(app.t("admin.applicationMissing", "fields" to missing.joinToString(if (app.language.isRightToLeft) "، " else ", ") { app.t(it) }), danger = true)
    }
    if (row.documentsWaiting > 0) ReviewNotice(app.t("admin.applicationDocsWaiting", "count" to row.documentsWaiting.toString()), danger = false)
    Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
    LabeledField(
        label = app.t("admin.applicationReason"), value = reason, onChange = { reason = it.take(ApplicationDesk.MAX_NOTE) },
        problem = if (unsaid && reason.isBlank()) app.t("admin.applicationNeedReason") else null,
    )
    // Hands it back for more papers, with the same note: an application short
    // of one document is not a refusal (3.3.1). A row of its own, because three
    // buttons do not fit a phone's width.
    OutlineButton(app.t("admin.applicationAskMore"), Modifier.fillMaxWidth(), enabled = !deciding) {
        if (reason.isBlank()) { unsaid = true; return@OutlineButton }
        decide("admin.applicationAskedMore") { app.client.call(ApplicationsApi.requestMore, ApplicationsApi.MoreNeeded(row.id, reason.trim())) }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        DangerOutline(app.t("admin.applicationReject"), Modifier.weight(1f), enabled = !deciding) {
            if (reason.isBlank()) { unsaid = true; return@DangerOutline }
            decide("admin.applicationRejected") { app.client.call(ApplicationsApi.reject, ApplicationsApi.Rejection(row.id, reason.trim())) }
        }
        // Approving waits on every detail and every paper; the notices above say which.
        NavyButton(app.t("admin.applicationApprove"), Modifier.weight(1f), enabled = !deciding && missing.isEmpty() && row.documentsWaiting == 0) {
            triedApprove = true
            if (CommissionWords.percentProblem(rate) != null || CommissionWords.fixedProblem(fixed) != null) return@NavyButton
            val chosen = UploadPlan.figure(rate.trim()).ifEmpty { null }
            val amount = UploadPlan.figure(fixed.trim()).ifEmpty { null }
            decide("admin.applicationApproved") { app.client.call(ApplicationsApi.approve, ApplicationsApi.approval(row.id, chosen, amount)) }
        }
    }
}

/** An application's papers, newest of each kind, to open, accept or turn down with a reason the applicant reads. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DocumentReview(applicationId: Int, changed: () -> Unit) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rules = app.reference.selling
    var state by remember(applicationId) { mutableStateOf<LoadState<List<ApplicationDocument>>>(LoadState.Loading) }
    var rejecting by remember(applicationId) { mutableStateOf<Int?>(null) }
    var note by remember(applicationId) { mutableStateOf("") }
    var noteUnsaid by remember(applicationId) { mutableStateOf(false) }
    var busy by remember(applicationId) { mutableStateOf(false) }
    var opening by remember(applicationId) { mutableStateOf<Int?>(null) }
    var attaching by remember(applicationId) { mutableStateOf(false) }

    suspend fun load() {
        state = try {
            LoadState.Loaded(app.client.call(ApplicationsApi.documents, ApplicationsApi.ApplicationId(applicationId)))
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            if (state is LoadState.Loaded) state else LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(applicationId) { load() }

    // NetLet's final contract (3.3.1), sent to the applicant to sign and upload.
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val file = withContext(Dispatchers.IO) { readChosen(context, uri) }
            if (file == null) { app.toast(app.t("documents.failed")); return@launch }
            documentProblem(file, rules.maxDocumentBytes, rules.documentTypes)?.let { app.toast(app.t(it)); return@launch }
            attaching = true
            try {
                app.client.postFile("/api/applications/documents", file.type, file.bytes, ApplicationsApi.contractHeaders(applicationId, file.name), "documents.failed", ApplicationDocument.serializer())
                app.toast(app.t("documents.contractAttached"))
                load()
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
                app.toast(app.t(failure.asApiError().sayKey))
            } finally { attaching = false }
        }
    }

    fun decide(document: ApplicationDocument, decision: String) {
        busy = true
        scope.launch {
            try {
                val status = app.client.call(
                    ApplicationsApi.reviewDocument,
                    ApplicationsApi.DocumentDecision(document.id, decision, if (decision == "reject") note.trim() else null),
                )
                app.toast(app.t(if (status == "accepted") "documents.accepted" else "documents.rejected"))
                rejecting = null; note = ""; noteUnsaid = false
                load()
                changed()
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
                app.toast(app.t(failure.asApiError().sayKey))
            } finally { busy = false }
        }
    }

    fun open(document: ApplicationDocument) {
        opening = document.id
        scope.launch {
            try {
                val file = app.client.fetchFile("/api/applications/documents/${document.id}", "documents.failed")
                if (!openFile(context, app.t(ApplicationDesk.documentLabel(document.kind)), document.fileName, file.contentType ?: document.contentType ?: "application/octet-stream", file.bytes)) {
                    app.toast(app.t("documents.failed"))
                }
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
                app.toast(app.t(failure.asApiError().sayKey))
            } finally { opening = null }
        }
    }

    Column(
        Modifier.fillMaxWidth().border(1.dp, Brand.cardLine, RoundedCornerShape(12.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(app.t("documents.title"), style = inter(14.sp, 700, Brand.ink), modifier = Modifier.weight(1f).semantics { heading() })
            val hasContract = (state as? LoadState.Loaded)?.data?.any { it.kind == "contract" } == true
            OutlineButton(app.t(if (hasContract) "documents.replaceContract" else "documents.attachContract"), enabled = !attaching) {
                pick.launch(rules.documentTypes.toTypedArray())
            }
        }
        when (val current = state) {
            is LoadState.Loaded -> {
                val kinds = rules.documentKinds.mapNotNull { kind -> ApplicationDesk.current(kind, current.data)?.let { kind to it } }
                if (kinds.isEmpty()) Text(app.t("documents.noneUploaded"), style = inter(13.sp, 400, Brand.muted))
                kinds.forEachIndexed { index, (kind, entry) ->
                    if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
                    val latest = entry.latest
                    val kindName = app.t(ApplicationDesk.documentLabel(kind))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(kindName, style = inter(13.sp, 700, Brand.navy), modifier = Modifier.weight(1f))
                            StatusPill(
                                app.t(ApplicationDesk.documentStatusKey(latest.status)),
                                when (latest.status) { "accepted" -> "good"; "rejected" -> "danger"; else -> "warning" },
                            )
                        }
                        val (sizeKey, size) = FileSize.key(latest.byteSize)
                        // The file's name on a line of its own, its size under it: beside a size, an Arabic
                        // line pulls the size's digits away from their unit.
                        Column(
                            Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = opening == null) { open(latest) }.semantics { role = Role.Button }
                                .padding(vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                (if (opening == latest.id) "… " else "") + "⁨${latest.fileName}⁩",
                                style = inter(13.sp, 600, Brand.navy), maxLines = 2,
                            )
                            Text(app.t(sizeKey, "size" to size), style = inter(12.sp, 400, Brand.muted))
                        }
                        latest.reviewNote?.takeIf { it.isNotBlank() }?.let {
                            Text(app.t("documents.reviewerNote", "note" to "⁨$it⁩"), style = inter(12.sp, 400, Brand.body))
                        }
                        entry.replacing?.let { older ->
                            Text(
                                "${app.t("documents.replacingAdmin")} ⁨${older.fileName}⁩",
                                style = inter(12.sp, 400, Brand.muted),
                                modifier = Modifier.clickable(enabled = opening == null) { open(older) }.semantics { role = Role.Button }.padding(vertical = 4.dp),
                            )
                        }
                        if (latest.status == "pending") {
                            if (rejecting == latest.id) {
                                LabeledField(
                                    label = app.t("documents.rejectReason"), value = note, onChange = { note = it.take(ApplicationDesk.MAX_NOTE) },
                                    problem = if (noteUnsaid && note.isBlank()) app.t("documents.needReason") else null,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    DangerOutline(app.t("documents.reject"), enabled = !busy) {
                                        if (note.isBlank()) { noteUnsaid = true; return@DangerOutline }
                                        decide(latest, "reject")
                                    }
                                    OutlineButton(app.t("documents.keep")) { rejecting = null; note = ""; noteUnsaid = false }
                                }
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    NavyButton(
                                        app.t("documents.accept"),
                                        Modifier.semantics { contentDescription = "${app.t("documents.accept")}: $kindName" },
                                        enabled = !busy,
                                    ) { decide(latest, "accept") }
                                    DangerOutline(
                                        app.t("documents.reject"),
                                        Modifier.semantics { contentDescription = "${app.t("documents.reject")}: $kindName" },
                                        enabled = !busy,
                                    ) { rejecting = latest.id; note = ""; noteUnsaid = false }
                                }
                            }
                        }
                    }
                }
            }
            is LoadState.Failed -> LoadFailed(current.error) { scope.launch { load() } }
            else -> Skeleton(Modifier.fillMaxWidth().height(60.dp))
        }
    }
}

/** A turning-down press: the outline button's shape in the refusal red, so it is never mistaken for the safe answer. */
@Composable
private fun DangerOutline(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(50)).background(Brand.surface)
            .border(1.dp, Brand.danger.copy(alpha = if (enabled) 0.5f else 0.2f), RoundedCornerShape(50))
            .clickable(enabled = enabled, onClick = onClick).semantics { role = Role.Button }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = inter(14.sp, 600, if (enabled) Brand.danger else Brand.muted), textAlign = TextAlign.Center, maxLines = 1)
    }
}

@Composable
private fun ReviewNotice(text: String, danger: Boolean) {
    Text(
        text, style = inter(13.sp, 500, if (danger) Brand.danger else Brand.warningInk),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (danger) Brand.dangerWash else Brand.warningWash).padding(10.dp),
    )
}
