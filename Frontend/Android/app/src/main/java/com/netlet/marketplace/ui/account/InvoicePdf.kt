package com.netlet.marketplace.ui.account

import android.graphics.pdf.PdfDocument
import com.netlet.marketplace.app.AppModel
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
    private const val NAVY = PdfPen.NAVY
    private const val INK = PdfPen.INK
    private const val MUTED = PdfPen.MUTED

    fun write(app: AppModel, record: InvoiceRecord, verify: String): ByteArray? = runCatching {
        val pdf = PdfDocument()
        val pen = PdfPen(pdf, app.language)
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
}
