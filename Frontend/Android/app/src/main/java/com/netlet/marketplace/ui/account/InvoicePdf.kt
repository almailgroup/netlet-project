package com.netlet.marketplace.ui.account

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristic
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.model.InvoiceRecord
import com.netlet.marketplace.model.InvoiceWording
import java.io.ByteArrayOutputStream

/**
 * The invoice as a PDF to print, save or send — the iPhone's `InvoicePDF`, the
 * web's print. Drawn with the phone's own text layout, so Arabic is shaped and
 * runs right to left as on the page, and its words stay words: A4 pages,
 * every label in both languages, the check's QR code beside its address.
 */
object InvoicePdf {
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 40f
    private const val NAVY = 0xFF0A285A.toInt()
    private const val INK = 0xFF16181D.toInt()
    private const val MUTED = 0xFF536B8C.toInt()
    private const val LINE = 0xFFDDE3EC.toInt()

    fun write(app: AppModel, record: InvoiceRecord, verify: String): ByteArray? = runCatching {
        val pdf = PdfDocument()
        val pen = Pen(pdf, app.language)
        val doc = record.document
        val language = app.language
        fun t(key: String, vararg params: Pair<String, Any>) = app.tIn(language, key, *params)
        fun other(key: String, vararg params: Pair<String, Any>) = app.tIn(language.other, key, *params)
        fun money(amount: Money) = amount.exact(language)
        fun both(key: String, size: Float, bold: Boolean = true, color: Int = INK, vararg params: Pair<String, Any>) {
            pen.text(t(key, *params), size, bold, color)
            pen.text(other(key, *params), 8f, false, MUTED)
        }

        both(if (doc.isCredit) "invoice.creditNote" else "invoice.title", 20f, color = NAVY)
        pen.text(doc.number, 12f, true, INK, ltr = true)
        pen.gap(8f)
        both("invoice.issued", 9f, color = MUTED)
        pen.text(InvoiceWording.gregorian(doc.issuedAt, language), 11f, false, INK)
        pen.text(InvoiceWording.hijri(doc.issuedAt, language), 11f, false, MUTED)
        pen.gap(6f)
        both("invoice.order", 9f, color = MUTED)
        pen.text(doc.orderReference, 11f, false, INK, ltr = true)
        doc.credits?.let { corrects ->
            pen.gap(6f)
            both("invoice.corrects", 9f, color = MUTED)
            pen.text(corrects.invoiceNumber, 11f, true, NAVY, ltr = true)
            if (app.isWord(corrects.reason)) pen.text(t(corrects.reason), 10f, false, MUTED)
        }
        pen.gap(14f)
        both("invoice.issuer", 9f, color = MUTED)
        pen.text(doc.issuer.name, 12f, true, INK)
        doc.issuer.nameAr?.let { pen.text(it, 11f, false, INK) }
        pen.text(registration(app, doc.issuer.licence, false), 10f, false, MUTED)
        doc.issuer.address?.let { pen.text(it, 10f, false, MUTED) }
        pen.gap(10f)
        both("invoice.buyer", 9f, color = MUTED)
        doc.buyer.name?.let { pen.text(it, 12f, true, INK) }
        doc.buyer.phone?.let { pen.text(it, 10f, false, INK, ltr = true) }
        doc.buyer.email?.let { pen.text(it, 10f, false, INK, ltr = true) }
        doc.buyer.address?.let { pen.text(it, 10f, false, MUTED) }
        doc.sellers.forEach { seller ->
            pen.gap(14f)
            pen.rule()
            both("invoice.soldBy", 9f, color = MUTED)
            pen.text(seller.name, 13f, true, NAVY)
            seller.nameAr?.let { pen.text(it, 11f, false, MUTED) }
            pen.text(registration(app, seller.licence, seller.underPlatformLicence), 10f, false, MUTED)
            pen.gap(6f)
            seller.lines.forEach { line ->
                val details = buildList {
                    line.titleAr?.let(::add)
                    line.variantTitle?.takeIf { it.isNotBlank() && it != "Default" }?.let(::add)
                    line.sku?.let(::add)
                    add("${line.quantity} × ${money(line.unitPrice)}")
                    line.tax?.let { add(t("invoice.lineTax", "rate" to InvoiceWording.rateLabel(it.rate), "amount" to money(it.amount))) }
                }
                pen.row(line.title, money(line.lineTotal), 11f, true)
                details.forEach { pen.text(it, 9f, false, MUTED) }
                pen.gap(4f)
            }
            if (seller.delivery.fils != 0L) pen.row(t("invoice.deliveryBy", "name" to seller.name), money(seller.delivery), 10f, false)
        }
        pen.gap(14f)
        pen.rule()
        pen.row(t("invoice.goods"), money(doc.goods), 11f, false)
        if (doc.delivery.fils != 0L) pen.row(t("invoice.delivery"), money(doc.delivery), 11f, false)
        doc.tax?.takeIf { it.fils != 0L }?.let { pen.row(t("invoice.tax"), money(it), 11f, false) }
        if (doc.discount.fils != 0L) pen.row(t("invoice.discount"), "−" + money(doc.discount), 11f, false)
        pen.row(t(if (doc.isCredit) "invoice.creditTotal" else "invoice.total"), money(doc.total), 14f, true, NAVY)
        pen.text(other(if (doc.isCredit) "invoice.creditTotal" else "invoice.total"), 8f, false, MUTED)
        if (!doc.isCredit) {
            if (doc.paidWith.points.fils != 0L) pen.row(t("invoice.paidPoints"), money(doc.paidWith.points), 10f, false)
            if (doc.paidWith.giftCard.fils != 0L) pen.row(t("invoice.paidGiftCard"), money(doc.paidWith.giftCard), 10f, false)
            pen.row(t(if (doc.paymentMethod == "cod") "invoice.paidCash" else "invoice.paidOther"), money(doc.paidWith.cash), 10f, false)
        }
        if (record.credits.isNotEmpty()) {
            pen.gap(10f)
            both("invoice.correctedBy", 10f)
            record.credits.forEach { pen.row(it.number, "−" + money(it.total), 10f, false) }
        }
        pen.gap(16f)
        pen.rule()
        pen.qr(QrModules.of(verify), 90f)
        both("invoice.verifyHeading", 10f)
        pen.text(t("invoice.verifyHow"), 9f, false, INK)
        pen.text(verify, 8f, false, MUTED, ltr = true)
        pen.text("${t("invoice.verifyCode")} ${record.verifyCode}", 10f, true, INK)
        pen.gap(14f)
        pen.text(t("invoice.footer"), 8f, false, MUTED)
        pen.text(other("invoice.footer"), 8f, false, MUTED)
        pen.finish()
        ByteArrayOutputStream().use { out ->
            pdf.writeTo(out)
            pdf.close()
            out.toByteArray()
        }
    }.getOrNull()

