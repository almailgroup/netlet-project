package com.netlet.marketplace.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import com.netlet.marketplace.ui.components.CyclingExample
import com.netlet.marketplace.ui.components.pageEnter
import com.netlet.marketplace.ui.components.pageExit
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.ui.account.OrderScreen
import com.netlet.marketplace.ui.account.OrdersScreen
import com.netlet.marketplace.ui.account.ProfileTab
import com.netlet.marketplace.ui.cart.CartScreen
import com.netlet.marketplace.ui.checkout.CheckoutScreen
import com.netlet.marketplace.ui.categories.CategoriesScreen
import com.netlet.marketplace.ui.categories.DepartmentScreen
import com.netlet.marketplace.ui.components.CountBadge
import com.netlet.marketplace.ui.components.TabIconImage
import com.netlet.marketplace.ui.components.assetBitmap
import com.netlet.marketplace.ui.home.HomeScreen
import com.netlet.marketplace.ui.product.ProductScreen
import com.netlet.marketplace.ui.search.SearchScreen
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import java.net.URLEncoder

/** The five tabs, in the owner's order: Home, Categories, Deals, Profile, Cart. */
enum class Tab(val route: String, val icon: String, val label: String) {
    HOME("home", "home", "nav.home"),
    CATEGORIES("categories", "categories", "nav.categories"),
    DEALS("deals", "deals", "nav.deals"),
    PROFILE("profile", "profile", "nav.profile"),
    CART("cart", "cart", "nav.cart"),
}

