import Foundation
import XCTest
@testable import NetLet

/// A transport that answers from a closure and remembers what it was sent.
final class StubTransport: HTTPTransport, @unchecked Sendable {
    var sent: [URLRequest] = []
    var answer: (URLRequest) -> (Int, String)

    init(answer: @escaping (URLRequest) -> (Int, String)) {
        self.answer = answer
    }

    func send(_ request: URLRequest) async throws -> (Data, HTTPURLResponse) {
        sent.append(request)
        let (status, body) = answer(request)
        let response = HTTPURLResponse(url: request.url!, statusCode: status, httpVersion: nil, headerFields: nil)!
        return (Data(body.utf8), response)
    }
}

enum Fixtures {
    /// The recorded demo answers, decoded the way the app decodes them.
    static let client = TRPCClient(configuration: APIConfiguration(baseURL: URL(string: "https://demo.invalid")!), transport: DemoTransport())

    static func cart() async throws -> Cart {
        try await client.call(API.createCart, .init(lines: [.init(variantId: "1", quantity: 1)]))
    }

    static func products() async throws -> [Product] {
        try await client.call(API.products, .init(first: 24))
    }
}

/// A bag on a pretend server: one bag at most, and it can be made to vanish.
final class FakeCartService: CartServicing, @unchecked Sendable {
    var stored: Cart?
    var vanished = false
    /// Every read fails as a dropped connection does — not a missing bag.
    var readFails = false
    var created = 0
    var added: [(String, Int)] = []
    let template: Cart

    init(template: Cart) {
        self.template = template
    }

    func create(variantId: String, quantity: Int) async throws -> Cart {
        created += 1
        let cart = template.with(id: "cart-\(created)")
        stored = cart
        vanished = false
        return cart
    }

    func get(_ cartId: String, skip: [String]) async throws -> Cart? {
        if readFails { throw URLError(.timedOut) }
        return vanished || stored?.id != cartId ? nil : stored
    }

    func add(_ cartId: String, variantId: String, quantity: Int, skip: [String]) async throws -> Cart? {
        guard !vanished, stored?.id == cartId else { return nil }
        added.append((variantId, quantity))
        return stored
    }

    func setQuantity(_ cartId: String, lineId: String, quantity: Int, skip: [String]) async throws -> Cart? {
        guard !vanished, stored?.id == cartId else { return nil }
        if quantity == 0 { stored = stored?.with(items: []) }
        return stored
    }
}

/// A bag on a pretend server that takes its time to answer, so a test can see
/// what a press draws before it does, and can be made to refuse.
final class SlowCartService: CartServicing, @unchecked Sendable {
    let template: Cart
    let pause: Duration
    var stored: Cart?
    var refuse = false
    var reads = 0
    var quantities: [Int] = []

    /// While held, a quantity change waits here until the test lets it go,
    /// rather than for `pause` alone: a test that needs the first press still
    /// on its way when the next ones arrive decides when the server answers.
    /// Racing the 80ms pause failed on a busy runner, where the first answer
    /// came back before the second press was queued.
    var held: Bool {
        get { lock.lock(); defer { lock.unlock() }; return isHeld }
        set { lock.lock(); isHeld = newValue; lock.unlock() }
    }
    private let lock = NSLock()
    private var isHeld = false

    init(template: Cart, pause: Duration = .milliseconds(80)) {
        self.template = template
        self.pause = pause
    }

    func create(variantId: String, quantity: Int) async throws -> Cart {
        try await Task.sleep(for: pause)
        if refuse { throw URLError(.badServerResponse) }
        let cart = template.with(id: "cart-1")
        stored = cart
        return cart
    }

    func get(_ cartId: String, skip: [String]) async throws -> Cart? {
        reads += 1
        return stored?.id == cartId ? stored : nil
    }

    func add(_ cartId: String, variantId: String, quantity: Int, skip: [String]) async throws -> Cart? {
        try await Task.sleep(for: pause)
        if refuse { throw URLError(.badServerResponse) }
        return stored
    }

