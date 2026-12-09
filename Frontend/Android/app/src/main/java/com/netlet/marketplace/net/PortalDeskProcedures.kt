package com.netlet.marketplace.net

import com.netlet.marketplace.model.BankFiles
import com.netlet.marketplace.model.CartInterestPage
import com.netlet.marketplace.model.MadeFile
import com.netlet.marketplace.model.MintedCard
import com.netlet.marketplace.model.Vouchers
import com.netlet.marketplace.model.MarkedSent
import com.netlet.marketplace.model.PayoutBatch
import com.netlet.marketplace.model.PayoutDue
import com.netlet.marketplace.model.PayoutFileContent
import com.netlet.marketplace.model.PayoutRunPage
import com.netlet.marketplace.model.PreparedAll
import com.netlet.marketplace.model.PreparedOne
import com.netlet.marketplace.model.PreparedRuns
import com.netlet.marketplace.model.PriceAskPage
import com.netlet.marketplace.model.ReturnCase
import com.netlet.marketplace.model.ReturnReading
import com.netlet.marketplace.model.ReturnReceived
import com.netlet.marketplace.model.SentCartPrice
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement

/**
 * The portal's desks beyond orders and the catalogue — each the procedure
 * the web's page calls, and the iPhone's `PortalDeskProcedures`. Every
 * answer is scoped by the server to who is asking.
 */
object DeskApi {
    // Returns

    /** Open or every request, and the search: the order's number, the item, the shopper's name or the store. */
    @Serializable data class ReturnFilter(val open: Boolean, val query: String? = null)
    @Serializable data class ReturnId(val requestId: Int)
    @Serializable data class ReturnDecision(val requestId: Int, val approve: Boolean, val reason: String? = null)
    @Serializable data class ReturnReceipt(val requestId: Int, val restock: Boolean)

    val returns = Procedure.query("returns.list", ReturnFilter.serializer(), ListSerializer(ReturnCase.serializer()))
    /** How many wait on this person: the front page's tile. */
    val returnsWaiting = Procedure.query("returns.waiting", Int.serializer())
    val decideReturn = Procedure.mutation("returns.decide", ReturnDecision.serializer(), JsonElement.serializer())
    /** Whether "Read the note with NetLet AI" can be offered (3.5.2). */
    val returnReadAvailable = Procedure.query("returns.readAvailable", Boolean.serializer())
    /** A model's reading of an "other" note; null when none came. */
    val readReturn = Procedure.mutation("returns.read", ReturnId.serializer(), ReturnReading.serializer().nullable)
    val collectReturn = Procedure.mutation("returns.collect", ReturnId.serializer(), JsonElement.serializer())
    val receiveReturn = Procedure.mutation("returns.receive", ReturnReceipt.serializer(), ReturnReceived.serializer())
    val refundPaid = Procedure.mutation("returns.refundPaid", ReturnId.serializer(), JsonElement.serializer())

    // Price requests

    /** A page of the inbox: open or every request, and words in the product asked about (and the store, for NetLet). */
    @Serializable data class AskInbox(val page: Int, val open: Boolean, val query: String? = null)
    /** The store a member answers for; NetLet's answers name none. */
    @Serializable data class VendorScope(val vendorId: Int? = null)
    @Serializable data class AskAnswer(val offerId: Int, val offeredPrice: String, val note: String? = null, val vendorId: Int? = null)
    @Serializable data class AskDecline(val offerId: Int, val note: String? = null, val vendorId: Int? = null)
    @Serializable data class StoreAccepts(val vendorId: Int, val accepts: Boolean)
    @Serializable data class CartPage(val page: Int)
    @Serializable data class CartPriceSend(val lineId: Int, val price: String, val note: String? = null, val vendorId: Int? = null)

