package com.netlet.marketplace.ui.portal

import com.netlet.marketplace.ui.components.ChevronGlyph
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.Shelves
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.PhotoPrep
import com.netlet.marketplace.model.AdminOccasion
import com.netlet.marketplace.model.OccasionCalendarEntry
import com.netlet.marketplace.model.OccasionDesk
import com.netlet.marketplace.model.OccasionDetail
import com.netlet.marketplace.model.OccasionDraft
import com.netlet.marketplace.model.OccasionProduct
import com.netlet.marketplace.model.OccasionRules
import com.netlet.marketplace.model.OccasionSeason
import com.netlet.marketplace.model.SellerProduct
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.net.OccasionApi
import com.netlet.marketplace.net.PortalApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.shopDay
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.rememberOwnState
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * NetLet's occasions desk — the iPhone's `PortalOccasionsView` and the web's
 * `/admin/occasions`: NetLet's own occasions, each with where it stands today
 * and whether it has enough to be drawn, and the calendar's ten, each with
 * what stands over it. Hiding a calendar occasion asks first, since it takes
 * a section off the home page.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PortalOccasions(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var desk by rememberOwnState<OccasionDesk?>("PortalOccasions.desk") { null }
    var failure by remember { mutableStateOf<Throwable?>(null) }
    var hiding by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    suspend fun load() {
        try {
            desk = app.client.call(OccasionApi.desk)
            failure = null
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            if (desk == null) failure = error
        }
    }

    fun act(done: String, work: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                work()
                app.toast(app.t(done))
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                app.toast(saveRefusal(app, error))
            } finally { busy = false }
            load()
        }
    }

    LaunchedEffect(Unit) { load() }

    PortalFrame(go, app.t("occasions.title"), app.t("occasions.note")) {
        item(key = "new") { NavyButton(app.t("occasions.new"), Modifier.fillMaxWidth()) { go.portal("/admin/occasions/new") } }
        val shown = desk
        when {
            shown == null && failure != null -> item(key = "failed") { LoadFailed(failure!!.asApiError()) { scope.launch { load() } } }
            shown == null -> items(3) { Skeleton(Modifier.fillMaxWidth().height(110.dp)) }
            !shown.ready -> item(key = "closed") { StoreNotice(app.t("occasions.unavailable"), warning = true) }
            else -> {
                item(key = "cap") { StoreNotice(app.t("occasions.capNote", "most" to OccasionRules.MOST.toString(), "floor" to Shelves.FLOOR.toString())) }
                item(key = "mine-heading") { Heading(app.t("occasions.yours")) }
                // A calendar occasion switched off is in the calendar's list alone.
                val mine = shown.rows.filter { it.status != "hidden" }
                if (mine.isEmpty()) item(key = "mine-none") { Plain(app.t("occasions.yoursNone")) }
                items(mine, key = { "o${it.id}" }) { row -> OccasionCard(app, row) { go.portal("/admin/occasions/${row.id}") } }
                item(key = "calendar-heading") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Heading(app.t("occasions.calendarTitle"))
                        Text(app.t("occasions.calendarNote"), style = inter(13.sp, 400, Brand.muted))
                    }
                }
                val calendar = app.reference.occasions
                items(shown.calendar.filter { entry -> calendar.any { it.slug == entry.slug } }, key = { "c${it.slug}" }) { entry ->
                    val name = app.t(calendar.first { it.slug == entry.slug }.label)
                    CalendarCard(
                        app, entry, name, mine = entry.row?.let { row -> shown.rows.firstOrNull { it.id == row.id } }, busy = busy,
                        open = { go.portal(entry.row?.let { "/admin/occasions/${it.id}" } ?: "/admin/occasions/new?from=${entry.slug}") },
                        showAgain = { id -> act("occasions.shownAgain") { app.client.call(OccasionApi.setStatus, OccasionApi.Status(id, "draft")) } },
                        hide = { hiding = entry.slug },
                    )
                }
            }
        }
    }

    hiding?.let { slug ->
        val name = app.reference.occasions.firstOrNull { it.slug == slug }?.let { app.t(it.label) }.orEmpty()
        AskFirst(app.t("occasions.hideTitle", "name" to "⁨$name⁩"), app.t("occasions.hideBody"), app.t("occasions.hide"), danger = true, onDismiss = { hiding = null }) {
            hiding = null
            act("occasions.hiddenToast") { app.client.call(OccasionApi.hide, OccasionApi.Hide(slug)) }
        }
    }
}

