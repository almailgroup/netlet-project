package com.netlet.marketplace.core

import android.content.res.AssetManager
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/**
 * What both apps know about the shop that is not on the server: the
 * departments with their subcategories, which picture is whose, and the tab
 * bar's icons — the iPhone app's exported `Generated` files, written from
 * `Shared/` by `pnpm ios:resources` and read here as they are.
 */
@Serializable
data class Subcategory(val slug: String, val name: String, val nameAr: String, val icon: String = "", val words: List<String> = emptyList()) {
    fun name(language: Language) = if (language == Language.AR) nameAr else name
}

@Serializable
data class Department(
    val slug: String,
    val name: String,
    val nameAr: String,
    val position: Int = 0,
    val label: String,
    val icon: String = "",
    val tint: String = "#eef1f6",
    val art: Boolean = false,
    val subcategoryArt: Boolean = false,
    val shop: Boolean = true,
    val subcategories: List<Subcategory> = emptyList(),
) {
    fun name(language: Language) = if (language == Language.AR) nameAr else name
}

@Serializable
data class SharedAssets(
    val logo: String,
    val footerLogo: String,
    /** The two again with the orange made green, for NetLet Groceries. */
    val groceriesLogo: String = "",
    val groceriesLogoWhite: String = "",
    val heroSlides: List<String> = emptyList(),
    val departments: Map<String, String> = emptyMap(),
    val subcategories: Map<String, String> = emptyMap(),
)

@Serializable
data class TabPathPart(val d: String, val mode: String = "stroke", val deep: Boolean = false, val knockout: Boolean = false)

@Serializable
data class TabColor(val ink: String, val deep: String)

@Serializable
data class TabIconDrawing(
    val outline: List<TabPathPart> = emptyList(),
    val filled: List<TabPathPart> = emptyList(),
    val size: Double? = null,
    val stroke: Double? = null,
    val color: TabColor? = null,
)

@Serializable
data class TabIcons(val strokeWidth: Double = 2.0, val size: Double = 28.0, val icons: Map<String, TabIconDrawing> = emptyMap())

/** One path of a payment network's mark (`paymentMarks.json`): its own colour, and its white on a dark card face. */
@Serializable
data class PaymentMarkLayer(val d: String, val fill: String, val onDark: String? = null)

/** A payment network's mark, from its published artwork: the artwork's box (x, y, width, height) and its paths. */
@Serializable
data class PaymentMarkArt(val box: List<Double> = emptyList(), val layers: List<PaymentMarkLayer> = emptyList())

/** A group of notices a shopper turns on or off (`Shared/commerce/noticeCategories.ts`); no preference is always on. */
@Serializable
data class NoticeCategory(val id: String, val title: String, val body: String, val preference: String? = null)

@Serializable
data class NotificationKind(val kind: String, val label: String = "", val enabledByDefault: Boolean = true)

@Serializable
data class AccountRules(
    val noticeCategories: List<NoticeCategory> = emptyList(),
    val notificationKinds: List<NotificationKind> = emptyList(),
    val ratingMax: Int = 5,
    val maxReviewTitle: Int = 120,
    val maxReviewBody: Int = 2000,
    val maxReviewPhotos: Int = 4,
    /** A profile photo's square side and its largest file (`profilePhoto.ts`). */
    val profilePhotoEdge: Int = 512,
    val maxProfilePhotoBytes: Int = 400_000,
    val reviewPage: Int = 10,
    /** How long a seller has to answer a price asked, and how long an agreed one lasts (`Shared/commerce/priceOffers.ts`). */
    val askWindowDays: Int = 7,
    val offerWindowDays: Int = 3,
    val maxOfferNote: Int = 400,
    /** How far back a store's list of its products in carts reaches (`CART_INTEREST_DAYS`). */
    val cartInterestDays: Int = 14,
    /** How often a standing order may come, in weeks (`SUBSCRIPTION_INTERVALS`). */
    val subscriptionIntervals: List<Int> = listOf(1, 2, 4, 8),
    /** Auto purchase's repeats and limits (`Shared/commerce/autoPurchase.ts`). */
    val autoRepeats: List<String> = listOf("once", "daily", "weekly", "biweekly", "monthly"),
    val maxAutoQuantity: Int = 20,
    val maxAutoAheadDays: Int = 90,
    val autoNameMax: Int = 80,
    /** How long a product link counts after it is opened, and the old programme's payout floor in fils (`Shared/commerce/referral.ts`, `affiliate.ts`). */
    val productLinkDays: Int = 30,
    val minAffiliatePayoutFils: Long = 5000,
    /** How long a gift claimed off somebody's list is held, and the longest name a giver may show (`Shared/commerce/wishlist.ts`). */
    val claimHoldDays: Int = 14,
    val giverNameMax: Int = 60,
    /** Every place on the account a shopper looks for, its name, its page and the words it answers to (`ACCOUNT_PLACES`). */
    val accountPlaces: List<AccountPlace> = emptyList(),
)

