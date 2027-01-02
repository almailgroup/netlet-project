package com.netlet.marketplace.ui.components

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.SubcomposeAsyncImage
import com.netlet.marketplace.BuildConfig
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.model.ProductVariant
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter

/** A picture shipped with the app — the web's own files, decoded once. */
@Composable
fun assetBitmap(name: String?): ImageBitmap? {
    val context = LocalContext.current
    return remember(name) {
        name?.let { runCatching { context.assets.open(it).use { stream -> BitmapFactory.decodeStream(stream)?.asImageBitmap() } }.getOrNull() }
    }
}

/**
 * A bundled picture decoded no larger than a box of [widthPx] by [heightPx]
 * needs to cover it: a power-of-two step down from the file, never below the
 * box, so a small tile never holds a whole 1600-pixel picture. The front
 * door's tiles, three pictures at once where the band held one.
 */
@Composable
fun assetBitmap(name: String?, widthPx: Int, heightPx: Int): ImageBitmap? {
    val context = LocalContext.current
    return remember(name, widthPx, heightPx) {
        name?.let {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.assets.open(it).use { stream -> BitmapFactory.decodeStream(stream, null, bounds) }
                val options = BitmapFactory.Options().apply { inSampleSize = coverSample(bounds.outWidth, bounds.outHeight, widthPx, heightPx) }
                context.assets.open(it).use { stream -> BitmapFactory.decodeStream(stream, null, options)?.asImageBitmap() }
            }.getOrNull()
        }
    }
}

/** The largest power-of-two step down that still covers a box of [width] by [height]. */
fun coverSample(fileWidth: Int, fileHeight: Int, width: Int, height: Int): Int {
    if (fileWidth <= 0 || fileHeight <= 0 || width <= 0 || height <= 0) return 1
    // The file drawn to cover the box is `scale` of its size; a step of
    // `sample` keeps `1 / sample` of it, which must not fall below that.
    val scale = maxOf(width.toFloat() / fileWidth, height.toFloat() / fileHeight)
    var sample = 1
    while (sample * 2 * scale <= 1f) sample *= 2
    return sample
}

/** A photograph from NetLet or a seller, fitted whole on white; a path is NetLet's own `/media`. */
@Composable
fun RemotePhoto(url: String?, description: String?, modifier: Modifier = Modifier, fill: Boolean = false) {
    val full = url?.let { if (it.startsWith("/")) BuildConfig.API_BASE_URL + it else it }
    Box(modifier.background(Color.White), contentAlignment = Alignment.Center) {
        if (full != null) {
            SubcomposeAsyncImage(
                model = full,
                contentDescription = description,
                contentScale = if (fill) ContentScale.Crop else ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
                loading = { Box(Modifier.fillMaxSize().background(Brand.well)) },
                error = { Box(Modifier.fillMaxSize().background(Brand.well)) },
            )
        } else {
            Box(Modifier.fillMaxSize().background(Brand.well))
        }
    }
}

private fun Modifier.fillMaxSize(): Modifier = this.then(Modifier.fillMaxWidth().height(androidx.compose.ui.unit.Dp.Unspecified))

/** Five stars, each full, half or empty, the score to one decimal and how many said so (`StarRow`). */
@Composable
fun StarRow(average: Double, count: Int, modifier: Modifier = Modifier, size: Dp = 12.dp, figures: Boolean = true) {
    val app = LocalApp.current
    val rounded = Math.round(average * 2) / 2.0
    val said = app.t("product.ratingAriaCount", "value" to String.format(java.util.Locale.US, "%.1f", average), "max" to 5, "count" to count)
    Row(modifier.semantics(mergeDescendants = true) { contentDescription = said }, verticalAlignment = Alignment.CenterVertically) {
        for (i in 1..5) {
            val fill = when {
                rounded >= i -> 1f
                rounded >= i - 0.5 -> 0.5f
                else -> 0f
            }
            Star(fill, size)
        }
        if (figures) {
            Spacer(Modifier.width(4.dp))
            Text(String.format(java.util.Locale.US, "%.1f", average), style = inter(12.sp, 600, Brand.ink))
            Text(" ($count)", style = inter(12.sp, 400, Brand.muted))
        }
    }
}

