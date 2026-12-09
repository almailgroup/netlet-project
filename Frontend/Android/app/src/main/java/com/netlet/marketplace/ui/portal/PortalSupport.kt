package com.netlet.marketplace.ui.portal

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.HelpDeskRules
import com.netlet.marketplace.model.StaffInboxPage
import com.netlet.marketplace.model.StaffInboxRow
import com.netlet.marketplace.model.StaffSupportThread
import com.netlet.marketplace.net.HelpDeskApi
import com.netlet.marketplace.net.SupportApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.MessageBox
import com.netlet.marketplace.ui.account.SupportBubble
import com.netlet.marketplace.ui.account.shopDate
import com.netlet.marketplace.ui.account.supportStatusWords
import com.netlet.marketplace.ui.account.topicWords
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * NetLet's help desk — the web's `/admin/support` and the iPhone's
 * `PortalSupportView`: every conversation a shopper opened, the ones waiting
 * on NetLet first, narrowed by state and searched on the server. A row opens
 * the conversation as its own page.
 */
@Composable
fun PortalSupport(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var filter by remember { mutableStateOf("open") }
    var page by remember { mutableStateOf(1) }
    var search by remember { mutableStateOf("") }
    var state by remember { mutableStateOf<LoadState<StaffInboxPage>>(LoadState.Loading) }
    suspend fun load() {
        val term = search.trim().take(160)
        state = try {
            LoadState.Loaded(
                app.client.call(
                    HelpDeskApi.inbox,
                    HelpDeskApi.InboxQuery(status = filter.takeIf { it != "all" }, page = page, query = term.ifEmpty { null }),
                ),
            )
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (state is LoadState.Loaded) state else LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(filter, page, app.language) { load() }
    LaunchedEffect(search) {
        // The first load is the filter's; a search waits for typing to pause and starts at the first page.
        if (state !is LoadState.Loaded) return@LaunchedEffect
        delay(300)
        if (page != 1) page = 1 else load()
    }
    PortalFrame(go, app.t("support.inboxTitle"), app.t("support.inboxNote")) {
        item(key = "filters") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (choice in HelpDeskRules.filters) {
                        Chip(if (choice == "all") app.t("support.filterAll") else supportStatusWords(app, choice), filter == choice) {
                            filter = choice
                            page = 1
                        }
                    }
                }
                LabeledField(label = app.t("support.deskSearch"), value = search, onChange = { search = it })
                Text(app.t("support.deskSearchHint"), style = inter(13.sp, 400, Brand.muted))
            }
        }
        when (val current = state) {
            is LoadState.Loaded -> {
                val inbox = current.data
                if (inbox.rows.isEmpty()) item(key = "empty") {
                    Column(PortalCard.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(app.t(if (search.isBlank()) "support.inboxEmpty" else "support.deskNoMatch"), style = inter(15.sp, 500, Brand.body))
                    }
                } else {
                    items(inbox.rows, key = { it.id }) { row -> InboxRow(row) { go.portal("/admin/support/${row.id}") } }
                    item(key = "pager") { Pager(inbox.page, inbox.pageSize, inbox.total) { page = it } }
                }
            }
            is LoadState.Failed -> item { LoadFailed(current.error) { scope.launch { load() } } }
            else -> items(3) { Skeleton(Modifier.fillMaxWidth().height(72.dp)) }
        }
    }
}

