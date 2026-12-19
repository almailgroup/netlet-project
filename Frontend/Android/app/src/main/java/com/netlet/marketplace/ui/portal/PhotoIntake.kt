package com.netlet.marketplace.ui.portal

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.core.PhotoFixer
import com.netlet.marketplace.core.PhotoPrep
import com.netlet.marketplace.core.PreparedPhoto
import com.netlet.marketplace.net.MediaApi
import com.netlet.marketplace.net.UploadedPhoto
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.SparkleGlyph
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A picture on its way onto a product, with where it came from: the maker's address, for a maker's image. */
class PhotoIntake(val bytes: ByteArray, val source: String? = null)

/** The versions a seller chooses between, in the order they are made. */
private enum class Version { TAKEN, FIXED, CLEANED }

/**
 * "Which version should go on the product?" — the iPhone's `PhotoChoiceSheet`,
 * the web's before and after (3.3.4): the photo as it was taken, the same
 * photo with the automatic fixes ([PhotoFixer]), and, where a model can be
 * asked, NetLet AI's square copy, asked for at once and chosen when it comes.
 * The seller looks at them side by side and one press adds the one chosen;
 * nothing is stored before that.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoChoiceSheet(intake: PhotoIntake, onClose: () -> Unit, added: (UploadedPhoto, ByteArray) -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val rules = app.reference.rules.media
    var taken by remember(intake) { mutableStateOf<PreparedPhoto?>(null) }
    var fixed by remember(intake) { mutableStateOf<PreparedPhoto?>(null) }
    var cleaned by remember(intake) { mutableStateOf<PreparedPhoto?>(null) }
    var chosen by remember(intake) { mutableStateOf(Version.TAKEN) }
    var preparing by remember(intake) { mutableStateOf(true) }
    var cleaning by remember(intake) { mutableStateOf(false) }
    var uploading by remember(intake) { mutableStateOf(false) }
    /** A message key said under the pictures. */
    var problem by remember(intake) { mutableStateOf<String?>(null) }
    var aiOn by remember(intake) { mutableStateOf(false) }

    fun photo(version: Version): PreparedPhoto? = when (version) {
        Version.TAKEN -> taken
        Version.FIXED -> fixed
        Version.CLEANED -> cleaned
    }

    suspend fun clean() {
        val plain = taken ?: return
        if (cleaning) return
        cleaning = true
        problem = null
        try {
            // The route takes a little over a megabyte; a heavier photo goes lighter.
            val small = if (plain.jpeg.size <= 1_000_000) plain.jpeg else withContext(Dispatchers.Default) { PhotoFixer.recompress(plain.jpeg, 60) }
            val drawn = app.client.exchangeFile("/api/media/ai-clean", "image/jpeg", small, "drawing.failed")
            // Square for a card, padded and never cut, if the model kept the photo's shape.
            cleaned = withContext(Dispatchers.Default) { PhotoFixer.prepare(drawn, fix = false, square = true, rules = rules) }
            chosen = Version.CLEANED
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            val key = if (failure is PhotoPrep.Problem) "drawing.failed" else failure.asApiError().sayKey
            problem = if (key == "error.serverProblem" || key == "error.invalidInput") "drawing.failed" else key
        } finally { cleaning = false }
    }

    LaunchedEffect(intake) {
        try {
            taken = withContext(Dispatchers.Default) { PhotoFixer.prepare(intake.bytes, fix = false, rules = rules) }
            // The fixes are an offer: a photo they cannot be made for keeps its plain copy.
            fixed = runCatching { withContext(Dispatchers.Default) { PhotoFixer.prepare(intake.bytes, fix = true, rules = rules) } }.getOrNull()
            chosen = if (fixed?.changed == true) Version.FIXED else Version.TAKEN
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            problem = when {
                failure is PhotoPrep.Problem.TooSmall -> if (intake.source == null) "media.tooSmall" else "manufacturer.tooSmall"
                else -> if (intake.source == null) "media.notAnImage" else "manufacturer.notAnImage"
            }
        }
        preparing = false
        aiOn = runCatching { app.client.call(MediaApi.aiAvailable) }.getOrDefault(false)
        // NetLet AI's square copy is asked for at once and chosen when it comes, on the
        // owner's word; the seller can still pick the photo as taken.
        if (aiOn && taken != null) clean()
    }

    fun add() {
        val picked = photo(chosen) ?: return
        if (uploading) return
        uploading = true
        problem = null
        scope.launch {
            try {
                val headers = intake.source?.let { mapOf("X-NetLet-Source" to it) } ?: emptyMap()
                val stored = app.client.postFile("/api/media", "image/jpeg", picked.jpeg, headers, "media.failed", UploadedPhoto.serializer())
                added(stored, picked.jpeg)
                onClose()
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
                val key = failure.asApiError().sayKey
                problem = if (key == "error.serverProblem") "media.failed" else key
            } finally { uploading = false }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!uploading) onClose() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Brand.ground,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()
                .padding(horizontal = 20.dp).padding(bottom = 20.dp).testTag("photo-choice"),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SheetTop(app.t("media.chooseTitle"), app.t("media.cancel"), enabled = !uploading, onClose = onClose)
            when {
                preparing -> Row(
                    Modifier.fillMaxWidth().heightIn(min = 160.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                ) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = Brand.navy, strokeWidth = 2.dp)
                    Text(app.t("media.preparing"), style = inter(15.sp, 400, Brand.body))
                }
                taken == null -> Text(
                    app.t(problem ?: "media.notAnImage"), style = inter(15.sp, 400, Brand.danger),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp).testTag("photo-choice-problem"),
                )
                else -> {
                    val offered = buildList {
                        add(Version.TAKEN)
                        if (fixed?.changed == true) add(Version.FIXED)
                        if (cleaned != null) add(Version.CLEANED)
                    }
                    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        offered.forEach { version ->
                            val name = app.t(
                                when (version) {
                                    Version.TAKEN -> if (intake.source == null) "media.useTaken" else "media.useOriginal"
                                    Version.FIXED -> "media.useFixed"
                                    Version.CLEANED -> "media.useAi"
                                },
                            )
                            VersionTile(photo(version), name, chosen == version, Modifier.weight(1f)) { chosen = version }
                        }
                    }
                    Text(note(app, chosen, fixed), style = inter(13.sp, 400, Brand.body), modifier = Modifier.testTag("photo-choice-note"))
                    if (aiOn && cleaned == null) {
                        if (cleaning) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CircularProgressIndicator(Modifier.size(16.dp), color = Brand.navy, strokeWidth = 2.dp)
                                Text(app.t("media.aiCleaning"), style = inter(14.sp, 600, Brand.ink))
                            }
                        } else {
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).border(1.dp, Brand.cardLine, RoundedCornerShape(12.dp))
                                    .clickable(enabled = !uploading) { scope.launch { clean() } }
                                    .semantics { role = Role.Button }.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            ) {
                                SparkleGlyph(16.dp, Brand.navy)
                                Text(app.t("media.aiClean"), style = inter(15.sp, 600, Brand.navy))
                            }
                        }
                    }
                    problem?.let {
                        Text(
                            app.t(it), style = inter(13.sp, 600, Brand.danger),
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("photo-choice-problem"),
                        )
                    }
                    NavyButton(app.t("media.add"), Modifier.fillMaxWidth().testTag("photo-choice-add"), enabled = !uploading && !cleaning) { add() }
                }
            }
        }
    }
}

