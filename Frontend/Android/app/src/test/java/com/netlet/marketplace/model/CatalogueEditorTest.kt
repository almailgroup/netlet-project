package com.netlet.marketplace.model

import com.netlet.marketplace.net.CatalogueApi
import com.netlet.marketplace.net.HttpRequest
import com.netlet.marketplace.net.HttpResponse
import com.netlet.marketplace.net.Transport
import com.netlet.marketplace.net.TrpcClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The editor's catalogues: the page-picture shrinker's side and quality on
 * the iPhone's and the web's own cases (`CatalogueShrinkTests`,
 * `shrinkPdf.test.ts`), the PDF Android writes for itself, and the upload
 * sent in parts as the server takes them.
 */
class CatalogueEditorTest {
    private val limit = 5.0 * 1024 * 1024

    @Test fun aShortCatalogueStartsSharperThanALongOne() {
        assertTrue(CatalogueShrinkRules.pageEdge(limit, 8) > CatalogueShrinkRules.pageEdge(limit, 60))
    }

    @Test fun thePageSideStaysBetweenReadableAndUseful() {
        assertTrue(CatalogueShrinkRules.pageEdge(limit, 1) <= CatalogueShrinkRules.MAX_PAGE_EDGE)
        assertEquals(CatalogueShrinkRules.MIN_PAGE_EDGE, CatalogueShrinkRules.pageEdge(limit, 2000))
    }

    @Test fun aPassOverTheLimitIsFollowedByASmallerOne() {
        val next = CatalogueShrinkRules.pageEdge(limit, 40, lastEdge = 1600, lastBytes = (9.4 * 1024 * 1024).toInt())
        assertTrue("about 1167, was $next", kotlin.math.abs(next - 1167) < 5)
    }

    @Test fun aSmallerPageIsStoredAtALowerQuality() {
        assertTrue(CatalogueShrinkRules.pageQuality(2000) > CatalogueShrinkRules.pageQuality(1300))
        assertTrue(CatalogueShrinkRules.pageQuality(1300) > CatalogueShrinkRules.pageQuality(800))
    }

    /**
     * What Android writes is a PDF the server takes and a reader opens: it
     * starts `%PDF-`, ends with `%%EOF` inside its last kilobyte, holds one
     * page per picture with each JPEG whole, and its cross-reference table
     * points at the start of every object.
     */
    @Test fun thePagesArePdfAReaderCanFind() {
        val jpegs = listOf(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3, 0xFF.toByte(), 0xD9.toByte()), byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 9, 0xFF.toByte(), 0xD9.toByte()))
        val pdf = CatalogueShrinkRules.writePdf(listOf(
            CatalogueShrinkRules.JpegPage(595.0, 842.0, 760, 1075, jpegs[0]),
            CatalogueShrinkRules.JpegPage(842.0, 595.0, 760, 537, jpegs[1]),
        ))
        assertTrue(CataloguePdf.isPdf(pdf))
        val text = String(pdf, Charsets.ISO_8859_1)
        assertTrue("ends with %%EOF in its last kilobyte", text.takeLast(1024).contains("%%EOF"))
        assertTrue(text.contains("/Type /Pages /Count 2"))
        assertTrue(text.contains("/MediaBox [0 0 595.00 842.00]"))
        assertTrue(text.contains("/MediaBox [0 0 842.00 595.00]"))
        assertTrue(text.contains("/Width 760 /Height 1075"))
        jpegs.forEach { jpeg -> assertTrue("the JPEG is stored whole", String(jpeg, Charsets.ISO_8859_1) in text) }
        val table = text.substringAfter("xref\n").substringBefore("trailer").lines().drop(2).filter(String::isNotBlank)
        assertEquals(8, table.size)
        table.forEachIndexed { index, line ->
            val offset = line.take(10).toInt()
            assertTrue("object ${index + 1} at $offset", text.startsWith("${index + 1} 0 obj", offset))
        }
        val start = text.substringAfter("startxref\n").substringBefore("\n").toInt()
        assertTrue(text.startsWith("xref", start))
    }

    /** A stand-in for the server's two upload routes, keeping what it was sent and answering as the server does. */
    private class Parts(private val partBytes: Int) : Transport {
        val sent = mutableListOf<Triple<String, Map<String, String>, ByteArray>>()
        private var held = 0
        private var size = 0
        override suspend fun send(request: HttpRequest): HttpResponse = HttpResponse(404, "{}")
        override suspend fun upload(url: String, contentType: String, bytes: ByteArray, headers: Map<String, String>): HttpResponse {
            sent += Triple(url.substringAfter("netlet.net"), headers, bytes)
            if (url.endsWith("/catalogues")) size = headers.getValue("X-NetLet-Size").toInt()
            else assertEquals("each part starts where the last ended", held.toString(), headers["X-NetLet-Offset"])
            assertTrue(bytes.size <= partBytes)
            held += bytes.size
            val status = if (held < size) "uploading" else "pending"
            return HttpResponse(201, """{"id":11,"received":$held,"sizeBytes":$size,"status":"$status"}""")
        }
    }

    @Test fun aLargeCatalogueGoesUpInPartsEachNamingWhereItStarts() = runBlocking {
        val parts = Parts(partBytes = 1000)
        val client = TrpcClient("https://netlet.net", parts)
        val bytes = ByteArray(2500) { (it % 251).toByte() }
        val shares = mutableListOf<Double>()
        val settled = CatalogueApi.upload(client, 12, "Care guide.pdf", "Care and cleaning", "العناية والتنظيف", bytes, 1000) { shares += it }
        assertEquals("pending", settled.status)
        assertEquals(listOf("/api/products/12/catalogues", "/api/catalogues/11/parts", "/api/catalogues/11/parts"), parts.sent.map { it.first })
        assertTrue("the parts make the file", parts.sent.flatMap { it.third.toList() } == bytes.toList())
        assertEquals(listOf(0.4, 0.8, 1.0), shares)
        val first = parts.sent.first().second
        assertEquals("2500", first["X-NetLet-Size"])
        assertEquals("Care%20guide.pdf", first["X-NetLet-File-Name"])
        assertEquals("the Arabic title rides percent-encoded", "العناية والتنظيف", java.net.URLDecoder.decode(first.getValue("X-NetLet-Title-Ar"), "UTF-8"))
        assertTrue(first.getValue("X-NetLet-Title-Ar").all { it.code < 128 })
    }

    @Test fun aSmallCatalogueIsOnePart() = runBlocking {
        val parts = Parts(partBytes = 3_000_000)
        val client = TrpcClient("https://netlet.net", parts)
        val settled = CatalogueApi.upload(client, 12, "manual.pdf", null, null, ByteArray(2684), 3_000_000)
        assertEquals("pending", settled.status)
        assertEquals(1, parts.sent.size)
        assertTrue("no title is sent when there is none", "X-NetLet-Title" !in parts.sent.single().second)
    }

    @Test fun theEditorsRowsSayWhereEachStands() {
        val row = CatalogueRow(8, "Brochure 2026", "كتيّب 2026", "brochure.pdf", 634085, "2026-11-14T12:04:06.833Z", "declined", "The brochure shows another shop's address")
        assertEquals("catalogue.statusDeclined", row.statusKey)
        assertEquals("كتيّب 2026", row.card.name(com.netlet.marketplace.core.Language.AR))
        assertEquals("catalogue.statusLive", row.copy(status = "live").statusKey)
        assertEquals("catalogue.statusPending", row.copy(status = "pending").statusKey)
    }
}
