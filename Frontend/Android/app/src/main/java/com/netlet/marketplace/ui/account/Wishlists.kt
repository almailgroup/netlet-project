package com.netlet.marketplace.ui.account

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.BuildConfig
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.GiftLookup
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.model.WishlistDetail
import com.netlet.marketplace.model.WishlistSummary
import com.netlet.marketplace.net.MoreAccountApi
import com.netlet.marketplace.net.WishApi
import com.netlet.marketplace.ui.BackChevron
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.TAB_BAR_ROOM
import com.netlet.marketplace.ui.Tab
import com.netlet.marketplace.ui.components.BinGlyph
import com.netlet.marketplace.ui.components.ChevronGlyph
import com.netlet.marketplace.ui.components.GiftGlyph
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.LockGlyph
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.ShareGlyph
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.components.TickGlyph
import com.netlet.marketplace.ui.components.shareProduct
import com.netlet.marketplace.ui.portal.AskFirst
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/*
 * The shopper's wishlists — the iPhone's `WishlistsTab` and the web's
 * `WishlistManager`: two tiles, Public and Private, each opening its lists,
 * the number family find the public ones by, and a new list of that kind;
 * and one list opened by its owner, what is on it with a note each, each item
 * moved to the other kind or to Saved items, and the saved products to add.
 * Who claimed what is never shown to the owner: that would spoil the surprise.
 */

/** The two kinds of list, public first: the heart asks in this order. */
internal val WISHLIST_KINDS = listOf("public", "private")

/** The account's lists, the number they are found by and each published list's share token. */
@Stable
internal class WishlistsModel(private val app: AppModel) {
    var lists by mutableStateOf<LoadState<List<WishlistSummary>>>(LoadState.Loading)
        private set
    var phone by mutableStateOf<String?>(null)
        private set
    /** The number has been read: until then nothing asks for one, and no public list says a number is needed over one the account holds. */
    var phoneRead by mutableStateOf(false)
        private set
    /** It could not be read: said with Try again in the card, never drawn as none. */
    var phoneUnread by mutableStateOf(false)
        private set
    val tokens = mutableStateMapOf<Int, String>()

    suspend fun load() {
        lists = try {
            LoadState.Loaded(app.client.call(WishApi.mine))
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            if (lists is LoadState.Loaded) lists else LoadState.Failed(failure.asApiError())
        }
        readPhone()
        for (list in lists.value.orEmpty()) {
            if (!list.isPublic) { tokens.remove(list.id); continue }
            if (tokens[list.id] != null) continue
            runCatching { app.client.call(WishApi.shareLink, WishApi.ListId(list.id)) }.getOrNull()?.let { tokens[list.id] = it }
        }
    }

    suspend fun readPhone() {
        try {
            phone = app.client.call(WishApi.phone)
            phoneRead = true
            phoneUnread = false
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            if (!phoneRead) phoneUnread = true
        }
    }

    suspend fun setPhone(value: String?) {
        phone = app.client.call(WishApi.setPhone, WishApi.phoneInput(value))
        phoneRead = true
        phoneUnread = false
    }

    suspend fun create(title: String, visibility: String) {
        app.client.call(WishApi.create, WishApi.Create(title, visibility))
        load()
    }

    /** Unpublishing mints a new token, so a link already pasted somewhere stops working: the old one is forgotten. */
    suspend fun setVisibility(list: WishlistSummary, public: Boolean) {
        app.client.call(WishApi.update, WishApi.Change(list.id, visibility = if (public) "public" else "private"))
        tokens.remove(list.id)
        load()
    }

    suspend fun remove(list: WishlistSummary) {
        app.client.call(WishApi.remove, WishApi.ListId(list.id))
        load()
        app.saved.rereadWished()
    }
}

/** A list's address for somebody else to open: `/gifts/<token>` on the shop. */
internal fun giftLink(token: String): String = BuildConfig.API_BASE_URL.trimEnd('/') + "/gifts/" + token