/** Where an occasion stands today, as a pill (`SeasonPill`): running, still to come, over, or out of the calendar's season. */
@Composable
private fun SeasonPill(app: AppModel, season: OccasionSeason, startsOn: String?, endsOn: String?) {
    when {
        season.state == "on" -> StatusPill(app.t("occasions.seasonOn"), "good")
        season.state == "upcoming" && startsOn != null -> StatusPill(app.t("occasions.seasonUpcoming", "date" to shopDay(startsOn, app.language)), "navy")
        season.state == "ended" && endsOn != null -> StatusPill(app.t("occasions.seasonEnded", "date" to shopDay(endsOn, app.language)), "neutral")
        else -> StatusPill(app.t("occasions.seasonOut"), "neutral")
    }
}

private fun runs(app: AppModel, startsOn: String?, endsOn: String?): String =
    if (startsOn == null || endsOn == null) app.t("occasions.followsCalendar")
    else app.t("occasions.runs", "from" to shopDay(startsOn, app.language), "to" to shopDay(endsOn, app.language))

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OccasionCard(app: AppModel, row: AdminOccasion, open: () -> Unit) {
    val name = row.name(app.language)
    Row(
        PortalCard.clickable(role = Role.Button, onClick = open).padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Banner(row.imageUrl, Modifier.width(96.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("⁨$name⁩", style = inter(15.sp, 600, Brand.navy))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusPill(app.t(OccasionRules.statusKey(row.status)), OccasionRules.statusTone(row.status))
                SeasonPill(app, row.season, row.startsOn, row.endsOn)
            }
            Text(
                runs(app, row.startsOn, row.endsOn) + " · " +
                    app.t("occasions.counts", "chosen" to row.chosen.toString(), "tagged" to (if (row.includeTagged) row.tagged else 0).toString()),
                style = inter(12.sp, 400, Brand.muted),
            )
            if (row.has < Shelves.FLOOR) {
                Text(app.t("occasions.needsMore", "have" to row.has.toString(), "floor" to Shelves.FLOOR.toString()), style = inter(12.sp, 600, Brand.accentInk))
            }
        }
        Box(Modifier.clearAndSetSemantics { }) { ChevronGlyph(14.dp, Brand.muted) }
    }
}

/** An occasion's banner at 3:1, or the calendar's mark on the tint while it has none. */
@Composable
private fun Banner(image: String?, modifier: Modifier) {
    val shape = RoundedCornerShape(10.dp)
    Box(modifier.aspectRatio(3f).clip(shape).background(Brand.tint).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        if (image != null) RemotePhoto(image, null, Modifier.fillMaxWidth().aspectRatio(3f), fill = true)
        else Text("▦", style = inter(16.sp, 600, Brand.navy))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CalendarCard(
    app: AppModel,
    entry: OccasionCalendarEntry,
    name: String,
    mine: AdminOccasion?,
    busy: Boolean,
    open: () -> Unit,
    showAgain: (Int) -> Unit,
    hide: () -> Unit,
) {
    val status = entry.row?.status
    val state = when (status) {
        "hidden" -> "occasions.switchedOff"
        "published" -> "occasions.customised"
        "draft" -> "occasions.customDraft"
        else -> "occasions.asBuilt"
    }
    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(name, style = inter(15.sp, 600, Brand.navy))
            when {
                status == "hidden" -> StatusPill(app.t("occasions.status.hidden"), "warning")
                // Taken over, it runs on NetLet's days, so that is the season to say.
                status == "published" && mine != null -> SeasonPill(app, mine.season, mine.startsOn, mine.endsOn)
                else -> StatusPill(app.t(if (entry.on) "occasions.seasonOn" else "occasions.seasonOut"), if (entry.on) "good" else "neutral")
            }
        }
        Text(app.t(state) + " · " + app.t("occasions.taggedCount", "count" to entry.tagged.toString()), style = inter(12.sp, 400, Brand.muted))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val label = app.t(if (entry.row != null) "occasions.edit" else "occasions.customise")
            OutlineButton(label, Modifier.weight(1f).semantics { contentDescription = "$label: $name" }, onClick = open)
            val row = entry.row
            if (status == "hidden" && row != null) {
                val again = app.t("occasions.showAgain")
                OutlineButton(again, Modifier.weight(1f).semantics { contentDescription = "$again: $name" }, enabled = !busy) { showAgain(row.id) }
            } else {
                Box(Modifier.weight(1f).semantics { contentDescription = "${app.t("occasions.hide")}: $name" }) {
                    DangerButton(app.t("occasions.hide"), enabled = !busy, onClick = hide)
                }
            }
        }
    }
}

