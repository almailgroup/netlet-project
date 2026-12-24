package com.netlet.marketplace.ui.account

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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.core.PhotoPrep
import com.netlet.marketplace.model.ApplicationDesk
import com.netlet.marketplace.model.ApplicationDocument
import com.netlet.marketplace.model.ApplicationForm
import com.netlet.marketplace.model.ApplicationRules
import com.netlet.marketplace.model.FileSize
import com.netlet.marketplace.model.StoreApplication
import com.netlet.marketplace.net.ApplicationsApi
import com.netlet.marketplace.ui.rememberOwnState
import com.netlet.marketplace.ui.rememberOwn
import com.netlet.marketplace.ui.Answer
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.TAB_BAR_ROOM
import com.netlet.marketplace.ui.BackChevron
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.components.TickRow
import com.netlet.marketplace.ui.components.openFile
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.portal.ChosenFile
import com.netlet.marketplace.ui.portal.documentProblem
import com.netlet.marketplace.ui.portal.readChosen
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Opening a store — the web's `/sell`, the iPhone's `SellView`: the store's
 * details, its papers and their uploads, the standard commission with room to
 * propose a lower one, and the seller agreement. Saved as a draft at any
 * point; sent for review only once nothing an administrator needs is missing.
 * Signed out, it is the way to sign in first.
 */
