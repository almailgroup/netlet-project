package com.netlet.marketplace.ui.account

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.ProfilePhotoModel
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.core.MediaRules
import com.netlet.marketplace.core.PhotoPrep
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The account's circle wherever it is named to its owner — the account's
 * card and "Your profile": the profile photo when there is one, the default
 * avatar otherwise, never the initials, on the owner's word. The web's and
 * the iPhone's `ProfileAvatar`. Hidden from TalkBack: the name beside it says
 * whose it is.
 */
@Composable
fun ProfileAvatar(size: Dp, preview: ImageBitmap? = null) {
    val app = LocalApp.current
    val picture = preview ?: app.profilePhoto.image
    if (picture != null) {
        Image(picture, null, Modifier.size(size).clip(CircleShape), contentScale = ContentScale.Crop)
    } else {
        DefaultAvatar(size)
    }
}

/**
 * A person on a pale circle — a head and the shoulders cut by the circle's
 * edge, as a phone's own contacts draw somebody with no photo — on the
 * owner's word ("instead of initials … just make it a default avatar"). The
 * web's and the iPhone's `DefaultAvatar`, from the same 64 grid.
 */
@Composable
fun DefaultAvatar(size: Dp) {
    Canvas(Modifier.size(size).clip(CircleShape)) {
        val unit = this.size.width / 64f
        drawCircle(AVATAR_GROUND)
        drawCircle(AVATAR_FIGURE, radius = 11f * unit, center = Offset(32f * unit, 25f * unit))
        drawOval(AVATAR_FIGURE, topLeft = Offset(11f * unit, 44f * unit), size = Size(42f * unit, 32f * unit))
    }
}

private val AVATAR_GROUND: Color get() = Brand.of(0xFFE7ECF3, 0xFF1D293A)
private val AVATAR_FIGURE = Color(0xFFA2B0C5)

/** A camera, the mark on the picture's corner that says the picture is where it changes. */
@Composable
private fun CameraMark(size: Dp) {
    Canvas(Modifier.size(size)) {
        val unit = this.size.width / 24f
        drawRoundRect(Color.White, topLeft = Offset(3f * unit, 7f * unit), size = Size(18f * unit, 13f * unit), cornerRadius = CornerRadius(2.5f * unit))
        drawRoundRect(Color.White, topLeft = Offset(8f * unit, 4.5f * unit), size = Size(8f * unit, 4f * unit), cornerRadius = CornerRadius(1.2f * unit))
        drawCircle(Brand.navyFill, radius = 4f * unit, center = Offset(12f * unit, 13.5f * unit))
        drawCircle(Color.White, radius = 2.4f * unit, center = Offset(12f * unit, 13.5f * unit))
    }
}

/** A profile photo chosen and squared on the phone, not yet sent. */
class ChosenPhoto(val jpeg: ByteArray, val picture: ImageBitmap)

/**
 * "Your profile"'s first row: the circle, the name beside it, and the
 * photo's presses — **the photo is changed on the picture itself, on the
 * owner's word** (the web's `ProfileIdentity`, the iPhone's
 * `ProfilePhotoControls` and `ProfilePhotoSave`). The circle opens the phone's
 * own picker, with a camera on its corner; the square is drawn in the circle
 * before anything is sent, and Save under the name sends it. Remove sits under
 * the circle once there is a photo, and asks first. Until the shop keeps
 * photos (`ready`) the circle is not a button, so nothing offers what cannot
 * be kept.
 */