    func setQuantity(_ cartId: String, lineId: String, quantity: Int, skip: [String]) async throws -> Cart? {
        quantities.append(quantity)
        while held { try await Task.sleep(for: .milliseconds(5)) }
        try await Task.sleep(for: pause)
        if refuse { throw URLError(.badServerResponse) }
        return stored
    }
}

extension Cart {
    /// The same bag under another id or with other lines, for the fakes.
    func with(id: String? = nil, items: [CartItem]? = nil) -> Cart {
        let lines = items ?? self.items
        return Cart(
            id: id ?? self.id,
            items: lines,
            itemCount: lines.reduce(0) { $0 + $1.quantity },
            subtotal: subtotal,
            delivery: delivery,
            cod: cod,
            total: total
        )
    }
}

/// An account service whose answers each test sets.
/// An API every call to which fails as a phone with no connection does.
struct OfflineAPI: APICalling {
    func call<Input, Output>(_ procedure: Procedure<Input, Output>, _ input: Input) async throws -> Output { throw APIError.offline }
    func call<Output>(_ procedure: Procedure<NoInput, Output>) async throws -> Output { throw APIError.offline }
}

final class FakeAccountService: AccountServicing, @unchecked Sendable {
    var signInResult: Result<User, APIError> = .failure(.server(code: "UNAUTHORIZED", message: "auth.invalidCredentials", status: 401))
    var registerResult: Result<RegistrationResult, APIError> = .success(.verify(email: "noura@shop.test"))
    var verifyResult: Result<User, APIError> = .failure(.server(code: "BAD_REQUEST", message: "auth.codeWrong", status: 400))
    var resetError: APIError?
    var book: [SavedAddress] = []
    var resent: [String] = []
    var verified: [(email: String, password: String, code: String)] = []

    static let user = User(id: 2, email: "noura@shop.test", name: "Noura Al-Sabah", role: "user", createdAt: nil)

    /// Who the cookie belongs to, or why the server could not be asked.
    var currentUserAnswer: Result<User?, APIError> = .success(nil)
    func currentUser() async throws -> User? { try currentUserAnswer.get() }
    func signupOptions() async throws -> SignupOptions { SignupOptions(captchaSiteKey: nil) }
    /// Whether the server says Supabase has Apple on.
    var appleOn = false
    func signInWays() async throws -> SignInWays { SignInWays(apple: .init(app: appleOn, web: nil)) }
    func signIn(email: String, password: String) async throws -> User { try signInResult.get() }

    /// The second step: the tickets and codes sent, and what checking one answers.
    var twoStepResult: Result<API.TwoStepSignedIn, APIError> = .success(API.TwoStepSignedIn(user: FakeAccountService.user, usedBackupCode: false))
    var twoStepSent: [(ticket: String, code: String)] = []
    func twoStepVerify(ticket: String, code: String) async throws -> API.TwoStepSignedIn {
        twoStepSent.append((ticket, code))
        return try twoStepResult.get()
    }

    func register(email: String, password: String, name: String?, captcha: String?) async throws -> RegistrationResult {
        try registerResult.get()
    }

    func verify(email: String, password: String, code: String, name: String?) async throws -> User {
        verified.append((email, password, code))
        return try verifyResult.get()
    }

    func resendCode(email: String) async throws { resent.append(email) }

    /// The one-time codes asked for, and what checking one answers.
    var codeRequests: [String] = []
    var codeStartError: APIError?
    var codeSignInResult: Result<User, APIError> = .failure(.server(code: "UNAUTHORIZED", message: "auth.codeWrong", status: 401))
    var codeSignIns: [(email: String, code: String)] = []

    func codeStart(email: String) async throws {
        codeRequests.append(email)
        if let codeStartError { throw codeStartError }
    }

    func codeSignIn(email: String, code: String) async throws -> User {
        codeSignIns.append((email, code))
        return try codeSignInResult.get()
    }

    func requestPasswordReset(email: String) async throws {
        if let resetError { throw resetError }
    }

