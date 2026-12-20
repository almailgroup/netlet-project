package com.netlet.marketplace.ui.account

import androidx.compose.ui.composed
import com.netlet.marketplace.ui.components.givesUnderFinger
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.core.CurrencyTable
import com.netlet.marketplace.model.AccountTiles
import com.netlet.marketplace.net.AccountApi
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.net.FrequentApi
import com.netlet.marketplace.net.MoreAccountApi
import com.netlet.marketplace.net.SupportApi
import com.netlet.marketplace.net.WishApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.TAB_BAR_ROOM
import com.netlet.marketplace.ui.components.ChevronGlyph
import com.netlet.marketplace.ui.components.CountBadge
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.time.LocalDate
import java.time.ZoneOffset

/*
 * The account home as the iPhone's `AccountView` and the web's `AccountHome`
 * draw it: the page's name with the bell, the profile card, four tiles two by
 * two, Quick settings, then the sections as rows in white cards, Help and
 * information, the seller's and the affiliate's cards, Sign out last and who
 * the shop is under everything.
 */

/** A circle as a path, for lucide's `<circle>`. */
private fun circle(cx: Float, cy: Float, r: Float) = "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0"

/**
 * The account's small pictures, lucide's (the website's icon set) on its 24
 * grid, the iPhone's SF Symbols where they stand. A picture with a direction
 * (signing out) is mirrored on the Arabic page.
 */
enum class AccountGlyph(private val paths: List<String>, val mirrors: Boolean = false) {
    Bell(listOf("M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3-2 3-9", "M10.3 21a1.94 1.94 0 0 0 3.4 0")),
    Pencil(listOf("M21.174 6.812a1 1 0 0 0-3.986-3.987L3.842 16.174a2 2 0 0 0-.5.83l-1.321 4.352a.5.5 0 0 0 .623.622l4.353-1.32a2 2 0 0 0 .83-.497z", "m15 5 4 4")),
    Globe(listOf(circle(12f, 12f, 10f), "M12 2a14.5 14.5 0 0 0 0 20 14.5 14.5 0 0 0 0-20", "M2 12h20")),
    Banknote(listOf("M4 6h16a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2z", circle(12f, 12f, 2f), "M6 12h.01", "M18 12h.01")),
    Languages(listOf("m5 8 6 6", "m4 14 6-6 2-3", "M2 5h12", "M7 2h1", "m22 22-5-10-5 10", "M14 18h6")),
    Pin(listOf("M20 10c0 4.993-5.539 10.193-7.399 11.799a1 1 0 0 1-1.202 0C9.539 20.193 4 14.993 4 10a8 8 0 0 1 16 0", circle(12f, 10f, 3f))),
    Card(listOf("M4 5h16a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z", "M2 10h20")),
    Tag(listOf("M12.586 2.586A2 2 0 0 0 11.172 2H4a2 2 0 0 0-2 2v7.172a2 2 0 0 0 .586 1.414l8.704 8.704a2.426 2.426 0 0 0 3.42 0l6.58-6.58a2.426 2.426 0 0 0 0-3.42z", circle(7.5f, 7.5f, 0.5f)), mirrors = true),
    Repeat(listOf("m17 2 4 4-4 4", "M3 11v-1a4 4 0 0 1 4-4h14", "m7 22-4-4 4-4", "M21 13v1a4 4 0 0 1-4 4H3")),
    CalendarClock(listOf("M21 7.5V6a2 2 0 0 0-2-2H5a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h3.5", "M16 2v4", "M8 2v4", "M3 10h5", "M17.5 17.5 16 16.3V14", circle(16f, 16f, 6f))),
    Sliders(listOf("M21 4h-7", "M10 4H3", "M21 12h-9", "M8 12H3", "M21 20h-5", "M12 20H3", "M14 2v4", "M8 10v4", "M16 18v4")),
    History(listOf("M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8", "M3 3v5h5", "M12 7v5l4 2")),
    SignOut(listOf("M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4", "m16 17 5-5-5-5", "M21 12H9"), mirrors = true),
    Smartphone(listOf("M7 2h10a2 2 0 0 1 2 2v16a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2z", "M12 18h.01")),
    Laptop(listOf("M5 4h14a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z", "M2 20h20")),
    Megaphone(listOf("m3 11 18-5v12L3 14v-3z", "M11.6 16.8a3 3 0 1 1-5.8-1.6"), mirrors = true),
    Shield(listOf("M20 13c0 5-3.5 7.5-7.66 8.95a1 1 0 0 1-.67-.01C7.5 20.5 4 18 4 13V6a1 1 0 0 1 1-1c2 0 4.5-1.2 6.24-2.72a1.17 1.17 0 0 1 1.52 0C14.51 3.81 17 5 19 5a1 1 0 0 1 1 1z", "m9 12 2 2 4-4")),
    ;

