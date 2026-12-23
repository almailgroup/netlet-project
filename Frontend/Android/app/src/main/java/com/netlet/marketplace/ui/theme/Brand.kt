package com.netlet.marketplace.ui.theme

import android.content.res.AssetManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
 * `NetLetShared/BrandColors.swift`), each a light and a dark value: navy for
 * words and marks (white in the dark), `navyFill` under white words, the
 * brand orange as a fill (its words `deepNavy`, 4.65:1), the pearl ground
 * and the inks. **Every colour is read as it is drawn** (`dark` is snapshot
 * state), so choosing Dark in Preferences redraws whatever read one; a
 * colour kept in a `remember` or a top-level `val` would not follow.
 */
object Brand {
    /** Whether the app is drawn dark: the shopper's choice in Preferences, or the phone's (`Appearance`). */
    var dark by mutableStateOf(false)

    private fun pair(light: Long, night: Long) = Color(if (dark) night else light)

    /** A colour of one screen's own, in its light and its dark value (the iPhone's `Color(light:dark:)`). */
    fun of(light: Long, night: Long): Color = pair(light, night)

    /** Navy words and marks; white in the dark. */
    val navy: Color get() = pair(0xFF0A285A, 0xFFFFFFFF)
    /** Navy under white words: a button, a chosen chip, a badge's disc. */
    val navyFill: Color get() = pair(0xFF0A285A, 0xFF2B57AB)
    val navyPressed: Color get() = pair(0xFF0D3372, 0xFF244A93)
    /** A system control's colour — a switch's track, a calendar's chosen day — which white sits on in both. */
    val control: Color get() = pair(0xFF0A285A, 0xFF3D6BC4)
    /** Navy that never changes: words on the orange, on a white photo frame and on a map. */
    val deepNavy: Color = Color(0xFF0A285A)
    val orange: Color = Color(0xFFF2683A)
    val deals: Color = Color(0xFFD6201F)
    val dealsDeep: Color = Color(0xFFA3181B)
    val ground: Color get() = pair(0xFFFAFAFA, 0xFF0E121B)
    val surface: Color get() = pair(0xFFFFFFFF, 0xFF171C27)
    /** A product photo's frame, white in both: photographs are shot on white. */
    val photoFrame: Color = Color(0xFFFFFFFF)
    /** Words and marks on a white plate over a photo, which stays white in the dark. */
    val photoInk: Color = Color(0xFF16181D)
    val pearl: Color get() = pair(0xFFF3F2ED, 0xFF121722)
    val ink: Color get() = pair(0xFF1F2229, 0xFFE8ECF3)
    val nearBlack: Color get() = pair(0xFF16181D, 0xFFEDEFF3)
    val body: Color get() = pair(0xFF404553, 0xFFC4CBD7)
    val muted: Color get() = pair(0xFF536B8C, 0xFFA8AEB8)
    /** An answer that would leave nothing: there to be read, not to be pressed (the iPhone's `faint`). */
    val faint: Color get() = pair(0xFF7A8699, 0xFF838B99)
    val accentInk: Color get() = pair(0xFFA44A2B, 0xFFFFAA85)
    val success: Color get() = pair(0xFF2F5D33, 0xFF7CCB86)
    val danger: Color get() = pair(0xFF8C2F22, 0xFFFF8E7E)
    val line: Color get() = pair(0xFFD5DFEB, 0xFF364056)
    val cardLine: Color get() = pair(0xFFE6E9EF, 0xFF2A3245)
    val tint: Color get() = pair(0xFFEEF2F8, 0xFF1E2A40)
    /** NetLet Groceries' green: the grocery button's disc and the band naming it (white on it 5.4:1). */
    val grocery: Color = Color(0xFF1F7A3F)
    /** Words in NetLet Groceries' green: a chosen aisle's name. */
    val groceryInk: Color get() = pair(0xFF1B6B37, 0xFF8ED3A0)
    /** The pale green under "All" in the aisles. */
    val groceryWash: Color get() = pair(0xFFE8F4EC, 0xFF153222)
    val well: Color get() = pair(0xFFF4F6F9, 0xFF202736)
    val pressFill: Color get() = pair(0xFFF0F2F5, 0xFF232C3D)
    val star: Color = Color(0xFFFFB800)
    val starEmpty: Color get() = pair(0xFFE2E5EA, 0xFF3A4357)
    val tileField: Color get() = pair(0xFFEEF1F6, 0xFF1E2738)
    val tabPill: Color get() = pair(0xFFE9ECF1, 0xFF2A3346)
    /** A pale green under a state that is on, and the brand's pale orange under one waiting (the iPhone's `successFill`, `accentWash`). */
    val successFill: Color get() = pair(0xFFE3EFE4, 0xFF183223)
    /** NetLet's own test payment page, which takes no money: its amber ink, wash and dashed rim (the iPhone's `testInk`, `testWash`, `testRim`). */
    val testInk: Color get() = pair(0xFF6B4A12, 0xFFF0CD8A)
    val testWash: Color get() = pair(0xFFFFF8EB, 0xFF2E2612)
    val testRim: Color get() = pair(0xFFE4B363, 0xFF8A6A2E)
    /** The refurbished section's own green (the iPhone's `renewed`), its fill and its wash. */
    val renewed: Color get() = pair(0xFF1F4D36, 0xFF8ED3AD)
    val renewedFill: Color get() = pair(0xFFE3F1E8, 0xFF163428)
    val renewedWash: Color get() = pair(0xFFF1F8F4, 0xFF102219)
    val accentWash: Color get() = pair(0xFFFDF3EE, 0xFF3A2219)
    val accentLine: Color get() = pair(0xFFF0D3C6, 0xFF5C3526)
    /** A box a dropped pin filled, until the shopper changes it (the web's `.from-pin`, the iPhone's `fromPin`). */
    val fromPin: Color get() = pair(0xFFFFF6F0, 0xFF3A2419)
    val fromPinRim: Color get() = pair(0xFFF0B391, 0xFF8A5236)
    val fromPinInk: Color get() = pair(0xFF7A3A1F, 0xFFFFB894)
    /** A note that waits on something: a pale amber and its brown words. */
    val warningWash: Color get() = pair(0xFFFFF4DB, 0xFF3D311A)
    val warningInk: Color get() = pair(0xFF6E4400, 0xFFE9D1A5)
    /** The pale red under a refusal or a stop. */
    val dangerWash: Color get() = pair(0xFFFBE9E7, 0xFF3D1E1A)
    /** Green and red under white marks — a tick, a cross — which keep a deep step in the dark (white on them 5:1 and more). */
    val successSolid: Color get() = pair(0xFF2F5D33, 0xFF2F7D43)
    val dangerSolid: Color get() = pair(0xFF8C2F22, 0xFFB3261E)
    /** A quiet grey plate: a chip's ground, an empty logo, a row in a list. */
    val wash: Color get() = pair(0xFFF1F3F6, 0xFF222935)
    /** Every shadow: navy in the light, black in the dark. */
    val shadow: Color get() = pair(0xFF0A285A, 0xFF000000)
    val chevron: Color get() = pair(0xFF8AA0BD, 0xFF6F809B)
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

/**
 * The page's end as an absolute side. `TextAlign.End` follows the line's own
 * direction, so an Arabic heading over a column of Latin figures went to the
 * other side from the figures under it.
 */
@Composable
fun pageEnd(): androidx.compose.ui.text.style.TextAlign =
    if (androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl) androidx.compose.ui.text.style.TextAlign.Left
    else androidx.compose.ui.text.style.TextAlign.Right

val Int.px get() = this.sp
