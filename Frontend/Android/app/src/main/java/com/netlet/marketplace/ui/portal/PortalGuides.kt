package com.netlet.marketplace.ui.portal

import com.netlet.marketplace.ui.components.ChevronGlyph
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.core.PhotoPrep
import com.netlet.marketplace.model.AdminGuide
import com.netlet.marketplace.model.AdminGuidePage
import com.netlet.marketplace.model.GuideContent
import com.netlet.marketplace.model.GuideRules
import com.netlet.marketplace.model.GuideStep
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.net.GuideApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.components.CalmField
import com.netlet.marketplace.ui.components.CalmRim
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.rememberOwnState
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * NetLet's guides — the iPhone's `PortalGuidesView` and the web's
 * `/admin/guides`: every guide, draft or published, newest change first, a
 * page at a time, and the way to start one.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PortalGuides(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var page by rememberOwnState("PortalGuides.page") { 1 }
    var list by rememberOwnState<AdminGuidePage?>("PortalGuides.list") { null }
    var failure by remember { mutableStateOf<Throwable?>(null) }

    suspend fun load() {
        try {
            list = app.client.call(GuideApi.list, GuideApi.Page(page))
            failure = null
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            if (list == null) failure = error
        }
    }

    LaunchedEffect(page) { load() }

    PortalFrame(go, app.t("guides.adminTitle"), app.t("guides.adminIntro")) {
        item(key = "new") { NavyButton(app.t("guides.new"), Modifier.fillMaxWidth()) { go.portal("/admin/guides/new") } }
        val shown = list
        when {
            shown == null && failure != null -> item(key = "failed") { LoadFailed(failure!!.asApiError()) { scope.launch { load() } } }
            shown == null -> items(3) { Skeleton(Modifier.fillMaxWidth().height(90.dp)) }
            shown.total == 0 -> item(key = "empty") {
                Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(app.t("guides.adminEmpty"), style = inter(16.sp, 700, Brand.navy))
                    Text(app.t("guides.adminEmptyNote"), style = inter(13.sp, 400, Brand.muted))
                }
            }
            else -> {
                items(shown.rows, key = { "g${it.id}" }) { guide -> GuideRow(app, guide) { go.portal("/admin/guides/${guide.id}") } }
                item(key = "pager") { Pager(shown.page, shown.pageSize, shown.total) { page = it } }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GuideRow(app: AppModel, guide: AdminGuide, open: () -> Unit) {
    val title = GuideRules.title(guide.title, guide.titleAr, app.language.isRightToLeft) ?: app.t("guides.untitled")
    Row(PortalCard.clickable(role = Role.Button, onClick = open).padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(Brand.tint).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
            Text("❐", style = inter(16.sp, 600, Brand.navy))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("⁨$title⁩", style = inter(15.sp, 600, Brand.navy))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusPill(app.t(if (guide.status == "published") "guides.published" else "guides.draft"), if (guide.status == "published") "good" else "neutral")
                Text(
                    app.t(if (guide.audience == "seller") "guides.forSellers" else "guides.forShoppers") + " · " +
                        app.t("guides.stepCount", "count" to guide.steps.size.toString()),
                    style = inter(12.sp, 400, Brand.muted), modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        Box(Modifier.clearAndSetSemantics { }) { ChevronGlyph(14.dp, Brand.muted) }
    }
}

/** A step's picture as the model drew it, made ready on the phone and kept nowhere until a person uses it. */
private class StepDrawing(val jpeg: ByteArray, val image: ImageBitmap)

/**
 * One guide, written in both languages — the iPhone's `PortalGuideEditorView`
 * and the web's `GuideEditor`: a model may draft the words and draw a step's
 * picture, and nothing is saved until Save or shown to anybody until Publish,
 * which asks the same rules the server does (`GuideRules.problems`).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PortalGuideEditor(go: Go, guideId: Int?) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val limits = app.reference.portal.guides
    var id by remember { mutableStateOf(guideId) }
    var loaded by remember { mutableStateOf(false) }
    var missing by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<Throwable?>(null) }
    var content by remember { mutableStateOf(GuideContent()) }
    var saved by remember { mutableStateOf(GuideContent()) }
    // One key per step, kept beside the steps, so what a step holds (a picture just drawn) follows it when it moves.
    var next by remember { mutableStateOf(1) }
    var keys by remember { mutableStateOf(listOf(0)) }
    var drawings by remember { mutableStateOf<Map<Int, StepDrawing>>(emptyMap()) }
    var status by remember { mutableStateOf("draft") }
    /** The guide's address on the shop, once saved. */
    var slug by remember { mutableStateOf<String?>(null) }
    var topic by remember { mutableStateOf("") }
    var aiAvailable by remember { mutableStateOf(false) }
    var drafting by remember { mutableStateOf(false) }
    var pendingDraft by remember { mutableStateOf<GuideContent?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun freshKeys(count: Int): List<Int> = List(count) { next++ }

    fun adopt(guide: AdminGuide) {
        id = guide.id
        status = guide.status
        slug = guide.slug
        saved = guide.content
        if (guide.content.steps.size != keys.size) keys = freshKeys(guide.content.steps.size)
        content = guide.content
    }

    fun use(draft: GuideContent) {
        content = draft
        keys = freshKeys(draft.steps.size)
        drawings = emptyMap()
    }

    suspend fun load() {
        val asked = guideId
        if (asked == null) {
            loaded = true
            return
        }
        try {
            adopt(app.client.call(GuideApi.get, GuideApi.Id(asked)))
            loaded = true
            failure = null
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            val api = error.asApiError()
            if (api is ApiError.Server && (api.code == "NOT_FOUND" || api.status == 404)) missing = true else failure = error
        }
    }

    LaunchedEffect(guideId) {
        load()
        aiAvailable = try { app.client.call(GuideApi.aiAvailable) } catch (error: Throwable) { if (error is CancellationException) throw error; false }
    }

    suspend fun save(): Boolean {
        busy = true
        return try {
            adopt(app.client.call(GuideApi.save, GuideApi.saving(id, content)))
            app.toast(app.t("guides.saved"))
            true
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            app.toast(saveRefusal(app, error))
            false
        } finally { busy = false }
    }

    fun setStatus(nextStatus: String) {
        val current = id ?: return
        if (busy) return
        scope.launch {
            if (nextStatus == "published" && content != saved && !save()) return@launch
            busy = true
            try {
                val answer = app.client.call(GuideApi.setStatus, GuideApi.Status(current, nextStatus))
                status = answer.status
                app.toast(app.t(if (nextStatus == "published") "guides.publishedNow" else "guides.unpublishedNow"))
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                app.toast(saveRefusal(app, error))
            } finally { busy = false }
        }
    }

    fun draft() {
        if (drafting || topic.isBlank()) return
        drafting = true
        scope.launch {
            try {
                val answer = app.client.call(GuideApi.draft, GuideApi.Topic(topic.trim(), content.audience))
                if (content.hasWords) pendingDraft = answer else use(answer)
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                app.toast(saveRefusal(app, error))
            } finally { drafting = false }
        }
    }

    fun setStep(key: Int, change: (GuideStep) -> GuideStep) {
        val index = keys.indexOf(key)
        if (index < 0 || index >= content.steps.size) return
        content = content.copy(steps = content.steps.toMutableList().apply { this[index] = change(this[index]) })
    }

    fun move(key: Int, by: Int) {
        val index = keys.indexOf(key)
        val to = index + by
        if (index < 0 || to !in keys.indices) return
        keys = keys.toMutableList().apply { add(to, removeAt(index)) }
        content = content.copy(steps = content.steps.toMutableList().apply { add(to, removeAt(index)) })
    }

    val title = GuideRules.title(content.title, content.titleAr, app.language.isRightToLeft)
    PortalFrame(go, title?.let { "⁨$it⁩" } ?: app.t("guides.new"), null) {
        when {
            missing -> item(key = "missing") {
                Column(PortalCard.padding(20.dp)) { Text(app.t("guides.notFound"), style = inter(15.sp, 500, Brand.body)) }
            }
            !loaded && failure != null -> item(key = "failed") { LoadFailed(failure!!.asApiError()) { scope.launch { load() } } }
            !loaded -> items(3) { Skeleton(Modifier.fillMaxWidth().height(140.dp)) }
            else -> {
                item(key = "status") {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatusPill(app.t(if (status == "published") "guides.published" else "guides.draft"), if (status == "published") "good" else "neutral")
                        // A published guide is one press from the page shoppers read.
                        val shown = slug
                        if (status == "published" && shown != null) OutlineButton(app.t("guides.viewOnShop")) { go.guide(shown) }
                    }
                }
                if (aiAvailable) item(key = "draft") {
                    GuideCard(app.t("guides.draftTitle")) {
                        Text(app.t("guides.draftNote"), style = inter(13.sp, 400, Brand.muted))
                        LabeledField(label = app.t("guides.topic"), value = topic, onChange = { topic = it.take(limits.topicMax) })
                        Text(app.t("guides.topicHint"), style = inter(12.sp, 400, Brand.muted))
                        OutlineButton(app.t(if (drafting) "guides.drafting" else "guides.draftButton"), enabled = topic.isNotBlank() && !drafting, onClick = ::draft)
                    }
                }
                item(key = "about") {
                    GuideCard(app.t("guides.aboutTitle")) {
                        Text(app.t("guides.audience"), style = inter(14.sp, 600, Brand.ink))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Chip(app.t("guides.forShoppers"), content.audience == "shopper") { content = content.copy(audience = "shopper") }
                            Chip(app.t("guides.forSellers"), content.audience == "seller") { content = content.copy(audience = "seller") }
                        }
                        LabeledField(label = app.t("guides.titleEn"), value = content.title, onChange = { content = content.copy(title = it.take(limits.titleMax)) })
                        LabeledField(label = app.t("guides.titleAr"), value = content.titleAr, onChange = { content = content.copy(titleAr = it.take(limits.titleMax)) })
                        Words("${app.t("guides.summaryEn")} (${app.t("admin.optional")})", content.summary) { content = content.copy(summary = it.take(limits.summaryMax)) }
                        Words("${app.t("guides.summaryAr")} (${app.t("admin.optional")})", content.summaryAr) { content = content.copy(summaryAr = it.take(limits.summaryMax)) }
                    }
                }
                val steps = keys.zip(content.steps)
                items(steps, key = { (key, _) -> "s$key" }) { (key, step) ->
                    val index = keys.indexOf(key)
                    StepCard(
                        app, index, keys.size, step, limits, aiAvailable,
                        drawing = drawings[key],
                        change = { change -> setStep(key, change) },
                        drew = { picture -> drawings = if (picture == null) drawings - key else drawings + (key to picture) },
                        move = { by -> move(key, by) },
                        remove = { removing = key },
                    )
                }
                if (content.steps.size < limits.maxSteps) item(key = "add-step") {
                    OutlineButton(app.t("guides.addStep"), Modifier.fillMaxWidth()) {
                        content = content.copy(steps = content.steps + GuideStep())
                        keys = keys + next++
                    }
                }
                item(key = "publish") {
                    val problems = GuideRules.problems(content)
                    GuideCard(app.t("guides.publishTitle")) {
                        Text(app.t(if (status == "published") "guides.publishedNote" else "guides.publishNote"), style = inter(13.sp, 400, Brand.muted))
                        when {
                            id == null -> StoreNotice(app.t("guides.saveFirst"))
                            problems.isNotEmpty() -> StoreNotice(problems.joinToString("\n") { "• ${app.t(it)}" }, warning = true)
                            status == "draft" -> Text(app.t("guides.ready"), style = inter(13.sp, 600, Brand.success))
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            NavyButton(app.t("guides.save"), enabled = !busy && (content != saved || id == null)) { scope.launch { save() } }
                            if (id != null && status == "published") OutlineButton(app.t("guides.unpublish"), enabled = !busy) { setStatus("draft") }
                            if (id != null && status == "draft") OutlineButton(app.t("guides.publish"), enabled = !busy && problems.isEmpty()) { setStatus("published") }
                            if (id != null) DangerButton(app.t("guides.delete"), enabled = !busy) { deleting = true }
                        }
                    }
                }
            }
        }
    }

    pendingDraft?.let { draft ->
        AskFirst(app.t("guides.replaceTitle"), app.t("guides.replaceBody"), app.t("guides.replaceConfirm"), danger = true, onDismiss = { pendingDraft = null }) {
            use(draft)
            pendingDraft = null
        }
    }
    removing?.let { key ->
        AskFirst(app.t("remove.formTitle"), app.t("remove.formBody"), app.t("remove.confirm"), danger = true, onDismiss = { removing = null }) {
            removing = null
            val index = keys.indexOf(key)
            if (index >= 0 && keys.size > 1) {
                keys = keys.filterIndexed { i, _ -> i != index }
                content = content.copy(steps = content.steps.filterIndexed { i, _ -> i != index })
                drawings = drawings - key
            }
        }
    }
    if (deleting) {
        AskFirst(
            app.t("guides.deleteTitle"), app.t(if (status == "published") "guides.deleteBodyPublished" else "guides.deleteBody"),
            app.t("guides.delete"), danger = true, onDismiss = { deleting = false },
        ) {
            deleting = false
            val current = id ?: return@AskFirst
            busy = true
            scope.launch {
                try {
                    app.client.call(GuideApi.delete, GuideApi.Id(current))
                    app.toast(app.t("guides.deleted"))
                    go.back()
                } catch (error: Throwable) {
                    if (error is CancellationException) throw error
                    app.toast(saveRefusal(app, error))
                } finally { busy = false }
            }
        }
    }
}

/**
 * One step of a guide: its words in both languages and its picture — one of
 * NetLet's own uploads, from the phone or drawn by the model and kept only
 * once a person picks it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StepCard(
    app: AppModel,
    index: Int,
    count: Int,
    step: GuideStep,
    limits: GuideRules.Limits,
    drawable: Boolean,
    drawing: StepDrawing?,
    change: ((GuideStep) -> GuideStep) -> Unit,
    drew: (StepDrawing?) -> Unit,
    move: (Int) -> Unit,
    remove: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var drawingNow by remember { mutableStateOf(false) }
    var uploading by remember { mutableStateOf(false) }
    // Draw pressed on a step with no title: said beside it.
    var drawUnsaid by remember { mutableStateOf(false) }

    fun mediaRefusal(error: Throwable, fallback: String) {
        val key = if (error is PhotoPrep.Problem) error.message.orEmpty() else error.asApiError().sayKey
        app.toast(app.t(if (key.isEmpty() || key == "error.serverProblem") fallback else key))
    }

    // The picture is asked for in English where the step has it, as the web does.
    fun draw() {
        if ((step.title + step.titleAr).isBlank()) { drawUnsaid = true; return }
        drawUnsaid = false
        drawingNow = true
        scope.launch {
            try {
                val answer = app.client.call(GuideApi.picture, GuideApi.StepWords(step.title.ifEmpty { step.titleAr }, step.body.ifEmpty { step.bodyAr }))
                val bytes = Base64.decode(answer.data, Base64.DEFAULT)
                val (jpeg, image) = withContext(Dispatchers.Default) {
                    val jpeg = PhotoPrep.jpeg(bytes, app.reference.rules.media)
                    jpeg to (BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)?.asImageBitmap() ?: throw PhotoPrep.Problem.Unreadable)
                }
                drew(StepDrawing(jpeg, image))
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                mediaRefusal(error, "media.notAnImage")
            } finally { drawingNow = false }
        }
    }

    fun store(jpeg: ByteArray, after: () -> Unit) {
        uploading = true
        scope.launch {
            try {
                val url = app.client.upload("/api/media", "image/jpeg", jpeg, "media.failed").url
                change { it.copy(imageUrl = url) }
                after()
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                mediaRefusal(error, "media.failed")
            } finally { uploading = false }
        }
    }

    fun upload(uri: Uri) {
        uploading = true
        scope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } } ?: throw PhotoPrep.Problem.Unreadable
                val jpeg = withContext(Dispatchers.Default) { PhotoPrep.jpeg(bytes, app.reference.rules.media) }
                uploading = false
                store(jpeg) { app.toast(app.t("guides.pictureAdded")) }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                uploading = false
                mediaRefusal(error, "media.notAnImage")
            }
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(::upload) }

    val heading = GuideRules.title(step.title, step.titleAr, app.language.isRightToLeft) ?: app.t("guides.stepN", "n" to (index + 1).toString())
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(26.dp).clip(CircleShape).background(Brand.navyFill).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
                Text("${index + 1}", style = inter(13.sp, 700, androidx.compose.ui.graphics.Color.White))
            }
            Text("⁨$heading⁩", style = inter(16.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        }
        LabeledField(label = app.t("guides.stepTitleEn"), value = step.title, onChange = { value -> change { it.copy(title = value.take(limits.stepTitleMax)) } })
        LabeledField(label = app.t("guides.stepTitleAr"), value = step.titleAr, onChange = { value -> change { it.copy(titleAr = value.take(limits.stepTitleMax)) } })
        Words(app.t("guides.stepBodyEn"), step.body) { value -> change { it.copy(body = value.take(limits.stepBodyMax)) } }
        Words(app.t("guides.stepBodyAr"), step.bodyAr) { value -> change { it.copy(bodyAr = value.take(limits.stepBodyMax)) } }
        Text(app.t("guides.picture"), style = inter(14.sp, 600, Brand.ink))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(112.dp).clip(RoundedCornerShape(12.dp)).background(Brand.tint).border(1.dp, Brand.cardLine, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    drawing != null -> Image(drawing.image, app.t("guides.drawnAlt"), Modifier.size(112.dp), contentScale = ContentScale.Crop)
                    step.imageUrl != null -> RemotePhoto(step.imageUrl, null, Modifier.size(112.dp), fill = true)
                    else -> Text(app.t("guides.noPicture"), style = inter(12.sp, 500, Brand.muted), modifier = Modifier.padding(8.dp))
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (drawing != null) {
                    Text(app.t("guides.drawnNote"), style = inter(12.sp, 400, Brand.muted))
                    NavyButton(app.t("guides.useDrawn"), enabled = !uploading) { store(drawing.jpeg) { drew(null) } }
                    OutlineButton(app.t("guides.discardDrawn"), enabled = !uploading) { drew(null) }
                } else {
                    if (drawable) OutlineButton(app.t(if (drawingNow) "guides.drawing" else "guides.draw"), enabled = !drawingNow, onClick = ::draw)
                    OutlineButton(app.t(if (uploading) "storeDocs.uploading" else "media.upload"), enabled = !uploading) {
                        pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                    if (step.imageUrl != null) DangerButton(app.t("guides.removePicture")) { change { it.copy(imageUrl = null) } }
                    if (drawUnsaid && (step.title + step.titleAr).isBlank()) Text(app.t("guides.drawNeedsTitle"), style = inter(13.sp, 600, Brand.danger))
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlineButton("↑", Modifier.semantics { contentDescription = app.t("guides.moveUp") }, enabled = index > 0) { move(-1) }
            OutlineButton("↓", Modifier.semantics { contentDescription = app.t("guides.moveDown") }, enabled = index < count - 1) { move(1) }
            DangerButton(app.t("guides.removeStep"), enabled = count > 1, onClick = remove)
        }
    }
}

@Composable
private fun GuideCard(title: String, content: @Composable () -> Unit) {
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = inter(16.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        content()
    }
}

/** A box of several lines with its label above, for a summary or a step's words. */
@Composable
private fun Words(label: String, value: String, onChange: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = inter(14.sp, 600, Brand.ink))
        BasicTextField(
            value = value,
            onValueChange = onChange,
            textStyle = inter(15.sp, 400, Brand.ink).copy(textDirection = androidx.compose.ui.text.style.TextDirection.Content),
            cursorBrush = SolidColor(Brand.navy),
            modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp).clip(RoundedCornerShape(14.dp)).background(CalmField)
                .border(1.dp, CalmRim, RoundedCornerShape(14.dp)).semantics { contentDescription = label }.padding(14.dp),
        )
    }
}
