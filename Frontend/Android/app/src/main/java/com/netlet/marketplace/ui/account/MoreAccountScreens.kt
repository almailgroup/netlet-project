package com.netlet.marketplace.ui.account

import com.netlet.marketplace.ui.components.arrives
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.NoticePage
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.model.ProfileDetails
import com.netlet.marketplace.model.SavedAddress
import com.netlet.marketplace.net.AccountApi
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.net.MoreAccountApi
import com.netlet.marketplace.ui.BackChevron
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.TAB_BAR_ROOM
import com.netlet.marketplace.ui.Tab
import com.netlet.marketplace.ui.checkout.AddressForm
import com.netlet.marketplace.ui.components.HeartGlyph
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.ProductCard
import com.netlet.marketplace.ui.components.ProductPair
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/** A Kuwaiti mobile as its eight digits, for the box after a fixed "+965" (the web's phone card). */
internal fun localNumber(stored: String?): String {
    val digits = stored.orEmpty().filter { it.isDigit() }
    return if (digits.length > 8 && digits.startsWith("965")) digits.removePrefix("965") else stored.orEmpty()
}

/** What a read of the hearts was asked and what it answered. */
internal data class SavedRead(val asked: Set<String>, val products: List<Product>) {
    fun gone(now: Set<String>): Int = goneCount(asked, products.map { it.id }.toSet(), now)
}

/** Hearts no longer in the catalogue: asked about, still saved, and not answered. */
internal fun goneCount(asked: Set<String>, answered: Set<String>, now: Set<String>): Int =
    asked.count { id -> id in now && id !in answered }

/** An account page's top: the way back and its name, the web's "← Your account" and title. */
@Composable
internal fun PageTop(title: String, go: Go, note: String? = null) {
    Column(Modifier.statusBarsPadding().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackChevron { go.back() }
            Spacer(Modifier.width(12.dp))
            Text(title, style = inter(22.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
        }
        note?.let { Text(it, style = inter(14.sp, 400, Brand.body)) }
    }
}

/** An account page's card: white, a hairline, rounded 18 — one copy for every account page. */
internal val Card: Modifier
    get() = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brand.surface).border(1.dp, Brand.cardLine, RoundedCornerShape(18.dp)).padding(16.dp)

private suspend fun <T> read(call: suspend () -> T): LoadState<T> = try {
    LoadState.Loaded(call())
} catch (failure: Throwable) {
    if (failure is kotlinx.coroutines.CancellationException) throw failure
    LoadState.Failed(failure.asApiError())
}

/**
 * Saved items: the hearts, read back by id (`commerce.products.byIds`), so a
 * product older than the newest page is still found (the web's rule). A list
 * that could not be read says so; it is never "nothing saved yet".
 */
