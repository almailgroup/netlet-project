package com.netlet.marketplace.ui.portal

import com.netlet.marketplace.ui.components.ChevronGlyph
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.core.PhotoPrep
import com.netlet.marketplace.model.AdBooking
import com.netlet.marketplace.model.AdQuote
import com.netlet.marketplace.model.AdWords
import com.netlet.marketplace.model.FulfilmentPage
import com.netlet.marketplace.model.PlacementCalendar
import com.netlet.marketplace.model.PortalPage
import com.netlet.marketplace.model.SellerProduct
import com.netlet.marketplace.net.PlacementsApi
import com.netlet.marketplace.net.PortalApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.shopDay
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.product.Stepper
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * Paid placements — the web's `/admin/ads` and the iPhone's `PortalAdsView`.
 * A store books a product into a place by the Kuwaiti day against what it
 * has earned; the fee accrues a day at a time and comes off the payout run. A
 * home banner waits for NetLet, who reads it with the store's discount permit
 * beside it and must say why it turns one down.
 */
@Composable
fun PortalPlacements(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val rules = app.reference.portal.ads
    val admin = app.seller?.kind == "admin"
    val reviews = app.sellerCan("product.review", null)
    var page by remember { mutableStateOf(1) }
    var bookings by remember { mutableStateOf<LoadState<FulfilmentPage<AdBooking>>>(LoadState.Loading) }
    var waiting by remember { mutableStateOf<List<AdBooking>>(emptyList()) }
    var cancelling by remember { mutableStateOf<AdBooking?>(null) }

    suspend fun load() {
        if (reviews) {
            try {
                waiting = app.client.call(PlacementsApi.list, PlacementsApi.BookingPage(1, waiting = true)).rows
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
            }
        }
        bookings = try {
            LoadState.Loaded(app.client.call(PlacementsApi.list, PlacementsApi.BookingPage(page)))
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            if (bookings is LoadState.Loaded) bookings else LoadState.Failed(failure.asApiError())
        }
    }
    // Who is asking can arrive after the page opens: what waits for NetLet is read once it is known.
    LaunchedEffect(page, reviews) { load() }

    PortalFrame(go, app.t("admin.ads"), app.t(if (admin) "ads.noteAdmin" else "ads.noteStore")) {
        // The home page's sponsored products are asked for and paid for on their own page, once the app draws it.
        if (PortalPage.parse("/admin/sponsored") != null) item(key = "sponsored") {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.tint)
                    .clickable { go.portal("/admin/sponsored") }.semantics { role = Role.Button }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(app.t("ads.homeMoved") + " " + app.t("admin.sponsored"), style = inter(13.sp, 500, Brand.navy), modifier = Modifier.weight(1f))
                ChevronGlyph(12.dp, Brand.muted)
            }
        }
        AdWords.bookable(rules).forEach { slot ->
            item(key = "rate-$slot") {
                Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(app.t(AdWords.slotKey(slot), "department" to app.t("ads.yourDepartment")), style = inter(14.sp, 600, Brand.navy))
                    Text(
                        app.t("ads.rateLine", "rate" to shownAmount(app, rules.rates[slot] ?: "0"), "places" to (rules.capacity[slot] ?: 0).toString()),
                        style = inter(13.sp, 400, Brand.body),
                    )
                    if (slot == "home_banner") Text(app.t("ads.bannerRateNote"), style = inter(12.sp, 400, Brand.muted))
                }
            }
        }
        if (app.seller?.kind == "vendor") item(key = "book") { BookingForm { scope.launch { load() } } }
        if (reviews && waiting.isNotEmpty()) {
            item(key = "waiting-title") { Heading(app.t("ads.bannersWaiting")) }
            waiting.forEach { booking -> item(key = "waiting-${booking.id}") { BannerReview(booking) { scope.launch { load() } } } }
        }
        item(key = "bookings-title") { Heading(app.t("ads.bookings")) }
        when (val state = bookings) {
            is LoadState.Loaded -> {
                if (state.data.rows.isEmpty()) item(key = "none") {
                    Text(app.t("ads.none"), style = inter(15.sp, 500, Brand.body), textAlign = TextAlign.Center, modifier = PortalCard.padding(18.dp).fillMaxWidth())
                } else {
                    state.data.rows.forEach { booking -> item(key = "booking-${booking.id}") { BookingRow(go, booking, admin) { cancelling = booking } } }
                    item(key = "pager") { Pager(state.data.page, state.data.pageSize, state.data.total) { page = it } }
                }
            }
            is LoadState.Failed -> item { LoadFailed(state.error) { scope.launch { load() } } }
            else -> item { Skeleton(Modifier.fillMaxWidth().height(120.dp)) }
        }
    }

    cancelling?.let { booking ->
        val verb = app.t(if (admin) "ads.takeDown" else "ads.cancel")
        AskFirst(
            app.t(if (admin) "ads.takeDownTitle" else "ads.cancelTitle", "product" to "⁨${booking.productTitle}⁩"),
            app.t(if (booking.state == "upcoming" || booking.state == "inReview") "ads.cancelFree" else "ads.cancelToday"),
            verb, danger = true, onDismiss = { cancelling = null },
        ) {
            cancelling = null
            scope.launch {
                try {
                    app.client.call(PlacementsApi.cancel, PlacementsApi.Id(booking.id))
                    app.toast(app.t("ads.cancelled"))
                    load()
                } catch (failure: Throwable) {
                    if (failure is CancellationException) throw failure
                    app.toast(saveRefusal(app, failure))
                }
            }
        }
    }
}