@Composable
fun ProfileIdentity(name: String?, contact: String?) {
    val app = LocalApp.current
    val photo = app.profilePhoto
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var chosen by remember { mutableStateOf<ChosenPhoto?>(null) }
    var preparing by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    val rules = app.reference.rules
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        preparing = true
        scope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } } ?: throw PhotoPrep.Problem.Unreadable
                // The largest square from the centre, made on the phone and shown before anything is sent.
                val limits = MediaRules(maxEdge = rules.account.profilePhotoEdge, minEdge = rules.media.minEdge, maxUploadBytes = rules.account.maxProfilePhotoBytes)
                val jpeg = withContext(Dispatchers.Default) { PhotoPrep.square(bytes, rules.account.profilePhotoEdge, limits) }
                val picture = ProfilePhotoModel.decode(jpeg) ?: throw PhotoPrep.Problem.Unreadable
                chosen = ChosenPhoto(jpeg, picture)
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                app.toast(app.t(if (failure is PhotoPrep.Problem) failure.message.orEmpty() else "media.notAnImage"))
            } finally { preparing = false }
        }
    }
    val open = photo.ready && chosen == null && !preparing
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            // The circle is clipped and the camera is not: clipped together, the
            // camera's outer half was cut off by the circle it sits on.
            Box {
                Box(
                    if (photo.ready) Modifier.clip(CircleShape).clickable(enabled = open) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                        .semantics {
                            role = Role.Button
                            contentDescription = app.t(
                                when {
                                    preparing -> "profilePhoto.preparing"
                                    photo.hasPhoto -> "profilePhoto.change"
                                    else -> "profilePhoto.add"
                                },
                            )
                        }
                    else Modifier,
                ) { ProfileAvatar(64.dp, chosen?.picture) }
                if (photo.ready) {
                    // The camera on the picture's corner says the picture is where it changes.
                    Box(
                        Modifier.align(Alignment.BottomEnd).offset(x = 2.dp, y = 2.dp).size(26.dp)
                            .background(Brand.navyFill, CircleShape).border(2.dp, Brand.surface, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { CameraMark(15.dp) }
                }
            }
            if (photo.ready && photo.hasPhoto && chosen == null) {
                Text(
                    app.t("profilePhoto.remove"), style = inter(12.sp, 600, Brand.muted),
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { removing = true }.semantics { role = Role.Button }
                        .heightIn(min = 32.dp).padding(horizontal = 6.dp, vertical = 8.dp),
                )
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            name?.let { Text(it, style = inter(18.sp, 700, Brand.ink)) }
            contact?.let { Text(it, style = inter(14.sp, 400, Brand.muted)) }
            chosen?.let { picked ->
                Text(app.t("profilePhoto.preview"), style = inter(13.sp, 400, Brand.body), modifier = Modifier.padding(top = 4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NavyButton(app.t("profilePhoto.save"), enabled = !photo.saving) {
                        scope.launch {
                            try {
                                photo.save(picked.jpeg, picked.picture)
                                chosen = null
                                app.toast(app.t("profilePhoto.saved"))
                            } catch (failure: Throwable) {
                                if (failure is kotlinx.coroutines.CancellationException) throw failure
                                app.toast(photoRefusal(app, failure))
                            }
                        }
                    }
                    OutlineButton(app.t("common.cancel"), enabled = !photo.saving) { chosen = null }
                }
                Text(app.t("profilePhoto.note"), style = inter(12.sp, 400, Brand.muted))
            }
        }
    }
    if (removing) {
        AlertDialog(
            onDismissRequest = { removing = false },
            title = { Text(app.t("profilePhoto.removeTitle"), style = inter(18.sp, 700, Brand.ink)) },
            text = { Text(app.t("profilePhoto.removeBody"), style = inter(15.sp, 400, Brand.body)) },
            confirmButton = {
                TextButton({
                    removing = false
                    scope.launch {
                        try {
                            photo.remove()
                            app.toast(app.t("profilePhoto.removed"))
                        } catch (failure: Throwable) {
                            if (failure is kotlinx.coroutines.CancellationException) throw failure
                            app.toast(photoRefusal(app, failure))
                        }
                    }
                }) { Text(app.t("profilePhoto.remove"), style = inter(15.sp, 600, Brand.danger)) }
            },
            dismissButton = { TextButton({ removing = false }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
            containerColor = Brand.surface,
        )
    }
}

/** A refusal in the route's own words, or that the photo did not go up. */
private fun photoRefusal(app: com.netlet.marketplace.app.AppModel, failure: Throwable): String {
    val key = failure.asApiError().sayKey
    return app.t(if (key == "error.serverProblem") "media.failed" else key)
}
