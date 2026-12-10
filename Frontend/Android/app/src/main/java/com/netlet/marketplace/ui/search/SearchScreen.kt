package com.netlet.marketplace.ui.search

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.SearchResult
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.ui.BackChevron
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.SearchGlyph
import com.netlet.marketplace.ui.shopFootRoom
import com.netlet.marketplace.ui.components.CameraGlyph
import com.netlet.marketplace.ui.components.CrossGlyph
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.MicGlyph
import com.netlet.marketplace.ui.components.ProductCard
import com.netlet.marketplace.ui.components.ProductPair
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The search: the field, this phone's recent searches while it is empty,
 * products suggested as the words pause, and Enter for every result — the
 * server's search over the whole catalogue, ranked by where the words are.
 */
@Composable
fun SearchScreen(go: Go, start: String?) {
    val app = LocalApp.current
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    var text by rememberSaveable { mutableStateOf(start.orEmpty()) }
    var submitted by rememberSaveable { mutableStateOf(start) }
    var suggestions by remember { mutableStateOf<SearchResult?>(null) }
    var results by remember(submitted, app.language) { mutableStateOf<LoadState<SearchResult>>(LoadState.Idle) }
    var recent by remember { mutableStateOf(RecentSearches.read(context)) }
    val focus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val phone = phoneListener()
    val listener = (LocalListener.current ?: phone).takeIf { app.isOn("voiceSearch") }
    val photo = app.photoReadable && app.isOn("photoSearch")
    var photoOpen by remember { mutableStateOf(false) }
    // What the microphone last said: "heard" (the words are in the field to
    // be read and changed) or "nothing"; typing puts it away.
    var voiceSaid by remember { mutableStateOf<String?>(null) }

    fun submit(term: String) {
        val clean = term.trim()
        if (clean.isEmpty()) return
        keyboard?.hide()
        text = clean
        submitted = clean
        recent = RecentSearches.add(context, clean)
    }

    suspend fun loadResults(term: String) {
        results = LoadState.Loading
        results = try {
            LoadState.Loaded(app.client.call(Api.search, Api.Search(q = term, locale = app.language.code, limit = 60, stores = true)))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            LoadState.Failed(failure.asApiError())
        }
    }

    LaunchedEffect(Unit) { if (start == null) focus.requestFocus() }
    LaunchedEffect(text, submitted) {
        if (submitted != null && submitted == text) return@LaunchedEffect
        val term = text.trim()
        if (term.length < 2) { suggestions = null; return@LaunchedEffect }
        delay(200)
        suggestions = runCatching { app.client.call(Api.search, Api.Search(q = term, locale = app.language.code, limit = 6, stores = true)) }.getOrNull()
    }
    LaunchedEffect(submitted, app.language) { submitted?.let { loadResults(it) } }

    Column(Modifier.fillMaxSize().background(Brand.ground)) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            BackChevron { go.back() }
            Spacer(Modifier.width(8.dp))
            Row(
                Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(50)).background(Brand.surface)
                    .border(2.dp, Brand.navy, RoundedCornerShape(50)).padding(start = 16.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    if (text.isEmpty()) {
                        Text(app.t("header.searchPlaceholder", "example" to app.t("category.electronics").lowercase()), style = inter(15.sp, 400, Brand.muted), maxLines = 1)
                    }
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it; voiceSaid = null; if (submitted != null && it != submitted) submitted = null },
                        singleLine = true,
                        textStyle = inter(15.sp, 400, Brand.ink),
                        cursorBrush = SolidColor(Brand.navy),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submit(text) }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = app.t("header.searchAria") },
                    )
                }
                if (text.isEmpty()) {
                    if (listener != null) {
                        FieldControl(app.t("search.voice"), onClick = {
                            listener.listen(if (app.language.code == "ar") "ar-KW" else "en-US", app.t("search.voiceTitle")) { heard ->
                                if (heard.isNullOrBlank()) voiceSaid = "nothing"
                                else {
                                    text = heard
                                    submitted = null
                                    voiceSaid = "heard"
                                    focus.requestFocus()
                                }
                            }
                        }) { MicGlyph(20.dp) }
                    }
                    if (photo) {
                        FieldControl(app.t("search.photo"), onClick = { keyboard?.hide(); photoOpen = true }) { CameraGlyph(20.dp, Brand.muted) }
                    }
                } else {
                    FieldControl(app.t("header.searchClear"), onClick = {
                        text = ""
                        submitted = null
                        voiceSaid = null
                        focus.requestFocus()
                    }) { CrossGlyph(16.dp, Brand.muted) }
                }
                Box(Modifier.padding(horizontal = 4.dp).width(1.dp).height(24.dp).background(Brand.line))
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(Brand.navy).clickable { submit(text) }
                        .semantics { contentDescription = app.t("header.searchSubmit") },
                    contentAlignment = Alignment.Center,
                ) { SearchGlyph(androidx.compose.ui.graphics.Color.White) }
            }
        }
        voiceSaid?.let { said ->
            Text(
                if (said == "heard") app.t("search.voiceConfirmNote") + " " + app.t("android.voice.privacy")
                else app.t("search.voiceNothing") + ". " + app.t("search.voiceNothingNote"),
                style = inter(12.sp, 400, if (said == "heard") Brand.body else Brand.danger),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 6.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        if (photoOpen) {
            PhotoSearchSheet(
                onWords = { words -> text = words; submitted = null; voiceSaid = null; focus.requestFocus() },
                onClose = { photoOpen = false },
            )
        }
        val current = submitted
        when {
            current != null -> Results(go, current, results) { scope.launch { loadResults(current) } }
            text.trim().length >= 2 -> Suggestions(go, text.trim(), suggestions, ::submit)
            else -> Recent(go, recent, onChoose = ::submit, onClear = { RecentSearches.clear(context); recent = emptyList() })
        }
    }
}