/** The Wishlists tab of Saved items: the two tiles, one open at a time and none to start with, then the finder for somebody else's list. */
@Composable
fun WishlistsTab(go: Go) {
    val app = LocalApp.current
    if (app.session.user == null) {
        Column(Card, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(app.t("wish.guestTitle"), style = inter(18.sp, 700, Brand.ink))
            Text(app.t("wish.guestNote"), style = inter(14.sp, 400, Brand.body))
            NavyButton(app.t("header.signIn"), Modifier.fillMaxWidth()) { go.tab(Tab.PROFILE) }
        }
        // Somebody looking for a relative's list looks where their own are — the web's Wishlists tab.
        if (app.isOn("wishlists")) GiftFinderCard(go)
        return
    }
    val model = remember { WishlistsModel(app) }
    var openKind by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(app.saved.wished) { model.load() }
    val creates = app.isOn("wishlists")
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(app.t(if (creates) "wish.intro" else "wish.switchedOff"), style = inter(14.sp, 400, Brand.body))
        when (val current = model.lists) {
            is LoadState.Loaded -> {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (kind in WISHLIST_KINDS) {
                        KindTile(kind, current.data.count { it.visibility == kind }, openKind == kind, Modifier.weight(1f)) {
                            openKind = if (openKind == kind) null else kind
                        }
                    }
                }
                for (kind in WISHLIST_KINDS) {
                    AnimatedVisibility(openKind == kind) {
                        KindGroup(kind, current.data.filter { it.visibility == kind }, model, creates, go)
                    }
                }
            }
            is LoadState.Failed -> LoadFailed(current.error) { scope.launch { model.load() } }
            else -> Skeleton(Modifier.fillMaxWidth().height(140.dp))
        }
        if (creates) GiftFinderCard(go)
    }
}

/** Finding a relative's or a friend's list, under the shopper's own: its heading, then the finder. */
@Composable
private fun GiftFinderCard(go: Go) {
    val app = LocalApp.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(app.t("gift.title"), style = inter(19.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
        Text(app.t("gift.intro"), style = inter(13.sp, 400, Brand.body))
        GiftFinder(go)
    }
}

/** One of the two tiles: the kind's picture, its name and how many lists it holds, with a chevron that turns as it opens. */
@Composable
private fun KindTile(kind: String, count: Int, open: Boolean, modifier: Modifier, onPress: () -> Unit) {
    val app = LocalApp.current
    val public = kind == "public"
    val name = app.t(if (public) "wish.publicGroup" else "wish.privateGroup")
    val counted = if (count == 0) app.t("wish.listsNone") else app.t("wish.listsCount", "count" to count)
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier.clip(shape).background(if (open) Brand.tint else Brand.surface)
            .border(if (open) 1.5.dp else 1.dp, if (open) Brand.navy else Brand.cardLine, shape)
            .clickable(onClick = onPress)
            .semantics {
                role = Role.Button
                contentDescription = "$name, $counted"
                stateDescription = app.t(if (open) "ios.a11y.expanded" else "ios.a11y.collapsed")
            }
            .testTag("wish-tile-$kind").padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(if (public) Brand.successFill else Brand.tint),
                contentAlignment = Alignment.Center,
            ) {
                if (public) GiftGlyph(24.dp, Brand.success) else LockGlyph(24.dp, Brand.navy)
            }
            Spacer(Modifier.weight(1f))
            // Drawn pointing right whatever the page's direction, then turned: down while closed, up while open.
            // Left to mirror on the Arabic page, the same turn pointed it up while closed.
            Box(Modifier.padding(top = 6.dp).rotate(if (open) -90f else 90f)) {
                ChevronGlyph(12.dp, Brand.muted, back = LocalLayoutDirection.current == LayoutDirection.Rtl)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(name, style = inter(15.sp, 700, Brand.navy))
            Text(counted, style = inter(13.sp, 400, Brand.muted))
        }
    }
}

