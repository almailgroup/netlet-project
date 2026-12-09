package com.netlet.marketplace.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.netlet.marketplace.core.TabIconDrawing
import com.netlet.marketplace.core.TabPathPart

/**
 * The tab bar's icons, the web's and the iPhone app's one drawing
 * (`content/tabIcons.ts`): absolute M, L, H, V, C and Z on a 24 grid, drawn
 * here as the iPhone draws them — a stroke, a fill or both, in the tint or in
 * the icon's own colours, and a knockout cut clear of what is under it.
 */
object TabPaths {
    fun parse(d: String): Path {
        val path = Path()
        val spaced = buildString { for (c in d) if (c in "MLHVCZ") append(" $c ") else append(c) }
        val tokens = spaced.split(Regex("\\s+")).filter { it.isNotEmpty() }
        var index = 0
        var command = "M"
        var x = 0f
        var y = 0f
        fun number(): Float = tokens.getOrNull(index++)?.toFloatOrNull() ?: 0f
        while (index < tokens.size) {
            val token = tokens[index]
            if (token.length == 1 && token in "MLHVCZ") {
                command = token
                index += 1
                if (command == "Z") path.close()
                continue
            }
            when (command) {
                "M" -> { x = number(); y = number(); path.moveTo(x, y); command = "L" }
                "L" -> { x = number(); y = number(); path.lineTo(x, y) }
                "H" -> { x = number(); path.lineTo(x, y) }
                "V" -> { y = number(); path.lineTo(x, y) }
                "C" -> {
                    val x1 = number(); val y1 = number(); val x2 = number(); val y2 = number()
                    x = number(); y = number()
                    path.cubicTo(x1, y1, x2, y2, x, y)
                }
                else -> index += 1
            }
        }
        return path
    }

    fun color(hex: String): Color? {
        val digits = hex.removePrefix("#")
        if (digits.length != 6) return null
        return digits.toLongOrNull(16)?.let { Color(0xFF000000 or it) }
    }
}

@Composable
fun TabIconImage(drawing: TabIconDrawing, filled: Boolean, tint: Color, defaultStroke: Double, defaultSize: Double, modifier: Modifier = Modifier) {
    val side: Dp = (drawing.size ?: defaultSize).dp
    val stroke = (drawing.stroke ?: defaultStroke).toFloat()
    val parts: List<TabPathPart> = if (filled) drawing.filled else drawing.outline
    val ordered = remember(parts) { (parts.filterNot { it.knockout } + parts.filter { it.knockout }).map { it to TabPaths.parse(it.d) } }
    val ink = drawing.color?.let { TabPaths.color(it.ink) } ?: tint
    val deep = drawing.color?.let { TabPaths.color(it.deep) } ?: ink
    Canvas(modifier.size(side).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
        val unit = size.width / 24f
        scale(unit, unit, pivot = Offset.Zero) {
            for ((part, path) in ordered) {
                val paint = if (part.deep) deep else ink
                val blend = if (part.knockout) BlendMode.Clear else BlendMode.SrcOver
                val outline = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
                when (part.mode) {
                    "fill" -> drawPath(path, paint, style = Fill, blendMode = blend)
                    "both" -> {
                        drawPath(path, paint, style = Fill, blendMode = blend)
                        drawPath(path, paint, style = outline, blendMode = blend)
                    }
                    else -> drawPath(path, paint, style = outline, blendMode = blend)
                }
            }
        }
    }
}
