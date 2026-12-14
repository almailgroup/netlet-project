package com.netlet.marketplace.ui.portal

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.core.PhotoPrep
import com.netlet.marketplace.model.FileSize
import com.netlet.marketplace.model.StoreDocument
import com.netlet.marketplace.model.StoreDocumentList
import com.netlet.marketplace.net.DeskApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.shopDate
import com.netlet.marketplace.ui.account.shopDay
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.components.openFile
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A store's own documents, for its owner — the web's `/admin/store-documents`
 * and the iPhone's `PortalStoreDocumentsView`. An administrator belongs to no
 * store: each store's documents are a section of its own page, which is what
 * this says.
 */
@Composable
fun PortalStoreDocuments(go: Go) {
    val app = LocalApp.current
    val actor = app.seller
    val vendorId = actor?.ownVendor
    PortalFrame(go, app.t("storeDocs.title"), if (vendorId == null) null else app.t("storeDocs.noteStore")) {
        if (actor != null && vendorId == null) {
            item(key = "elsewhere") { Text(app.t("storeDocs.adminNote"), style = inter(14.sp, 400, Brand.body), modifier = PortalCard.padding(14.dp)) }
            return@PortalFrame
        }
        vendorId?.let { store -> item(key = "documents") { StoreDocumentsCard(store, netletView = false) } }
    }
}

/** A file chosen to go up: its name, what it is, and its bytes. */
internal class ChosenFile(val name: String, val type: String, val bytes: ByteArray)