    val askInbox = Procedure.query("offers.inbox", AskInbox.serializer(), PriceAskPage.serializer())
    /** How many requests wait on the store: the front page's tile. */
    val asksWaiting = Procedure.query("offers.waiting", Int.serializer())
    val answerAsk = Procedure.mutation("offers.answer", AskAnswer.serializer(), JsonElement.serializer())
    val declineAsk = Procedure.mutation("offers.decline", AskDecline.serializer(), JsonElement.serializer())
    /** Whether the store takes requests at all. */
    val storeTakesAsks = Procedure.query("offers.storeOpen", VendorScope.serializer(), Boolean.serializer())
    val setStoreTakesAsks = Procedure.mutation("offers.setStoreOpen", StoreAccepts.serializer(), JsonElement.serializer())
    /** The store's products in signed-in shoppers' carts, naming nobody (`offers.cartInterest`). */
    val cartInterest = Procedure.query("offers.cartInterest", CartPage.serializer(), CartInterestPage.serializer())
    val sendCartPrice = Procedure.mutation("offers.sendToCart", CartPriceSend.serializer(), SentCartPrice.serializer())

    // Payouts

    @Serializable data class PageOnly(val page: Int? = null)
    @Serializable data class StoreId(val vendorId: Int)
    @Serializable data class RunId(val runId: Int)
    /** A run or a whole file marked sent, with the bank's reference. */
    @Serializable data class RunSent(val runId: Int? = null, val fileId: Int? = null, val bankReference: String)
    @Serializable data class FileFormat(val fileId: Int, val format: String)

    val payoutBatches = Procedure.query("finance.payoutBatches", ListSerializer(PayoutBatch.serializer()))
    val preparedPayouts = Procedure.query("finance.preparedPayouts", PageOnly.serializer(), PreparedRuns.serializer())
    val payoutFiles = Procedure.query("finance.payoutFiles", PageOnly.serializer(), BankFiles.serializer())
    val payoutHistory = Procedure.query("finance.payoutHistory", PageOnly.serializer(), PayoutRunPage.serializer())
    val payoutsDue = Procedure.query("finance.payoutsDue", PageOnly.serializer(), ListSerializer(PayoutDue.serializer()))
    val prepareAllPayouts = Procedure.mutation("finance.prepareAllPayouts", PreparedAll.serializer())
    val preparePayout = Procedure.mutation("finance.preparePayout", StoreId.serializer(), PreparedOne.serializer())
    val makePayoutFile = Procedure.mutation("finance.makePayoutFile", MadeFile.serializer())
    val cancelPayout = Procedure.mutation("finance.cancelPayout", RunId.serializer(), JsonElement.serializer())
    val markPayoutSent = Procedure.mutation("finance.markPayoutSent", RunSent.serializer(), MarkedSent.serializer())
    val downloadPayoutFile = Procedure.mutation("finance.downloadPayoutFile", FileFormat.serializer(), PayoutFileContent.serializer())

    // Discount codes and gift cards

    /** `q` finds a code by its letters, or a gift card by its code or note. */
    @Serializable data class VoucherQuery(val q: String? = null)

    val vouchers = Procedure.query("orders.vouchers", VoucherQuery.serializer(), Vouchers.serializer())
    /** Create or edit a code: its input carries nulls the server needs said, so it is built by hand (`codeInput`). */
    val saveDiscountCode = Procedure.mutation("orders.saveDiscountCode", JsonElement.serializer(), JsonElement.serializer())
    val createGiftCard = Procedure.mutation("orders.createGiftCard", JsonElement.serializer(), MintedCard.serializer())

