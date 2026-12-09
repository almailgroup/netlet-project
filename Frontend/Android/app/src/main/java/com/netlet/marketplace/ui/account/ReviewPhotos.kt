package com.netlet.marketplace.ui.account

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.core.MediaRules
import com.netlet.marketplace.core.PhotoPrep
import com.netlet.marketplace.net.TrpcClient
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A photo chosen for a review, made ready on the phone and stored the moment
 * it is chosen (`POST /api/media/review`), so what the review sends is a
 * `/media/…` path the server checks is this shopper's own. Its address, or
 * the reason it was refused as a message key.
 */
suspend fun uploadReviewPhoto(client: TrpcClient, bytes: ByteArray, rules: MediaRules): String {
    val jpeg = withContext(Dispatchers.Default) { PhotoPrep.jpeg(bytes, rules) }
    return client.upload("/api/media/review", "image/jpeg", jpeg, "review.photoFailed").url
}

/**
 * The iPhone's `ShopperPhotoStrip`: the photos chosen so far, each with a ✕
 * that asks first, one tile for each still on its way, and Add a photo while
 * there is room — the phone's own photo picker, so the app holds no
 * permission to the library. One strip, so a photo is handled one way.
 */
@Composable
fun ShopperPhotoStrip(photos: SnapshotStateList<String>, uploading: MutableIntState, max: Int, label: String, hint: String?) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var removing by remember { mutableStateOf<Int?>(null) }
    val room = (max - photos.size - uploading.intValue).coerceAtLeast(0)

    fun take(uris: List<Uri>) {
        uris.take(room).forEach { uri ->
            scope.launch {
                uploading.intValue += 1
                try {
                    val bytes = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }
                        ?: throw PhotoPrep.Problem.Unreadable
                    val url = uploadReviewPhoto(app.client, bytes, app.reference.rules.media)
                    if (photos.size < max) photos.add(url)
                } catch (failure: Throwable) {
                    if (failure is kotlinx.coroutines.CancellationException) throw failure
                    val key = if (failure is PhotoPrep.Problem) failure.message.orEmpty() else failure.asApiError().sayKey
                    app.toast(app.t(if (key == "error.serverProblem" || key.isEmpty()) "review.photoFailed" else key))
                } finally {
                    uploading.intValue -= 1
                }
            }
        }
    }

    val many = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(max.coerceAtLeast(2))) { take(it) }
    val one = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { take(listOf(it)) } }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = inter(14.sp, 600, Brand.ink))
        hint?.let { Text(it, style = inter(12.sp, 400, Brand.muted)) }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            photos.forEachIndexed { index, photo ->
                Box(Modifier.size(80.dp)) {
                    RemotePhoto(photo, null, Modifier.size(80.dp).clip(RoundedCornerShape(12.dp)))
                    Box(
                        Modifier.align(Alignment.TopEnd).padding(4.dp).size(28.dp).clip(CircleShape).background(Brand.surface)
                            .border(1.dp, Brand.line, CircleShape).clickable { removing = index }
                            .semantics { contentDescription = app.t("review.removePhoto", "index" to index + 1); role = Role.Button },
                        contentAlignment = Alignment.Center,
                    ) { Text("✕", style = inter(12.sp, 700, Brand.navy)) }
                }
            }
            repeat(uploading.intValue) {
                Box(
                    Modifier.size(80.dp).clip(RoundedCornerShape(12.dp)).background(Brand.tint)
                        .semantics { contentDescription = app.t("review.uploading") },
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator(Modifier.size(24.dp), color = Brand.navy, strokeWidth = 2.dp) }
            }
            if (room > 0) {
                Box(
                    Modifier.size(80.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, Brand.line, RoundedCornerShape(12.dp))
                        .clickable {
                            val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            if (room > 1) many.launch(request) else one.launch(request)
                        }
                        .semantics { role = Role.Button }
                        .padding(6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("+", style = inter(22.sp, 500, Brand.navy))
                        Text(app.t("review.addPhoto"), style = inter(11.sp, 700, Brand.navy), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
            }
        }
    }
    removing?.let { index ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(app.t("remove.photoTitle"), style = inter(18.sp, 700, Brand.ink)) },
            text = { Text(app.t("remove.photoBody"), style = inter(15.sp, 400, Brand.body)) },
            confirmButton = {
                TextButton({ removing = null; if (index in photos.indices) photos.removeAt(index) }) {
                    Text(app.t("admin.remove"), style = inter(15.sp, 600, Brand.danger))
                }
            },
            dismissButton = { TextButton({ removing = null }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
            containerColor = Brand.surface,
        )
    }
}