/** How a screen moves on: the shop's own places, said once for every screen. */
class Go(private val nav: NavHostController) {
    fun product(handle: String) = nav.navigate("product/${enc(handle)}")
    /** A department or one of its subcategories; [view] opens it narrowed to what is on offer (`offer`) or newest first (`newest`). */
    fun department(slug: String, sub: String? = null, view: String? = null) = nav.navigate(
        "department/${enc(slug)}" + listOfNotNull(sub?.let { "sub=${enc(it)}" }, view?.let { "view=$it" })
            .let { if (it.isEmpty()) "" else "?" + it.joinToString("&") },
    )
    fun search(term: String? = null, department: String? = null) =
        nav.navigate("search" + (term?.let { "?q=${enc(it)}" + (department?.let { slug -> "&dept=${enc(slug)}" } ?: "") } ?: ""))
    /** A season's or an occasion's page (`/category/all?occasion=`). */
    fun occasion(slug: String) = nav.navigate("occasion/${enc(slug)}")
    fun stores() = nav.navigate("stores")
    /** Products side by side (`/compare`); none named is this phone's own comparison. */
    fun compare(ids: List<String> = emptyList()) = nav.navigate("compare" + if (ids.isEmpty()) "" else "?ids=${enc(ids.joinToString(","))}")
    fun store(slug: String) = nav.navigate("store/${enc(slug)}")
    /**
     * A tab's press: the tab, with the pages it had when it was left. **Home
     * never restores**: it is the start destination, and popping up to it with
     * `saveState` files what was above it under Home itself when nothing has
     * been filed there yet, so restoring Home put back the very page being
     * left — on a fresh launch a product or "View all" opened from the home
     * page could not be left by the Home tab.
     */
    fun tab(tab: Tab) = nav.navigate(tab.route) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = tab != Tab.HOME
    }
    fun orders() = nav.navigate("orders")
    fun order(reference: String, replaceCheckout: Boolean = false) = nav.navigate("order/${enc(reference)}") {
        if (replaceCheckout) popUpTo("checkout") { inclusive = true }
    }
    fun checkout() = nav.navigate("checkout")
    fun saved(wishlists: Boolean = false) = nav.navigate(if (wishlists) "saved-wishlists" else "saved")
    fun brands() = nav.navigate("brands")
    /** Everything of one brand on the shelf. */
    fun brand(name: String) = nav.navigate("brand/${enc(name)}")
    fun refurbished(department: String? = null) = nav.navigate("refurbished" + (department?.let { "?dept=${enc(it)}" } ?: ""))
    fun gifts() = nav.navigate("gifts")
    fun gift(token: String) = nav.navigate("gift/${enc(token)}")
    fun addresses() = nav.navigate("addresses")
    fun notices() = nav.navigate("notices")
    fun profileDetails() = nav.navigate("profile-details")
    fun wishlist(id: Int) = nav.navigate("wishlist/$id")
    fun wallet() = nav.navigate("wallet")
    fun payments() = nav.navigate("payments")
    fun returns() = nav.navigate("returns")
    fun help() = nav.navigate("help")
    fun helpCentre() = nav.navigate("help-centre")
    /** The shop's guides, and one by its address. */
    fun guides() = nav.navigate("guides")
    /** One of the three documents: `terms`, `privacy` or `sellers`. */
    fun legal(document: String) = nav.navigate("legal/${enc(document)}")
    fun returnsPolicy() = nav.navigate("returns-policy")
    /** Opening a store: the seller application (`/sell`). */
    fun sell() = nav.navigate("sell")
    fun guide(slug: String) = nav.navigate("guide/${enc(slug)}")
    fun supportThread(id: Int) = nav.navigate("support/$id")
    fun preferences() = nav.navigate("preferences")
    fun frequent() = nav.navigate("frequent")
    fun history() = nav.navigate("history")
    fun priceRequests() = nav.navigate("price-requests")
    fun subscriptions() = nav.navigate("subscriptions")
    fun autoPurchases() = nav.navigate("auto-purchase")
    fun affiliate() = nav.navigate("affiliate")
    /** An invoice or credit note by its number, and the public page that checks one. */
    fun invoice(number: String) = nav.navigate("invoice/${enc(number)}")
    fun verifyInvoice(number: String, code: String) = nav.navigate("invoice-verify/${enc(number)}?code=${enc(code)}")
    /** A portal page by the web address that names it (`/admin/orders?view=toDo`). */
    fun portal(path: String = "/admin") = nav.navigate("portal?path=${enc(path)}")
    /** A portal page in place of the one showing, so Back skips a form that is done (a store just opened). */
    fun replacePortal(path: String) {
        nav.popBackStack()
        nav.navigate("portal?path=${enc(path)}")
    }
    fun back() = nav.popBackStack()

    /** The page a link names (`AppLink.parse`): a notice's, an answer's, or a `netlet://` link from outside. */
    fun open(link: com.netlet.marketplace.model.AppLink) {
        when (link) {
            is com.netlet.marketplace.model.AppLink.Tab -> tab(Tab.entries.firstOrNull { it.route == link.name } ?: Tab.HOME)
            is com.netlet.marketplace.model.AppLink.Product -> product(link.handle)
            is com.netlet.marketplace.model.AppLink.Department ->
                department(link.slug ?: "all", link.sub, if (link.onOffer) "offer" else if (link.newest) "newest" else null)
            is com.netlet.marketplace.model.AppLink.Search -> search(link.query.ifEmpty { null }, link.department)
            com.netlet.marketplace.model.AppLink.Orders -> orders()
            is com.netlet.marketplace.model.AppLink.Order -> order(link.reference)
            com.netlet.marketplace.model.AppLink.Returns -> returns()
            com.netlet.marketplace.model.AppLink.Checkout -> checkout()
            is com.netlet.marketplace.model.AppLink.Saved -> saved(link.wishlists)
            com.netlet.marketplace.model.AppLink.Brands -> brands()
            is com.netlet.marketplace.model.AppLink.Compare -> compare(link.ids)
            is com.netlet.marketplace.model.AppLink.Brand -> brand(link.name)
            is com.netlet.marketplace.model.AppLink.Refurbished -> refurbished(link.department)
            com.netlet.marketplace.model.AppLink.Gifts -> gifts()
            is com.netlet.marketplace.model.AppLink.Gift -> gift(link.token)
            com.netlet.marketplace.model.AppLink.Addresses -> addresses()
            com.netlet.marketplace.model.AppLink.Notices -> notices()
            com.netlet.marketplace.model.AppLink.Profile -> profileDetails()
            com.netlet.marketplace.model.AppLink.Preferences -> preferences()
            com.netlet.marketplace.model.AppLink.History -> history()
            com.netlet.marketplace.model.AppLink.Wallet -> wallet()
            com.netlet.marketplace.model.AppLink.Payments -> payments()
            com.netlet.marketplace.model.AppLink.Frequent -> frequent()
            com.netlet.marketplace.model.AppLink.PriceRequests -> priceRequests()
            com.netlet.marketplace.model.AppLink.Subscriptions -> subscriptions()
            com.netlet.marketplace.model.AppLink.AutoPurchase -> autoPurchases()
            com.netlet.marketplace.model.AppLink.Affiliate -> affiliate()
            com.netlet.marketplace.model.AppLink.Help -> help()
            com.netlet.marketplace.model.AppLink.HelpCentre -> helpCentre()
            com.netlet.marketplace.model.AppLink.Guides -> guides()
            is com.netlet.marketplace.model.AppLink.Guide -> guide(link.slug)
            is com.netlet.marketplace.model.AppLink.Legal -> legal(link.document)
            com.netlet.marketplace.model.AppLink.ReturnsPolicy -> returnsPolicy()
            com.netlet.marketplace.model.AppLink.Sell -> sell()
            is com.netlet.marketplace.model.AppLink.Invoice -> invoice(link.number)
            is com.netlet.marketplace.model.AppLink.VerifyInvoice -> verifyInvoice(link.number, link.code)
            is com.netlet.marketplace.model.AppLink.Portal -> portal(link.path)
            is com.netlet.marketplace.model.AppLink.Occasion -> occasion(link.slug)
            com.netlet.marketplace.model.AppLink.Stores -> stores()
            is com.netlet.marketplace.model.AppLink.Store -> store(link.slug)
        }
    }

    private fun enc(text: String) = URLEncoder.encode(text, "UTF-8")
}

