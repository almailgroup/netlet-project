package com.netlet.marketplace.net

import com.netlet.marketplace.model.Cart
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.model.SearchResult
import com.netlet.marketplace.model.StoreCard
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer

/** The procedures the shop calls, each with the shapes it takes and answers — the iPhone app's `API`. */
object Api {
    @Serializable
    data class ProductList(
        val first: Int? = null,
        val collectionHandle: String? = null,
        val locale: String? = null,
        val condition: String? = null,
        val subcategory: String? = null,
        /** The shop's savings, the deepest first; some brands; what the stores tagged for some occasions — each looked for over everything on sale (`ShelfAsk`). */
        val onOffer: Boolean? = null,
        val brands: List<String>? = null,
        val occasions: List<String>? = null,
    )

    /** Others of a product's kind, for the foot of its page. */
    @Serializable
    data class RelatedTo(val id: String, val locale: String)

    @Serializable
    data class LocaleOnly(val locale: String)

    /** Paid placements: `home`, or `department` with its slug. */
    @Serializable
    data class SponsoredQuery(val slot: String, val departmentSlug: String? = null, val locale: String)

    /**
     * "Picked for you": the bag, the phone's browsing history (newest first,
     * never stored) and, for "Deals picked for you", only what is on offer.
     */
    @Serializable
    data class ForMe(
        val cartId: String? = null,
        val limit: Int,
        val locale: String,
        val viewed: List<String>? = null,
        val onOffer: Boolean? = null,
    )

    @Serializable
    data class ProductHandle(val handle: String, val locale: String)

    @Serializable
    data class Search(
        val q: String,
        val department: String? = null,
        val locale: String,
        val limit: Int? = null,
        val stores: Boolean? = null,
    )

    @Serializable
    data class StoreList(val locale: String, val limit: Int? = null)

    @Serializable
    data class StoreSlug(val slug: String, val locale: String)

    @Serializable
    data class StoresSelling(val department: String, val sub: String? = null, val locale: String)

    @Serializable
    /** A line to put in the bag; `addonIds` only for a line with extras, which the server prices. */
    data class CartLine(val variantId: String, val quantity: Int, val addonIds: List<String>? = null, val bundleId: Int? = null)

    @Serializable
    data class CartCreate(val lines: List<CartLine>)

    @Serializable
    data class CartId(val cartId: String, val skip: List<String>? = null)

    @Serializable
    data class CartAdd(val cartId: String, val lines: List<CartLine>, val skip: List<String>? = null)

    @Serializable
    data class CartLineUpdate(val lineId: String, val quantity: Int)

    @Serializable
    data class CartUpdate(val cartId: String, val lines: List<CartLineUpdate>, val skip: List<String>? = null)

    private val products = ListSerializer(Product.serializer())

    val productList = Procedure.query("commerce.products.list", ProductList.serializer(), products)
    val related = Procedure.query("commerce.products.related", RelatedTo.serializer(), products)
    val bestsellers = Procedure.query("commerce.bestsellers", LocaleOnly.serializer(), products)
    val trending = Procedure.query("commerce.trending", LocaleOnly.serializer(), products)
    @Serializable data class OccasionSlug(val slug: String, val locale: String)
    /** NetLet's own occasions running today, and the calendar's it took over or switched off. */
    val liveOccasions = Procedure.query("occasions.live", LocaleOnly.serializer(), com.netlet.marketplace.model.LiveOccasions.serializer())
    /** One occasion's page: NetLet's at that address with what it chose, or none. */
    val occasionPage = Procedure.query("occasions.bySlug", OccasionSlug.serializer(), com.netlet.marketplace.model.OccasionPage.serializer())
    /** The return window an administrator set (`commerce.policy`). */
    @Serializable data class ReturnPolicy(val returnWindowDays: Int)
    val returnPolicy = Procedure.query("commerce.policy", ReturnPolicy.serializer())
    /** Which map services are set up; the privacy policy names Apple's driving times only while they are (`maps.providers`). */
    @Serializable data class MapProviders(val drivingTimes: Boolean? = null)
    val mapProviders = Procedure.query("maps.providers", MapProviders.serializer())
    @Serializable data class PlaceQuery(val lat: Double, val lng: Double, val locale: String)
    /** The area, block, street and house at a pin, read by the server (`maps.placeAt`); null when no service knows. */
    val placeAt = Procedure.query("maps.placeAt", PlaceQuery.serializer(), com.netlet.marketplace.model.PlaceAnswer.serializer().nullable)
    val product = Procedure.query("commerce.products.byHandle", ProductHandle.serializer(), Product.serializer().nullable)

