package com.netlet.marketplace.ui.portal

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.core.CatalogueShrink
import com.netlet.marketplace.core.ContactFilter
import com.netlet.marketplace.model.CatalogueEditor
import com.netlet.marketplace.model.CataloguePdf
import com.netlet.marketplace.model.CatalogueRow
import com.netlet.marketplace.model.FileSize
import com.netlet.marketplace.model.ViewsReport
import com.netlet.marketplace.model.ViewsWords
import com.netlet.marketplace.model.WaitingCatalogue
import com.netlet.marketplace.net.CatalogueApi
import com.netlet.marketplace.net.DeskApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.shopDate
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.product.CatalogueActions
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A PDF the screen tests hand over in place of the phone's own picker, which
 * no test can reach: its name and its bytes.
 */
internal val LocalCataloguePick = compositionLocalOf<(() -> ChosenFile?)?> { null }

/**
 * How often this product was opened, in the app or on the website, and what
 * came of it — the iPhone's `ProductViewsCard` in the editor: views,
 * visitors, orders and carts over 7, 30 or 90 days (the views page's own,
 * kept on the phone), its demand said in words, the app or the website, the
 * first four places it was opened from, and a way to every product's.
 */
@Composable
internal fun ProductViewsCard(productId: Int, published: Boolean, go: Go) {
    val app = LocalApp.current
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("netlet", Context.MODE_PRIVATE) }
    var range by remember { mutableIntStateOf(prefs.getInt(VIEWS_RANGE_KEY, 30).takeIf { it in VIEWS_RANGES } ?: 30) }
    var report by remember { mutableStateOf<ViewsReport?>(null) }
    LaunchedEffect(productId, range) {
        report = try {
            app.client.call(DeskApi.productViews, DeskApi.ViewsQuery(range, productId = productId))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            report
        }
    }
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(app.t("views.cardTitle"), style = inter(16.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
            Text(app.t("views.cardNote"), style = inter(13.sp, 400, Brand.muted))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.semantics { contentDescription = app.t("dashboard.range") }) {
            VIEWS_RANGES.forEach { days ->
                Chip(app.t("dashboard.range$days"), range == days) {
                    range = days
                    prefs.edit().putInt(VIEWS_RANGE_KEY, days).apply()
                }
            }
        }
        val shown = report
        when {
            shown == null -> Skeleton(Modifier.fillMaxWidth().height(60.dp))
            !shown.ready -> ViewsNotice(app.t("views.unavailable"))
            !published && shown.totals.views.current == 0 -> ViewsNotice(app.t("views.cardDraft"))
            else -> {
                val row = shown.products.firstOrNull()
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    ViewsFigure(app.t("views.views"), shown.totals.views.current, Modifier.weight(1f))
                    ViewsFigure(app.t("views.visitors"), shown.totals.visitors.current, Modifier.weight(1f))
                    ViewsFigure(app.t("views.orders"), row?.orders ?: 0, Modifier.weight(1f))
                    ViewsFigure(app.t("views.inCarts"), row?.inCarts ?: 0, Modifier.weight(1f))
                }
                if (row != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatusPill(app.t(ViewsWords.demand(row.demand)), ViewsWords.tone(row.demand))
                        Text(app.t(ViewsWords.explain(row.demand), "min" to ViewsWords.MIN_VISITORS), style = inter(13.sp, 400, Brand.body))
                    }
                }
                if (shown.totals.views.current > 0) {
                    ViewsChannels(shown)
                    ViewsSources(shown, limit = 4)
                }
                OutlineButton(app.t("views.seeAll")) { go.portal("/admin/views") }
            }
        }
    }
}

@Composable
private fun ViewsFigure(label: String, value: Int, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(10.dp)).background(PortalGround).padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = inter(11.sp, 400, Brand.muted), maxLines = 1)
        Text(value.toString(), style = inter(16.sp, 700, Brand.navy))
    }
}

/**
 * A product's catalogues in its editor — the iPhone's `CatalogueEditorSection`
 * and the web's `CatalogueEditor`, for the store's managers and owner and for
 * NetLet: the PDFs under the product, where each stands (on the product page,
 * waiting for NetLet, or turned down with NetLet's reason), View, Download
 * and Remove (asked first), and a form to add one. **A file over 5 MB is made
 * smaller on the phone first** ([CatalogueShrink], its pages stored as
 * pictures) and the toast says what it came to; one still too large is
 * refused with its size before a byte is sent. Then it goes up in parts, the
 * line beside Upload saying how far along. Where it lands is the server's,
 * said before the press from the editor's own answer.
 */