@Composable
fun SavedScreen(go: Go, startOnWishlists: Boolean = false) {
    val app = LocalApp.current
    val ids = app.saved.ids
    var state by remember { mutableStateOf<LoadState<SavedRead>>(LoadState.Loading) }
    var wishlistsTab by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(startOnWishlists) }
    val scope = rememberCoroutineScope()
    suspend fun load() {
        val asked = ids
        state = if (asked.isEmpty()) LoadState.Loaded(SavedRead(asked, emptyList()))
        else read { SavedRead(asked, app.client.call(MoreAccountApi.productsByIds, MoreAccountApi.Ids(asked.toList(), app.language.code))) }
    }
    LaunchedEffect(ids, app.language) { load() }
    // Picked for you, under the hearts it learns from and only once it has learnt something:
    // asked as the page appears, never as a heart is pressed, so nothing moves under the finger.
    var forMe by remember { mutableStateOf<com.netlet.marketplace.model.Recommendations?>(null) }
    LaunchedEffect(app.language) {
        if (!app.isOn("recommendations")) return@LaunchedEffect
        forMe = com.netlet.marketplace.ui.home.quietly(null) {
            app.client.call(com.netlet.marketplace.net.Api.forMe, com.netlet.marketplace.net.Api.ForMe(app.cart.id, 8, app.language.code, app.viewed.ids.ifEmpty { null }))
        }
    }
    LazyVerticalGrid(
        GridCells.Fixed(2),
        Modifier.fillMaxSize().background(Brand.ground),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = TAB_BAR_ROOM),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(2) }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PageTop(app.t("saved.andWishlists"), go)
                com.netlet.marketplace.ui.components.TwoWaySwitch(app.t("footer.savedItems"), app.t("saved.tabWishlists"), wishlistsTab) { wishlistsTab = it }
            }
        }
        val current = state
        if (wishlistsTab) item(span = { GridItemSpan(2) }) { Column(verticalArrangement = Arrangement.spacedBy(14.dp)) { WishlistsTab(go) } }
        else when {
            app.saved.unread || current is LoadState.Failed -> item(span = { GridItemSpan(2) }) {
                LoadFailed((current as? LoadState.Failed)?.error ?: ApiError.Offline(null), title = app.t("saved.loadFailed")) {
                    scope.launch { if (app.saved.unread) app.saved.adoptAccount(); load() }
                }
            }
            ids.isEmpty() -> item(span = { GridItemSpan(2) }) {
                Column(Card, verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(64.dp).background(Brand.tint, CircleShape), contentAlignment = Alignment.Center) { HeartGlyph(filled = false, size = 30.dp) }
                    Text(app.t("saved.emptyTitle"), style = inter(18.sp, 700, Brand.ink))
                    Text(app.t("saved.emptyPrompt"), style = inter(14.sp, 400, Brand.body))
                    NavyButton(app.t("saved.browse"), Modifier.fillMaxWidth()) { go.tab(Tab.HOME) }
                }
            }
            current is LoadState.Loaded -> {
                val products = current.data.products.filter { it.id in ids }
                // Gone is what the server was asked about and did not answer: a heart added since is still being read.
                val gone = current.data.gone(ids)
                if (gone > 0) item(span = { GridItemSpan(2) }) {
                    Text(
                        if (gone == 1) app.t("saved.unavailableOne") else app.t("saved.unavailableCount", "count" to gone),
                        style = inter(14.sp, 400, Brand.body),
                    )
                }
                items(products.chunked(2), key = { it.first().id }, span = { GridItemSpan(2) }) { pair -> ProductPair(pair, modifier = arrives()) { go.product(it.handle) } }
                item(span = { GridItemSpan(2) }, key = "for-me") { com.netlet.marketplace.ui.home.RecommendedRail(forMe, go, quiet = false) }
            }
            else -> items(4) { Skeleton(Modifier.fillMaxWidth().height(260.dp)) }
        }
    }
}

/**
 * The address book (the iPhone's `AddressBookView`): every saved address, the
 * one in use marked as the default and rimmed in navy, each edited with its
 * pencil or removed after a question; "Set as default" on the others with a
 * governorate (one without cannot price a delivery); and a new one. The book
 * is `DeliveryModel`'s, so the cart and checkout read the same default.
 */
@Composable
fun AddressBookScreen(go: Go) {
    val app = LocalApp.current
    val delivery = app.delivery
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<SavedAddress?>(null) }
    var removing by remember { mutableStateOf<SavedAddress?>(null) }
    val scope = rememberCoroutineScope()
    suspend fun load() = delivery.refresh()
    LaunchedEffect(Unit) { load() }
    if (adding || editing != null) {
        // The form scrolls itself, as checkout draws it: inside a second scrolling
        // page it could not be measured, and "Add an address" closed the app.
        val opened = editing
        AddressForm(onBack = { adding = false; editing = null }, editing = opened) { saved ->
            adding = false
            editing = null
            app.toast(app.t("address.saved"))
            // A new address is the one delivered to, as the web's book makes it.
            if (opened == null) delivery.choose(saved.id)
            scope.launch { load() }
        }
        return
    }
    LazyColumn(
        Modifier.fillMaxSize().background(Brand.ground),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = TAB_BAR_ROOM),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { PageTop(app.t("address.book"), go, note = app.t("address.bookNote")) }
        when (val current = delivery.book) {
            is LoadState.Loaded -> {
                if (current.data.isEmpty()) item {
                    Text(app.t("address.none"), style = inter(15.sp, 400, Brand.body), modifier = Card)
                }
                val inUse = delivery.inUse?.id
                items(current.data, key = { it.id }) { address ->
                    AddressBookCard(
                        address, isDefault = address.id == inUse,
                        onEdit = { editing = address }, onRemove = { removing = address },
                        onMakeDefault = {
                            scope.launch {
                                delivery.makeDefault(address.id)
                                app.toast(app.t("defaults.addressSaved", "label" to "\u2068${address.label}\u2069"))
                            }
                        },
                    )
                }
                item { NavyButton(app.t("address.add"), Modifier.fillMaxWidth()) { adding = true } }
            }
            is LoadState.Failed -> item { LoadFailed(current.error, title = app.t("delivery.loadFailed")) { scope.launch { load() } } }
            else -> items(2) { Skeleton(Modifier.fillMaxWidth().height(110.dp)) }
        }
    }
    removing?.let { address ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(app.t("address.removeTitle"), style = inter(18.sp, 700, Brand.ink)) },
            text = { Text(app.t("address.removeBody"), style = inter(15.sp, 400, Brand.body)) },
            confirmButton = {
                TextButton({
                    removing = null
                    scope.launch {
                        try {
                            app.client.call(MoreAccountApi.removeAddress, MoreAccountApi.RowId(address.id))
                            app.toast(app.t("address.removed"))
                            load()
                        } catch (failure: Throwable) {
                            if (failure is kotlinx.coroutines.CancellationException) throw failure
                            app.toast(app.t(failure.asApiError().sayKey))
                        }
                    }
                }) { Text(app.t("address.remove"), style = inter(15.sp, 600, Brand.danger)) }
            },
            dismissButton = { TextButton({ removing = null }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
            containerColor = Brand.surface,
        )
    }
}