/** One conversation: its topic and order, who wrote and when, and whether NetLet has read the newest words. */
@Composable
private fun InboxRow(row: StaffInboxRow, open: () -> Unit) {
    val app = LocalApp.current
    Column(PortalCard.clickable(onClick = open).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                topicWords(app, row.topic) + (row.orderReference?.let { " · ${latin(it)}" } ?: ""),
                style = inter(15.sp, 700, Brand.navy),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            if (row.unread) StatusPill(app.t("support.unreadStaff"), "navy")
            else Text(supportStatusWords(app, row.status), style = inter(12.sp, 400, Brand.muted))
        }
        Text(
            "${latin(row.shopperEmail ?: "—")} · ${shopDate(row.lastMessageAt, app.language)}",
            style = inter(12.sp, 400, Brand.muted),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * One conversation as NetLet reads it — the iPhone's `PortalSupportThreadView`:
 * the shopper's words, the automatic first answer, NetLet's replies and the
 * reply box, with a model's draft to start from where one can be had. A draft
 * is only ever words in the box: a person sends it by pressing Send.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PortalSupportThread(go: Go, id: Int) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var state by remember(id) { mutableStateOf<LoadState<StaffSupportThread>>(LoadState.Loading) }
    var reply by remember(id) { mutableStateOf("") }
    var drafted by remember(id) { mutableStateOf(false) }
    var canDraft by remember { mutableStateOf(false) }
    var tried by remember(id) { mutableStateOf(false) }
    var busy by remember(id) { mutableStateOf(false) }
    suspend fun load() {
        state = try {
            LoadState.Loaded(app.client.call(HelpDeskApi.thread, HelpDeskApi.RowId(id)))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (state is LoadState.Loaded) state else LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(id) {
        load()
        canDraft = try {
            app.client.call(HelpDeskApi.draftAvailable)
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            false
        }
    }
    fun act(work: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                work()
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                app.toast(saveRefusal(app, failure))
            } finally {
                busy = false
            }
        }
    }
    val title = (state as? LoadState.Loaded)?.data?.let { topicWords(app, it.topic) } ?: app.t("support.inboxTitle")
    PortalFrame(go, title, null) {
        when (val current = state) {
            is LoadState.Loaded -> {
                val thread = current.data
                item(key = "who") {
                    Row(PortalCard.padding(14.dp), verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            thread.orderReference?.let { Text(latin(it), style = inter(14.sp, 700, Brand.navy)) }
                            Text(
                                listOfNotNull(thread.shopperName?.let { "⁨$it⁩" }, thread.shopperEmail?.let(::latin)).joinToString(" · "),
                                style = inter(13.sp, 400, Brand.muted),
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        StatusPill(
                            supportStatusWords(app, thread.status),
                            when (thread.status) { "resolved" -> "good"; "open" -> "warning"; else -> "neutral" },
                        )
                    }
                }
                items(thread.messages, key = { "m-${it.id}" }) { message -> SupportBubble(app, message, staffSide = true) }
                item(key = "reply") {
                    // The problem is said under the box once Send is pressed; a reply too long is said as it is typed.
                    val problem = SupportApi.messageProblem(reply)
                    val shown = when {
                        reply.trim().length > SupportApi.MAX_MESSAGE -> app.t("support.tooLong")
                        tried && problem != null -> app.t(problem)
                        else -> null
                    }
                    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        MessageBox(app.t("support.replyAsNetlet"), reply, { text ->
                            reply = text
                            if (text.isEmpty()) drafted = false
                        }, shown)
                        if (drafted) Text("✦ " + app.t("support.draftNote"), style = inter(12.sp, 400, Brand.muted))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            NavyButton(app.t("support.send"), enabled = !busy) {
                                tried = true
                                if (SupportApi.messageProblem(reply) != null) return@NavyButton
                                act {
                                    app.client.call(HelpDeskApi.reply, HelpDeskApi.Reply(id, reply.trim()))
                                    app.toast(app.t("support.sent"))
                                    reply = ""
                                    drafted = false
                                    tried = false
                                    load()
                                }
                            }
                            if (canDraft && reply.isEmpty()) {
                                OutlineButton(app.t(if (busy) "support.drafting" else "support.draft"), enabled = !busy) {
                                    act {
                                        val answer = app.client.call(HelpDeskApi.draft, HelpDeskApi.RowId(id))
                                        val words = answer.text
                                        if (answer.kind == "draft" && words != null) {
                                            reply = words
                                            drafted = true
                                        } else {
                                            app.toast(app.t(if (answer.kind == "nothingToAnswer") "support.nothingToAnswer" else "support.draftUnavailable"))
                                        }
                                    }
                                }
                            }
                            if (thread.status != "resolved") {
                                OutlineButton(app.t("support.resolve"), enabled = !busy) {
                                    act {
                                        app.client.call(HelpDeskApi.resolve, HelpDeskApi.RowId(id))
                                        app.toast(app.t("support.resolvedToast"))
                                        load()
                                    }
                                }
                            }
                        }
                    }
                }
            }
            is LoadState.Failed -> item { LoadFailed(current.error) { scope.launch { load() } } }
            else -> items(3) { Skeleton(Modifier.fillMaxWidth().height(90.dp)) }
        }
    }
}