/**
 * A store's documents — on the store's own page for its owner, and as a
 * section of a store's page for NetLet. The papers kept with the store, each
 * with what it is, when it was added and by whom and where its last day
 * stands; a press opens one, and the form under them adds one. **The server
 * decides every button**: a row says whether this person may remove it, and
 * the list whether they are NetLet, who may also keep a file from the store.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StoreDocumentsCard(vendorId: Int, netletView: Boolean) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rules = app.reference.selling
    var state by remember { mutableStateOf<LoadState<StoreDocumentList>>(LoadState.Loading) }
    var removing by remember { mutableStateOf<StoreDocument?>(null) }
    var opening by remember { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }
    // The form.
    var kind by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var expiresOn by remember { mutableStateOf<String?>(null) }
    var choosingDay by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf<ChosenFile?>(null) }
    var onlyNetLet by remember { mutableStateOf(false) }
    var tried by remember { mutableStateOf(false) }
    var fileProblem by remember { mutableStateOf<String?>(null) }
    suspend fun load() {
        state = try {
            LoadState.Loaded(app.client.call(DeskApi.storeDocuments, DeskApi.StoreDocumentScope(vendorId)))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (state is LoadState.Loaded) state else LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(vendorId) { load() }
    // The shared rule, asked before a file is kept for sending: its size and its type.
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val read = withContext(Dispatchers.IO) { readChosen(context, uri) }
            if (read == null) {
                chosen = null; fileProblem = "documents.failed"; return@launch
            }
            // A photo too large to send is shrunk as every photo from the phone is.
            val file = if (read.type.startsWith("image/") && read.bytes.size > rules.maxDocumentBytes) {
                runCatching { withContext(Dispatchers.Default) { PhotoPrep.jpeg(read.bytes, app.reference.rules.media) } }.getOrNull()
                    ?.let { ChosenFile(read.name.substringBeforeLast('.') + ".jpg", "image/jpeg", it) } ?: read
            } else read
            fileProblem = documentProblem(file, rules.maxDocumentBytes, rules.documentTypes)
            chosen = if (fileProblem == null) file else null
        }
    }
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (netletView) {
            Text(app.t("storeDocs.title"), style = inter(16.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
            Text(app.t("storeDocs.noteAdmin"), style = inter(13.sp, 400, Brand.muted))
        }
        when (val current = state) {
            is LoadState.Loaded -> {
                val list = current.data
                if (!list.ready) {
                    DocNotice(app.t("storeDocs.unavailable"))
                } else {
                    if (list.documents.any { it.needsAttention }) DocNotice(app.t("storeDocs.attention"), warning = true)
                    if (list.documents.isEmpty()) Text(app.t("storeDocs.none"), style = inter(13.sp, 400, Brand.muted))
                    list.documents.forEachIndexed { index, document ->
                        if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
                        DocumentRow(document, rules.storeDocuments.label(document.kind), opening == document.id, busy,
                            open = {
                                opening = document.id
                                scope.launch {
                                    try {
                                        val file = app.client.fetchFile("/api/vendors/documents/${document.id}", "documents.failed")
                                        if (!openFile(context, app.t("storeDocs.download"), document.fileName, file.contentType ?: document.contentType, file.bytes)) {
                                            app.toast(app.t("documents.failed"))
                                        }
                                    } catch (failure: Throwable) {
                                        if (failure is kotlinx.coroutines.CancellationException) throw failure
                                        app.toast(app.t(failure.asApiError().sayKey))
                                    } finally { opening = null }
                                }
                            },
                            remove = { removing = document },
                        )
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
                    if (list.room <= 0) {
                        DocNotice(app.t("storeDocs.tooManyFiles"))
                    } else {
                        // What kind of paper, a name, its last day, the file and — for NetLet — whether the store sees it.
                        Text(app.t("storeDocs.add"), style = inter(14.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(app.t("storeDocs.kind"), style = inter(14.sp, 600, Brand.ink))
                            val kinds = rules.storeDocuments.kinds.map { it.kind to app.t(it.label) }
                            MenuChoice(kinds.firstOrNull { it.first == kind }?.second ?: app.t("storeDocs.kindPlaceholder"), app.t("storeDocs.kind"), kinds) { kind = it }
                            if (tried && kind.isEmpty()) Text(app.t("storeDocs.chooseKind"), style = inter(13.sp, 500, Brand.danger))
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            LabeledField(label = app.t("storeDocs.name"), value = title, onChange = { title = it.take(rules.storeDocuments.titleMax) })
                            Text(app.t("storeDocs.nameHint"), style = inter(12.sp, 400, Brand.muted))
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(app.t("storeDocs.expires"), style = inter(14.sp, 600, Brand.ink))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlineButton(expiresOn?.let { shopDay(it, app.language) } ?: app.t("admin.codeNoEnd")) { choosingDay = true }
                                if (expiresOn != null) OutlineButton(app.t("admin.codeNoEnd")) { expiresOn = null }
                            }
                            Text(app.t("storeDocs.expiresHint"), style = inter(12.sp, 400, Brand.muted))
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(app.t("storeDocs.file"), style = inter(14.sp, 600, Brand.ink))
                            OutlineButton(app.t("storeDocs.chooseFile"), enabled = !busy) { pick.launch(rules.documentTypes.toTypedArray()) }
                            chosen?.let { file ->
                                val (key, size) = FileSize.key(file.bytes.size)
                                Text("⁨${file.name}⁩ · ${app.t(key, "size" to size)}", style = inter(13.sp, 600, Brand.navy))
                            }
                            when {
                                fileProblem != null -> Text(app.t(fileProblem!!), style = inter(13.sp, 500, Brand.danger))
                                tried && chosen == null -> Text(app.t("storeDocs.needFile"), style = inter(13.sp, 500, Brand.danger))
                                else -> Text(app.t("storeDocs.fileHint"), style = inter(12.sp, 400, Brand.muted))
                            }
                        }
                        if (list.netlet) {
                            Row(Modifier.fillMaxWidth().toggleable(onlyNetLet, role = Role.Switch) { onlyNetLet = it }, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(app.t("storeDocs.onlyNetLet"), style = inter(14.sp, 600, Brand.ink))
                                    Text(app.t("storeDocs.onlyNetLetHint"), style = inter(12.sp, 400, Brand.muted))
                                }
                                Spacer(Modifier.width(10.dp))
                                Switch(checked = onlyNetLet, onCheckedChange = null, colors = SwitchDefaults.colors(checkedTrackColor = Brand.control))
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            NavyButton(app.t(if (busy) "storeDocs.uploading" else "storeDocs.upload"), enabled = !busy) {
                                tried = true
                                val file = chosen
                                if (kind.isEmpty() || file == null) return@NavyButton
                                busy = true
                                scope.launch {
                                    try {
                                        val headers = DeskApi.documentHeaders(kind, file.name, title.trim().ifEmpty { null }, expiresOn, onlyNetLet && list.netlet)
                                        app.client.postFile("/api/vendors/$vendorId/documents", file.type, file.bytes, headers, "documents.failed", StoreDocument.serializer())
                                        app.toast(app.t("storeDocs.uploaded"))
                                        kind = ""; title = ""; expiresOn = null; chosen = null; onlyNetLet = false; tried = false; fileProblem = null
                                        load()
                                    } catch (failure: Throwable) {
                                        if (failure is kotlinx.coroutines.CancellationException) throw failure
                                        app.toast(app.t(failure.asApiError().sayKey))
                                    } finally { busy = false }
                                }
                            }
                        }
                    }
                }
            }
            is LoadState.Failed -> LoadFailed(current.error) { scope.launch { load() } }
            else -> Skeleton(Modifier.fillMaxWidth().height(160.dp))
        }
    }
    if (choosingDay) {
        ReleaseDayPicker(expiresOn, onDismiss = { choosingDay = false }) { day -> choosingDay = false; expiresOn = day }
    }
    removing?.let { document ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(app.t("storeDocs.removeTitle"), style = inter(18.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() }) },
            text = { Text(app.t("storeDocs.removeBody", "name" to "⁨${documentName(app, document)}⁩"), style = inter(15.sp, 400, Brand.body)) },
            confirmButton = {
                TextButton({
                    removing = null
                    busy = true
                    scope.launch {
                        try {
                            app.client.call(DeskApi.removeStoreDocument, DeskApi.StoreDocumentId(document.id))
                            app.toast(app.t("storeDocs.removed"))
                        } catch (failure: Throwable) {
                            if (failure is kotlinx.coroutines.CancellationException) throw failure
                            app.toast(saveRefusal(app, failure))
                        } finally {
                            busy = false
                            // Read again either way: a refusal may mean somebody else already removed it.
                            load()
                        }
                    }
                }) { Text(app.t("documents.remove"), style = inter(15.sp, 600, Brand.danger)) }
            },
            dismissButton = { TextButton({ removing = null }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
            containerColor = Brand.surface,
        )
    }
}

/** What a paper is called: the name somebody gave it, or its kind. */
private fun documentName(app: AppModel, document: StoreDocument): String =
    document.title ?: app.t(app.reference.selling.storeDocuments.label(document.kind))