/** One saved address in the book: its name and the default mark, its line, who receives it, and what can be done with it. */
@Composable
private fun AddressBookCard(
    address: SavedAddress,
    isDefault: Boolean,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    onMakeDefault: () -> Unit,
) {
    val app = LocalApp.current
    val zone = address.governorate?.let { id -> app.kuwait.governorates.firstOrNull { it.id == id }?.label(app.language) }
    Column(
        if (isDefault) Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brand.surface)
            .border(1.5.dp, Brand.navy, RoundedCornerShape(18.dp)).padding(16.dp) else Card,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(address.label, style = inter(16.sp, 700, Brand.navy), modifier = Modifier.weight(1f, fill = false))
                if (isDefault) {
                    Text(
                        app.t("address.default"),
                        style = inter(11.sp, 700, Color.White),
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(Brand.navyFill).padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
            AddressIconButton(AddressIcon.Pencil, app.t("address.editTitle") + " — " + address.label, onEdit)
            AddressIconButton(AddressIcon.Bin, app.t("address.remove") + " — " + address.label, onRemove)
        }
        address.addressLine?.let { Text(it, style = inter(14.sp, 400, Brand.body)) }
        val facts = listOfNotNull(zone, address.contactName?.takeIf { it.isNotBlank() }, address.contactPhone?.takeIf { it.isNotBlank() }?.let { displayNumber(it) })
        if (facts.isNotEmpty()) Text(facts.joinToString(" · ") { "\u2068$it\u2069" }, style = inter(13.sp, 400, Brand.muted))
        address.addressNotes?.takeIf { it.isNotBlank() }?.let { Text(it, style = inter(13.sp, 400, Brand.muted)) }
        if (!isDefault && !address.governorate.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                app.t("address.makeDefault"),
                style = inter(13.sp, 700, Brand.navy),
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .border(1.dp, Brand.navy.copy(alpha = 0.18f), RoundedCornerShape(50))
                    .clickable(role = Role.Button) { onMakeDefault() }
                    .heightIn(min = 36.dp)
                    .padding(horizontal = 14.dp, vertical = 9.dp)
                    .semantics { contentDescription = app.t("address.makeDefault") + " — " + address.label },
            )
        }
    }
}

private enum class AddressIcon { Pencil, Bin }

/** A 44dp round press with a drawn pencil or bin, named for TalkBack (the web's `DiscButton`). */
@Composable
private fun AddressIconButton(icon: AddressIcon, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        val ink = if (icon == AddressIcon.Bin) Brand.danger else Brand.navy
        androidx.compose.foundation.Canvas(Modifier.size(20.dp)) {
            val w = size.width
            val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = w * 0.09f, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
            val path = androidx.compose.ui.graphics.Path()
            if (icon == AddressIcon.Pencil) {
                // lucide's pencil on its 24 grid.
                val k = w / 24f
                path.moveTo(17f * k, 3f * k); path.lineTo(21f * k, 7f * k); path.lineTo(8f * k, 20f * k)
                path.lineTo(3f * k, 21f * k); path.lineTo(4f * k, 16f * k); path.close()
                path.moveTo(15f * k, 5f * k); path.lineTo(19f * k, 9f * k)
            } else {
                // lucide's bin.
                val k = w / 24f
                path.moveTo(3f * k, 6f * k); path.lineTo(21f * k, 6f * k)
                path.moveTo(19f * k, 6f * k); path.lineTo(18f * k, 20f * k); path.lineTo(6f * k, 20f * k); path.lineTo(5f * k, 6f * k)
                path.moveTo(8f * k, 6f * k); path.lineTo(8f * k, 4f * k); path.lineTo(16f * k, 4f * k); path.lineTo(16f * k, 6f * k)
            }
            drawPath(path, ink, style = stroke)
        }
    }
}