@Composable
private fun Recent(go: Go, recent: List<String>, onChoose: (String) -> Unit, onClear: () -> Unit) {
    val app = LocalApp.current
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (recent.isNotEmpty()) RecentList(recent, onChoose, onClear)
        // Where else to go from an empty search: the deals and every store.
        Text(app.t("header.searchShortcuts"), style = inter(16.sp, 700, Brand.ink), modifier = Modifier.padding(top = if (recent.isEmpty()) 0.dp else 8.dp))
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(app.t("home.heroDeals"), false) { go.tab(com.netlet.marketplace.ui.Tab.DEALS) }
            Chip(app.t("stores.title"), false) { go.stores() }
        }
    }
}

@Composable
private fun RecentList(recent: List<String>, onChoose: (String) -> Unit, onClear: () -> Unit) {
    val app = LocalApp.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(app.t("header.recentSearches"), style = inter(16.sp, 700, Brand.ink), modifier = Modifier.weight(1f))
            Text(
                app.t("header.clearRecent"),
                style = inter(14.sp, 600, Brand.navy),
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClear)
                    .semantics { contentDescription = app.t("header.clearRecentAria") }.padding(8.dp),
            )
        }
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (term in recent) Chip(term, false) { onChoose(term) }
        }
    }
}

@Composable
private fun Suggestions(go: Go, term: String, answer: SearchResult?, onSubmit: (String) -> Unit) {
    val app = LocalApp.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        // The stores that sell what the words found lead (`SUGGESTED_STORES`).
        for (store in answer?.stores.orEmpty().take(SUGGESTED_STORES)) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { go.store(store.slug) }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                com.netlet.marketplace.ui.store.StoreMark(store.name, store.logoUrl)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(store.name, style = inter(15.sp, 700, Brand.navy), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val count = store.matching ?: store.products
                    Text(
                        when (count) { 0 -> app.t("browse.countNone"); 1 -> app.t("browse.countOne"); else -> app.t("browse.countMany", "count" to count) },
                        style = inter(12.sp, 400, Brand.muted),
                        maxLines = 1,
                    )
                }
                Text(app.t("search.kindStore"), style = inter(12.sp, 400, Brand.muted))
            }
        }
        // A department or a brand the words name, the iPhone's and the web's own rows.
        val typed = term.lowercase()
        for (department in app.reference.shopDepartments.filter { department ->
            val names = listOf(app.t(department.label), department.name, department.nameAr).map { it.lowercase() }
            (app.home.counts?.get(department.slug) ?: 1) > 0 && names.any { it.startsWith(typed) || typed.startsWith(it) }
        }) {
            KindRow(app.t(department.label), app.t("search.kindDepartment")) { go.department(department.slug) }
        }
        app.home.brands.firstOrNull { it.name.lowercase().startsWith(typed) }?.let { brand ->
            KindRow(brand.name, app.t("search.kindBrand")) { go.brand(brand.name) }
        }
        for (product in answer?.products.orEmpty().take(6)) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { go.product(product.handle) }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RemotePhoto(product.images.firstOrNull()?.url, null, Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(product.title, style = inter(14.sp, 500, Brand.ink), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(app.price(product.priceRange.min), style = inter(13.sp, 600, Brand.body))
                }
            }
        }
        Text(
            if (answer != null && answer.total > 0) app.t("header.seeAllCount", "count" to answer.total, "query" to term) else app.t("header.seeAllResults", "query" to term),
            style = inter(15.sp, 600, Brand.navy),
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onSubmit(term) }.padding(vertical = 14.dp),
        )
        if (answer != null && answer.products.isEmpty()) Text(app.t("header.noMatchYet"), style = inter(14.sp, 400, Brand.body))
    }
}