    /** A code as Save sends it: an emptied minimum, last day, limit or store is a null, which clears it. */
    fun codeInput(
        code: String, kind: String, value: String, minSpend: String, endsOn: String?, maxRedemptions: Int?,
        perShopper: Int, scope: String, vendorId: Int?, fundedBy: String, productIds: List<Int>,
    ): JsonElement = kotlinx.serialization.json.buildJsonObject {
        fun nullable(value: Any?) = when (value) {
            null -> kotlinx.serialization.json.JsonNull
            is Number -> kotlinx.serialization.json.JsonPrimitive(value)
            else -> kotlinx.serialization.json.JsonPrimitive(value.toString())
        }
        put("code", kotlinx.serialization.json.JsonPrimitive(code))
        put("kind", kotlinx.serialization.json.JsonPrimitive(kind))
        put("value", kotlinx.serialization.json.JsonPrimitive(value))
        put("minSpend", nullable(minSpend.ifBlank { null }))
        put("endsAt", nullable(endsOn))
        put("maxRedemptions", nullable(maxRedemptions))
        put("perShopper", kotlinx.serialization.json.JsonPrimitive(perShopper))
        put("scope", kotlinx.serialization.json.JsonPrimitive(scope))
        put("vendorId", nullable(vendorId))
        put("fundedBy", kotlinx.serialization.json.JsonPrimitive(fundedBy))
        put("productIds", kotlinx.serialization.json.JsonArray(productIds.map { kotlinx.serialization.json.JsonPrimitive(it) }))
    }

    fun cardInput(amount: String, note: String, expiresOn: String?): JsonElement = kotlinx.serialization.json.buildJsonObject {
        put("amount", kotlinx.serialization.json.JsonPrimitive(amount))
        put("note", note.trim().ifEmpty { null }?.let { kotlinx.serialization.json.JsonPrimitive(it) } ?: kotlinx.serialization.json.JsonNull)
        put("expiresAt", expiresOn?.let { kotlinx.serialization.json.JsonPrimitive(it) } ?: kotlinx.serialization.json.JsonNull)
    }

    // The store's team (`/admin/team`).
    @Serializable data class MemberRole(val vendorId: Int, val userId: Int, val role: String)
    @Serializable data class MemberRef(val vendorId: Int, val userId: Int)
    val storeMembers = Procedure.query("inventory.vendors.members", StoreId.serializer(), ListSerializer(com.netlet.marketplace.model.StoreMember.serializer()))
    val setMemberRole = Procedure.mutation("inventory.vendors.setMemberRole", MemberRole.serializer(), JsonElement.serializer())
    val removeMember = Procedure.mutation("inventory.vendors.removeMember", MemberRef.serializer(), JsonElement.serializer())

    // A store's ways to pay (`/admin/payment-methods`).
    @Serializable data class StorePaymentsScope(val vendorId: Int? = null)
    @Serializable data class StorePaymentsChange(val vendorId: Int? = null, val cod: Boolean, val codCeiling: String?, val online: List<String>)
    val storePayments = Procedure.query("storePayments.get", StorePaymentsScope.serializer(), com.netlet.marketplace.model.StorePaymentsView.serializer())

    /** `codCeiling` is said as null when cleared, which the client's JSON would otherwise leave out. */
    fun paymentsInput(vendorId: Int?, cod: Boolean, codCeiling: String?, online: List<String>): JsonElement = kotlinx.serialization.json.buildJsonObject {
        vendorId?.let { put("vendorId", kotlinx.serialization.json.JsonPrimitive(it)) }
        put("cod", kotlinx.serialization.json.JsonPrimitive(cod))
        put("codCeiling", codCeiling?.let { kotlinx.serialization.json.JsonPrimitive(it) } ?: kotlinx.serialization.json.JsonNull)
        put("online", kotlinx.serialization.json.JsonArray(online.map { kotlinx.serialization.json.JsonPrimitive(it) }))
    }
    val setStorePayments = Procedure.mutation("storePayments.set", JsonElement.serializer(), com.netlet.marketplace.model.StorePaymentsView.serializer())

    // A store's documents (`/admin/store-documents`, and a section of a store's page).
    @Serializable data class StoreDocumentScope(val vendorId: Int? = null)
    @Serializable data class StoreDocumentId(val id: Int)
    val storeDocuments = Procedure.query("storeDocuments.list", StoreDocumentScope.serializer(), com.netlet.marketplace.model.StoreDocumentList.serializer())
    val removeStoreDocument = Procedure.mutation("storeDocuments.remove", StoreDocumentId.serializer(), JsonElement.serializer())