/** One place on the account the page's own search finds: what it is called, where it is, and what it needs to be shown. */
@Serializable
data class AccountPlace(val id: String, val label: String, val within: String? = null, val words: List<String> = emptyList(), val needs: String? = null)

@Serializable
data class SharedRules(
    val account: AccountRules = AccountRules(),
    val maxLineQuantity: Int = 99,
    /** `RETURN_WINDOW_DAYS`, the default an administrator's setting starts from (`commerce.policy` says the setting). */
    val returnWindowDays: Int = 14,
    /** `MIN_PASSWORD_LENGTH` and `COMMON_PASSWORDS`, the password floor's own (`Shared/auth/passwordStrength.ts`). */
    val minPasswordLength: Int = 8,
    val commonPasswords: List<String> = emptyList(),
    /** How a photo is made ready on the phone before it goes up (`Shared/commerce/media.ts`). */
    val media: MediaRules = MediaRules(),
    /** A listing's ceilings: its name, SKU, stock and photos (`productDraft.ts`). */
    val listing: com.netlet.marketplace.model.ListingLimits = com.netlet.marketplace.model.ListingLimits(),
    /** Every way a store may take, in the order they are drawn, and whether checkout takes the online ones yet (`storePayments.ts`). */
    val storePayments: StorePaymentRules = StorePaymentRules(),
    /** After the sale: a warranty claim's words, photos and the remedies a store offers (`Shared/commerce/warranty.ts`). */
    val afterSales: AfterSalesRules = AfterSalesRules(),
    /** An order's after-sales windows: how long after arrival a damage claim may be filed (`orderRules`). */
    val orders: OrderWindows = OrderWindows(),
    /** The shop's conversations: the gateway's route, how many turns and how long a turn (`Shared/ai/gateway.ts`). */
    val ai: AiRules = AiRules(),
)

/** The AI gateway's limits and the product assistant's questions (`Shared/ai/gateway.ts`, `assistant.ts`). */
@Serializable
data class AiRules(
    val chatPath: String = "/api/ai/chat",
    val maxChatTurns: Int = 12,
    val maxChatText: Int = 1000,
    val maxQuestion: Int = 300,
    val maxBriefDescription: Int = 1500,
    val maxSpecRows: Int = 24,
    val maxSuggestions: Int = 4,
    /** A photo for search is shrunk to this longest edge (`PHOTO_MAX_EDGE`)... */
    val photoMaxEdge: Int = 768,
    /** ...and sent as a data URL of at most this many characters (`MAX_PHOTO_CHARS`). */
    val maxPhotoChars: Int = 240_000,
    /** The two questions a department's shoppers ask first, as message keys. */
    val departmentQuestions: Map<String, List<String>> = emptyMap(),
    /** "Generate with AI": the gateway's catalogue route, the notes' ceiling and how many photos it looks at. */
    val catalogPath: String = "/api/ai/catalog-assist",
    val maxNotes: Int = 4000,
    val maxDraftImages: Int = 3,
)

@Serializable
data class OrderWindows(
    val claimWindowDays: Int = 7,
    /** A delivery is rated within this many days of arriving, with a comment of at most this many characters (`deliveryRatings.ts`). */
    val ratingWindowDays: Int = 30,
    val maxDeliveryComment: Int = 500,
    /** What happened, in a damage report, at most this long (`MAX_CLAIM_DESCRIPTION`). */
    val maxClaimDescription: Int = 2000,
    /** My orders' filter page: the statuses, the dates and the lists, in their order (`orderFilters.ts`). */
    val filterStatuses: List<String> = listOf("received", "preparing", "onTheWay", "delivered", "cancelled"),
    val filterDates: List<String> = listOf("30", "90"),
    val filterLists: List<String> = listOf("returns"),
    /** The longest search the server reads (`ORDER_SEARCH_MAX`). */
    val searchMax: Int = 80,
    /** A return still waiting on somebody (`isOpenReturn`), why a return is asked for in its order, a note's longest, and fils a point. */
    val openReturnStatuses: List<String> = listOf("requested", "review", "approved", "collected"),
    val returnReasons: List<String> = listOf("damaged", "defective", "wrongItem", "notAsDescribed", "tooSmall", "tooLarge", "changedMind", "other"),
    val maxReturnNote: Int = 1000,
    val filsPerPoint: Int = 1,
)

