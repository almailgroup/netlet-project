package com.netlet.marketplace.net

import com.netlet.marketplace.model.CashRecorded
import com.netlet.marketplace.model.DeskMoveResult
import com.netlet.marketplace.model.DeskOrderDetail
import com.netlet.marketplace.model.DeskOrdersPage
import com.netlet.marketplace.model.OwnStore
import com.netlet.marketplace.model.PortalCounts
import com.netlet.marketplace.model.SellerIdentity
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement

/**
 * The seller and admin portal's procedures — each the one the web's portal
 * page calls. The server scopes every answer to who is asking, so no store is
 * named here; a hidden button is a courtesy, the server's refusal the rule.
 */
object PortalApi {
    /** A page of the orders desk: a stage of it (`sellerDesk.ts`), the search, and the Kuwaiti days it was placed between. */
    @Serializable
    data class DeskPage(
        val page: Int? = null,
        val view: String? = null,
        val q: String? = null,
        val from: String? = null,
        val to: String? = null,
    )

    @Serializable data class OrderId(val orderId: Int)
    @Serializable data class LineMove(val lineId: Int, val fulfilment: String)
    @Serializable data class OrdersMove(val orderIds: List<Int>, val to: String)

    /** Who is asking, as the portal sees them; a shopper reads as `customer`. */
    val me = Procedure.query("inventory.me", SellerIdentity.serializer())

    /** The portal's search: every desk this person opens, asked at once (`portal.search`). */
    @Serializable data class SearchInput(val q: String)
    val search = Procedure.query("portal.search", SearchInput.serializer(), com.netlet.marketplace.model.PortalSearchAnswer.serializer())
    /** A store's own name, for the account's seller card. */
    val myStore = Procedure.query("inventory.myStore", OwnStore.serializer().nullable)
    val overview = Procedure.query("inventory.overview", PortalCounts.serializer())
    /** How many orders are in each stage of the reader's desk: the overview's tiles. */
    val deskCounts = Procedure.query("orders.deskCounts", MapSerializer(String.serializer(), Int.serializer()))
    val deskOrders = Procedure.query("orders.forSeller", DeskPage.serializer(), DeskOrdersPage.serializer())
    val deskOrder = Procedure.query("orders.forSellerDetail", OrderId.serializer(), DeskOrderDetail.serializer().nullable)
    val moveLine = Procedure.mutation("orders.setFulfilment", LineMove.serializer(), JsonElement.serializer())
    val moveOrders = Procedure.mutation("orders.moveMany", OrdersMove.serializer(), DeskMoveResult.serializer())
    val recordCash = Procedure.mutation("orders.markCollected", OrderId.serializer(), CashRecorded.serializer())

    /** The seller's product list (`inventory.products.list`), narrowed on the server, a page at a time. */
    @Serializable
    data class ProductList(
        val vendorId: Int? = null,
        val page: Int? = null,
        val pageSize: Int? = null,
        val query: String? = null,
        val status: String? = null,
        val categoryId: Int? = null,
        /** "out" or "low". */
        val stock: String? = null,
        val noDepartment: Boolean? = null,
        /** The list's order (`PRODUCT_SORTS`); recently changed when absent. */
        val sort: String? = null,
    )

    /** Many products at once, each through the single-product operation (`inventory.products.bulk`). */
    @Serializable
    data class Bulk(val ids: List<Int>, val action: String, val percent: Double? = null, val amount: Int? = null)

    /** The stock page's list: one state of it alone, and the words it is narrowed by. */
    @Serializable data class LowStockQuery(val page: Int? = null, val state: String? = null, val query: String? = null)
    @Serializable data class Limit(val limit: Int)
    @Serializable data class StockChange(val variantId: Int, val delta: Int, val reason: String)

