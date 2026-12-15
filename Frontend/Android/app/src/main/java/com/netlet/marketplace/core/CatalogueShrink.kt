package com.netlet.marketplace.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.netlet.marketplace.model.CatalogueShrinkRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * A catalogue over the limit made smaller on the phone, on the owner's word
 * ("if it's more than 5 MB, the system should compress it to be 5 MB"): every
 * page drawn by the phone's own `PdfRenderer` as a picture on a page of the
 * same size, at a side worked out from what the pages came to
 * ([CatalogueShrinkRules.pageEdge]), and the JPEGs written into a PDF of their
 * own ([CatalogueShrinkRules.writePdf]). Its words can no longer be selected,
 * which the form says. The iPhone and the website first store the pictures
 * alone again, keeping the text; Android has no PDF library that can, so it
 * goes straight to the pages. Null for a file the phone cannot open (an
 * encrypted one among them). [progress] hears each page drawn.
 */
object CatalogueShrink {
    suspend fun shrink(context: Context, bytes: ByteArray, limit: Int, progress: (done: Int, total: Int) -> Unit = { _, _ -> }): ByteArray? =
        withContext(Dispatchers.Default) {
            val file = File.createTempFile("catalogue", ".pdf", context.cacheDir)
            try {
                file.writeBytes(bytes)
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                    PdfRenderer(descriptor).use { renderer -> asPagePictures(renderer, limit, progress) }
                }
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                null
            } finally {
                file.delete()
            }
        }

    private fun asPagePictures(renderer: PdfRenderer, limit: Int, progress: (Int, Int) -> Unit): ByteArray? {
        val total = renderer.pageCount
        if (total <= 0) return null
        val budget = limit * CatalogueShrinkRules.HEADROOM
        var edge = CatalogueShrinkRules.pageEdge(budget, total)
        val tried = mutableSetOf<Int>()
        var best: ByteArray? = null
        repeat(CatalogueShrinkRules.PASSES) {
            if (!tried.add(edge)) return best
            val quality = CatalogueShrinkRules.pageQuality(edge)
            val pages = (0 until total).map { index ->
                progress(index, total)
                renderer.openPage(index).use { page ->
                    val longest = maxOf(page.width, page.height).coerceAtLeast(1)
                    val scale = edge.toFloat() / longest
                    val wide = maxOf(1, Math.round(page.width * scale))
                    val tall = maxOf(1, Math.round(page.height * scale))
                    val picture = Bitmap.createBitmap(wide, tall, Bitmap.Config.ARGB_8888)
                    try {
                        // A page with no background of its own is white on paper, never black in a JPEG.
                        picture.eraseColor(Color.WHITE)
                        page.render(picture, null, Matrix().apply { setScale(scale, scale) }, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        val jpeg = ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
                        CatalogueShrinkRules.JpegPage(page.width.toDouble(), page.height.toDouble(), wide, tall, jpeg)
                    } finally {
                        picture.recycle()
                    }
                }
            }
            progress(total, total)
            val made = CatalogueShrinkRules.writePdf(pages)
            if (best == null || made.size < best!!.size) best = made
            if (made.size <= limit && (made.size >= budget * 0.6 || edge >= CatalogueShrinkRules.MAX_PAGE_EDGE)) return made
            if (made.size > limit && edge <= CatalogueShrinkRules.MIN_PAGE_EDGE) return best
            val next = CatalogueShrinkRules.pageEdge(budget, total, edge, made.size)
            if (made.size <= limit && next <= edge) return made
            edge = next
        }
        return best
    }
}