/** The navigation, for a control drawn deep inside a page (the heart's sign-in). */
val LocalGo = androidx.compose.runtime.staticCompositionLocalOf<Go?> { null }

/** The account's own pages, under the Profile tab. */
private val ACCOUNT_PAGES = setOf("saved", "saved-wishlists", "gifts", "addresses", "notices", "profile-details", "wallet", "preferences", "returns", "help", "guides", "frequent", "history", "price-requests", "subscriptions", "auto-purchase", "affiliate", "sell", "returns-policy", "help-centre")

/** The app: the shop's language and direction round one navigation, with the tab bar over every page. */
@Composable
fun NetLetApp(app: AppModel, start: String = Tab.HOME.route) {
    // NetLet's own taps ask the shopper's switch as each is played (`SwitchedHaptics`).
    val phoneHaptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val haptics = remember(phoneHaptics) { com.netlet.marketplace.ui.account.SwitchedHaptics(phoneHaptics) { app.hapticsOn } }
    CompositionLocalProvider(
        LocalApp provides app,
        LocalLayoutDirection provides if (app.language.isRightToLeft) LayoutDirection.Rtl else LayoutDirection.Ltr,
        androidx.compose.ui.platform.LocalHapticFeedback provides haptics,
    ) {
        val nav = rememberNavController()
        val go = remember(nav) { Go(nav) }
        LaunchedEffect(Unit) {
            app.cart.restore()
            app.session.restore()
        }
        // The order widget follows whoever is signed in, once that is known.
        LaunchedEffect(app.session.state) { app.refreshWidgets(force = true); app.refreshLive() }
        // The member's code follows whoever is signed in: read at sign-in, gone at sign-out.
        LaunchedEffect(app.session.user?.id) {
            // A sign-out forgets the account's address book; a sign-in reads the new one.
            if (app.session.user == null) { app.delivery.signedOut(); app.profilePhoto.signedOut() }
            app.refreshMemberCode(); app.refreshSeller()
            if (app.session.user != null) app.profilePhoto.load()
        }
        // A link handed to the app from outside (`netlet://…`) opens its page once the app is drawn.
        LaunchedEffect(app.pendingLink) {
            val link = app.pendingLink ?: return@LaunchedEffect
            app.pendingLink = null
            com.netlet.marketplace.model.AppLink.parse(link, app.reference::hiddenFromShop)?.let(go::open)
        }
        // The tab bar steps out of the way on a scroll down and comes back on
        // a scroll up (the web's and the iPhone's rule), followed through
        // nested scrolling so no page reports its own. Never under TalkBack,
        // which reads the bar as the way round the app.
        val context = androidx.compose.ui.platform.LocalContext.current
        val densityNow by androidx.compose.runtime.rememberUpdatedState(androidx.compose.ui.platform.LocalDensity.current.density)
        val follower = remember {
            TabBarFollower({ densityNow }) { away -> app.tabBarAway = away && !touchExploring(context) }
        }
        val still = remember { android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
        val shownRoute = nav.visibleEntries.collectAsState().value.lastOrNull()?.destination?.route
        LaunchedEffect(shownRoute) { follower.reset(); app.tabBarAway = false }
        // The flip is read in a coroutine, never by the shell's composition: a
        // flip recomposing the whole shell mid-scroll held the scroll's fling
        // back. Only the bar's layout and what rides with it read the slide.
        val slideAnimation = remember { androidx.compose.animation.core.Animatable(0f) }
        LaunchedEffect(still) {
            androidx.compose.runtime.snapshotFlow { app.tabBarAway }.collectLatest { away ->
                val target = if (away) 1f else 0f
                if (still) slideAnimation.snapTo(target) else slideAnimation.animateTo(target, androidx.compose.animation.core.tween(380, easing = TabBarEasing))
            }
        }
        val slide = slideAnimation.asState()
        CompositionLocalProvider(LocalGo provides go, LocalTabBarSlide provides slide) { com.netlet.marketplace.ui.theme.NetLetTheme { Box(Modifier.fillMaxSize().background(Brand.ground)) {
            // The shop settles from a little large to its own size as the opening's roof opens onto it.
            val settle by androidx.compose.animation.core.animateFloatAsState(
                if (app.splashShowing && !app.splashRevealed) 1.08f else 1f,
                androidx.compose.animation.core.tween(800, easing = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0.8f, 0.3f, 1f)),
                label = "settle",
            )
            // A page pushed or popped slides a tenth of the width along the
            // reading line and fades (Material's shared axis, mirrored on the
            // Arabic page); a move between two tabs fades through instead. They
            // were the library's 700ms cross-fade, which read as the app
            // hesitating on every press.
            val rtl = app.language.isRightToLeft
            NavHost(
                nav, startDestination = start,
                enterTransition = { pageEnter(forward = true, rtl = rtl) },
                exitTransition = { pageExit(forward = true, rtl = rtl) },
                popEnterTransition = { pageEnter(forward = false, rtl = rtl) },
                popExitTransition = { pageExit(forward = false, rtl = rtl) },
                modifier = Modifier.fillMaxSize()
                    .nestedScroll(follower)
                    .onSizeChanged { follower.viewportPx = it.height.toFloat() }
                    .graphicsLayer { scaleX = settle; scaleY = settle },
            ) {
                composable(Tab.HOME.route) { HomeScreen(go) }
                composable(Tab.CATEGORIES.route) { CategoriesScreen(go) }
                composable(Tab.DEALS.route) { DepartmentScreen(go, slug = null, sub = null, dealsOnly = true) }
                composable(Tab.PROFILE.route) { ProfileTab(go) }
                composable("orders") { OrdersScreen(go) }
                composable("order/{reference}", listOf(navArgument("reference") { type = NavType.StringType })) { entry ->
                    OrderScreen(go, entry.arguments?.getString("reference").orEmpty())
                }
                composable("checkout") { CheckoutScreen(go) }
                composable("saved") { com.netlet.marketplace.ui.account.SavedScreen(go) }
                composable("saved-wishlists") { com.netlet.marketplace.ui.account.SavedScreen(go, startOnWishlists = true) }
                composable("compare?ids={ids}", listOf(navArgument("ids") { type = NavType.StringType; nullable = true })) { entry ->
                    com.netlet.marketplace.ui.product.CompareScreen(go, com.netlet.marketplace.model.CompareRules.fromLink(entry.arguments?.getString("ids")))
                }
                composable("brands") { com.netlet.marketplace.ui.categories.BrandsScreen(go) }
                composable("brand/{name}", listOf(navArgument("name") { type = NavType.StringType })) { entry ->
                    DepartmentScreen(go, slug = null, sub = null, brand = entry.arguments?.getString("name").orEmpty())
                }
                composable("refurbished?dept={dept}", listOf(navArgument("dept") { type = NavType.StringType; nullable = true })) { entry ->
                    DepartmentScreen(go, slug = entry.arguments?.getString("dept"), sub = null, refurbished = true)
                }
                composable("gifts") { com.netlet.marketplace.ui.account.GiftLookupScreen(go) }
                composable("gift/{token}", listOf(navArgument("token") { type = NavType.StringType })) { entry ->
                    com.netlet.marketplace.ui.account.GiftListScreen(go, entry.arguments?.getString("token").orEmpty())
                }
                composable("addresses") { com.netlet.marketplace.ui.account.AddressBookScreen(go) }
                composable("notices") { com.netlet.marketplace.ui.account.NoticesScreen(go) }
                composable("profile-details") { com.netlet.marketplace.ui.account.ProfileDetailsScreen(go) }
                composable("wishlist/{id}", listOf(navArgument("id") { type = NavType.IntType })) { entry ->
                    com.netlet.marketplace.ui.account.WishlistScreen(go, entry.arguments?.getInt("id") ?: 0)
                }
                composable("wallet") { com.netlet.marketplace.ui.account.WalletScreen(go) }
                composable("payments") { com.netlet.marketplace.ui.account.PaymentMethodsScreen(go) }
                composable("returns") { com.netlet.marketplace.ui.account.ReturnsScreen(go) }
                composable("help") { com.netlet.marketplace.ui.account.HelpScreen(go) }
                composable("help-centre") { com.netlet.marketplace.ui.account.HelpCentreScreen(go) }
                composable("guides") { com.netlet.marketplace.ui.account.GuidesScreen(go) }
                composable("legal/{doc}", listOf(navArgument("doc") { type = NavType.StringType })) { entry ->
                    com.netlet.marketplace.ui.account.LegalScreen(go, entry.arguments?.getString("doc").orEmpty())
                }
                composable("returns-policy") { com.netlet.marketplace.ui.account.ReturnsPolicyScreen(go) }
                composable("sell") { com.netlet.marketplace.ui.account.SellScreen(go) }
                composable("guide/{slug}", listOf(navArgument("slug") { type = NavType.StringType })) { entry ->
                    com.netlet.marketplace.ui.account.GuideScreen(go, entry.arguments?.getString("slug").orEmpty())
                }
                composable("support/{id}", listOf(navArgument("id") { type = NavType.IntType })) { entry ->
                    com.netlet.marketplace.ui.account.SupportThreadScreen(go, entry.arguments?.getInt("id") ?: 0)
                }
                composable("preferences") { com.netlet.marketplace.ui.account.PreferencesScreen(go) }
                composable("frequent") { com.netlet.marketplace.ui.account.FrequentScreen(go) }
                composable("history") { com.netlet.marketplace.ui.account.HistoryScreen(go) }
                composable("price-requests") { com.netlet.marketplace.ui.account.PriceRequestsScreen(go) }
                composable("subscriptions") { com.netlet.marketplace.ui.account.SubscriptionsScreen(go) }
                composable("auto-purchase") { com.netlet.marketplace.ui.account.AutoPurchasesScreen(go) }
                composable("affiliate") { com.netlet.marketplace.ui.account.AffiliateScreen(go) }
                composable("invoice/{number}", listOf(navArgument("number") { type = NavType.StringType })) { entry ->
                    com.netlet.marketplace.ui.account.InvoiceScreen(go, entry.arguments?.getString("number").orEmpty())
                }
                composable(
                    "invoice-verify/{number}?code={code}",
                    listOf(navArgument("number") { type = NavType.StringType }, navArgument("code") { type = NavType.StringType; nullable = true }),
                ) { entry ->
                    com.netlet.marketplace.ui.account.InvoiceVerifyScreen(go, entry.arguments?.getString("number").orEmpty(), entry.arguments?.getString("code").orEmpty())
                }
                composable("portal?path={path}", listOf(navArgument("path") { type = NavType.StringType; nullable = true })) { entry ->
                    com.netlet.marketplace.ui.portal.PortalScreen(go, entry.arguments?.getString("path") ?: "/admin")
                }
                composable(Tab.CART.route) { CartScreen(go) }
                composable("product/{handle}", listOf(navArgument("handle") { type = NavType.StringType })) { entry ->
                    // Where it was opened from is the page under it, read once as it opens.
                    val source = androidx.compose.runtime.remember(entry.id) { com.netlet.marketplace.core.ViewCounting.sourceOf(nav.previousBackStackEntry?.destination?.route) }
                    ProductScreen(go, entry.arguments?.getString("handle").orEmpty(), source)
                }
                composable(
                    "department/{slug}?sub={sub}&view={view}",
                    listOf(
                        navArgument("slug") { type = NavType.StringType },
                        navArgument("sub") { type = NavType.StringType; nullable = true },
                        navArgument("view") { type = NavType.StringType; nullable = true },
                    ),
                ) { entry ->
                    val slug = entry.arguments?.getString("slug")
                    DepartmentScreen(go, slug = slug?.takeUnless { it == "all" }, sub = entry.arguments?.getString("sub"), view = entry.arguments?.getString("view"))
                }
                composable("stores") { com.netlet.marketplace.ui.store.StoresScreen(go) }
                composable("store/{slug}", listOf(navArgument("slug") { type = NavType.StringType })) { entry ->
                    com.netlet.marketplace.ui.store.StoreScreen(go, entry.arguments?.getString("slug").orEmpty())
                }
                composable("occasion/{slug}", listOf(navArgument("slug") { type = NavType.StringType })) { entry ->
                    com.netlet.marketplace.ui.home.OccasionScreen(go, entry.arguments?.getString("slug").orEmpty())
                }
                composable(
                    "search?q={q}&dept={dept}",
                    listOf(
                        navArgument("q") { type = NavType.StringType; nullable = true },
                        navArgument("dept") { type = NavType.StringType; nullable = true },
                    ),
                ) { entry ->
                    SearchScreen(go, entry.arguments?.getString("q"), entry.arguments?.getString("dept"))
                }
            }
            // The page on top, read from the state flow NavHost itself follows,
            // so the bar marks its tab from the first frame. The back stack's
            // shared flow has no first value: the bar was drawn once with no
            // tab marked, and under a queued dispatcher never marked one.
            val visible by nav.visibleEntries.collectAsState()
            val route = visible.lastOrNull()?.destination?.route
            val current = Tab.entries.firstOrNull { it.route == route }
                ?: when {
                    route?.startsWith("department") == true || route?.startsWith("refurbished") == true || route?.startsWith("brand") == true -> Tab.CATEGORIES
                    route == "orders" || route?.startsWith("portal") == true || route?.startsWith("order/") == true || route?.startsWith("wishlist/") == true || route?.startsWith("gift/") == true || route?.startsWith("support/") == true || route?.startsWith("guide/") == true || route?.startsWith("legal/") == true || route?.startsWith("invoice") == true || route in ACCOUNT_PAGES -> Tab.PROFILE
                    else -> null
                }
            // The toast drops in under the header with a little spring and lifts
            // away, keeping its words and its Undo while it leaves (the iPhone's
            // `ToastLayer`); a cut with the phone's animations off.
            var shownToast by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<Pair<String, (() -> Unit)?>?>(null) }
            app.toastText?.let { text -> shownToast = text to app.toastUndo }
            androidx.compose.animation.AnimatedVisibility(
                visible = app.toastText != null,
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 64.dp, start = 16.dp, end = 16.dp),
                enter = androidx.compose.animation.slideInVertically(androidx.compose.animation.core.spring(dampingRatio = 0.7f, stiffness = 500f)) { -it / 2 } +
                    androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(180)) +
                    androidx.compose.animation.scaleIn(androidx.compose.animation.core.spring(dampingRatio = 0.7f, stiffness = 500f), initialScale = 0.94f),
                exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(160)) +
                    androidx.compose.animation.scaleOut(androidx.compose.animation.core.tween(160), targetScale = 0.96f),
            ) {
                shownToast?.let { (text, undo) ->
                    com.netlet.marketplace.ui.components.ToastCard(text, undo = undo?.let { { app.undoToast() } })
                }
            }
            // "Need help?" above the tab bar on the shopping pages, folded to
            // its mark on a product's (the iPhone's rule), and the conversation.
            // On a product's page it waits for the product, so a press while
            // the page loads never opens a conversation about nothing.
            val onProduct = route?.startsWith("product/") == true
            if (assistantOn(route) && (!onProduct || app.shownProduct != null)) {
                com.netlet.marketplace.ui.assistant.ShopAssistantButton(
                    product = if (onProduct) app.shownProduct else null,
                    // Folded to its mark on a product's page; the button folds itself while the tab bar is away.
                    folded = onProduct,
                    modifier = Modifier.align(Alignment.BottomEnd).ridesTabBar(slide).navigationBarsPadding().padding(end = 16.dp, bottom = 84.dp),
                )
            }
            // The grocery button on top of "Need help?" in the home page's end
            // corner (on the owner's word): the home page's alone, gone while the
            // page scrolls down — with the tab bar, back with it on the way up —
            // and put away while the keyboard is up. The keyboard's height, never
            // `isImeVisible`, which reads "up" until the window first reports its insets.
            val keyboardHeight = androidx.compose.foundation.layout.WindowInsets.Companion.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current)
            if (route == Tab.HOME.route && keyboardHeight == 0) {
                // Above the assistant's pill (54 tall) and a gap of 12, or where it would be without one.
                val over = if (app.aiChat && !app.chatOpen) 84.dp + GROCERY_OVER_ASSISTANT else 84.dp
                androidx.compose.animation.AnimatedVisibility(
                    visible = !app.tabBarAway,
                    modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 16.dp, bottom = over),
                    enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(200)) +
                        androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(200), initialScale = 0.8f),
                    exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(200)) +
                        androidx.compose.animation.scaleOut(androidx.compose.animation.core.tween(200), targetScale = 0.8f),
                ) {
                    com.netlet.marketplace.ui.home.GroceriesSwitch()
                }
            }
            com.netlet.marketplace.ui.assistant.ShopChatSheet()
            // A card held: its preview over the page.
            com.netlet.marketplace.ui.product.QuickViewSheet()
            // Checkout keeps a bare page: every exit on a payment page is an invitation to take it.
            if (route != "checkout") TabBar(current, Modifier.align(Alignment.BottomCenter).slidesAway(slide)) { tab ->
                // A press on Deals counts toward its ribbon, the one it is already on included.
                if (tab == Tab.DEALS) app.pressedDeals()
                if (tab == current && route == tab.route) return@TabBar
                go.tab(tab)
            }
            // The Deals tab's ribbon, over the page and under nothing a press needs: it takes no touch.
            DealsUnwrap()
            // A new install's tutorial, or the one opened again from Help and information, over everything.
            if (app.tutorialShowing) com.netlet.marketplace.ui.tutorial.AppTutorial(go)
            // "Sign in faster with your fingerprint or face?", once per address, after signing in some other way.
            app.biometricOffer?.let { com.netlet.marketplace.ui.account.BiometricOfferSheet(it) }
            // Opening NetLet with a fingerprint or a face: the lock screen, a window of its own over everything.
            // The opening, over everything but the lock.
            if (app.splashShowing) LaunchSplash(revealing = { app.splashRevealed = true }, done = { app.splashShowing = false })
            if (app.lock.locked) com.netlet.marketplace.ui.account.AppLockScreen()
            com.netlet.marketplace.ui.account.HideFromRecents(app.lock.enabled)
        } } }
    }
}

