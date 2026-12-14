package com.netlet.marketplace.ui.account

import com.netlet.marketplace.ui.components.ChevronGlyph
import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.netlet.marketplace.BuildConfig
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.model.InvoiceDocument
import com.netlet.marketplace.model.InvoiceRecord
import com.netlet.marketplace.model.InvoiceWording
import com.netlet.marketplace.model.OrderDocument
import com.netlet.marketplace.model.VerifiedDocument
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.net.InvoiceApi
import com.netlet.marketplace.ui.BackChevron
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.TAB_BAR_ROOM
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.components.shareBytes
import com.netlet.marketplace.ui.components.shareFile
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * One invoice or credit note as it was issued — the web's `/invoices/<number>`
 * and the iPhone's `InvoiceView`. Both languages on every label, whatever the
 * app is in, the date in the Gregorian and the Hijri calendars, and the code
 * anybody holding the paper checks it with. Drawn only from the frozen
 * document, never today's store details; white paper on the page.
 */
@Composable
fun InvoiceScreen(go: Go, number: String) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember(number) { mutableStateOf<LoadState<InvoiceRecord>>(LoadState.Loading) }
    val signedIn = app.session.user != null
    suspend fun load() {
        state = try {
            LoadState.Loaded(app.client.call(InvoiceApi.get, InvoiceApi.Number(number)))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (state is LoadState.Loaded) state else LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(number, signedIn) { if (signedIn) load() }
    Column(
        Modifier.fillMaxSize().background(Brand.ground).verticalScroll(rememberScrollState()).statusBarsPadding()
            .padding(start = 16.dp, end = 16.dp, bottom = TAB_BAR_ROOM),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            BackChevron { go.back() }
            Spacer(Modifier.width(12.dp))
            Text(app.t("invoice.title"), style = inter(20.sp, 700, Brand.ink), modifier = Modifier.weight(1f).semantics { heading() })
        }
        val current = state
        when {
            !signedIn -> Text(app.t("invoice.signIn"), style = inter(15.sp, 400, Brand.body))
            current is LoadState.Failed && (current.error as? ApiError.Server)?.code.let { it == "NOT_FOUND" || it == "BAD_REQUEST" } ->
                Text(app.t("invoice.notFound"), style = inter(15.sp, 400, Brand.body))
            current is LoadState.Loaded -> {
                val record = current.data
                val verify = InvoiceWording.verifyUrl(BuildConfig.API_BASE_URL, record.document.number, record.verifyCode)
                // The invoice is paper, white whatever the app is in: its words are the document's.
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White)
                        .border(1.dp, Brand.cardLine, RoundedCornerShape(16.dp)).padding(16.dp),
                ) { InvoicePaper(record, app.language, verify) { go.invoice(it) } }
                InvoiceChecks(context, record, verify, go)
            }
            current is LoadState.Failed -> LoadFailed(current.error) { scope.launch { load() } }
            else -> Skeleton(Modifier.fillMaxWidth().height(420.dp))
        }
    }
}

/** What the page says about the paper outside it: the check, the PDF and the data, for whoever is handed it next. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InvoiceChecks(context: Context, record: InvoiceRecord, verify: String, go: Go) {
    val app = LocalApp.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlineButton(app.t("invoice.verifyHeading")) { go.verifyInvoice(record.document.number, record.verifyCode) }
        OutlineButton(app.t("invoice.print")) {
            val made = InvoicePdf.write(app, record, verify)
            if (made == null || !shareBytes(context, app.t("invoice.print"), "${record.document.number}.pdf", "application/pdf", made)) app.toast(app.t("admin.saveFailed"))
        }
        OutlineButton(app.t("invoice.downloadData")) {
            if (!shareFile(context, app.t("invoice.downloadData"), "${record.document.number}.json", "application/json", InvoiceData.json(record, verify))) {
                app.toast(app.t("admin.saveFailed"))
            }
        }
    }
}

/** A label in the page's language with the other language under it: an invoice goes to an accountant as often as to the shopper. */
@Composable
private fun Both(key: String, language: Language, size: Int = 13, weight: Int = 600, color: Color = Paper.ink, vararg params: Pair<String, Any>) {
    val app = LocalApp.current
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(app.tIn(language, key, *params), style = inter(size.sp, weight, color))
        Text(app.tIn(language.other, key, *params), style = inter(10.sp, 400, Paper.muted))
    }
}