    /// Face ID: the challenges asked for, what each answers, and the keys registered.
    var challengeAnswer: Result<API.BiometricChallenge, APIError> = .success(API.BiometricChallenge(challenge: "a-challenge-from-the-server", active: true))
    var challenges: [String] = []
    var biometricSignInResult: Result<User, APIError> = .success(FakeAccountService.user)
    var biometricSignIns: [(keyId: String, challenge: String, signature: String)] = []
    var registeredKeys: [(keyId: String, publicKey: String)] = []
    var biometricRegisterError: APIError?
    var removedKeys: [String] = []
    var keyList = API.BiometricKeyList(ready: true, keys: [])

    func biometricChallenge(keyId: String) async throws -> API.BiometricChallenge {
        challenges.append(keyId)
        return try challengeAnswer.get()
    }
    func biometricSignIn(keyId: String, challenge: String, signature: String) async throws -> User {
        biometricSignIns.append((keyId, challenge, signature))
        return try biometricSignInResult.get()
    }
    func biometricRegister(keyId: String, publicKey: String, deviceName: String?) async throws {
        if let biometricRegisterError { throw biometricRegisterError }
        registeredKeys.append((keyId, publicKey))
    }
    func biometricKeys() async throws -> API.BiometricKeyList { keyList }
    func biometricRemove(keyId: String) async throws -> Bool {
        removedKeys.append(keyId)
        return true
    }

    var resetWithCodeResult: Result<RegistrationResult, APIError> = .failure(.server(code: "UNAUTHORIZED", message: "auth.codeWrong", status: 401))
    var codeResets: [(email: String, code: String, password: String)] = []

    func resetWithCode(email: String, code: String, password: String) async throws -> RegistrationResult {
        codeResets.append((email, code, password))
        return try resetWithCodeResult.get()
    }

    func signOut() async throws {}
    func updateName(_ name: String) async throws -> User { Self.user }

    var details = ProfileDetails.none
    var detailPatches: [API.DetailsPatch] = []
    var nameParts: [(String, String)] = []

    func updateNameParts(first: String, last: String) async throws -> User {
        nameParts.append((first, last))
        details.firstName = first
        details.lastName = last
        return Self.user
    }

    /// Set to make reading the profile's details fail, as a phone offline would.
    var detailsError: APIError?

    func profileDetails() async throws -> ProfileDetails {
        if let detailsError { throw detailsError }
        return details
    }

    var photo = ProfilePhotoInfo(ready: true, url: nil)
    var photoBytes: [String: Data] = [:]
    var photoUploads: [Data] = []

    func profilePhoto() async throws -> ProfilePhotoInfo { photo }
    func profilePhotoData(path: String) async throws -> Data? { photoBytes[path] }
    func uploadProfilePhoto(jpeg: Data) async throws -> ProfilePhotoInfo {
        photoUploads.append(jpeg)
        photo = ProfilePhotoInfo(ready: true, url: "/api/profile/photo/2?v=\(photoUploads.count)")
        return photo
    }
    func removeProfilePhoto() async throws -> ProfilePhotoInfo {
        photo = ProfilePhotoInfo(ready: photo.ready, url: nil)
        return photo
    }

    func saveProfileDetails(_ patch: API.DetailsPatch) async throws -> ProfileDetails {
        detailPatches.append(patch)
        if let phone = patch.phone { details.phone = phone.value.flatMap(PhoneNumber.normalise) }
        if let gender = patch.gender { details.gender = gender.value }
        if let birthday = patch.birthday { details.birthday = birthday.value }
        return details
    }
    func changePassword(current: String, new: String) async throws {}
    func changeEmail(_ email: String, currentPassword: String) async throws -> User { Self.user }
    /// When set, reading the profile fails with it; `profileZone` is the area it answers.
    var profileError: APIError?
    var profileZone: String?
    func profile() async throws -> Profile {
        if let profileError { throw profileError }
        return Profile(locale: nil, deliveryZoneId: profileZone, cartId: nil)
    }
    func claimCart(_ cartId: String?, language: Language) async throws -> Profile { Profile(locale: nil, deliveryZoneId: nil, cartId: cartId) }
    func saveLanguage(_ language: Language) async throws {}
    /// When set, reading the address book fails with it.
    var bookError: APIError?
    func addresses() async throws -> [SavedAddress] {
        if let bookError { throw bookError }
        return book
    }
    func sellerIdentity() async throws -> SellerIdentity { SellerIdentity(kind: "customer", userId: 2, vendorId: nil, role: nil) }

