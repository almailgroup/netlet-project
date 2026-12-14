package com.netlet.marketplace.ui.account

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.GuideText
import com.netlet.marketplace.model.ShopGuide
import com.netlet.marketplace.model.ShopGuideCard
import com.netlet.marketplace.net.ShopGuidesApi
import com.netlet.marketplace.ui.BackChevron
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.TAB_BAR_ROOM
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/**
 * The shop's guides (`/guides`, the iPhone's `GuidesView`): shopping first,
 * then selling, each a card with its picture, who it is for, how many steps,
 * its title and summary; with none, the way to help.
 */
@Composable
fun GuidesScreen(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<LoadState<List<ShopGuideCard>>>(LoadState.Loading) }
    suspend fun load() {
        state = try { LoadState.Loaded(app.client.call(ShopGuidesApi.published)) } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(Unit) { load() }
    Column(
        Modifier.fillMaxSize().background(Brand.ground).verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = TAB_BAR_ROOM),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.statusBarsPadding().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            BackChevron { go.back() }
            Spacer(Modifier.width(12.dp))
            Text(app.t("guides.title"), style = inter(22.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
        }
        Text(app.t("guides.intro"), style = inter(14.sp, 400, Brand.body))
        when (val current = state) {
            is LoadState.Loaded -> {
                val groups = GuideText.groups(current.data)
                if (groups.isEmpty()) {
                    Column(Card, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(app.t("guides.empty"), style = inter(17.sp, 700, Brand.ink))
                        Text(app.t("guides.emptyNote"), style = inter(14.sp, 400, Brand.body))
                        NavyButton(app.t("support.section")) { go.helpCentre() }
                    }
                } else {
                    for ((title, cards) in groups) {
                        Text(app.t(title), style = inter(19.sp, 700, Brand.ink), modifier = Modifier.padding(top = 6.dp).semantics { heading() })
                        for (card in cards) GuideCardView(card) { go.guide(card.slug) }
                    }
                }
            }
            is LoadState.Failed -> LoadFailed(current.error) { scope.launch { load() } }
            else -> repeat(2) { Skeleton(Modifier.fillMaxWidth().height(260.dp)) }
        }
    }
}

/** A few guides under the help page, with the way to all of them (the iPhone's `GuidesShelf`); nothing while there are none. */
@Composable
fun GuidesShelf(go: Go, limit: Int = 4) {
    val app = LocalApp.current
    var guides by remember { mutableStateOf<List<ShopGuideCard>>(emptyList()) }
    LaunchedEffect(Unit) {
        guides = try { app.client.call(ShopGuidesApi.published) } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            emptyList()
        }
    }
    if (guides.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(app.t("guides.helpTitle"), style = inter(19.sp, 700, Brand.ink), modifier = Modifier.weight(1f).semantics { heading() })
            Text(
                app.t("guides.all"),
                style = inter(14.sp, 700, Brand.navy),
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { go.guides() }.padding(horizontal = 8.dp, vertical = 12.dp),
            )
        }
        for (card in guides.take(limit)) GuideCardView(card) { go.guide(card.slug) }
    }
}

/** Guides as a row scrolled sideways, each card 264 wide: the home page's newest three. */
@Composable
fun GuideCardRow(guides: List<ShopGuideCard>, go: Go) {
    androidx.compose.foundation.lazy.LazyRow(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(guides.size, key = { guides[it].slug }) { index ->
            Box(Modifier.width(264.dp)) { GuideCardView(guides[index]) { go.guide(guides[index].slug) } }
        }
    }
}

/** Who a guide is for and how many steps it has, the line over its title. */
private fun audienceLine(app: AppModel, audience: String, steps: Int): String =
    app.t(if (audience == "seller") "guides.forSellers" else "guides.forShoppers") + " · " + app.t("guides.stepCount", "count" to steps)

