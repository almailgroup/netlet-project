package com.netlet.marketplace.ui.categories

import com.netlet.marketplace.ui.components.tilePress
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.BrandCount
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.ui.BackChevron
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.shopFootRoom
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/**
 * Every brand on the shelf (`/brands`, the iPhone's `BrandsView`): a rounded
 * square each, three to a row, with how many of its products are on sale; a
 * press opens everything of that brand.
 */
@Composable
fun BrandsScreen(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<LoadState<List<BrandCount>>>(LoadState.Loading) }
    suspend fun load() {
        state = try { LoadState.Loaded(app.client.call(Api.brands)) } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(Unit) { load() }
    Column(
        Modifier.fillMaxSize().background(Brand.ground).verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = shopFootRoom()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.statusBarsPadding().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            BackChevron { go.back() }
            Spacer(Modifier.width(12.dp))
            Text(app.t("brands.title"), style = inter(22.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
        }
        Text(app.t("brands.note"), style = inter(15.sp, 400, Brand.body))
        when (val current = state) {
            is LoadState.Loaded -> if (current.data.isEmpty()) {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.surface).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(app.t("brands.empty"), style = inter(17.sp, 700, Brand.ink))
                    Text(app.t("brands.emptyNote"), style = inter(14.sp, 400, Brand.body).copy(textAlign = TextAlign.Center))
                }
            } else {
                for (row in current.data.chunked(3)) {
                    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        for (brand in row) BrandTile(brand, Modifier.weight(1f)) { go.brand(brand.name) }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            is LoadState.Failed -> LoadFailed(current.error, title = app.t("brands.loadFailed")) { scope.launch { load() } }
            else -> Skeleton(Modifier.fillMaxWidth().height(160.dp))
        }
    }
}

/** A brand: its initial on the pale field, its name and how many of its products are on sale. */
@Composable
fun BrandTile(brand: BrandCount, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val app = LocalApp.current
    val count = app.t(if (brand.count == 1) "home.brandCountOne" else "home.brandCountMany", "count" to brand.count)
    Column(
        modifier.tilePress(RoundedCornerShape(20.dp), onClick = onOpen)
            .semantics(mergeDescendants = true) { role = Role.Button; contentDescription = "${brand.name}, $count" },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(20.dp)).background(Brand.tileField), contentAlignment = Alignment.Center) {
            Text(brand.name.trim().firstOrNull()?.uppercase() ?: "·", style = inter(34.sp, 800, Brand.navy))
        }
        Text(brand.name, style = inter(13.sp, 700, Brand.navy).copy(textAlign = TextAlign.Center), maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(count, style = inter(12.sp, 400, Brand.muted), maxLines = 1)
    }
}
