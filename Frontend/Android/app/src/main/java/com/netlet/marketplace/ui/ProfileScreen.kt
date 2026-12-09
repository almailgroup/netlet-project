package com.netlet.marketplace.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.assetBitmap
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter

/** The Profile tab: the language, until signing in arrives with the account's pages. */
@Composable
fun ProfileScreen(go: Go) {
    val app = LocalApp.current
    Column(
        Modifier.fillMaxSize().background(Brand.ground).statusBarsPadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        assetBitmap(app.reference.assets.logo)?.let { Image(it, app.t("header.home"), contentScale = ContentScale.Fit, modifier = Modifier.height(44.dp).width(140.dp)) }
        Text(app.t("header.accountMenu"), style = inter(24.sp, 700, Brand.ink))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brand.surface).border(1.dp, Brand.cardLine, RoundedCornerShape(18.dp)).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(app.t("header.changeLanguage"), style = inter(15.sp, 500, Brand.ink), modifier = Modifier.weight(1f))
            OutlineButton(app.t("header.language")) { app.choose(app.language.other) }
        }
    }
}