    /**
     * Words made safe for a header, which the server reads back with
     * `decodeURIComponent`: every character outside ASCII percent-encoded, so
     * an Arabic name never rides raw (the iPhone's `headerWords`).
     */
    fun headerWords(text: String): String? = text.trim().takeIf(String::isNotEmpty)?.let {
        java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20")
    }

    /** What rides with a store's document (`POST /api/vendors/:id/documents`): what it is, its name, its last day and, for NetLet, whether the store sees it. */
    fun documentHeaders(kind: String, fileName: String, title: String?, expiresOn: String?, netletOnly: Boolean): Map<String, String> = buildMap {
        put("X-NetLet-Document-Kind", kind)
        put("X-NetLet-File-Name", headerWords(fileName) ?: "document")
        title?.let(::headerWords)?.let { put("X-NetLet-Document-Title", it) }
        expiresOn?.let { put("X-NetLet-Document-Expires", it) }
        if (netletOnly) put("X-NetLet-Only", "1")
    }

    // Product views (`/admin/views`).
    @Serializable data class ViewsQuery(val range: Int, val vendorId: Int? = null, val productId: Int? = null)
    val productViews = Procedure.query("inventory.views", ViewsQuery.serializer(), com.netlet.marketplace.model.ViewsReport.serializer())

    // Sets sold together for less (`/admin/bundles`).
    val bundles = Procedure.query("inventory.bundles.list", kotlinx.serialization.builtins.ListSerializer(com.netlet.marketplace.model.BundleRow.serializer()))
    /** Sets other stores made with this store's products, and its answer to each (3.3.11). */
    /** How many sets other stores made with this store's products wait on its answer. */
    @Serializable data class BundlesWaiting(val count: Int = 0)
    val bundlesWaiting = Procedure.query("inventory.bundles.waiting", BundlesWaiting.serializer())
    /** Warranty claims waiting on an answer, and damage claims still open. */
    val warrantyWaiting = Procedure.query("warranty.waitingCount", Int.serializer())
    val claimsOpen = Procedure.query("dispatch.claims.openCount", Int.serializer())
    val bundlesAsked = Procedure.query("inventory.bundles.asked", kotlinx.serialization.builtins.ListSerializer(com.netlet.marketplace.model.BundleRow.serializer()))

    /**
     * A new set: a store's own carries its store, NetLet's says none — the
     * server needs that null said, so the input is built by hand.
     */
    fun bundleInput(name: String, vendorId: Int?, bundlePrice: String, members: List<Pair<Int, Int>>): JsonElement = kotlinx.serialization.json.buildJsonObject {
        put("name", kotlinx.serialization.json.JsonPrimitive(name))
        put("vendorId", vendorId?.let { kotlinx.serialization.json.JsonPrimitive(it) } ?: kotlinx.serialization.json.JsonNull)
        put("bundlePrice", kotlinx.serialization.json.JsonPrimitive(bundlePrice))
        put("members", kotlinx.serialization.json.JsonArray(members.map { (variantId, quantity) ->
            kotlinx.serialization.json.buildJsonObject {
                put("variantId", kotlinx.serialization.json.JsonPrimitive(variantId))
                put("quantity", kotlinx.serialization.json.JsonPrimitive(quantity))
            }
        }))
    }
    val saveBundle = Procedure.mutation("inventory.bundles.save", JsonElement.serializer(), JsonElement.serializer())
    @Serializable data class BundleActive(val id: Int, val active: Boolean)
    val setBundleActive = Procedure.mutation("inventory.bundles.setActive", BundleActive.serializer(), JsonElement.serializer())
    /** "agreed" or "declined", and a decline's words. */
    @Serializable data class BundleAnswer(val bundleId: Int, val state: String, val note: String? = null)
    val answerBundle = Procedure.mutation("inventory.bundles.answer", BundleAnswer.serializer(), JsonElement.serializer())

