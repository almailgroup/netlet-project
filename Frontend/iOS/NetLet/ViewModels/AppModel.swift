import Foundation
import Observation
import SwiftUI

/// Where a screen can lead. Every stack in the app pushes these, so a product
/// opens the same way from Home, a department, a search or an order.
enum Route: Hashable {
    case product(handle: String)
    case department(slug: String?)
    /// A department narrowed to one of its subcategories, the web's `/category/<slug>?sub=`.
    case subcategory(department: String, sub: String)
    /// An occasion's shelf — the products the stores tagged for it — the web's `/category/all?occasion=`.
    case occasion(slug: String)
    /// The shelf a department view narrows to: what is on offer, deepest first.
    case deals
    /// One department's deals, or one kind's within it — a Deals shelf's View all.
    case dealsIn(department: String, sub: String?)
    /// The newest products, the home page's "View all" under New arrivals.
    case newest
    /// Everything of one brand, from the home page's brand tiles.
    case brand(name: String)
    /// The refurbished section, or one department of it — a shop of its own,
    /// apart from the new products, the web's `/refurbished` and `/refurbished/<slug>`.
    case refurbished(department: String? = nil)
    /// A search over the whole catalogue, or within one department — the web's
    /// `/search?q=` and `/category/<slug>?q=`.
    case search(query: String, department: String? = nil)
    case store(slug: String)
    /// Every store with something on sale, the web's `/stores`.
    case stores
    /// Every brand on the shelf, the web's `/brands`.
    case brands
    /// Products of one kind side by side, the web's `/compare?ids=`; empty is this phone's own list.
    case compare(ids: [String])
    case saved
    case checkout
    case orderPlaced(reference: String)
    case orders
    case order(reference: String)
    /// My orders on its Returns tab — the web's `/account/orders?view=returns`.
    case returns
    /// What the shopper buys again and again — the web's `/account/frequent`.
    case frequent
    case profile
    case listings
    case newListing
    // The account's sections, each the web's `/account/<section>`.
    case addresses
    case preferences
    /// The products this phone opened, to look back over and clear (`/account/history`).
    case history
    case notifications
    case wishlists
    case wishlist(id: Int)
    case offers
    /// My orders on its Reviews tab — the web's `/account/orders?view=reviews`.
    case reviews
    case help
    case supportThread(id: Int)
    /// The points and the saved cards — the web's `/account/wallet`, which
    /// `/account/rewards` opens too.
    case wallet
    /// The saved cards alone — the web's `/account/payments`, a row under the
    /// addresses again, on the owner's word.
    case payments
    case affiliate
    case subscriptions
    /// Auto purchase (0095) — the web's `/account/auto-purchase`.
    case autoPurchase
    // The pages the footer leads to.
    case helpCentre
    case returnsPolicy
    case legal(LegalDocument)
    case guides
    case guide(slug: String)
    case gifts
    case gift(token: String)
    case sell
    /// An invoice or credit note as issued, the web's `/invoices/<number>`.
    case invoice(number: String)
    /// Is a printed document genuine? `/invoices/verify/<number>?code=`.
    case verifyInvoice(number: String, code: String)
    /// A page of the seller and admin portal, by its web address (`/admin/...`).
    case portal(String)
    /// A tab's own first screen — the web's `/`, `/account`, `/cart` and
    /// `/categories`, which the app draws as tabs rather than pushes.
    case tab(AppModel.Tab)

    /// The names one filter's parameter holds, a comma between them — so a
    /// comma inside a name is written `%2C` and a percent sign `%25` (`split`
    /// in `browse.ts`): "Acme, Inc." is one brand and not two.
    static func names(in parameter: String?) -> [String] {
        (parameter ?? "").split(separator: ",").map {
            $0.replacingOccurrences(of: "%2C", with: ",", options: .caseInsensitive)
                .replacingOccurrences(of: "%25", with: "%")
                .trimmingCharacters(in: .whitespaces)
        }
        .filter { !$0.isEmpty }
    }

    /// The screen a link on the site names — a notice's link, an answer's,
    /// the footer's — or nil for one the app has no screen for. Nothing
    /// opens a browser: a link the app cannot draw goes nowhere.
    static func from(link: String) -> Route? {
        guard let components = URLComponents(string: link) else { return nil }
        let segments = components.path.split(separator: "/").map { $0.removingPercentEncoding ?? String($0) }
        // The website writes a space as "+", which a URL's own reader leaves
        // as it is: a brand of two words was one word nobody sells.
        var spaced = components
        spaced.percentEncodedQuery = components.percentEncodedQuery?.replacingOccurrences(of: "+", with: "%20")
        let query = Dictionary((spaced.queryItems ?? []).map { ($0.name, $0.value ?? "") }, uniquingKeysWith: { first, _ in first })
        switch (segments.first, segments.count) {
        case (nil, 0): return .tab(.home)
        case ("cart"?, 1): return .tab(.cart)
        case ("categories"?, 1): return .tab(.categories)
        case ("products"?, 2): return .product(handle: segments[1])
        case ("category"?, 2):
            // Grocery's old address is the whole shop: the shop shows no
            // Grocery while it waits for NetLet Groceries (`hiddenFromShop`).
            let slug = segments[1] == "all" || ReferenceData.shared.hiddenFromShop(segments[1]) ? nil : segments[1]
            if let words = query["q"], !words.isEmpty { return .search(query: words, department: slug) }
            // The whole shop narrowed to what is on offer is the Deals page.
            if slug == nil, query["offer"] == "1", query["occasion"] == nil { return .tab(.deals) }
            let sub = query["sub"].flatMap { $0.isEmpty ? nil : $0 }
            if let slug, query["offer"] == "1" { return .dealsIn(department: slug, sub: sub) }
            if let slug, let sub { return .subcategory(department: slug, sub: sub) }
            if slug == nil, let occasion = query["occasion"], !occasion.isEmpty { return .occasion(slug: occasion) }
            if slug == nil, let brand = names(in: query["brand"]).first { return .brand(name: brand) }
            if slug == nil, query["sort"] == "newest" { return .newest }
            return .department(slug: slug)
        case ("refurbished"?, 1): return .refurbished()
        case ("refurbished"?, 2): return .refurbished(department: segments[1])
        case ("stores"?, 1): return .stores
        case ("brands"?, 1): return .brands
        case ("stores"?, 2): return .store(slug: segments[1])
        case ("compare"?, _): return .compare(ids: CompareRules.fromLink(query["ids"]))
        case ("search"?, _): return .search(query: query["q"] ?? "")
        case ("saved"?, _): return query["tab"] == "wishlists" ? .wishlists : .saved
        case ("checkout"?, _): return .checkout
        case ("help"?, _): return .helpCentre
        case ("returns"?, _): return .returnsPolicy
        case ("terms"?, _): return .legal(.terms)
        case ("privacy"?, _): return .legal(.privacy)
        case ("seller-agreement"?, _): return .legal(.sellers)
        case ("guides"?, 1): return .guides
        case ("guides"?, 2): return .guide(slug: segments[1])
        case ("gifts"?, 1): return .gifts
        case ("gifts"?, 2): return .gift(token: segments[1])
        case ("sell"?, _): return .sell
        case ("invoices"?, 3) where segments[1] == "verify": return .verifyInvoice(number: segments[2], code: query["code"] ?? "")
        case ("invoices"?, 2): return .invoice(number: segments[1])
        case ("admin"?, _):
            let path = components.path.hasSuffix("/") && components.path.count > 1 ? String(components.path.dropLast()) : components.path
            return .portal(path + (components.percentEncodedQuery.map { "?" + $0 } ?? ""))
        case ("account"?, 1): return .tab(.account)
        case ("account"?, _):
            switch segments[1] {
            case "orders":
                if let reference = query["order"] { return .order(reference: reference) }
                // Returns and Reviews are tabs of My orders now (`?view=`).
                switch query["view"] {
                case "returns": return .returns
                case "reviews": return .reviews
                default: return .orders
                }
            case "returns": return .returns
            case "frequent": return .frequent
            case "details": return .profile
            // Account security went into "Your profile", on the owner's word;
            // a notice sent before still links to its old address.
            case "security": return .profile
            case "addresses": return .addresses
            case "preferences": return .preferences
            case "history": return .history
            case "notifications": return .notifications
            case "wishlists": return .wishlists
            case "offers": return .offers
            case "reviews": return .reviews
            case "help": return .help
            // NetLet points are the Wallet, on the owner's word; a notice sent
            // before still links to the old address. Payment methods is a page
            // of its own again, under the addresses.
            case "wallet", "rewards": return .wallet
            case "payments": return .payments
            case "affiliate": return .affiliate
            case "subscriptions": return .subscriptions
            case "auto-purchase": return .autoPurchase
            case "selling": return .portal("/admin")
            default: return nil
            }
        default: return nil
        }
    }
}