/**
 * The phone's tab bar, the website's `MobileTabBar`: a floating pill of five
 * bold icons and no words, the current one filled in navy in a pale grey
 * pill, the rest near-black outlines; Deals its own red bag, larger. Each
 * tab's word is its name to TalkBack, never drawn.
 */
@Composable
fun TabBar(current: Tab?, modifier: Modifier = Modifier, onSelect: (Tab) -> Unit) {
    val app = LocalApp.current
    val haptics = LocalHapticFeedback.current
    val icons = app.reference.tabIcons
    Row(
        modifier.navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 12.dp).fillMaxWidth()
            .shadow(12.dp, RoundedCornerShape(50), ambientColor = Brand.shadow.copy(alpha = 0.18f), spotColor = Brand.shadow.copy(alpha = 0.18f))
            .background(Brand.surface.copy(alpha = 0.97f), RoundedCornerShape(50))
            .border(0.5.dp, Brand.cardLine, RoundedCornerShape(50))
            .padding(6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (tab in Tab.entries) {
            val chosen = tab == current
            val name = app.t(tab.label)
            Box(
                Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(50))
                    .background(if (chosen) Brand.tabPill else Color.Transparent)
                    .clickable { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); onSelect(tab) }
                    .semantics { contentDescription = name; role = Role.Tab; selected = chosen },
                contentAlignment = Alignment.Center,
            ) {
                icons.icons[tab.icon]?.let { drawing ->
                    TabIconImage(drawing, filled = chosen, tint = if (chosen) Brand.navy else Brand.nearBlack, defaultStroke = icons.strokeWidth, defaultSize = icons.size)
                }
                if (tab == Tab.CART) {
                    CountBadge(app.cart.count, Modifier.align(Alignment.TopCenter).padding(start = 26.dp, top = 2.dp))
                }
            }
        }
    }
}