/** One kind once its tile is open: who can see it, the number for the public ones, the lists or how to start one, and a new list of that kind. */
@Composable
private fun KindGroup(kind: String, lists: List<WishlistSummary>, model: WishlistsModel, creates: Boolean, go: Go) {
    val app = LocalApp.current
    val public = kind == "public"
    Column(Modifier.fillMaxWidth().testTag("wish-group-$kind"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(app.t(if (public) "wish.publicGroupNote" else "wish.privateGroupNote"), style = inter(13.sp, 400, Brand.muted))
        if (public) PhoneCard(model)
        if (lists.isEmpty()) {
            Text(
                app.t(if (public) "wish.noPublic" else "wish.noPrivate"),
                style = inter(13.sp, 400, Brand.muted),
                modifier = Modifier.fillMaxWidth().border(1.dp, Brand.cardLine, RoundedCornerShape(20.dp)).padding(16.dp),
            )
        } else {
            for (list in lists) ListRow(list, model, go)
        }
        if (creates) NewListForm(model, kind)
    }
}

/** The number a family finds the published lists by: read first, said when it could not be, never drawn as none. */
@Composable
private fun PhoneCard(model: WishlistsModel) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var typed by remember { mutableStateOf("") }
    var tried by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val problem = when {
        typed.isBlank() -> "auth.phoneRequired"
        GiftLookup.normalisePhone(typed) == null -> "wishlist.phoneInvalid"
        else -> null
    }
    fun save(value: String?) {
        saving = true
        scope.launch {
            try {
                model.setPhone(value)
                app.toast(app.t(if (value == null) "wish.phoneCleared" else "wish.phoneSaved"))
                typed = ""
                tried = false
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
                app.toast(app.t(failure.asApiError().sayKey))
            }
            saving = false
        }
    }
    Column(Card.testTag("wish-phone"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(app.t("wish.phoneHeading"), style = inter(16.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        Text(app.t("wish.phoneNote"), style = inter(13.sp, 400, Brand.muted))
        val current = model.phone
        when {
            !model.phoneRead && model.phoneUnread -> {
                Text(app.t("account.sectionFailed"), style = inter(13.sp, 400, Brand.body))
                Text(
                    app.t("home.refreshCatalog"),
                    style = inter(13.sp, 700, Brand.navy),
                    modifier = Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).clickable { scope.launch { model.readPhone() } }
                        .semantics { role = Role.Button }.padding(vertical = 12.dp),
                )
            }
            !model.phoneRead -> Skeleton(Modifier.fillMaxWidth().height(44.dp))
            current != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(displayNumber(current), style = inter(16.sp, 700, Brand.ink), modifier = Modifier.weight(1f))
                Text(
                    app.t("wish.phoneClear"),
                    style = inter(13.sp, 700, Brand.danger),
                    modifier = Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).clickable(enabled = !saving) { save(null) }
                        .semantics { role = Role.Button }.padding(horizontal = 8.dp, vertical = 12.dp),
                )
            }
            else -> {
                LabeledField(
                    app.t("wish.phoneLabel"), typed, { typed = it },
                    keyboard = KeyboardType.Phone,
                    problem = if (tried) problem?.let { app.t(it) } else null,
                    placeholder = app.t("wish.phonePlaceholder"),
                    ltr = true,
                )
                NavyButton(app.t("wish.phoneSave"), Modifier.fillMaxWidth(), enabled = !saving) {
                    tried = true
                    if (problem == null) save(typed.trim())
                }
            }
        }
    }
}