/** Where a notice's link leads in the app, when it leads anywhere the app draws (`AppLink.parse`). */
private fun openNotice(go: Go, link: String?, hidden: (String) -> Boolean) {
    com.netlet.marketplace.model.AppLink.parse(link ?: return, hidden)?.let(go::open)
}

/**
 * The inbox. Opening it marks what it shows as read, but the "New" tag stays
 * for this visit, so the shopper still sees what was new (the web's rule).
 */
@Composable
fun NoticesScreen(go: Go) {
    val app = LocalApp.current
    var state by remember { mutableStateOf<LoadState<NoticePage>>(LoadState.Loading) }
    val scope = rememberCoroutineScope()
    suspend fun load() {
        state = read { app.client.call(MoreAccountApi.notices, MoreAccountApi.Page(1)) }
        val unread = state.value?.entries?.filter { !it.read }?.map { it.id }.orEmpty()
        // A background write: nobody is told if it fails, and the tags stay either way.
        if (unread.isNotEmpty()) runCatching { app.client.call(MoreAccountApi.markRead, MoreAccountApi.MarkRead(ids = unread)) }
    }
    LaunchedEffect(Unit) { load() }
    LazyColumn(
        Modifier.fillMaxSize().background(Brand.ground),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = TAB_BAR_ROOM),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { PageTop(app.t("notices.title"), go) }
        when (val current = state) {
            is LoadState.Loaded -> {
                if (current.data.entries.isEmpty()) item { Text(app.t("notices.empty"), style = inter(15.sp, 400, Brand.body), modifier = Card) }
                items(current.data.entries, key = { it.id }) { notice ->
                    Column(
                        Card.clickable(enabled = notice.link != null) { openNotice(go, notice.link, app.reference::hiddenFromShop) },
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (!notice.read) Text(
                            app.t("notices.new"),
                            style = inter(12.sp, 700, Brand.navy),
                            modifier = Modifier.background(Brand.tint, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 3.dp),
                        )
                        Text(app.said(notice.messageKey, notice.params(app.language)), style = inter(15.sp, if (notice.read) 400 else 600, Brand.ink))
                        Text(shopDate(notice.createdAt, app.language), style = inter(13.sp, 400, Brand.muted))
                    }
                }
            }
            is LoadState.Failed -> item { LoadFailed(current.error) { scope.launch { load() } } }
            else -> items(3) { Skeleton(Modifier.fillMaxWidth().height(90.dp)) }
        }
    }
}

/**
 * Your profile: the name in its two parts and the phone the driver calls,
 * each its own small form with its own Save (the web's rule: one Save
 * across them would change something somebody did not open the page to change).
 */