/// The app's one composition root: the services, the language, who is signed
/// in and the bag, built once and handed to every screen through the environment.
@Observable
@MainActor
final class AppModel {
    let services: Services
    let language: LanguageSettings
    let session: SessionModel
    let cart: CartModel
    /// The account's profile photo, drawn on the Profile tab and "Your profile".
    let profilePhoto: ProfilePhotoModel
    let saved: SavedModel
    /// "Notify me when back in stock", held for the whole app (`StockReminders`).
    let reminders: StockReminders
    /// What this phone looked at lately, for the home page's "Previously viewed" and the picks.
    let viewed: RecentlyViewed
    /// The products being compared on this phone (`CompareView`).
    let comparison: Comparison
    /// Where the next product page was opened from, for its store's view count (`ViewSources`).
    let viewSources = ViewSources()
    /// The home page's catalogue and shelves, shared with the header and the categories page.
    let shelf: HomeShelf
    /// NetLet Groceries' shelf, its aisle and its search (`GroceriesModel`).
    let groceries: GroceriesModel
    /// The home tab shows NetLet Groceries, on the owner's word: the grocery
    /// button in the home page's start corner switches to it and back. Kept
    /// while the app runs, never across launches.
    var inGroceries = false
    /// Moves each time a grocery category is opened from the Categories tab,
    /// so the home page starts at its top.
    private(set) var groceriesOpened = 0
    /// Face ID's keys on this phone, which account each signs in to, and the
    /// offer after signing in (`FaceIDModel`).
    let faceID: FaceIDModel
    /// Opening NetLet with Face ID, the switch in the Face ID card (`AppLock`).
    let lock: AppLock
    /// Orders on their way, followed on the Lock Screen and in the Dynamic
    /// Island (`LiveTracking`).
    let liveTracking: LiveTracking
    /// What the home screen widgets show: the app's language and the newest
    /// order (`WidgetFeed`).
    let widgetFeed: WidgetFeed
    let isDemo: Bool

