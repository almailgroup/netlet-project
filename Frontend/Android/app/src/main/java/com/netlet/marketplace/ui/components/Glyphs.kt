package com.netlet.marketplace.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.netlet.marketplace.ui.theme.Brand

/*
 * The cart's small pictures, drawn on a 24 grid as the tab bar's are, in one
 * line weight. They are for the eye: each sits beside words that say the same.
 */

private fun DrawScope.line(width: Float = 2f) = Stroke(width = size.width * width / 24f, cap = StrokeCap.Round, join = StrokeJoin.Round)
private fun DrawScope.u(value: Float) = size.width * value / 24f

/** A bin: taking a line out of the bag. */
@Composable
fun BinGlyph(size: Dp = 18.dp, tint: Color = Brand.navy) = Canvas(Modifier.size(size)) {
    val path = Path().apply {
        moveTo(u(4f), u(7f)); lineTo(u(20f), u(7f))
        moveTo(u(9f), u(7f)); lineTo(u(9f), u(4.5f)); lineTo(u(15f), u(4.5f)); lineTo(u(15f), u(7f))
        moveTo(u(6f), u(7f)); lineTo(u(7f), u(20f)); lineTo(u(17f), u(20f)); lineTo(u(18f), u(7f))
        moveTo(u(10f), u(11f)); lineTo(u(10f), u(16f))
        moveTo(u(14f), u(11f)); lineTo(u(14f), u(16f))
    }
    drawPath(path, tint, style = line())
}

