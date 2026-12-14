package com.netlet.marketplace.ui.account

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.MyReview
import com.netlet.marketplace.model.OrderLine
import com.netlet.marketplace.net.ReviewApi
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.Star
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/**
 * An item's review on its order: "Rate this item" while it may be rated, or
 * the stars given, where the review stands and "Edit your review". The words
 * of a refusal (not delivered, not paid) are the order's own business, so a
 * line that cannot be rated says nothing here.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun LineReview(line: OrderLine, onOpen: () -> Unit) {
    val app = LocalApp.current
    val review = line.review
    when {
        // Each piece whole, the button under the stars where the line has no room for it.
        review != null -> FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.semantics(mergeDescendants = true) { contentDescription = app.t("review.stars", "count" to review.rating) }) {
                for (i in 1..app.reference.rules.account.ratingMax) Star(if (i <= review.rating) 1f else 0f, 16.dp)
            }
            ReviewStatePill(review.state)
            TextButton(onOpen, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 2.dp)) { Text(app.t("review.edit"), style = inter(14.sp, 600, Brand.navy), maxLines = 1) }
        }
        line.mayRate -> OutlineButton(app.t("review.rateItem"), onClick = onOpen)
    }
}

/** Where the shopper's own review stands — on the product page, waiting for its quick check, or taken down. */
@Composable
fun ReviewStatePill(state: String) {
    val app = LocalApp.current
    val (key, ink, fill) = when (state) {
        "published" -> Triple("review.statePublished", Brand.success, Brand.success.copy(alpha = 0.12f))
        "waiting" -> Triple("review.stateWaiting", Brand.of(0xFF7A5200, 0xFFE9D2A5), Brand.of(0xFFFCF2D6, 0xFF3D341A))
        else -> Triple("review.stateRemoved", Brand.muted, Brand.tabPill)
    }
    Text(
        app.t(key),
        style = inter(12.sp, 600, ink),
        modifier = Modifier.clip(RoundedCornerShape(50)).background(fill).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

/**
 * Rating something that arrived, the web's `ReviewDialog`: five stars, a
 * headline, what somebody else should know. Editing starts from what was
 * written, its photos with it — more added, or one taken off after a
 * question (`ShopperPhotoStrip`). Each problem is said under its own
 * box with the press, the first one first (`ReviewApi.problem`); the answer
 * says whether the review is on the product page now or waiting for a quick
 * look, and the toast says which.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewSheet(line: OrderLine, onClose: () -> Unit, onDone: () -> Unit) {
    val app = LocalApp.current
    val rules = app.reference.rules.account
    val existing: MyReview? = line.review
    val scope = rememberCoroutineScope()
    var rating by remember { mutableIntStateOf(existing?.rating ?: 0) }
    var title by remember { mutableStateOf(existing?.title.orEmpty()) }
    var body by remember { mutableStateOf(existing?.body.orEmpty()) }
    var tried by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val photos = remember { androidx.compose.runtime.mutableStateListOf<String>().apply { addAll(existing?.photos.orEmpty()) } }
    val uploading = remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val problem = if (tried) ReviewApi.problem(rating, title, body, rules) else null
    fun said(field: String): String? = problem?.takeIf { it.field == field }?.let { found ->
        if (found.max != null) app.t(found.key, "max" to found.max) else app.t(found.key)
    }
    // A form taller than half a screen opens whole, as the web's dialog and the iPhone's sheet do,
    // so its own scroll reaches the photos and Publish.
    val sheet = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onClose, sheetState = sheet, containerColor = Brand.surface) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(app.t("review.rateItem"), style = inter(20.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                RemotePhoto(line.photo, null, Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(line.productTitle, style = inter(15.sp, 700, Brand.ink))
                    Text(app.t("review.dialogNote"), style = inter(13.sp, 400, Brand.muted))
                }
            }
            Text(app.t("review.yourRating"), style = inter(14.sp, 600, Brand.ink))
            Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                for (star in 1..rules.ratingMax) {
                    Box(
                        Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))
                            .selectable(rating == star, role = Role.RadioButton) { rating = star }
                            .semantics { contentDescription = app.t("review.stars", "count" to star) },
                        contentAlignment = Alignment.Center,
                    ) { Star(if (star <= rating) 1f else 0f, 32.dp) }
                }
            }
            said("rating")?.let { Text(it, style = inter(13.sp, 500, Brand.danger)) }
            LabeledField(app.t("review.titleLabel"), title, { title = it }, placeholder = app.t("review.titlePlaceholder"), problem = said("title"))
            MessageBox(app.t("review.bodyLabel"), body, { body = it }, said("body"))
            ShopperPhotoStrip(photos, uploading, rules.maxReviewPhotos, app.t("review.photosLabel"), app.t("review.photosHint", "max" to rules.maxReviewPhotos))
            // A photo still on its way goes with the review, so Publish waits for it and says why.
            if (uploading.intValue > 0) Text(app.t("review.uploading"), style = inter(13.sp, 500, Brand.muted))
            NavyButton(app.t("review.submit"), Modifier.fillMaxWidth(), enabled = !busy && uploading.intValue == 0) {
                tried = true
                if (ReviewApi.problem(rating, title, body, rules) != null) return@NavyButton
                busy = true
                scope.launch {
                    try {
                        val heading = title.trim().ifEmpty { null }
                        val words = body.trim().ifEmpty { null }
                        val sent = photos.toList()
                        val outcome = if (existing != null) {
                            app.client.call(ReviewApi.edit, ReviewApi.Edit(existing.id, rating, heading, words, sent))
                        } else {
                            app.client.call(ReviewApi.write, ReviewApi.Write(line.id, rating, heading, words, sent))
                        }
                        app.toast(app.t(reviewToastKey(outcome.state, editing = existing != null)))
                        onDone()
                    } catch (failure: Throwable) {
                        if (failure is kotlinx.coroutines.CancellationException) throw failure
                        app.toast(app.t(failure.asApiError().sayKey))
                    } finally { busy = false }
                }
            }
            if (existing != null) {
                TextButton({ deleting = true }, Modifier.fillMaxWidth(), enabled = !busy) {
                    Text(app.t("review.delete"), style = inter(15.sp, 600, Brand.danger))
                }
            }
        }
    }
    if (deleting && existing != null) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text(app.t("review.deleteWarning", "name" to line.productTitle), style = inter(18.sp, 700, Brand.ink)) },
        text = { Text(app.t("review.deleteBody"), style = inter(15.sp, 400, Brand.body)) },
        confirmButton = {
            TextButton({
                deleting = false
                busy = true
                scope.launch {
                    try {
                        app.client.call(ReviewApi.remove, ReviewApi.ReviewId(existing.id))
                        app.toast(app.t("review.deleted"))
                        onDone()
                    } catch (failure: Throwable) {
                        if (failure is kotlinx.coroutines.CancellationException) throw failure
                        app.toast(app.t(failure.asApiError().sayKey))
                    } finally { busy = false }
                }
            }) { Text(app.t("review.delete"), style = inter(15.sp, 600, Brand.danger)) }
        },
        dismissButton = { TextButton({ deleting = false }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
        containerColor = Brand.surface,
    )
}

/** What the toast says after a review is sent: on the product page now, changed, or waiting for its quick look. */
fun reviewToastKey(state: String, editing: Boolean): String = when {
    state != "published" -> "review.savedWaiting"
    editing -> "review.updated"
    else -> "review.saved"
}