    @Serializable
    data class VariantText(val variantId: String)

    @Serializable
    data class TogetherInput(val productId: String, val limit: Int, val locale: String)

    /** The sets a variant is part of, cheaper together. */
    val bundles = Procedure.query("commerce.bundlesForVariant", VariantText.serializer(), ListSerializer(com.netlet.marketplace.model.ProductBundle.serializer()))

    /** What shoppers bought with a product (`boughtTogether`). */
    val boughtTogether = Procedure.query("together.forProduct", TogetherInput.serializer(), ListSerializer(com.netlet.marketplace.model.Complement.serializer()))
    val departmentCounts = Procedure.query("commerce.departmentCounts", MapSerializer(String.serializer(), Int.serializer()))
    val subcategoryCounts = Procedure.query(
        "commerce.subcategoryCounts",
        MapSerializer(String.serializer(), MapSerializer(String.serializer(), Int.serializer())),
    )
    /** The day's rates for the display currency; the reference table stands until they come, and when they do not. */
    val currencyRates = Procedure.query("commerce.currencyRates", com.netlet.marketplace.core.CurrencyRates.serializer())
    val homeBanners = Procedure.query("ads.banners", LocaleOnly.serializer(), ListSerializer(com.netlet.marketplace.model.HomeBanner.serializer()))
    val sponsored = Procedure.query("ads.sponsored", SponsoredQuery.serializer(), ListSerializer(Product.serializer()))
    val forMe = Procedure.query("recommendations.forMe", ForMe.serializer(), com.netlet.marketplace.model.Recommendations.serializer())
    val stores = Procedure.query("commerce.stores", StoreList.serializer(), ListSerializer(StoreCard.serializer()))
    /** One store's public page — null for an address no approved store answers to. */
    val store = Procedure.query("commerce.store", StoreSlug.serializer(), com.netlet.marketplace.model.StorePage.serializer().nullable)
    /** The stores that sell in a department, or one of its subcategories, the one selling the most first. */
    val storesSelling = Procedure.query("commerce.storesSelling", StoresSelling.serializer(), ListSerializer(StoreCard.serializer()))
    /** A code asked about at checkout, of the lines this checkout takes. */
    @kotlinx.serialization.Serializable
    data class VoucherAsk(val cartId: String, val code: String, val skip: List<String>? = null)

    /** What a code would do to this bag (`orders.quoteVoucher`): a discount, a gift card's payment, or why not. */
    val quoteVoucher = Procedure.query("orders.quoteVoucher", VoucherAsk.serializer(), com.netlet.marketplace.model.VoucherQuote.serializer())

    /** NetLet Groceries' shelf: the grocery products and each one's aisle by its id. */
    val groceries = Procedure.query("commerce.groceries", LocaleOnly.serializer(), com.netlet.marketplace.model.GroceryShelf.serializer())
    val brands = Procedure.query("commerce.brands", ListSerializer(com.netlet.marketplace.model.BrandCount.serializer()))
    val refurbishedSummary = Procedure.query("commerce.refurbishedSummary", com.netlet.marketplace.model.RefurbishedSummary.serializer())
    val search = Procedure.query("search.products", Search.serializer(), SearchResult.serializer())

    /** A photo for search, as a data URL, and the page's language. */
    @Serializable
    data class PhotoInput(val image: String, val locale: String)

    /** What a photo was read as: words to search for, nothing it could read, or no model. */
    @Serializable
    data class PhotoQuery(val kind: String, val query: String? = null)

    @Serializable
    data class PhotoAvailability(val available: Boolean = false)

    /** Whether a model can read a photo for search: the camera is drawn only while one can. */
    val photoAvailable = Procedure.query("search.photoAvailable", PhotoAvailability.serializer())
    val photoSearch = Procedure.mutation("search.photo", PhotoInput.serializer(), PhotoQuery.serializer())

    /** "Find similar" from a product page: the storefront's id and the page's language. */
    @Serializable
    data class SimilarInput(val productId: String, val locale: String)

    /**
     * What "Find similar" answers (`search.similar`): words for the kind of
     * thing with its department's slug, or the department alone when no model
     * could read the photo — or neither, the whole shop.
     */
    @Serializable
    data class SimilarReply(val kind: String, val query: String? = null, val department: String? = null)

    /** "Refine with NetLet AI": the shopper's words and the shelf's own titles for the model to choose among. */
    @Serializable
    data class RefineInput(val query: String, val catalogTitles: List<String>)

    /** The search to run instead. */
    @Serializable
    data class RefinedSearch(val query: String = "")

