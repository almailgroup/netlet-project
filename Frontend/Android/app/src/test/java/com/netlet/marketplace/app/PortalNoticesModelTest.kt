package com.netlet.marketplace.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.net.DemoTransport
import com.netlet.marketplace.net.HttpRequest
import com.netlet.marketplace.net.HttpResponse
import com.netlet.marketplace.net.Transport
import com.netlet.marketplace.net.TrpcClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The portal bell's list, the website's `PortalNotices`: a page is marked
 * read as it is shown and keeps its New tags for that opening, older pages
 * join under it once each, and a read or a write that fails is said rather
 * than drawn as an empty inbox.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PortalNoticesModelTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    /** An inbox of `count` notices, the first `unread` of them unread, two to a page; it keeps what it was sent. */
    private class Inbox(private val count: Int, unread: Int) : Transport {
        private val read = ((unread + 1)..count).toMutableSet()
        val marked = mutableListOf<String>()
        var listFails = false
        var markFails = false
        var asked = 0

        override suspend fun send(request: HttpRequest): HttpResponse {
            val procedure = request.url.substringAfter("/api/trpc/").substringBefore('?')
            if (procedure == "notifications.markRead") {
                if (markFails) throw java.io.IOException("offline")
                marked += request.body.orEmpty()
                if (request.body.orEmpty().contains("\"all\":true")) read += 1..count
                else read += Regex("\\d+").findAll(request.body.orEmpty().substringAfter("\"ids\":[").substringBefore(']')).map { it.value.toInt() }
                return HttpResponse(200, """{"result":{"data":{"json":{"ok":true}}}}""")
            }
            asked += 1
            if (listFails) throw java.io.IOException("offline")
            val page = Regex("page%22%3A(\\d+)").find(request.url)?.groupValues?.get(1)?.toInt() ?: 1
            val ids = (1..count).toList().drop((page - 1) * 2).take(2)
            val entries = ids.joinToString(",") { id ->
                """{"id":$id,"kind":"support_answered","messageKey":"notice.supportAnswered","params":{},"link":"/admin/support","read":${id in read},"createdAt":"2026-12-0${id}T10:00:00.000Z"}"""
            }
            return HttpResponse(200, """{"result":{"data":{"json":{"entries":[$entries],"total":$count,"unread":${count - read.size},"page":$page,"pageSize":2}}}}""")
        }
    }

    private fun client(transport: Transport) = TrpcClient("https://netlet.net", transport)

    @Test fun theRecordedInboxIsReadAndItsNewOnesMarked() = runBlocking {
        val model = PortalNoticesModel(client(DemoTransport(context.assets)))
        model.load()
        assertTrue(model.loaded)
        assertNull(model.failed)
        assertEquals(listOf(9, 8, 1), model.entries.map { it.id })
        assertEquals(3, model.total)
        assertFalse(model.hasMore)
        assertEquals("what was unread keeps its New tag for this opening", setOf(9, 8), model.fresh)
        assertTrue(model.isNew(model.entries[0]))
        assertFalse(model.isNew(model.entries[2]))
        assertEquals("shown is read", 0, model.unread)
    }

    @Test fun aPageIsMarkedReadByItsOwnIdsOnce() = runBlocking {
        val inbox = Inbox(count = 5, unread = 3)
        val model = PortalNoticesModel(client(inbox))
        model.load()
        assertEquals(listOf(1, 2), model.entries.map { it.id })
        assertEquals(1, inbox.marked.size)
        assertTrue(inbox.marked[0].contains("\"ids\":[1,2]"))
        assertFalse("only what was shown is marked, never everything", inbox.marked[0].contains("\"all\""))
        assertEquals(1, model.unread)
        assertTrue(model.hasMore)

        model.more()
        assertEquals(listOf(1, 2, 3, 4), model.entries.map { it.id })
        assertEquals("the older page marks its own unread one", 2, inbox.marked.size)
        assertTrue(inbox.marked[1].contains("\"ids\":[3]"))
        assertEquals(setOf(1, 2, 3), model.fresh)
        assertEquals(0, model.unread)

        model.more()
        assertEquals(listOf(1, 2, 3, 4, 5), model.entries.map { it.id })
        assertFalse(model.hasMore)
        assertEquals("a read page marks nothing", 2, inbox.marked.size)
        val asked = inbox.asked
        model.more()
        assertEquals("nothing older is asked for past the end", asked, inbox.asked)
    }

    @Test fun anInboxThatCouldNotBeReadIsNotAnEmptyOne() = runBlocking {
        val inbox = Inbox(count = 3, unread = 0).apply { listFails = true }
        val model = PortalNoticesModel(client(inbox))
        model.load()
        assertFalse(model.loaded)
        assertNotNull("said as a failure, with Try again", model.failed)
        assertTrue(model.entries.isEmpty())

        inbox.listFails = false
        model.load()
        assertTrue(model.loaded)
        assertNull(model.failed)

        // Asking again behind a list already drawn keeps the list.
        inbox.listFails = true
        model.load()
        assertNull(model.failed)
        assertEquals(listOf(1, 2), model.entries.map { it.id })
    }

    @Test fun anOlderPageThatCouldNotBeReadIsNotTheListsEnd() = runBlocking {
        val inbox = Inbox(count = 4, unread = 0)
        val model = PortalNoticesModel(client(inbox))
        model.load()
        inbox.listFails = true
        model.more()
        assertTrue(model.moreFailed)
        assertTrue("there is still more to ask for", model.hasMore)
        assertFalse(model.loadingMore)
        inbox.listFails = false
        model.more()
        assertFalse(model.moreFailed)
        assertEquals(listOf(1, 2, 3, 4), model.entries.map { it.id })
    }

    /** A notice followed and Back: the older pages already drawn stay under the first, read again. */
    @Test fun readAgainItKeepsItsOlderPages() = runBlocking {
        val inbox = Inbox(count = 5, unread = 2)
        val model = PortalNoticesModel(client(inbox))
        model.load()
        model.more()
        assertEquals(listOf(1, 2, 3, 4), model.entries.map { it.id })
        model.load()
        assertEquals(listOf(1, 2, 3, 4), model.entries.map { it.id })
        assertEquals("and their New tags", setOf(1, 2), model.fresh)
        assertTrue(model.hasMore)
        model.more()
        assertEquals(listOf(1, 2, 3, 4, 5), model.entries.map { it.id })
        assertFalse(model.hasMore)
    }

    @Test fun markAllSaysARefusalAndClearsTheTagsOnceItTook() = runBlocking {
        val inbox = Inbox(count = 4, unread = 4)
        val model = PortalNoticesModel(client(inbox))
        model.load()
        assertEquals(setOf(1, 2), model.fresh)

        inbox.markFails = true
        assertNotNull("a refused press is said", model.markAll())
        assertEquals("and changes nothing", setOf(1, 2), model.fresh)

        inbox.markFails = false
        assertNull(model.markAll())
        assertTrue(inbox.marked.last().contains("\"all\":true"))
        assertEquals(0, model.unread)
        assertTrue("nothing is New once everything was marked read", model.fresh.isEmpty())
        assertTrue(model.entries.all { it.read })
    }
}