/** One list: its name and how many things are on it, who can see it, and what can be done with it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ListRow(list: WishlistSummary, model: WishlistsModel, go: Go) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var asking by remember { mutableStateOf<String?>(null) }
    fun attempt(change: suspend () -> Unit) {
        scope.launch {
            try { change() } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
                app.toast(app.t(failure.asApiError().sayKey))
            }
        }
    }
    Column(Card.testTag("wish-list-${list.id}"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    list.title,
                    style = inter(16.sp, 700, Brand.navy),
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { go.wishlist(list.id) }.semantics { role = Role.Button },
                )
                Text(if (list.itemCount == 1) app.t("wish.itemCountOne") else app.t("wish.itemCount", "count" to list.itemCount), style = inter(13.sp, 400, Brand.muted))
            }
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(if (list.isPublic) Brand.successFill else Brand.tint).padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (list.isPublic) GiftGlyph(14.dp, Brand.success) else LockGlyph(14.dp, Brand.muted)
                Spacer(Modifier.width(4.dp))
                Text(app.t(if (list.isPublic) "wish.public" else "wish.private"), style = inter(12.sp, 700, if (list.isPublic) Brand.success else Brand.muted))
            }
        }
        Text(app.t(if (list.isPublic) "wish.publicNote" else "wish.privateNote"), style = inter(13.sp, 400, Brand.body))
        if (list.isPublic && model.phoneRead && model.phone == null) {
            Text(app.t("wish.phoneNeeded"), style = inter(12.sp, 400, Brand.accentInk))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ListPill(app.t("wish.open"), "wish-open-${list.id}") { go.wishlist(list.id) }
            if (list.isPublic) {
                model.tokens[list.id]?.let { token ->
                    ListPill(app.t("wish.shareLink"), "wish-share-${list.id}", glyph = { ShareGlyph(Modifier.size(15.dp), Brand.navy) }) {
                        shareProduct(context, app.t("wish.shareLink"), list.title, giftLink(token))
                    }
                }
                ListPill(app.t("wish.unpublish"), "wish-unpublish-${list.id}", glyph = { LockGlyph(15.dp, Brand.navy) }) { asking = "unpublish" }
            } else {
                ListPill(app.t("wish.publish"), "wish-publish-${list.id}", glyph = { GiftGlyph(15.dp, Brand.navy) }) {
                    attempt { model.setVisibility(list, public = true) }
                }
            }
            ListPill(app.t("wish.deleteList"), "wish-delete-${list.id}", danger = true, glyph = { BinGlyph(15.dp, Brand.danger) }) { asking = "delete" }
        }
    }
    when (asking) {
        "unpublish" -> AskFirst(app.t("wish.unpublishWarning"), app.t("wish.unpublishBody"), app.t("wish.unpublishConfirm"), danger = false, onDismiss = { asking = null }) {
            asking = null
            attempt { model.setVisibility(list, public = false) }
        }
        "delete" -> AskFirst(app.t("wish.deleteWarning", "name" to list.title), app.t("wish.deleteBody"), app.t("wish.deleteConfirm"), danger = true, onDismiss = { asking = null }) {
            asking = null
            attempt { model.remove(list) }
        }
    }
}

@Composable
private fun ListPill(label: String, tag: String, danger: Boolean = false, glyph: (@Composable () -> Unit)? = null, onPress: () -> Unit) {
    Row(
        Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(50)).background(Brand.surface)
            .border(1.dp, if (danger) Brand.danger.copy(alpha = 0.35f) else Brand.cardLine, RoundedCornerShape(50))
            .clickable(onClick = onPress).semantics { role = Role.Button }.testTag(tag).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        glyph?.let { it(); Spacer(Modifier.width(6.dp)) }
        Text(label, style = inter(13.sp, 700, if (danger) Brand.danger else Brand.navy))
    }
}

/** A new list of the tile's kind, made by name; an empty name is said under its box with the press. */
@Composable
private fun NewListForm(model: WishlistsModel, visibility: String) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var missing by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    Column(Card.testTag("wish-new-$visibility"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        LabeledField(
            app.t("wish.newListName"), title, { title = it.take(LIST_TITLE_MAX); missing = false },
            problem = if (missing) app.t("wish.newListNameNeeded") else null,
            placeholder = app.t("wish.newListPlaceholder"),
        )
        NavyButton(app.t("wish.create"), Modifier.fillMaxWidth(), enabled = !creating) {
            val name = title.trim()
            if (name.isEmpty()) { missing = true; return@NavyButton }
            creating = true
            scope.launch {
                try {
                    model.create(name, visibility)
                    title = ""
                } catch (failure: Throwable) {
                    if (failure is CancellationException) throw failure
                    app.toast(app.t(failure.asApiError().sayKey))
                }
                creating = false
            }
        }
    }
}