    val categories = Procedure.query("inventory.categories", kotlinx.serialization.builtins.ListSerializer(com.netlet.marketplace.model.PortalCategory.serializer()))
    val products = Procedure.query("inventory.products.list", ProductList.serializer(), com.netlet.marketplace.model.SellerProductPage.serializer())
    val bulk = Procedure.mutation("inventory.products.bulk", Bulk.serializer(), com.netlet.marketplace.model.BulkResult.serializer())
    val lowStock = Procedure.query("inventory.lowStock", LowStockQuery.serializer(), com.netlet.marketplace.model.LowStockPage.serializer())
    val launchList = Procedure.query("inventory.launch", com.netlet.marketplace.model.LaunchList.serializer())
    val stockHealth = Procedure.query("inventory.stockHealth", com.netlet.marketplace.model.ShelfHealth.serializer())
    /** The period the dashboard covers, in days: 7, 30 or 90. */
    @Serializable data class DashboardRange(val range: Int)
    /** The front page's figures for a rank that reads the money (`inventory.dashboard`). */
    val dashboard = Procedure.query("inventory.dashboard", DashboardRange.serializer(), com.netlet.marketplace.model.PortalDashboard.serializer())
    /** The co-pilot's brief, which needs no model, and a question for NetLet AI over this person's own facts. */
    val copilotBrief = Procedure.query("inventory.copilot.brief", com.netlet.marketplace.model.CopilotBrief.serializer())
    val copilotAsk = Procedure.mutation("inventory.copilot.ask", com.netlet.marketplace.model.CopilotQuestion.serializer(), com.netlet.marketplace.model.CopilotAnswer.serializer())
    val stockHistory = Procedure.query("inventory.stockHistory", Limit.serializer(), kotlinx.serialization.builtins.ListSerializer(com.netlet.marketplace.model.StockMove.serializer()))
    /** Stock moves by a delta with a reason, never by typing a total: "we received 12" is what happened. */
    val adjustStock = Procedure.mutation("inventory.variants.adjustStock", StockChange.serializer(), Int.serializer())
    /** A shelf's reorder point, or none: built by hand, since the client's JSON leaves a null out and the server needs it said. */
    val setReorderPoint = Procedure.mutation("inventory.variants.setReorderPoint", JsonElement.serializer(), com.netlet.marketplace.model.ReorderSaved.serializer())

    // The product editor: each section saves its own fields alone.

    @Serializable data class ProductStatus(val id: Int, val status: String)

    /** One product to edit, or null for one this person may not open (another store's reads as not found). */
    val editable = Procedure.query("inventory.products.get", RowIdInput.serializer(), com.netlet.marketplace.model.EditableProduct.serializer().nullable)
    /** The details, the gallery and a variant carry nulls the server needs said ("clear this"), so each is built by hand. */
    val updateDetails = Procedure.mutation("inventory.products.update", JsonElement.serializer(), JsonElement.serializer())
    /** Publishing answers what the product became: "pending_review" for a store whose listings are checked first. */
    val setStatus = Procedure.mutation("inventory.products.setStatus", ProductStatus.serializer(), String.serializer())
    val setImages = Procedure.mutation("inventory.products.setImages", JsonElement.serializer(), JsonElement.serializer())
    val saveVariant = Procedure.mutation("inventory.variants.save", JsonElement.serializer(), JsonElement.serializer())
    /** Warranty and installation, the whole list at once; a row sent with its id is updated where it stands. */
    val setAddons = Procedure.mutation("inventory.products.setAddons", ProductAddons.serializer(), JsonElement.serializer())

    @kotlinx.serialization.Serializable
    data class ProductAddons(val id: Int, val addons: List<com.netlet.marketplace.model.AddonRules.Input>)

    // Delivery, the specification rows, the condition and the size chart: each saved alone.
    /** The seller's shipping band, or null for the store's (`speedInput`). */
    val setDeliverySpeed = Procedure.mutation("inventory.products.setDeliverySpeed", JsonElement.serializer(), JsonElement.serializer())
    /** How big it is for delivery, or null for not said (`sizeClassInput`). */
    val setSizeClass = Procedure.mutation("inventory.products.setSizeClass", JsonElement.serializer(), JsonElement.serializer())
    /** Whether shoppers may ask for a better price, or null to follow the store (`takesAsksInput`). */
    val setTakesAsks = Procedure.mutation("offers.setProductOpen", JsonElement.serializer(), JsonElement.serializer())
    /** The whole list, the free-form rows the form kept included: merging twice would be two places deciding what survives. */
    val setAttributes = Procedure.mutation("inventory.products.setAttributes", ProductAttributes.serializer(), JsonElement.serializer())
    /** New or refurbished, its own act on the trail; answers what it became. */
    val setCondition = Procedure.mutation("inventory.products.setCondition", ProductCondition.serializer(), ConditionSaved.serializer())
    /** The seller's chart, or null to remove it (`chartInput`). */
    val setSizeChart = Procedure.mutation("inventory.products.setSizeChart", JsonElement.serializer(), JsonElement.serializer())