    /// Set while the sign-in sheet is up, for the screens that need an account
    /// to go on (checkout, selling). Signed out, the Account tab is the form itself.
    var authPresented = false
    /// The web's phone tabs, in its order: Home, Categories, Deals, Profile, Cart.
    var selectedTab: Tab = .home
    /// Each tab's stack, held here so one tab can open another's screen — Buy
    /// now opening checkout, a launch argument opening a product.
    var homePath = NavigationPath()
    var accountPath = NavigationPath()
    /// Set by `-NetLetOpen copilot`: the next portal page to appear opens the co-pilot.
    var copilotOnOpen = false
    /// Set by `-NetLetOpen portal:/admin/products/10#catalogues`: the product
    /// editor opens on that section rather than its details.
    var editorSectionOnOpen: String?
    var cartPath = NavigationPath()
    var categoriesPath = NavigationPath()
    var dealsPath = NavigationPath()
    /// Counts the presses on the Deals tab that play its unwrap (`DealsUnwrap`):
    /// the first after the app is opened and every twentieth after it
    /// (`DealsUnwrapRule`).
    private(set) var dealsUnwrap = 0
    /// When the last one began, for the page's shelves to rise with it (`DealRise`).
    @ObservationIgnored private(set) var dealsUnwrapAt: Date?
    /// Presses on the Deals tab since the app was opened.
    @ObservationIgnored private var dealsPresses = 0
    /// When the app went to the background, to tell coming back to it from opening it.
    @ObservationIgnored private var leftAt: Date?
    /// For the screenshots: the unwrap held at this many seconds in. Debug builds only set it.
    var dealsUnwrapFrozen: Double?
    /// The header's search, grown down over the page while it is open.
    var searchOpen = false
    var searchText = ""
    /// What the search opens on from the header's microphone or camera.
    var searchStart: SearchStart?
    /// The photo viewer a product page opens on — for the screenshots CI takes.
    var photoViewerStart: PhotoViewerStart?
    /// Which of the shop's switchable features are on (`features.states`).
    private(set) var features = FeatureStates.unknown
    /// Whether the switches have been read at all: a launch that could not
    /// read them asks again when the app comes back (`readAgainWhatFailed`).
    private var featuresRead = false
    /// One `readAgainWhatFailed` at a time.
    private var readingAgain = false
    /// What is waiting in the account: unread notices and messages, parcels on the way.
    let signals: AccountSignals
    /// What the Profile tab draws beside who is signed in, asked as soon as
    /// the app knows who that is (`warmAccount`) so the tab opens on it.
    let accountHome: AccountHome
    /// Where the shop delivers, for the header's location button.
    let delivery: DeliveryModel
    /// The code, gift card and points chosen for the bag, in the cart or at
    /// checkout (`BagSavingsCard`).
    let savings: SavingsModel
    /// The header's "Deliver to" sheet.
    var deliveryOpen = false
    /// The product whose heart is asking Saved or a wishlist, and which
    /// (`WishSheet`).
    var wishAsking: WishTarget?
    /// How far the tab bar has slid down out of the way (`TabBarSlide`), for
    /// what floats over a page to ride down with it; zero while it is there.
    var tabBarRide: CGFloat = 0
    /// A keyboard is up. What floats over a page's foot steps aside for it
    /// (`floatsAtFoot`): at the foot of what a keyboard leaves it sat on the
    /// form being typed in — the assistant's button on the end of the sign-in
    /// form's Continue, where a thumb goes to press it.
    var keyboardUp = false
    /// A guest who chose a wishlist is signing in; which list is asked once
    /// the session exists, and forgotten if they close sign-in instead.
    var wishAfterSignIn: WishTarget?
    /// The product a hold on its card is previewing (`QuickViewSheet`).
    var previewing: Product?
    /// For the screenshots: the address book opens a new address on the map
    /// ("pin") or at its confirmation ("confirm"). Debug builds only set it.
    var addressStep: String?
    /// What the AI gateway is set up for here (`ai.available`); nil until asked.
    private(set) var ai: AIAvailability?
    /// Whether a model can read a photo for search (`search.photoAvailable`),
    /// so the camera is drawn only where it does something.
    private(set) var photoSearchReady = false
    /// How many days after delivery a return may be asked for — the
    /// administrator's setting (`commerce.policy`), read at launch, so the
    /// product page, checkout and the returns page quote what the server refuses by.
    private(set) var returnWindowDays = ReferenceData.shared.rules.returnWindowDays
    /// The code a member of the affiliate programme shares on a product's
    /// address (3.7), or nil for anybody whose links would earn nothing — the
    /// web's `useMemberCode`. Asked on sign-in and after joining.
    /// A department the Categories tab opens onto its subcategories when it
    /// first appears — the screenshots' `-NetLetOpen categories:<slug>`.
    var categoriesOpen: String?
    /// A department opens with its sort or one filter group's sheet up — the
    /// screenshots' `-NetLetOpen browseSheet:<slug>/<sort|all|group>`.
    var browseSheetStart: String?
    /// My orders with its Filters sheet up — the screenshots' `-NetLetOpen orderFilters`.
    var orderFiltersStart = false
    /// Payment methods with its "Add a payment method" preview up — the screenshots' `-NetLetOpen addPayment`.
    var addPaymentStart = false
    /// Checkout opened at its foot — the screenshots' `-NetLetOpen checkoutFoot`.
    var checkoutFootOnOpen = false
    /// The tutorial is over the app (`AppTutorial`): on a new install's first
    /// launch, or opened again from Help and information.
    var tutorialShowing = false
    /// The page the tutorial opens on — the screenshots' `tutorial:<page>`.
    var tutorialPage = 0
    /// How the sign-in form on the Profile tab opens next — the tutorial's
    /// last page sends a new shopper there to create an account or sign in.
    var authModePreset: AuthViewModel.Mode?
    /// The screenshots' `phone`, `phone:code` and `phone:email`: the sign-in
    /// form opens on "Continue with phone number" at that step.
    var phoneSignInPreset: String?
    /// The screenshots' `codeSignIn` and `codeSignIn:step`: the sign-in form
    /// on the one-time code, chosen, or sent and waiting for the code.
    var codeSignInPreset: String?
    /// The screenshots' `faceId`: the sign-in form with an address this phone
    /// has a Face ID key for, the third tile chosen.
    var faceIdSignInPreset = false
    /// "Sign in faster with Face ID?", after signing in some other way.
    var faceIdOffer: FaceIDOffer?
    /// The screenshots' scroll on "Your profile" to one of its cards.
    var profileScrollTo: String?

    /// How the tutorial was left.
    enum TutorialExit { case skip, signIn, register, shop }

    /// Puts the tutorial away for good — it is not shown again on its own —
    /// and goes where its last press asked: the sign-in form in the right
    /// mode, or the shop as it stands.
    func finishTutorial(_ exit: TutorialExit) {
        UserDefaults.standard.set(true, forKey: AppTutorial.seenKey)
        switch exit {
        case .register:
            authModePreset = .register
            selectedTab = .account
        case .signIn:
            authModePreset = .signIn
            selectedTab = .account
        case .skip, .shop:
            break
        }
        tutorialShowing = false
    }

    /// Opens the tutorial again from its first page.
    func showTutorial() {
        tutorialPage = 0
        tutorialShowing = true
    }
    /// The order screen opens with this sheet up — "track" or "refund" — for
    /// the list row's "Request a refund" and the screenshots' `track:` and
    /// `refund:` hooks.
    var orderSheet: String?
    /// `-NetLetOpen helpIssue:<reference>` (Debug, for the screenshots): the
    /// order's help sheet with an issue already chosen.
    var presetHelpIssue: String?
    /// The way to pay `payOnline:` opens the payment sheet on (screenshots only).
    var presetPayMethod: String?
    /// Checkout is on screen (`CheckoutView`): a guest who signs in from it
    /// keeps that checkout as it was when their bag joins the account's.
    var checkoutShowing = false
    /// `-NetLetOpen confirmOrder` (Debug, for the screenshots): checkout with
    /// "Confirm your order" up, once the bag and the address are read.
    var confirmOrderOnOpen = false
    /// `-NetLetOpen storeDelivery:<vendor id>` (Debug, for the screenshots):
    /// the cart with that store's delivery sheet up (0085).
    var storeDeliveryOnOpen: Int?
    private(set) var memberCode: String?
    /// Whether this account has joined the affiliate programme, a suspended
    /// member included — what decides whether "Join" is offered. Nil until
    /// asked, or when asking failed, so nothing is offered on a guess.
    private(set) var affiliateJoined: Bool?
    /// The gateway, holding one token for every conversation.
    let gateway: AIGateway
    /// The shop's conversation, kept while the app runs — the web keeps it
    /// for the tab — and emptied by New chat.
    let shopChat: ChatModel
    var chatOpen = false
    /// An answer finished while the conversation was closed.
    var chatUnread = false

    /// Whether the shop's conversations are drawn: only with a gateway behind
    /// them and the assistant switched on, since a button that can only
    /// apologise is worse than none.
    var assistantOn: Bool { ai?.chat == true }
    /// The one short message showing, top-centre under the header (`sonner`).
    private(set) var toastMessage: Toast?
    struct Toast: Identifiable, Equatable {
        let id = UUID()
        let text: String
        /// A press that takes back what was just done — the bag's Undo.
        var undo: (@MainActor () -> Void)? = nil

        static func == (lhs: Toast, rhs: Toast) -> Bool { lhs.id == rhs.id }
    }

    enum Tab: Hashable, CaseIterable {
        case home, categories, deals, account, cart
    }