/**
 * The tab bar moved down out of the screen by its own height and the room
 * under its shadow, in the layout pass alone, so a slide draws nothing again;
 * off the screen it takes no touch.
 */
private fun Modifier.slidesAway(slide: androidx.compose.runtime.State<Float>): Modifier =
    this.then(Modifier.layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) {
            placeable.placeRelative(0, (slide.value * (placeable.height + 16.dp.toPx())).toInt())
        }
    })

/** Whether TalkBack is exploring by touch: the bar then never leaves. */
private fun touchExploring(context: android.content.Context): Boolean =
    (context.getSystemService(android.content.Context.ACCESSIBILITY_SERVICE) as? android.view.accessibility.AccessibilityManager)?.isTouchExplorationEnabled == true

/** Room under a page's last row for the floating tab bar. */
val TAB_BAR_ROOM = 96.dp

/**
 * Room under a shopping page's last row for the tab bar and, while the shop's
 * conversations are on, the assistant's button above it — so the last row is
 * never under "Need help?" (the iPhone's room under the last row).
 */
@Composable
fun shopFootRoom(): androidx.compose.ui.unit.Dp = if (LocalApp.current.aiChat) TAB_BAR_ROOM + 60.dp else TAB_BAR_ROOM

/** How far above "Need help?" the grocery button stands: the pill's 54 and a gap of 12. */
val GROCERY_OVER_ASSISTANT = 66.dp