/**
 * Booking a product into a place: the product, the place, a banner's picture
 * and words, the first day and how many — or a run picked on the calendar —
 * the cost and what the store's earnings leave, and Book behind a question
 * that says the total. What stops a booking is said beside the cost.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BookingForm(booked: () -> Unit) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rules = app.reference.portal.ads
    var search by remember { mutableStateOf("") }
    var products by remember { mutableStateOf<List<SellerProduct>>(emptyList()) }
    var productId by remember { mutableStateOf<Int?>(null) }
    var slot by remember { mutableStateOf("department") }
    var startsOn by remember { mutableStateOf(AdWords.addDays(AdWords.todayInKuwait(), 1)) }
    var days by remember { mutableStateOf(7) }
    var quote by remember { mutableStateOf<AdQuote?>(null) }
    var choosingDay by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf(false) }
    var booking by remember { mutableStateOf(false) }
    var tried by remember { mutableStateOf(false) }
    var mediaId by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<String?>(null) }
    var uploading by remember { mutableStateOf(false) }
    var headline by remember { mutableStateOf("") }
    var headlineAr by remember { mutableStateOf("") }
    val banner = slot == "home_banner"
    val bannerProblem = if (!banner) null else if (mediaId == null) "ads.bannerNeedsImage"
    else AdWords.headlineProblem(headline, true, rules.headlineMax) ?: AdWords.headlineProblem(headlineAr, false, rules.headlineMax)

    LaunchedEffect(search) {
        delay(250)
        try {
            products = app.client.call(PortalApi.products, PortalApi.ProductList(pageSize = 50, query = search.trim().ifEmpty { null }, status = "published")).rows
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
        }
    }
    LaunchedEffect(productId, slot, startsOn, days) {
        val product = productId ?: run { quote = null; return@LaunchedEffect }
        quote = try {
            app.client.call(PlacementsApi.quote, PlacementsApi.Ask(product, slot, startsOn, days))
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            null
        }
    }

    fun upload(uri: Uri) {
        uploading = true
        scope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } } ?: throw PhotoPrep.Problem.Unreadable
                // The largest 3:1 box the picture holds, centred, so the preview is what the home page draws.
                val jpeg = withContext(Dispatchers.Default) { PhotoPrep.banner(bytes, rules.bannerAspect, rules.bannerMinWidth, rules.bannerMaxWidth) }
                val stored = app.client.upload("/api/media", "image/jpeg", jpeg, "media.failed")
                mediaId = AdWords.mediaId(stored.url)
                preview = stored.url
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
                val key = if (failure is PhotoPrep.Problem) failure.message.orEmpty() else failure.asApiError().sayKey
                app.toast(app.t(if (key.isEmpty() || key == "error.serverProblem") "media.failed" else key))
            } finally { uploading = false }
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(::upload) }

    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(app.t("ads.bookTitle"), style = inter(16.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        LabeledField(label = app.t("ads.findProduct"), value = search, onChange = { search = it.take(160) })
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(app.t("ads.product"), style = inter(14.sp, 600, Brand.ink))
            val options = products.map { it.id to "⁨${if (app.language.isRightToLeft) it.titleAr?.takeIf(String::isNotBlank) ?: it.title else it.title}⁩" }
            MenuChoice(options.firstOrNull { it.first == productId }?.second ?: "—", app.t("ads.product"), options) { productId = it }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(app.t("ads.place"), style = inter(14.sp, 600, Brand.ink))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AdWords.bookable(rules).forEach { option ->
                    Chip(app.t(AdWords.slotKey(option), "department" to app.t("ads.yourDepartment")), slot == option) { slot = option }
                }
            }
        }
        if (banner) {
            Text(app.t("ads.bannerReviewNote"), style = inter(13.sp, 400, Brand.body), modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Brand.tint).padding(10.dp))
            Text(app.t("ads.bannerPicture"), style = inter(14.sp, 600, Brand.ink))
            Text(app.t("ads.bannerPictureHint"), style = inter(12.sp, 400, Brand.muted))
            preview?.let { url ->
                RemotePhoto(url, app.t("ads.bannerPreview"), Modifier.fillMaxWidth().aspectRatio(rules.bannerAspect.toFloat()).clip(RoundedCornerShape(12.dp)))
            }
            OutlineButton(app.t(if (uploading) "storeDocs.uploading" else if (preview == null) "ads.bannerChoose" else "ads.bannerReplace"), enabled = !uploading) {
                pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LabeledField(
                    label = app.t("ads.bannerHeadline"), value = headline, onChange = { headline = it.take(rules.headlineMax) },
                    problem = AdWords.headlineProblem(headline, false, rules.headlineMax)?.let(app::t),
                )
                Text(app.t("ads.bannerHeadlineHint", "max" to rules.headlineMax.toString()), style = inter(12.sp, 400, Brand.muted))
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LabeledField(
                    label = app.t("ads.bannerHeadlineAr"), value = headlineAr, onChange = { headlineAr = it.take(rules.headlineMax) },
                    problem = AdWords.headlineProblem(headlineAr, false, rules.headlineMax)?.let(app::t),
                )
                Text(app.t("ads.bannerHeadlineArHint"), style = inter(12.sp, 400, Brand.muted))
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(app.t("ads.startsOn"), style = inter(14.sp, 600, Brand.ink))
            OutlineButton(shopDay(startsOn, app.language)) { choosingDay = true }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(app.t("ads.days", "max" to rules.maxDays.toString()), style = inter(14.sp, 600, Brand.ink), modifier = Modifier.weight(1f))
            Stepper(days, rules.maxDays, floor = 1) { days = it }
        }
        val product = productId
        if (product == null) {
            Text(app.t("ads.calendarPickProduct"), style = inter(13.sp, 400, if (tried) Brand.danger else Brand.muted))
        } else {
            PlacementCalendarCard(product, slot, startsOn, days) { from, length -> startsOn = from; days = length }
        }
        quote?.takeIf { product != null }?.let { shown ->
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Brand.tint).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    if (days == 1) app.t("ads.quoteLineOne", "total" to shownAmount(app, shown.cost))
                    else app.t("ads.quoteLine", "total" to shownAmount(app, shown.cost), "rate" to shownAmount(app, shown.dailyRate), "days" to days.toString()),
                    style = inter(14.sp, 700, Brand.navy),
                )
                Text(runWords(app, startsOn, AdWords.addDays(startsOn, days - 1)), style = inter(13.sp, 400, Brand.body))
                Text(app.t("ads.roomLine", "room" to shownAmount(app, shown.room)), style = inter(12.sp, 400, Brand.muted))
                shown.problem?.let { problem ->
                    val full = shown.fullDays.joinToString(" · ") { shopDay(it, app.language) }
                    Text((if (app.t(problem) != problem) app.t(problem) else problem) + if (full.isEmpty()) "" else " $full", style = inter(13.sp, 600, Brand.danger))
                }
                if (shown.problem == null && (tried || mediaId != null)) bannerProblem?.let { Text(app.t(it), style = inter(13.sp, 400, Brand.danger)) }
            }
        }
        if (tried && quote == null && product != null) bannerProblem?.let { Text(app.t(it), style = inter(13.sp, 400, Brand.danger)) }
        NavyButton(app.t("ads.book"), Modifier.fillMaxWidth(), enabled = !booking) {
            tried = true
            if (product == null || quote == null || quote?.problem != null || bannerProblem != null) return@NavyButton
            confirming = true
        }
    }

    if (choosingDay) {
        ReleaseDayPicker(startsOn, onDismiss = { choosingDay = false }) { day -> choosingDay = false; startsOn = day }
    }
    if (confirming) {
        AskFirst(
            app.t("ads.confirmTitle", "total" to shownAmount(app, quote?.cost ?: "0")), app.t(if (banner) "ads.confirmBannerBody" else "ads.confirmBody"),
            app.t("ads.book"), danger = false, onDismiss = { confirming = false },
        ) {
            confirming = false
            val product = productId ?: return@AskFirst
            val input = PlacementsApi.Book(
                product, slot, startsOn, days,
                banner = if (banner) mediaId?.let { PlacementsApi.Banner(it, headline.trim(), headlineAr.trim().ifEmpty { null }) } else null,
            )
            booking = true
            scope.launch {
                try {
                    val answer = app.client.call(PlacementsApi.book, input)
                    app.toast(app.t(if (banner) "ads.bannerBooked" else "ads.booked", "total" to shownAmount(app, answer.total)))
                    if (banner) { mediaId = null; preview = null; headline = ""; headlineAr = "" }
                    tried = false
                    quote = runCatching { app.client.call(PlacementsApi.quote, PlacementsApi.Ask(product, slot, startsOn, days)) }.getOrNull()
                    booked()
                } catch (failure: Throwable) {
                    if (failure is CancellationException) throw failure
                    app.toast(saveRefusal(app, failure))
                } finally { booking = false }
            }
        }
    }
}

/**
 * The calendar a store books from (3.3.15) — the web's `PlacementCalendar`:
 * each day with how many places are still free, a month at a time, Sunday
 * first, the Kuwaiti week. The first press picks the first day and the
 * second the last; a run never takes a full day. The date and the stepper
 * above are the same two values.
 */
