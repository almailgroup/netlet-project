package com.netlet.marketplace.ui.product

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.model.ProductReviewsPage
import com.netlet.marketplace.model.distributionPercent
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.net.ReviewApi
import com.netlet.marketplace.ui.rememberKeptState
import com.netlet.marketplace.ui.account.Card
import com.netlet.marketplace.ui.account.shopDate
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.components.Star
import com.netlet.marketplace.ui.components.StarRow
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter

/**
 * Every published review of the product with the summary over all of them,
 * the web's `ProductReviews`: the average and both counts (a rating with no
 * words counts in the stars and is not listed), each star's share in whole
 * percentages that add up to a hundred, the line saying every review is a
 * verified purchase, the order (asked of the server), the reviews with their
 * photos and the seller's reply, and Show more. A refresh that fails keeps
 * what is drawn; a first read that fails says so with Try again.
 */
@Composable
fun ProductReviews(product: Product) {
    val app = LocalApp.current
    val rules = app.reference.rules.account
    var page by rememberKeptState<ProductReviewsPage?>("ProductReviews.page", product.id) { null }
    var failed by remember(product.id) { mutableStateOf<ApiError?>(null) }
    var sort by rememberKeptState("ProductReviews.sort", product.id) { "newest" }
    var shown by rememberKeptState("ProductReviews.shown", product.id) { rules.reviewPage }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(product.id, sort, shown, attempt) {
        try {
            page = app.client.call(ReviewApi.forProduct, ReviewApi.ForProduct(product.id, shown, sort))
            failed = null
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (page == null) failed = failure.asApiError()
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(app.t("review.heading"), style = inter(18.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
        val current = page
        when {
            current != null && current.summary == null -> Column(Card, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(app.t("review.none"), style = inter(15.sp, 700, Brand.ink))
                Text(app.t("review.noneNote"), style = inter(13.sp, 400, Brand.muted))
            }
            current != null && current.summary != null -> {
                Summary(current.summary, current.total, rules.ratingMax)
                Text(app.t("review.verifiedNote"), style = inter(13.sp, 500, Brand.success))
                if (current.total == 0) {
                    Text(app.t("review.noWritten"), style = inter(14.sp, 400, Brand.muted))
                } else {
                    Text(app.t("review.writtenCount", "count" to current.total), style = inter(15.sp, 700, Brand.ink))
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()).selectableGroup().semantics { contentDescription = app.t("review.sortLabel") },
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (option in ReviewApi.SORTS) {
                            val on = option == sort
                            Text(
                                app.t(sortKey(option)),
                                style = inter(13.sp, 600, if (on) androidx.compose.ui.graphics.Color.White else Brand.navy),
                                modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Brand.navyFill else Brand.surface)
                                    .border(1.dp, if (on) Brand.navy else Brand.line, RoundedCornerShape(50))
                                    .selectable(on, role = Role.RadioButton) { sort = option; shown = rules.reviewPage }
                                    .padding(horizontal = 14.dp, vertical = 9.dp),
                            )
                        }
                    }
                    current.items.forEach { ReviewCard(it) }
                    if (current.items.size < current.total) {
                        OutlineButton(app.t("review.showMore"), Modifier.fillMaxWidth()) { shown += rules.reviewPage }
                    }
                }
            }
            failed != null -> LoadFailed(failed!!) { attempt++ }
            else -> Skeleton(Modifier.fillMaxWidth().height(120.dp))
        }
    }
}

private fun sortKey(sort: String): String = when (sort) {
    "highest" -> "review.sortHighest"
    "lowest" -> "review.sortLowest"
    else -> "review.sortNewest"
}

/** The average large, both counts, and a bar per star with its share; each bar one sentence to TalkBack. */
@Composable
private fun Summary(summary: ProductReviewsPage.Summary, written: Int, maxStars: Int) {
    val app = LocalApp.current
    val percent = distributionPercent(summary, maxStars)
    Column(Card, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(String.format(java.util.Locale.US, "%.1f", summary.average), style = inter(40.sp, 800, Brand.ink))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                StarRow(summary.average, summary.count, size = 18.dp, figures = false)
                Text(
                    app.t("review.ratingsCount", "count" to summary.count) + " · " + app.t("review.writtenCount", "count" to written),
                    style = inter(13.sp, 400, Brand.muted),
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (star in maxStars downTo 1) {
                val count = summary.distribution["$star"] ?: 0
                val share = percent[star] ?: 0
                Row(
                    Modifier.clearAndSetSemantics {
                        contentDescription = app.t("review.shareOf", "stars" to app.t("review.stars", "count" to star), "percent" to share)
                    },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(Modifier.width(30.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("$star", style = inter(13.sp, 700, Brand.ink))
                        Star(1f, 11.dp)
                    }
                    Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(50)).background(Brand.tabPill)) {
                        if (summary.count > 0 && count > 0) {
                            Box(Modifier.fillMaxWidth(count.toFloat() / summary.count).height(8.dp).clip(RoundedCornerShape(50)).background(Brand.star))
                        }
                    }
                    Text("$share%", style = inter(13.sp, 400, Brand.muted), modifier = Modifier.width(40.dp), textAlign = TextAlign.End)
                }
            }
        }
    }
}

/** One review: its stars, verified purchase, the headline and words, its photos, who and when, and the seller's reply. */
@Composable
private fun ReviewCard(review: ProductReviewsPage.Item) {
    val app = LocalApp.current
    val author = review.author?.takeIf { it.isNotBlank() } ?: app.t("review.anonymous")
    Column(Card, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.semantics(mergeDescendants = true) { contentDescription = app.t("review.stars", "count" to review.rating) }) {
                for (i in 1..app.reference.rules.account.ratingMax) Star(if (i <= review.rating) 1f else 0f, 15.dp)
            }
            if (review.verifiedPurchase) Text(
                app.t("review.verified"),
                style = inter(11.sp, 700, Brand.success),
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Brand.success.copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
        review.title?.takeIf { it.isNotBlank() }?.let { Text(it, style = inter(15.sp, 700, Brand.ink)) }
        review.body?.takeIf { it.isNotBlank() }?.let { Text(it, style = inter(14.sp, 400, Brand.body, lineHeight = 20.sp)) }
        if (review.photos.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                review.photos.forEachIndexed { index, photo ->
                    RemotePhoto(
                        photo,
                        app.t("review.photoOf", "index" to index + 1, "count" to review.photos.size, "author" to author),
                        Modifier.size(72.dp).clip(RoundedCornerShape(10.dp)),
                    )
                }
            }
        }
        // The name kept to itself, or a Latin one turns the Arabic line round and scrambles its date.
        Text("⁨$author⁩ · ${shopDate(review.createdAt, app.language)}", style = inter(12.sp, 400, Brand.muted))
        review.vendorReply?.takeIf { it.isNotBlank() }?.let { reply ->
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Brand.tabPill).padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(app.t("review.vendorReply"), style = inter(12.sp, 700, Brand.navy))
                Text(reply, style = inter(13.sp, 400, Brand.body))
            }
        }
    }
}