/** A fingerprint: signing in with a fingerprint or a face. Lucide's, the website's icon set, on its 24 grid. */
@Composable
fun FingerprintGlyph(size: Dp = 20.dp, tint: Color = Brand.navy) = Canvas(Modifier.size(size)) {
    scale(this.size.width / 24f, pivot = Offset.Zero) {
        for (path in FINGERPRINT_PATHS) drawPath(path, tint, style = Stroke(width = 2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

private val FINGERPRINT_PATHS by lazy { FINGERPRINT.map { androidx.compose.ui.graphics.vector.PathParser().parsePathString(it).toPath() } }

private val FINGERPRINT = listOf(
    "M12 10a2 2 0 0 0-2 2c0 1.02-.1 2.51-.26 4",
    "M14 13.12c0 2.38 0 6.38-1 8.88",
    "M17.29 21.02c.12-.6.43-2.3.5-3.02",
    "M2 12a10 10 0 0 1 18-6",
    "M2 16h.01",
    "M21.8 16c.2-2 .131-5.354 0-6",
    "M5 19.5C5.5 18 6 15 6 12a6 6 0 0 1 .34-2",
    "M8.65 22c.21-.66.45-1.32.57-2",
    "M9 6.8a6 6 0 0 1 9 5.2v2",
)

/** A microphone: searching by voice. */
@Composable
fun MicGlyph(size: Dp = 18.dp, tint: Color = Brand.muted) = Canvas(Modifier.size(size)) {
    val path = Path().apply {
        moveTo(u(12f), u(2.5f))
        cubicTo(u(10.3f), u(2.5f), u(9f), u(3.8f), u(9f), u(5.5f))
        lineTo(u(9f), u(11.5f))
        cubicTo(u(9f), u(13.2f), u(10.3f), u(14.5f), u(12f), u(14.5f))
        cubicTo(u(13.7f), u(14.5f), u(15f), u(13.2f), u(15f), u(11.5f))
        lineTo(u(15f), u(5.5f))
        cubicTo(u(15f), u(3.8f), u(13.7f), u(2.5f), u(12f), u(2.5f))
        close()
        moveTo(u(5.5f), u(10.5f))
        cubicTo(u(5.5f), u(14.1f), u(8.4f), u(17.5f), u(12f), u(17.5f))
        cubicTo(u(15.6f), u(17.5f), u(18.5f), u(14.1f), u(18.5f), u(10.5f))
        moveTo(u(12f), u(17.5f)); lineTo(u(12f), u(21.5f))
    }
    drawPath(path, tint, style = line())
}

/** A camera: searching by a photo. */
@Composable
fun CameraGlyph(size: Dp = 18.dp, tint: Color = Brand.muted) = Canvas(Modifier.size(size)) {
    val path = Path().apply {
        moveTo(u(3f), u(8.5f))
        cubicTo(u(3f), u(7.4f), u(3.9f), u(6.5f), u(5f), u(6.5f))
        lineTo(u(7.5f), u(6.5f)); lineTo(u(9.2f), u(4f)); lineTo(u(14.8f), u(4f)); lineTo(u(16.5f), u(6.5f))
        lineTo(u(19f), u(6.5f))
        cubicTo(u(20.1f), u(6.5f), u(21f), u(7.4f), u(21f), u(8.5f))
        lineTo(u(21f), u(18f))
        cubicTo(u(21f), u(19.1f), u(20.1f), u(20f), u(19f), u(20f))
        lineTo(u(5f), u(20f))
        cubicTo(u(3.9f), u(20f), u(3f), u(19.1f), u(3f), u(18f))
        close()
    }
    drawPath(path, tint, style = line())
    drawCircle(tint, radius = u(3.5f), center = Offset(u(12f), u(13f)), style = line())
}

/** A cross: emptying the search field. */
@Composable
fun CrossGlyph(size: Dp = 16.dp, tint: Color = Brand.muted) = Canvas(Modifier.size(size)) {
    val path = Path().apply {
        moveTo(u(6f), u(6f)); lineTo(u(18f), u(18f))
        moveTo(u(18f), u(6f)); lineTo(u(6f), u(18f))
    }
    drawPath(path, tint, style = line())
}

/** Two columns in a frame: products side by side. */
@Composable
fun ColumnsGlyph(size: Dp = 18.dp, tint: Color = Brand.navy) = Canvas(Modifier.size(size)) {
    drawRoundRect(tint, topLeft = Offset(u(3f), u(4f)), size = Size(u(18f), u(16f)), cornerRadius = CornerRadius(u(2f)), style = line())
    drawLine(tint, Offset(u(12f), u(4f)), Offset(u(12f), u(20f)), strokeWidth = u(2f))
}

/** A map pin: where the order goes. */
@Composable
fun PinGlyph(size: Dp = 18.dp, tint: Color = Brand.accentInk) = Canvas(Modifier.size(size)) {
    val path = Path().apply {
        moveTo(u(12f), u(21f))
        cubicTo(u(7f), u(15.5f), u(5f), u(12.5f), u(5f), u(9.5f))
        cubicTo(u(5f), u(5.4f), u(8.1f), u(2.5f), u(12f), u(2.5f))
        cubicTo(u(15.9f), u(2.5f), u(19f), u(5.4f), u(19f), u(9.5f))
        cubicTo(u(19f), u(12.5f), u(17f), u(15.5f), u(12f), u(21f))
        close()
    }
    drawPath(path, tint, style = line())
    drawCircle(tint, radius = u(2.4f), center = Offset(u(12f), u(9.5f)), style = line())
}

/** A shop front: "Sold by". */
@Composable
fun StoreGlyph(size: Dp = 16.dp, tint: Color = Brand.navy) = Canvas(Modifier.size(size)) {
    val path = Path().apply {
        moveTo(u(3.5f), u(9f)); lineTo(u(5f), u(4f)); lineTo(u(19f), u(4f)); lineTo(u(20.5f), u(9f)); close()
        moveTo(u(5f), u(9f)); lineTo(u(5f), u(20f)); lineTo(u(19f), u(20f)); lineTo(u(19f), u(9f))
        moveTo(u(10f), u(20f)); lineTo(u(10f), u(14f)); lineTo(u(14f), u(14f)); lineTo(u(14f), u(20f))
    }
    drawPath(path, tint, style = line())
}

/** A delivery van, facing the page's way. */
@Composable
fun TruckGlyph(size: Dp = 16.dp, tint: Color = Brand.body) {
    val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(Modifier.size(size).scale(if (mirrored) -1f else 1f, 1f)) {
        val path = Path().apply {
            moveTo(u(2.5f), u(6f)); lineTo(u(14f), u(6f)); lineTo(u(14f), u(16.5f)); lineTo(u(2.5f), u(16.5f)); close()
            moveTo(u(14f), u(9.5f)); lineTo(u(18.5f), u(9.5f)); lineTo(u(21.5f), u(13f)); lineTo(u(21.5f), u(16.5f)); lineTo(u(14f), u(16.5f))
        }
        drawPath(path, tint, style = line())
        drawCircle(Brand.surface, radius = u(2.2f), center = Offset(u(7f), u(17.5f)))
        drawCircle(tint, radius = u(2.2f), center = Offset(u(7f), u(17.5f)), style = line())
        drawCircle(Brand.surface, radius = u(2.2f), center = Offset(u(17.5f), u(17.5f)))
        drawCircle(tint, radius = u(2.2f), center = Offset(u(17.5f), u(17.5f)), style = line())
    }
}

/** A tick: free, done. */
@Composable
fun TickGlyph(size: Dp = 14.dp, tint: Color = Brand.success) = Canvas(Modifier.size(size)) {
    val path = Path().apply { moveTo(u(4.5f), u(12.5f)); lineTo(u(9.5f), u(17.5f)); lineTo(u(19.5f), u(6.5f)) }
    drawPath(path, tint, style = line(2.6f))
}

/**
 * A chevron pointing onward — right on an English page, left on an Arabic one
 * — or back with [back]. Drawn, never the text "‹" or "›": those are mirrored
 * by the text's own layout on an Arabic page, so code that also swapped them by
 * language pointed every one the wrong way (`TextChevronsTest`).
 */
@Composable
fun ChevronGlyph(size: Dp = 12.dp, tint: Color = Brand.muted, back: Boolean = false) {
    val mirrored = (LocalLayoutDirection.current == LayoutDirection.Rtl) != back
    Canvas(Modifier.size(size).scale(if (mirrored) -1f else 1f, 1f)) {
        val path = Path().apply { moveTo(u(9f), u(5f)); lineTo(u(16f), u(12f)); lineTo(u(9f), u(19f)) }
        drawPath(path, tint, style = line(2.4f))
    }
}

/**
 * A fold's chevron: down while its group is open, turned to point onward
 * (right on an English page, left on an Arabic one) while it is folded.
 */
@Composable
fun FoldChevron(open: Boolean, size: Dp = 12.dp, tint: Color = Brand.muted) {
    val onward = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 90f else -90f
    val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 0f else onward, label = "fold")
    Canvas(Modifier.size(size).graphicsLayer { rotationZ = turn }) {
        val path = Path().apply { moveTo(u(5f), u(9f)); lineTo(u(12f), u(16f)); lineTo(u(19f), u(9f)) }
        drawPath(path, tint, style = line(2.4f))
    }
}

/** Three dots: a line's menu. */
@Composable
fun DotsGlyph(size: Dp = 18.dp, tint: Color = Brand.navy) = Canvas(Modifier.size(size)) {
    for (x in listOf(5f, 12f, 19f)) drawCircle(tint, radius = u(1.9f), center = Offset(u(x), u(12f)))
}

/** A bookmark: save for later. */
@Composable
fun BookmarkGlyph(size: Dp = 18.dp, tint: Color = Brand.navy) = Canvas(Modifier.size(size)) {
    val path = Path().apply { moveTo(u(6f), u(3.5f)); lineTo(u(18f), u(3.5f)); lineTo(u(18f), u(20.5f)); lineTo(u(12f), u(16f)); lineTo(u(6f), u(20.5f)); close() }
    drawPath(path, tint, style = line())
}

/** A present: a wishlist. */
@Composable
fun GiftGlyph(size: Dp = 18.dp, tint: Color = Brand.navy) = Canvas(Modifier.size(size)) {
    drawRoundRect(tint, topLeft = Offset(u(4f), u(10f)), size = Size(u(16f), u(10.5f)), cornerRadius = CornerRadius(u(1.5f)), style = line())
    drawRoundRect(tint, topLeft = Offset(u(3f), u(7f)), size = Size(u(18f), u(3f)), cornerRadius = CornerRadius(u(1f)), style = line())
    val path = Path().apply {
        moveTo(u(12f), u(7f)); lineTo(u(12f), u(20.5f))
        moveTo(u(12f), u(7f)); cubicTo(u(10f), u(3f), u(6f), u(4f), u(8f), u(7f))
        moveTo(u(12f), u(7f)); cubicTo(u(14f), u(3f), u(18f), u(4f), u(16f), u(7f))
    }
    drawPath(path, tint, style = line())
}

/** Four sparks, large and small: something NetLet AI does. */
@Composable
fun SparkleGlyph(size: Dp = 16.dp, tint: Color = Brand.accentInk) = Canvas(Modifier.size(size)) {
    fun spark(cx: Float, cy: Float, r: Float) = Path().apply {
        moveTo(u(cx), u(cy - r))
        quadraticTo(u(cx + r * 0.18f), u(cy - r * 0.18f), u(cx + r), u(cy))
        quadraticTo(u(cx + r * 0.18f), u(cy + r * 0.18f), u(cx), u(cy + r))
        quadraticTo(u(cx - r * 0.18f), u(cy + r * 0.18f), u(cx - r), u(cy))
        quadraticTo(u(cx - r * 0.18f), u(cy - r * 0.18f), u(cx), u(cy - r))
        close()
    }
    drawPath(spark(10f, 13f, 9f), tint)
    drawPath(spark(19f, 5f, 3.5f), tint)
}

/** A magnifier inside the corners of a frame: looking for things like the one in the photo (lucide's scan-search). */
@Composable
fun ScanGlyph(size: Dp = 16.dp, tint: Color = Brand.navy) = Canvas(Modifier.size(size)) {
    val corners = Path().apply {
        moveTo(u(3f), u(7f)); lineTo(u(3f), u(5f)); quadraticTo(u(3f), u(3f), u(5f), u(3f)); lineTo(u(7f), u(3f))
        moveTo(u(17f), u(3f)); lineTo(u(19f), u(3f)); quadraticTo(u(21f), u(3f), u(21f), u(5f)); lineTo(u(21f), u(7f))
        moveTo(u(21f), u(17f)); lineTo(u(21f), u(19f)); quadraticTo(u(21f), u(21f), u(19f), u(21f)); lineTo(u(17f), u(21f))
        moveTo(u(7f), u(21f)); lineTo(u(5f), u(21f)); quadraticTo(u(3f), u(21f), u(3f), u(19f)); lineTo(u(3f), u(17f))
        moveTo(u(14.1f), u(14.1f)); lineTo(u(16f), u(16f))
    }
    drawPath(corners, tint, style = line())
    drawCircle(tint, radius = u(3f), center = Offset(u(12f), u(12f)), style = line())
}

/** A padlock: a private list (lucide's lock). */
@Composable
fun LockGlyph(size: Dp = 16.dp, tint: Color = Brand.navy) = Canvas(Modifier.size(size)) {
    drawRoundRect(tint, topLeft = Offset(u(4f), u(11f)), size = Size(u(16f), u(10f)), cornerRadius = CornerRadius(u(2f)), style = line())
    val shackle = Path().apply {
        moveTo(u(8f), u(11f)); lineTo(u(8f), u(7.5f))
        cubicTo(u(8f), u(2.5f), u(16f), u(2.5f), u(16f), u(7.5f))
        lineTo(u(16f), u(11f))
    }
    drawPath(shackle, tint, style = line())
}

/** A lightning bolt: Express delivery. */
@Composable
fun BoltGlyph(size: Dp = 16.dp, tint: Color = Brand.navy) = Canvas(Modifier.size(size)) {
    val path = Path().apply {
        moveTo(u(13.5f), u(2.5f)); lineTo(u(5f), u(13.5f)); lineTo(u(11.5f), u(13.5f))
        lineTo(u(10.5f), u(21.5f)); lineTo(u(19f), u(10.5f)); lineTo(u(12.5f), u(10.5f)); close()
    }
    drawPath(path, tint)
}

/** A price tag: asking for a better price. */
@Composable
fun TagGlyph(size: Dp = 18.dp, tint: Color = Brand.navy) {
    val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(Modifier.size(size).scale(if (mirrored) -1f else 1f, 1f)) {
        val path = Path().apply {
            moveTo(u(3f), u(4.5f)); lineTo(u(3f), u(11f)); lineTo(u(13f), u(21f)); lineTo(u(21f), u(13f)); lineTo(u(11f), u(3f)); lineTo(u(4.5f), u(3f)); close()
        }
        drawPath(path, tint, style = line())
        drawCircle(tint, radius = u(1.6f), center = Offset(u(7.5f), u(7.5f)))
    }
}

/**
 * A PDF file: a white page with its corner folded, two lines of words and a
 * red tag reading "PDF" across its foot — the web's and the iPhone's
 * `PdfFileMark`, drawn the same way round in Arabic. Its 22 × 26 grid is the
 * web's.
 */
@Composable
fun PdfFileMark(label: String, height: Dp = 26.dp) {
    val width = height * 22f / 26f
    // A picture of a file, never mirrored: its tag sits where the drawing puts it on either page.
    androidx.compose.runtime.CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { PdfFileMarkLtr(label, width, height) }
}

@Composable
private fun PdfFileMarkLtr(label: String, width: Dp, height: Dp) {
    androidx.compose.foundation.layout.Box(Modifier.size(width, height)) {
        Canvas(Modifier.size(width, height)) {
            val k = size.width / 22f
            val page = Path().apply {
                moveTo(5f * k, 1.5f * k); lineTo(13.6f * k, 1.5f * k); lineTo(19.5f * k, 7.4f * k)
                lineTo(19.5f * k, 23f * k); quadraticTo(19.5f * k, 24.5f * k, 18f * k, 24.5f * k)
                lineTo(5f * k, 24.5f * k); quadraticTo(3.5f * k, 24.5f * k, 3.5f * k, 23f * k)
                lineTo(3.5f * k, 3f * k); quadraticTo(3.5f * k, 1.5f * k, 5f * k, 1.5f * k); close()
            }
            val stroke = Stroke(width = 1.5f * k, join = StrokeJoin.Round)
            drawPath(page, Color.White)
            drawPath(page, Brand.navy, style = stroke)
            val fold = Path().apply {
                moveTo(13.6f * k, 1.5f * k); lineTo(13.6f * k, 6f * k); quadraticTo(13.6f * k, 7.4f * k, 15f * k, 7.4f * k); lineTo(19.5f * k, 7.4f * k)
            }
            drawPath(fold, Brand.navy, style = stroke)
            val lines = Color(0xFF9FB0C8)
            drawLine(lines, Offset(7f * k, 10f * k), Offset(14f * k, 10f * k), strokeWidth = 1.4f * k, cap = StrokeCap.Round)
            drawLine(lines, Offset(7f * k, 13f * k), Offset(16f * k, 13f * k), strokeWidth = 1.4f * k, cap = StrokeCap.Round)
            drawRoundRect(Color(0xFFD6201F), Offset(0.75f * k, 15.5f * k), Size(16.5f * k, 7.5f * k), CornerRadius(1.6f * k))
        }
        androidx.compose.material3.Text(
            label,
            modifier = Modifier.align(androidx.compose.ui.Alignment.BottomStart)
                .padding(bottom = height * 3f / 26f).size(width * 17.25f / 22f, height * 7.5f / 26f),
            style = androidx.compose.ui.text.TextStyle(
                color = Color.White,
                fontSize = androidx.compose.ui.unit.TextUnit(height.value * 5.6f / 26f, androidx.compose.ui.unit.TextUnitType.Sp),
                fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                lineHeight = androidx.compose.ui.unit.TextUnit(height.value * 7.5f / 26f, androidx.compose.ui.unit.TextUnitType.Sp),
                platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
            ),
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** Lucide's paths, the website's icon set, drawn on its 24 grid at its line weight. */
@Composable
private fun LucideGlyph(paths: List<androidx.compose.ui.graphics.Path>, size: Dp, tint: Color) = Canvas(Modifier.size(size)) {
    scale(this.size.width / 24f, pivot = Offset.Zero) {
        for (path in paths) drawPath(path, tint, style = Stroke(width = 2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

private fun lucide(vararg data: String) = data.map { androidx.compose.ui.graphics.vector.PathParser().parsePathString(it).toPath() }

private val PENCIL_PATHS by lazy {
    lucide("M21.174 6.812a1 1 0 0 0-3.986-3.987L3.842 16.174a2 2 0 0 0-.5.83l-1.321 4.352a.5.5 0 0 0 .623.622l4.353-1.32a2 2 0 0 0 .83-.497z", "m15 5 4 4")
}
private val PHONE_PATHS by lazy {
    lucide("M13.832 16.568a1 1 0 0 0 1.213-.303l.355-.465A2 2 0 0 1 17 15h3a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2A18 18 0 0 1 2 4a2 2 0 0 1 2-2h3a2 2 0 0 1 2 2v3a2 2 0 0 1-.8 1.6l-.468.351a1 1 0 0 0-.292 1.233 14 14 0 0 0 6.392 6.384")
}
private val LIST_PATHS by lazy { lucide("m3 17 2 2 4-4", "m3 7 2 2 4-4", "M13 6h8", "M13 12h8", "M13 18h8") }

/** A pencil: changing something already saved. */
@Composable
fun PencilGlyph(size: Dp = 18.dp, tint: Color = Brand.navy) = LucideGlyph(PENCIL_PATHS, size, tint)

/** A telephone: the number something is found by. */
@Composable
fun PhoneGlyph(size: Dp = 18.dp, tint: Color = Brand.navy) = LucideGlyph(PHONE_PATHS, size, tint)

/** A ticked list: opening a list. */
@Composable
fun ListGlyph(size: Dp = 18.dp, tint: Color = Brand.navy) = LucideGlyph(LIST_PATHS, size, tint)

private fun circle(cx: Float, cy: Float, r: Float) = "M${cx + r} ${cy}a$r $r 0 1 1 ${-2 * r} 0a$r $r 0 1 1 ${2 * r} 0"

private val SPEAKER_PATHS by lazy {
    lucide(
        "M11 4.702a.705.705 0 0 0-1.203-.498L6.413 7.587A1.4 1.4 0 0 1 5.416 8H3a1 1 0 0 0-1 1v6a1 1 0 0 0 1 1h2.416a1.4 1.4 0 0 1 .997.413l3.383 3.384A.705.705 0 0 0 11 19.298z",
        "M16 9a5 5 0 0 1 0 6", "M19.364 18.364a9 9 0 0 0 0-12.728",
    )
}
private val SHARE_PATHS by lazy { lucide(circle(18f, 5f, 3f), circle(6f, 12f, 3f), circle(18f, 19f, 3f), "M8.59 13.51 15.42 17.49", "M15.41 6.51 8.59 10.49") }
private val COPY_PATHS by lazy { lucide("M10 8h10a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H10a2 2 0 0 1-2-2V10a2 2 0 0 1 2-2z", "M4 16c-1.1 0-2-.9-2-2V4c0-1.1.9-2 2-2h10c1.1 0 2 .9 2 2") }
private val REFRESH_PATHS by lazy {
    lucide("M3 12a9 9 0 0 1 9-9 9.75 9.75 0 0 1 6.74 2.74L21 8", "M21 3v5h-5", "M21 12a9 9 0 0 1-9 9 9.75 9.75 0 0 1-6.74-2.74L3 16", "M8 16H3v5")
}
private val SEARCH_PATHS by lazy { lucide(circle(11f, 11f, 8f), "m21 21-4.3-4.3") }
private val UNDO_PATHS by lazy { lucide("M9 14 4 9l5-5", "M4 9h10.5a5.5 5.5 0 0 1 5.5 5.5a5.5 5.5 0 0 1-5.5 5.5H11") }
private val CARD_PATHS by lazy { lucide("M4 5h16a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z", "M2 10h20") }
private val BULB_PATHS by lazy {
    lucide("M15 14c.2-1 .7-1.7 1.5-2.5 1-.9 1.5-2.2 1.5-3.5A6 6 0 0 0 6 8c0 1 .2 2.2 1.5 3.5.7.7 1.3 1.5 1.5 2.5", "M9 18h6", "M10 22h4")
}
private val SCALE_PATHS by lazy {
    lucide(
        "m16 16 3-8 3 8c-.87.65-1.92 1-3 1s-2.13-.35-3-1Z", "m2 16 3-8 3 8c-.87.65-1.92 1-3 1s-2.13-.35-3-1Z",
        "M7 21h10", "M12 3v18", "M3 7h2c2 0 5-1 7-2 2 1 5 2 7 2h2",
    )
}

/** A speaker: reading an answer aloud. */
@Composable
fun SpeakerGlyph(size: Dp = 18.dp, tint: Color = Brand.navy) = LucideGlyph(SPEAKER_PATHS, size, tint)

/** Three joined dots: the phone's share sheet, the same way round in either language. */
@Composable
fun ShareGlyph(size: Dp = 18.dp, tint: Color = Brand.navy) = LucideGlyph(SHARE_PATHS, size, tint)

/** Two sheets: copying words. */
@Composable
fun CopyGlyph(size: Dp = 18.dp, tint: Color = Brand.navy) = LucideGlyph(COPY_PATHS, size, tint)

/** Two arrows round: asking again for another answer. */
@Composable
fun RefreshGlyph(size: Dp = 18.dp, tint: Color = Brand.navy) = LucideGlyph(REFRESH_PATHS, size, tint)

/** A magnifier: finding something. */
@Composable
fun SearchGlyph(size: Dp = 18.dp, tint: Color = Brand.navy) = LucideGlyph(SEARCH_PATHS, size, tint)

/** An arrow turning back: returns, mirrored on an Arabic page. */
@Composable
fun UndoGlyph(size: Dp = 18.dp, tint: Color = Brand.navy) {
    val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(Modifier.scale(if (mirrored) -1f else 1f, 1f)) { LucideGlyph(UNDO_PATHS, size, tint) }
}

/** A card: paying. */
@Composable
fun CardGlyph(size: Dp = 18.dp, tint: Color = Brand.navy) = LucideGlyph(CARD_PATHS, size, tint)

/** A light bulb: what something is good for. */
@Composable
fun BulbGlyph(size: Dp = 18.dp, tint: Color = Brand.navy) = LucideGlyph(BULB_PATHS, size, tint)

/** Scales: comparing. */
@Composable
fun ScaleGlyph(size: Dp = 18.dp, tint: Color = Brand.navy) = LucideGlyph(SCALE_PATHS, size, tint)