/** The server's ceiling on a list's name. */
private const val LIST_TITLE_MAX = 120

/** A list opened by its owner: what it is shown as, what is on it, and the saved products to add from. */
@Composable
fun WishlistScreen(go: Go, id: Int) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var detail by remember { mutableStateOf<LoadState<WishlistDetail>>(LoadState.Loading) }
    val products = remember { mutableStateMapOf<String, Product>() }
    var productsRead by remember { mutableStateOf(false) }
    var productsUnread by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<WishlistDetail.Item?>(null) }
    suspend fun readProducts() {
        val wanted = ((detail.value?.items?.map { it.productId } ?: emptyList()) + app.saved.ids).distinct().filter { it !in products }
        if (wanted.isEmpty()) { productsRead = true; productsUnread = false; return }
        try {
            for (product in app.client.call(MoreAccountApi.productsByIds, MoreAccountApi.Ids(wanted, app.language.code))) products[product.id] = product
            productsRead = true
            productsUnread = false
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            productsUnread = true
        }
    }
    suspend fun load() {
        detail = try {
            LoadState.Loaded(app.client.call(WishApi.get, WishApi.ListId(id)))
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            if (detail is LoadState.Loaded) detail else LoadState.Failed(failure.asApiError())
        }
        readProducts()
    }
    fun attempt(done: String? = null, change: suspend () -> Unit) {
        scope.launch {
            try {
                change()
                done?.let { app.toast(app.t(it)) }
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
                app.toast(app.t(failure.asApiError().sayKey))
            }
        }
    }
    LaunchedEffect(id, app.language) { products.clear(); load() }
    LaunchedEffect(app.saved.ids) { if (detail is LoadState.Loaded) readProducts() }
    val editable = app.isOn("wishlists")
    LazyColumn(
        Modifier.fillMaxSize().background(Brand.ground),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = TAB_BAR_ROOM),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when (val current = detail) {
            is LoadState.Loaded -> {
                val list = current.data
                item { WishTop(list.list.title, go, note = app.t(if (list.list.visibility == "public") "wish.publicNote" else "wish.privateNote")) }
                item { ShownAsCard(list.list.ownerName) { name -> attempt("wish.savedToast") { app.client.call(WishApi.update, WishApi.Change(id, ownerName = name.trim())); load() } } }
                // Only when it has something to say: drawn empty, it was a blank card over the items.
                if (list.items.isEmpty() || productsUnread) {
                    item {
                        Column(Card, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (productsUnread && list.items.isNotEmpty()) ReadAgain("wish-items-retry") { scope.launch { readProducts() } }
                            if (list.items.isEmpty()) Text(app.t("wish.listEmpty"), style = inter(14.sp, 400, Brand.muted))
                        }
                    }
                }
                items(list.items, key = { it.id }) { entry ->
                    ItemCard(
                        entry, products[entry.productId], productsRead, list.list.visibility, editable, go,
                        onRemove = { removing = entry },
                        onNote = { typed ->
                            attempt("wish.savedToast") {
                                app.client.call(WishApi.addItem, WishApi.addItemInput(id, entry.productId, WishApi.NoteChange.of(typed)))
                                load()
                            }
                        },
                        onMove = { target ->
                            attempt {
                                val title = app.t(if (target == "public") "wish.defaultPublic" else "wish.defaultPrivate")
                                val moved = app.client.call(WishApi.moveItem, WishApi.Move(id, entry.id, target, title))
                                app.toast(if (moved.to == "saved") app.t("wish.movedToSaved") else app.t("wish.movedTo", "list" to (moved.title ?: title)))
                                app.saved.rereadWished()
                                if (moved.to == "saved") app.saved.rereadSaved()
                                load()
                            }
                        },
                    )
                }
                if (editable) {
                    item {
                        val onList = list.items.map { it.productId }.toSet()
                        AddFromSaved(app.saved.ids.mapNotNull { products[it] }, onList, app.saved.unread || (productsUnread && app.saved.ids.isNotEmpty()), retry = {
                            scope.launch { app.saved.rereadSaved(); readProducts() }
                        }) { product ->
                            attempt {
                                app.client.call(WishApi.addItem, WishApi.addItemInput(id, product.id))
                                app.saved.rereadWished()
                                load()
                            }
                        }
                    }
                }
            }
            is LoadState.Failed -> {
                item { WishTop(app.t("saved.tabWishlists"), go) }
                item { LoadFailed(current.error) { scope.launch { load() } } }
            }
            else -> {
                item { WishTop(app.t("saved.tabWishlists"), go) }
                items(3) { Skeleton(Modifier.fillMaxWidth().height(110.dp)) }
            }
        }
    }
    removing?.let { entry ->
        val name = products[entry.productId]?.title ?: entry.productId
        AskFirst(
            app.t("wish.removeAsk"),
            app.t("wish.removeAskBody", "name" to name, "list" to detail.value?.list?.title.orEmpty()),
            app.t("wish.removeConfirm"), danger = true, onDismiss = { removing = null },
        ) {
            removing = null
            attempt("wish.removed") {
                app.client.call(WishApi.removeItem, WishApi.ListItemId(id, entry.id))
                app.saved.rereadWished()
                load()
            }
        }
    }
}