@Composable
internal fun PlacementCalendarCard(productId: Int, slot: String, startsOn: String, days: Int, pick: (String, Int) -> Unit) {
    val app = LocalApp.current
    val rules = app.reference.portal.ads
    var calendar by remember(productId, slot) { mutableStateOf<LoadState<PlacementCalendar>>(LoadState.Loading) }
    var anchor by remember(productId, slot) { mutableStateOf<String?>(null) }
    // The calendar opens on the month the run starts in, and the arrows move it from there.
    var monthIndex by remember(productId, slot) { mutableStateOf<Int?>(null) }
    LaunchedEffect(productId, slot) {
        calendar = try {
            LoadState.Loaded(app.client.call(PlacementsApi.calendar, PlacementsApi.CalendarAsk(productId, slot)))
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            LoadState.Failed(failure.asApiError())
        }
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.surface).border(1.dp, Brand.cardLine, RoundedCornerShape(12.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when (val state = calendar) {
            is LoadState.Failed -> Text(app.t(state.error.sayKey), style = inter(13.sp, 400, Brand.danger))
            is LoadState.Loaded -> {
                val data = state.data
                val months = AdWords.months(data.days)
                if (months.isEmpty()) return@Column
                val shown = (monthIndex ?: months.indexOfFirst { it.first == startsOn.take(7) }.coerceAtLeast(0)).coerceIn(0, months.size - 1)
                val (key, monthDays) = months[shown]
                val lastStart = AdWords.addDays(data.today, rules.maxLeadDays)
                val runEnd = if (days > 0) AdWords.addDays(startsOn, days - 1) else null
                val free = data.days.associate { it.date to it.free }
                Text(app.t("ads.calendarTitle"), style = inter(14.sp, 700, Brand.navy))
                Text(app.t("ads.rateLine", "rate" to shownAmount(app, data.dailyRate), "places" to data.capacity.toString()), style = inter(12.sp, 400, Brand.muted))
                Text(app.t(if (anchor == null) "ads.calendarHint" else "ads.calendarPickEnd"), style = inter(13.sp, 400, Brand.muted))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MonthArrow(back = true, enabled = shown > 0) { monthIndex = shown - 1 }
                    Text(monthName(key, app.language), style = inter(14.sp, 700, Brand.navy), textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                    MonthArrow(back = false, enabled = shown < months.size - 1) { monthIndex = shown + 1 }
                }
                val cells: List<PlacementCalendar.Day?> = List(AdWords.leadingBlanks(monthDays.firstOrNull()?.date)) { null } + monthDays
                Row(Modifier.fillMaxWidth()) {
                    weekdays(app.language).forEach { name ->
                        Text(name, style = inter(11.sp, 600, Brand.muted), textAlign = TextAlign.Center, modifier = Modifier.weight(1f).semantics { contentDescription = "" })
                    }
                }
                cells.chunked(7).forEach { week ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        (0 until 7).forEach { index ->
                            val entry = week.getOrNull(index)
                            if (entry == null) {
                                Spacer(Modifier.weight(1f))
                            } else {
                                val full = entry.free == 0
                                val chosen = runEnd != null && startsOn <= entry.date && entry.date <= runEnd
                                val startable = entry.date <= lastStart || (anchor?.let { entry.date >= it } ?: false)
                                val enabled = !full && startable
                                val dayWords = shopDay(entry.date, app.language)
                                Column(
                                    Modifier.weight(1f).heightIn(min = 46.dp).clip(RoundedCornerShape(8.dp))
                                        .background(if (chosen) Brand.navyFill else if (full) Brand.tint else Brand.surface)
                                        .border(1.dp, if (chosen) Brand.navy else Brand.cardLine, RoundedCornerShape(8.dp))
                                        .clickable(enabled = enabled) {
                                            AdWords.press(entry.date, anchor, free, lastStart, rules.maxDays)?.let { picked ->
                                                pick(picked.startsOn, picked.days)
                                                anchor = picked.anchor
                                            }
                                        }
                                        .semantics {
                                            role = Role.Button
                                            selected = chosen
                                            contentDescription = if (full) app.t("ads.calendarDayFull", "day" to dayWords)
                                            else app.t("ads.calendarDayLabel", "day" to dayWords, "count" to entry.free.toString(), "capacity" to data.capacity.toString())
                                        }
                                        .padding(vertical = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    val ink = if (chosen) Color.White else if (!enabled) Brand.muted else Brand.navy
                                    Text(entry.date.takeLast(2).trimStart('0'), style = inter(13.sp, 700, ink).copy(textDecoration = if (full) TextDecoration.LineThrough else null))
                                    Text(
                                        if (full) app.t("ads.calendarFull") else app.t("ads.calendarFree", "count" to entry.free.toString()),
                                        style = inter(10.sp, 400, if (chosen) Color.White.copy(alpha = 0.85f) else Brand.muted), maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            else -> Skeleton(Modifier.fillMaxWidth().height(80.dp))
        }
    }
}

/** One booking: the product and the place, the run, what it has cost and what came off the payouts, its banner, and Cancel where it can be. */
@Composable
private fun BookingRow(go: Go, booking: AdBooking, showStore: Boolean, cancel: () -> Unit) {
    val app = LocalApp.current
    val department = (if (app.language.isRightToLeft) booking.departmentNameAr else null) ?: booking.departmentName ?: app.t("ads.yourDepartment")
    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Text(
                listOfNotNull("⁨${booking.productTitle}⁩", if (showStore) booking.vendorName?.let { "⁨$it⁩" } else null).joinToString(" · "),
                style = inter(14.sp, 700, Brand.navy),
                modifier = Modifier.weight(1f).then(booking.productHandle?.let { handle -> Modifier.clickable { go.product(handle) } } ?: Modifier),
            )
            Spacer(Modifier.width(8.dp))
            StatusPill(app.t(AdWords.stateKey(booking.state)), AdWords.stateTone(booking.state))
        }
        Text("${app.t(AdWords.slotKey(booking.slot), "department" to "⁨$department⁩")} · ${runWords(app, booking.startsOn, booking.shownEnd)}", style = inter(13.sp, 400, Brand.body))
        Text(
            app.t("ads.costLine", "accrued" to shownAmount(app, booking.accrued), "total" to shownAmount(app, booking.total), "deducted" to shownAmount(app, booking.deducted)),
            style = inter(12.sp, 400, Brand.muted),
        )
        booking.banner?.let { BannerSummary(it) }
        if (booking.cancellable) DangerButton(app.t(if (showStore) "ads.takeDown" else "ads.cancel"), onClick = cancel)
    }
}

@Composable
private fun BannerSummary(banner: AdBooking.Banner) {
    val app = LocalApp.current
    val rules = app.reference.portal.ads
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        banner.imageUrl?.let { RemotePhoto(it, null, Modifier.fillMaxWidth().aspectRatio(rules.bannerAspect.toFloat()).clip(RoundedCornerShape(10.dp))) }
        Text(banner.headline, style = inter(14.sp, 600, Brand.navy))
        banner.headlineAr?.takeIf { it.isNotBlank() }?.let { Text(it, style = inter(14.sp, 400, Brand.navy)) }
        banner.note?.takeIf { it.isNotBlank() }?.let { Text(app.t("ads.bannerNoteLine", "note" to "\u2068$it\u2069"), style = inter(12.sp, 400, Brand.danger)) }
    }
}

/**
 * NetLet reading a store's banner before it goes on the front page: the
 * permit said beside it, approving asked first (and from today if its first
 * day has passed), and turning it down needing words the store reads.
 */
@Composable
private fun BannerReview(booking: AdBooking, changed: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val noteMax = app.reference.portal.ads.noteMax
    var rejecting by remember(booking.id) { mutableStateOf(false) }
    var approving by remember(booking.id) { mutableStateOf(false) }
    var note by remember(booking.id) { mutableStateOf("") }
    var noteUnsaid by remember(booking.id) { mutableStateOf(false) }
    var busy by remember(booking.id) { mutableStateOf(false) }
    val starts = AdWords.approvalStart(booking.startsOn, AdWords.todayInKuwait())

    fun review(decision: String) {
        busy = true
        scope.launch {
            try {
                val answer = app.client.call(PlacementsApi.reviewBanner, PlacementsApi.Decision(booking.id, decision, if (decision == "reject") note.trim() else null))
                app.toast(app.t(if (answer.status == "approved") "ads.bannerApproved" else "ads.bannerRejected"))
                note = ""; rejecting = false
                changed()
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
                app.toast(saveRefusal(app, failure))
            } finally { busy = false }
        }
    }

    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(listOfNotNull("⁨${booking.productTitle}⁩", booking.vendorName?.let { "⁨$it⁩" }).joinToString(" · "), style = inter(15.sp, 700, Brand.navy))
        Text("${runWords(app, booking.startsOn, booking.endsOn)} · ${shownAmount(app, booking.dailyRate)}", style = inter(13.sp, 400, Brand.body))
        booking.banner?.let { banner ->
            BannerSummary(banner)
            Text(app.t(AdWords.permitKey(banner.permit)), style = inter(13.sp, if (banner.permit == "valid") 400 else 600, if (banner.permit == "valid") Brand.muted else Brand.danger))
        }
        if (rejecting) {
            LabeledField(
                label = app.t("ads.bannerRejectReason"), value = note, onChange = { note = it.take(noteMax) },
                problem = if (noteUnsaid && note.isBlank()) app.t("ads.bannerNeedsNote") else null,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NavyButton(app.t("ads.bannerApprove"), enabled = !busy) { approving = true }
            DangerButton(app.t("ads.bannerReject"), enabled = !busy) {
                if (!rejecting) { rejecting = true; return@DangerButton }
                if (note.isBlank()) { noteUnsaid = true; return@DangerButton }
                review("reject")
            }
        }
    }
    if (approving) {
        AskFirst(
            app.t("ads.bannerApproveTitle"),
            app.t(if (starts == booking.startsOn) "ads.bannerApproveBody" else "ads.bannerApproveLate", "run" to runWords(app, starts, booking.endsOn)),
            app.t("ads.bannerApprove"), danger = false, onDismiss = { approving = false },
        ) {
            approving = false
            review("approve")
        }
    }
}

internal fun shownAmount(app: AppModel, amount: String): String = Money.parse(amount)?.let(app::money) ?: amount

/** A run of days in words: one day, or from one to another. */
internal fun runWords(app: AppModel, from: String, to: String): String =
    if (from == to) shopDay(from, app.language) else app.t("ads.runsLine", "from" to shopDay(from, app.language), "to" to shopDay(to, app.language))

private fun monthName(key: String, language: Language): String = runCatching {
    LocalDate.parse("$key-15").format(
        DateTimeFormatter.ofPattern("LLLL yyyy").withLocale(Locale.forLanguageTag(if (language.isRightToLeft) "ar-KW-u-nu-latn" else "en-GB")),
    )
}.getOrDefault(key)

/** The week's days, Sunday first; Arabic heads a column with the day's letter, its short names being whole words. */
private fun weekdays(language: Language): List<String> {
    val locale = Locale.forLanguageTag(if (language.isRightToLeft) "ar-KW" else "en-GB")
    val style = if (language.isRightToLeft) TextStyle.NARROW else TextStyle.SHORT
    return (0..6).map { java.time.DayOfWeek.SUNDAY.plus(it.toLong()).getDisplayName(style, locale) }
}

@Composable
private fun Heading(title: String) {
    Text(title, style = inter(17.sp, 700, Brand.ink), modifier = Modifier.padding(top = 8.dp).semantics { heading() })
}

/** The calendar's previous and next month: drawn chevrons, so an Arabic page's are not mirrored twice. */
@Composable
private fun MonthArrow(back: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val app = LocalApp.current
    Box(
        Modifier.size(44.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Brand.surface)
            .border(1.dp, Brand.navy.copy(alpha = 0.22f), androidx.compose.foundation.shape.CircleShape)
            .clickable(enabled = enabled, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .semantics { contentDescription = app.t(if (back) "catalogue.previousPage" else "catalogue.nextPage") },
        contentAlignment = Alignment.Center,
    ) { ChevronGlyph(14.dp, if (enabled) Brand.navy else Brand.muted, back = back) }
}
