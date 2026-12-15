package com.netlet.marketplace.model

import com.netlet.marketplace.core.Language
import kotlinx.serialization.Serializable

/**
 * A catalogue on a product's page (`catalogues.forProduct`), the iPhone's
 * `CatalogueCard`: its titles, its file's name and size. It is named by its
 * title in the page's language, the other's, or its file's name.
 */
@Serializable
data class CatalogueCard(
    val id: Int,
    val title: String? = null,
    val titleAr: String? = null,
    val fileName: String,
    val sizeBytes: Int,
    val createdAt: String? = null,
) {
    fun name(language: Language): String {
        val own = if (language == Language.AR) titleAr else title
        val other = if (language == Language.AR) title else titleAr
        own?.takeIf(String::isNotBlank)?.let { return it }
        other?.takeIf(String::isNotBlank)?.let { return it }
        val bare = fileName.replace(Regex("\\.pdf$", RegexOption.IGNORE_CASE), "")
        return bare.ifEmpty { fileName }
    }
}

/** What a PDF starts with; a file that does not is not shown as one. */
object CataloguePdf {
    fun isPdf(bytes: ByteArray): Boolean =
        bytes.size >= 5 && bytes[0] == 0x25.toByte() && bytes[1] == 0x50.toByte() && bytes[2] == 0x44.toByte() && bytes[3] == 0x46.toByte() && bytes[4] == 0x2D.toByte()
}

/**
 * A product's catalogue as its editor lists it (`catalogues.editor`), the
 * iPhone's `CatalogueRow`: where it stands — `live` on the product page,
 * `pending` for NetLet, or `declined` with NetLet's reason — and whether
 * NetLet added it.
 */
@Serializable
data class CatalogueRow(
    val id: Int,
    val title: String? = null,
    val titleAr: String? = null,
    val fileName: String,
    val sizeBytes: Int,
    val createdAt: String,
    val status: String,
    val reviewNote: String? = null,
    val byNetlet: Boolean = false,
) {
    val card: CatalogueCard get() = CatalogueCard(id, title, titleAr, fileName, sizeBytes, createdAt)

    /** The dictionary's word for where it stands. */
    val statusKey: String get() = when (status) {
        "live" -> "catalogue.statusLive"
        "pending" -> "catalogue.statusPending"
        else -> "catalogue.statusDeclined"
    }
}

/** The editor's catalogues: closed before the table is in, where an upload lands, and how many more fit. */
@Serializable
data class CatalogueEditor(
    val ready: Boolean,
    val items: List<CatalogueRow> = emptyList(),
    val goesLive: Boolean = false,
    val room: Int = 0,
)

/** One waiting for NetLet to look at it (`catalogues.waiting`), with the product and the store it is for. */
@Serializable
data class WaitingCatalogue(
    val id: Int,
    val title: String? = null,
    val titleAr: String? = null,
    val fileName: String,
    val sizeBytes: Int,
    val createdAt: String,
    val productId: Int,
    val productTitle: String,
    val productHandle: String,
    val vendorId: Int,
    val store: String,
) {
    val card: CatalogueCard get() = CatalogueCard(id, title, titleAr, fileName, sizeBytes, createdAt)
}

/** How far an upload has got: still `uploading`, or settled `live` or `pending`. */
@Serializable
data class CatalogueProgress(val id: Int, val received: Int, val sizeBytes: Int, val status: String)

/**
 * A file over the limit made smaller as page pictures, the iPhone's
 * `CataloguePDF.pageEdge` and the web's `pageEdgeFor` on their cases, and the
 * smallest PDF that holds one JPEG a page — which Android writes itself,
 * having no PDF library that stores a picture as the JPEG it is
 * (`PdfDocument` keeps a bitmap without loss, several times the size).
 */
object CatalogueShrinkRules {
    /** Under this a catalogue's words stop being readable. */
    const val MIN_PAGE_EDGE = 760
    /** Past this a page gains bytes and nothing anybody can see. */
    const val MAX_PAGE_EDGE = 2200
    /** What the pages are aimed at, under the limit, for the PDF's own bytes round them. */
    const val HEADROOM = 0.93
    /** The most times every page is drawn again, each pass sized by the last. */
    const val PASSES = 4