/** The home page's room under its last row: "Need help?" and the grocery button stacked on it. */
@Composable
fun homeFootRoom(): androidx.compose.ui.unit.Dp = shopFootRoom() + if (LocalApp.current.aiChat) GROCERY_OVER_ASSISTANT else 60.dp

/** The routes "Need help?" floats over: the shopping pages, as the web's shell's. */
internal fun assistantOn(route: String?): Boolean {
    val r = route ?: return false
    return r == "home" || r == "categories" || r == "deals" || r == "brands" || r == "stores" ||
        listOf("department", "compare", "refurbished", "brand/", "search", "store/", "occasion/", "product/").any { r.startsWith(it) }
}

/**
 * The header, the website's phone header: the logo row (the logo at the
 * start, the language at the end) that scrolls away with the page, and the
 * search row, a field that opens the search.
 */
@Composable
fun LogoRow(go: Go) {
    val app = LocalApp.current
    // A dark page draws the footer's white-lettered logo: the navy letters all but vanish on it (the iPhone's `headerLogo`).
    // In NetLet Groceries its roof is green, on the owner's word ("it should change its logo's orange color to green").
    val files = app.reference.assets
    val groceries = app.inGroceries
    val logo = assetBitmap(
        if (groceries) (if (Brand.dark) files.groceriesLogoWhite else files.groceriesLogo) else if (Brand.dark) files.footerLogo else files.logo,
    )
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp).height(58.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (logo != null) {
            Image(logo, app.t("header.home"), contentScale = ContentScale.Fit, modifier = Modifier.height(40.dp).width(120.dp).testTag(if (groceries) "logo-groceries" else "logo-netlet"), alignment = Alignment.CenterStart)
        }
        Spacer(Modifier.weight(1f))
        val count = app.saved.ids.size
        Box(
            Modifier.size(44.dp).clip(CircleShape).clickable { go.saved() }
                .semantics { contentDescription = app.t("header.savedItems", "count" to count) },
            contentAlignment = Alignment.Center,
        ) {
            com.netlet.marketplace.ui.components.HeartGlyph(filled = false, size = 22.dp)
            if (count > 0) com.netlet.marketplace.ui.components.CountBadge(count, Modifier.align(Alignment.TopEnd))
        }
        Text(
            app.t("header.language"),
            style = inter(14.sp, 500, Brand.navy),
            modifier = Modifier.clip(RoundedCornerShape(50)).clickable { app.choose(app.language.other) }
                .semantics { contentDescription = app.t("header.changeLanguage") }
                .padding(horizontal = 12.dp, vertical = 10.dp),
        )
    }
}