/**
 * One of NetLet's occasions — the iPhone's `PortalOccasionEditorView` and the
 * web's `OccasionEditor`: its two names, its address, a banner picture, its
 * days, the products chosen for it in order, and whether what the stores
 * tagged follows. Nothing is kept until Save and nothing reaches a shopper
 * until Publish; what is wrong is said under its box when Save is pressed
 * (`OccasionRules.problems`, the server's rule). Opened from "Customise"
 * (`?from=winter`) it starts as that calendar occasion and is still nothing
 * until it is saved.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PortalOccasionEditor(go: Go, occasionId: Int?, from: String?) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val limits = app.reference.portal.occasions
    val calendarList = app.reference.occasions
    var id by remember { mutableStateOf(occasionId) }
    var loaded by remember { mutableStateOf(false) }
    var missing by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<Throwable?>(null) }
    var draft by remember { mutableStateOf(OccasionDraft()) }
    var chosen by remember { mutableStateOf<List<OccasionProduct>>(emptyList()) }
    var status by remember { mutableStateOf("draft") }
    var season by remember { mutableStateOf<OccasionSeason?>(null) }
    var tagged by remember { mutableStateOf(0) }
    // Days of its own, or the calendar's: only a calendar occasion can follow the calendar.
    var follow by remember { mutableStateOf(false) }
    var slugTyped by remember { mutableStateOf(false) }
    var tried by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var uploading by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<List<SellerProduct>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf(OccasionDraft()) }

    val calendar = calendarList.any { it.slug == draft.slug }
    val following = calendar && follow
    // Once public, the address is what a shared link holds; taking a calendar occasion over keeps its own.
    val slugLocked = status != "draft" || from != null
    // What Save sends: an occasion following the calendar has no days of its own.
    val sending = draft.copy(productIds = chosen.map { it.id }, startsOn = if (following) null else draft.startsOn, endsOn = if (following) null else draft.endsOn)
    val problems = OccasionRules.problems(sending, calendarList, limits).toMutableMap().apply {
        // Told not to follow the calendar and given no days: the rule would take that as following it.
        if (calendar && !following && sending.startsOn == null && sending.endsOn == null) put(OccasionRules.Field.STARTS_ON, "occasions.needDates")
    }
    val dirty = sending != saved
    fun said(field: OccasionRules.Field): String? = if (tried) problems[field]?.let(app::t) else null

    fun adopt(detail: OccasionDetail) {
        id = detail.id
        status = detail.status
        season = detail.season
        tagged = detail.tagged
        draft = detail.draft.copy(productIds = emptyList())
        chosen = detail.products
        follow = detail.calendar && detail.startsOn == null && detail.endsOn == null
        slugTyped = true
        saved = draft.copy(productIds = detail.products.map { it.id }, startsOn = if (follow) null else draft.startsOn, endsOn = if (follow) null else draft.endsOn)
    }

    suspend fun load() {
        val asked = occasionId
        if (asked == null) {
            // A new one, or one of the calendar's to take over: its address and the dictionary's names.
            calendarList.firstOrNull { it.slug == from }?.let { occasion ->
                draft = OccasionDraft(slug = occasion.slug, title = app.tIn(Language.EN, occasion.label), titleAr = app.tIn(Language.AR, occasion.label))
                follow = true
                slugTyped = true
            }
            loaded = true
            return
        }
        try {
            adopt(app.client.call(OccasionApi.get, OccasionApi.Id(asked)))
            loaded = true
            failure = null
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            val api = error.asApiError()
            if (api is ApiError.Server && (api.code == "NOT_FOUND" || api.status == 404)) missing = true else failure = error
        }
    }

    LaunchedEffect(occasionId) { load() }

    // The products page's own search, over every store, asked once typing pauses.
    LaunchedEffect(search, loaded) {
        if (!loaded) return@LaunchedEffect
        delay(300)
        searching = true
        try {
            found = app.client.call(PortalApi.products, PortalApi.ProductList(pageSize = 20, query = search.trim().ifEmpty { null })).rows
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
        } finally { searching = false }
    }

    val listState = rememberLazyListState()

    // Says what is wrong under each box, and brings the card holding the first into view:
    // Save is at the page's foot, and the names are at its top.
    fun ready(): Boolean {
        val first = OccasionRules.first(problems) ?: return true
        tried = true
        val card = when (first.first) {
            OccasionRules.Field.TITLE, OccasionRules.Field.TITLE_AR, OccasionRules.Field.SLUG -> 0
            OccasionRules.Field.IMAGE_URL -> 1
            else -> 2
        }
        // The frame's heading is the first item, and the status row the next once the occasion exists.
        scope.launch { listState.scrollToItem(1 + (if (id != null) 1 else 0) + card) }
        return false
    }

    suspend fun save(): Boolean {
        if (!ready()) return false
        busy = true
        return try {
            adopt(app.client.call(OccasionApi.save, OccasionApi.saving(id, sending)))
            tried = false
            app.toast(app.t("occasions.saved"))
            true
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            app.toast(saveRefusal(app, error))
            false
        } finally { busy = false }
    }

    fun setStatus(next: String) {
        val current = id ?: return
        if (busy) return
        if (next == "published" && !ready()) return
        scope.launch {
            if (next == "published" && dirty && !save()) return@launch
            val done = if (next == "published") "occasions.publishedToast" else if (status == "hidden") "occasions.shownAgain" else "occasions.takenDown"
            busy = true
            try {
                adopt(app.client.call(OccasionApi.setStatus, OccasionApi.Status(current, next)))
                app.toast(app.t(done))
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                app.toast(saveRefusal(app, error))
            } finally { busy = false }
        }
    }

    // The largest 3:1 box the picture holds, centred — the home banners' own crop, so what the editor shows is what the home page draws.
    fun upload(uri: Uri) {
        uploading = true
        scope.launch {
            try {
                val rules = app.reference.portal.ads
                val bytes = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } } ?: throw PhotoPrep.Problem.Unreadable
                val jpeg = withContext(Dispatchers.Default) { PhotoPrep.banner(bytes, rules.bannerAspect, rules.bannerMinWidth, rules.bannerMaxWidth) }
                draft = draft.copy(imageUrl = app.client.upload("/api/media", "image/jpeg", jpeg, "media.failed").url)
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                val key = if (error is PhotoPrep.Problem) error.message.orEmpty() else error.asApiError().sayKey
                app.toast(app.t(if (key.isEmpty() || key == "error.serverProblem") "media.failed" else key))
            } finally { uploading = false }
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(::upload) }

    val name = draft.titleAr.trim().takeIf { app.language == Language.AR && it.isNotEmpty() } ?: draft.title.ifEmpty { draft.titleAr }
    PortalFrame(go, if (name.isBlank()) app.t("occasions.new") else "⁨$name⁩", null, state = listState) {
        when {
            missing -> item(key = "missing") { Plain(app.t("occasions.notFound")) }
            !loaded && failure != null -> item(key = "failed") { LoadFailed(failure!!.asApiError()) { scope.launch { load() } } }
            !loaded -> items(3) { Skeleton(Modifier.fillMaxWidth().height(140.dp)) }
            else -> {
                if (id != null) item(key = "status") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatusPill(app.t(OccasionRules.statusKey(status)), OccasionRules.statusTone(status))
                        season?.let { SeasonPill(app, it, draft.startsOn, draft.endsOn) }
                    }
                }
                item(key = "names") {
                    EditorCard(app.t("occasions.names")) {
                        LabeledField(
                            label = app.t("occasions.nameEn"), value = draft.title, problem = said(OccasionRules.Field.TITLE),
                            onChange = { value ->
                                val title = value.take(limits.titleMax)
                                draft = draft.copy(title = title, slug = if (!slugTyped && !slugLocked) (if (title.isBlank()) "" else OccasionRules.slug(title, limits)) else draft.slug)
                            },
                        )
                        LabeledField(label = app.t("occasions.nameAr"), value = draft.titleAr, problem = said(OccasionRules.Field.TITLE_AR), onChange = { draft = draft.copy(titleAr = it.take(limits.titleMax)) })
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            LabeledField(
                                label = app.t("occasions.slug"), value = draft.slug, problem = said(OccasionRules.Field.SLUG), ltr = true, enabled = !slugLocked,
                                keyboard = KeyboardType.Uri,
                                onChange = { slugTyped = true; draft = draft.copy(slug = it.lowercase().take(limits.slugMax)) },
                            )
                            val hint = when {
                                calendar -> app.t("occasions.slugCalendar", "name" to app.t(calendarList.first { it.slug == draft.slug }.label))
                                slugLocked -> app.t("occasions.slugLocked")
                                else -> app.t("occasions.slugHint")
                            }
                            Text(hint, style = inter(12.sp, 400, Brand.muted))
                        }
                    }
                }
                item(key = "picture") {
                    EditorCard(app.t("occasions.picture")) {
                        Text(app.t("occasions.pictureHint"), style = inter(13.sp, 400, Brand.muted))
                        draft.imageUrl?.let { Banner(it, Modifier.fillMaxWidth()) }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlineButton(
                                app.t(if (uploading) "occasions.pictureUploading" else if (draft.imageUrl == null) "occasions.choosePicture" else "occasions.changePicture"),
                                enabled = !uploading,
                            ) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                            if (draft.imageUrl != null) DangerButton(app.t("occasions.removePicture"), enabled = !uploading) { draft = draft.copy(imageUrl = null) }
                        }
                        said(OccasionRules.Field.IMAGE_URL)?.let { ProblemText(it) }
                    }
                }
                item(key = "dates") {
                    EditorCard(app.t("occasions.dates")) {
                        Text(app.t("occasions.datesHint"), style = inter(13.sp, 400, Brand.muted))
                        if (calendar) OccasionSwitch(app.t("occasions.followCalendar"), app.t("occasions.followCalendarHint"), follow) { follow = it }
                        if (!following) {
                            DayField(app, app.t("occasions.startsOn"), draft.startsOn, said(OccasionRules.Field.STARTS_ON), open = { picking = "start" }) { draft = draft.copy(startsOn = null) }
                            DayField(app, app.t("occasions.endsOn"), draft.endsOn, said(OccasionRules.Field.ENDS_ON), open = { picking = "end" }) { draft = draft.copy(endsOn = null) }
                        }
                    }
                }
                item(key = "products") {
                    val has = chosen.map { it.id }.toSet()
                    val full = chosen.size >= limits.maxProducts
                    EditorCard(app.t("occasions.products")) {
                        Text(app.t("occasions.productsHint"), style = inter(13.sp, 400, Brand.muted))
                        Text(app.t("occasions.productsCount", "count" to chosen.size.toString(), "max" to limits.maxProducts.toString()), style = inter(13.sp, 600, Brand.navy))
                        if (chosen.isEmpty()) Text(app.t("occasions.productsNone"), style = inter(13.sp, 400, Brand.muted))
                        chosen.forEachIndexed { index, product ->
                            ChosenRow(app, product, first = index == 0, last = index == chosen.lastIndex,
                                move = { by -> chosen = chosen.toMutableList().apply { add(index + by, removeAt(index)) } },
                                remove = { chosen = chosen.filterNot { it.id == product.id } })
                        }
                        LabeledField(label = app.t("occasions.productsSearch"), value = search, onChange = { search = it.take(120) })
                        when {
                            searching && found.isEmpty() -> Skeleton(Modifier.fillMaxWidth().height(44.dp))
                            found.isEmpty() -> Text(app.t("occasions.searchNone"), style = inter(13.sp, 400, Brand.muted))
                            else -> found.forEach { product ->
                                FoundRow(app, product, added = product.id in has, full = full) {
                                    chosen = chosen + OccasionProduct(product.id, product.title, product.titleAr, product.vendorName, product.cover, product.status == "published")
                                }
                            }
                        }
                        val words = OccasionRules.tagWords(draft, calendarList)
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            OccasionSwitch(
                                app.t("occasions.includeTagged"),
                                if (words.isEmpty()) null else app.t("occasions.includeTaggedHint", "words" to app.list(words.map { "⁨$it⁩" })),
                                draft.includeTagged,
                            ) { draft = draft.copy(includeTagged = it) }
                            if (id != null && draft.includeTagged) Text(app.t("occasions.taggedCount", "count" to tagged.toString()), style = inter(12.sp, 400, Brand.muted))
                        }
                    }
                }
                item(key = "publish") {
                    val has = chosen.count { it.live } + if (draft.includeTagged) tagged else 0
                    val note = when {
                        id == null -> "occasions.saveFirst"
                        status == "published" -> "occasions.publishedNote"
                        status == "hidden" -> "occasions.hiddenNote"
                        else -> "occasions.publishNote"
                    }
                    EditorCard(app.t("occasions.publish")) {
                        Text(app.t(note), style = inter(13.sp, 400, Brand.muted))
                        if (id != null && has < Shelves.FLOOR) StoreNotice(app.t("occasions.needsMore", "have" to has.toString(), "floor" to Shelves.FLOOR.toString()), warning = true)
                        if (status == "draft" && calendar) StoreNotice(app.t("occasions.customDraft"))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            NavyButton(app.t("occasions.save"), enabled = !busy && (dirty || id == null)) { if (ready()) scope.launch { save() } }
                            if (id != null && status == "published") OutlineButton(app.t("occasions.takeDown"), enabled = !busy) { setStatus("draft") }
                            if (id != null && status == "hidden") OutlineButton(app.t("occasions.showAgain"), enabled = !busy) { setStatus("draft") }
                            if (id != null && status != "published") OutlineButton(app.t("occasions.publish"), enabled = !busy) { setStatus("published") }
                            if (id != null) DangerButton(app.t("occasions.delete"), enabled = !busy) { deleting = true }
                        }
                    }
                }
            }
        }
    }

    picking?.let { which ->
        ReleaseDayPicker(if (which == "start") draft.startsOn else draft.endsOn ?: draft.startsOn, onDismiss = { picking = null }, pastToo = true) { day ->
            draft = if (which == "start") draft.copy(startsOn = day) else draft.copy(endsOn = day)
            picking = null
        }
    }
    if (deleting) {
        AskFirst(
            app.t("occasions.deleteTitle", "name" to "⁨$name⁩"), app.t(if (calendar) "occasions.deleteBodyCalendar" else "occasions.deleteBody"),
            app.t("occasions.delete"), danger = true, onDismiss = { deleting = false },
        ) {
            deleting = false
            val current = id ?: return@AskFirst
            busy = true
            scope.launch {
                try {
                    app.client.call(OccasionApi.delete, OccasionApi.Id(current))
                    app.toast(app.t("occasions.deleted"))
                    go.back()
                } catch (error: Throwable) {
                    if (error is CancellationException) throw error
                    app.toast(saveRefusal(app, error))
                } finally { busy = false }
            }
        }
    }
}

@Composable
private fun EditorCard(title: String, content: @Composable () -> Unit) {
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = inter(16.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        content()
    }
}

/** A day box: "Choose a day" until a day is picked, then the day in words with a way to clear it. */
@Composable
private fun DayField(app: AppModel, label: String, day: String?, problem: String?, open: () -> Unit, clear: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = inter(14.sp, 600, Brand.ink))
        if (day == null) OutlineButton(app.t("occasions.chooseDay"), onClick = open)
        else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlineButton(shopDay(day, app.language), Modifier.weight(1f), onClick = open)
            Text(
                "✕", style = inter(16.sp, 600, Brand.muted),
                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(50)).clickable(role = Role.Button, onClick = clear)
                    .semantics { contentDescription = app.t("occasions.clearDay", "day" to label) }.padding(top = 10.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
        problem?.let { ProblemText(it) }
    }
}

