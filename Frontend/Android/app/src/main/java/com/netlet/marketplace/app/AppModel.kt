package com.netlet.marketplace.app

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.netlet.marketplace.core.CurrencyTable
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.core.Phrasebook
import com.netlet.marketplace.core.Reference
import com.netlet.marketplace.net.AccountApi
import com.netlet.marketplace.net.TrpcClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Everything the screens share, made once: the client, the shop's words and
 * reference data, the language, the bag and the home page's shelves. The
 * iPhone app's `AppModel`; screens read it through `LocalApp`.
 */
class AppModel(
    val client: TrpcClient,
    val reference: Reference,
    private val book: Phrasebook,
    private val prefs: SharedPreferences,
    deviceLanguage: Language,
    /** Answering from recordings: nothing is remembered between launches. */
    val demo: Boolean = false,
    /** This install's secret for the admin side; none in a demo (`AdminDeviceSecret`). */
    private val deviceSecret: com.netlet.marketplace.core.AdminDeviceSecret? = null,
    /** The phone's keys for signing in with a fingerprint or a face; none in a demo or under the tests. */
    biometricKeys: com.netlet.marketplace.core.BiometricKeys = com.netlet.marketplace.core.NoBiometrics,
) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    var language by mutableStateOf(Language.from(prefs.getString(LANGUAGE_KEY, null)) ?: deviceLanguage)
        private set

    val cart = CartModel(client, prefs, scope)
    val home = HomeModel(client, reference.occasions)
    /**
     * What the shopper chose to take off at checkout — a code, a gift card and
     * points — held here, so leaving checkout and coming back keeps it.
     */
    val savings = SavingsModel(client, { reference.rules.orders.filsPerPoint }, { cart.skip })
    /** NetLet Groceries' shelf, its aisle and its own search (`GroceriesModel`). */
    val groceries = GroceriesModel(client)
    /**
     * Whether the home tab shows NetLet Groceries rather than the shop: the
     * grocery button's to change, kept while the app runs and never across
     * launches, as the iPhone's `inGroceries` is.
     */
    var inGroceries by mutableStateOf(false)
        private set
    val saved = SavedModel(client, prefs)
    /** Where the order goes: the address book and the address in use, the cart's and checkout's one rule. */
    val delivery = DeliveryModel(client, prefs, scope)
    /** What this phone opened lately: Previously viewed and the browsing history. */
    val viewed = ViewedModel(prefs)
    /** The products being compared on this phone. */
    val comparison = ComparisonModel(prefs)
    /** Presents a guest claimed off a gift list on this phone, sent with the order that buys them. */
    val heldGifts = HeldGifts(prefs, { reference.rules.account.claimHoldDays })
    /** The size guide's measurements, kept on this phone only when the shopper asks. */
    val measurements = Measurements(prefs)
    val reminders = RemindersModel(client)
    /** The account's profile photo, kept in memory only and forgotten at sign-out. */
    val profilePhoto = ProfilePhotoModel(client)
    /** Signing in with a fingerprint or a face: which account each key on this phone is for (`BiometricModel`). */
    val biometrics = com.netlet.marketplace.core.BiometricModel(biometricKeys, prefs)
    /** The address "Sign in faster with your fingerprint or face?" is asked about, after signing in some other way. */
    var biometricOffer by mutableStateOf<String?>(null)
    /** The opening animation is on screen (`LaunchSplash`): a cold launch only, never a screen test's. */
    var splashShowing by mutableStateOf(false)
    /** The opening's roof has become a window, and the shop behind it settles from a little large to its own size. */
    var splashRevealed by mutableStateOf(false)
    /** NetLet's own taps, on unless the shopper turned them off in Preferences — the iPhone's `netlet.haptics`. */
    var hapticsOn by mutableStateOf(prefs.getBoolean(HAPTICS_KEY, true))
        private set

    fun setHaptics(on: Boolean) {
        hapticsOn = on
        prefs.edit().putBoolean(HAPTICS_KEY, on).apply()
    }

    /**
     * What the empty search field offers in turn (`CyclingExample`): the
     * shop's own departments with something on sale, brands it sells and
     * kinds on its shelves, in the page's language — the iPhone's
     * `HomeShelf.searchExamples`.
     */
    val searchExamples: List<String>
        get() = com.netlet.marketplace.model.SearchExamples.of(
            products = home.catalogue.value.orEmpty(),
            counts = home.counts,
            brands = home.brands,
            departments = reference.shopDepartments,
            departmentNamed = { reference.departmentNamed(it) },
            arabic = language == com.netlet.marketplace.core.Language.AR,
            locale = java.util.Locale.forLanguageTag(language.code),
        ) { t(it.label) }

    /** The tab bar slid out of the way by a scroll down (`TabBarFollower`); every page starts with it shown. */
    var tabBarAway by mutableStateOf(false)

    /** Light, Dark or the phone's own — Preferences' Appearance, the iPhone's `netlet.appearance`. */
    var appearance by mutableStateOf(com.netlet.marketplace.ui.theme.Appearance.from(prefs.getString(com.netlet.marketplace.ui.theme.Appearance.KEY, null)))
        private set

    /** Whether the phone is set to dark: told by the activity as it starts and whenever the phone's setting changes. */
    var phoneIsDark = false
        set(value) { field = value; applyAppearance() }

    init { applyAppearance() }

    fun chooseAppearance(choice: com.netlet.marketplace.ui.theme.Appearance) {
        appearance = choice
        prefs.edit().putString(com.netlet.marketplace.ui.theme.Appearance.KEY, choice.key).apply()
        applyAppearance()
    }

    /** `Brand` is read as it is drawn, so setting it redraws whatever read a colour. */
    private fun applyAppearance() {
        com.netlet.marketplace.ui.theme.Brand.dark = appearance.isDark(phoneIsDark)
    }

    /**
     * The Deals tab's ribbon (`DealsUnwrap`): moved on by a press that plays it
     * — the first press on Deals after the app is opened, and every twentieth
     * after (`DealsUnwrapRule`), whichever tab it came from.
     */
    var dealsUnwrap by mutableStateOf(0)
        private set
    /** When the last one began (the phone's own clock since it started), for the page's rows to rise with it (`dealRise`). */
    var dealsUnwrapAt: Long? = null
        private set
    private var dealsPresses = 0
    private var leftAt: Long? = null
    /** A screen test's frame of the film, held still at this many seconds. */
    var dealsUnwrapFrozen by mutableStateOf<Double?>(null)

    /**
     * The grocery button's press: NetLet Groceries on the home tab, or back to
     * NetLet. Leaving forgets the aisle and the words typed, so coming back
     * opens on every grocery.
     */
    fun switchGroceries(on: Boolean) {
        inGroceries = on
        if (!on) groceries.reset()
    }

    /**
     * A grocery category's press on the Categories tab: NetLet Groceries
     * narrowed to it, or every grocery with none. The caller goes to the home
     * tab, which is where NetLet Groceries is.
     */
    fun openGroceries(aisle: String?) {
        inGroceries = true
        groceries.term = ""
        groceries.aisle = aisle
    }

    fun pressedDeals() {
        dealsPresses += 1
        if (com.netlet.marketplace.ui.DealsUnwrapRule.plays(dealsPresses)) {
            dealsUnwrapAt = android.os.SystemClock.elapsedRealtime()
            dealsUnwrap += 1
        }
    }

    /** NetLet went to the background. */
    fun appLeft(now: Long = System.currentTimeMillis()) {
        leftAt = now
        liveOrders?.stopFollowing()
    }

    /** NetLet came back: after long enough away it has been opened again, and the next press on Deals plays the ribbon. */
    fun appReturned(now: Long = System.currentTimeMillis()) {
        leftAt?.let { if (com.netlet.marketplace.ui.DealsUnwrapRule.opensAfresh(now - it)) dealsPresses = 0 }
        leftAt = null
        refreshWidgets()
        refreshLive()
        liveOrders?.follow(scope)
    }

    /** Keeps the order widget supplied; set by the application, never in a demo, which answers from recordings. */
    var widgetFeed: WidgetFeed? = null

    /** Reads the order the widget follows and leaves its words: on coming back, and after a sign-in, a sign-out or a new language. */
    fun refreshWidgets(force: Boolean = false) {
        val feed = widgetFeed ?: return
        scope.launch { feed.refresh(force) }
    }

    /** Follows orders on their way on the lock screen; set by the application, never in a demo, which answers from recordings. */
    var liveOrders: LiveOrders? = null

    /** Brings the lock screen's orders up to date: on coming back, and after a sign-in, a sign-out or a new language. */
    fun refreshLive() {
        val live = liveOrders ?: return
        scope.launch { live.sync() }
    }

    /** Opening NetLet with a fingerprint or a face, the phone's alone: on or off, how soon it asks again, and whether NetLet is locked now. */
    val lock = com.netlet.marketplace.core.AppLockModel(prefs)
    val session = SessionModel(client, cart, saved, reminders, atCheckout = { checkoutShowing }, afterSignOut = { lock.turnOff() }) { settleReminder(); offerBiometric() }
    val kuwait: com.netlet.marketplace.model.Kuwait = reference.kuwait
    /** Warranty and installation as a seller fills them in, the server's own rule and `portal.json`'s lengths. */
    val addonRules by lazy {
        com.netlet.marketplace.model.AddonRules(book, reference.editor.warrantyMonths, reference.editor.maxAddons, reference.editor.addonNameMax)
    }
    /** The password floor, the server's own rule. */
    val passwords = com.netlet.marketplace.core.PasswordRules(reference.rules.minPasswordLength, reference.rules.commonPasswords)

    /** A word in the shop's language, its `{placeholders}` filled. */
    fun t(key: String, vararg params: Pair<String, Any>): String =
        book.text(key, language, params.associate { (name, value) -> name to value.toString() })

    /** A word in a language of the caller's choosing: an invoice says every label in both. */
    fun tIn(language: com.netlet.marketplace.core.Language, key: String, vararg params: Pair<String, Any>): String =
        book.text(key, language, params.associate { (name, value) -> name to value.toString() })

    /** A list inside a sentence, joined with the page's own comma (`listText`). */
    fun list(items: List<String>): String = items.joinToString(if (language == com.netlet.marketplace.core.Language.AR) "، " else ", ")

    /** Whether a stored string is one of the dictionary's keys, or somebody's own words. */
    fun isWord(key: String): Boolean = book.has(key)

    /** A word whose params arrived as a map: a notice's. */
    fun said(key: String, params: Map<String, String>): String = book.text(key, language, params)

    /** A record's price — an order, a receipt, checkout's figures: dinars, always. */
    fun money(value: Money): String = value.formatted(language)

    /** The currency prices are read in on the shopping screens; dinars until the shopper chooses another. */
    var currency by mutableStateOf(
        prefs.getString(CURRENCY_KEY, null)?.takeIf { reference.currency.knows(it) } ?: CurrencyTable.SHOP,
    )
        private set

    /** The day's rates over the reference table's, once read. */
    private var rates by mutableStateOf(reference.currency.rates)

    /**
     * A price on a shopping screen: dinars as they are, or — once the shopper
     * reads prices in another currency — converted at the day's rate and
     * marked "≈", since it is not what is charged. The web's `useMoney`, the
     * iPhone's `LanguageSettings.price`.
     */
    fun price(value: Money): String {
        if (currency == CurrencyTable.SHOP || value.currencyCode != CurrencyTable.SHOP) return value.formatted(language)
        val converted = reference.currency.convert(value.fils, currency, rates) ?: return value.formatted(language)
        val written = reference.currency.format(converted, currency, language)
        // Nothing is nothing in any currency: no "≈" on a zero.
        return if (value.isZero) written else "≈ $written"
    }

    /** The shop's switches, read once at the start; until then, and if they never come, every feature is on (the web's `useFeature`). */
    var features by mutableStateOf<Map<String, Boolean>>(emptyMap())
        private set

    fun isOn(feature: String): Boolean = features[feature] ?: true

    /** Whether the shop's conversations are on (`ai.available`): the gateway is set up and the `ai` and `assistant` switches are on. */
    var aiChat by mutableStateOf(false)
        private set

    /** Whether any model can be asked (`ai.available`'s chat or catalogue): "Refine with NetLet AI" is drawn only then, as on the iPhone. */
    var aiModel by mutableStateOf(false)
        private set

    /** Whether "Generate with AI" can draft a listing (`ai.available`'s catalogue), as on the iPhone. */
    var aiCatalog by mutableStateOf(false)
        private set

    /** What sends a question to the gateway and reads the answer: OkHttp on a phone, a stand-in under the tests. */
    var chatLines: com.netlet.marketplace.net.ChatLines = com.netlet.marketplace.net.OkHttpChatLines()
    private val gateway by lazy {
        com.netlet.marketplace.net.AIGateway(client, { reference.rules.ai }, { url, token, json, onLine -> chatLines.post(url, token, json, onLine) })
    }
    /**
     * Whether an answer is shown as its words land rather than typed out: with
     * the phone's animations off, or TalkBack reading (set by the application).
     */
    var showsAnswersAtOnce: () -> Boolean = { false }
    /** The shop's conversation, kept while the app runs; "New chat" empties it. */
    val shopChat by lazy {
        ChatModel(gateway, scope, { reference.rules.ai }, { language }, atOnce = { showsAnswersAtOnce() }).also { chat ->
            chat.onAnswered = { if (!chatOpen) chatUnread = true }
        }
    }
    var chatOpen by mutableStateOf(false)
    /** An answer arrived while the sheet was shut: a dot on the button until it is opened. */
    var chatUnread by mutableStateOf(false)
    /** The product whose page is open, so "Need help?" there asks about it. */
    var shownProduct by mutableStateOf<com.netlet.marketplace.model.Product?>(null)

    /** Checkout is on screen: a sign-in there keeps the account's own lines out of the order (`CartChoice.afterMerge`). */
    var checkoutShowing = false

    /** The product held on a card, shown in the preview sheet (the iPhone's `previewing`). */
    var previewing by mutableStateOf<com.netlet.marketplace.model.Product?>(null)

    /** A product page's own conversation, about that product alone (the iPhone's `productChat`). */
    fun productChat(product: com.netlet.marketplace.model.Product): ChatModel =
        ChatModel(gateway, scope, { reference.rules.ai }, { language }, atOnce = { showsAnswersAtOnce() }).also { it.product = com.netlet.marketplace.net.ProductBrief.of(product, reference.rules.ai) }

    /** The help page's box: one question, one answer. */
    fun helpChat(): ChatModel = ChatModel(gateway, scope, { reference.rules.ai }, { language }, single = true, atOnce = { showsAnswersAtOnce() })

    /** Opens the conversation, about a product when it is opened from one. */
    fun openChat(about: com.netlet.marketplace.model.Product? = null) {
        val brief = about?.let { com.netlet.marketplace.net.ProductBrief.of(it, reference.rules.ai) }
        if (brief?.title != shopChat.product?.title) shopChat.product = brief
        chatUnread = false
        chatOpen = true
    }

    /** The first launch's tutorial is over the app (`AppTutorial`): a new install's, or opened again from Help and information. */
    var tutorialShowing by mutableStateOf(false)
    /** How the Profile tab's sign-in form opens next — the tutorial's Create account (true) or Sign in (false). */
    var authModePreset by mutableStateOf<Boolean?>(null)

    /** How the tutorial was left. */
    enum class TutorialExit { SKIP, SIGN_IN, REGISTER, SHOP }

    /**
     * Puts the tutorial away for good — it is not shown again on its own —
     * and, for Create account or Sign in, readies the Profile tab's form in
     * that mode; the shell opens the tab.
     */
    fun finishTutorial(exit: TutorialExit) {
        prefs.edit().putBoolean(TUTORIAL_SEEN_KEY, true).apply()
        when (exit) {
            TutorialExit.REGISTER -> authModePreset = true
            TutorialExit.SIGN_IN -> authModePreset = false
            else -> Unit
        }
        tutorialShowing = false
    }

    /**
     * Whether the app opens on the tutorial: once, on a new install. Never
     * in a demo, and not for somebody already signed in (an update, not a new
     * shopper), who is marked as having seen it.
     */
    fun tutorialAtLaunch(signedIn: Boolean): Boolean {
        if (demo || prefs.getBoolean(TUTORIAL_SEEN_KEY, false)) return false
        if (signedIn) { prefs.edit().putBoolean(TUTORIAL_SEEN_KEY, true).apply(); return false }
        return true
    }

    /** Whether a model can read a photo for search (`search.photoAvailable`): the camera is drawn only then.
     *  Declared above `init`, which can answer it before the constructor ends (`AppModelStartTest`). */
    var photoReadable by mutableStateOf(false)

    init {
        refreshRates()
        scope.launch {
            runCatching { client.call(com.netlet.marketplace.net.FeaturesApi.states) }.getOrNull()?.let { features = it }
        }
        scope.launch {
            runCatching { client.call(com.netlet.marketplace.net.AIApi.available) }.getOrNull()?.let { aiChat = it.chat; aiCatalog = it.catalog; aiModel = it.chat || it.catalog }
        }
        scope.launch {
            runCatching { client.call(com.netlet.marketplace.net.Api.photoAvailable) }.getOrNull()?.let { photoReadable = it.available }
        }
    }

    /** An amount taken off, its minus on the figure: "≈ −$3.10", never "−≈ $3.10". */
    fun priceOff(value: Money): String = price(value).let { if (it.startsWith("≈ ")) "≈ −" + it.removePrefix("≈ ") else "−$it" }

    fun chooseCurrency(code: String) {
        if (!reference.currency.knows(code) || code == currency) return
        currency = code
        prefs.edit().putString(CURRENCY_KEY, code).apply()
        refreshRates()
    }

    /** Reads the day's rates while a currency other than the dinar is chosen. */
    fun refreshRates() {
        if (currency == CurrencyTable.SHOP) return
        scope.launch {
            val answer = runCatching { client.call(com.netlet.marketplace.net.Api.currencyRates) }.getOrNull() ?: return@launch
            rates = rates + answer.rates.filterValues { it > 0 && it.isFinite() }
        }
    }

    /** The toast at the top of the screen, under the header (the website's rule): one at a time, gone after a moment. */
    /** A link handed to the app from outside (`netlet://…`), waiting for the app to open its page. */
    var pendingLink by mutableStateOf<String?>(null)
        var toastText by mutableStateOf<String?>(null)
        private set
    private var toastJob: kotlinx.coroutines.Job? = null

    /** The toast's one action, where it has one: Undo, after a move that can be taken back. */
    var toastUndo by mutableStateOf<(() -> Unit)?>(null)
        private set

    /** Undo pressed: the toast goes and its action runs, once. */
    fun undoToast() {
        val undo = toastUndo ?: return
        toastJob?.cancel()
        toastText = null
        toastUndo = null
        undo()
    }

    fun toast(text: String, undo: (() -> Unit)? = null) {
        toastJob?.cancel()
        toastText = text
        toastUndo = undo
        toastJob = scope.launch {
            // A toast with Undo stays long enough to press it.
            kotlinx.coroutines.delay(if (undo != null) TOAST_MS * 2 else TOAST_MS)
            toastText = null
            toastUndo = null
        }
    }

    /**
     * The code a member's Share carries and whether the account has joined
     * the affiliate programme (`affiliates.code`), read for whoever is signed
     * in and forgotten at sign-out; null for a guest or before it is read.
     */
    var memberCode by mutableStateOf<com.netlet.marketplace.model.MemberCode?>(null)
        private set

    suspend fun refreshMemberCode() {
        memberCode = if (session.user == null) null
        else answerOrNull { client.call(com.netlet.marketplace.net.AffiliateApi.code) }
    }

    /**
     * An answer, or null when it could not be had — but a cancelled read is
     * not a failed one. These two are read again whenever the account
     * changes, and the read they replace is cancelled: caught by
     * `runCatching`, its cancellation wrote "nobody" over the newer answer
     * (`SellerRefreshTest`).
     */
    private suspend fun <T> answerOrNull(read: suspend () -> T): T? = try {
        read()
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (failure: Throwable) {
        null
    }

    /** Who this account is to the portal (`inventory.me`): a store's, a delivery company's, NetLet's, or a shopper. */
    var seller by mutableStateOf<com.netlet.marketplace.model.SellerIdentity?>(null)
        private set

    suspend fun refreshSeller() {
        var who = if (session.user == null) null
        else answerOrNull { client.call(com.netlet.marketplace.net.PortalApi.me) }
        if (who != null && carryDeviceSecret(who)) {
            who = answerOrNull { client.call(com.netlet.marketplace.net.PortalApi.me) } ?: who
        }
        seller = who
    }

    /**
     * An administrator on this install, or one held back on it: from now on its
     * requests carry the install's secret, since the rights hold only on an
     * install the owner authorised. True when it was turned on just now, so who
     * they are is asked again with it (the iPhone's `carryDeviceSecret`).
     */
    fun carryDeviceSecret(actor: com.netlet.marketplace.model.SellerIdentity): Boolean {
        val secret = deviceSecret ?: return false
        if (secret.enabled || !com.netlet.marketplace.core.AdminDeviceSecret.carries(actor)) return false
        secret.enable()
        return true
    }

    /**
     * How many notices this account has not read (`notifications.unread`),
     * for the portal's bell: nought for a guest, and the last count kept when
     * asking again fails.
     */
    var noticesUnread by mutableStateOf(0)
        private set

    suspend fun refreshNoticesUnread() {
        noticesUnread = if (session.user == null) 0
        else answerOrNull { client.call(com.netlet.marketplace.net.MoreAccountApi.unread) } ?: noticesUnread
    }

    /** `can`, by the exported rules, for whoever is signed in. */
    fun sellerCan(capability: String, vendorId: Int? = seller?.ownVendor): Boolean =
        seller?.let { reference.portal.can(it, capability, vendorId) } ?: false

    /** A guest's Notify me, set once they have signed in, and said. */
    /**
     * One opening of a product's page, counted for its store (migration 0084):
     * the app, where it was opened from, and whether this phone has counted it
     * today. Never answering from recordings, and a count that fails says
     * nothing.
     */
    fun countView(productId: String, source: String) {
        if (demo) return
        val id = productId.toIntOrNull() ?: return
        val first = com.netlet.marketplace.core.ViewCounting.markCounted(prefs, productId)
        scope.launch {
            runCatching { client.call(com.netlet.marketplace.net.Api.recordView, com.netlet.marketplace.net.Api.ViewRecord(productId = id, channel = "app", source = source, firstToday = first)) }
        }
    }

    /**
     * "Sign in faster with your fingerprint or face?" — asked once per
     * address, after signing in some other way, where the phone has one set
     * up, this address has no key on it yet, and NetLet can keep one
     * (`ready`, after migration 0078). Never in a demo, where nobody signs in
     * for real (the iPhone's `offerFaceID`).
     */
    /** How the sign-in form opens: the way chosen last on this phone, else the password. */
    fun signInMethod(): String = prefs.getString(com.netlet.marketplace.core.BiometricModel.METHOD_KEY, null)?.takeIf { it in setOf("password", "code", "biometric") } ?: "password"

    fun rememberSignInMethod(method: String) {
        prefs.edit().putString(com.netlet.marketplace.core.BiometricModel.METHOD_KEY, method).apply()
    }

    private suspend fun offerBiometric() {
        val email = session.user?.email ?: return
        if (demo || biometrics.state != com.netlet.marketplace.core.BiometricState.READY || biometrics.isOn(email) || biometrics.declined(email)) return
        val keys = runCatching { client.call(AccountApi.biometricKeys) }.getOrNull() ?: return
        if (!keys.ready || session.user?.email != email) return
        biometricOffer = email
    }

    /**
     * Turns fingerprint or face sign-in on for `email` on this phone — the
     * offer's button and the card's — and makes it the way the next sign-in
     * opens on. Answers whether it took.
     */
    suspend fun turnOnBiometric(email: String, asker: com.netlet.marketplace.core.BiometricAsker): Boolean {
        return try {
            biometrics.turnOn(email, asker, t("android.biometric.setupPrompt"), t("common.cancel")) { keyId, publicKey ->
                client.call(AccountApi.biometricRegister, AccountApi.BiometricRegister(keyId, publicKey, android.os.Build.MODEL?.takeIf { it.isNotBlank() }))
            }
            prefs.edit().putString(com.netlet.marketplace.core.BiometricModel.METHOD_KEY, "biometric").apply()
            toast(t("android.biometric.turnedOn"))
            true
        } catch (failure: com.netlet.marketplace.core.BiometricFailure) {
            when (failure) {
                com.netlet.marketplace.core.BiometricFailure.Cancelled -> Unit
                com.netlet.marketplace.core.BiometricFailure.Failed -> toast(t("auth.faceIdFailed"))
                else -> toast(t("android.biometric.unavailable"))
            }
            false
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            toast(t(biometricSayKey((failure as? com.netlet.marketplace.net.ApiError)?.sayKey ?: "error.serverProblem")))
            false
        }
    }

    private suspend fun settleReminder() {
        val pending = reminders.afterSignIn ?: return
        reminders.afterSignIn = null
        setReminder(pending.productId, pending.title, on = true)
    }

    /** Sets or clears a reminder and says how it will arrive; a refusal is said too. */
    suspend fun setReminder(productId: String, title: String, on: Boolean) {
        reminders.load()
        try {
            reminders.set(productId, on)
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            toast(t("follow.failed"))
            return
        }
        val key = if (!on) "remind.off" else if (reminders.byEmail) "remind.setEmail" else "remind.setInbox"
        toast(t(key, "name" to "\u2068$title\u2069"))
    }

    /** Told when the shopper picks another language: the home screen widgets are drawn again in it. */
    var languageChosen: ((Language) -> Unit)? = null

    fun choose(next: Language) {
        if (next == language) return
        language = next
        prefs.edit().putString(LANGUAGE_KEY, next.code).apply()
        languageChosen?.invoke(next)
    }

    companion object {
        const val HAPTICS_KEY = "netlet.haptics"

        /** The server's Face ID refusals name the iPhone; Android says its own. */
        fun biometricSayKey(key: String): String = when (key) {
            "auth.faceIdOff" -> "android.biometric.off"
            "auth.faceIdBadKey" -> "android.biometric.badKey"
            "auth.faceIdTooMany" -> "android.biometric.tooMany"
            "auth.faceIdUnavailable" -> "android.biometric.serverOff"
            else -> key
        }

        const val LANGUAGE_KEY = "netlet.language"
        /** The tutorial has been seen, or skipped: it does not open on its own again (the iPhone's key). */
        const val TUTORIAL_SEEN_KEY = "netlet.tutorialSeen"
        const val CURRENCY_KEY = "netlet.currency"
        const val TOAST_MS = 3200L
    }
}

val LocalApp = staticCompositionLocalOf<AppModel> { error("No AppModel") }