@Composable
fun Star(fill: Float, size: Dp) {
    androidx.compose.foundation.Canvas(Modifier.size(size)) {
        val w = this.size.width
        val path = androidx.compose.ui.graphics.Path().apply {
            val cx = w / 2; val cy = w / 2; val outer = w / 2; val inner = outer * 0.45f
            for (k in 0 until 10) {
                val r = if (k % 2 == 0) outer else inner
                val a = Math.toRadians(-90.0 + k * 36.0)
                val x = cx + (r * Math.cos(a)).toFloat(); val y = cy + (r * Math.sin(a)).toFloat()
                if (k == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
        drawPath(path, Brand.starEmpty)
        if (fill > 0f) {
            val rtl = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl
            val left = if (rtl) w * (1 - fill) else 0f
            clipRect(left = left, right = left + w * fill) { drawPath(path, Brand.star) }
        }
    }
}

/** The price, the was-price struck through and the saving's badge, navy on the orange. */
@Composable
fun PriceLine(variant: ProductVariant?, fallback: com.netlet.marketplace.core.Money, size: Int = 16, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val price = variant?.price ?: fallback
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(app.price(price), style = inter(size.sp, 700, Brand.ink))
        val was = variant?.compareAtPrice?.takeIf { it > price }
        if (was != null) {
            Text(app.price(was), style = inter((size - 4).sp, 400, Brand.muted).copy(textDecoration = TextDecoration.LineThrough))
        }
    }
}

@Composable
fun SavingBadge(percent: Int, modifier: Modifier = Modifier) {
    Text(
        "−$percent%",
        style = inter(11.sp, 700, Brand.deepNavy),
        modifier = modifier.background(Brand.orange, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/** As wide as the screen inside a page that keeps a margin each side: a row that scrolls sideways reaches both edges. */
fun Modifier.pastTheMargin(margin: Dp): Modifier = layout { measurable, constraints ->
    val extra = margin.roundToPx()
    val placed = measurable.measure(constraints.copy(minWidth = constraints.maxWidth + extra * 2, maxWidth = constraints.maxWidth + extra * 2))
    layout(constraints.maxWidth, placed.height) { placed.place(-extra, 0) }
}

/** A shelf's heading, with "View all" at its end where there is more. */
@Composable
fun ShelfTitle(title: String, onViewAll: (() -> Unit)? = null, modifier: Modifier = Modifier, viewAllKey: String = "home.viewAll") {
    val app = LocalApp.current
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = inter(20.sp, 700, Brand.ink), modifier = Modifier.weight(1f))
        if (onViewAll != null) {
            Text(
                app.t(viewAllKey),
                style = inter(14.sp, 600, Brand.navy),
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onViewAll).padding(horizontal = 8.dp, vertical = 12.dp),
            )
        }
    }
}

/** What could not be loaded, in the shopper's words, with Try again. */
@Composable
fun LoadFailed(error: ApiError, title: String? = null, modifier: Modifier = Modifier, retry: () -> Unit) {
    val app = LocalApp.current
    Column(
        modifier.fillMaxWidth().padding(16.dp).background(Brand.surface, RoundedCornerShape(16.dp))
            .border(1.dp, Brand.cardLine, RoundedCornerShape(16.dp)).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title ?: app.t(error.sayKey), style = inter(15.sp, 700, Brand.navy), textAlign = TextAlign.Center)
        if (title != null) Text(app.t(error.sayKey), style = inter(13.sp, 400, Brand.body), textAlign = TextAlign.Center)
        NavyButton(app.t("home.refreshCatalog"), onClick = retry)
    }
}

@Composable
fun NavyButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(50)).background(if (enabled) Brand.navyFill else Brand.navyFill.copy(alpha = 0.45f))
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = inter(15.sp, 600, Color.White), textAlign = TextAlign.Center)
    }
}

/** The white button with a light navy rim — the card's Add to cart, the website's `PURCHASE_TONE`. */
@Composable
fun OutlineButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(50)).background(Brand.surface).border(1.dp, Brand.navy.copy(alpha = 0.22f), RoundedCornerShape(50))
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 14.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = inter(14.sp, 500, if (enabled) Brand.navy else Brand.muted), textAlign = TextAlign.Center, maxLines = 1)
    }
}

/** A count on the orange, navy figures (4.65:1), the shop's badge. */
@Composable
fun CountBadge(count: Int, modifier: Modifier = Modifier) {
    if (count <= 0) return
    Box(
        modifier.size(18.dp).background(Color.White, CircleShape).padding(1.5.dp).background(Brand.deepNavy, CircleShape).padding(1.5.dp)
            .background(Brand.orange, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(if (count > 99) "99+" else "$count", style = inter(9.sp, 700, Brand.deepNavy), maxLines = 1)
    }
}

/** A grey block standing where something is still being read. */
@Composable
fun Skeleton(modifier: Modifier) {
    Box(modifier.background(Brand.well, RoundedCornerShape(12.dp)))
}

@Composable
fun DotSeparator() = Box(Modifier.size(3.dp).background(Brand.muted, CircleShape))

/**
 * "Pay with: Cash on delivery · KNET coming soon" — the ways a store takes as a
 * shopper reads them today (`payLine`, the iPhone's `PayWithLine`): under a
 * product's price and on a store's page. A store that takes only what NetLet
 * does not take yet says it cannot be ordered right now. Each way is kept on
 * one line: "Visa / Mastercard" broke at its slash.
 */
@Composable
fun PayWithLine(methods: List<String>?, modifier: Modifier = Modifier) {
    if (methods.isNullOrEmpty()) return
    val app = LocalApp.current
    val (now, soon) = com.netlet.marketplace.model.StorePay.line(methods, app.reference.rules.storePayments.onlineLive)
    fun words(list: List<String>) = list.joinToString(" · ") { app.t(com.netlet.marketplace.model.StorePay.key(it)).replace(" / ", " / ") }
    if (now.isEmpty()) {
        Text(app.t("storePay.notYet", "list" to words(soon)), style = inter(13.sp, 600, Brand.accentInk), modifier = modifier.fillMaxWidth())
        return
    }
    val line = androidx.compose.ui.text.buildAnnotatedString {
        withStyle(androidx.compose.ui.text.SpanStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)) { append(app.t("storePay.payWith") + ": ") }
        append(words(now))
        if (soon.isNotEmpty()) {
            withStyle(androidx.compose.ui.text.SpanStyle(color = Brand.muted)) { append(" · " + app.t("storePay.soon", "list" to words(soon))) }
        }
    }
    Text(line, style = inter(13.sp, 400, Brand.navy), modifier = modifier.fillMaxWidth())
}