    /**
     * The long side to draw every page at so that [pages] of them come to
     * about [budget] bytes, given what a pass at [lastEdge] came to
     * ([lastBytes]), or — before any pass — from a fifth of a byte a pixel on a
     * page about √2 tall for its width.
     */
    fun pageEdge(budget: Double, pages: Int, lastEdge: Int? = null, lastBytes: Int? = null): Int {
        val raw = if (lastEdge != null && lastBytes != null) {
            lastEdge * kotlin.math.sqrt(budget / maxOf(1, lastBytes))
        } else {
            kotlin.math.sqrt(budget / maxOf(1, pages) / (0.2 / kotlin.math.sqrt(2.0)))
        }
        return Math.round(minOf(MAX_PAGE_EDGE.toDouble(), maxOf(MIN_PAGE_EDGE.toDouble(), raw))).toInt()
    }

    /** A page's JPEG quality, out of 100, at a long side: a little lower as it gets smaller. */
    fun pageQuality(edge: Int): Int = when {
        edge >= 1600 -> 72
        edge >= 1200 -> 66
        edge >= 950 -> 60
        else -> 55
    }

    /** A page drawn as a picture: its size in points and its JPEG's pixels and bytes. */
    class JpegPage(val widthPoints: Double, val heightPoints: Double, val widthPixels: Int, val heightPixels: Int, val jpeg: ByteArray)

    /**
     * A PDF of [pages], each a page of its own size holding its JPEG whole
     * (`DCTDecode`), with the cross-reference table a reader needs and the
     * `%%EOF` the server looks for at its end.
     */
    fun writePdf(pages: List<JpegPage>): ByteArray {
        require(pages.isNotEmpty())
        val out = java.io.ByteArrayOutputStream()
        val offsets = mutableListOf<Int>()
        fun text(value: String) = out.write(value.toByteArray(Charsets.ISO_8859_1))
        fun points(value: Double) = String.format(java.util.Locale.ROOT, "%.2f", value)
        text("%PDF-1.4\n%âãÏÓ\n")
        // 1 the catalogue, 2 the pages, then for each page: the page, its picture and what draws it.
        val count = pages.size
        fun pageObject(index: Int) = 3 + index * 3
        fun begin() { offsets.add(out.size()) }
        begin(); text("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
        begin(); text("2 0 obj\n<< /Type /Pages /Count $count /Kids [${(0 until count).joinToString(" ") { "${pageObject(it)} 0 R" }}] >>\nendobj\n")
        pages.forEachIndexed { index, page ->
            val own = pageObject(index)
            val w = points(page.widthPoints)
            val h = points(page.heightPoints)
            val draw = "q $w 0 0 $h 0 0 cm /P Do Q\n".toByteArray(Charsets.ISO_8859_1)
            begin(); text("$own 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $w $h] /Resources << /XObject << /P ${own + 1} 0 R >> >> /Contents ${own + 2} 0 R >>\nendobj\n")
            begin(); text("${own + 1} 0 obj\n<< /Type /XObject /Subtype /Image /Width ${page.widthPixels} /Height ${page.heightPixels} /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${page.jpeg.size} >>\nstream\n")
            out.write(page.jpeg); text("\nendstream\nendobj\n")
            begin(); text("${own + 2} 0 obj\n<< /Length ${draw.size} >>\nstream\n"); out.write(draw); text("endstream\nendobj\n")
        }
        val table = out.size()
        text("xref\n0 ${offsets.size + 1}\n0000000000 65535 f \n")
        offsets.forEach { text(String.format(java.util.Locale.ROOT, "%010d 00000 n \n", it)) }
        text("trailer\n<< /Size ${offsets.size + 1} /Root 1 0 R >>\nstartxref\n$table\n%%EOF\n")
        return out.toByteArray()
    }
}
