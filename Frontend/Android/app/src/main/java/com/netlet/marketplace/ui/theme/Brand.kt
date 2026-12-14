package com.netlet.marketplace.ui.theme

import android.content.res.AssetManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/**
 * NetLet's colours, the website's and the iPhone app's (`Brand` in
 * `NetLetShared/BrandColors.swift`): navy for words and marks, the brand
 * orange as a fill (its words navy, 4.65:1), the pearl ground and the inks.
 */
object Brand {
    val navy = Color(0xFF0A285A)
    val navyPressed = Color(0xFF0D3372)
    val orange = Color(0xFFF2683A)
    val deals = Color(0xFFD6201F)
    val dealsDeep = Color(0xFFA3181B)
    val ground = Color(0xFFFAFAFA)
    val surface = Color(0xFFFFFFFF)
    val pearl = Color(0xFFF3F2ED)
    val ink = Color(0xFF1F2229)
    val nearBlack = Color(0xFF16181D)
    val body = Color(0xFF404553)
    val muted = Color(0xFF536B8C)
    val accentInk = Color(0xFFA44A2B)
    val success = Color(0xFF2F5D33)
    val danger = Color(0xFF8C2F22)
    val line = Color(0xFFD5DFEB)
    val cardLine = Color(0xFFE6E9EF)
    val tint = Color(0xFFEEF2F8)
    /** NetLet Groceries' green: the grocery button's disc and the band naming it (white on it 5.4:1). */
    val grocery = Color(0xFF1F7A3F)
    /** Words in NetLet Groceries' green: a chosen aisle's name. */
    val groceryInk = Color(0xFF1B6B37)
    /** The pale green under "All" in the aisles. */
    val groceryWash = Color(0xFFE8F4EC)
    val well = Color(0xFFF4F6F9)
    val pressFill = Color(0xFFF0F2F5)
    val star = Color(0xFFFFB800)
    val starEmpty = Color(0xFFE2E5EA)
    val tileField = Color(0xFFEEF1F6)
    val tabPill = Color(0xFFE9ECF1)
    /** A pale green under a state that is on, and the brand's pale orange under one waiting (the iPhone's `successFill`, `accentWash`). */
    val successFill = Color(0xFFE3EFE4)
    /** NetLet's own test payment page, which takes no money: its amber ink, wash and dashed rim (the iPhone's `testInk`, `testWash`, `testRim`). */
    val testInk = Color(0xFF6B4A12)
    val testWash = Color(0xFFFFF8EB)
    val testRim = Color(0xFFE4B363)
    /** The refurbished section's own green (the iPhone's `renewed`), its fill and its wash. */
    val renewed = Color(0xFF1F4D36)
    val renewedFill = Color(0xFFE3F1E8)
    val renewedWash = Color(0xFFF1F8F4)
    val accentWash = Color(0xFFFDF3EE)
    /** A box a dropped pin filled, until the shopper changes it (the web's `.from-pin`, the iPhone's `fromPin`). */
    val fromPin = Color(0xFFFFF6F0)
    val fromPinRim = Color(0xFFF0B391)
    val fromPinInk = Color(0xFF7A3A1F)
}

/** Inter, the website's face, from the iPhone app's variable file. */
object Inter {
    @Volatile private var family: FontFamily? = null

    @OptIn(ExperimentalTextApi::class)
    fun family(assets: AssetManager): FontFamily = family ?: synchronized(this) {
        family ?: FontFamily(
            listOf(400, 500, 600, 700, 800).map { weight ->
                Font(
                    path = "InterVariable.ttf",
                    assetManager = assets,
                    weight = FontWeight(weight),
                    variationSettings = FontVariation.Settings(FontVariation.weight(if (weight == 800) 700 else weight)),
                )
            },
        ).also { family = it }
    }
}

@Composable
fun interFamily(): FontFamily {
    val context = LocalContext.current
    return remember { Inter.family(context.assets) }
}

/**
 * Inter at a size and weight, in an ink. **Every line takes its own
 * direction and the page's alignment** — the web's `dir="auto"` with
 * `align-parent`: left unspecified, Compose lays a line out in the page's
 * direction whatever it says, so English on the Arabic page read
 * "?When will my order arrive" and a title's full stop jumped to its start.
 */
@Composable
fun inter(size: TextUnit, weight: Int = 400, color: Color = Brand.ink, lineHeight: TextUnit = TextUnit.Unspecified): TextStyle =
    TextStyle(
        fontFamily = interFamily(),
        fontSize = size,
        fontWeight = FontWeight(weight),
        color = color,
        lineHeight = lineHeight,
        textDirection = androidx.compose.ui.text.style.TextDirection.Content,
        textAlign = pageStart(),
    )

/** The page's start as an absolute side, so a line in the other direction still sits where the page's lines do. */
@Composable
fun pageStart(): androidx.compose.ui.text.style.TextAlign =
    if (androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl) androidx.compose.ui.text.style.TextAlign.Right
    else androidx.compose.ui.text.style.TextAlign.Left

val Int.px get() = this.sp