@Composable
private fun WishTop(title: String, go: Go, note: String? = null) {
    Column(Modifier.statusBarsPadding().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackChevron { go.back() }
            Spacer(Modifier.width(12.dp))
            Text(title, style = inter(22.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
        }
        note?.let { Text(it, style = inter(14.sp, 400, Brand.body)) }
    }
}

/** What could not be read, and Try again. */
@Composable
private fun ReadAgain(tag: String, onPress: () -> Unit) {
    val app = LocalApp.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(app.t("account.sectionFailed"), style = inter(13.sp, 400, Brand.body))
        Text(
            app.t("home.refreshCatalog"),
            style = inter(13.sp, 700, Brand.navy),
            modifier = Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onPress)
                .semantics { role = Role.Button }.testTag(tag).padding(vertical = 12.dp),
        )
    }
}

/** The name the list is shown under to whoever opens it; empty, it says "This list". */
@Composable
private fun ShownAsCard(current: String?, onSave: (String) -> Unit) {
    val app = LocalApp.current
    var typed by remember(current) { mutableStateOf(current.orEmpty()) }
    Column(Card.testTag("wish-shown-as"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LabeledField(app.t("wish.shownAs"), typed, { typed = it.take(LIST_TITLE_MAX) }, placeholder = app.t("wish.shownAsPlaceholder"))
        Text(app.t("wish.shownAsNote"), style = inter(12.sp, 400, Brand.muted))
        OutlineButton(app.t("account.saveChanges"), Modifier.fillMaxWidth()) { onSave(typed) }
    }
}

/** One thing on the list: its photo, name and price, who it came from once it has arrived, its note, and where it can go. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ItemCard(
    entry: WishlistDetail.Item,
    product: Product?,
    productsRead: Boolean,
    visibility: String,
    editable: Boolean,
    go: Go,
    onRemove: () -> Unit,
    onNote: (String) -> Unit,
    onMove: (String) -> Unit,
) {
    val app = LocalApp.current
    val name = product?.title ?: if (productsRead) app.t("product.unavailable") else ""
    Column(Card.testTag("wish-item-${entry.id}"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RemotePhoto(
                product?.images?.firstOrNull()?.url, null,
                Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, Brand.cardLine, RoundedCornerShape(12.dp))
                    .clickable(enabled = product != null) { product?.let { go.product(it.handle) } },
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    name,
                    style = inter(14.sp, 700, if (product != null) Brand.navy else Brand.muted),
                    maxLines = 2,
                    modifier = if (product != null) Modifier.clip(RoundedCornerShape(6.dp)).clickable { go.product(product.handle) } else Modifier,
                )
                product?.let { Text(app.price(it.priceRange.min), style = inter(13.sp, 400, Brand.ink)) }
                entry.giftFrom?.let { from ->
                    Row(
                        Modifier.padding(top = 3.dp).clip(RoundedCornerShape(10.dp)).background(Brand.successFill).padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GiftGlyph(14.dp, Brand.success)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            from.name?.let { app.t("wish.giftFrom", "name" to it) } ?: app.t("wish.giftFromSomeone"),
                            style = inter(12.sp, 700, Brand.success),
                        )
                    }
                }
            }
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(50)).clickable(onClick = onRemove)
                    .semantics { role = Role.Button; contentDescription = app.t("wish.removeItem", "name" to name.ifEmpty { entry.productId }) }
                    .testTag("wish-remove-${entry.id}"),
                contentAlignment = Alignment.Center,
            ) { BinGlyph(18.dp, Brand.danger) }
        }
        if (editable) {
            NoteField(entry.note, onNote)
            val other = if (visibility == "public") "private" else "public"
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ListPill(
                    app.t(if (other == "public") "wish.moveToPublic" else "wish.moveToPrivate"), "wish-move-$other-${entry.id}",
                    glyph = { if (other == "public") GiftGlyph(15.dp, Brand.navy) else LockGlyph(15.dp, Brand.navy) },
                ) { onMove(other) }
                ListPill(app.t("wish.moveToSaved"), "wish-move-saved-${entry.id}") { onMove("saved") }
            }
        } else {
            entry.note?.takeIf { it.isNotBlank() }?.let { Text(it, style = inter(13.sp, 400, Brand.body)) }
        }
    }
}

/** A note on one item for whoever buys it ("Size M please"), saved when the box is left with something changed. */
@Composable
private fun NoteField(saved: String?, onSave: (String) -> Unit) {
    val app = LocalApp.current
    var typed by remember(saved) { mutableStateOf(saved.orEmpty()) }
    var focused by remember { mutableStateOf(false) }
    LabeledField(
        app.t("wish.noteLabel"), typed, { typed = it.take(WishApi.NoteChange.MAX_NOTE) },
        placeholder = app.t("wish.notePlaceholder"),
        modifier = Modifier.onFocusChanged { state ->
            if (focused && !state.isFocused && typed.trim() != saved.orEmpty().trim()) onSave(typed)
            focused = state.isFocused
        },
    )
}

/** Saved items to add to the list, each one press; one already on it says so. */
@Composable
private fun AddFromSaved(saved: List<Product>, onList: Set<String>, unread: Boolean, retry: () -> Unit, onAdd: (Product) -> Unit) {
    val app = LocalApp.current
    Column(Card.testTag("wish-add-from-saved"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(app.t("wish.addFromSaved"), style = inter(16.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        Text(app.t("wish.addFromSavedNote"), style = inter(13.sp, 400, Brand.muted))
        when {
            unread -> ReadAgain("wish-saved-retry", retry)
            saved.isEmpty() -> Text(app.t("wish.nothingSaved"), style = inter(13.sp, 400, Brand.muted))
            else -> for (product in saved) {
                val already = product.id in onList
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    RemotePhoto(product.images.firstOrNull()?.url, null, Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)))
                    Text(product.title, style = inter(14.sp, 400, Brand.ink), maxLines = 2, modifier = Modifier.weight(1f))
                    Row(
                        Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(50)).background(if (already) Brand.successFill else Brand.tint)
                            .clickable(enabled = !already) { onAdd(product) }
                            .semantics {
                                role = Role.Button
                                contentDescription = if (already) app.t("wish.onList") else "${app.t("wish.add")}: ${product.title}"
                            }
                            .testTag("wish-add-${product.id}").padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (already) TickGlyph(14.dp, Brand.success) else Text("+", style = inter(15.sp, 700, Brand.navy))
                        Spacer(Modifier.width(6.dp))
                        Text(app.t(if (already) "wish.onList" else "wish.add"), style = inter(13.sp, 700, if (already) Brand.success else Brand.navy))
                    }
                }
            }
        }
    }
}