    /// `language` is optional rather than defaulted: a default argument is
    /// evaluated outside the main actor, where `LanguageSettings` cannot be made.
    init(services: Services, language: LanguageSettings? = nil, cartDefaults: UserDefaults = .standard, isDemo: Bool = false) {
        self.services = services
        self.language = language ?? LanguageSettings()
        self.isDemo = isDemo
        // The demo holds no cookie: whoever its recordings answer is whoever it is.
        session = isDemo ? SessionModel(account: services.account, holdsSession: { true }) : SessionModel(account: services.account)
        cart = CartModel(service: services.cart, defaults: cartDefaults)
        profilePhoto = ProfilePhotoModel(account: services.account)
        saved = SavedModel(account: services.account, defaults: cartDefaults)
        viewed = RecentlyViewed(defaults: cartDefaults)
        comparison = Comparison(defaults: cartDefaults)
        shelf = HomeShelf(catalog: services.catalog, warm: HomeShelf.warmPhotos(resolve: services.configuration.resolve))
        groceries = GroceriesModel(api: services.api)
        // The recorded demo has no Secure Enclave to sign with: a phone that
        // pretends, so the screenshots show the tile and the card.
        faceID = isDemo ? FaceIDModel(keychain: DemoKeychain(), defaults: Self.demoFaceIDDefaults()) : FaceIDModel(keychain: SecureEnclaveKeychain(), defaults: cartDefaults)
        // The demo and the UI tests have no face to show: a phone that answers
        // as `-NetLetLockAnswers` says.
        let lockWords = self.language
        let lockPhone: AppLockAuthenticating = isDemo || UITestHooks.on ? StandInLock.fromLaunch() : DeviceOwnerLock()
        lock = AppLock(authenticator: lockPhone, reason: { lockWords.t("ios.appLock.reason") })
        signals = AccountSignals(api: services.api)
        accountHome = AccountHome(api: services.api, account: services.account, warm: AccountHome.warmPhotos(resolve: services.configuration.resolve))
        delivery = DeliveryModel(api: services.api, account: services.account, defaults: cartDefaults)
        savings = SavingsModel(api: services.api)
        reminders = StockReminders(api: services.api)
        let api = services.api
        let gateway = AIGateway(mint: { try await api.call(API.chatSession) })
        self.gateway = gateway
        let settings = self.language
        liveTracking = LiveTracking(api: api, language: settings, defaults: cartDefaults, isDemo: isDemo)
        widgetFeed = WidgetFeed(api: api, language: settings, isDemo: isDemo)
        shopChat = ChatModel(gateway: gateway, language: { settings.current })
        shopChat.onAnswered = { [weak self] in
            guard let self, !self.chatOpen else { return }
            self.chatUnread = true
        }
        // A code is quoted on the lines chosen for this checkout (`CartChoice`).
        savings.skip = { [weak cart] in cart?.skip ?? [] }
    }

    /// The demo's Face ID map, emptied at every launch, so one screenshot's
    /// key does not put a third tile on every sign-in picture after it.
    private static func demoFaceIDDefaults() -> UserDefaults {
        let name = "net.netlet.demo.face-id"
        let defaults = UserDefaults(suiteName: name) ?? .standard
        defaults.removePersistentDomain(forName: name)
        return defaults
    }

    /// A conversation about one product, the product page's own assistant.
    func productChat(_ product: Product) -> ChatModel {
        let settings = language
        return ChatModel(gateway: gateway, product: ProductBrief(product), language: { settings.current })
    }

    /// The help page's box: one question, one answer.
    func helpChat() -> ChatModel {
        let settings = language
        return ChatModel(gateway: gateway, single: true, language: { settings.current })
    }

    /// Opens the shop's conversation, about the product on screen when there is one.
    func openChat(about product: Product? = nil) {
        shopChat.product = product.map(ProductBrief.init)
        chatUnread = false
        chatOpen = true
    }

    /// The real server, or the recorded demo when a Debug build is launched
    /// with `-NetLetDemo YES` (`LaunchSwitches`; a release is always the server).
    static func live(arguments: [String] = ProcessInfo.processInfo.arguments) -> AppModel {
        let configuration = APIConfiguration.current()
        let demo = LaunchSwitches.demo(arguments: arguments)
        // `-NetLetDemoAs shopper` answers as a signed-in shopper who also runs a store.
        let transport: HTTPTransport = demo ? DemoTransport(variant: LaunchSwitches.string("NetLetDemoAs")) : URLSessionTransport()
        // The real network sends the reads asked together as one request
        // (`ReadBatch`); the demo answers one recorded address at a time.
        let client = TRPCClient(configuration: configuration, transport: transport, memory: demo ? nil : .shared, batching: !demo)
        return AppModel(services: Services(client: client), isDemo: demo)
    }

    /// Who is signed in and what is in the bag, asked together at launch.
    func start() async {
        async let session: Void = self.session.restore()
        async let cart: Void = self.cart.restore()
        async let features: Void = loadFeatures()
        _ = await (session, cart, features)
        if self.session.isSignedIn {
            await linkAccount()
        } else if !self.session.isUnreachable {
            // A guest's widgets say to sign in, in the app's language.
            await widgetFeed.refresh(signedIn: false)
        }
        #if DEBUG
        openScreen(LaunchSwitches.open)
        #endif
    }

