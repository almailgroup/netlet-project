package com.netlet.marketplace.ui.account

import android.graphics.pdf.PdfDocument
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.model.InvoiceWording
import com.netlet.marketplace.model.OrderDetail
import com.netlet.marketplace.model.ReceiptRules
import java.io.ByteArrayOutputStream
import java.time.Instant

/**
 * An opened order's receipt — the web's `OrderReceipt` and the iPhone's
 * `ReceiptWords` and `ReceiptPage`: the order's number, when it was placed,
 * where it is, how it is paid, where it goes, each item with its store,
 * quantity, price and code, the till's sum (`ReceiptRules.rows`) and how it
 * stands with the money, in the page's language. Every figure is the one the
 * order froze; nothing is recomputed.
 */
object OrderReceiptPdf {
    /** The receipt's words, made apart from the drawing so a test can read them without a PDF writer. */
    data class Words(
        val title: String,
        val reference: String,
        val facts: List<Pair<String, List<String>>>,
        val itemsHeading: String,
        val items: List<Item>,
        val sums: List<Sum>,
        val dueLabel: String,
        val dueAmount: String,
        val dueNote: String?,
        val footer: List<String>,
        val fileName: String,
    ) {
        data class Item(val title: String, val lines: List<String>, val amount: String, val note: String?, val warning: Boolean, val muted: Boolean)
        data class Sum(val label: String, val amount: String, val strong: Boolean)
    }

    fun words(app: AppModel, detail: OrderDetail, now: Instant = Instant.now()): Words {
        val language = app.language
        val order = detail.order
        fun t(key: String, vararg params: Pair<String, Any>) = app.tIn(language, key, *params)
        fun money(value: Money) = value.formatted(language)
        val governorate = order.deliveryZoneId?.let { id -> app.reference.kuwait.governorates.firstOrNull { it.id == id }?.label(language) }
        val deliverTo = listOfNotNull(
            listOfNotNull(order.contactName?.takeIf { it.isNotBlank() }?.let { "\u2068$it\u2069" }, order.contactPhone?.takeIf { it.isNotBlank() }?.let(::displayNumber)).joinToString(" · ").takeIf { it.isNotBlank() },
            order.addressLine?.takeIf { it.isNotBlank() },
            governorate,
            order.addressNotes?.takeIf { it.isNotBlank() },
        )
        val items = detail.lines.map { line ->
            val cancelled = line.fulfilment == "cancelled"
            val returned = line.fulfilment == "returned"
            val coded = line.discountCode != null && (line.discountAmount?.fils ?: 0) > 0
            val note = when {
                cancelled -> t("receipt.lineCancelled")
                returned -> t("receipt.lineReturned")
                coded -> t("orders.lineCode", "code" to (line.discountCode ?: ""), "amount" to money(line.discountAmount ?: Money(0)))
                else -> null
            }
            Words.Item(
                title = line.productTitle,
                lines = listOfNotNull(
                    line.variantLabel,
                    line.vendorName?.let { t("receipt.soldBy", "store" to it) },
                    t("orders.quantityAndPrice", "quantity" to line.quantity, "price" to money(line.unitPrice)),
                ),
                amount = money(line.lineTotal),
                note = note,
                warning = cancelled || returned,
                muted = cancelled,
            )
        }
        val sums = ReceiptRules.rows(order.receiptFigures, detail.tax).map { row ->
            val params = if (row.kind == ReceiptRules.RowKind.TAX) mapOf("rate" to InvoiceWording.rateLabel(row.params["rate"] ?: "0")) else row.params
            val amount = if (row.free) t("receipt.free") else (if (row.minus) "−" else "") + money(row.amount)
            Words.Sum(t(rowWord(row.kind), *params.map { it.key to it.value }.toTypedArray()), amount, row.strong)
        }
        val due: Triple<String, String, String?> = when (val payment = ReceiptRules.payment(order.status, order.paymentMethod, order.grandTotal, detail.owedNow ?: order.grandTotal)) {
            ReceiptRules.Payment.Paid -> Triple(t("receipt.paid"), money(order.grandTotal), null)
            ReceiptRules.Payment.PaidOnline -> Triple(t("receipt.paidOnline"), money(order.grandTotal), null)
            ReceiptRules.Payment.Refunded -> Triple(t("receipt.refunded"), money(order.grandTotal), null)
            ReceiptRules.Payment.Cancelled -> Triple(t("receipt.cancelled"), money(Money(0)), null)
            ReceiptRules.Payment.NothingDue -> Triple(t("receipt.nothingDue"), money(Money(0)), null)
            is ReceiptRules.Payment.OnDelivery -> Triple(t("receipt.toPay"), money(payment.amount), if (payment.reduced) t("receipt.reduced") else null)
        }
        return Words(
            title = t("receipt.title"),
            reference = order.reference,
            facts = listOf(
                t("receipt.placed") to listOf(shopDateTime(order.placedAt, language)),
                t("receipt.status") to listOf(progressWords(app, detail.progress)),
                t("receipt.payment") to listOf(t(methodWord(ReceiptRules.method(order.paymentMethod)))),
                t("receipt.deliverTo") to deliverTo.ifEmpty { listOf("—") },
            ),
            itemsHeading = t("receipt.items", "count" to detail.lines.size),
            items = items,
            sums = sums,
            dueLabel = due.first,
            dueAmount = due.second,
            dueNote = due.third,
            footer = listOf(t("receipt.thanks"), t("receipt.generated", "date" to shopDateTime(now.toString(), language)), "netlet.net"),
            fileName = ReceiptRules.fileName(order.reference),
        )
    }

