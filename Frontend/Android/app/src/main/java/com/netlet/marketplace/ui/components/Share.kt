package com.netlet.marketplace.ui.components

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.netlet.marketplace.BuildConfig
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.model.ReferralLink
import com.netlet.marketplace.ui.theme.Brand

/**
 * A product's address on the shop, with the member's code in it where there
 * is one — so every Share a member makes earns them points, and anybody
 * else's is a plain link (a non-member's code would earn nothing).
 */
fun productLink(handle: String, code: String?): String = BuildConfig.API_BASE_URL.trimEnd('/') + ReferralLink.productPath(handle, code)

/** The phone's own share sheet, with the product's name and its link. */
fun shareProduct(context: Context, sheetTitle: String, title: String, link: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, title)
        putExtra(Intent.EXTRA_TEXT, link)
    }
    context.startActivity(Intent.createChooser(send, sheetTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/**
 * A file the app made, handed to the phone's share sheet — to the bank's app,
 * to Files, to mail; the page never decides where. It is written to the
 * cache's `shared/` folder, which only the file provider hands out, and only
 * for that send.
 */
fun shareFile(context: Context, sheetTitle: String, filename: String, mimeType: String, content: String): Boolean = runCatching {
    val folder = java.io.File(context.cacheDir, "shared").apply { mkdirs() }
    // A name from the server is a name, never a path.
    val safe = filename.replace(Regex("[^A-Za-z0-9._-]"), "-").ifBlank { "netlet-file" }
    val file = java.io.File(folder, safe)
    file.writeText(content, Charsets.UTF_8)
    val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = mimeType.ifBlank { "application/octet-stream" }
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, sheetTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}.isSuccess

/** A file the app made as bytes — a PDF — handed to the share sheet the same way as `shareFile`. */
fun shareBytes(context: Context, sheetTitle: String, filename: String, mimeType: String, bytes: ByteArray): Boolean = runCatching {
    val folder = java.io.File(context.cacheDir, "shared").apply { mkdirs() }
    val safe = filename.replace(Regex("[^A-Za-z0-9._-]"), "-").ifBlank { "netlet-file" }
    val file = java.io.File(folder, safe)
    file.writeBytes(bytes)
    val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = mimeType.ifBlank { "application/octet-stream" }
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, sheetTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}.isSuccess

/**
 * A file the server sent, opened in whatever the phone reads it with — a PDF
 * viewer, the gallery — through the same `shared/` folder and file provider,
 * read-only and for that one view. False where nothing on the phone opens it.
 */
fun openFile(context: Context, sheetTitle: String, filename: String, mimeType: String, bytes: ByteArray): Boolean = runCatching {
    val folder = java.io.File(context.cacheDir, "shared").apply { mkdirs() }
    val safe = filename.replace(Regex("[^A-Za-z0-9._-]"), "-").ifBlank { "netlet-file" }
    val file = java.io.File(folder, safe)
    file.writeBytes(bytes)
    val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val view = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mimeType.ifBlank { "application/octet-stream" })
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(view, sheetTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}.isSuccess

/** The share disc on a product's photo, beside the heart: the arrow out of a tray, the iPhone's share mark. */
@Composable
fun ShareDisc(handle: String, title: String, modifier: Modifier = Modifier, size: Dp = 42.dp) {
    val app = LocalApp.current
    val context = LocalContext.current
    val label = app.t("product.share", "name" to title)
    Box(
        modifier.size(size).shadow(2.dp, CircleShape).clip(CircleShape).background(Color.White)
            .clickable { shareProduct(context, label, title, productLink(handle, app.memberCode?.code)) }
            .semantics { contentDescription = label; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) {
        ShareGlyph(Modifier.size(size * 0.48f), Brand.deepNavy)
    }
}

/** An arrow rising out of an open tray, drawn on a 24 grid. */
@Composable
fun ShareGlyph(modifier: Modifier = Modifier, tint: Color = Brand.navy) {
    Canvas(modifier) {
        val unit = this.size.minDimension / 24f
        val stroke = Stroke(width = 2f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val tray = Path().apply {
            moveTo(8f * unit, 9f * unit)
            lineTo(5f * unit, 9f * unit)
            lineTo(5f * unit, 21f * unit)
            lineTo(19f * unit, 21f * unit)
            lineTo(19f * unit, 9f * unit)
            lineTo(16f * unit, 9f * unit)
        }
        drawPath(tray, tint, style = stroke)
        drawLine(tint, Offset(12f * unit, 3f * unit), Offset(12f * unit, 14f * unit), strokeWidth = 2f * unit, cap = StrokeCap.Round)
        val head = Path().apply {
            moveTo(8.5f * unit, 6.5f * unit)
            lineTo(12f * unit, 3f * unit)
            lineTo(15.5f * unit, 6.5f * unit)
        }
        drawPath(head, tint, style = stroke)
    }
}