    /// A screen to start on, for development and the screenshots CI takes:
    /// `-NetLetOpen product:basmati-rice-5kg`, `search:rice`, `checkout`,
    /// `orders`, `categories`, `newListing`… Debug builds only; a release ignores it.
    func openScreen(_ target: String?) {
        guard let target, !target.isEmpty else { return }
        let parts = target.split(separator: ":", maxSplits: 1).map(String.init)
        let value = parts.count > 1 ? parts[1] : nil
        switch parts[0] {
        case "department":
            selectedTab = .categories
            // A department the shop does not show (Grocery, for now) is the whole shop.
            categoriesPath = NavigationPath([Route.department(slug: ReferenceData.shared.hiddenFromShop(value) ? nil : value)])
        case "chat":
            // `chat:product-handle` opens it about that product, on its page.
            if let value {
                selectedTab = .home
                homePath = NavigationPath([Route.product(handle: value)])
            }
            openChat()
        case "categories":
            // `categories:electronics` opens that department onto its subcategories.
            selectedTab = .categories
            categoriesOpen = value
        case "subcategory":
            // `subcategory:electronics/phones`, the department narrowed to it.
            let pieces = (value ?? "").split(separator: "/").map(String.init)
            if pieces.count == 2 {
                selectedTab = .categories
                categoriesPath = NavigationPath([Route.subcategory(department: pieces[0], sub: pieces[1])])
            }
        case "browseSheet":
            // `browseSheet:all/sort`, `browseSheet:electronics/price` — a shelf with
            // its sort, every filter ("all") or one group's sheet up — and
            // `browseSheet:electronics/phones/all`, a subcategory's.
            let pieces = (value ?? "").split(separator: "/").map(String.init)
            guard pieces.count == 2 || pieces.count == 3 else { return }
            selectedTab = .categories
            browseSheetStart = pieces[pieces.count - 1]
            let department: Route = .department(slug: pieces[0] == "all" ? nil : pieces[0])
            categoriesPath = NavigationPath([pieces.count == 3 ? Route.subcategory(department: pieces[0], sub: pieces[1]) : department])
        case "compare":
            // `compare:49,50`, those products side by side.
            selectedTab = .home
            homePath = NavigationPath([Route.compare(ids: CompareRules.fromLink(value))])
        case "refurbished":
            // `refurbished`, or `refurbished:electronics` for one department of it.
            selectedTab = .categories
            categoriesPath = NavigationPath([Route.refurbished(department: value)])
        case "deals":
            // The Deals tab, its shelves drawn.
            selectedTab = .deals
        case "dealsUnwrap":
            // The Deals tab with its ribbon at rest, the bow tied, for a picture.
            selectedTab = .deals
            dealsUnwrapFrozen = 0.9
        case "stores":
            selectedTab = .home
            homePath = NavigationPath([Route.stores])
        case "store":
            guard let value else { return }
            selectedTab = .home
            homePath = NavigationPath([Route.store(slug: value)])
        case "product":
            guard let value else { return }
            selectedTab = .home
            homePath = NavigationPath([Route.product(handle: value)])
        case "groceries":
            // NetLet Groceries, as the home page's grocery button opens it;
            // `groceries:categories` its categories on the Categories tab.
            selectedTab = value == "categories" ? .categories : .home
            inGroceries = true
        case "tabBarAway":
            // The home page with the tab bar slid away, as a scroll down leaves
            // it — the picture that says the slide moves the bar on this iOS.
            selectedTab = .home
            Task {
                try? await Task.sleep(for: .seconds(4))
                if let ride = TabBarSlide.slide(away: true, animated: false) { tabBarRide = ride }
            }
        case "photos", "zoom":
            // Every photo of a product, or one of them full screen.
            guard let value else { return }
            selectedTab = .home
            photoViewerStart = parts[0] == "zoom" ? .zoom : .photos
            homePath = NavigationPath([Route.product(handle: value)])
        case "preview":
            // The sheet a hold on a card opens, over the home page.
            guard let value else { return }
            selectedTab = .home
            Task {
                if let found = try? await services.catalog.product(handle: value, language: language.current) { previewing = found }
            }
        case "search":
            selectedTab = .home
            homePath = NavigationPath([Route.search(query: value ?? "")])
        case "searchOpen":
            selectedTab = .home
            searchText = value ?? ""
            searchOpen = true
        case "saved":
            selectedTab = .account
            accountPath = NavigationPath([Route.saved])
        case "cart":
            selectedTab = .cart
        case "checkout":
            selectedTab = .cart
            cartPath = NavigationPath([Route.checkout])
        case "checkoutFoot":
            selectedTab = .cart
            checkoutFootOnOpen = true
            cartPath = NavigationPath([Route.checkout])
        case "confirmOrder":
            selectedTab = .cart
            confirmOrderOnOpen = true
            cartPath = NavigationPath([Route.checkout])
        case "storeDelivery":
            selectedTab = .cart
            storeDeliveryOnOpen = value.flatMap(Int.init)
        case "orderPlaced":
            selectedTab = .cart
            cartPath = NavigationPath([Route.orderPlaced(reference: value ?? "NL-20261103-QRTVW")])
        case "account":
            selectedTab = .account
        case "signup":
            // The signed-out Profile tab on creating an account.
            selectedTab = .account
            authModePreset = .register
        case "phone":
            // The signed-out Profile tab on "Continue with phone number".
            selectedTab = .account
            phoneSignInPreset = value ?? "number"
        case "codeSignIn":
            // The signed-out Profile tab signing in with an emailed code.
            selectedTab = .account
            codeSignInPreset = value ?? "choice"
        case "faceId":
            // The signed-out Profile tab with an address this phone has a Face ID key for.
            selectedTab = .account
            faceID.adoptDemoKey(for: "noura@shop.test")
            faceIdSignInPreset = true
        case "faceIdOffer":
            // "Sign in faster with Face ID?" over the Profile tab, signed in.
            selectedTab = .account
            faceIdOffer = FaceIDOffer(email: "noura@shop.test", kind: .faceID)
        case "faceIdCard":
            // "Your profile" scrolled to its Face ID card, on for this phone.
            selectedTab = .account
            faceID.adoptDemoKey(for: session.user?.email ?? "noura@shop.test")
            profileScrollTo = "faceId"
            accountPath = NavigationPath([Route.profile])
        case "signedInDevices":
            // "Your profile" scrolled to where the account is signed in.
            selectedTab = .account
            profileScrollTo = "signedInDevices"
            accountPath = NavigationPath([Route.profile])
        case "orders":
            selectedTab = .account
            accountPath = NavigationPath([Route.orders])
        case "orderFilters":
            selectedTab = .account
            orderFiltersStart = true
            accountPath = NavigationPath([Route.orders])
        case "frequent":
            selectedTab = .account
            accountPath = NavigationPath([Route.frequent])
        case "addPayment":
            selectedTab = .account
            addPaymentStart = true
            accountPath = NavigationPath([Route.payments])
        case "autoPurchase":
            selectedTab = .account
            accountPath = NavigationPath([Route.autoPurchase])
        case "helpIssue":
            // The help sheet with "Damaged or defective" chosen: the answer from the order and its act.
            guard let value else { return }
            selectedTab = .account
            orderSheet = "help"
            presetHelpIssue = "damaged"
            accountPath = NavigationPath([Route.orders, Route.order(reference: value)])
        case "payOnline":
            // The payment sheet with KNET chosen: the test page's note and Pay.
            guard let value else { return }
            selectedTab = .account
            orderSheet = "payment"
            presetPayMethod = "knet"
            accountPath = NavigationPath([Route.orders, Route.order(reference: value)])
        case "orderChosen":
            // The order with every item chosen: the bar of what they allow.
            guard let value else { return }
            selectedTab = .account
            orderSheet = "chooseAll"
            accountPath = NavigationPath([Route.orders, Route.order(reference: value)])
        case "order", "track", "refund", "rate", "warranty", "modify", "help", "orderAddress", "orderPayment", "receipt":
            // `track:`, `refund:`, `rate:`, `warranty:`, `modify:`, `help:`,
            // `orderAddress:` and `orderPayment:` open the order with that sheet up;
            // `receipt:` with its receipt made and shown in Quick Look.
            guard let value else { return }
            selectedTab = .account
            orderSheet = parts[0] == "order" ? nil : parts[0] == "orderAddress" ? "address" : parts[0] == "orderPayment" ? "payment" : parts[0]
            accountPath = NavigationPath([Route.orders, Route.order(reference: value)])
        case "profile":
            selectedTab = .account
            accountPath = NavigationPath([Route.profile])
        case "sell":
            selectedTab = .account
            if session.seller?.inPortal == true { accountPath = NavigationPath([Route.portal("/admin")]) }
        case "portal":
            // `portal:/admin/orders` — a page of the portal, over its front page;
            // `#catalogues` after a product's editor opens that section.
            selectedTab = .account
            let address = (value ?? "/admin").split(separator: "#", maxSplits: 1).map(String.init)
            let page = address.first ?? "/admin"
            editorSectionOnOpen = address.count > 1 ? address[1] : nil
            accountPath = NavigationPath(page == "/admin" ? [Route.portal("/admin")] : [Route.portal("/admin"), Route.portal(page)])
        case "copilot":
            // The portal's front page with the co-pilot's sheet up.
            selectedTab = .account
            copilotOnOpen = true
            accountPath = NavigationPath([Route.portal("/admin")])
        case "newListing":
            guard session.seller?.isStoreMember == true else { return }
            selectedTab = .account
            accountPath = NavigationPath([Route.listings, Route.newListing])
        case "address":
            // `address:pin` or `address:confirm` — a new address in the book,
            // on its map or at "Is this your address?"; `address:edit` — a
            // saved one opened for editing, its pin on the map.
            addressStep = value ?? "pin"
            openAccount(.addresses)
        case "section":
            // `section:addresses` — any account section, by its web address.
            guard let value, let route = Route.from(link: "/account/\(value)") else { return }
            openAccount(route)
        case "wishlist":
            guard let id = value.flatMap(Int.init) else { return }
            accountPath = NavigationPath([Route.wishlists, Route.wishlist(id: id)])
            selectedTab = .account
        case "page":
            // `page:help`, `page:terms`, `page:guides/how-to-return-an-item` — a footer page, by its web address.
            guard let value, let route = Route.from(link: "/\(value)") else { return }
            selectedTab = .home
            homePath = NavigationPath([route])
        case "supportThread":
            guard let id = value.flatMap(Int.init) else { return }
            accountPath = NavigationPath([Route.help, Route.supportThread(id: id)])
            selectedTab = .account
        default:
            selectedTab = .home
        }
    }