@Serializable
data class AfterSalesRules(
    val warranty: WarrantyRules = WarrantyRules(),
    val help: HelpRules = HelpRules(),
    /** The shop's own country, and the Gulf's named as coming (`Shared/commerce/country.ts`). */
    val homeCountry: String = "KW",
    val countries: List<CountryRule> = listOf(CountryRule("KW", true)),
)

/** A country NetLet names: only the shop's own can be chosen today. */
@Serializable
data class CountryRule(val code: String, val open: Boolean = false)

/** The help centre's issues, in their order, and those that are about one item (`HELP_ISSUES`, `ITEM_ISSUES`). */
@Serializable
data class HelpRules(
    val issues: List<String> = listOf("late", "damaged", "wrong", "return", "exchange", "warranty", "payment", "account"),
    val itemIssues: List<String> = listOf("damaged", "wrong", "return", "exchange", "warranty"),
)

@Serializable
data class WarrantyRules(
    val minProblem: Int = 10,
    val maxProblem: Int = 1000,
    val maxResponse: Int = 600,
    val maxPhotos: Int = 4,
    val remedies: List<String> = listOf("repair", "replace", "refund"),
)

/**
 * A seller's papers: the files a route takes, how large, and the kinds a
 * store's own documents can be with their names' keys
 * (`Shared/inventory/storeDocuments.ts`, written to `content.json`).
 */
@Serializable
data class SellingRules(
    val documentTypes: List<String> = listOf("application/pdf", "image/jpeg", "image/png", "image/webp"),
    val maxDocumentBytes: Int = 4_000_000,
    val storeDocuments: StoreDocumentRules = StoreDocumentRules(),
    /** The day the seller agreement last changed: an application agreed to another day has not agreed to this one. */
    val agreementVersion: String = "",
    /** What a new store is charged unless NetLet sets another rate (`DEFAULT_COMMISSION_PERCENT`). */
    val defaultCommission: String = "10.00",
    /** An application's papers, in the order the desk lists them (`DOCUMENT_KINDS`). */
    val documentKinds: List<String> = listOf("trade_licence", "signatory_id", "iban_letter", "authorisation", "other", "contract", "signed_contract"),
    /** A product's catalogues: how large, in what parts they travel, how many (`Shared/inventory/productCatalogues.ts`). */
    val catalogues: CatalogueLimits = CatalogueLimits(),
)

/** `content.json`'s `selling.catalogues`: a file over `directBytes` is read in parts of `partBytes`, a function's answer being capped. */
@Serializable
data class CatalogueLimits(
    val maxBytes: Int = 5 * 1024 * 1024,
    val partBytes: Int = 3_000_000,
    val directBytes: Int = 4_000_000,
    val perProduct: Int = 5,
    val titleMax: Int = 120,
    val noteMax: Int = 500,
) {
    /** How many parts a file of [size] bytes is read in. */
    fun parts(size: Int): Int = maxOf(1, (size + partBytes - 1) / partBytes)

    /** The addresses a catalogue is read from: whole, or part by part when it is too large for one answer. */
    fun paths(id: Int, size: Int): List<String> =
        if (size > directBytes) (0 until parts(size)).map { "/api/catalogues/$id?part=$it" } else listOf("/api/catalogues/$id")
}

@Serializable
data class StoreDocumentRules(val kinds: List<StoreDocumentKind> = emptyList(), val titleMax: Int = 120) {
    /** The dictionary's name for a kind, "Other" for one the app does not know. */
    fun label(kind: String): String = kinds.firstOrNull { it.kind == kind }?.label ?: "documents.kindOther"
}

@Serializable
data class StoreDocumentKind(val kind: String, val label: String)

@Serializable
data class StorePaymentRules(val methods: List<String> = listOf("cod", "knet", "card", "apple_pay"), val onlineLive: Boolean = false)

@Serializable
data class MediaRules(val maxEdge: Int = 1200, val minEdge: Int = 300, val maxUploadBytes: Int = 1_500_000)