@Composable
private fun ProblemText(text: String) {
    Text(text, style = inter(12.sp, 600, Brand.danger))
}

@Composable
private fun OccasionSwitch(label: String, hint: String?, on: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = change), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = inter(14.sp, 600, Brand.ink))
            hint?.let { Text(it, style = inter(12.sp, 400, Brand.muted)) }
        }
        Spacer(Modifier.width(10.dp))
        Switch(checked = on, onCheckedChange = null, colors = SwitchDefaults.colors(checkedTrackColor = Brand.control))
    }
}

@Composable
private fun Thumb(url: String?) {
    Box(Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(Brand.tint).clearAndSetSemantics { }) {
        if (url != null) RemotePhoto(url, null, Modifier.size(44.dp), fill = true)
    }
}

@Composable
private fun ChosenRow(app: AppModel, product: OccasionProduct, first: Boolean, last: Boolean, move: (Int) -> Unit, remove: () -> Unit) {
    val label = product.name(app.language)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Thumb(product.imageUrl)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("⁨$label⁩", style = inter(14.sp, 600, Brand.navy), maxLines = 2)
            product.vendorName?.let { Text("⁨$it⁩", style = inter(12.sp, 400, Brand.muted)) }
            if (!product.live) Text(app.t("occasions.notLive"), style = inter(12.sp, 600, Brand.accentInk))
        }
        RowButton("↑", app.t("occasions.moveUp", "name" to label), enabled = !first) { move(-1) }
        RowButton("↓", app.t("occasions.moveDown", "name" to label), enabled = !last) { move(1) }
        RowButton("✕", app.t("occasions.removeNamed", "name" to label), danger = true, onClick = remove)
    }
}