    /// Opens a screen on top of the tab that is showing — the way a link on
    /// the web opens a page from wherever the shopper is.
    func push(_ route: Route) {
        append(route)
    }

    /// A product opened from its card: the page grows out of the card's photo.
    func push(card opening: CardOpening) {
        append(opening)
    }

    /// Onto the stack of the tab that is showing.
    private func append<Value: Hashable>(_ value: Value) {
        switch selectedTab {
        case .home: homePath.append(value)
        case .account: accountPath.append(value)
        case .cart: cartPath.append(value)
        case .categories: categoriesPath.append(value)
        case .deals: dealsPath.append(value)
        }
    }

    /// The heart, wherever it is drawn — the web's `toggleSaved`. An empty
    /// heart asks first, on the owner's word: **Saved items or a wishlist?**,
    /// and for a wishlist which one (`WishSheet`) — a guest too, who is asked
    /// to sign in for a wishlist. A filled one comes off the lists and out of
    /// Saved if it is on a list, and out of Saved otherwise — after asking
    /// whether the shopper is sure (`RemovalQuestion`). With wishlists
    /// switched off it saves without asking.
    func heart(_ product: Product) async {
        let name = "\u{2068}\(product.title)\u{2069}"
        if saved.isHearted(product.id) {
            // A filled heart asks before it takes anything away, on the owner's word.
            let onLists = session.isSignedIn && saved.wished.contains(product.id)
            guard await RemovalQuestion.unheart(product.title, wished: onLists, language) else { return }
            // Said only once it took: a refusal is said as one, the heart
            // as it was.
            if onLists {
                guard await saved.unwish(product.id) else { return heartRefused() }
                toast(language.t("wish.unwished", ["name": name]))
            } else {
                guard await saved.unsave(product.id) else { return heartRefused() }
                toast(language.t("saved.removed", ["name": name]))
            }
        } else if features.isOn("wishlists") {
            wishAsking = WishTarget(productId: product.id, title: product.title)
        } else {
            guard await saved.save(product.id) else { return heartRefused() }
            Haptics.chose(true)
            toast(language.t("saved.savedForLater", ["name": name]))
        }
    }

    /// A heart the shop refused: two taps and the bag's own sentence for a
    /// press that did not take.
    private func heartRefused() {
        Haptics.refused()
        toast(language.t("cart.updateFailed"))
    }

    /// Says something briefly — a heart saved, an add that failed — and takes
    /// it away again.
    func toast(_ text: String, undo: (@MainActor () -> Void)? = nil) {
        let shown = Toast(text: text, undo: undo)
        toastMessage = shown
        Task {
            // Longer with an Undo, so there is time to reach it.
            try? await Task.sleep(for: .seconds(undo == nil ? 2.6 : 5))
            if toastMessage == shown { toastMessage = nil }
        }
    }

    /// Puts the toast away — once its Undo has been pressed.
    func dismissToast() { toastMessage = nil }

    /// A link on the site, opened in the app: a shopping screen, or an
    /// account screen for somebody signed in, on the tab that is showing, so
    /// Back returns to the page it was opened from — on the owner's word; it
    /// used to switch to the Profile tab, where Back led to the account's home.
    /// The seller's tools still open on the Profile tab, and a guest is shown
    /// the sign-in there.
    func open(_ route: Route) {
        switch route {
        case .orders, .order, .profile, .addresses, .preferences, .notifications, .wishlists, .wishlist, .offers,
             .reviews, .help, .supportThread, .wallet, .payments, .affiliate, .subscriptions, .autoPurchase, .invoice, .frequent:
            if session.isSignedIn { push(route) } else { openAccount(route) }
        case .listings, .newListing, .portal:
            if selectedTab == .account { accountPath.append(route) } else { openAccount(route) }
        case .checkout:
            openCheckout()
        case .tab(let tab):
            // The tab's first screen, as a press on it from another tab gives.
            selectedTab = tab
            select(tab)
        default:
            push(route)
        }
    }

    /// Where a finished form leads, in the form's place, so Back does not
    /// return to a form already sent — a store just opened, for one.
    func replace(with route: Route) {
        if selectedTab == .account, !accountPath.isEmpty {
            accountPath.removeLast()
            accountPath.append(route)
        } else {
            open(route)
        }
    }

    /// A screen of the account, on the Profile tab, from anywhere — or the
    /// account's home with none.
    func openAccount(_ route: Route?) {
        accountPath = route.map { NavigationPath([$0]) } ?? NavigationPath()
        selectedTab = .account
    }

    /// One opening of a product's page, counted for its store (migration 0084):
    /// the app, where it was opened from, and whether this phone has counted
    /// it today. Never in the recorded demo, a test or a screenshot run, and a
    /// count that fails says nothing.
    func countView(productId: String, source: String) {
        guard !isDemo, !UITestHooks.on, LaunchSwitches.open == nil, let id = Int(productId) else { return }
        let first = ViewCounting.markCounted(productId)
        let api = services.api
        Task { _ = try? await api.call(API.recordView, .init(productId: id, channel: "app", source: source, firstToday: first)) }
    }

    /// The logo's press: home, from the top of its own stack.
    func goHome() {
        homePath = NavigationPath()
        selectedTab = .home
    }

