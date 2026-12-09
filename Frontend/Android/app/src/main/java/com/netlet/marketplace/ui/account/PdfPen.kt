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
import com.netlet.marketplace.core.Language

/**
 * Lays text down an A4 page at a time, starting a new page when the next block
 * does not fit — the invoice's and the receipt's pen. The phone's own text
 * layout draws every line, so Arabic is shaped and runs right to left, and the
 * words stay words.
 */
class PdfPen(private val pdf: PdfDocument, language: Language) {
    companion object {
        const val PAGE_WIDTH = 595
        const val PAGE_HEIGHT = 842
        const val MARGIN = 40f
        const val NAVY = 0xFF0A285A.toInt()
        const val INK = 0xFF16181D.toInt()
        const val MUTED = 0xFF536B8C.toInt()
        const val LINE = 0xFFDDE3EC.toInt()
        /** The pale band the money's state sits on, the iPhone's receipt's. */
        const val BAND = 0xFFEEF3FA.toInt()
        const val WARNING = 0xFF8C2F22.toInt()
        const val SUCCESS = 0xFF2F5D33.toInt()
    }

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

    /** A label in its own column at the start, and its lines beside it — a receipt's facts. */
    fun fact(label: String, lines: List<String>, labelWidth: Float = 118f) {
        val shown = lines.filter { it.isNotBlank() }.ifEmpty { listOf("—") }
        val labelBlock = layout(label, 9.5f, true, MUTED, labelWidth - 8f, ltr = false)
        val valueWidth = width - labelWidth
        val blocks = shown.mapIndexed { index, line -> layout(line, 10.5f, index == 0, INK, valueWidth, ltr = false) }
        val height = maxOf(labelBlock.height.toFloat(), blocks.sumOf { it.height + 2 }.toFloat())
        room(height)
        val labelX = if (rtl) MARGIN + width - labelWidth + 8f else MARGIN
        val valueX = if (rtl) MARGIN else MARGIN + labelWidth
        canvas.save(); canvas.translate(labelX, y); labelBlock.draw(canvas); canvas.restore()
        var top = y
        blocks.forEach { block ->
            canvas.save(); canvas.translate(valueX, top); block.draw(canvas); canvas.restore()
            top += block.height + 2f
        }
        y += height + 6f
    }

    /** A figure on a pale band the page's width, with a line under it where there is one — how it stands with the money. */
    fun band(label: String, value: String, note: String?) {
        val inner = width - 24f
        val figure = layout(value, 12f, true, NAVY, inner, ltr = false)
        val figureWidth = (0 until figure.lineCount).maxOf { figure.getLineWidth(it) } + 2f
        val words = layout(label, 12f, true, NAVY, (inner - figureWidth - 12f).coerceAtLeast(40f), ltr = false)
        val noteBlock = note?.takeIf { it.isNotBlank() }?.let { layout(it, 9.5f, false, MUTED, inner, ltr = false) }
        val rowHeight = maxOf(words.height, figure.height).toFloat()
        val height = rowHeight + (noteBlock?.let { it.height + 4f } ?: 0f) + 20f
        room(height)
        canvas.drawRoundRect(MARGIN, y, MARGIN + width, y + height, 8f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = BAND; style = Paint.Style.FILL })
        val start = MARGIN + 12f
        val wordsX = if (rtl) start + figureWidth + 12f else start
        val figureX = if (rtl) start else start + inner - figureWidth
        canvas.save(); canvas.translate(wordsX, y + 10f); words.draw(canvas); canvas.restore()
        val single = layout(value, 12f, true, NAVY, figureWidth, ltr = false)
        canvas.save(); canvas.translate(figureX, y + 10f); single.draw(canvas); canvas.restore()
        noteBlock?.let { canvas.save(); canvas.translate(start, y + 10f + rowHeight + 4f); it.draw(canvas); canvas.restore() }
        y += height + 8f
    }

    fun finish() { page?.let(pdf::finishPage) }
}
