package com.netlet.marketplace.ui.search

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.core.PhotoPrep
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.ui.components.CameraGlyph
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What hearing the shopper does: hand back the words heard, or nothing.
 * The phone's own recogniser by default ([phoneListener]); a test stands one
 * in, since no recogniser answers on the JVM.
 */
fun interface Listener {
    fun listen(language: String, prompt: String, heard: (String?) -> Unit)
}

/** The listener the search field uses: null where the phone cannot listen, so no microphone is drawn. */
val LocalListener = compositionLocalOf<Listener?> { null }

/** A test's stand-in for the phone's photo pickers: it hands over a picture as though one had been chosen. */
val LocalPhotoPick = compositionLocalOf<(() -> Bitmap?)?> { null }

/** Whether this phone has a speech recogniser an app may ask (`queries` in the manifest). */
fun canListen(context: Context): Boolean =
    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).resolveActivity(context.packageManager) != null

/**
 * The phone's own recogniser (`RecognizerIntent`), asked in the page's
 * language: its window says it is listening, and the first thing it heard
 * comes back. Nothing is searched: the words are written into the field to
 * be read and changed first (the website's and the iPhone's rule).
 */
@Composable
fun phoneListener(): Listener? {
    val context = LocalContext.current
    if (!remember { canListen(context) }) return null
    var waiting by remember { mutableStateOf<((String?) -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val words = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        waiting?.invoke(if (result.resultCode == Activity.RESULT_OK) words?.trim()?.takeIf { it.isNotEmpty() } else null)
        waiting = null
    }
    return remember(launcher) {
        Listener { language, prompt, heard ->
            waiting = heard
            runCatching {
                launcher.launch(
                    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
                        .putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
                        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1),
                )
            }.onFailure { waiting = null; heard(null) }
        }
    }
}

/**
 * Search by photo, the iPhone's `PhotoSearchSheet`: take one or choose one
 * (the phone's own pickers, so the app holds no library permission), see it
 * back with where it goes, and only Use this photo sends it — shrunk on the
 * phone to a data URL `search.photo` takes. The words it is read as go into
 * the field ([onWords]), not straight to a search.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoSearchSheet(onWords: (String) -> Unit, onClose: () -> Unit) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var bytes by remember { mutableStateOf<ByteArray?>(null) }
    var scanning by remember { mutableStateOf(false) }
    var outcome by remember { mutableStateOf<String?>(null) }
    val rules = app.reference.rules.ai

    fun took(picture: Bitmap?) {
        if (picture == null) return
        photo = picture
        bytes = null
        outcome = null
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { took(it) }
    val allowCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) runCatching { camera.launch(null) } else outcome = "search.photoDenied"
    }
    val library = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val read = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull() }
            val decoded = read?.let { withContext(Dispatchers.Default) { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) } }
            if (read == null || decoded == null) { outcome = "search.photoUnreadable"; return@launch }
            photo = decoded
            bytes = read
            outcome = null
        }
    }
    val standIn = LocalPhotoPick.current
    val hasCamera = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }

    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Brand.surface) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(app.t("search.photoTitle"), style = inter(20.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
            Text(app.t("search.photoNote"), style = inter(15.sp, 400, Brand.body))
            val shown = photo
            if (shown != null) {
                Image(
                    shown.asImageBitmap(),
                    contentDescription = app.t("search.photoYours"),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp).clip(RoundedCornerShape(16.dp)),
                )
                Text(app.t("search.photoPreviewNote"), style = inter(13.sp, 400, Brand.muted))
                Text(app.t("search.photoConsent"), style = inter(12.sp, 400, Brand.muted))
                if (scanning) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(Modifier.padding(2.dp), color = Brand.navy, strokeWidth = 2.dp)
                        Text(app.t("search.photoScanning"), style = inter(14.sp, 500, Brand.ink))
                    }
                } else {
                    NavyButton(app.t("search.photoUse"), Modifier.fillMaxWidth()) {
                        scope.launch {
                            scanning = true
                            outcome = null
                            val url = withContext(Dispatchers.Default) {
                                bytes?.let { PhotoPrep.searchDataUrl(it, rules.photoMaxEdge, rules.maxPhotoChars) }
                                    ?: PhotoPrep.searchDataUrl(shown, rules.photoMaxEdge, rules.maxPhotoChars)
                            }
                            if (url == null) { scanning = false; outcome = "search.photoUnreadable"; return@launch }
                            try {
                                val answer = app.client.call(Api.photoSearch, Api.PhotoInput(url, app.language.code))
                                when {
                                    answer.kind == "query" && !answer.query.isNullOrBlank() -> { onWords(answer.query.trim()); onClose() }
                                    answer.kind == "unavailable" -> outcome = "search.photoOff"
                                    else -> outcome = "nothing"
                                }
                            } catch (failure: Throwable) {
                                if (failure is kotlinx.coroutines.CancellationException) throw failure
                                val key = failure.asApiError().sayKey
                                outcome = if (key == "error.serverProblem") "search.photoOff" else key
                            } finally {
                                scanning = false
                            }
                        }
                    }
                }
            } else {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.tint).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CameraGlyph(20.dp, Brand.navy)
                        Text(app.t("search.photoHow"), style = inter(16.sp, 700, Brand.navy))
                    }
                    Text(app.t("search.photoHowNote"), style = inter(14.sp, 400, Brand.body))
                }
            }
            outcome?.let { said ->
                if (said == "nothing") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(app.t("search.photoNoMatch"), style = inter(15.sp, 700, Brand.ink))
                        Text(app.t("search.photoNoMatchNote"), style = inter(13.sp, 400, Brand.body))
                    }
                } else {
                    Text(app.t(said), style = inter(14.sp, 500, Brand.danger))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (hasCamera) {
                    OutlineButton(app.t(if (photo == null) "search.photoTake" else "search.photoRetake"), Modifier.weight(1f)) {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                            runCatching { camera.launch(null) }
                        } else allowCamera.launch(Manifest.permission.CAMERA)
                    }
                }
                OutlineButton(app.t("search.photoChoose"), Modifier.weight(1f)) {
                    if (standIn != null) took(standIn()) else library.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
            }
        }
    }
}

/** A small round control in the search field: the microphone, the camera, or clear. */
@Composable
internal fun FieldControl(label: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.padding(horizontal = 2.dp).clip(RoundedCornerShape(50)).clickable(onClick = onClick)
            .semantics { contentDescription = label; role = Role.Button }.padding(8.dp),
        contentAlignment = Alignment.Center,
    ) { content() }
}