    internal val drawn by lazy { paths.map { PathParser().parsePathString(it).toPath() } }
}

/** One of the account's pictures, its line in the colour given. */
@Composable
fun AccountGlyphMark(glyph: AccountGlyph, size: Dp = 22.dp, tint: Color = AccountInk.icon) {
    val mirrored = glyph.mirrors && LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(Modifier.size(size).scale(if (mirrored) -1f else 1f, 1f)) {
        scale(this.size.width / 24f, pivot = Offset.Zero) {
            for (path in glyph.drawn) drawPath(path, tint, style = Stroke(width = 2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** The reference's greys and the red of the way out — the iPhone's `ProfileInk`. */
object AccountInk {
    val icon: Color get() = Brand.of(0xFF5D6B82, 0xFFA8AEB8)
    val chip: Color get() = Brand.of(0xFFF1F2F6, 0xFF222635)
    val signOut: Color get() = Brand.of(0xFFC2362A, 0xFFFF8E7E)
    /** The Wallet tile's warm ground behind the coin, the web's `#fff6ef`. */
    val pointsGround: Color get() = Brand.of(0xFFFFF6EF, 0xFF3D291A)
    val rule: Color get() = Brand.of(0xFFE3E6EC, 0xFF384052)
}

/** The account's one card: white, rounded and a hairline round it. */
internal val AccountPanel: Modifier
    get() = Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brand.surface).border(1.dp, Brand.cardLine, RoundedCornerShape(24.dp))

/** The account's card when the whole card is one press: it gives under the finger. */
internal fun Modifier.pressedPanel(onOpen: () -> Unit): Modifier = composed {
    val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    givesUnderFinger(press).then(AccountPanel).clickable(interactionSource = press, indication = androidx.compose.foundation.LocalIndication.current, onClick = onOpen)
}

/** The dashed line between two rows of a card, the iPhone's `DashedRule`. */
@Composable
fun DashedRule() {
    val colour = AccountInk.rule
    Canvas(Modifier.fillMaxWidth().height(1.dp).clearAndSetSemantics { }) {
        drawLine(colour, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = size.height, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
    }
}

/**
 * What the tiles and the profile card show, read as the page appears: the
 * last pictures of the orders, the hearts and Frequently bought, the points,
 * the phone the driver calls and what is on its way. A read that failed is
 * said as that on its tile, never as the empty line.
 */
class AccountHomeData {
    var orderPhotos by mutableStateOf<List<String>?>(null)
    var savedPhotos by mutableStateOf<List<String>?>(null)
    var frequentPhotos by mutableStateOf<List<String>?>(null)
    var points by mutableStateOf<Int?>(null)
    /** Null until the details are read; then the phone, blank when there is none. */
    var phone by mutableStateOf<String?>(null)
    var onTheWay by mutableStateOf(0)
    var failed by mutableStateOf<Set<String>>(emptySet())
}

/** Reads every tile at once, the iPhone's `AccountHome.load`. */
suspend fun AccountHomeData.load(app: com.netlet.marketplace.app.AppModel) = coroutineScope {
    val locale = app.language.code
    val orders = async { runCatching { app.client.call(AccountApi.orders, AccountApi.OrderList(page = 1, pageSize = AccountTiles.MOST)) }.getOrNull() }
    val coming = async { runCatching { app.client.call(AccountApi.orders, AccountApi.OrderList(page = 1, pageSize = 1, view = "onTheWay")) }.getOrNull() }
    val hearts = (app.saved.ids.toList() + app.saved.wished).distinct().take(AccountTiles.MOST)
    // Hearts that could not be read are not "nothing saved": the tile says it could not load.
    val heartsUnread = app.saved.unread || app.saved.wishedUnread
    val saved = async {
        if (hearts.isEmpty() && heartsUnread) null
        else if (hearts.isEmpty()) emptyList<String>()
        else runCatching { app.client.call(MoreAccountApi.productsByIds, MoreAccountApi.Ids(hearts, locale)) }.getOrNull()
            ?.let { products -> AccountTiles.firstPhotos(products.map { product -> product.images.map { it.url } .take(1) }) }
    }
    val frequent = async { runCatching { app.client.call(FrequentApi.list, Api.LocaleOnly(locale)) }.getOrNull() }
    val rewards = async { runCatching { app.client.call(WishApi.rewards) }.getOrNull() }
    val details = async { runCatching { app.client.call(MoreAccountApi.details) }.getOrNull() }
    val failedNow = failed.toMutableSet()
    orders.await().let { page ->
        if (page != null) { orderPhotos = AccountTiles.firstPhotos(page.rows.map { it.summary.photos }); failedNow -= "orders" }
        else if (orderPhotos == null) failedNow += "orders"
    }
    coming.await()?.let { onTheWay = it.total }
    saved.await().let { photos ->
        if (photos != null) { savedPhotos = photos; failedNow -= "saved" } else if (savedPhotos == null) failedNow += "saved"
    }
    frequent.await().let { list ->
        if (list != null) { frequentPhotos = AccountTiles.firstPhotos(list.items.map { item -> item.product?.images?.map { it.url }?.take(1).orEmpty() }); failedNow -= "frequent" }
        else if (frequentPhotos == null) failedNow += "frequent"
    }
    rewards.await()?.let { points = it.balance }
    details.await()?.let { phone = it.phone.orEmpty() }
    failed = failedNow
}

/**
 * The page's name, and the notifications in its end corner with what is
 * unread counted on the bell — the iPhone's `topRow`. The bell replaced the
 * Notifications row, on the owner's word.
 */
@Composable
fun AccountTop(unread: Int, onBell: () -> Unit) {
    val app = LocalApp.current
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(app.t("account.yourWay"), style = inter(24.sp, 800, Brand.navy), modifier = Modifier.weight(1f).semantics { heading() })
        // The badge sits on the circle's rim, outside its clip, or its count is cut off.
        Box {
            Box(
                Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onBell)
                    .clearAndSetSemantics {
                        role = Role.Button
                        contentDescription = app.t("notices.menu") + if (unread > 0) ", " + app.t("header.unreadCount", "count" to unread) else ""
                    },
            ) {
                Box(
                    Modifier.matchParentSize().background(Brand.surface, CircleShape).border(1.dp, Brand.cardLine, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { AccountGlyphMark(AccountGlyph.Bell, 20.dp, Brand.navy) }
            }
            CountBadge(unread, Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-4).dp).clearAndSetSemantics { })
        }
    }
}

/**
 * Who is signed in, one press to "Your profile" — the iPhone's `profileCard`:
 * the photo or the default avatar, the name, the email (or the number of an
 * account made with a phone), the phone the driver calls or a line to add
 * one, and a pencil that says what a press does.
 */
@Composable
fun ProfileCard(user: com.netlet.marketplace.model.User, phone: String?, onOpen: () -> Unit) {
    val app = LocalApp.current
    Row(
        Modifier.pressedPanel(onOpen).semantics { role = Role.Button }.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ProfileAvatar(64.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(user.name?.takeIf { it.isNotBlank() } ?: app.t("account.yourWay"), style = inter(18.sp, 700, Brand.navy))
            (user.email?.let { "⁦$it⁩" } ?: user.phone?.let(::displayNumber))?.let {
                Text(it, style = inter(14.sp, 400, Brand.muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (phone != null) {
                if (phone.isNotBlank()) Text(displayNumber(phone), style = inter(14.sp, 400, Brand.muted), maxLines = 1)
                else Text(app.t("account.addPhone"), style = inter(14.sp, 600, Brand.navy).copy(textDecoration = TextDecoration.Underline))
            }
        }
        Box(
            Modifier.size(48.dp).border(2.dp, Brand.navy.copy(alpha = 0.7f), CircleShape).clearAndSetSemantics { contentDescription = app.t("account.editDetails") },
            contentAlignment = Alignment.Center,
        ) { AccountGlyphMark(AccountGlyph.Pencil, 18.dp, Brand.navy) }
    }
}

/** Two tiles side by side, each the height of the taller — the web's `auto-rows-fr`. */
@Composable
fun TilePair(first: @Composable (Modifier) -> Unit, second: @Composable (Modifier) -> Unit) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        first(Modifier.weight(1f).fillMaxHeight())
        second(Modifier.weight(1f).fillMaxHeight())
    }
}

/**
 * A tile: its name, what is waiting, and the last few pictures of what is in
 * it, or a line saying there is nothing yet — never that line over a read
 * that failed.
 */
@Composable
fun PreviewTile(title: String, photos: List<String>?, failed: Boolean, empty: String, waiting: String?, modifier: Modifier, onOpen: () -> Unit) {
    val app = LocalApp.current
    Column(
        modifier.pressedPanel(onOpen)
            .semantics { role = Role.Button; contentDescription = waiting?.let { "$title, $it" } ?: title }
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // What is waiting follows the name on its line, or goes under it whole, never squeezing the name.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = inter(15.sp, 700, Brand.navy), modifier = Modifier.align(Alignment.CenterVertically))
            waiting?.let {
                Text(
                    it, style = inter(11.sp, 700, Brand.deepNavy), maxLines = 1,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Brand.orange).padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(2.6f).clearAndSetSemantics { }) {
            val width = maxWidth * 0.29f
            when {
                !photos.isNullOrEmpty() -> Row(horizontalArrangement = Arrangement.spacedBy(-(maxWidth * 0.053f))) {
                    for (photo in photos.take(AccountTiles.MOST)) {
                        RemotePhoto(
                            photo, null,
                            Modifier.size(width, width * 4 / 3).clip(RoundedCornerShape(12.dp)).border(2.dp, Color.White, RoundedCornerShape(12.dp)),
                        )
                    }
                }
                photos == null && !failed -> Box(Modifier.fillMaxWidth().height(width * 4 / 3).clip(RoundedCornerShape(12.dp)).background(AccountInk.chip))
                else -> Box(
                    Modifier.fillMaxWidth().heightIn(min = width * 4 / 3).clip(RoundedCornerShape(12.dp)).background(Brand.well).padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) { Text(if (failed && photos == null) app.t("account.tileFailed") else empty, style = inter(13.sp, 400, Brand.muted)) }
            }
        }
    }
}

/**
 * The Wallet as a tile beside Frequently bought: the coin on pale orange
 * beside the balance — the iPhone's `pointsTile`. The saved cards are the
 * Payment methods row, not the Wallet, on the owner's word.
 */
@Composable
fun WalletTile(points: Int?, modifier: Modifier, onOpen: () -> Unit) {
    val app = LocalApp.current
    val shown = points?.let(::countText)
    Column(
        modifier.pressedPanel(onOpen)
            .semantics {
                role = Role.Button
                contentDescription = listOfNotNull(app.t("account.wallet"), shown?.let { app.t("rewards.balance", "points" to it) }).joinToString(", ")
            }
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(app.t("account.wallet"), style = inter(15.sp, 700, Brand.navy))
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(AccountInk.pointsGround).padding(horizontal = 10.dp, vertical = 9.dp)
                .clearAndSetSemantics { },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PointsCoin(28.dp)
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(shown?.let { "⁦$it⁩" } ?: "—", style = inter(18.sp, 800, Brand.navy), maxLines = 1)
                Text(app.t("account.points"), style = inter(12.sp, 400, Brand.muted), maxLines = 2)
            }
        }
    }
}

/**
 * Country, currency and language on the page itself, on the owner's word —
 * the iPhone's `QuickSettingsCard`. Kuwait is the shop's country and the
 * rest of the Gulf is named as coming; none of them can be chosen yet.
 */
@Composable
fun QuickSettingsCard() {
    val app = LocalApp.current
    val rules = app.reference.rules.afterSales
    Column(AccountPanel.padding(horizontal = 20.dp)) {
        Text(app.t("quick.settingsTitle"), style = inter(16.sp, 700, Brand.navy), modifier = Modifier.padding(top = 16.dp, bottom = 4.dp).semantics { heading() })
        // Country: only the shop's own can be chosen; the rest say they are coming.
        var countries by remember { mutableStateOf(false) }
        SettingRow(AccountGlyph.Globe, app.t("quick.country")) {
            Box {
                SettingChip(AccountTiles.flag(rules.homeCountry) + " " + AccountTiles.countryName(rules.homeCountry, app.language), app.t("quick.country")) { countries = true }
                DropdownMenu(countries, onDismissRequest = { countries = false }, containerColor = Brand.surface) {
                    for (country in rules.countries) {
                        val home = country.code == rules.homeCountry
                        val name = AccountTiles.flag(country.code) + " " + AccountTiles.countryName(country.code, app.language)
                        DropdownMenuItem(
                            text = { Text(if (home) name else name + " · " + app.t("quick.comingSoon"), style = inter(15.sp, if (home) 700 else 400, if (country.open) Brand.ink else Brand.muted)) },
                            trailingIcon = if (home) ({ Text("✓", style = inter(15.sp, 700, Brand.navy)) }) else null,
                            enabled = country.open,
                            onClick = { countries = false },
                            modifier = Modifier.semantics { selected = home },
                        )
                    }
                }
            }
        }
        DashedRule()
        var currencies by remember { mutableStateOf(false) }
        SettingRow(AccountGlyph.Banknote, app.t("currency.title")) {
            Box {
                SettingChip("⁦${app.currency}⁩", app.t("currency.title") + ", " + CurrencyTable.name(app.currency, app.language)) { currencies = true }
                DropdownMenu(currencies, onDismissRequest = { currencies = false }, containerColor = Brand.surface) {
                    Text(app.t("currency.source"), style = inter(12.sp, 400, Brand.muted), modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).widthIn(max = 280.dp))
                    for (code in app.reference.currency.currencies) {
                        val chosen = code == app.currency
                        DropdownMenuItem(
                            text = { Text(CurrencyTable.name(code, app.language), style = inter(15.sp, if (chosen) 700 else 400, Brand.ink)) },
                            trailingIcon = if (chosen) ({ Text("✓", style = inter(15.sp, 700, Brand.navy)) }) else null,
                            onClick = { currencies = false; app.chooseCurrency(code) },
                            modifier = Modifier.semantics { selected = chosen },
                        )
                    }
                }
            }
        }
        DashedRule()
        SettingRow(AccountGlyph.Languages, app.t("header.changeLanguage")) {
            SettingChip(app.t("header.language"), app.t("header.changeLanguage") + ", " + app.t("header.language")) { app.choose(app.language.other) }
        }
        Text(app.t("quick.note"), style = inter(12.sp, 400, Brand.muted), modifier = Modifier.padding(top = 4.dp, bottom = 16.dp))
    }
}

@Composable
private fun SettingRow(glyph: AccountGlyph, label: String, control: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        AccountGlyphMark(glyph)
        Text(label, style = inter(16.sp, 500, Brand.ink), modifier = Modifier.weight(1f))
        control()
    }
}

