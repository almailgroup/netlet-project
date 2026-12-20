import Foundation
import Observation

/// Checkout confirms — the web's `Checkout`: where it goes, who the driver
/// rings, how it is paid, and placing the order.
///
/// **It confirms; it does not ask, on the owner's word** ("in the checkout
/// page you should only confirm your details — your location and your
/// preferred payment method — and then you can place order"). The address is
/// the saved one in use, chosen in the cart (`DeliveryModel.inUse`), and the
/// order is placed from its own parts, name and number; only a number the
/// driver can ring is ever typed here, and only when neither the address nor
/// the account has one. Payment is cash on delivery, and every figure is the
/// server's: the app sends the bag and the address, and the server prices it,
/// takes the stock and freezes the order.
@Observable
@MainActor
final class CheckoutViewModel {
    /// The number on "Your profile", for an address that carries none.
    private(set) var accountPhone = ""
    /// The number typed here, when neither the address nor the account has one.
    var typedPhone = ""
    private(set) var placing = false
    private(set) var refusal: APIError?

    private let orders: OrderServicing
    private let account: AccountServicing
    private let defaults: UserDefaults
    let reference: ReferenceData
    /// The code, the gift card and the points, chosen in the cart or here —
    /// the one model both draw (`BagSavingsCard`).
    let savings: SavingsModel?
    static let lastAddressKey = "netlet.lastAddressId"

    init(orders: OrderServicing, account: AccountServicing, savings: SavingsModel? = nil, defaults: UserDefaults = .standard, reference: ReferenceData = .shared) {
        self.orders = orders
        self.account = account
        self.savings = savings
        self.defaults = defaults
        self.reference = reference
    }

    /// The points to spend and the account's own number.
    func load(user: User?) async {
        guard user != nil else { return }
        await savings?.loadBalance(signedIn: true)
        if let phone = try? await account.profileDetails().phone, !phone.isEmpty {
            accountPhone = PhoneNumber.display(phone)
        }
    }

    /// The address a book starts from when none is in the area in use — the
    /// one used last here, else the first (`addressToUse` on the web) — so an
    /// order always has the door the shopper picked most recently.
    nonisolated static func fallback(_ book: [SavedAddress], lastUsed: Int?) -> SavedAddress? {
        book.first { $0.id == lastUsed } ?? book.first
    }

    /// A press on Confirm that got no answer — a dropped connection, a timeout,
    /// a fault, an answer that could not be read — rather than the server's
    /// own refusal. The server commits the order first and answers second, so
    /// the order may have been placed and its answer lost: it is never said as
    /// "could not be placed", which over an order that exists invites a second
    /// one by hand (the web's `placeFailure`). A phone that was offline never
    /// sent it.
    nonisolated static func unanswered(_ error: APIError) -> Bool {
        switch error {
        case .server(_, _, let status): return status >= 500
        case .timedOut, .transport, .decoding, .unexpected: return true
        case .offline, .cancelled, .twoStepNeeded: return false
        }
    }

    /// What an emptied checkout says after a press that failed (the web's
    /// `emptiedNoteKey`): the cart having changed under it when that is what
    /// the server said, else that the order may have gone through; nothing
    /// when no press failed.
    nonisolated static func emptiedNoteKey(refusalKey: String?) -> String? {
        guard let refusalKey else { return nil }
        return refusalKey == "order.cartChanged" ? "order.cartChanged" : "checkout.maybePlaced"
    }