    // Tax, affiliates, the product's own rate, the store it is in and deleting it.
    /** Whether it is taxed by today's rules, and the mark NetLet put on it (0087). */
    val productTax = Procedure.query("inventory.products.tax", RowIdInput.serializer(), com.netlet.marketplace.model.ProductTax.serializer())
    /** Taxed, exempt, or back on the shop's setting: NetLet's alone. Answers the tax as it now stands. */
    val setTax = Procedure.mutation("inventory.products.setTax", TaxChoice.serializer(), com.netlet.marketplace.model.ProductTax.serializer())
    /** The rate a store offers this product to affiliates at, or null to stop (`affiliateInput`). */
    val setAffiliate = Procedure.mutation("affiliates.setProduct", JsonElement.serializer(), com.netlet.marketplace.model.AffiliatePercent.serializer())
    /** The product's own rate, a percentage alone (`commissionInput`). */
    val setCommission = Procedure.mutation("inventory.products.setCommission", JsonElement.serializer(), JsonElement.serializer())
    /** A store's proposal for this product or the whole store (`proposalInput`). */
    val propose = Procedure.mutation("commission.propose", JsonElement.serializer(), com.netlet.marketplace.model.CommissionProposal.serializer())
    @Serializable data class ProposalId(val proposalId: Int)
    val withdrawProposal = Procedure.mutation("commission.withdraw", ProposalId.serializer(), JsonElement.serializer())
    /** Hands the product to another store: administrators only. */
    @Serializable data class MoveTo(val id: Int, val vendorId: Int)
    val move = Procedure.mutation("inventory.products.move", MoveTo.serializer(), com.netlet.marketplace.model.ProductMoved.serializer())
    /** What deleting would take with it, and what stands in the way. */
    val deletionCheck = Procedure.query("inventory.products.deletionCheck", RowIdInput.serializer(), com.netlet.marketplace.model.ProductDeletionCheck.serializer())
    val delete = Procedure.mutation("inventory.products.delete", RowIdInput.serializer(), com.netlet.marketplace.model.DeletedProduct.serializer())

    @Serializable data class TaxChoice(val id: Int, val choice: String)

    fun affiliateInput(productId: Int, percent: String?): JsonElement = kotlinx.serialization.json.buildJsonObject {
        put("productId", kotlinx.serialization.json.JsonPrimitive(productId)); put("percent", orNull(percent))
    }

    /** An empty box is no rate of its own; an explicit zero is one. No fixed amount: the product's rule is the percentage alone. */
    fun commissionInput(productId: Int, percent: String): JsonElement = kotlinx.serialization.json.buildJsonObject {
        put("id", kotlinx.serialization.json.JsonPrimitive(productId))
        put("percent", orNull(com.netlet.marketplace.model.UploadPlan.figure(percent.trim()).takeIf { it.isNotEmpty() }))
        put("fixed", kotlinx.serialization.json.JsonNull)
    }

    fun proposalInput(vendorId: Int, productId: Int?, percent: String?, fixed: String?, reason: String?): JsonElement = kotlinx.serialization.json.buildJsonObject {
        put("vendorId", kotlinx.serialization.json.JsonPrimitive(vendorId))
        put("productId", productId?.let { kotlinx.serialization.json.JsonPrimitive(it) } ?: kotlinx.serialization.json.JsonNull)
        put("percent", orNull(percent?.let { com.netlet.marketplace.model.UploadPlan.figure(it.trim()) }?.takeIf { it.isNotEmpty() }))
        put("fixed", orNull(fixed?.let { com.netlet.marketplace.model.UploadPlan.figure(it.trim()) }?.takeIf { it.isNotEmpty() }))
        put("reason", orNull(reason?.trim()?.takeIf { it.isNotEmpty() }))
    }

    @Serializable data class ProductAttributes(val id: Int, val attributes: List<com.netlet.marketplace.model.ProductAttribute>)
    @Serializable data class ProductCondition(val productId: Int, val condition: String)
    @Serializable data class ConditionSaved(val condition: String)

    private fun orNull(value: String?): JsonElement = value?.let { kotlinx.serialization.json.JsonPrimitive(it) } ?: kotlinx.serialization.json.JsonNull

    fun speedInput(productId: Int, speed: String?): JsonElement = kotlinx.serialization.json.buildJsonObject {
        put("productId", kotlinx.serialization.json.JsonPrimitive(productId)); put("speed", orNull(speed))
    }

    fun sizeClassInput(productId: Int, sizeClass: String?): JsonElement = kotlinx.serialization.json.buildJsonObject {
        put("productId", kotlinx.serialization.json.JsonPrimitive(productId)); put("sizeClass", orNull(sizeClass))
    }

    fun takesAsksInput(productId: Int, accepts: Boolean?): JsonElement = kotlinx.serialization.json.buildJsonObject {
        put("productId", kotlinx.serialization.json.JsonPrimitive(productId))
        put("accepts", accepts?.let { kotlinx.serialization.json.JsonPrimitive(it) } ?: kotlinx.serialization.json.JsonNull)
    }