    var saved: [String] = []
    var savedWrites: [(String, Bool)] = []

    /// Why the account's Saved list could not be read, when a test says so.
    var savedError: APIError?
    func savedProducts() async throws -> [String] {
        if let savedError { throw savedError }
        return saved
    }

    /// A save or an unsave the server refuses, when set.
    var setSavedError: APIError?
    func setSaved(_ productId: String, saved isSaved: Bool) async throws -> [String] {
        if let setSavedError { throw setSavedError }
        savedWrites.append((productId, isSaved))
        saved = isSaved ? Array(Set(saved + [productId])).sorted() : saved.filter { $0 != productId }
        return saved
    }

    var wishes: [(String, String)] = []
    var unwished: [String] = []
    /// What is on the shopper's lists — never in Saved by being wished.
    var wished: [String] = []

    func wish(_ productId: String, visibility: String, title: String) async throws -> WishAnswer {
        wishes.append((productId, visibility))
        wished = Array(Set(wished + [productId])).sorted()
        return WishAnswer(listId: visibility == "public" ? 2 : 1, title: title, created: true)
    }

    /// Taking a product off the lists, refused when set.
    var unwishError: APIError?
    func unwish(_ productId: String) async throws {
        if let unwishError { throw unwishError }
        unwished.append(productId)
        saved = saved.filter { $0 != productId }
        wished = wished.filter { $0 != productId }
    }

    /// Reading the lists, refused when set.
    var wishedError: APIError?
    func wishedProducts() async throws -> [String] {
        if let wishedError { throw wishedError }
        return wished
    }
}

/// Orders that remember what was placed.
final class FakeOrderService: OrderServicing, @unchecked Sendable {
    var placed: [API.PlaceOrder] = []
    var refusal: APIError?

    func orders(page: Int, filters: OrderFilters) async throws -> OrderPage { OrderPage(rows: [], total: 0, page: page, pageSize: 20) }

    /// No order by any reference unless a test sets one, which is what the
    /// server answers for one that is not this account's.
    var orderAnswer: Result<OrderDetail?, APIError> = .success(nil)
    func order(reference: String) async throws -> OrderDetail? { try orderAnswer.get() }

    func place(_ order: API.PlaceOrder) async throws -> PlacedOrder {
        if let refusal { throw refusal }
        placed.append(order)
        return PlacedOrder(reference: "NL-20261018-YNTM9", total: Money(fils: 10_250))
    }
}

/// A catalogue whose search answers what it was asked, after a delay a test chooses.
final class FakeCatalogService: CatalogServicing, @unchecked Sendable {
    var asked: [String] = []
    var delays: [String: Duration] = [:]

    /// Each shelf asked for: `department` alone, or `department/sub` for a subcategory's own.
    var shelvesAsked: [String] = []
    func products(first: Int, department: String?, language: Language) async throws -> [Product] {
        shelvesAsked.append(department ?? "")
        return []
    }
    /// Each shelf as the server is asked for it, what a test says it holds —
    /// one not set holds nothing — and the ones that cannot be read.
    var asks: [ShelfAsk] = []
    var answers: [ShelfAsk: [Product]] = [:]
    var failing: Set<ShelfAsk> = []
    func shelf(_ ask: ShelfAsk, first: Int, language: Language) async throws -> [Product] {
        asks.append(ask)
        shelvesAsked.append([ask.department, ask.sub].compactMap { $0 }.joined(separator: "/"))
        if failing.contains(ask) { throw APIError.offline }
        return answers[ask] ?? []
    }
    func product(handle: String, language: Language) async throws -> Product? { nil }
    func departmentCounts() async throws -> [String: Int] { [:] }
    func bestsellers(language: Language) async throws -> [Product] { [] }
    func trending(language: Language) async throws -> [Product] { [] }
    func stores(language: Language) async throws -> [StoreCard] { [] }
    func store(slug: String, language: Language) async throws -> StorePage? { nil }
    func brands() async throws -> [BrandCount] { [] }
    func contact() async throws -> ShopContact { ShopContact.fallback }