@Composable
private fun GuideCardView(card: ShopGuideCard, onOpen: () -> Unit) {
    val app = LocalApp.current
    val arabic = app.language.isRightToLeft
    val title = GuideText.pick(arabic, card.title, card.titleAr)
    val summary = GuideText.pick(arabic, card.summary, card.summaryAr)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.surface)
            .border(1.dp, Brand.cardLine, RoundedCornerShape(16.dp)).clickable(onClick = onOpen),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f).background(Brand.tint)) {
            if (card.imageUrl != null) RemotePhoto(card.imageUrl, null, Modifier.fillMaxSize(), fill = true)
        }
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(audienceLine(app, card.audience, card.stepCount), style = inter(12.sp, 600, Brand.accentInk))
            Text(title, style = inter(17.sp, 800, Brand.navy))
            if (summary.isNotBlank()) Text(summary, style = inter(14.sp, 400, Brand.body), maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** One guide (`/guides/<slug>`, the iPhone's `GuideView`): its steps in order, each with its picture and number. */
@Composable
fun GuideScreen(go: Go, slug: String) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var state by remember(slug) { mutableStateOf<LoadState<ShopGuide?>>(LoadState.Loading) }
    suspend fun load() {
        state = try { LoadState.Loaded(app.client.call(ShopGuidesApi.bySlug, ShopGuidesApi.Slug(slug))) } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(slug) { load() }
    Column(
        Modifier.fillMaxSize().background(Brand.ground).verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = TAB_BAR_ROOM),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(Modifier.statusBarsPadding().padding(vertical = 8.dp)) { BackChevron { go.back() } }
        when (val current = state) {
            is LoadState.Loaded -> {
                val guide = current.data
                if (guide == null) {
                    Column(Card, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(app.t("guides.notFound"), style = inter(17.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
                        Text(app.t("guides.notFoundNote"), style = inter(14.sp, 400, Brand.body))
                        NavyButton(app.t("guides.all")) { go.guides() }
                    }
                } else {
                    GuideContentView(guide)
                    OutlineButton(app.t("guides.all"), Modifier.fillMaxWidth()) { go.guides() }
                    OutlineButton(app.t("guides.stillStuck"), Modifier.fillMaxWidth()) { go.helpCentre() }
                }
            }
            is LoadState.Failed -> LoadFailed(current.error) { scope.launch { load() } }
            else -> {
                Skeleton(Modifier.fillMaxWidth().height(40.dp))
                Skeleton(Modifier.fillMaxWidth().height(280.dp))
            }
        }
    }
}

@Composable
private fun GuideContentView(guide: ShopGuide) {
    val app = LocalApp.current
    val arabic = app.language.isRightToLeft
    Text(GuideText.pick(arabic, guide.title, guide.titleAr), style = inter(26.sp, 800, Brand.ink), modifier = Modifier.semantics { heading() })
    Text(audienceLine(app, guide.audience, guide.steps.size), style = inter(13.sp, 600, Brand.accentInk))
    GuideText.pick(arabic, guide.summary, guide.summaryAr).takeIf { it.isNotBlank() }?.let {
        Text(it, style = inter(15.sp, 400, Brand.body))
    }
    guide.steps.forEachIndexed { index, step ->
        val stepTitle = GuideText.pick(arabic, step.title, step.titleAr)
        Column(Card, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            step.imageUrl?.let { image ->
                Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(12.dp)).background(Brand.tint)) {
                    RemotePhoto(image, stepTitle, Modifier.fillMaxSize(), fill = true)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(28.dp).background(Brand.navyFill, CircleShape)
                        .clearAndSetSemantics { contentDescription = app.t("guides.stepN", "n" to index + 1) },
                    contentAlignment = Alignment.Center,
                ) { Text("${index + 1}", style = inter(14.sp, 800, Color.White)) }
                Spacer(Modifier.width(10.dp))
                Text(stepTitle, style = inter(17.sp, 800, Brand.navy), modifier = Modifier.weight(1f).semantics { heading() })
            }
            for (paragraph in GuideText.paragraphs(GuideText.pick(arabic, step.body, step.bodyAr))) {
                Text(paragraph, style = inter(15.sp, 400, Brand.body, lineHeight = 22.sp))
            }
        }
    }
}