    // Many products from a spreadsheet (`/admin/import`).
    /**
     * The rows as drafts. The server needs each empty cell said as null
     * (`sku`, `compareAtPrice`, `category`, `imageUrl` are required and
     * nullable), so the input is built by hand.
     */
    fun importInput(vendorId: Int, rows: List<com.netlet.marketplace.model.UploadPlan.Row>): JsonElement = kotlinx.serialization.json.buildJsonObject {
        fun text(value: String?) = value?.let { kotlinx.serialization.json.JsonPrimitive(it) } ?: kotlinx.serialization.json.JsonNull
        put("vendorId", kotlinx.serialization.json.JsonPrimitive(vendorId))
        put("rows", kotlinx.serialization.json.JsonArray(rows.map { row ->
            kotlinx.serialization.json.buildJsonObject {
                put("title", text(row.title))
                put("sku", text(row.sku))
                put("price", text(row.price))
                put("compareAtPrice", text(row.compareAtPrice))
                put("stock", kotlinx.serialization.json.JsonPrimitive(row.stock))
                put("category", text(row.category))
                put("description", text(row.description))
                put("imageUrl", text(row.imageUrl))
            }
        }))
    }
    @Serializable data class ImportDone(val created: Int = 0)
    val importProducts = Procedure.mutation("inventory.products.bulkCreate", JsonElement.serializer(), ImportDone.serializer())
    @Serializable data class CategoriseRow(val line: Int, val text: String)
    @Serializable data class CategoriseInput(val vendorId: Int? = null, val rows: List<CategoriseRow>)
    /** The model's departments for rows the words could not place, by line; `available` false when no model answered. */
    @Serializable data class CategoriseReply(val filed: Map<String, String> = emptyMap(), val available: Boolean = false)
    val categoriseImport = Procedure.mutation("inventory.products.categorise", CategoriseInput.serializer(), CategoriseReply.serializer())

    // The warranty desk (`/admin/warranty`).
    @Serializable data class WarrantyDesk(val waiting: Boolean, val query: String? = null)
    val warrantyDesk = Procedure.query("warranty.list", WarrantyDesk.serializer(), kotlinx.serialization.builtins.ListSerializer(com.netlet.marketplace.model.WarrantyDeskClaim.serializer()))
    /** A remedy, or a refusal with its reason. */
    @Serializable data class DecideWarranty(val id: Int, val accept: Boolean, val remedy: String? = null, val response: String)
    val decideWarranty = Procedure.mutation("warranty.decide", DecideWarranty.serializer(), JsonElement.serializer())
    @Serializable data class CompleteWarranty(val id: Int, val note: String)
    val completeWarranty = Procedure.mutation("warranty.complete", CompleteWarranty.serializer(), JsonElement.serializer())

    // Damage claims (`dispatch.claims.*`).
    @Serializable data class ClaimFilter(val status: String)
    val damageClaims = Procedure.query("dispatch.claims.list", ClaimFilter.serializer(), kotlinx.serialization.builtins.ListSerializer(com.netlet.marketplace.model.DamageClaim.serializer()))
    val claimLedger = Procedure.query("dispatch.claims.ledger", kotlinx.serialization.builtins.ListSerializer(com.netlet.marketplace.model.ClaimLedgerRow.serializer()))
    @Serializable data class ClaimResponse(val claimId: Int, val response: String)
    val respondToClaim = Procedure.mutation("dispatch.claims.respond", ClaimResponse.serializer(), JsonElement.serializer())

    /** A decision; the note is always said, null when there is none, and the award only when accepting. */
    fun claimDecision(claimId: Int, outcome: String, awardedAmount: String?, note: String): JsonElement = kotlinx.serialization.json.buildJsonObject {
        put("claimId", kotlinx.serialization.json.JsonPrimitive(claimId))
        put("outcome", kotlinx.serialization.json.JsonPrimitive(outcome))
        if (outcome == "accepted" && awardedAmount != null) put("awardedAmount", kotlinx.serialization.json.JsonPrimitive(awardedAmount))
        put("note", note.trim().ifEmpty { null }?.let { kotlinx.serialization.json.JsonPrimitive(it) } ?: kotlinx.serialization.json.JsonNull)
    }
    val decideClaim = Procedure.mutation("dispatch.claims.decide", JsonElement.serializer(), JsonElement.serializer())
}