/** The document itself, laid out as the web prints it. */
@Composable
fun InvoicePaper(record: InvoiceRecord, language: Language, verify: String, open: (String) -> Unit) {
    val app = LocalApp.current
    val doc = record.document
    fun money(amount: Money) = amount.exact(language)
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Both(if (doc.isCredit) "invoice.creditNote" else "invoice.title", language, size = 22, weight = 800, color = Paper.navy)
            Text(ltr(doc.number), style = inter(15.sp, 600, Paper.ink).copy(fontFamily = FontFamily.Monospace))
            Fact("invoice.issued", language) {
                Text(InvoiceWording.gregorian(doc.issuedAt, language), style = inter(14.sp, 400, Paper.ink))
                Text(InvoiceWording.hijri(doc.issuedAt, language), style = inter(14.sp, 400, Paper.muted))
            }
            Fact("invoice.order", language) { Text(ltr(doc.orderReference), style = inter(14.sp, 400, Paper.ink).copy(fontFamily = FontFamily.Monospace)) }
            doc.credits?.let { corrects ->
                Fact("invoice.corrects", language) {
                    Text(
                        ltr(corrects.invoiceNumber), style = inter(14.sp, 600, Paper.navy),
                        modifier = Modifier.heightIn(min = 36.dp).clickable { open(corrects.invoiceNumber) }.semantics { role = Role.Button },
                    )
                    if (app.isWord(corrects.reason)) Text(app.tIn(language, corrects.reason), style = inter(13.sp, 400, Paper.muted))
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Both("invoice.issuer", language, size = 12, color = Paper.muted)
            Text(doc.issuer.name, style = inter(15.sp, 700, Paper.ink))
            doc.issuer.nameAr?.let { Text(it, style = inter(14.sp, 400, Paper.ink)) }
            Registration(doc.issuer.licence, underPlatform = false, language)
            doc.issuer.address?.let { Text(it, style = inter(13.sp, 400, Paper.body)) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Both("invoice.buyer", language, size = 12, color = Paper.muted)
            doc.buyer.name?.let { Text(it, style = inter(15.sp, 700, Paper.ink)) }
            doc.buyer.phone?.let { Text(ltr(it), style = inter(13.sp, 400, Paper.ink)) }
            doc.buyer.email?.let { Text(ltr(it), style = inter(13.sp, 400, Paper.ink)) }
            doc.buyer.address?.let { Text(it, style = inter(13.sp, 400, Paper.body)) }
        }
        doc.sellers.forEach { seller -> SellerBlock(seller, language) }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Line("invoice.goods", money(doc.goods), language)
            if (doc.delivery.fils != 0L) Line("invoice.delivery", money(doc.delivery), language)
            // Tax added at checkout (0087), before the discount, as the till adds it.
            doc.tax?.takeIf { it.fils != 0L }?.let { Line("invoice.tax", money(it), language) }
            if (doc.discount.fils != 0L) Line("invoice.discount", "−" + money(doc.discount), language)
            HorizontalDivider(color = Paper.cardLine)
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) { Both(if (doc.isCredit) "invoice.creditTotal" else "invoice.total", language, size = 16, weight = 700) }
                Text(money(doc.total), style = inter(18.sp, 800, Paper.navy))
            }
            if (!doc.isCredit) {
                if (doc.paidWith.points.fils != 0L) Line("invoice.paidPoints", money(doc.paidWith.points), language)
                if (doc.paidWith.giftCard.fils != 0L) Line("invoice.paidGiftCard", money(doc.paidWith.giftCard), language)
                Line(if (doc.paymentMethod == "cod") "invoice.paidCash" else "invoice.paidOther", money(doc.paidWith.cash), language)
            }
        }
        if (record.credits.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Both("invoice.correctedBy", language)
                record.credits.forEach { credit ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            ltr(credit.number), style = inter(14.sp, 600, Paper.navy),
                            modifier = Modifier.clickable { open(credit.number) }.semantics { role = Role.Button },
                        )
                        Spacer(Modifier.weight(1f))
                        Text(InvoiceWording.gregorian(credit.issuedAt, language) + " · −" + money(credit.total), style = inter(12.sp, 400, Paper.muted))
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
            QrCode(verify, Modifier.size(96.dp).semantics { contentDescription = app.tIn(language, "invoice.verifyQrAlt") })
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Both("invoice.verifyHeading", language)
                Text(app.tIn(language, "invoice.verifyHow"), style = inter(12.sp, 400, Paper.body))
                Text(ltr(verify), style = inter(11.sp, 400, Paper.muted).copy(fontFamily = FontFamily.Monospace))
                Text("${app.tIn(language, "invoice.verifyCode")} ${ltr(record.verifyCode)}", style = inter(12.sp, 700, Paper.ink))
            }
        }
        HorizontalDivider(color = Paper.cardLine)
        Both("invoice.footer", language, size = 11, weight = 400, color = Paper.muted)
    }
}

