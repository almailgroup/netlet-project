package com.netlet.marketplace.model

import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Money
import kotlinx.serialization.Serializable
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.chrono.HijrahChronology
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** An invoice or credit note issued on an order (`documentsForShopperOrder`, on `orders.get`). */
@Serializable
data class OrderDocument(val number: String, val kind: String, val total: Money, val issuedAt: String) {
    val isCredit: Boolean get() = kind == "credit_note"
}

/** One issued document as frozen (`InvoiceDocument`): the page draws only this, never today's store details. */
@Serializable
data class InvoiceDocument(
    val kind: String,
    val number: String,
    val issuedAt: String,
    val orderReference: String,
    val currency: String = "KWD",
    val issuer: Issuer,
    val buyer: Buyer,
    val sellers: List<Seller> = emptyList(),
    val goods: Money,
    val delivery: Money,
    val discount: Money,
    /** Tax added at checkout on the taxed goods (0087); none on a document without it. */
    val tax: Money? = null,
    val total: Money,
    val paidWith: PaidWith,
    val paymentMethod: String? = null,
    val credits: Corrects? = null,
) {
    val isCredit: Boolean get() = kind == "credit_note"

    @Serializable data class Issuer(val name: String, val nameAr: String? = null, val licence: String? = null, val address: String? = null)
    /** Email is null for an account made with a phone alone. */
    @Serializable data class Buyer(val name: String? = null, val phone: String? = null, val email: String? = null, val address: String? = null)
    @Serializable data class Line(
        val title: String,
        val titleAr: String? = null,
        val variantTitle: String? = null,
        val sku: String? = null,
        val quantity: Int,
        val unitPrice: Money,
        val lineTotal: Money,
        val tax: LineTax? = null,
    )
    @Serializable data class LineTax(val rate: String, val amount: Money)
    @Serializable data class Seller(
        val vendorId: Int? = null,
        val name: String,
        val nameAr: String? = null,
        val licence: String? = null,
        val underPlatformLicence: Boolean = false,
        val lines: List<Line> = emptyList(),
        val delivery: Money,
    )
    @Serializable data class PaidWith(val points: Money, val giftCard: Money, val cash: Money)
    @Serializable data class Corrects(val invoiceNumber: String, val reason: String)
}

/** One document opened (`invoices.get`): the document, the credit notes correcting it, and the code anybody holding the paper checks it with. */
@Serializable
data class InvoiceRecord(val document: InvoiceDocument, val credits: List<OrderDocument> = emptyList(), val verifyCode: String)

/** What `invoices.verify` answers: only what the paper shows beside the code. */
@Serializable
data class VerifiedDocument(
    val number: String,
    val kind: String,
    val issuedAt: String,
    val total: Money,
    val currency: String = "KWD",
    val issuerName: String,
    val issuerLicence: String? = null,
    val sellers: List<String> = emptyList(),
    val corrected: Boolean = false,
)

/** One row of NetLet's invoices list (`invoices.list`). */
@Serializable
data class InvoiceListRow(val number: String, val kind: String, val total: Money, val issuedAt: String, val orderReference: String) {
    val isCredit: Boolean get() = kind == "credit_note"
}

@Serializable
data class InvoicePage(val rows: List<InvoiceListRow> = emptyList(), val total: Int = 0, val page: Int = 1, val pageSize: Int = 50)

/** The invoice's dates, number shape and check address — the web's `gregorianDate`, `hijriDate` and verification block. */
object InvoiceWording {
    private fun locale(language: Language) = Locale.forLanguageTag(if (language.isRightToLeft) "ar-KW-u-nu-latn" else "en-GB")
    private fun kuwait(iso: String) = OffsetDateTime.parse(iso).withOffsetSameInstant(ZoneOffset.ofHours(3)).toLocalDate()

    /** The day issued in the Gregorian calendar, on Kuwait's clock. */
    fun gregorian(iso: String, language: Language): String = runCatching {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale(language)).format(kuwait(iso))
    }.getOrElse { iso.take(10) }

    /** The same day in Umm al-Qura, the calendar Kuwait keeps its own dates in (Java's Hijrah chronology is Umm al-Qura). */
    fun hijri(iso: String, language: Language): String = runCatching {
        val day = HijrahChronology.INSTANCE.date(kuwait(iso))
        DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale(language)).withChronology(HijrahChronology.INSTANCE).format(day)
            .map { if (it in '٠'..'٩') '0' + (it - '٠') else it }.joinToString("")
    }.getOrElse { "" }

    private val NUMBER = Regex("^(INV|CRN)-\\d{4}-\\d{6,9}$")

    /** `INV-2026-000042` or `CRN-…`, and nothing longer — the router's shape. */
    fun isNumber(text: String): Boolean = NUMBER.matches(text)

    /** The public page anybody holding the paper checks it on. */
    fun verifyUrl(base: String, number: String, code: String): String =
        base.trimEnd('/') + "/invoices/verify/" + number + "?code=" + java.net.URLEncoder.encode(code, "UTF-8")

    /** A tax rate as the invoice says it, the iPhone's `TaxWording.rateLabel`: "5.00" reads "5%", "2.50" "2.5%", nothing readable "0%". */
    fun rateLabel(rate: String): String {
        val number = rate.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 } ?: return "0%"
        val exact = Math.round(number * 100) / 100.0
        if (exact == Math.rint(exact)) return "${exact.toLong()}%"
        return String.format(Locale.ROOT, "%.2f", exact).trimEnd('0') + "%"
    }
}
