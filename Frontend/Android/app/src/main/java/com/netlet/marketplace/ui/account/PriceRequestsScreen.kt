package com.netlet.marketplace.ui.account

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.model.PriceRequest
import com.netlet.marketplace.net.OffersApi
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.product.priceRequestNote
import com.netlet.marketplace.ui.product.priceRequestState
import com.netlet.marketplace.ui.BackChevron
import com.netlet.marketplace.ui.TAB_BAR_ROOM
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/**
 * Price requests, the web's `AccountOffers` and the iPhone's
 * `PriceRequestsView`: each product, what was asked, what the seller answered
 * and how long an agreed price stays good. A price still spendable is never
 * described as gone. The account's row is drawn only for somebody who has one.
 */
@Composable
fun PriceRequestsScreen(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<LoadState<List<PriceRequest>>>(LoadState.Loading) }
    suspend fun load() {
        state = try { LoadState.Loaded(app.client.call(OffersApi.list)) } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(Unit) { load() }
    LazyColumn(
        Modifier.fillMaxSize().background(Brand.ground),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = TAB_BAR_ROOM),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(Modifier.statusBarsPadding().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BackChevron { go.back() }
                    Spacer(Modifier.width(12.dp))
                    Text(app.t("offers.mine"), style = inter(22.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
                }
                Text(app.t("account.hint.offers"), style = inter(14.sp, 400, Brand.muted))
            }
        }
        when (val current = state) {
            is LoadState.Loaded -> {
                if (current.data.isEmpty()) item {
                    Text(app.t("offers.mineEmpty"), style = inter(14.sp, 400, Brand.muted), modifier = Card)
                }
                items(current.data, key = { it.id }) { row -> RequestCard(row) { row.productHandle?.let { go.product(it) } } }
            }
            is LoadState.Failed -> item { LoadFailed(current.error) { scope.launch { load() } } }
            else -> items(2) { Skeleton(Modifier.fillMaxWidth().height(110.dp)) }
        }
    }
}

@Composable
private fun RequestCard(row: PriceRequest, open: () -> Unit) {
    val app = LocalApp.current
    val offered = row.state == "offered"
    Column(Card, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Text(
                "⁨${row.productTitle}⁩",
                style = inter(15.sp, 700, if (row.productHandle != null) Brand.navy else Brand.ink),
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).clickable(enabled = row.productHandle != null, onClick = open),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                priceRequestState(app, row),
                style = inter(12.sp, 700, if (offered) Brand.success else Brand.navy),
                modifier = Modifier.clip(RoundedCornerShape(50)).background(if (offered) Brand.success.copy(alpha = 0.1f) else Brand.tint)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        row.variantLabel?.let { Text(it, style = inter(13.sp, 400, Brand.muted)) }
        Text(priceRequestNote(app, row), style = inter(13.sp, 400, Brand.body))
        row.vendorNote?.takeIf { it.isNotBlank() }?.let {
            Text(app.t("offers.sellerSaid", "note" to "\u2068$it\u2069"), style = inter(13.sp, 400, Brand.body).copy(fontStyle = FontStyle.Italic))
        }
    }
}