@Composable
internal fun CatalogueEditorSection(productId: Int) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rules = app.reference.selling.catalogues
    val standIn = LocalCataloguePick.current
    var state by remember(productId) { mutableStateOf<LoadState<CatalogueEditor>>(LoadState.Loading) }
    var removing by remember { mutableStateOf<CatalogueRow?>(null) }
    var busy by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var titleAr by remember { mutableStateOf("") }
    var chosen by remember { mutableStateOf<ChosenFile?>(null) }
    var tried by remember { mutableStateOf(false) }
    var fileProblem by remember { mutableStateOf<String?>(null) }
    var stage by remember { mutableStateOf<String?>(null) }

    suspend fun load() {
        state = try {
            LoadState.Loaded(app.client.call(CatalogueApi.editor, CatalogueApi.EditorRef(productId)))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (state is LoadState.Loaded) state else LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(productId) { load() }

    /** A file from the phone: a PDF by its own first bytes, said as it is chosen. */
    fun take(file: ChosenFile?) {
        when {
            file == null -> { chosen = null; fileProblem = app.t("catalogue.failed") }
            file.bytes.isEmpty() -> { chosen = null; fileProblem = app.t("catalogue.empty") }
            !CataloguePdf.isPdf(file.bytes) -> { chosen = null; fileProblem = app.t("catalogue.notPdf") }
            else -> { chosen = file; fileProblem = null }
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch { take(withContext(Dispatchers.IO) { readChosen(context, uri) }) }
    }

    fun titleProblem(text: String): String? = if (tried && ContactFilter.findings(text).isNotEmpty()) app.t("catalogue.offPlatform") else null

    fun upload() {
        tried = true
        val named = title.trim()
        val namedAr = titleAr.trim()
        val file = chosen ?: return
        if (ContactFilter.findings(named).isNotEmpty() || ContactFilter.findings(namedAr).isNotEmpty()) return
        busy = true
        scope.launch {
            try {
                var bytes = file.bytes
                if (bytes.size > rules.maxBytes) {
                    stage = app.t("catalogue.shrinking")
                    val shrunk = CatalogueShrink.shrink(context, bytes, rules.maxBytes) { done, total ->
                        scope.launch { stage = app.t("catalogue.shrinkingPages", "done" to minOf(done + 1, total), "total" to total) }
                    }
                    if (shrunk == null || shrunk.size > rules.maxBytes) {
                        fileProblem = app.t("catalogue.stillTooLarge", "size" to sizeWords(app, minOf(shrunk?.size ?: bytes.size, bytes.size)))
                        return@launch
                    }
                    // Stored as pictures, its words can no longer be selected: said.
                    app.toast(app.t("catalogue.shrunk", "from" to sizeWords(app, bytes.size), "to" to sizeWords(app, shrunk.size)) + " " + app.t("catalogue.shrunkAsPages"))
                    bytes = shrunk
                }
                stage = app.t("catalogue.uploading", "percent" to 0)
                val settled = CatalogueApi.upload(
                    app.client, productId, file.name, named.ifEmpty { null }, namedAr.ifEmpty { null }, bytes, rules.partBytes,
                ) { share -> stage = app.t("catalogue.uploading", "percent" to Math.round(share * 100).toInt()) }
                app.toast(app.t(if (settled.status == "live") "catalogue.uploadedLive" else "catalogue.uploadedPending"))
                chosen = null
                title = ""
                titleAr = ""
                tried = false
                fileProblem = null
                load()
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                app.toast(app.t(failure.asApiError().sayKey.takeIf { it.startsWith("catalogue.") } ?: "catalogue.failed"))
            } finally {
                busy = false
                stage = null
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(app.t("catalogue.editorIntro", "count" to rules.perProduct), style = inter(13.sp, 400, Brand.muted))
        when (val current = state) {
            is LoadState.Loaded -> {
                val editor = current.data
                if (!editor.ready) {
                    ViewsNotice(app.t("catalogue.unavailable"))
                } else {
                    Text(app.t(if (editor.goesLive) "catalogue.goesLive" else "catalogue.waitsForReview"), style = inter(13.sp, 400, Brand.body))
                    if (editor.items.isEmpty()) Text(app.t("catalogue.none"), style = inter(13.sp, 400, Brand.muted))
                    editor.items.forEach { row ->
                        Line()
                        CatalogueEditorRow(row, busy) { removing = row }
                    }
                    Line()
                    if (editor.room > 0) {
                        Text(app.t("catalogue.fileLabel"), style = inter(14.sp, 600, Brand.ink))
                        OutlineButton(
                            app.t("storeDocs.chooseFile"),
                            Modifier.semantics { contentDescription = "${app.t("catalogue.fileLabel")}: ${app.t("storeDocs.chooseFile")}" },
                            enabled = !busy,
                        ) { if (standIn != null) take(standIn()) else pick.launch(arrayOf("application/pdf")) }
                        // The name and the size on lines of their own: beside a Latin name, the size's digits left their unit on the Arabic page.
                        chosen?.let { file ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("⁨${file.name}⁩", style = inter(13.sp, 600, Brand.navy))
                                Text(sizeWords(app, file.bytes.size), style = inter(12.sp, 400, Brand.muted))
                            }
                        }
                        when {
                            fileProblem != null -> CatalogueProblem(fileProblem!!)
                            tried && chosen == null -> CatalogueProblem(app.t("catalogue.chooseFirst"))
                            else -> Text(app.t("catalogue.fileHint"), style = inter(12.sp, 400, Brand.muted))
                        }
                        LabeledField(app.t("catalogue.titleLabel"), title, { title = it.take(rules.titleMax) }, problem = titleProblem(title), ltr = true)
                        Text(app.t("catalogue.titleHint"), style = inter(12.sp, 400, Brand.muted))
                        LabeledField(app.t("catalogue.titleArLabel"), titleAr, { titleAr = it.take(rules.titleMax) }, problem = titleProblem(titleAr), rtl = true)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            NavyButton(app.t("catalogue.upload"), enabled = !busy) { upload() }
                            stage?.let {
                                Text(it, style = inter(12.sp, 400, Brand.muted), modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite })
                            }
                        }
                    } else {
                        ViewsNotice(app.t("catalogue.full", "count" to rules.perProduct))
                    }
                }
            }
            is LoadState.Failed -> LoadFailed(current.error) { scope.launch { load() } }
            else -> Skeleton(Modifier.fillMaxWidth().heightIn(min = 80.dp))
        }
    }

    removing?.let { row ->
        AskFirst(
            app.t("catalogue.removeTitle"),
            app.t("catalogue.removeBody", "name" to "⁨${row.card.name(app.language)}⁩"),
            app.t("catalogue.removeConfirm"), danger = true, onDismiss = { removing = null },
        ) {
            removing = null
            busy = true
            scope.launch {
                try {
                    app.client.call(CatalogueApi.remove, CatalogueApi.Ref(row.id))
                    app.toast(app.t("catalogue.removed"))
                } catch (failure: Throwable) {
                    if (failure is kotlinx.coroutines.CancellationException) throw failure
                    app.toast(app.t("admin.saveFailed"))
                } finally {
                    busy = false
                    // Read again either way: a refusal may mean somebody else already removed it.
                    load()
                }
            }
        }
    }
}

/** One catalogue in the editor: its name and file, where it stands, NetLet's reason, and its actions. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CatalogueEditorRow(row: CatalogueRow, busy: Boolean, remove: () -> Unit) {
    val app = LocalApp.current
    val name = row.card.name(app.language)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("⁨$name⁩", style = inter(15.sp, 700, Brand.navy))
        // The file's name has a line of its own: beside the size, a Latin name pulled the size's digits from their unit on the Arabic page.
        Text("⁨${row.fileName}⁩", style = inter(12.sp, 400, Brand.muted))
        val details = buildList {
            add(sizeWords(app, row.sizeBytes))
            add(shopDate(row.createdAt, app.language))
            if (row.byNetlet) add(app.t("catalogue.byNetlet"))
        }
        Text(details.joinToString(" · "), style = inter(12.sp, 400, Brand.muted))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StatusPill(app.t(row.statusKey), when (row.status) { "live" -> "good"; "pending" -> "warning"; else -> "danger" })
        }
        if (row.status == "declined" && row.reviewNote != null) {
            Text(
                app.t("catalogue.declinedNote", "note" to "⁨${row.reviewNote}⁩"),
                style = inter(13.sp, 400, Brand.danger),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Brand.dangerWash).padding(10.dp),
            )
        }
        CatalogueActions(row.card)
        Box(Modifier.semantics { contentDescription = app.t("catalogue.removeName", "name" to name) }) {
            DangerButton(app.t("catalogue.remove"), enabled = !busy, onClick = remove)
        }
    }
}

/**
 * The catalogues stores put under their products, waiting for NetLet — the
 * iPhone's `CataloguesWaitingSection` on the review queue: each opened with
 * View or Download, then approved onto the product page or turned down with
 * a reason the store reads under it in the product's editor, said under its
 * box when Decline is pressed without one. Drawn only while something waits.
 */
@Composable
internal fun CataloguesWaitingSection(round: Int) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<WaitingCatalogue>>(emptyList()) }
    val notes = remember { mutableStateMapOf<Int, String>() }
    val unsaid = remember { mutableStateMapOf<Int, Boolean>() }
    var deciding by remember { mutableStateOf<Int?>(null) }
    suspend fun load() {
        rows = try { app.client.call(CatalogueApi.waiting) } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            rows
        }
    }
    LaunchedEffect(round) { load() }
    if (rows.isEmpty()) return
    fun decide(row: WaitingCatalogue, approve: Boolean) {
        val note = notes[row.id].orEmpty().trim()
        if (!approve && note.isEmpty()) { unsaid[row.id] = true; return }
        deciding = row.id
        scope.launch {
            try {
                val answer = app.client.call(CatalogueApi.decide, CatalogueApi.Decision(row.id, approve, if (approve) null else note))
                app.toast(app.t(if (answer.status == "live") "catalogue.approved" else "catalogue.declined"))
                notes.remove(row.id)
                unsaid.remove(row.id)
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                app.toast(app.t("admin.saveFailed"))
            } finally {
                deciding = null
                load()
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 8.dp)) {
        Text(app.t("catalogue.waitingHeading"), style = inter(18.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        Text(app.t("catalogue.waitingIntro"), style = inter(13.sp, 400, Brand.muted))
        rows.forEach { row ->
            Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("⁨${row.card.name(app.language)}⁩", style = inter(15.sp, 700, Brand.navy))
                Text(app.t("catalogue.forProduct", "product" to "⁨${row.productTitle}⁩", "store" to "⁨${row.store}⁩"), style = inter(13.sp, 400, Brand.body))
                Text("⁨${row.fileName}⁩", style = inter(12.sp, 400, Brand.muted))
                Text("${sizeWords(app, row.sizeBytes)} · ${shopDate(row.createdAt, app.language)}", style = inter(12.sp, 400, Brand.muted))
                CatalogueActions(row.card)
                val note = notes[row.id].orEmpty()
                LabeledField(
                    app.t("catalogue.noteLabel"), note, { notes[row.id] = it.take(app.reference.selling.catalogues.noteMax) },
                    problem = if (unsaid[row.id] == true && note.isBlank()) app.t("catalogue.needNote") else null,
                )
                Text(app.t("catalogue.declineBody"), style = inter(12.sp, 400, Brand.muted))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlineButton(app.t("catalogue.decline"), Modifier.weight(1f), enabled = deciding == null) { decide(row, approve = false) }
                    NavyButton(app.t("catalogue.approve"), Modifier.weight(1f), enabled = deciding == null) { decide(row, approve = true) }
                }
            }
        }
    }
}

@Composable
private fun Line() = Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))

@Composable
private fun CatalogueProblem(text: String) {
    Text("! $text", style = inter(12.sp, 600, Brand.danger))
}

/** A file's size in the page's words, isolated so its digits stay with their unit. */
private fun sizeWords(app: com.netlet.marketplace.app.AppModel, bytes: Int): String {
    val (key, value) = FileSize.key(bytes)
    return "⁨${app.t(key, "size" to value)}⁩"
}