@Composable
private fun RowButton(mark: String, name: String, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(if (danger) Brand.dangerWash else Brand.tint)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        Text(mark, style = inter(16.sp, 700, if (!enabled) Brand.muted.copy(alpha = 0.4f) else if (danger) Brand.danger else Brand.navy), modifier = Modifier.clearAndSetSemantics { })
    }
}

@Composable
private fun FoundRow(app: AppModel, product: SellerProduct, added: Boolean, full: Boolean, add: () -> Unit) {
    val label = product.shownTitle(app.language.isRightToLeft)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Thumb(product.cover)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("⁨$label⁩", style = inter(14.sp, 600, Brand.navy), maxLines = 2)
            product.vendorName?.let { Text("⁨$it⁩", style = inter(12.sp, 400, Brand.muted)) }
            if (product.status != "published") Text(app.t("occasions.notLive"), style = inter(12.sp, 600, Brand.accentInk))
        }
        OutlineButton(
            app.t(if (added) "occasions.added" else "occasions.add"),
            Modifier.semantics { contentDescription = if (added) app.t("occasions.added") else app.t("occasions.addNamed", "name" to label) },
            enabled = !added && !full, onClick = add,
        )
    }
}

@Composable
private fun Heading(title: String) {
    Text(title, style = inter(17.sp, 700, Brand.navy), modifier = Modifier.padding(top = 8.dp).semantics { heading() })
}

@Composable
private fun Plain(text: String) {
    Column(PortalCard.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, style = inter(15.sp, 500, Brand.body))
    }
}