    /// The driver's number: the address's, else the account's, else typed here.
    func phone(for address: SavedAddress?) -> String {
        address?.contactPhone?.trimmingCharacters(in: .whitespacesAndNewlines).nilIfEmpty
            ?? accountPhone.nilIfEmpty
            ?? typedPhone.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    /// A saved address with no number, on an account with none: the driver
    /// has to be able to ring the door, so the box is drawn.
    func asksPhone(for address: SavedAddress?) -> Bool {
        guard let address else { return false }
        return (address.contactPhone ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && accountPhone.isEmpty
    }

    /// What this bag comes to with the code, the points and the card taken off.
    func bill(for cart: Cart) -> Till.Bill {
        savings?.bill(for: cart) ?? Till.settle(goods: cart.subtotal - (cart.codeDiscount ?? .zero), delivery: cart.delivery.total, tax: cart.tax?.amount ?? .zero)
    }

    /// Why Place order cannot be pressed yet, first reason first — said under
    /// the button, and a press on the sentence goes to the fix.
    func blocker(for cart: Cart?, address: SavedAddress?) -> String? {
        guard let cart, !cart.isEmpty else { return "checkout.needItems" }
        // A line asking for more than is left is lowered in the bag first,
        // rather than refused after the press (`BagStock.shortLines`).
        if !BagStock.shortLines(cart.items).isEmpty { return "checkout.needFewer" }
        // A product's own code that no longer applies is removed first (0074).
        if cart.items.contains(where: { $0.codeProblem != nil }) { return "checkout.codeProblem" }
        // A delivery day a store no longer offers is chosen again in the cart
        // (0085) — only for a store whose lines are going in this order.
        if let stores = cart.stores, stores.contains(where: { store in
            store.slotGone && cart.items.contains { $0.vendor?.id == store.vendorId }
        }) { return "checkout.slotGone" }
        if !cart.cod.available { return "checkout.needCod" }
        guard let address else { return "checkout.needAddressChoice" }
        return Validation.savedAddressProblem(address, phone: phone(for: address), requiredParts: reference.requiredParts)
    }

    /// The reason cash on delivery is refused for this bag, in the shop's words.
    func codRefusal(for cart: Cart, language: LanguageSettings) -> String? {
        guard !cart.cod.available, let because = cart.cod.because else { return nil }
        if because.kind == "shop" { return language.t("checkout.codUnavailableShop") }
        if because.kind == "ceiling", let ceiling = because.ceiling, let amount = Money(amount: ceiling) {
            return language.t("checkout.codUnavailableCeiling", ["name": because.vendorName, "amount": amount.formatted(language.current)])
        }
        return language.t("checkout.codUnavailableSeller", ["name": because.vendorName])
    }

    /// Places the order to the saved address, from its own parts, name and
    /// number. Nil when something is missing or the server refused; the reason
    /// is then on `refusal` or `blocker(for:address:)`.
    func place(cart: Cart?, address: SavedAddress?, accountName: String? = nil, skip: [String] = [], quotedTotal: String? = nil) async -> PlacedOrder? {
        refusal = nil
        guard let cart, let address, blocker(for: cart, address: address) == nil else { return nil }
        placing = true
        defer { placing = false }
        let parts = (address.parts ?? AddressParts()).cleaned()
        let name = address.contactName?.trimmingCharacters(in: .whitespacesAndNewlines).nilIfEmpty
            ?? accountName?.trimmingCharacters(in: .whitespacesAndNewlines).nilIfEmpty
        let notes = (address.addressNotes ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        let taken = savings?.orderFields(for: cart)
        let order = API.PlaceOrder(
            cartId: cart.id,
            paymentMethod: "cod",
            contactName: name,
            contactPhone: PhoneNumber.normalise(phone(for: address)),
            deliveryZoneId: address.governorate,
            addressNotes: notes.nilIfEmpty,
            addressParts: parts.isEmpty ? nil : parts,
            // An address kept as a line before the parts existed is sent as its line.
            addressLine: parts.isEmpty ? address.line(.en).nilIfEmpty : nil,
            giftClaims: HeldClaims.all(defaults).map { API.GiftClaim(token: $0.token, productId: $0.productId) }.nilIfEmpty,
            pin: address.pin,
            usePoints: taken?.usePoints,
            voucherCode: taken?.voucherCode,
            giftCardCode: taken?.giftCardCode,
            // The lines left out stay in the bag; the order is of the rest.
            skip: skip.nilIfEmpty,
            // What the server last said the bag comes to (`CartModel.quotedTotal`),
            // which the page waits to settle before it can be pressed.
            expectTotal: quotedTotal
        )
        do {
            let placed = try await orders.place(order)
            defaults.set(address.id, forKey: Self.lastAddressKey)
            return placed
        } catch {
            refusal = APIError.from(error)
            return nil
        }
    }
}