@Composable
private fun Results(go: Go, term: String, state: LoadState<SearchResult>, retry: () -> Unit) {
    val app = LocalApp.current
    LazyVerticalGrid(
        GridCells.Fixed(2),
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = shopFootRoom()),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when (state) {
            is LoadState.Loaded -> {
                val answer = state.data
                item(span = { GridItemSpan(2) }) {
                    Column(Modifier.padding(vertical = 4.dp)) {
                        answer.correctedTo?.let { Text(app.t("search.showingFor", "term" to it), style = inter(14.sp, 500, Brand.accentInk)) }
                        Text(
                            when (answer.total) { 0 -> app.t("browse.countNone"); 1 -> app.t("browse.countOne"); else -> app.t("browse.countMany", "count" to answer.total) },
                            style = inter(13.sp, 400, Brand.muted),
                        )
                    }
                }
                if (!answer.stores.isNullOrEmpty()) {
                    item(span = { GridItemSpan(2) }) {
                        com.netlet.marketplace.ui.store.StoresSellingRow(answer.stores.orEmpty(), go, Modifier.padding(vertical = 4.dp))
                    }
                }
                if (answer.products.isEmpty()) {
                    item(span = { GridItemSpan(2) }) {
                        Column(Modifier.padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(app.t("browse.emptySearch"), style = inter(17.sp, 700, Brand.ink))
                            Text(app.t("browse.emptySearchNote"), style = inter(14.sp, 400, Brand.body))
                        }
                    }
                }
                items(answer.products.chunked(2), key = { it.first().id }, span = { GridItemSpan(2) }) { pair -> ProductPair(pair) { go.product(it.handle) } }
            }
            is LoadState.Failed -> item(span = { GridItemSpan(2) }) { LoadFailed(state.error, retry = retry) }
            else -> items(4) { Skeleton(Modifier.fillMaxWidth().height(270.dp)) }
        }
    }
}

/** How many stores lead the suggestions (`SUGGESTED_STORES` on the web). */
private const val SUGGESTED_STORES = 2

/** This phone's recent searches, never sent anywhere: six, newest first. */
object RecentSearches {
    private const val KEY = "netlet.recentSearches"
    private const val MOST = 6

    fun read(context: Context): List<String> =
        context.getSharedPreferences("netlet", Context.MODE_PRIVATE).getString(KEY, null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()

    fun add(context: Context, term: String): List<String> {
        val next = (listOf(term) + read(context).filterNot { it.equals(term, ignoreCase = true) }).take(MOST)
        context.getSharedPreferences("netlet", Context.MODE_PRIVATE).edit().putString(KEY, next.joinToString("\n")).apply()
        return next
    }

    fun clear(context: Context) = context.getSharedPreferences("netlet", Context.MODE_PRIVATE).edit().remove(KEY).apply()
}

/** A department or a brand the words name: its name and what kind of thing it is. */
@Composable
private fun KindRow(title: String, kind: String, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onOpen).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = inter(15.sp, 700, Brand.navy), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(kind, style = inter(12.sp, 400, Brand.muted))
    }
}