    /** A chart as the server takes it — the axis and sizes trimmed, each range to a tenth — or null to remove it. */
    fun chartInput(productId: Int, chart: com.netlet.marketplace.model.SizeChart?): JsonElement = kotlinx.serialization.json.buildJsonObject {
        put("productId", kotlinx.serialization.json.JsonPrimitive(productId))
        put("chart", chart?.let { chart ->
            kotlinx.serialization.json.buildJsonObject {
                put("axis", kotlinx.serialization.json.JsonPrimitive(chart.axis.trim()))
                put("measures", kotlinx.serialization.json.JsonArray(chart.measures.map { kotlinx.serialization.json.JsonPrimitive(it) }))
                put("rows", kotlinx.serialization.json.JsonArray(chart.rows.map { row ->
                    kotlinx.serialization.json.buildJsonObject {
                        put("size", kotlinx.serialization.json.JsonPrimitive(row.size.trim()))
                        put("ranges", kotlinx.serialization.json.buildJsonObject {
                            chart.measures.forEach { measure ->
                                row.ranges[measure]?.let { pair ->
                                    put(measure, kotlinx.serialization.json.JsonArray(pair.map { kotlinx.serialization.json.JsonPrimitive(Math.round(it * 10) / 10.0) }))
                                }
                            }
                        })
                    }
                }))
            }
        } ?: kotlinx.serialization.json.JsonNull)
    }

    @Serializable data class RowIdInput(val id: Int)

    private fun text(value: String): JsonElement = value.trim().let { if (it.isEmpty()) kotlinx.serialization.json.JsonNull else kotlinx.serialization.json.JsonPrimitive(it) }

    fun detailsInput(id: Int, title: String, titleAr: String, description: String, descriptionAr: String, categoryId: Int?, tags: List<String>): JsonElement =
        kotlinx.serialization.json.buildJsonObject {
            put("id", kotlinx.serialization.json.JsonPrimitive(id))
            put("title", kotlinx.serialization.json.JsonPrimitive(title.trim()))
            put("titleAr", text(titleAr))
            put("description", text(description))
            put("descriptionAr", text(descriptionAr))
            put("categoryId", categoryId?.let { kotlinx.serialization.json.JsonPrimitive(it) } ?: kotlinx.serialization.json.JsonNull)
            put("tags", kotlinx.serialization.json.JsonArray(tags.map { kotlinx.serialization.json.JsonPrimitive(it) }))
        }

    /** The gallery whole: a blank row is left out, a video keeps its poster, a photo sends none. */
    fun galleryInput(id: Int, images: List<com.netlet.marketplace.model.EditableProduct.Image>): JsonElement =
        kotlinx.serialization.json.buildJsonObject {
            put("id", kotlinx.serialization.json.JsonPrimitive(id))
            put("images", kotlinx.serialization.json.JsonArray(images.filter { it.url.isNotBlank() }.map { image ->
                kotlinx.serialization.json.buildJsonObject {
                    put("url", kotlinx.serialization.json.JsonPrimitive(image.url.trim()))
                    put("altText", text(image.altText.orEmpty()))
                    put("kind", kotlinx.serialization.json.JsonPrimitive(image.kind))
                    put("posterUrl", if (image.kind == "video") text(image.posterUrl.orEmpty()) else kotlinx.serialization.json.JsonNull)
                }
            }))
        }

    /**
     * A variant written whole except its stock, which only moves by a delta
     * with a reason. A new one (`id` null) is added at a price of nothing.
     */
    fun variantInput(
        id: Int?, productId: Int, title: String, sku: String = "", price: String, compareAt: String = "",
        unit: String? = null, step: Double? = null, preorder: Int? = null, releaseOn: String? = null, memberPrice: String = "",
        options: Map<String, String>? = null,
    ): JsonElement = kotlinx.serialization.json.buildJsonObject {
        id?.let { put("id", kotlinx.serialization.json.JsonPrimitive(it)) }
        put("productId", kotlinx.serialization.json.JsonPrimitive(productId))
        put("title", kotlinx.serialization.json.JsonPrimitive(title.trim()))
        put("price", kotlinx.serialization.json.JsonPrimitive(price.trim()))
        if (id != null) {
            put("sku", text(sku))
            put("compareAtPrice", text(compareAt))
            put("memberPrice", text(memberPrice))
            put("preorderReleaseAt", releaseOn?.let { kotlinx.serialization.json.JsonPrimitive(it) } ?: kotlinx.serialization.json.JsonNull)
        }
        unit?.let { put("unit", kotlinx.serialization.json.JsonPrimitive(it)) }
        step?.let { put("stepAmount", kotlinx.serialization.json.JsonPrimitive(it)) }
        preorder?.let { put("preorderStock", kotlinx.serialization.json.JsonPrimitive(it)) }
        options?.let { record -> put("options", kotlinx.serialization.json.JsonObject(record.mapValues { kotlinx.serialization.json.JsonPrimitive(it.value) })) }
    }