/** One seller's part of the document: who they are, under which registration, their lines and their delivery. */
@Composable
private fun SellerBlock(seller: InvoiceDocument.Seller, language: Language) {
    fun money(amount: Money) = amount.exact(language)
    Column(
        Modifier.fillMaxWidth().border(1.dp, Paper.cardLine, RoundedCornerShape(12.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Both("invoice.soldBy", language, size = 12, color = Paper.muted)
        Text(seller.name, style = inter(16.sp, 700, Paper.navy))
        seller.nameAr?.let { Text(it, style = inter(14.sp, 400, Paper.body)) }
        Registration(seller.licence, seller.underPlatformLicence, language)
        Row(Modifier.padding(top = 4.dp)) {
            Column(Modifier.weight(1f)) { Both("invoice.item", language, size = 11, color = Paper.muted) }
            Column { Both("invoice.lineTotal", language, size = 11, color = Paper.muted) }
        }
        HorizontalDivider(color = Paper.cardLine)
        seller.lines.forEach { line ->
            Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(line.title, style = inter(14.sp, 600, Paper.ink))
                    line.titleAr?.let { Text(it, style = inter(13.sp, 400, Paper.body)) }
                    line.variantTitle?.takeIf { it.isNotBlank() && it != "Default" }?.let { Text(it, style = inter(12.sp, 400, Paper.muted)) }
                    line.sku?.let { Text(ltr(it), style = inter(11.sp, 400, Paper.muted).copy(fontFamily = FontFamily.Monospace)) }
                    Text("${line.quantity} × ${money(line.unitPrice)}", style = inter(12.sp, 400, Paper.muted))
                    line.tax?.let { tax ->
                        Both("invoice.lineTax", language, size = 12, color = Paper.muted, params = *arrayOf("rate" to InvoiceWording.rateLabel(tax.rate), "amount" to money(tax.amount)))
                    }
                }
                Text(money(line.lineTotal), style = inter(14.sp, 600, Paper.ink))
            }
            HorizontalDivider(color = Paper.cardLine)
        }
        if (seller.delivery.fils != 0L) {
            Row(Modifier.padding(vertical = 6.dp)) {
                Column(Modifier.weight(1f)) { Both("invoice.deliveryBy", language, size = 13, weight = 400, params = *arrayOf("name" to seller.name)) }
                Text(money(seller.delivery), style = inter(14.sp, 600, Paper.ink))
            }
        }
    }
}

@Composable
private fun Registration(licence: String?, underPlatform: Boolean, language: Language) {
    val app = LocalApp.current
    when {
        underPlatform -> Both("invoice.underPlatformLicence", language, size = 12, weight = 400, color = Paper.body)
        licence != null -> Text("${app.tIn(language, "invoice.registration")} ${ltr(licence)}", style = inter(12.sp, 400, Paper.body))
        else -> Both("invoice.registrationMissing", language, size = 12, weight = 400, color = Paper.muted)
    }
}

@Composable
private fun Fact(key: String, language: Language, value: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Both(key, language, size = 11, color = Paper.muted)
        value()
    }
}