/** The shared rule a file is asked before it is kept for sending (`documentProblem`, less the bytes the server reads). */
internal fun documentProblem(file: ChosenFile, maxBytes: Int, types: List<String>): String? = when {
    file.bytes.isEmpty() -> "documents.empty"
    file.bytes.size > maxBytes -> "documents.tooLarge"
    file.type !in types -> "documents.notAccepted"
    else -> null
}

/** The chosen file's name, type and bytes, through the phone's own document picker; null where it cannot be read. */
internal fun readChosen(context: android.content.Context, uri: Uri): ChosenFile? = runCatching {
    val resolver = context.contentResolver
    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    } ?: "document"
    val type = resolver.getType(uri) ?: "application/octet-stream"
    val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
    ChosenFile(name, type, bytes)
}.getOrNull()

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DocumentRow(document: StoreDocument, kindLabel: String, opening: Boolean, busy: Boolean, open: () -> Unit, remove: () -> Unit) {
    val app = LocalApp.current
    val name = document.title ?: app.t(kindLabel)
    val (sizeKey, size) = FileSize.key(document.byteSize)
    // The file's name has a line of its own: beside the size, a Latin name pulled the size's digits away from its unit on the Arabic page.
    val details = buildList {
        if (document.title != null) add(app.t(kindLabel))
        add(app.t(sizeKey, "size" to size))
        add(shopDate(document.createdAt, app.language))
        when {
            document.by == "netlet" -> add(app.t("storeDocs.byNetLet"))
            document.uploader != null -> add(app.t("storeDocs.byPerson", "name" to "⁨${document.uploader}⁩"))
            document.by == "store" -> add(app.t("storeDocs.byStore"))
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Box(Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(Brand.tint), contentAlignment = Alignment.Center) {
                Text(if (document.contentType == "application/pdf") "PDF" else "IMG", style = inter(10.sp, 700, Brand.navy))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("⁨$name⁩", style = inter(14.sp, 700, Brand.navy))
                // Each part its own run, so a Latin file name never pulls a size's digits away from its unit.
                Text(latin(document.fileName), style = inter(12.sp, 500, Brand.body), maxLines = 2)
                Text(details.joinToString(" · "), style = inter(12.sp, 400, Brand.muted))
            }
        }
        val pill = expiryPill(document)
        if (pill != null || document.netletOnly) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                pill?.let { (label, tone) -> StatusPill(label, tone) }
                if (document.netletOnly) StatusPill(app.t("storeDocs.netletOnly"), "navy")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlineButton(
                app.t(if (opening) "admin.loading" else "storeDocs.download"), enabled = !opening,
                modifier = Modifier.semantics { contentDescription = app.t("storeDocs.downloadNamed", "name" to name) },
                onClick = open,
            )
            if (document.mayRemove) {
                OutlineButton(
                    app.t("documents.remove"), enabled = !busy,
                    modifier = Modifier.semantics { contentDescription = app.t("storeDocs.removeNamed", "name" to name) },
                    onClick = remove,
                )
            }
        }
    }
}

/** Where the paper's last day stands, as the server worked it out on Kuwait's calendar: gone, close, or still good. */
@Composable
private fun expiryPill(document: StoreDocument): Pair<String, String>? {
    val app = LocalApp.current
    val day = document.expiresOn ?: return null
    val date = shopDay(day, app.language)
    return when (document.expiry.kind) {
        "expired" -> app.t("storeDocs.expired", "date" to date) to "danger"
        "soon" -> {
            val days = document.expiry.days ?: 0
            (if (days == 0) app.t("storeDocs.expiresToday") else app.t("storeDocs.expiresIn", "count" to days)) to "warning"
        }
        "valid" -> app.t("storeDocs.validUntil", "date" to date) to "neutral"
        else -> null
    }
}

@Composable
private fun DocNotice(text: String, warning: Boolean = false) {
    Text(
        text, style = inter(13.sp, 500, if (warning) Brand.warningInk else Brand.navy),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (warning) Brand.warningWash else Brand.tint).padding(10.dp),
    )
}