    @Serializable data class StoreQuery(val pageSize: Int = 200, val status: String? = null)

    /** The stores an administrator may put a product in. */
    val storeList = Procedure.query("inventory.vendors.list", StoreQuery.serializer(), com.netlet.marketplace.model.StoreListPage.serializer())
    /** A new product: its first variant, opening count and gallery in one transaction, so Create is one outcome. */
    val create = Procedure.mutation("inventory.products.create", JsonElement.serializer(), com.netlet.marketplace.model.CreatedListing.serializer())

    /**
     * Whether "Draft with AI" can be offered beside the Arabic name. Both of these are the
     * `products` router's (`inventory.products.…`): asked one level up, the server has no such
     * procedure, so on the live site the button was never drawn (`androidRequests.test.ts`).
     */
    val arabicDraftAvailable = Procedure.query("inventory.products.arabicDraftAvailable", Boolean.serializer())

    @kotlinx.serialization.Serializable
    data class ArabicTitleAsk(val vendorId: Int, val title: String)

    /** A draft of the Arabic name for the seller to read and keep or change (`ArabicDraft`). */
    @kotlinx.serialization.Serializable
    data class ArabicDraft(val kind: String, val text: String? = null)

    val draftArabicTitle = Procedure.mutation("inventory.products.draftArabicTitle", ArabicTitleAsk.serializer(), ArabicDraft.serializer())

    fun createInput(
        vendorId: Int, draft: com.netlet.marketplace.model.ProductDraft, descriptionAr: String, categoryId: Int?, tags: List<String>,
        images: List<String>, refurbished: Boolean, specs: List<com.netlet.marketplace.model.DraftSpec> = emptyList(),
    ): JsonElement = kotlinx.serialization.json.buildJsonObject {
        fun trimmed(value: String): JsonElement = value.trim().let { if (it.isEmpty()) kotlinx.serialization.json.JsonNull else kotlinx.serialization.json.JsonPrimitive(it) }
        put("vendorId", kotlinx.serialization.json.JsonPrimitive(vendorId))
        put("title", kotlinx.serialization.json.JsonPrimitive(draft.title.trim()))
        put("titleAr", trimmed(draft.titleAr))
        put("description", trimmed(draft.description))
        put("descriptionAr", trimmed(descriptionAr))
        put("categoryId", categoryId?.let { kotlinx.serialization.json.JsonPrimitive(it) } ?: kotlinx.serialization.json.JsonNull)
        put("tags", kotlinx.serialization.json.JsonArray(tags.map { kotlinx.serialization.json.JsonPrimitive(it) }))
        put("warranty", trimmed(draft.warranty))
        put("variant", kotlinx.serialization.json.buildJsonObject {
            put("price", kotlinx.serialization.json.JsonPrimitive(draft.price.trim()))
            put("compareAtPrice", trimmed(draft.compareAtPrice))
            put("sku", trimmed(draft.sku))
            put("stock", kotlinx.serialization.json.JsonPrimitive(draft.stock.trim().toIntOrNull() ?: 0))
        })
        put("images", kotlinx.serialization.json.JsonArray(images.map { url -> kotlinx.serialization.json.buildJsonObject { put("url", kotlinx.serialization.json.JsonPrimitive(url)) } }))
        if (refurbished) put("condition", kotlinx.serialization.json.JsonPrimitive("refurbished"))
        // The rows a draft filled, by the department's own keys; a blank one is not sent.
        val rows = specs.mapNotNull { row -> row.value.trim().takeIf { it.isNotEmpty() }?.let { row.key to it } }
        if (rows.isNotEmpty()) put("specs", kotlinx.serialization.json.JsonArray(rows.map { (key, value) ->
            kotlinx.serialization.json.buildJsonObject {
                put("key", kotlinx.serialization.json.JsonPrimitive(key))
                put("value", kotlinx.serialization.json.JsonPrimitive(value))
            }
        }))
    }

    fun reorderInput(variantId: Int, lowStockAt: Int?): JsonElement = kotlinx.serialization.json.buildJsonObject {
        put("variantId", kotlinx.serialization.json.JsonPrimitive(variantId))
        put("lowStockAt", lowStockAt?.let { kotlinx.serialization.json.JsonPrimitive(it) } ?: kotlinx.serialization.json.JsonNull)
    }
}