/** What the chosen version is: which fixes it got, or that it needed none, and for the model's version whose it is and what to check. */
private fun note(app: AppModel, chosen: Version, fixed: PreparedPhoto?): String = when {
    chosen == Version.CLEANED -> app.t("media.aiNote")
    fixed != null && fixed.changed -> app.t("media.fixedThese", "fixes" to app.list(fixed.fixes.map { app.t(it.labelKey) }))
    else -> app.t("media.nothingToFix")
}

@Composable
private fun VersionTile(photo: PreparedPhoto?, name: String, on: Boolean, modifier: Modifier, choose: () -> Unit) {
    val picture = rememberPreview(photo?.jpeg)
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).selectable(selected = on, role = Role.RadioButton, onClick = choose),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(Brand.photoFrame)
                .border(if (on) 2.dp else 1.dp, if (on) Brand.navy else Brand.cardLine, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (picture != null) Image(picture, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().aspectRatio(1f))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                Modifier.size(16.dp).clip(CircleShape).border(if (on) 5.dp else 1.5.dp, if (on) Brand.navy else Brand.chevron, CircleShape),
            )
            Text(name, style = inter(13.sp, if (on) 700 else 600, Brand.navy), maxLines = 2)
        }
    }
}

/** A sheet's title with its way out at the row's end. */
@Composable
private fun SheetTop(title: String, close: String, enabled: Boolean = true, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = inter(18.sp, 800, Brand.navy), modifier = Modifier.weight(1f).semantics { heading() })
        Spacer(Modifier.size(8.dp))
        Text(
            close, style = inter(15.sp, 600, if (enabled) Brand.navy else Brand.muted),
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(enabled = enabled, onClick = onClose)
                .semantics { role = Role.Button }.padding(horizontal = 10.dp, vertical = 10.dp),
        )
    }
}