@Composable
private fun SettingChip(shown: String, spoken: String, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(AccountInk.chip).clickable(onClick = onClick)
            .semantics { role = Role.Button; contentDescription = spoken }
            .heightIn(min = 40.dp).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(shown, style = inter(15.sp, 600, Brand.ink), maxLines = 1)
        Text("▾", style = inter(11.sp, 600, AccountInk.icon))
    }
}

/** One row of the account's cards: its picture, its name, what is waiting and a chevron — the iPhone's `rowLabel`. */
@Composable
fun IconRow(glyph: AccountGlyph, title: String, waiting: String? = null, ink: Color = AccountInk.icon, chevron: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(onClick = onClick).semantics { role = Role.Button }.padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        AccountGlyphMark(glyph, 22.dp, ink)
        Text(title, style = inter(16.sp, 500, if (ink == AccountInk.signOut) ink else Brand.ink), modifier = Modifier.weight(1f))
        waiting?.let {
            Text(it, style = inter(12.sp, 700, Brand.deepNavy), modifier = Modifier.clip(RoundedCornerShape(50)).background(Brand.orange).padding(horizontal = 8.dp, vertical = 2.dp))
        }
        if (chevron) ChevronGlyph(12.dp, Brand.ink)
    }
}

/** A card of rows with dashed lines between them. */
@Composable
fun RowsCard(rows: List<@Composable () -> Unit>) {
    if (rows.isEmpty()) return
    Column(AccountPanel) {
        rows.forEachIndexed { index, row ->
            if (index > 0) Box(Modifier.padding(horizontal = 20.dp)) { DashedRule() }
            row()
        }
    }
}