    fun rowWord(kind: ReceiptRules.RowKind): String = when (kind) {
        ReceiptRules.RowKind.SUBTOTAL -> "receipt.subtotal"
        ReceiptRules.RowKind.DELIVERY -> "receipt.delivery"
        ReceiptRules.RowKind.TAX -> "receipt.tax"
        ReceiptRules.RowKind.DISCOUNT -> "receipt.discount"
        ReceiptRules.RowKind.POINTS -> "receipt.points"
        ReceiptRules.RowKind.GIFT_CARD -> "receipt.giftCard"
        ReceiptRules.RowKind.TOTAL -> "receipt.total"
    }

    fun methodWord(method: ReceiptRules.Method): String = when (method) {
        ReceiptRules.Method.COD -> "receipt.methodCod"
        ReceiptRules.Method.KNET -> "receipt.methodKnet"
        ReceiptRules.Method.CARD -> "receipt.methodCard"
        ReceiptRules.Method.APPLE_PAY -> "receipt.methodApplePay"
    }

    /** The receipt as a PDF, A4 pages drawn by the phone's own text layout; null if the phone could not make one. */
    fun write(words: Words, language: Language): ByteArray? = runCatching {
        val pdf = PdfDocument()
        val pen = PdfPen(pdf, language)
        pen.text("NetLet", 20f, true, PdfPen.NAVY)
        pen.text(words.title, 15f, true, PdfPen.NAVY)
        pen.text(words.reference, 10f, true, PdfPen.MUTED, ltr = true)
        pen.gap(6f)
        pen.rule()
        pen.gap(4f)
        words.facts.forEach { (label, lines) -> pen.fact(label, lines) }
        pen.gap(4f)
        pen.rule()
        pen.gap(2f)
        pen.text(words.itemsHeading, 12f, true, PdfPen.NAVY)
        pen.gap(6f)
        words.items.forEach { item ->
            pen.row(item.title, item.amount, 10.5f, true, if (item.muted) PdfPen.MUTED else PdfPen.INK)
            item.lines.forEach { pen.text(it, 9.5f, false, PdfPen.MUTED) }
            item.note?.let { pen.text(it, 9.5f, true, if (item.warning) PdfPen.WARNING else PdfPen.SUCCESS) }
            pen.gap(8f)
        }
        pen.rule()
        pen.gap(2f)
        words.sums.forEach { sum ->
            if (sum.strong) {
                pen.rule()
                pen.row(sum.label, sum.amount, 13f, true, PdfPen.NAVY)
            } else {
                pen.row(sum.label, sum.amount, 10.5f, false)
            }
        }
        pen.gap(10f)
        pen.band(words.dueLabel, words.dueAmount, words.dueNote)
        pen.gap(10f)
        words.footer.forEachIndexed { index, line -> pen.text(line, if (index == 0) 10.5f else 8.5f, index == 0, if (index == 0) PdfPen.INK else PdfPen.MUTED, ltr = index == words.footer.lastIndex) }
        pen.finish()
        ByteArrayOutputStream().use { out ->
            pdf.writeTo(out)
            pdf.close()
            out.toByteArray()
        }
    }.getOrNull()
}