@Composable
private fun Line(key: String, value: String, language: Language) {
    Row(verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) { Both(key, language, size = 13, weight = 400, color = Paper.body) }
        Text(value, style = inter(14.sp, 400, Paper.ink))
    }
}

/** A run that reads left to right in either language: a number, a code, an address. */
private fun ltr(text: String) = "⁦$text⁩"

/** The check address as a QR code, drawn module by module so it stays sharp at any size. */
@Composable
fun QrCode(text: String, modifier: Modifier) {
    val modules = remember(text) { QrModules.of(text) }
    Canvas(modifier.background(Color.White)) {
        val count = modules.size
        if (count == 0) return@Canvas
        val cell = size.minDimension / count
        for (y in 0 until count) for (x in 0 until count) {
            if (modules[y][x]) drawRect(Color.Black, Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
        }
    }
}

/** A QR code's dark and light modules, with a quiet zone of one module (zxing's encoder). */
object QrModules {
    fun of(text: String): Array<BooleanArray> = runCatching {
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 1, EncodeHintType.CHARACTER_SET to "UTF-8"))
        Array(matrix.height) { y -> BooleanArray(matrix.width) { x -> matrix.get(x, y) } }
    }.getOrElse { emptyArray() }
}

/** The document as data, the web's "Download as data (JSON)": the frozen document with its check beside it, amounts as the API writes them. */
object InvoiceData {
    private val pretty = kotlinx.serialization.json.Json { prettyPrint = true }

    fun json(record: InvoiceRecord, verify: String): String {
        val doc = record.document
        fun text(value: String?) = value?.let(::JsonPrimitive) ?: JsonNull
        val sellers = buildJsonArray {
            doc.sellers.forEach { seller ->
                add(buildJsonObject {
                    put("delivery", seller.delivery.amount)
                    put("licence", text(seller.licence))
                    put("lines", buildJsonArray {
                        seller.lines.forEach { line ->
                            add(buildJsonObject {
                                put("lineTotal", line.lineTotal.amount)
                                put("quantity", line.quantity)
                                put("sku", text(line.sku))
                                put("title", line.title)
                                put("titleAr", text(line.titleAr))
                                put("unitPrice", line.unitPrice.amount)
                                put("variantTitle", text(line.variantTitle))
                            })
                        }
                    })
                    put("name", seller.name)
                    put("nameAr", text(seller.nameAr))
                    put("underPlatformLicence", seller.underPlatformLicence)
                    put("vendorId", seller.vendorId?.let(::JsonPrimitive) ?: JsonNull)
                })
            }
        }
        val document: JsonObject = buildJsonObject {
            put("buyer", buildJsonObject {
                put("address", text(doc.buyer.address)); put("email", text(doc.buyer.email))
                put("name", text(doc.buyer.name)); put("phone", text(doc.buyer.phone))
            })
            put("credits", doc.credits?.let { buildJsonObject { put("invoiceNumber", it.invoiceNumber); put("reason", it.reason) } } ?: JsonNull)
            put("currency", doc.currency)
            put("delivery", doc.delivery.amount)
            put("discount", doc.discount.amount)
            put("goods", doc.goods.amount)
            put("issuedAt", doc.issuedAt)
            put("issuer", buildJsonObject {
                put("address", text(doc.issuer.address)); put("licence", text(doc.issuer.licence))
                put("name", doc.issuer.name); put("nameAr", text(doc.issuer.nameAr))
            })
            put("kind", doc.kind)
            put("number", doc.number)
            put("orderReference", doc.orderReference)
            put("paidWith", buildJsonObject {
                put("cash", doc.paidWith.cash.amount); put("giftCard", doc.paidWith.giftCard.amount); put("points", doc.paidWith.points.amount)
            })
            put("paymentMethod", text(doc.paymentMethod))
            put("sellers", sellers)
            put("total", doc.total.amount)
            put("verification", buildJsonObject { put("code", record.verifyCode); put("url", verify) })
            put("version", 1)
        }
        return pretty.encodeToString(JsonObject.serializer(), document)
    }
}