/**
 * Who the shop is, under everything, on the owner's word — the iPhone's
 * `ShopCopyright`: the year, the company's name and its registration.
 */
@Composable
fun ShopCopyright() {
    val app = LocalApp.current
    var company by remember { mutableStateOf<com.netlet.marketplace.model.ShopContact.Company?>(null) }
    LaunchedEffect(Unit) { company = runCatching { app.client.call(SupportApi.channels) }.getOrNull()?.company }
    val named = company?.let { if (app.language.isRightToLeft) it.nameAr?.takeIf(String::isNotBlank) ?: it.name else it.name } ?: app.t("footer.netlet")
    // `nameInSentence`: the name's own full stop is the sentence's.
    val name = named.trim().trimEnd('.')
    val year = LocalDate.now(ZoneOffset.ofHours(3)).year
    val lines = listOfNotNull(
        app.t("footer.copyright", "year" to year.toString(), "name" to name),
        company?.licence?.takeIf(String::isNotBlank)?.let { app.t("footer.registration", "number" to "⁨$it⁩") },
    )
    Text(lines.joinToString("\n"), style = inter(12.sp, 400, Brand.muted), modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp))
}

/**
 * The saved cards, a page of its own — the web's `SavedCards`, the iPhone's
 * `PaymentMethodsView`: none yet and a way to add one that is coming, since
 * saving a card needs a payment provider that holds it as a token. NetLet
 * never stores a card number, and the card says so.
 */