/**
 * "From the manufacturer's page" (3.1.10) — the iPhone's `MakerImagesSheet`,
 * the web's panel: paste the product's page on the maker's own site, or,
 * where a model can be asked, have it found from the product's name, and
 * NetLet's server reads the images the maker declares for the product. Each
 * is fetched through NetLet, so the phone never contacts the maker, and the
 * one chosen goes on to [PhotoChoiceSheet], noted with where it came from.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MakerImagesSheet(productName: String, onClose: () -> Unit, chosen: (PhotoIntake) -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var address by remember { mutableStateOf("") }
    /** Find pressed over an empty box: said under it, where Find would only grey out. */
    var addressUnsaid by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var scan by remember { mutableStateOf<MediaApi.MakerScan?>(null) }
    var pages by remember { mutableStateOf<List<MediaApi.MakerPage>?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var aiOn by remember { mutableStateOf(false) }
    /** The candidates' pictures as they arrive, by address; one that could not be read is an empty array. */
    val previews = remember { mutableStateMapOf<String, ByteArray>() }

    LaunchedEffect(Unit) { aiOn = runCatching { app.client.call(MediaApi.aiAvailable) }.getOrDefault(false) }

    fun keyFor(failure: Throwable, fallback: String): String {
        val key = failure.asApiError().sayKey
        return if (key == "error.serverProblem" || key == "error.invalidInput") fallback else key
    }

    fun read(url: String) {
        val trimmed = url.trim()
        if (trimmed.isEmpty() || scanning) return
        scanning = true
        problem = null
        scan = null
        previews.clear()
        scope.launch {
            try {
                scan = app.client.call(MediaApi.scanPage, MediaApi.MakerPageInput(trimmed))
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
                problem = keyFor(failure, "manufacturer.unreachable")
            } finally { scanning = false }
        }
    }

    fun findPages() {
        val name = productName.trim()
        if (name.length < 3) { problem = "manufacturer.needName"; return }
        searching = true
        problem = null
        scope.launch {
            try {
                val list = app.client.call(MediaApi.findPages, MediaApi.MakerSearchInput(name))
                pages = list
                if (list.isEmpty()) problem = "manufacturer.searchNone"
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
                problem = keyFor(failure, "manufacturer.searchFailed")
            } finally { searching = false }
        }
    }

    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Brand.ground) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()
                .padding(horizontal = 20.dp).padding(bottom = 20.dp).testTag("maker-images"),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SheetTop(app.t("manufacturer.open"), app.t("manufacturer.close"), onClose = onClose)
            Text(app.t("manufacturer.hint"), style = inter(14.sp, 400, Brand.body))
            LabeledField(
                app.t("manufacturer.urlLabel"), address, { address = it; addressUnsaid = false },
                keyboard = KeyboardType.Uri, ltr = true, placeholder = "https://",
                problem = if (addressUnsaid && address.isBlank()) app.t("manufacturer.needUrl") else null,
            )
            if (scanning) {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                    CircularProgressIndicator(Modifier.size(16.dp), color = Brand.navy, strokeWidth = 2.dp)
                    Text(app.t("manufacturer.finding"), style = inter(14.sp, 600, Brand.ink))
                }
            } else {
                NavyButton(app.t("manufacturer.find"), Modifier.fillMaxWidth()) {
                    if (address.isBlank()) addressUnsaid = true else read(address)
                }
            }
            if (aiOn) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (searching) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(Modifier.size(16.dp), color = Brand.navy, strokeWidth = 2.dp)
                            Text(app.t("manufacturer.searching"), style = inter(14.sp, 600, Brand.ink))
                        }
                    } else {
                        OutlineButton(app.t("manufacturer.search"), Modifier.fillMaxWidth(), enabled = !scanning) { findPages() }
                    }
                    Text(app.t("manufacturer.searchHint"), style = inter(12.sp, 400, Brand.muted))
                    val found = pages
                    if (!found.isNullOrEmpty()) {
                        Text(app.t("manufacturer.searchResults"), style = inter(13.sp, 700, Brand.navy), modifier = Modifier.padding(top = 4.dp))
                        found.forEach { page ->
                            Column(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.surface)
                                    .border(1.dp, Brand.cardLine, RoundedCornerShape(12.dp))
                                    .clickable { address = page.url; read(page.url) }
                                    .semantics { role = Role.Button; contentDescription = "${page.title.ifBlank { page.host }}, ${app.t("manufacturer.choose")}" }
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(page.title.ifBlank { page.host }, style = inter(14.sp, 600, Brand.navy), maxLines = 2)
                                Text("⁦${page.host}⁩", style = inter(12.sp, 400, Brand.muted))
                            }
                        }
                    }
                }
            }
            problem?.let {
                Text(app.t(it), style = inter(13.sp, 600, Brand.danger), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("maker-problem"))
            }
            scan?.let { read -> Found(read, previews) { candidate, bytes -> chosen(PhotoIntake(bytes, candidate.url)); onClose() } }
            Text(app.t("manufacturer.rights"), style = inter(12.sp, 400, Brand.muted))
        }
    }
}