/** The order's invoice and any credit notes, each opening itself — drawn once the money has been collected. */
@Composable
fun OrderDocumentsList(documents: List<OrderDocument>, open: (String) -> Unit) {
    val app = LocalApp.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brand.surface)
            .border(1.dp, Brand.cardLine, RoundedCornerShape(18.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            app.t(if (documents.any { it.isCredit }) "orders.invoiceAndCredit" else "invoice.title"),
            style = inter(16.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() },
        )
        documents.forEach { document ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable { open(document.number) }.semantics { role = Role.Button },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    app.t(if (document.isCredit) "invoice.creditNoteNumber" else "invoice.invoiceNumber", "number" to ltr(document.number)),
                    style = inter(14.sp, 600, Brand.navy), modifier = Modifier.weight(1f),
                )
                ChevronGlyph(12.dp, Brand.muted)
            }
        }
    }
}

/**
 * Is a printed document genuine? The web's `/invoices/verify/<number>` and the
 * iPhone's `InvoiceVerifyView`: public, because whoever holds the paper is
 * rarely the shopper, and it shows only what the paper already shows.
 */
@Composable
fun InvoiceVerifyScreen(go: Go, number: String, code: String) {
    val app = LocalApp.current
    var state by remember(number, code) { mutableStateOf<LoadState<VerifiedDocument?>>(LoadState.Loading) }
    LaunchedEffect(number, code) {
        state = if (!InvoiceWording.isNumber(number) || code.isEmpty() || code.length > 16) LoadState.Loaded(null) else try {
            LoadState.Loaded(app.client.call(InvoiceApi.verify, InvoiceApi.Verify(number, code)))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            LoadState.Failed(failure.asApiError())
        }
    }
    Column(
        Modifier.fillMaxSize().background(Brand.ground).verticalScroll(rememberScrollState()).statusBarsPadding()
            .padding(start = 16.dp, end = 16.dp, bottom = TAB_BAR_ROOM),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            BackChevron { go.back() }
            Spacer(Modifier.width(12.dp))
            Text(app.t("invoice.verifyHeading"), style = inter(20.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
        }
        when (val current = state) {
            is LoadState.Loaded -> {
                val found = current.data
                if (found == null) Text("✕ " + app.t("invoice.verifyNo"), style = inter(15.sp, 600, Brand.danger))
                else Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brand.surface)
                        .border(1.dp, Brand.cardLine, RoundedCornerShape(18.dp)).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("✓ " + app.t(if (found.kind == "credit_note") "invoice.verifyYesCredit" else "invoice.verifyYes"), style = inter(15.sp, 700, Brand.success))
                    VerifiedFact(app.t("invoice.number"), ltr(found.number))
                    VerifiedFact(app.t("invoice.issued"), InvoiceWording.gregorian(found.issuedAt, app.language) + " · " + InvoiceWording.hijri(found.issuedAt, app.language))
                    VerifiedFact(app.t(if (found.kind == "credit_note") "invoice.creditTotal" else "invoice.total"), found.total.exact(app.language))
                    VerifiedFact(app.t("invoice.issuer"), listOfNotNull(found.issuerName, found.issuerLicence).joinToString(" · "))
                    VerifiedFact(app.t("invoice.soldBy"), found.sellers.joinToString("\n"))
                    if (found.corrected) Text(app.t("invoice.verifyCorrected"), style = inter(14.sp, 400, Brand.body))
                }
            }
            // A failed check is never said as genuine: it reads as not checked.
            is LoadState.Failed -> Text("✕ " + app.t("invoice.verifyNo"), style = inter(15.sp, 600, Brand.danger))
            else -> Text(app.t("invoice.verifyChecking"), style = inter(15.sp, 400, Brand.muted))
        }
    }
}

@Composable
private fun VerifiedFact(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = inter(12.sp, 600, Brand.muted))
        Text(value, style = inter(15.sp, 400, Brand.ink))
    }
}

/**
 * The invoice is paper, white in the dark too (the iPhone's invoice is
 * pinned to light): its inks are the light ones whatever the app is drawn in.
 */
private object Paper {
    val ink = Color(0xFF1F2229)
    val body = Color(0xFF404553)
    val muted = Color(0xFF536B8C)
    val navy = Color(0xFF0A285A)
    val cardLine = Color(0xFFE6E9EF)
}
