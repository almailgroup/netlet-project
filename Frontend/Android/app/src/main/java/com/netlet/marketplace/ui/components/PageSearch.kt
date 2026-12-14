package com.netlet.marketplace.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.ui.BackChevron
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.SearchGlyph
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter

/*
 * A page that searches itself — the web's `PageSearchField` and the iPhone's:
 * on Categories, the Deals page, the refurbished section, the account and the
 * cart the field narrows what the page holds and never opens the shop's
 * suggestions. Nothing is asked of the server while typing.
 */

/** The field: what it searches as its placeholder, a clear disc once there are words, and the navy disc that puts the keyboard away. */
@Composable
fun PageSearchField(text: String, onText: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val focus = LocalFocusManager.current
    val words = app.t(placeholder)
    Row(
        modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(50)).background(Brand.surface)
            .border(1.dp, Brand.line, RoundedCornerShape(50)).padding(start = 16.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (text.isEmpty()) Text(words, style = inter(15.sp, 400, Brand.muted), maxLines = 1)
            BasicTextField(
                value = text,
                onValueChange = onText,
                singleLine = true,
                textStyle = inter(15.sp, 400, Brand.ink),
                cursorBrush = SolidColor(Brand.navy),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = words },
            )
        }
        if (text.isNotEmpty()) {
            Box(
                Modifier.size(36.dp).clip(CircleShape).clickable { onText("") }
                    .semantics { contentDescription = app.t("header.searchClear"); role = Role.Button },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(28.dp).clip(CircleShape).background(Brand.surface).border(1.dp, Brand.line, CircleShape), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size(10.dp)) {
                        val w = size.width
                        drawLine(Brand.muted, Offset(0f, 0f), Offset(w, w), w * 0.2f, StrokeCap.Round)
                        drawLine(Brand.muted, Offset(w, 0f), Offset(0f, w), w * 0.2f, StrokeCap.Round)
                    }
                }
            }
        }
        Spacer(Modifier.width(6.dp))
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(Brand.navyFill).clickable { focus.clearFocus() }
                .semantics { contentDescription = app.t("search.pageSubmit"); role = Role.Button },
            contentAlignment = Alignment.Center,
        ) { SearchGlyph(Color.White) }
    }
}

/** The search row a page that searches itself draws where the shop's own would be, with a way back where there is one. */
@Composable
fun PageSearchRow(text: String, onText: (String) -> Unit, placeholder: String, onBack: (() -> Unit)? = null, topInset: Boolean = false, horizontal: Dp = 16.dp) {
    Row(
        Modifier.fillMaxWidth().background(Brand.ground).then(if (topInset) Modifier.statusBarsPadding() else Modifier)
            .padding(horizontal = horizontal, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            BackChevron(onBack)
            Spacer(Modifier.width(8.dp))
        }
        PageSearchField(text, onText, placeholder, Modifier.weight(1f))
    }
}

/** Nothing on the page matches: said, with the shop's own search for the same words where it can help. */
@Composable
fun PageSearchMissed(term: String, go: Go, shopWide: Boolean = true) {
    val app = LocalApp.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.surface)
            .border(1.dp, Brand.cardLine, RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(app.t("search.pageNoMatch", "term" to term), style = inter(16.sp, 700, Brand.navy), textAlign = TextAlign.Center)
        if (shopWide) {
            Row(
                Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(50)).background(Brand.surface)
                    .border(1.dp, Brand.cardLine, RoundedCornerShape(50)).clickable { go.search(term) }
                    .semantics(mergeDescendants = true) { role = Role.Button }.padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SearchGlyph(Brand.navy)
                Text(app.t("search.wholeShop", "term" to term), style = inter(14.sp, 700, Brand.navy))
            }
        }
    }
}