@Composable
fun SellScreen(go: Go) {
    val app = LocalApp.current
    Column(
        Modifier.fillMaxSize().background(Brand.ground).verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = TAB_BAR_ROOM),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.statusBarsPadding().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            BackChevron { go.back() }
            Spacer(Modifier.width(12.dp))
            Text(app.t("sell.title"), style = inter(22.sp, 700, Brand.ink), modifier = Modifier.weight(1f).semantics { heading() })
        }
        Text(app.t("sell.note"), style = inter(15.sp, 400, Brand.body, lineHeight = 22.sp))
        if (app.session.user == null) {
            Column(Card, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(app.t("sell.signInFirst"), style = inter(14.sp, 400, Brand.body))
                NavyButton(app.t("sell.signIn"), Modifier.fillMaxWidth()) { go.tab(com.netlet.marketplace.ui.Tab.PROFILE) }
            }
        } else {
            Application(go)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Application(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val rules = app.reference.selling
    val standard = ApplicationDesk.trimmedRate(rules.defaultCommission)
    val stateAnswer = rememberOwn("SellScreen.state") { Answer<StoreApplication?>() }
    val state by stateAnswer
    // What is typed is kept while the agreement is read: the page's own link to it emptied every box.
    var form by rememberOwnState("SellScreen.form") { ApplicationForm() }
    var filled by rememberOwnState("SellScreen.filled") { false }
    var documents by rememberOwnState<List<ApplicationDocument>>("SellScreen.documents") { emptyList() }
    /** The papers already sent could not be read: never every paper offering "Upload" as though nothing had been sent. */
    var documentsUnread by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    /** Save or Send pressed: the name and the email's problems are said under their boxes from then on. */
    var tried by remember { mutableStateOf(false) }

    suspend fun readDocuments() {
        try {
            documents = app.client.call(ApplicationsApi.myDocuments)
            documentsUnread = false
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            if (documents.isEmpty()) documentsUnread = true
        }
    }

    /** `refill` after a save, when what NetLet holds is what the boxes say; on coming back, what was typed stands. */
    suspend fun load(refill: Boolean = false) {
        stateAnswer.ask {
            app.client.call(ApplicationsApi.mine).also { row ->
                if (row != null && (refill || !filled)) form = ApplicationForm.of(row, rules.agreementVersion)
                filled = true
            }
        }
        val answered = state as? LoadState.Loaded ?: return
        if (answered.data != null) readDocuments() else { documents = emptyList(); documentsUnread = false }
    }
    LaunchedEffect(app.session.user?.id) { load() }

    when (val current = state) {
        is LoadState.Failed -> { LoadFailed(current.error) { scope.launch { load() } }; return }
        is LoadState.Loaded -> Unit
        else -> { repeat(3) { Skeleton(Modifier.fillMaxWidth().height(160.dp)) }; return }
    }
    val row = (state as LoadState.Loaded).data
    val status = row?.status
    val editable = ApplicationRules.editable(status)
    val named = form.storeName.isNotBlank()
    val emailProblem = com.netlet.marketplace.model.StoreRules.optionalEmailProblem(form.contactEmail)
    val missing = ApplicationRules.missing(form)
    val proposal = ApplicationRules.formProblem(form, standard)
    val linksOk = !ApplicationRules.badLink(form.licenceDocUrl) && !ApplicationRules.badLink(form.identityDocUrl)

    fun send(submit: Boolean) {
        tried = true
        if (!named || emailProblem != null) return
        saving = true
        scope.launch {
            try {
                app.client.call(ApplicationsApi.save, ApplicationsApi.input(form, rules.agreementVersion))
                if (submit) app.client.call(ApplicationsApi.submit)
                app.toast(app.t(if (submit) "sell.submitted" else "sell.saved"))
                load(refill = true)
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
                app.toast(app.t(failure.asApiError().sayKey))
            } finally { saving = false }
        }
    }

    StatusCard(status, row?.rejectionReason, go)

    Section(app.t("sell.aboutStore")) {
        LabeledField(app.t("sell.fieldStoreName"), form.storeName, { form = form.copy(storeName = it) }, problem = if (tried && !named) app.t("sell.needStoreName") else null, enabled = editable)
        LabeledField(app.t("sell.fieldStoreNameAr"), form.storeNameAr, { form = form.copy(storeNameAr = it) }, enabled = editable)
        LabeledField(app.t("sell.fieldEmail"), form.contactEmail, { form = form.copy(contactEmail = it) }, keyboard = KeyboardType.Email, problem = if (tried) emailProblem?.let { app.t(it) } else null, ltr = true, enabled = editable)
        LabeledField(app.t("sell.fieldPhone"), form.contactPhone, { form = form.copy(contactPhone = it) }, keyboard = KeyboardType.Phone, placeholder = "+965", ltr = true, enabled = editable)
        Text(app.t("sell.fieldGovernorate"), style = inter(14.sp, 600, Brand.ink))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (zone in app.kuwait.governorates) Chip(zone.label(app.language), form.governorate == zone.id) {
                if (editable) form = form.copy(governorate = zone.id)
            }
        }
        LabeledField(app.t("sell.fieldAddress"), form.addressLine, { form = form.copy(addressLine = it) }, enabled = editable)
    }

    Section(app.t("sell.papers")) {
        TickRow(app.t("sell.underPlatformLicence"), form.underPlatformLicence) { if (editable) form = form.copy(underPlatformLicence = it) }
        if (!form.underPlatformLicence) {
            LabeledField(app.t("sell.fieldLicence"), form.licenceNumber, { form = form.copy(licenceNumber = it) }, ltr = true, enabled = editable)
        }
        LabeledField(app.t("sell.fieldIban"), form.payoutIban, { form = form.copy(payoutIban = it) }, ltr = true, enabled = editable)
        // The link boxes are only for an application that gave links before uploads existed.
        if (!row?.licenceDocUrl.isNullOrEmpty()) {
            LabeledField(app.t("sell.fieldLicenceDoc"), form.licenceDocUrl, { form = form.copy(licenceDocUrl = it) }, keyboard = KeyboardType.Uri, placeholder = "https://",
                problem = if (ApplicationRules.badLink(form.licenceDocUrl)) app.t("sell.badLink") else null, ltr = true, enabled = editable)
        }
        if (!row?.identityDocUrl.isNullOrEmpty()) {
            LabeledField(app.t("sell.fieldIdentityDoc"), form.identityDocUrl, { form = form.copy(identityDocUrl = it) }, keyboard = KeyboardType.Uri, placeholder = "https://",
                problem = if (ApplicationRules.badLink(form.identityDocUrl)) app.t("sell.badLink") else null, ltr = true, enabled = editable)
        }
    }

    Section(app.t("documents.title")) {
        Text(app.t("documents.note"), style = inter(13.sp, 400, Brand.muted))
        when {
            row == null -> Text(app.t("documents.saveFirst"), style = inter(13.sp, 400, Brand.body))
            documentsUnread -> {
                Text(app.t("account.sectionFailed"), style = inter(13.sp, 400, Brand.body))
                OutlineButton(app.t("home.refreshCatalog")) { scope.launch { readDocuments() } }
            }
            // The papers applied with; the contract and its signed copy come after (3.3.1).
            else -> for (kind in rules.documentKinds.filter { it != "contract" && it != "signed_contract" }) {
                PaperRow(kind, documents, mayUpload = editable, editable = editable) { scope.launch { readDocuments() } }
            }
        }
    }

    Section(app.t("sell.commission")) {
        Text(app.t("sell.commissionStandard", "rate" to standard), style = inter(14.sp, 400, Brand.body))
        TickRow(app.t("sell.commissionPropose"), form.proposing) { if (editable) form = form.copy(proposing = it) }
        if (form.proposing) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(app.t("sell.commissionKindPercent"), !form.proposingFixed) { if (editable) form = form.copy(proposingFixed = false) }
                Chip(app.t("sell.commissionKindFixed"), form.proposingFixed) { if (editable) form = form.copy(proposingFixed = true) }
            }
            if (form.proposingFixed) {
                LabeledField(app.t("sell.commissionFixed"), form.proposedFixed, { form = form.copy(proposedFixed = it) }, keyboard = KeyboardType.Decimal, placeholder = "0.000", ltr = true, enabled = editable)
            } else {
                LabeledField(app.t("sell.commissionRate"), form.proposedCommission, { form = form.copy(proposedCommission = it) }, keyboard = KeyboardType.Decimal, ltr = true, enabled = editable)
            }
            LabeledField(app.t("sell.commissionWhy"), form.commissionNote, { form = form.copy(commissionNote = it) }, enabled = editable)
            proposal?.let { Text(app.t(it, "rate" to standard), style = inter(13.sp, 500, Brand.danger)) }
            Text(app.t("sell.commissionDecided"), style = inter(12.sp, 400, Brand.muted))
        }
    }

    Section(app.t("sell.agreement")) {
        Text(app.t("sell.agreementNote"), style = inter(13.sp, 400, Brand.body))
        OnwardRow(app.t("sell.readAgreement")) { go.legal("sellers") }
        TickRow(app.t("sell.agreementAccept", "version" to shopDay(rules.agreementVersion, app.language)), form.agreed) { if (editable) form = form.copy(agreed = it) }
    }

    // Outside what stops the papers changing once NetLet has the application:
    // the signed contract is the one paper sent back then.
    ApplicationDesk.current("contract", documents)?.latest?.let { contract ->
        Section(app.t("documents.contractTitle")) {
            Text(app.t("documents.contractNote"), style = inter(13.sp, 400, Brand.muted))
            OpenPaper(contract)
            PaperRow(
                "signed_contract", documents,
                mayUpload = ApplicationDesk.current("signed_contract", documents)?.latest?.status != "accepted",
                editable = editable,
            ) { scope.launch { readDocuments() } }
        }
    }

    if (editable) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (missing.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(app.t("sell.stillNeeded"), style = inter(13.sp, 700, Brand.ink))
                    for (key in missing) Text("· ${app.t(key)}", style = inter(13.sp, 400, Brand.body))
                }
            }
            OutlineButton(app.t("sell.save"), Modifier.fillMaxWidth(), enabled = linksOk && !saving) { send(submit = false) }
            NavyButton(app.t("sell.submit"), Modifier.fillMaxWidth(), enabled = missing.isEmpty() && linksOk && !saving && proposal == null) { send(submit = true) }
        }
    }
}