    /// The grocery button's press (`GroceriesSwitch`): NetLet Groceries on the
    /// home tab, or back to NetLet, from the top of the tab's own stack.
    /// Leaving forgets the aisle and the words typed, so coming back opens on
    /// every grocery.
    func switchGroceries(_ on: Bool) {
        homePath = NavigationPath()
        inGroceries = on
        if !on {
            groceries.term = ""
            groceries.aisle = nil
        }
    }

    /// A grocery category's press on the Categories tab: NetLet Groceries on
    /// the home tab, narrowed to it, or every grocery with none.
    func openGroceries(_ aisle: String?) {
        homePath = NavigationPath()
        inGroceries = true
        groceries.term = ""
        groceries.aisle = aisle
        groceriesOpened += 1
        selectedTab = .home
    }

    /// The Categories tab, opened on one department — its subcategories
    /// unfolded under its tile — or with none open: the home page's category
    /// tiles, on the owner's word ("when choosing a category in the homepage,
    /// it should redirect you to the category page choosing that specific
    /// category"). Anything pushed on that tab is put away first, so the page
    /// itself is what shows; an empty preset closes what was open.
    func openCategories(_ slug: String?) {
        categoriesPath = NavigationPath()
        selectedTab = .categories
        categoriesOpen = slug ?? ""
    }

    /// A tab's press: that tab, or the top of it when it is already showing,
    /// as a phone's own tab bars do.
    func select(_ tab: Tab) {
        if selectedTab == tab {
            switch tab {
            case .home: homePath = NavigationPath()
            case .account: accountPath = NavigationPath()
            case .cart: cartPath = NavigationPath()
            case .categories: categoriesPath = NavigationPath()
            case .deals: dealsPath = NavigationPath()
            }
        }
        selectedTab = tab
        // A press on Deals plays its unwrap the first time after the app is
        // opened, and again every twentieth press, whichever tab it came from.
        if tab == .deals {
            dealsPresses += 1
            if DealsUnwrapRule.plays(press: dealsPresses) {
                dealsUnwrapAt = Date()
                dealsUnwrap += 1
            }
        }
    }

    /// The app went to the background.
    func appLeft(at now: Date = Date()) {
        leftAt = now
        // Off screen, the cards and the order widget are kept current by background refreshes.
        liveTracking.stopFollowing()
        liveTracking.scheduleRefresh(alsoFor: widgetFeed.followsAnOrder)
    }

    /// The app came back: after long enough away it has been opened again, and
    /// the next press on Deals plays its unwrap.
    func appReturned(at now: Date = Date()) {
        if let leftAt, DealsUnwrapRule.opensAfresh(awayFor: now.timeIntervalSince(leftAt)) { dealsPresses = 0 }
        leftAt = nil
        // What could not be read — offline at launch, the server down — is
        // asked again on the way back, the web's reconnect and refocus.
        if session.isUnreachable || cart.unread || saved.unread || delivery.bookError != nil || !featuresRead {
            Task { await self.readAgainWhatFailed() }
        }
        // Back in the foreground, where a new order on its way can start its card.
        if session.isSignedIn {
            Task { await self.followOrdersOnTheirWay() }
        } else if !session.isUnreachable {
            Task { await self.widgetFeed.refresh(signedIn: false) }
        }
    }

    /// The Lock Screen brought in line with the orders on their way, and kept
    /// so while the app stays open (`LiveTracking`).
    func followOrdersOnTheirWay() async {
        await liveTracking.sync(signedIn: session.isSignedIn, canStart: true)
        liveTracking.follow()
        await widgetFeed.refresh(signedIn: session.isSignedIn)
    }

    /// A background refresh iOS gave the app, for the cards on the Lock
    /// Screen and the order widget on the home screen.
    func refreshLiveTrackingInBackground() async {
        await widgetFeed.refresh(signedIn: session.isSignedIn, force: true)
        await liveTracking.refreshInBackground(alsoFor: widgetFeed.followsAnOrder)
    }

    /// A press on a Lock Screen card or a widget: `netlet:///account/orders?order=…`,
    /// opened as the site's own link would be.
    func openLink(_ url: URL) {
        guard url.scheme == OrderActivityLink.scheme else { return }
        // As it was written: a query decoded here would lose the "&" and the "%" inside its own values.
        let link = url.path(percentEncoded: true) + (url.query(percentEncoded: true).map { "?\($0)" } ?? "")
        guard let route = Route.from(link: link) else { return }
        open(route)
    }

    /// Who is signed in, the bag, the hearts, the address book and the shop's switches, each asked again
    /// only if it could not be read, the way `start` asks them; and, once an
    /// account is found, everything that follows from it. The Profile tab's
    /// Try again, and the app coming back to the foreground.
    func readAgainWhatFailed() async {
        guard !readingAgain else { return }
        readingAgain = true
        defer { readingAgain = false }
        let whoUnknown = session.isUnreachable
        let who: Task<Void, Never>? = whoUnknown ? Task { await self.session.restore() } : nil
        let bag: Task<Void, Never>? = cart.unread ? Task { await self.cart.restore() } : nil
        let switches: Task<Void, Never>? = featuresRead ? nil : Task { await self.loadFeatures() }
        await who?.value
        await bag?.value
        await switches?.value
        if whoUnknown, session.isSignedIn {
            await linkAccount()
        } else {
            if saved.unread { await saved.adoptAccount() }
            if session.isSignedIn, delivery.bookError != nil { await delivery.refresh(signedIn: true) }
        }
    }

    /// The search the header's field sends: its results page, on the tab
    /// that is showing, and the words remembered for the field.
    func search(_ words: String) {
        let trimmed = words.trimmingCharacters(in: .whitespacesAndNewlines)
        searchOpen = false
        guard !trimmed.isEmpty else { return }
        Haptics.play(.searching)
        searchText = trimmed
        push(.search(query: trimmed))
    }

    /// The account just proved: it takes on its stored language, claims the
    /// bag on this device, and adopts the account's own bag when it has one.
    func signedIn(_ user: User) async {
        await session.adopt(user)
        authPresented = false
        await linkAccount()
        if let pending = reminders.afterSignIn {
            reminders.afterSignIn = nil
            await setReminder(productId: pending.productId, title: pending.title, on: true)
        }
        if let pending = wishAfterSignIn {
            wishAfterSignIn = nil
            // Once the sign-in sheet has gone.
            try? await Task.sleep(for: .milliseconds(450))
            wishAsking = pending
            return
        }
        await offerFaceID(to: user)
    }

    /// "Sign in faster with Face ID?" — asked once per address, after signing
    /// in some other way, where the phone has Face ID set up, this address has
    /// no key on it yet, and NetLet can keep one (`ready`, after migration
    /// 0078). Never in the recorded demo, where nobody signs in for real.
    private func offerFaceID(to user: User) async {
        guard !isDemo, let email = user.email, case .ready(let kind) = faceID.state,
              !faceID.isOn(for: email), !faceID.declined(email) else { return }
        guard let keys = try? await services.account.biometricKeys(), keys.ready else { return }
        // Once the sign-in sheet has gone.
        try? await Task.sleep(for: .milliseconds(450))
        guard session.user?.email == email else { return }
        faceIdOffer = FaceIDOffer(email: email, kind: kind)
    }