@Composable
fun SearchRow(go: Go, term: String? = null, onBack: (() -> Unit)? = null, topInset: Boolean = false, horizontal: androidx.compose.ui.unit.Dp = 16.dp) {
    val app = LocalApp.current
    Row(
        Modifier.fillMaxWidth().background(Brand.ground).then(if (topInset) Modifier.statusBarsPadding() else Modifier)
            .padding(horizontal = horizontal, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            BackChevron(onBack)
            Spacer(Modifier.width(8.dp))
        }
        Row(
            Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(50)).background(Brand.surface)
                .border(1.dp, Brand.line, RoundedCornerShape(50)).clickable { go.search(term) }
                .semantics(mergeDescendants = true) { if (term == null) contentDescription = app.t("header.searchAria") }
                .padding(start = 16.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (term != null) {
                Text(term, style = inter(15.sp, 400, Brand.ink), maxLines = 1, modifier = Modifier.weight(1f))
            } else {
                // The shop's own examples, in turn, while the field is empty (the iPhone's `CyclingExample`).
                val examples = remember(app.language, app.home.catalogue, app.home.counts, app.home.brands) { app.searchExamples }
                CyclingExample(examples, inter(15.sp, 400, Brand.muted), Modifier.weight(1f))
            }
            Box(Modifier.size(36.dp).background(Brand.navyFill, CircleShape), contentAlignment = Alignment.Center) { SearchGlyph(Color.White) }
        }
    }
}