    val findSimilar = Procedure.mutation("search.similar", SimilarInput.serializer(), SimilarReply.serializer())
    val refineSearch = Procedure.mutation("search.refine", RefineInput.serializer(), RefinedSearch.serializer())

    val createCart = Procedure.mutation("commerce.cart.create", CartCreate.serializer(), Cart.serializer())
    val cart = Procedure.query("commerce.cart.get", CartId.serializer(), Cart.serializer().nullable)
    val addToCart = Procedure.mutation("commerce.cart.addLines", CartAdd.serializer(), Cart.serializer().nullable)
    val updateCart = Procedure.mutation("commerce.cart.updateLines", CartUpdate.serializer(), Cart.serializer().nullable)

    /**
     * One store's delivery in the bag (migration 0085): its type, its door and
     * a day and time, each part sent only when it changes. Built by hand: an
     * address of null is the order's own and no slot is a slot taken off,
     * both different from leaving them out.
     */
    /**
     * Where one line goes: a saved address, or back to the order's own with
     * null, which has to be sent as null — built by hand, since the client
     * leaves a null out.
     */
    val setLineDestination = Procedure.mutation("commerce.cart.setDestination", kotlinx.serialization.json.JsonObject.serializer(), Cart.serializer().nullable)

    fun lineDestinationInput(cartId: String, lineId: String, addressId: Int?, skip: List<String> = emptyList()): kotlinx.serialization.json.JsonObject =
        kotlinx.serialization.json.buildJsonObject {
            put("cartId", kotlinx.serialization.json.JsonPrimitive(cartId))
            put("lineId", kotlinx.serialization.json.JsonPrimitive(lineId))
            put("addressId", addressId?.let { kotlinx.serialization.json.JsonPrimitive(it) } ?: kotlinx.serialization.json.JsonNull)
            if (skip.isNotEmpty()) put("skip", kotlinx.serialization.json.JsonArray(skip.map { kotlinx.serialization.json.JsonPrimitive(it) }))
        }

    /** A product's own code on one line (0074); the answer is the bag with it, or why not. */
    @Serializable
    data class LineCodeSet(val cartId: String, val lineId: String, val code: String, val skip: List<String>? = null)

    @Serializable
    data class LineCodeClear(val cartId: String, val lineId: String, val skip: List<String>? = null)

    @Serializable
    data class LineCodeAnswer(val ok: Boolean, val cart: Cart? = null, val reason: String? = null)

    val setLineCode = Procedure.mutation("commerce.cart.setLineCode", LineCodeSet.serializer(), LineCodeAnswer.serializer())
    val clearLineCode = Procedure.mutation("commerce.cart.clearLineCode", LineCodeClear.serializer(), Cart.serializer().nullable)

    val setStoreDelivery = Procedure.mutation("commerce.cart.setStoreDelivery", kotlinx.serialization.json.JsonObject.serializer(), Cart.serializer().nullable)

    fun storeDeliveryInput(cartId: String, vendorId: Int, change: com.netlet.marketplace.model.StoreDeliveryChange, skip: List<String> = emptyList()): kotlinx.serialization.json.JsonObject =
        kotlinx.serialization.json.buildJsonObject {
            put("cartId", kotlinx.serialization.json.JsonPrimitive(cartId))
            put("vendorId", kotlinx.serialization.json.JsonPrimitive(vendorId))
            if (skip.isNotEmpty()) put("skip", kotlinx.serialization.json.JsonArray(skip.map { kotlinx.serialization.json.JsonPrimitive(it) }))
            change.choice?.let { put("choice", kotlinx.serialization.json.JsonPrimitive(it)) }
            when (val door = change.door) {
                is com.netlet.marketplace.model.StoreDeliveryChange.Door.Order -> put("addressId", kotlinx.serialization.json.JsonNull)
                is com.netlet.marketplace.model.StoreDeliveryChange.Door.Saved -> put("addressId", kotlinx.serialization.json.JsonPrimitive(door.id))
                null -> {}
            }
            if (change.setsSlot) {
                val slot = change.slot
                put("slot", if (slot == null) kotlinx.serialization.json.JsonNull else kotlinx.serialization.json.buildJsonObject {
                    put("date", kotlinx.serialization.json.JsonPrimitive(slot.date))
                    put("window", kotlinx.serialization.json.JsonPrimitive(slot.window))
                })
            }
        }

    /** One opening of a product's page, for its store (migration 0084): the app is one channel. */
    @Serializable data class ViewRecord(val productId: Int, val channel: String, val source: String, val firstToday: Boolean)
    @Serializable data class ViewCounted(val counted: Boolean = false)
    val recordView = Procedure.mutation("commerce.recordView", ViewRecord.serializer(), ViewCounted.serializer())
}