@Composable
private fun Found(scan: MediaApi.MakerScan, previews: MutableMap<String, ByteArray>, use: (MediaApi.MakerCandidate, ByteArray) -> Unit) {
    val app = LocalApp.current
    if (scan.candidates.isEmpty()) {
        Text(app.t("manufacturer.noneFound"), style = inter(14.sp, 400, Brand.body))
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(app.t("manufacturer.foundSome", "count" to scan.candidates.size), style = inter(15.sp, 700, Brand.navy))
        scan.title?.takeIf { it.isNotBlank() }?.let {
            Text("${app.t("manufacturer.foundOn")} $it", style = inter(13.sp, 400, Brand.body), maxLines = 2)
        }
    }
    scan.candidates.withIndex().chunked(2).forEach { pair ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            pair.forEach { (index, candidate) -> CandidateTile(candidate, index + 1, previews, Modifier.weight(1f), use) }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

/** One candidate's picture, through NetLet's server, once: the phone never contacts the maker. */
@Composable
private fun CandidateTile(
    candidate: MediaApi.MakerCandidate,
    number: Int,
    previews: MutableMap<String, ByteArray>,
    modifier: Modifier,
    use: (MediaApi.MakerCandidate, ByteArray) -> Unit,
) {
    val app = LocalApp.current
    LaunchedEffect(candidate.url) {
        if (previews.containsKey(candidate.url)) return@LaunchedEffect
        val body = buildJsonObject { put("url", candidate.url) }.toString().toByteArray()
        val bytes = runCatching { app.client.exchangeFile("/api/media/remote", "application/json", body, "manufacturer.unreachable") }.getOrNull()
        // A picture this phone cannot draw is as good as none.
        val drawable = bytes?.let { withContext(Dispatchers.Default) { BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { o -> BitmapFactory.decodeByteArray(it, 0, it.size, o) }.outWidth > 0 } } == true
        previews[candidate.url] = if (drawable) bytes!! else ByteArray(0)
    }
    val loaded = previews[candidate.url]
    val picture = rememberPreview(loaded?.takeIf { it.isNotEmpty() })
    Column(modifier.testTag("maker-candidate"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(Brand.photoFrame).border(1.dp, Brand.cardLine, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            when {
                picture != null -> Image(
                    picture, contentDescription = app.t("manufacturer.previewAlt", "n" to number),
                    contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                )
                loaded == null -> CircularProgressIndicator(
                    Modifier.size(20.dp).semantics { contentDescription = app.t("manufacturer.loadingPreview") },
                    color = Brand.navy, strokeWidth = 2.dp,
                )
                else -> Text(app.t("manufacturer.notAnImage"), style = inter(12.sp, 400, Brand.muted), modifier = Modifier.padding(10.dp))
            }
        }
        Text(app.t(if (candidate.source == "share") "manufacturer.sourceShare" else "manufacturer.sourceProduct"), style = inter(12.sp, 400, Brand.muted))
        NavyButton(app.t("manufacturer.use"), Modifier.fillMaxWidth(), enabled = picture != null) { loaded?.let { use(candidate, it) } }
    }
}

/**
 * A picture's bytes decoded for a tile off the main thread, no larger than
 * the tile needs (`PhotoPrep.preview`): decoded while drawing, a maker's
 * original stalled the sheet and could run the phone out of memory.
 */
@Composable
internal fun rememberPreview(bytes: ByteArray?, maxEdge: Int = PREVIEW_EDGE): ImageBitmap? =
    produceState<ImageBitmap?>(null, bytes) {
        value = bytes?.let { withContext(Dispatchers.Default) { PhotoPrep.preview(it, maxEdge)?.asImageBitmap() } }
    }.value

/** Twice a tile's widest on a large phone, so the tile is sharp. */
private const val PREVIEW_EDGE = 720