fun com.netlet.marketplace.core.Language.toLocale(): java.util.Locale = java.util.Locale.forLanguageTag(code)

@Composable
fun BackChevron(onBack: () -> Unit) {
    val app = LocalApp.current
    val rtl = app.language.isRightToLeft
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(Brand.surface).border(1.dp, Brand.cardLine, CircleShape).clickable(onClick = onBack)
            .semantics { contentDescription = app.t("nav.back") },
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.Canvas(Modifier.size(16.dp)) {
            val w = size.width
            val (tip, tail) = if (rtl) 0.68f to 0.32f else 0.32f to 0.68f
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(w * tail, w * 0.15f); lineTo(w * tip, w * 0.5f); lineTo(w * tail, w * 0.85f)
            }
            drawPath(path, Brand.navy, style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.14f, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        }
    }
}

@Composable
fun SearchGlyph(color: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(18.dp)) {
        val w = size.width
        drawCircle(color, radius = w * 0.32f, center = androidx.compose.ui.geometry.Offset(w * 0.43f, w * 0.43f), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.12f))
        drawLine(color, androidx.compose.ui.geometry.Offset(w * 0.67f, w * 0.67f), androidx.compose.ui.geometry.Offset(w * 0.9f, w * 0.9f), w * 0.12f, androidx.compose.ui.graphics.StrokeCap.Round)
    }
}