@Composable
fun ProfileDetailsScreen(go: Go) {
    val app = LocalApp.current
    // The account is asked for as the app starts: while it is, the page waits rather than leaving.
    val session = app.session.state
    if (session == com.netlet.marketplace.app.SessionModel.State.SignedOut) LaunchedEffect(Unit) { go.back() }
    val user = app.session.user ?: run {
        Box(Modifier.fillMaxSize().background(Brand.ground).statusBarsPadding().padding(16.dp)) { Skeleton(Modifier.fillMaxWidth().height(220.dp)) }
        return
    }
    var details by remember { mutableStateOf<LoadState<ProfileDetails>>(LoadState.Loading) }
    var first by remember { mutableStateOf("") }
    var last by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var nameTried by remember { mutableStateOf(false) }
    var nameBusy by remember { mutableStateOf(false) }
    var phoneBusy by remember { mutableStateOf(false) }
    var phoneProblem by remember { mutableStateOf<String?>(null) }
    val security = remember { SecurityState() }
    var passwordOpen by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    suspend fun load() {
        details = read { app.client.call(MoreAccountApi.details) }
        details.value?.let { got ->
            // An account with no parts yet is offered its name split at the first space, never saved for it.
            val parts = user.name?.trim()?.split(' ', limit = 2).orEmpty()
            first = got.firstName ?: parts.getOrNull(0).orEmpty()
            last = got.lastName ?: parts.getOrNull(1).orEmpty()
            phone = localNumber(got.phone)
        }
    }
    LaunchedEffect(Unit) { load() }
    val nameProblem = when {
        !nameTried -> null
        first.isBlank() || last.isBlank() -> app.t("profile.nameRequired")
        first.trim().length > 60 || last.trim().length > 60 -> app.t("profile.nameTooLong")
        else -> null
    }
    Column(
        Modifier.fillMaxSize().background(Brand.ground).verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = TAB_BAR_ROOM),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        PageTop(app.t("account.sectionProfile"), go)
        // The photo beside the name, changed on the picture itself (the web's `ProfileIdentity`).
        Column(Card) { ProfileIdentity(user.name, user.email ?: user.phone) }
        when (val current = details) {
            is LoadState.Failed -> LoadFailed(current.error, title = app.t("account.sectionFailed")) { scope.launch { load() } }
            is LoadState.Loaded -> {
                Column(Card, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(app.t("profile.nameTitle"), style = inter(16.sp, 700, Brand.ink))
                    LabeledField(app.t("profile.firstName"), first, { first = it }, problem = nameProblem)
                    LabeledField(app.t("profile.lastName"), last, { last = it })
                    Text(app.t("profile.nameNote"), style = inter(13.sp, 400, Brand.body))
                    NavyButton(app.t("account.saveChanges"), Modifier.fillMaxWidth(), enabled = !nameBusy) {
                        nameTried = true
                        if (first.isBlank() || last.isBlank() || first.trim().length > 60 || last.trim().length > 60) return@NavyButton
                        nameBusy = true
                        scope.launch {
                            try {
                                app.session.renamed(app.client.call(MoreAccountApi.updateName, MoreAccountApi.NameParts(first.trim(), last.trim())))
                                nameTried = false
                                app.toast(app.t("profile.saved"))
                            } catch (failure: Throwable) {
                                if (failure is kotlinx.coroutines.CancellationException) throw failure
                                app.toast(app.t(failure.asApiError().sayKey))
                            } finally { nameBusy = false }
                        }
                    }
                }
                Column(Card, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(app.t("profile.phoneTitle"), style = inter(16.sp, 700, Brand.ink))
                    LabeledField(app.t("profile.phoneLabel"), phone, { phone = it; phoneProblem = null }, keyboard = KeyboardType.Phone, ltr = true, problem = phoneProblem, prefix = "+965")
                    Text(app.t("profile.phoneNote"), style = inter(13.sp, 400, Brand.body))
                    NavyButton(app.t("account.saveChanges"), Modifier.fillMaxWidth(), enabled = !phoneBusy) {
                        phoneBusy = true
                        scope.launch {
                            try {
                                val saved = app.client.call(MoreAccountApi.saveDetails, MoreAccountApi.PhonePatch(phone.trim().ifEmpty { null }))
                                phone = localNumber(saved.phone)
                                app.toast(app.t("profile.saved"))
                            } catch (failure: Throwable) {
                                if (failure is kotlinx.coroutines.CancellationException) throw failure
                                phoneProblem = app.t(failure.asApiError().sayKey)
                            } finally { phoneBusy = false }
                        }
                    }
                }
                user.email?.let { email ->
                    Column(Card, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(app.t("auth.email"), style = inter(13.sp, 500, Brand.muted))
                        Text(email, style = inter(15.sp, 500, Brand.ink))
                    }
                }
            }
            else -> Skeleton(Modifier.fillMaxWidth().height(220.dp))
        }
        // The password, then deleting the account last (on the owner's word: "Your profile" holds both).
        PasswordCard(user, security, passwordOpen) { passwordOpen = it }
        // The fingerprint or face beside the password: another way to sign in, and "Set up again" for one added since.
        user.email?.let { BiometricCard(it) }
        // Every place the account is signed in, the website's "Where you're signed in" (migration 0098).
        SignedInDevicesCard()
        DeleteAccountCard(user, security, go) { passwordOpen = true }
    }
}
