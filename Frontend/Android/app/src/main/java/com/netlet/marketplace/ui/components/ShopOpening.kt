package com.netlet.marketplace.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.SessionModel
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.Tab
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter

/**
 * Whether nothing at all is on sale, asked by a page that came back empty:
 * the home page's reads say, and a page opened from a link has not made them.
 */
@Composable
fun shopIsEmpty(): Boolean {
    val app = LocalApp.current
    LaunchedEffect(app.language) { app.home.load(app.language) }
    return app.home.shopEmpty
}

/**
 * What the shop says while nothing in it is on sale at all — the website's
 * `ShopOpening` and the iPhone's. Every page had its own "nothing here", and
 * each pointed at the rest of the shop, which was another empty page. This is
 * the one true answer, and its way on is the one page that is not empty:
 * selling.
 */
@Composable
fun ShopOpening(go: Go, modifier: Modifier = Modifier, onHome: Boolean = false) {
    val app = LocalApp.current
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brand.surface)
            .border(1.dp, Brand.cardLine, RoundedCornerShape(18.dp)).padding(horizontal = 20.dp, vertical = 28.dp).testTag("shop-opening"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StoreGlyph(34.dp, Brand.muted)
        Text(app.t("opening.title"), style = inter(20.sp, 700, Brand.navy), textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
        Text(app.t("opening.note"), style = inter(15.sp, 400, Brand.body), textAlign = TextAlign.Center)
        Column(Modifier.widthIn(max = 320.dp).padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            NavyButton(app.t("footer.sellWithUs"), Modifier.fillMaxWidth()) { go.sell() }
            if (!onHome) {
                OutlineButton(app.t("opening.home"), Modifier.fillMaxWidth()) { go.tab(Tab.HOME) }
            } else if (app.session.state == SessionModel.State.SignedOut) {
                OutlineButton(app.t("opening.join"), Modifier.fillMaxWidth()) {
                    app.authModePreset = true
                    go.tab(Tab.PROFILE)
                }
            }
        }
    }
}
