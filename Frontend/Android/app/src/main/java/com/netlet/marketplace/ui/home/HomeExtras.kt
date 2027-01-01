package com.netlet.marketplace.ui.home

import com.netlet.marketplace.model.FrontBanner
import com.netlet.marketplace.net.FrontBannerApi
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.Shelves
import com.netlet.marketplace.model.HomeBanner
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.model.Recommendations
import com.netlet.marketplace.model.ShopGuideCard
import com.netlet.marketplace.model.TasteWords
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.net.ShopGuidesApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.ui.components.ChevronGlyph
import com.netlet.marketplace.ui.components.ProductPair
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * The home page's shelves that depend on something besides the catalogue —
 * the iPhone's `HomeBanners`, `SponsoredShelf`, `RecommendedRail` and
 * `GuideShelf`. Each is absent until it has something true to show: no house
 * banner standing in, no "Picked for you" over a list that is nobody's, no
 * guides heading over none.
 *
 * **Their answers are held by the page, never by the row that draws them**:
 * a row of the home page's lazy list is thrown away once it is scrolled well
 * past, and one that read its own answer came back empty and grew again under
 * the finger as it was scrolled back to. They are asked when the page appears
 * (and again in another language), never while somebody is on it — a first
 * press on Add gives the bag its id, and asked again then, "Picked for you"
 * would appear above the shelf being shopped and push it down the screen.
 */
@Stable
class HomeExtras {
    /** The pictures NetLet's administrator uploaded for the big tile at the top (`homeBanner.list`); none shows NetLet's own. */
    var frontBanners by mutableStateOf<List<FrontBanner>>(emptyList())
        private set
    var banners by mutableStateOf<List<HomeBanner>>(emptyList())
        private set
    var sponsored by mutableStateOf<List<Product>>(emptyList())
        private set
    var forMe by mutableStateOf<Recommendations?>(null)
        private set
    var dealsForMe by mutableStateOf<Recommendations?>(null)
        private set
    var guides by mutableStateOf<List<ShopGuideCard>>(emptyList())
        private set

    suspend fun load(app: AppModel) = coroutineScope {
        val locale = app.language.code
        val recommending = app.isOn("recommendations")
        val viewed = app.viewed.ids.ifEmpty { null }
        val front = async { quietly(emptyList()) { app.client.call(FrontBannerApi.list) } }
        val banners = async { quietly(emptyList()) { app.client.call(Api.homeBanners, Api.LocaleOnly(locale)) } }
        val sponsored = async { quietly(emptyList()) { app.client.call(Api.sponsored, Api.SponsoredQuery("home", locale = locale)) } }
        val forMe = async { if (!recommending) null else quietly(null) { app.client.call(Api.forMe, Api.ForMe(app.cart.id, 8, locale, viewed)) } }
        val deals = async { if (!recommending) null else quietly(null) { app.client.call(Api.forMe, Api.ForMe(app.cart.id, 8, locale, viewed, onOffer = true)) } }
        val guides = async {
            if (!app.isOn("articles")) emptyList()
            else quietly(emptyList()) { app.client.call(ShopGuidesApi.published).filter { it.audience == "shopper" }.take(GUIDES_SHOWN) }
        }
        this@HomeExtras.frontBanners = front.await()
        this@HomeExtras.banners = banners.await()
        this@HomeExtras.sponsored = sponsored.await()
        this@HomeExtras.forMe = forMe.await()
        this@HomeExtras.dealsForMe = deals.await()
        this@HomeExtras.guides = guides.await()
    }

    companion object {
        /** The newest three shoppers' guides. */
        const val GUIDES_SHOWN = 3
    }
}

/** An answer, or `otherwise` for any way it did not come; a cancellation is never swallowed. */
internal suspend fun <T> quietly(otherwise: T, read: suspend () -> T): T = try {
    read()
} catch (failure: Throwable) {
    if (failure is CancellationException) throw failure
    otherwise
}