    /// Turns Face ID on for `email` on this phone — the offer's button and the
    /// card's — and makes it the way the next sign-in opens on. Answers whether it took.
    func turnOnFaceID(email: String) async -> Bool {
        guard let kind = faceID.kind else { return false }
        let name = language.t(kind.nameKey)
        do {
            try await faceID.turnOn(email: email, account: services.account, reason: language.t("ios.biometric.setupPrompt", ["kind": name]))
            UserDefaults.standard.set(AuthViewModel.SignInMethod.faceID.rawValue, forKey: AuthViewModel.methodKey)
            Haptics.succeeded()
            toast(language.t("ios.biometric.turnedOn", ["kind": name]))
            return true
        } catch BiometricFailure.cancelled {
            return false
        } catch BiometricFailure.unavailable, BiometricFailure.changed {
            Haptics.refused()
            toast(language.t("ios.biometric.unavailable", ["kind": name]))
            return false
        } catch {
            Haptics.refused()
            let failure = APIError.from(error)
            if failure != .cancelled { toast(language.t(failure.messageKey(knownKey: Phrasebook.shared.has))) }
            return false
        }
    }

    /// Buy now: the item is in the bag like any other, and the bag is skipped
    /// on the way to checkout — leaving checkout finds it waiting. Handed the
    /// variant being bought, that line alone is chosen (`CartChoice`), so
    /// "Buy 3 now" buys those three and not the rest of the bag.
    func openCheckout(buying variantId: String? = nil) {
        if let variantId { cart.chooseOnly([], variantId: variantId) }
        cartPath = NavigationPath([Route.checkout])
        selectedTab = .cart
    }

    /// The switches, asked at launch; a switch that cannot be read stays on,
    /// since the server refuses regardless.
    func loadFeatures() async {
        async let states = try? services.api.call(API.features)
        async let available = try? services.api.call(API.aiAvailable)
        async let photo = try? services.api.call(API.photoAvailable)
        async let policy = try? services.api.call(API.returnPolicy)
        if let states = await states {
            features = states
            featuresRead = true
        }
        if let days = await policy?.returnWindowDays, days > 0 { returnWindowDays = days }
        ai = await available ?? AIAvailability(chat: false, catalog: false)
        photoSearchReady = await photo?.available ?? false
    }

    /// Asks again whether this account's links earn: on sign-in, and after
    /// joining or being suspended.
    func refreshMemberCode() async {
        guard session.isSignedIn else { memberCode = nil; affiliateJoined = nil; return }
        do {
            let answer = try await services.api.call(API.memberCode)
            memberCode = answer?.code
            affiliateJoined = answer?.joined ?? false
        } catch {
            memberCode = nil
            affiliateJoined = nil
        }
    }

    func signOut() async {
        // The next person to sign in on this phone is not held to this lock.
        lock.turnOff()
        liveTracking.stopFollowing()
        await liveTracking.endAll()
        widgetFeed.signedOut()
        memberCode = nil
        affiliateJoined = nil
        signals.clear()
        accountHome.forget()
        delivery.signedOut()
        profilePhoto.signedOut()
        await session.signOut()
        cart.forget()
        saved.signedOut()
        reminders.signedOut()
        accountPath = NavigationPath()
    }

    /// Switches the language, and writes it to the account so the web and
    /// another device follow — a stored language is the shopper's choice.
    /// The day's rates for the display currency (`commerce.currencyRates`);
    /// the reference table stands until they come, and when they do not.
    func refreshRates() async {
        guard language.currency != CurrencyTable.shop,
              let answer = try? await services.api.call(API.currencyRates) else { return }
        language.rates.merge(answer.rates) { _, new in new }
    }

    func setLanguage(_ next: Language) {
        language.set(next)
        // The widgets' words follow, and an order's are composed again in it.
        let signedIn = session.isSignedIn
        Task { await self.widgetFeed.refresh(signedIn: signedIn, force: true) }
        guard session.isSignedIn else { return }
        Task { try? await services.account.saveLanguage(next) }
    }

    /// Everything that follows from who is signed in, asked side by side:
    /// it was ten reads one after another, at every launch and every sign-in,
    /// and the Profile tab waited behind them. Only the bag waits for the
    /// account's language, which its titles are read in.
    private func linkAccount() async {
        let heartsBefore = saved.hearted
        let bag = Task {
            if let stored = try? await self.services.account.profile(), let locale = stored.locale.flatMap(Language.init(rawValue:)) {
                self.language.set(locale)
            }
            if let profile = try? await self.services.account.claimCart(self.cart.cartId, language: self.language.current) {
                // A guest's bag joins the account's (`cartMerge.ts`); one signed
                // in from checkout keeps that checkout as it was.
                let atCheckout = self.checkoutShowing
                await self.cart.adopt(cartId: profile.cartId, merged: profile.merged, atCheckout: atCheckout)
                if let merged = profile.merged, merged.accountHadLines {
                    self.toast(self.language.t(atCheckout ? "cart.mergedAside" : "cart.mergedIn"))
                }
            }
        }
        let hearts = Task { await self.saved.adoptAccount() }
        let addresses = Task { await self.delivery.refresh(signedIn: true) }
        let account = Task { await self.warmAccount(force: true) }
        await bag.value
        await hearts.value
        await addresses.value
        await account.value
        // The device's hearts joined the account's while the tiles were
        // asked for: the Saved tile shows the account's.
        if saved.hearted != heartsBefore { await accountHome.reloadSaved(ids: saved.hearted, language: language.current) }
        await followOrdersOnTheirWay()
    }

    /// What the Profile tab draws — the counts waiting, the photo, the
    /// member's code and the tiles (`AccountHome`) — asked at once, and not
    /// again within `AccountHome.freshFor` unless `force`.
    func warmAccount(force: Bool = false) async {
        guard let user = session.user else { return }
        if !force, accountHome.isFresh(for: user.id) { return }
        let waiting = Task { await self.signals.refresh() }
        let photo = Task { await self.profilePhoto.load() }
        let member = Task { await self.refreshMemberCode() }
        let home = Task {
            await self.accountHome.load(userId: user.id, savedIds: self.saved.hearted, language: self.language.current, affiliatesOn: self.features.isOn("affiliates"))
        }
        await waiting.value
        await photo.value
        await member.value
        await home.value
    }
}

/// Where a product page's photo viewer starts.
enum PhotoViewerStart: Identifiable {
    case photos, zoom

    var id: Self { self }
}

/// What the search opens on when the header's field is not what was pressed.
enum SearchStart {
    case voice, photo
}


/// The offer after signing in: which address, and Face ID or Touch ID.
struct FaceIDOffer: Identifiable, Equatable {
    let email: String
    let kind: BiometryKind
    var id: String { email }
}
