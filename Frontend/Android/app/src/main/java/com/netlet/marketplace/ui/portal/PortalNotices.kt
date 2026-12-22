package com.netlet.marketplace.ui.portal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.PortalNoticesModel
import com.netlet.marketplace.model.AppLink
import com.netlet.marketplace.model.Notice
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.AccountGlyph
import com.netlet.marketplace.ui.account.AccountGlyphMark
import com.netlet.marketplace.ui.account.shopDate
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/**
 * The bell beside the portal's search, the website's `PortalNotices` and the
 * iPhone's `PortalBell`: how many notices are unread on its corner, and a
 * press opens them. A notice to NetLet's people or to a store (a flagged
 * listing, a sponsorship to answer, a device asking, a new order) was read
 * only under the shopper's account page. Its name says the count
 * ("Notifications, 3 unread").
 */
@Composable
internal fun PortalBellButton(go: Go) {
    val app = LocalApp.current
    app.seller?.takeIf { it.inPortal && !it.heldBack } ?: return
    var open by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val unread = app.noticesUnread
    // Read for whoever is signed in, as the page opens: the count on the bell is theirs.
    LaunchedEffect(app.session.user?.id) { app.refreshNoticesUnread() }
    val name = if (unread > 0) app.list(listOf(app.t("notices.title"), app.t("notices.unread", "count" to unread))) else app.t("notices.title")
    // The badge sits in a wrapper nothing clips: the circle's own clip would cut it off.
    Box {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(Brand.surface).border(1.dp, Brand.cardLine, CircleShape)
                .clickable { open = true }
                .semantics { role = Role.Button; contentDescription = name }
                .testTag("portal-bell"),
            contentAlignment = Alignment.Center,
        ) { AccountGlyphMark(AccountGlyph.Bell, 18.dp, Brand.navy) }
        if (unread > 0) PortalWaitingBadge(unread, Modifier.align(Alignment.TopEnd).offset(x = 5.dp, y = (-5).dp))
    }
    if (open) PortalNoticesSheet(go) {
        open = false
        // What was unread is read now: the bell's count follows.
        scope.launch { app.refreshNoticesUnread() }
    }
}

/**
 * The portal's notices, newest first and a page at a time. A page is marked
 * read as it is shown and keeps its "New" for this opening; a press puts the
 * sheet away and opens the notice's own page.
 */
@Composable
internal fun PortalNoticesSheet(go: Go, onClose: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val model = remember { PortalNoticesModel(app.client) }
    /** A refusal of "Mark all as read", said in the sheet: a toast would be drawn under this window. */
    var refused by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        model.load()
        app.refreshNoticesUnread()
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(PortalGround).statusBarsPadding().navigationBarsPadding().testTag("portal-notices")) {
            Row(Modifier.fillMaxWidth().background(Brand.surface).padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(app.t("notices.title"), style = inter(17.sp, 800, Brand.navy), maxLines = 1, modifier = Modifier.weight(1f).semantics { heading() })
                Box(
                    Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClose).semantics { role = Role.Button; contentDescription = app.t("common.close") },
                    contentAlignment = Alignment.Center,
                ) { Text("×", style = inter(24.sp, 600, Brand.navy)) }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val failed = model.failed
                when {
                    model.entries.isNotEmpty() -> {
                        if (model.unread > 0) item(key = "unread") {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(app.t("notices.unread", "count" to model.unread), style = inter(13.sp, 600, Brand.body), modifier = Modifier.weight(1f))
                                Text(
                                    app.t("notices.markAll"),
                                    style = inter(13.sp, 700, Brand.navy),
                                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable {
                                        scope.launch {
                                            // A refusal is said: a press that changed nothing must not read as done.
                                            refused = model.markAll()
                                            app.refreshNoticesUnread()
                                        }
                                    }.semantics { role = Role.Button }.padding(horizontal = 12.dp, vertical = 12.dp).testTag("portal-notices-mark-all"),
                                )
                            }
                        }
                        refused?.let { key -> item(key = "refused") { Text(app.t(key), style = inter(13.sp, 500, Brand.danger)) } }
                        items(model.entries, key = { it.id }) { notice ->
                            NoticeRow(notice, isNew = model.isNew(notice)) { link ->
                                // The sheet goes first: the page it opens is under it.
                                onClose()
                                AppLink.parse(link, app.reference::hiddenFromShop)?.let(go::open)
                            }
                        }
                        if (model.moreFailed) item(key = "more-failed") {
                            Text(app.t("account.sectionFailed"), style = inter(13.sp, 400, Brand.body))
                        }
                        if (model.hasMore) item(key = "older") {
                            Text(
                                app.t(if (model.moreFailed) "home.refreshCatalog" else "shell.noticesOlder"),
                                style = inter(14.sp, 600, Brand.navy),
                                modifier = Modifier.clip(RoundedCornerShape(50)).background(Brand.surface).border(1.dp, Brand.cardLine, RoundedCornerShape(50))
                                    .clickable(enabled = !model.loadingMore) { scope.launch { model.more() } }
                                    .semantics { role = Role.Button }.padding(horizontal = 16.dp, vertical = 12.dp).testTag("portal-notices-older"),
                            )
                        }
                    }
                    failed != null -> item(key = "failed") { LoadFailed(failed) { scope.launch { model.load() } } }
                    model.loaded -> item(key = "none") {
                        Column(PortalCard.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            AccountGlyphMark(AccountGlyph.Bell, 26.dp, Brand.muted)
                            Text(app.t("shell.noticesEmpty"), style = inter(14.sp, 400, Brand.body))
                        }
                    }
                    else -> items(3) { Skeleton(Modifier.fillMaxWidth().height(84.dp)) }
                }
            }
        }
    }
}

/** One notice: its New tag for this opening, its sentence in the page's language, and its day. */
@Composable
private fun NoticeRow(notice: Notice, isNew: Boolean, open: (String) -> Unit) {
    val app = LocalApp.current
    val link = notice.link?.takeIf { AppLink.parse(it, app.reference::hiddenFromShop) != null }
    Column(
        PortalCard
            .then(if (link != null) Modifier.clickable { open(link) }.semantics { role = Role.Button } else Modifier)
            .heightIn(min = 56.dp).padding(14.dp).testTag("portal-notice"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (isNew) Text(
            app.t("notices.new"),
            style = inter(12.sp, 700, Brand.navy),
            modifier = Modifier.background(Brand.tint, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 3.dp),
        )
        Text(app.said(notice.messageKey, notice.params(app.language)), style = inter(15.sp, if (isNew) 600 else 400, Brand.ink))
        Text(shopDate(notice.createdAt, app.language), style = inter(13.sp, 400, Brand.muted))
    }
}