/** Where the application stands, and what to do about it. */
@Composable
private fun StatusCard(status: String?, note: String?, go: Go) {
    val app = LocalApp.current
    when (status) {
        "submitted" -> Text(app.t("sell.waiting"), style = inter(14.sp, 600, Brand.navy), modifier = Card)
        "approved" -> Column(Card, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(app.t("sell.approved"), style = inter(14.sp, 600, Brand.success))
            NavyButton(app.t("sell.openPortal"), Modifier.fillMaxWidth()) { go.portal() }
        }
        "rejected" -> Text(note?.takeIf { it.isNotBlank() } ?: app.t("sell.rejected"), style = inter(14.sp, 600, Brand.danger), modifier = Card)
        // NetLet's note, in the reviewer's words, and what to do about it.
        "more_needed" -> Column(Card, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(app.t("sell.moreNeeded"), style = inter(14.sp, 600, Brand.accentInk))
            note?.takeIf { it.isNotBlank() }?.let { Text("⁨$it⁩", style = inter(14.sp, 400, Brand.ink)) }
            Text(app.t("sell.moreNeededHint"), style = inter(13.sp, 400, Brand.body))
        }
        else -> Unit
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(Card, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = inter(17.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        content()
    }
}

/**
 * One kind of paper: what it is, the file uploaded and the reviewer's answer,
 * and a file from the phone to upload or replace; one nobody has accepted
 * can be taken off, which asks first.
 */
@Composable
private fun PaperRow(kind: String, documents: List<ApplicationDocument>, mayUpload: Boolean, editable: Boolean, changed: () -> Unit) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rules = app.reference.selling
    val entry = ApplicationDesk.current(kind, documents)
    val label = app.t(ApplicationDesk.documentLabel(kind))
    var uploading by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<ApplicationDocument?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val read = withContext(Dispatchers.IO) { readChosen(context, uri) }
            if (read == null) { app.toast(app.t("documents.failed")); return@launch }
            // A photo too large to send is shrunk as every photo from the phone is.
            val file = if (read.type.startsWith("image/") && read.bytes.size > rules.maxDocumentBytes) {
                runCatching { withContext(Dispatchers.Default) { PhotoPrep.jpeg(read.bytes, app.reference.rules.media) } }.getOrNull()
                    ?.let { ChosenFile(read.name.substringBeforeLast('.') + ".jpg", "image/jpeg", it) } ?: read
            } else read
            documentProblem(file, rules.maxDocumentBytes, rules.documentTypes)?.let { app.toast(app.t(it)); return@launch }
            uploading = true
            try {
                app.client.postFile("/api/applications/documents", file.type, file.bytes, ApplicationsApi.applicantHeaders(kind, file.name), "documents.failed", ApplicationDocument.serializer())
                app.toast(app.t("documents.uploaded"))
                changed()
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
                app.toast(app.t(failure.asApiError().sayKey))
            } finally { uploading = false }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(label, style = inter(14.sp, 700, Brand.ink))
                Text(app.t(hintKey(kind)), style = inter(12.sp, 400, Brand.muted))
            }
            entry?.latest?.let { latest ->
                val accepted = latest.status == "accepted"
                val rejected = latest.status == "rejected"
                Text(
                    app.t(ApplicationDesk.documentStatusKey(latest.status)),
                    style = inter(11.sp, 700, if (accepted) Brand.success else if (rejected) Brand.danger else Brand.navy),
                    modifier = Modifier.padding(start = 8.dp).clip(RoundedCornerShape(50)).background(if (accepted) Brand.successFill else Brand.tint).padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
        entry?.latest?.let { latest ->
            val (sizeKey, size) = FileSize.key(latest.byteSize)
            // The file's name has a line of its own: beside the size, a Latin name pulled the size's digits from its unit on the Arabic page.
            Text("⁨${latest.fileName}⁩", style = inter(12.sp, 400, Brand.body))
            Text(app.t(sizeKey, "size" to size), style = inter(12.sp, 400, Brand.muted))
            if (latest.status == "rejected") latest.reviewNote?.let { Text(app.t("documents.reviewerNote", "note" to "⁨$it⁩"), style = inter(12.sp, 400, Brand.danger)) }
            entry.replacing?.let { Text(app.t("documents.replacing", "name" to "⁨${it.fileName}⁩"), style = inter(12.sp, 400, Brand.muted)) }
        }
        if (mayUpload) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val word = app.t(if (entry == null) "documents.upload" else "documents.replace")
                Text(
                    word,
                    style = inter(13.sp, 700, Brand.navy),
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Brand.tint)
                        .alpha(if (uploading) 0.55f else 1f)
                        .clickable(enabled = !uploading) { pick.launch(rules.documentTypes.toTypedArray()) }
                        .semantics { role = Role.Button; contentDescription = "$word: $label" }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
                entry?.latest?.takeIf { it.status != "accepted" && editable }?.let { latest ->
                    Text(
                        app.t("documents.remove"),
                        style = inter(13.sp, 700, Brand.danger),
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { removing = latest }
                            .semantics { role = Role.Button }.padding(horizontal = 8.dp, vertical = 10.dp),
                    )
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
    }
    removing?.let { document ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(app.t("remove.documentTitle"), style = inter(18.sp, 700, Brand.ink)) },
            text = { Text(app.t("remove.documentBody", "name" to "⁨$label⁩"), style = inter(15.sp, 400, Brand.body)) },
            confirmButton = {
                TextButton({
                    removing = null
                    scope.launch {
                        try {
                            app.client.call(ApplicationsApi.removeDocument, ApplicationsApi.RowId(document.id))
                            app.toast(app.t("documents.removed"))
                            changed()
                        } catch (failure: Throwable) {
                            if (failure is CancellationException) throw failure
                            app.toast(app.t(failure.asApiError().sayKey))
                        }
                    }
                }) { Text(app.t("documents.remove"), style = inter(15.sp, 600, Brand.danger)) }
            },
            dismissButton = { TextButton({ removing = null }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
            containerColor = Brand.surface,
        )
    }
}

/** NetLet's contract: its name, opened in whatever the phone reads it with. */
@Composable
private fun OpenPaper(document: ApplicationDocument) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var opening by remember { mutableStateOf(false) }
    Text(
        "⁨${document.fileName}⁩",
        style = inter(13.sp, 600, Brand.navy),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).border(1.dp, Brand.cardLine, RoundedCornerShape(12.dp))
            .clickable(enabled = !opening) {
                opening = true
                scope.launch {
                    try {
                        val file = app.client.fetchFile("/api/applications/documents/${document.id}", "documents.failed")
                        if (!openFile(context, app.t(ApplicationDesk.documentLabel(document.kind)), document.fileName, file.contentType ?: document.contentType ?: "application/octet-stream", file.bytes)) {
                            app.toast(app.t("documents.failed"))
                        }
                    } catch (failure: Throwable) {
                        if (failure is CancellationException) throw failure
                        app.toast(app.t(failure.asApiError().sayKey))
                    } finally { opening = false }
                }
            }
            .semantics { role = Role.Button }.padding(14.dp),
    )
}

/** A paper kind's hint, the iPhone's `DocumentWords.hint`. */
private fun hintKey(kind: String): String = when (kind) {
    "trade_licence" -> "documents.hintTradeLicence"
    "signatory_id" -> "documents.hintSignatoryId"
    "iban_letter" -> "documents.hintIbanLetter"
    "authorisation" -> "documents.hintAuthorisation"
    "contract" -> "documents.hintContract"
    "signed_contract" -> "documents.hintSignedContract"
    else -> "documents.hintOther"
}