    private fun registration(app: AppModel, licence: String?, underPlatform: Boolean): String = when {
        underPlatform -> app.t("invoice.underPlatformLicence")
        licence != null -> "${app.t("invoice.registration")} $licence"
        else -> app.t("invoice.registrationMissing")
    }

    /** Lays text down a page at a time, starting a new page when the next block does not fit. */
    private class Pen(private val pdf: PdfDocument, language: Language) {
        private val rtl = language.isRightToLeft
        private val width = PAGE_WIDTH - 2 * MARGIN
        private var number = 0
        private var page: PdfDocument.Page? = null
        private var y = MARGIN
        private val canvas: Canvas get() = (page ?: open()).canvas

        private fun open(): PdfDocument.Page {
            number += 1
            val next = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, number).create())
            page = next
            y = MARGIN
            return next
        }

        private fun room(height: Float) {
            if (page == null) open()
            if (y + height > PAGE_HEIGHT - MARGIN) {
                page?.let(pdf::finishPage)
                open()
            }
        }

        private fun paint(size: Float, bold: Boolean, color: Int) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            this.color = color
        }

        private fun layout(words: String, size: Float, bold: Boolean, color: Int, width: Float, ltr: Boolean): StaticLayout {
            val direction: TextDirectionHeuristic = when {
                ltr -> TextDirectionHeuristics.LTR
                rtl -> TextDirectionHeuristics.FIRSTSTRONG_RTL
                else -> TextDirectionHeuristics.FIRSTSTRONG_LTR
            }
            // A run kept left to right sits on the page's side all the same.
            val alignment = if (ltr && rtl) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL
            return StaticLayout.Builder.obtain(words, 0, words.length, paint(size, bold, color), width.toInt().coerceAtLeast(1))
                .setAlignment(alignment).setTextDirection(direction).build()
        }

        fun text(words: String, size: Float, bold: Boolean, color: Int, ltr: Boolean = false) {
            if (words.isBlank()) return
            val block = layout(words, size, bold, color, width, ltr)
            room(block.height.toFloat())
            canvas.save()
            canvas.translate(MARGIN, y)
            block.draw(canvas)
            canvas.restore()
            y += block.height + 2f
        }

        /** A label at the start and its figure at the end, on one line where they fit. */
        fun row(label: String, value: String, size: Float, bold: Boolean, color: Int = INK) {
            val figure = layout(value, size, bold, color, width, ltr = false)
            val figureWidth = (0 until figure.lineCount).maxOf { figure.getLineWidth(it) } + 2f
            val words = layout(label, size, bold, color, (width - figureWidth - 12f).coerceAtLeast(40f), ltr = false)
            val height = maxOf(words.height, figure.height).toFloat()
            room(height)
            val wordsX = if (rtl) MARGIN + figureWidth + 12f else MARGIN
            val figureX = if (rtl) MARGIN else MARGIN + width - figureWidth
            canvas.save(); canvas.translate(wordsX, y); words.draw(canvas); canvas.restore()
            val single = layout(value, size, bold, color, figureWidth, ltr = false)
            canvas.save(); canvas.translate(figureX, y); single.draw(canvas); canvas.restore()
            y += height + 4f
        }

        fun gap(height: Float) { y += height }

        fun rule() {
            room(8f)
            canvas.drawLine(MARGIN, y, MARGIN + width, y, Paint().apply { color = LINE; strokeWidth = 0.8f })
            y += 8f
        }

        fun qr(modules: Array<BooleanArray>, size: Float) {
            if (modules.isEmpty()) return
            room(size + 6f)
            val cell = size / modules.size
            val left = if (rtl) MARGIN + width - size else MARGIN
            val dark = Paint().apply { color = Color.BLACK; style = Paint.Style.FILL }
            modules.forEachIndexed { row, line ->
                line.forEachIndexed { column, on ->
                    if (on) canvas.drawRect(left + column * cell, y + row * cell, left + (column + 1) * cell + 0.2f, y + (row + 1) * cell + 0.2f, dark)
                }
            }
            y += size + 6f
        }

        fun finish() { page?.let(pdf::finishPage) }
    }
}
