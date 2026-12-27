import SwiftUI

@main
struct NetLetApp: App {
    @State private var app: AppModel
    /// The opening animation is on screen (`LaunchSplash`) — on every cold
    /// launch but a UI test's or a screenshot's, which open on their screen.
    @State private var opening: Bool
    /// The opening's zoom has begun, and the shop behind it settles from a
    /// little large to its own size as the roof opens onto it.
    @State private var revealed = false
    /// Light, dark or as the phone is (`Appearance`), chosen in Preferences.
    @AppStorage(Appearance.key) private var appearanceChoice = Appearance.fallback.rawValue

    /// What the app is drawn in: the choice, or a screenshot run's
    /// `-NetLetAppearance` (Debug only). Reading the stored choice here is what
    /// redraws the root when it changes.
    private var appearance: Appearance {
        _ = appearanceChoice
        return Appearance.current
    }

    // Made in the initialiser, which is on the main actor, rather than as the
    // property's initial value, which Swift 5 mode evaluates outside it.
    init() {
        let open = LaunchSwitches.open
        #if DEBUG
        // Every UI test and screenshot starts with no Face ID lock whatever an
        // earlier launch chose; a test of it passes `-NetLetAppLock everyTime`,
        // and the lock screen's picture `-NetLetOpen appLock`.
        if UITestHooks.on || open != nil {
            AppLock.forget()
            let asked = LaunchSwitches.string("NetLetAppLock") ?? (open == "appLock" ? AppLockDelay.everyTime.rawValue : nil)
            if let asked, let delay = AppLockDelay(rawValue: asked) { AppLock.store(delay: delay) }
        }
        #endif
        let model = AppModel.live()
        #if DEBUG
        // Every UI test and screenshot starts in the light colours whatever
        // an earlier launch chose, so a test that presses Dark changes only
        // its own launch; a dark picture passes `-NetLetAppearance dark`.
        if UITestHooks.on || open != nil { UserDefaults.standard.removeObject(forKey: Appearance.key) }
        #endif
        // A new install opens on the tutorial, under the opening animation, so
        // the roof's window opens onto its first page (`AppTutorial`).
        model.tutorialShowing = AppTutorial.showsAtLaunch(open: open)
        model.tutorialPage = AppTutorial.startPage(open: open)
        _app = State(initialValue: model)
        // Locked, NetLet opens on its lock screen, the launch screen's navy,
        // rather than playing the opening over an account nobody has opened.
        _opening = State(initialValue: !UITestHooks.on && open == nil && !model.lock.locked)
        // "Hide keyboard" over every field the app has (`KeyboardBar`).
        KeyboardBar.install(language: model.language)
        // What floats over a page's foot steps aside while a keyboard is up.
        KeyboardBar.watch { [weak model] up in model?.keyboardUp = up }
        // Half an hour away is the app opened again, for the Deals ribbon's count.
        AppAway.watch(left: { [weak model] in model?.appLeft() }, returned: { [weak model] in model?.appReturned() })
        // The haptics' engine, ready while the app is on screen and only then.
        Haptics.watch()
        // Opening NetLet with Face ID: its lock screen in a window of its own,
        // above every sheet, and the moves in and out of the background.
        let lockWindow = AppLockWindow(content: { AnyView(AppLockScreen().environment(model).environment(model.language)) })
        model.lock.onChange = { [weak model] in
            guard let model else { return }
            lockWindow.update(model.lock)
        }
        AppLock.watch(model.lock)
    }

    /// `-NetLetOpen glassProbe`, Debug only: `GlassUITests`' swatches over
    /// the whole app; `journeyProbe`, My orders' street at every stage;
    /// `sellerTutorial:<id>`, a seller's mini tutorial playing its first scene.
    private var glassProbe: AnyView? {
        #if DEBUG
        let open = LaunchSwitches.open ?? ""
        switch open {
        case "glassProbe": return AnyView(GlassProbe())
        case "journeyProbe": return AnyView(JourneyProbe())
        case "liveActivityProbe": return AnyView(LiveActivityProbe())
        case "widgetProbe": return AnyView(WidgetProbe())
        case "answerProbe": return AnyView(AnswerProbe())
        default:
            if open.hasPrefix("sellerTutorial:"), let tutorial = SellerTutorial.named(String(open.dropFirst("sellerTutorial:".count))) {
                return AnyView(SellerTutorialSheet(tutorial: tutorial).background(PortalLook.ground.ignoresSafeArea()))
            }
        }
        #endif
        return nil
    }

    var body: some Scene {
        let model = app
        WindowGroup {
            ZStack {
                RootView()
                    .scaleEffect(opening && !revealed && !UIAccessibility.isReduceMotionEnabled ? 1.08 : 1)
                    .accessibilityHidden(app.lock.locked)
                if app.tutorialShowing {
                    AppTutorial(ready: !opening || revealed, start: app.tutorialPage)
                        .scaleEffect(opening && !revealed && !UIAccessibility.isReduceMotionEnabled ? 1.08 : 1)
                        .transition(.move(edge: .bottom).combined(with: .opacity))
                        .zIndex(0.5)
                }
                if let glassProbe {
                    glassProbe.zIndex(2)
                }
                if opening {
                    LaunchSplash(revealing: {
                        withAnimation(.timingCurve(0.2, 0.8, 0.3, 1, duration: 0.8)) { revealed = true }
                    }, done: { opening = false })
                        .zIndex(1)
                }
                // Locked at launch, the first frames are the lock's white until
                // its window is up (`AppLockWindow`), so no account shows.
                if app.lock.locked {
                    Color.white
                        .ignoresSafeArea()
                        .accessibilityHidden(true)
                        .zIndex(3)
                }
            }
            .onAppear { model.lock.onChange?() }
            .environment(app)
            .environment(app.language)
            .environment(\.layoutDirection, app.language.layoutDirection)
            .environment(\.locale, app.language.current.locale)
            .tint(Brand.navy)
            .toggleStyle(NetLetSwitchStyle())
            .buttonStyle(HapticDefaultStyle())
            .preferredColorScheme(appearance.colorScheme)
            .onAppear { Appearance.applyToWindows(appearance) }
            .onChange(of: appearanceChoice) { _, _ in Appearance.applyToWindows(appearance) }
            .task { await app.start() }
            // A press on an order's Lock Screen card opens the order.
            .onOpenURL { url in app.openLink(url) }
        }
        // While an order is followed on the Lock Screen, iOS lets the app
        // read it again now and then in the background (`LiveTracking`).
        .backgroundTask(.appRefresh(LiveTracking.refreshTask)) {
            await model.refreshLiveTrackingInBackground()
        }
    }
}