class Reference(
    val departments: List<Department>,
    val assets: SharedAssets,
    val tabIcons: TabIcons,
    val kuwait: com.netlet.marketplace.model.Kuwait,
    val rules: SharedRules = SharedRules(),
    /** The display currencies and their reference rates (`currency.json`). */
    val currency: CurrencyTable = CurrencyTable(),
    /** The portal's menu and permission model (`portal.json`). */
    val portal: com.netlet.marketplace.model.PortalRules = com.netlet.marketplace.model.PortalRules(),
    /** The product editor's units, stock reasons and option ceilings (`portal.json`'s `editor`). */
    val editor: com.netlet.marketplace.model.EditorRules = com.netlet.marketplace.model.EditorRules(),
    /** What a seller's papers may be (`content.json`'s `selling`). */
    val selling: SellingRules = SellingRules(),
    /** The calendar's own occasions (`occasions.json`): each one's address, name and tag words. */
    val occasions: List<com.netlet.marketplace.model.CalendarOccasion> = emptyList(),
    /** The terms, the privacy policy and the seller agreement (`content.json`'s `legal`). */
    val legal: com.netlet.marketplace.model.LegalContent = com.netlet.marketplace.model.LegalContent(),
    /** The help page's answers, grouped (`content.json`'s `help`). */
    val help: com.netlet.marketplace.model.HelpContent = com.netlet.marketplace.model.HelpContent(),
    /** The shop's search rule's folding table and synonyms (`search.json`). */
    val searchRules: SearchRules = SearchRules(),
    /** The card networks' own marks (`paymentMarks.json`), the web's `content/paymentMarks.ts`. */
    val paymentMarks: Map<String, PaymentMarkArt> = emptyMap(),
    /** What each subcategory's page can be filtered by (`filters.json`). */
    val filters: com.netlet.marketplace.model.FilterTable = com.netlet.marketplace.model.FilterTable(),
) {
    /** The shop's one search rule, for what the app searches from what it holds (a store's own shelf). */
    val search: SearchRank by lazy { SearchRank(searchRules, departments.associate { it.name to it.nameAr }) }

    /** The departments a shopper browses: Grocery is NetLet Groceries' own, not the shop's. */
    val shopDepartments: List<Department> get() = departments.filter { it.shop }.sortedBy { it.position }

    /** A department the shop does not show (Grocery, waiting for NetLet Groceries): its address is the whole shop. */
    fun hiddenFromShop(slug: String): Boolean = departments.any { it.slug == slug && !it.shop }

    fun department(slug: String?): Department? = departments.firstOrNull { it.slug == slug }

    /** The department a product's type names, by its English name as the server sends it. */
    fun departmentNamed(name: String?): Department? = departments.firstOrNull { it.name.equals(name, ignoreCase = true) }

    fun departmentArt(slug: String): String? = assets.departments[slug]

    fun subcategoryArt(department: String, sub: String): String? = assets.subcategories["$department/$sub"]

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun read(assets: AssetManager): Reference {
            fun text(name: String) = assets.open(name).bufferedReader().use { it.readText() }
            return Reference(
                departments = json.decodeFromString(text("departments.json")),
                assets = json.decodeFromString(text("assets.json")),
                tabIcons = json.decodeFromString(text("tabIcons.json")),
                kuwait = json.decodeFromString(text("kuwait.json")),
                rules = json.decodeFromString(text("rules.json")),
                currency = runCatching { json.decodeFromString<CurrencyTable>(text("currency.json")) }.getOrDefault(CurrencyTable()),
                portal = runCatching { com.netlet.marketplace.model.PortalRules.read(text("portal.json")) }.getOrDefault(com.netlet.marketplace.model.PortalRules()),
                editor = runCatching {
                    val block = json.parseToJsonElement(text("portal.json")).jsonObject["editor"]!!
                    json.decodeFromJsonElement(com.netlet.marketplace.model.EditorRules.serializer(), block)
                }.getOrDefault(com.netlet.marketplace.model.EditorRules()),
                selling = runCatching {
                    val block = json.parseToJsonElement(text("content.json")).jsonObject["selling"]!!
                    json.decodeFromJsonElement(SellingRules.serializer(), block)
                }.getOrDefault(SellingRules()),
                occasions = runCatching { json.decodeFromString<List<com.netlet.marketplace.model.CalendarOccasion>>(text("occasions.json")) }.getOrDefault(emptyList()),
                legal = runCatching {
                    val block = json.parseToJsonElement(text("content.json")).jsonObject["legal"]!!
                    json.decodeFromJsonElement(com.netlet.marketplace.model.LegalContent.serializer(), block)
                }.getOrDefault(com.netlet.marketplace.model.LegalContent()),
                help = runCatching {
                    val block = json.parseToJsonElement(text("content.json")).jsonObject["help"]!!
                    json.decodeFromJsonElement(com.netlet.marketplace.model.HelpContent.serializer(), block)
                }.getOrDefault(com.netlet.marketplace.model.HelpContent()),
                searchRules = runCatching { json.decodeFromString<SearchRules>(text("search.json")) }.getOrDefault(SearchRules()),
                paymentMarks = runCatching { json.decodeFromString<Map<String, PaymentMarkArt>>(text("paymentMarks.json")) }.getOrDefault(emptyMap()),
                filters = runCatching { json.decodeFromString<com.netlet.marketplace.model.FilterTable>(text("filters.json")) }.getOrDefault(com.netlet.marketplace.model.FilterTable()),
            )
        }
    }
}
