package com.netlet.marketplace.ui.product

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.core.PhotoPrep
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.net.Procedure
import com.netlet.marketplace.net.DrawnPicture
import com.netlet.marketplace.ui.Tab
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer

/**
 * Seeing a garment on yourself (3.1.8) — the iPhone's `TryOnButton` and the
 * web's `TryOn`: a link beside the size guide, drawn only where the server
 * says the product can be tried on (`tryOn.offered`: the `tryOn` switch, which
 * starts off, and the Style department), opening a sheet that says where the
 * photo goes before one is chosen.
 *
 * Signed in, because every try is a model call counted per account. The photo
 * is shrunk on the phone to photo search's size before it leaves, and the
 * picture comes back here and is kept nowhere.
 */
object TryOnApi {
    @Serializable data class ProductRef(val productId: Int)
    @Serializable data class Photo(val mimeType: String, val data: String)
    @Serializable data class Request(val productId: Int, val photo: Photo)

    val offered = Procedure.query("tryOn.offered", ProductRef.serializer(), Boolean.serializer())
    val make = Procedure.mutation("tryOn.make", Request.serializer(), DrawnPicture.serializer())
}

/** A photo chosen without the system's picker, for the screen tests: no picker runs on the JVM. */
val LocalTryOnPick = compositionLocalOf<(() -> ByteArray?)?> { null }

@Composable
fun TryOnLink(product: Product) {
    val app = LocalApp.current
    val id = product.id.toIntOrNull()
    var offered by remember(product.id) { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(product.id) {
        if (id == null || id <= 0) return@LaunchedEffect
        offered = runCatching { app.client.call(TryOnApi.offered, TryOnApi.ProductRef(id)) }.getOrElse {
            if (it is kotlinx.coroutines.CancellationException) throw it
            false
        }
    }
    if (!offered || id == null) return
    Row(
        Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).clickable { open = true }
            .semantics { role = Role.Button }.padding(vertical = 6.dp).testTag("try-on-open"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SparkleGlyph(16.dp)
        Text(app.t("tryOn.open"), style = inter(14.sp, 700, Brand.navy).copy(textDecoration = TextDecoration.Underline))
    }
    if (open) TryOnSheet(product, id, onClose = { open = false })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TryOnSheet(product: Product, id: Int, onClose: () -> Unit) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val go = com.netlet.marketplace.ui.LocalGo.current
    val signedIn = app.session.user != null
    var bytes by remember { mutableStateOf<ByteArray?>(null) }
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var result by remember { mutableStateOf<Bitmap?>(null) }
    var working by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val title = product.title

    fun took(read: ByteArray?) {
        scope.launch {
            problem = null
            result = null
            val decoded = read?.let { withContext(Dispatchers.Default) { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) } }
            if (read == null || decoded == null) { problem = "tryOn.unreadable"; return@launch }
            bytes = read
            photo = decoded
        }
    }
    val library = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            took(withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull() })
        }
    }
    val standIn = LocalTryOnPick.current

    fun tryIt() {
        val read = bytes ?: return
        val rules = app.reference.rules.ai
        scope.launch {
            working = true
            problem = null
            try {
                val url = withContext(Dispatchers.Default) { PhotoPrep.searchDataUrl(read, rules.photoMaxEdge, rules.maxPhotoChars) }
                val data = url?.substringAfter(",", "")?.takeIf { it.isNotEmpty() }
                if (data == null) { problem = "tryOn.unreadable"; return@launch }
                val drawn = app.client.call(TryOnApi.make, TryOnApi.Request(id, TryOnApi.Photo("image/jpeg", data)))
                val picture = withContext(Dispatchers.Default) {
                    runCatching { android.util.Base64.decode(drawn.data, android.util.Base64.DEFAULT) }.getOrNull()
                        ?.let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) }
                }
                if (picture == null) { problem = "drawing.failed"; return@launch }
                result = picture
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                problem = failure.asApiError().sayKey
            } finally {
                working = false
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Brand.surface) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 20.dp).testTag("try-on-sheet"),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(app.t("tryOn.title"), style = inter(20.sp, 800, Brand.navy), modifier = Modifier.semantics { heading() })
                Text(title, style = inter(13.sp, 400, Brand.muted), maxLines = 2)
            }
            Text(app.t("tryOn.privacy"), style = inter(14.sp, 400, Brand.body))
            if (!signedIn) {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.tint).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(app.t("tryOn.signIn"), style = inter(14.sp, 600, Brand.ink))
                    OutlineButton(app.t("header.signIn"), Modifier.fillMaxWidth()) { onClose(); go?.tab(Tab.PROFILE) }
                }
            } else {
                val shown = photo
                val made = result
                if (shown != null || made != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                        if (shown != null) Figure(shown, app.t("tryOn.yourPhoto"), app.t("tryOn.yourPhoto"), Modifier.weight(1f))
                        if (made != null) Figure(made, app.t("tryOn.madeByAi"), app.t("tryOn.resultAlt", "product" to title), Modifier.weight(1f).testTag("try-on-result"))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlineButton(app.t(if (photo == null) "tryOn.choose" else "tryOn.another"), Modifier.weight(1f), enabled = !working) {
                        if (standIn != null) took(standIn())
                        else library.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                    if (photo != null && result == null) {
                        if (working) {
                            Row(
                                Modifier.weight(1f).heightIn(min = 48.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            ) {
                                CircularProgressIndicator(Modifier.size(18.dp), color = Brand.navy, strokeWidth = 2.dp)
                                Text(app.t("tryOn.working"), style = inter(14.sp, 600, Brand.ink))
                            }
                        } else {
                            NavyButton(app.t("tryOn.go"), Modifier.weight(1f)) { tryIt() }
                        }
                    }
                }
                problem?.let {
                    Text(
                        app.t(it), style = inter(13.sp, 600, Brand.danger),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("try-on-problem"),
                    )
                }
            }
        }
    }
}

/** A picture with its caption; the caption is for the eye, the picture's name for a screen reader. */
@Composable
private fun Figure(picture: Bitmap, caption: String, label: String, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Brand.well)) {
            Image(
                picture.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp).semantics { contentDescription = label },
            )
        }
        Text(caption, style = inter(12.sp, 400, Brand.muted))
    }
}

/** Two four-pointed sparkles, the iPhone's `sparkles`, in navy. */
@Composable
private fun SparkleGlyph(size: Dp) {
    Canvas(Modifier.size(size)) {
        fun star(cx: Float, cy: Float, r: Float) {
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(cx, cy - r)
                quadraticTo(cx, cy, cx + r, cy)
                quadraticTo(cx, cy, cx, cy + r)
                quadraticTo(cx, cy, cx - r, cy)
                quadraticTo(cx, cy, cx, cy - r)
                close()
            }
            drawPath(path, Brand.navy)
        }
        star(this.size.width * 0.42f, this.size.height * 0.58f, this.size.minDimension * 0.4f)
        star(this.size.width * 0.82f, this.size.height * 0.2f, this.size.minDimension * 0.18f)
        drawCircle(Brand.navy, radius = 1.dp.toPx(), center = Offset(this.size.width * 0.18f, this.size.height * 0.16f), style = Stroke(1.dp.toPx()))
    }
}
