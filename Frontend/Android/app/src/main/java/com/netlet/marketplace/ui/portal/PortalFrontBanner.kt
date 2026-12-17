package com.netlet.marketplace.ui.portal

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.core.PhotoPrep
import com.netlet.marketplace.model.FrontBanner
import com.netlet.marketplace.model.FrontBannerRules
import com.netlet.marketplace.net.FrontBannerApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where the first picture's row stands in the page's list: after the heading, the shape note and the count. */
private const val FIRST_ROW = 3

/** One picture as the page holds it: what is typed stays as typed until Save. */
private class BannerDraft(val id: Long, val picture: String, link: String, nameEn: String, nameAr: String) {
    var link by mutableStateOf(link)
    var nameEn by mutableStateOf(nameEn)
    var nameAr by mutableStateOf(nameAr)

    fun banner(rules: FrontBannerRules) = FrontBanner(picture, rules.cleanLink(link), rules.cleanName(nameEn), rules.cleanName(nameAr))
}

/**
 * The home page's banner — the web's `/admin/home-banner` and the iPhone's
 * `PortalFrontBannerView`, on the owner's word ("let the admin upload images
 * or an image, customized banner"): the pictures in the big tile at the top
 * of the home page, in their order. A picture from the phone is cut to 16:10
 * on the phone (`PhotoPrep.banner`) and uploaded as one of NetLet's photos;
 * each can open a page on the shop and be named in both languages for a
 * screen reader. Nothing reaches the home page until Save, which sends the
 * whole list; a link that is not a page on the shop and a name over the
 * server's length are said under their boxes with the press.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PortalFrontBanner(go: Go) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rules = app.reference.portal.frontBanner
    val drafts = remember { mutableStateListOf<BannerDraft>() }
    var loaded by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<Throwable?>(null) }
    var uploading by remember { mutableStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    var tried by remember { mutableStateOf(false) }
    var changed by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<BannerDraft?>(null) }
    var nextId by remember { mutableStateOf(0L) }
    val list = rememberLazyListState()

    fun draftOf(banner: FrontBanner) = BannerDraft(nextId++, banner.picture, banner.link.orEmpty(), banner.nameEn.orEmpty(), banner.nameAr.orEmpty())

    suspend fun load() {
        try {
            val list = app.client.call(FrontBannerApi.list)
            drafts.clear()
            drafts.addAll(list.map(::draftOf))
            loaded = true
            failure = null
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            if (!loaded) failure = error
        }
    }

    fun refusal(error: Throwable): String {
        if (error is PhotoPrep.Problem.BannerTooSmall) return "homeBanner.tooSmall"
        val key = if (error is PhotoPrep.Problem) error.message.orEmpty() else error.asApiError().sayKey
        return if (key.isEmpty() || key == "error.serverProblem") "media.failed" else key
    }

    fun add(uris: List<Uri>) {
        val room = rules.max - drafts.size
        if (room <= 0) { app.toast(app.t("homeBanner.tooMany")); return }
        uris.take(room).forEach { uri ->
            uploading += 1
            scope.launch {
                try {
                    val bytes = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } } ?: throw PhotoPrep.Problem.Unreadable
                    val jpeg = withContext(Dispatchers.Default) { PhotoPrep.banner(bytes, rules.aspect, rules.minWidth, rules.maxWidth) }
                    val stored = app.client.upload("/api/media", "image/jpeg", jpeg, "media.failed")
                    if (drafts.size < rules.max) {
                        drafts.add(BannerDraft(nextId++, stored.url, "", "", ""))
                        changed = true
                    }
                } catch (error: Throwable) {
                    if (error is CancellationException) throw error
                    app.toast(app.t(refusal(error)))
                } finally { uploading -= 1 }
            }
        }
        if (uris.size > room) app.toast(app.t("homeBanner.tooMany"))
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(rules.max)) { uris -> if (uris.isNotEmpty()) add(uris) }

    fun problems(draft: BannerDraft): Triple<String?, String?, String?> {
        val banner = draft.banner(rules)
        return Triple(rules.linkProblem(banner.link), rules.nameProblem(banner.nameEn), rules.nameProblem(banner.nameAr))
    }

    fun save() {
        tried = true
        val first = drafts.indexOfFirst { problems(it).toList().any { problem -> problem != null } }
        if (first >= 0) {
            // Save is at the page's foot, the problem up with its picture: bring that picture into view.
            scope.launch { list.scrollToItem(FIRST_ROW + first) }
            return
        }
        saving = true
        scope.launch {
            try {
                val kept = app.client.call(FrontBannerApi.set, FrontBannerApi.setting(drafts.map { it.banner(rules) }))
                drafts.clear()
                drafts.addAll(kept.map(::draftOf))
                changed = false
                tried = false
                app.toast(app.t("homeBanner.saved"))
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                val key = error.asApiError().sayKey
                app.toast(app.t(if (key == "error.serverProblem") "admin.saveFailed" else key))
            } finally { saving = false }
        }
    }

    LaunchedEffect(Unit) { load() }

    PortalFrame(go, app.t("homeBanner.title"), app.t("homeBanner.intro"), state = list) {
        when {
            !loaded && failure != null -> item(key = "failed") { LoadFailed(failure!!.asApiError()) { scope.launch { load() } } }
            !loaded -> items(2) { Skeleton(Modifier.fillMaxWidth().height(200.dp)) }
            else -> {
                item(key = "shape") { StoreNotice(app.t("homeBanner.shapeNote")) }
                item(key = "count") {
                    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(app.t("homeBanner.count", "count" to drafts.size, "max" to rules.max), style = inter(15.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
                        if (drafts.isEmpty()) Text(app.t("homeBanner.empty"), style = inter(14.sp, 400, Brand.muted))
                        NavyButton(
                            app.t(if (uploading > 0) "homeBanner.uploading" else "homeBanner.add"),
                            Modifier.testTag("home-banner-add"),
                            enabled = uploading == 0 && drafts.size < rules.max && !saving,
                        ) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    }
                }
                itemsIndexed(drafts, key = { _, draft -> "b-${draft.id}" }) { index, draft ->
                    BannerRow(
                        app, rules, draft, index, drafts.size, if (tried) problems(draft) else Triple(null, null, null), !saving,
                        move = { by ->
                            val to = index + by
                            if (to in drafts.indices) { drafts.add(to, drafts.removeAt(index)); changed = true }
                        },
                        edited = { changed = true },
                        remove = { removing = draft },
                    )
                }
                item(key = "save") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (changed) Text(app.t("homeBanner.unsaved"), style = inter(13.sp, 400, Brand.muted))
                        NavyButton(app.t("homeBanner.save"), Modifier.fillMaxWidth().testTag("home-banner-save"), enabled = !saving && uploading == 0) { save() }
                    }
                }
            }
        }
    }

    removing?.let { draft ->
        AskFirst(app.t("homeBanner.removeTitle"), app.t("homeBanner.removeBody"), app.t("homeBanner.remove"), danger = true, onDismiss = { removing = null }) {
            removing = null
            drafts.remove(draft)
            changed = true
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BannerRow(
    app: AppModel,
    rules: FrontBannerRules,
    draft: BannerDraft,
    index: Int,
    count: Int,
    problems: Triple<String?, String?, String?>,
    enabled: Boolean,
    move: (Int) -> Unit,
    edited: () -> Unit,
    remove: () -> Unit,
) {
    val title = app.t("homeBanner.item", "n" to index + 1)
    Column(PortalCard.padding(16.dp).testTag("home-banner-row"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = inter(15.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        RemotePhoto(draft.picture, draft.banner(rules).name(app.language), Modifier.fillMaxWidth().aspectRatio(rules.aspect.toFloat()).clip(RoundedCornerShape(14.dp)), fill = true)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            OutlineButton("↑", Modifier.semantics { contentDescription = "${app.t("homeBanner.moveUp")}: $title" }, enabled = enabled && index > 0) { move(-1) }
            OutlineButton("↓", Modifier.semantics { contentDescription = "${app.t("homeBanner.moveDown")}: $title" }, enabled = enabled && index < count - 1) { move(1) }
            Row(Modifier.semantics(mergeDescendants = true) { contentDescription = "${app.t("homeBanner.remove")}: $title" }) {
                DangerButton(app.t("homeBanner.remove"), enabled = enabled, onClick = remove)
            }
        }
        LabeledField(app.t("homeBanner.link"), draft.link, { draft.link = it; edited() }, problem = problems.first?.let { app.t(it) }, placeholder = rules.defaultLink, ltr = true)
        Text(app.t("homeBanner.linkHint"), style = inter(12.sp, 400, Brand.muted))
        LabeledField(app.t("homeBanner.nameEn"), draft.nameEn, { draft.nameEn = it; edited() }, problem = problems.second?.let { app.t(it) }, ltr = true)
        LabeledField(app.t("homeBanner.nameAr"), draft.nameAr, { draft.nameAr = it; edited() }, problem = problems.third?.let { app.t(it) }, rtl = true)
        Text(app.t("homeBanner.nameHint"), style = inter(12.sp, 400, Brand.muted))
    }
}