    /// Each `department/sub` the stores were asked for, `department/` with no sub.
    var storesAsked: [String] = []
    func storesSelling(department: String, sub: String?, language: Language) async throws -> [StoreCard] {
        storesAsked.append("\(department)/\(sub ?? "")")
        return []
    }

    func search(_ query: String, department: String?, limit: Int, language: Language) async throws -> SearchResult {
        asked.append(query)
        if let delay = delays[query] { try await Task.sleep(for: delay) }
        return SearchResult(products: [], total: query.count, correctedTo: nil)
    }
}

/// A product made for a test from a recorded one, with only what the test
/// asks about changed: its brand, its tags, what it cost before, the day it
/// last changed.
func madeProduct(_ id: String, department: String? = "Electronics", brand: String? = nil, tags: [String] = [],
                 was: String? = nil, updatedAt: String? = nil) throws -> Product {
    let root = try XCTUnwrap(try JSONSerialization.jsonObject(with: Bundle.main.resource("demo.commerce.products.related", "json")) as? [String: Any])
    let result = try XCTUnwrap(root["result"] as? [String: Any])
    let answer = try XCTUnwrap((result["data"] as? [String: Any])?["json"] as? [[String: Any]])
    var made = try XCTUnwrap(answer.last)
    made["id"] = id
    made["handle"] = "product-\(id)"
    made["productType"] = NSNull()
    if let department { made["productType"] = department }
    made["subcategory"] = NSNull()
    made["tags"] = tags
    var attributes: [[String: String]] = []
    if let brand { attributes.append(["namespace": "spec", "key": "brand", "label": "Brand", "value": brand]) }
    made["attributes"] = attributes
    if let updatedAt { made["updatedAt"] = updatedAt }
    var variants = try XCTUnwrap(made["variants"] as? [[String: Any]])
    for index in variants.indices {
        guard let was else { continue }
        variants[index]["compareAtPrice"] = ["amount": was, "currencyCode": "KWD"]
    }
    made["variants"] = variants
    return try TRPCClient.makeDecoder().decode(Product.self, from: JSONSerialization.data(withJSONObject: made))
}

/// A suite of its own per test, so stored ids never leak between tests.
func isolatedDefaults(_ name: String = UUID().uuidString) -> UserDefaults {
    let defaults = UserDefaults(suiteName: "netlet.tests.\(name)")!
    defaults.removePersistentDomain(forName: "netlet.tests.\(name)")
    return defaults
}

/// A phone with Face ID whose Secure Enclave is a set of ids: a key signs
/// unless it has been told the faces changed, or the prompt is closed.
@MainActor
final class FakeKeychain: BiometricKeychain {
    var current: BiometricState = .ready(.faceID)
    var keys: Set<String> = []
    var changed: Set<String> = []
    var cancels = false
    var prompts: [String] = []
    var signed: [(keyId: String, message: String)] = []

    func state() -> BiometricState { current }
    func hasKey(_ keyId: String) -> Bool { keys.contains(keyId) }
    func confirm(reason: String) async throws {
        prompts.append(reason)
        if cancels { throw BiometricFailure.cancelled }
    }
    func makeKey(_ keyId: String) throws -> String {
        keys.insert(keyId)
        changed.remove(keyId)
        return Data([0x04] + Array(repeating: UInt8(9), count: 64)).base64EncodedString()
    }
    func sign(_ keyId: String, message: Data, reason: String) async throws -> String {
        prompts.append(reason)
        if cancels { throw BiometricFailure.cancelled }
        guard keys.contains(keyId), !changed.contains(keyId) else { throw BiometricFailure.changed }
        signed.append((keyId, String(decoding: message, as: UTF8.self)))
        return "c2lnbmVk"
    }
    func deleteKey(_ keyId: String) { keys.remove(keyId) }
}