@Composable
fun PaymentMethodsScreen(go: Go) {
    val app = LocalApp.current
    Column(
        Modifier.fillMaxSize().background(Brand.ground).verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = TAB_BAR_ROOM),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.statusBarsPadding().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            com.netlet.marketplace.ui.BackChevron { go.back() }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(app.t("account.paymentMethods"), style = inter(22.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
                Text(app.t("account.hint.payments"), style = inter(13.sp, 400, Brand.muted))
            }
        }
        SavedCardsCard()
    }
}

@Composable
fun SavedCardsCard() {
    val app = LocalApp.current
    var adding by remember { mutableStateOf(false) }
    if (adding) AddPaymentMethodSheet(onClose = { adding = false })
    Column(AccountPanel.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(app.t("payments.savedCards"), style = inter(15.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Brand.of(0xFFFBFCFE, 0xFF1A263D))
                .border(1.dp, Brand.line, RoundedCornerShape(14.dp)).padding(14.dp)
                .semantics(mergeDescendants = true) { },
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Brand.tint), contentAlignment = Alignment.Center) {
                AccountGlyphMark(AccountGlyph.Card, 18.dp, Brand.navy)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(app.t("payments.noCards"), style = inter(15.sp, 700, Brand.navy))
                Text(app.t("payments.noCardsNote"), style = inter(13.sp, 400, Brand.body))
            }
        }
        // Opens a preview of adding one, its boxes switched off until a payment provider is wired.
        Row(
            Modifier.fillMaxWidth().heightIn(min = 50.dp).clip(RoundedCornerShape(50)).background(Brand.surface)
                .border(1.dp, Brand.navy.copy(alpha = 0.25f), RoundedCornerShape(50))
                .clickable { adding = true }
                .semantics { role = Role.Button }.testTag("add-payment-open"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
            Text("+", style = inter(17.sp, 700, Brand.navy))
            Text(app.t("payments.addCard"), style = inter(15.sp, 700, Brand.navy))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.padding(top = 2.dp)) { com.netlet.marketplace.ui.components.LockGlyph(13.dp, Brand.muted) }
            Text(app.t("payments.neverStored"), style = inter(13.sp, 400, Brand.muted))
        }
    }
}
