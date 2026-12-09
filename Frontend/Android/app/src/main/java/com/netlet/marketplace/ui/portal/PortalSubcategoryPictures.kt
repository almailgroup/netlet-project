package com.netlet.marketplace.ui.portal

import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.core.Department
import com.netlet.marketplace.core.PhotoPrep
import com.netlet.marketplace.core.Subcategory
import com.netlet.marketplace.net.SubcategoryPictureApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.components.assetBitmap
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The edge a kept subcategory picture is made, square (`SUBCATEGORY_PICTURE_EDGE`). */
internal const val SUBCATEGORY_PICTURE_EDGE = 384

/** A picture drawn or chosen and not kept yet: the JPEG that would go up, and what is drawn. */
private class PictureDraft(val jpeg: ByteArray, val image: ImageBitmap)

/**
 * The subcategories' pictures — the iPhone's `PortalSubcategoryPicturesView`
 * and the web's `/admin/subcategory-pictures`: one card a department, a row a
 * subcategory, showing what the shop shows now — the picture kept here, or the
 * subcategory's original, carried in the app — and, beside it, what was just
 * drawn, which goes nowhere until Keep is pressed. Each drawing is sent the
 * department's own art as the style to match; a picture can also be chosen
 * from the phone, which is how the page works with no gateway. Removing a kept
 * picture brings the original back, after a question.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PortalSubcategoryPictures(go: Go) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pictures by remember { mutableStateOf<Map<String, String>?>(null) }
    var drawable by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<Throwable?>(null) }
    val drafts = remember { mutableStateMapOf<String, PictureDraft>() }
    val busy = remember { mutableStateMapOf<String, String>() }
    var removing by remember { mutableStateOf<Pair<Department, Subcategory>?>(null) }
    var choosingFor by remember { mutableStateOf<Pair<Department, Subcategory>?>(null) }
    val departments = app.reference.departments.filter { it.subcategories.isNotEmpty() }

    suspend fun load() {
        try {
            pictures = app.client.call(SubcategoryPictureApi.list)
            drawable = try { app.client.call(SubcategoryPictureApi.drawable) } catch (error: Throwable) {
                if (error is CancellationException) throw error
                false
            }
            failure = null
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            if (pictures == null) failure = error
        }
    }

    fun refusal(error: Throwable): String {
        val key = if (error is PhotoPrep.Problem) error.message.orEmpty() else error.asApiError().sayKey
        return if (key.isEmpty() || key == "error.serverProblem") "media.failed" else key
    }

    fun keep(department: Department, sub: Subcategory, picture: PictureDraft) {
        val key = "${department.slug}/${sub.slug}"
        busy[key] = "keeping"
        scope.launch {
            try {
                val stored = app.client.upload("/api/media", "image/jpeg", picture.jpeg, "media.failed")
                pictures = app.client.call(SubcategoryPictureApi.set, SubcategoryPictureApi.setting(department.slug, sub.slug, stored.url))
                drafts.remove(key)
                app.toast(app.t("subpics.kept", "name" to "⁨${sub.name(app.language)}⁩"))
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                app.toast(app.t(refusal(error)))
            } finally { busy.remove(key) }
        }
    }

    fun draw(department: Department, sub: Subcategory) {
        val key = "${department.slug}/${sub.slug}"
        busy[key] = "drawing"
        scope.launch {
            try {
                // A department whose pictures have not arrived is drawn in the style of one that has (`styleArtFor`).
                val style = if (department.art) department.slug else departments.firstOrNull { it.art }?.slug ?: department.slug
                val reference = app.reference.departmentArt(style)?.let { path ->
                    withContext(Dispatchers.IO) { runCatching { context.assets.open(path).use { it.readBytes() } }.getOrNull() }
                }?.let { "image/webp" to Base64.encodeToString(it, Base64.NO_WRAP) }
                val answer = app.client.call(SubcategoryPictureApi.draw, SubcategoryPictureApi.drawing(department.slug, sub.slug, reference))
                val bytes = Base64.decode(answer.data, Base64.DEFAULT)
                drafts[key] = withContext(Dispatchers.Default) { prepare(app, bytes) }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                val said = error.asApiError().sayKey
                app.toast("${sub.name(app.language)}: ${app.t(if (said == "error.serverProblem") "drawing.failed" else said)}")
            } finally { busy.remove(key) }
        }
    }

    fun upload(uri: Uri) {
        val (department, sub) = choosingFor ?: return
        choosingFor = null
        val key = "${department.slug}/${sub.slug}"
        busy[key] = "keeping"
        scope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } } ?: throw PhotoPrep.Problem.Unreadable
                val picture = withContext(Dispatchers.Default) { prepare(app, bytes) }
                busy.remove(key)
                keep(department, sub, picture)
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                busy.remove(key)
                app.toast(app.t(refusal(error)))
            }
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) upload(uri) else choosingFor = null }

    LaunchedEffect(Unit) { load() }

    PortalFrame(go, app.t("subpics.title"), app.t("subpics.intro")) {
        val kept = pictures
        when {
            kept == null && failure != null -> item(key = "failed") { LoadFailed(failure!!.asApiError()) { scope.launch { load() } } }
            kept == null -> items(3) { Skeleton(Modifier.fillMaxWidth().height(160.dp)) }
            else -> {
                if (drafts.isNotEmpty()) item(key = "keep-all") {
                    NavyButton(app.t("subpics.keepDrawn")) {
                        departments.forEach { department ->
                            department.subcategories.forEach { sub -> drafts["${department.slug}/${sub.slug}"]?.let { keep(department, sub, it) } }
                        }
                    }
                }
                if (!drawable) item(key = "off") { StoreNotice(app.t("subpics.offNote"), warning = true) }
                items(departments, key = { "d-${it.slug}" }) { department ->
                    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            assetBitmap(app.reference.departmentArt(department.slug))?.let {
                                Image(it, null, contentScale = ContentScale.Fit, modifier = Modifier.size(44.dp, 33.dp))
                            }
                            Text(app.t(department.label), style = inter(16.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
                        }
                        department.subcategories.forEachIndexed { index, sub ->
                            if (index > 0) HorizontalDivider(color = Brand.cardLine)
                            val key = "${department.slug}/${sub.slug}"
                            SubcategoryRow(
                                app, department, sub, kept[key], drafts[key], busy[key], drawable,
                                draw = { draw(department, sub) },
                                keep = { drafts[key]?.let { keep(department, sub, it) } },
                                discard = { drafts.remove(key) },
                                choose = {
                                    choosingFor = department to sub
                                    pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                },
                                remove = { removing = department to sub },
                            )
                        }
                    }
                }
            }
        }
    }

    removing?.let { (department, sub) ->
        AskFirst(app.t("remove.pictureTitle"), app.t("remove.pictureBody", "name" to "⁨${sub.name(app.language)}⁩"), app.t("subpics.remove"), danger = true, onDismiss = { removing = null }) {
            removing = null
            val key = "${department.slug}/${sub.slug}"
            busy[key] = "removing"
            scope.launch {
                try {
                    pictures = app.client.call(SubcategoryPictureApi.set, SubcategoryPictureApi.setting(department.slug, sub.slug, null))
                    app.toast(app.t("subpics.removed", "name" to "⁨${sub.name(app.language)}⁩"))
                } catch (error: Throwable) {
                    if (error is CancellationException) throw error
                    app.toast(app.t(refusal(error)))
                } finally { busy.remove(key) }
            }
        }
    }
}

/** A picture made square on the phone, as the shop keeps it. */
private fun prepare(app: AppModel, bytes: ByteArray): PictureDraft {
    val jpeg = PhotoPrep.square(bytes, SUBCATEGORY_PICTURE_EDGE, app.reference.rules.media)
    val image = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)?.asImageBitmap() ?: throw PhotoPrep.Problem.Unreadable
    return PictureDraft(jpeg, image)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubcategoryRow(
    app: AppModel,
    department: Department,
    sub: Subcategory,
    kept: String?,
    draft: PictureDraft?,
    busy: String?,
    drawable: Boolean,
    draw: () -> Unit,
    keep: () -> Unit,
    discard: () -> Unit,
    choose: () -> Unit,
    remove: () -> Unit,
) {
    val name = sub.name(app.language)
    val original = app.reference.subcategoryArt(department.slug, sub.slug)
    val working = busy != null
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("⁨$name⁩", style = inter(14.sp, 700, Brand.navy))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile(app.t(if (kept != null) "subpics.onShop" else if (original != null) "subpics.original" else "subpics.iconOnly")) {
                val described = app.t("subpics.keptAlt", "name" to "⁨$name⁩")
                when {
                    kept != null -> RemotePhoto(kept, described, Modifier.fillMaxSize())
                    original != null -> assetBitmap(original)?.let { Image(it, described, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
                    else -> Unit
                }
            }
            if (draft != null || busy == "drawing") {
                Tile(app.t(if (draft == null) "subpics.drawing" else "subpics.drawn"), dashed = true) {
                    if (draft != null) Image(draft.image, app.t("subpics.draftAlt", "name" to "⁨$name⁩"), contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    else CircularProgressIndicator(color = Brand.navy, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (draft != null) {
                Named(app.t("subpics.keepName", "name" to name)) { NavyButton(app.t("subpics.keep"), enabled = !working, onClick = keep) }
                Named(app.t("subpics.drawAgainName", "name" to name)) { OutlineButton(app.t("subpics.drawAgain"), enabled = drawable && !working, onClick = draw) }
                Named(app.t("subpics.discardName", "name" to name)) { OutlineButton(app.t("subpics.discard"), enabled = !working, onClick = discard) }
            } else {
                Named(app.t(if (kept == null) "subpics.drawName" else "subpics.drawAgainName", "name" to name)) {
                    OutlineButton(app.t(if (kept == null) "subpics.draw" else "subpics.drawAgain"), enabled = drawable && !working, onClick = draw)
                }
                Named(app.t("subpics.uploadName", "name" to name)) { OutlineButton(app.t("subpics.upload"), enabled = !working, onClick = choose) }
                if (kept != null) Named(app.t("subpics.removeName", "name" to name)) { DangerButton(app.t("subpics.remove"), enabled = !working, onClick = remove) }
            }
        }
    }
}

/** A button named for the subcategory it acts on, so a screen reader tells a page of them apart. */
@Composable
private fun Named(name: String, content: @Composable () -> Unit) {
    Box(Modifier.semantics(mergeDescendants = true) { contentDescription = name }) { content() }
}

@Composable
private fun Tile(caption: String, dashed: Boolean = false, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            Modifier.size(88.dp).clip(RoundedCornerShape(12.dp)).background(androidx.compose.ui.graphics.Color.White)
                .border(1.dp, if (dashed) Brand.navy.copy(alpha = 0.4f) else Brand.cardLine, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) { content() }
        Text(caption, style = inter(12.sp, 400, Brand.muted), modifier = Modifier.width(120.dp))
    }
}