/**
 * The paid banners as a carousel that never moves on its own — a swipe, the
 * arrows, a count — with Sponsored and the store under every slide, and
 * absent when nothing approved runs today.
 */
@Composable
fun HomeBanners(banners: List<HomeBanner>, go: Go) {
    if (banners.isEmpty()) return
    val app = LocalApp.current
    val context = LocalContext.current
    val still = remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    val pager = rememberPagerState { banners.size }
    val scope = rememberCoroutineScope()
    fun move(by: Int) {
        val target = (pager.currentPage + by).coerceIn(0, banners.size - 1)
        scope.launch { if (still) pager.scrollToPage(target) else pager.animateScrollToPage(target) }
    }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(3f).clip(RoundedCornerShape(20.dp)).testTag("home-banners")
                .semantics { contentDescription = app.t("ads.bannersTitle") },
        ) {
            HorizontalPager(pager, Modifier.fillMaxSize()) { index ->
                val banner = banners[index]
                val sponsoredBy = app.t("ads.sponsored") + " · " + banner.storeName
                Box(
                    Modifier.fillMaxSize().clickable { go.product(banner.productHandle) }.testTag("home-banner-${banner.id}")
                        .semantics(mergeDescendants = true) {
                            role = Role.Button
                            contentDescription = banner.headline + ", " + app.t("ads.sponsored") + ", " + banner.storeName
                            if (banners.size > 1) stateDescription = app.t("ads.slideOf", "index" to index + 1, "total" to banners.size)
                        },
                ) {
                    RemotePhoto(banner.imageUrl, null, Modifier.fillMaxSize(), fill = true)
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.5f to Color.Black.copy(alpha = 0f), 1f to Color.Black.copy(alpha = 0.55f))))
                    Column(Modifier.align(Alignment.BottomStart).padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(banner.headline, style = inter(15.sp, 800, Color.White), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(sponsoredBy, style = inter(11.sp, 600, Color.White.copy(alpha = 0.9f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (banners.size > 1) {
                Row(Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    BannerArrow(previous = true, shown = pager.currentPage > 0) { move(-1) }
                    Spacer(Modifier.weight(1f))
                    BannerArrow(previous = false, shown = pager.currentPage < banners.size - 1) { move(1) }
                }
            }
        }
        if (banners.size > 1) {
            Text(
                app.t("ads.slideOf", "index" to pager.currentPage + 1, "total" to banners.size),
                style = inter(12.sp, 600, Brand.muted),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun BannerArrow(previous: Boolean, shown: Boolean, onClick: () -> Unit) {
    val app = LocalApp.current
    // A hidden arrow keeps its room, so the other never moves.
    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
        if (shown) {
            Box(
                Modifier.size(36.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.9f)).border(1.dp, Brand.cardLine, CircleShape)
                    .clickable(onClick = onClick)
                    .semantics { role = Role.Button; contentDescription = app.t(if (previous) "ads.previousBanner" else "ads.nextBanner") },
                contentAlignment = Alignment.Center,
            ) { ChevronGlyph(size = 16.dp, tint = Brand.deepNavy, back = previous) }
        }
    }
}

/** "Sponsored · the store": the line every paid card carries in its store's place. */
private fun sponsoredNote(app: AppModel, product: Product): String =
    app.t("ads.sponsored") + (product.vendor?.let { " · $it" } ?: "")

/**
 * Paid placements on the home page, on a shelf of their own under its own
 * heading and labelled on every card — never folded into a sort.
 */
@Composable
fun HomeSponsoredShelf(products: List<Product>, go: Go) {
    if (products.isEmpty()) return
    val app = LocalApp.current
    Column(Modifier.padding(vertical = 24.dp).testTag("sponsored-home"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(app.t("ads.homeTitle"), style = inter(20.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
                SponsoredPill()
            }
            Text(app.t("ads.disclosure"), style = inter(12.sp, 400, Brand.muted))
        }
        ProductStrip(products, go) { sponsoredNote(app, it) }
    }
}

/**
 * A department's paid placements: a strip of their own above the grid, so the
 * grid stays in the order the shopper chose.
 */
@Composable
fun DepartmentSponsoredStrip(products: List<Product>, go: Go) {
    if (products.isEmpty()) return
    val app = LocalApp.current
    Column(Modifier.padding(bottom = 24.dp).testTag("sponsored-department"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(app.t("ads.sponsored"), style = inter(15.sp, 800, Brand.navy), modifier = Modifier.semantics { heading() })
        Text(app.t("ads.disclosure"), style = inter(12.sp, 400, Brand.muted))
        Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            for (pair in products.chunked(2)) ProductPair(pair, { sponsoredNote(app, it) }) { go.product(it.handle) }
        }
    }
}

@Composable
private fun SponsoredPill() {
    val app = LocalApp.current
    Text(
        app.t("ads.sponsored"),
        style = inter(11.sp, 700, Brand.navy),
        modifier = Modifier.background(Brand.navy.copy(alpha = 0.08f), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** Why a product was picked, in the shopper's words. */
private fun reasonText(app: AppModel, reason: Recommendations.Reason): String =
    if (reason.key == "taste.becausePrice") app.t(reason.key)
    else app.t(reason.key, "value" to (TasteWords.reasonKey(reason, app.reference.departments, app.reference.occasions)?.let { app.t(it) } ?: reason.value.orEmpty()))

/**
 * "Picked for you", or with `deals` "Deals picked for you" — drawn only when it
 * is personal (a rail with that title over a list that is nobody's is a claim
 * checked once and never trusted again), with each card's reason and the terms
 * it learnt from in the page's language. `quiet`, on the home page: a row
 * scrolled sideways, and nothing under a full row (`Shelves.FLOOR`); under
 * Saved, where it is the page's one shelf, a grid of four.
 */
@Composable
fun RecommendedRail(answer: Recommendations?, go: Go, quiet: Boolean, deals: Boolean = false) {
    val app = LocalApp.current
    if (answer == null || !answer.personalised || answer.items.isEmpty()) return
    if (quiet && answer.items.size < Shelves.FLOOR) return
    val terms = answer.terms.take(4).map { term -> TasteWords.key(term, app.reference.departments, app.reference.occasions)?.let { app.t(it) } ?: term }
    val reasons = answer.items.associate { it.product.id to it.reasons.firstOrNull() }
    fun note(product: Product): String? = reasons[product.id]?.let { reasonText(app, it) }
    Column(Modifier.padding(vertical = 24.dp).testTag(if (deals) "rail-deals-for-me" else "rail-for-me"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.padding(horizontal = if (quiet) 16.dp else 0.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(app.t(if (deals) "rail.personalDeals.title" else "taste.railPersonal"), style = inter(20.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
                Text(app.t(if (deals) "rail.personalDeals.note" else "taste.railNotePersonal", "terms" to app.list(terms)), style = inter(13.sp, 400, Brand.muted))
            }
            if (answer.refinedByModel) {
                Text(
                    app.t("taste.refined"),
                    style = inter(11.sp, 700, Brand.navy),
                    modifier = Modifier.background(Brand.navy.copy(alpha = 0.08f), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        val products = answer.items.map { it.product }
        if (quiet) {
            ProductStrip(products, go) { note(it) }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                for (pair in products.take(4).chunked(2)) ProductPair(pair, { note(it) }) { go.product(it.handle) }
            }
        }
    }
}

/** The newest three shoppers' guides as a row scrolled sideways, as every section of the home page is. */
@Composable
fun HomeGuidesRow(guides: List<ShopGuideCard>, go: Go) {
    if (guides.isEmpty()) return
    val app = LocalApp.current
    Column(Modifier.padding(vertical = 24.dp).testTag("home-guides"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        com.netlet.marketplace.ui.components.ShelfTitle(app.t("guides.homeTitle"), { go.guides() }, viewAllKey = "guides.all")
        com.netlet.marketplace.ui.account.GuideCardRow(guides, go)
    }
}
