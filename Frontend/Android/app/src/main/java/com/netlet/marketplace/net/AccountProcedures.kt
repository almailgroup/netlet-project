package com.netlet.marketplace.net

import com.netlet.marketplace.model.AddressParts
import com.netlet.marketplace.model.CodeStarted
import com.netlet.marketplace.model.OrderDetail
import com.netlet.marketplace.model.OrderPage
import com.netlet.marketplace.model.Pin
import com.netlet.marketplace.model.PlacedOrder
import com.netlet.marketplace.model.ProfileAnswer
import com.netlet.marketplace.model.RegistrationResult
import com.netlet.marketplace.model.SavedAddress
import com.netlet.marketplace.model.SignupOptions
import com.netlet.marketplace.model.User
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement

/** Signing in, the address book, checkout and the orders — the iPhone app's `API` for each. */
object AccountApi {
    @Serializable data class SignIn(val email: String, val password: String, val remember: Boolean)
    @Serializable data class Register(val email: String, val password: String, val name: String? = null, val captcha: String? = null)
    @Serializable data class Verify(val email: String, val password: String, val code: String, val name: String? = null, val remember: Boolean)
    @Serializable data class Email(val email: String)
    @Serializable data class CodeSignIn(val email: String, val code: String, val remember: Boolean)
    /** Google's identity token and the nonce whose hash Google was handed (`providerSignIn`). */
    @Serializable data class ProviderSignIn(val idToken: String, val nonce: String, val remember: Boolean)
    /** The ticket a sign-in answered with and the authenticator's code, or a backup code (`auth.twoStepVerify`). */
    @Serializable data class TwoStepVerify(val ticket: String, val code: String)
    /** Signed in by the second step, and whether a backup code was spent on it. */
    @Serializable data class TwoStepSignedIn(
        val id: Int,
        val email: String? = null,
        val phone: String? = null,
        val name: String? = null,
        val role: String = "user",
        val usedBackupCode: Boolean = false,
    ) {
        val user: User get() = User(id, email, phone, name, role)
    }
    @Serializable data class ProfileUpdate(val locale: String? = null, val cartId: String? = null)
    /** A page of orders under My orders' filters: a status, the words searched, the last days or two days of the shopper's own. */
    @Serializable data class OrderList(
        val page: Int? = null,
        val pageSize: Int? = null,
        val view: String? = null,
        val q: String? = null,
        val period: String? = null,
        val from: String? = null,
        val to: String? = null,
    )
    @Serializable data class Reference(val reference: String)
    @Serializable data class AddressInput(
        val label: String,
        val contactName: String? = null,
        val contactPhone: String? = null,
        val governorate: String? = null,
        val addressNotes: String? = null,
        val pin: Pin? = null,
        val parts: AddressParts,
    )
    /** An address saved again in full: every field it is sent, one left out written as none. */
    @Serializable data class AddressUpdate(
        val id: Int,
        val label: String,
        val contactName: String? = null,
        val contactPhone: String? = null,
        val governorate: String? = null,
        val addressNotes: String? = null,
        val pin: Pin? = null,
        val parts: AddressParts,
    )
    /** The account's default address; null clears it. Always sent, a null included, so it is built by hand. */
    fun defaultAddressInput(addressId: Int?): kotlinx.serialization.json.JsonObject = kotlinx.serialization.json.buildJsonObject {
        put("addressId", addressId?.let { kotlinx.serialization.json.JsonPrimitive(it) } ?: kotlinx.serialization.json.JsonNull)
    }
    @Serializable data class DefaultSaved(val saved: Boolean)
    @Serializable data class PlaceOrder(
        val cartId: String,
        val paymentMethod: String,
        val contactName: String? = null,
        val contactPhone: String? = null,
        val deliveryZoneId: String? = null,
        val addressNotes: String? = null,
        val addressParts: AddressParts? = null,
        val addressLine: String? = null,
        val pin: Pin? = null,
        /** The total the shopper was shown: a total that moved is refused for them to see (`order.totalMoved`). */
        val expectTotal: String? = null,
        /** Presents claimed off a gift list on this phone while signed out, so the order marks them bought. */
        val giftClaims: List<HeldGift>? = null,
        /** The lines left out of this checkout (Buy now's), which stay in the bag. */
        val skip: List<String>? = null,
        /** Spend the account's points on this order (sent only when some are spent). */
        val usePoints: Boolean? = null,
        /** A discount code for the whole order, as typed and quoted. */
        val voucherCode: String? = null,
        /** A gift card paying toward what is left. */
        val giftCardCode: String? = null,
    )

    @Serializable data class HeldGift(val token: String, val productId: String)
    /** Paying a cash order online instead (0086): the way chosen, and the figure the sheet showed. */
    @Serializable data class PayStart(val reference: String, val method: String, val expectOwed: String)
    @Serializable data class PayFinish(val paymentId: Int, val outcome: String)

    val me = Procedure.query("auth.me", User.serializer().nullable)

    /**
     * Signing in with a fingerprint or a face (`auth.biometricChallenge`,
     * `auth.biometricSignIn`, `auth.biometricRegister`, `auth.biometricKeys`,
     * `auth.biometricRemove`): a challenge for this phone's key, the challenge
     * signed, and the phones the account has it on. `active` says whether
     * NetLet still holds the key; `ready` is false until migration 0078.
     */
    @Serializable data class BiometricKeyInput(val keyId: String)
    @Serializable data class BiometricChallenge(val challenge: String, val active: Boolean)
    @Serializable data class BiometricSignIn(val keyId: String, val challenge: String, val signature: String, val remember: Boolean)
    @Serializable data class BiometricRegister(val keyId: String, val publicKey: String, val deviceName: String? = null)
    @Serializable data class BiometricRegistered(val ok: Boolean = true)
    @Serializable data class BiometricKey(val keyId: String, val deviceName: String? = null, val createdAt: String, val lastUsedAt: String? = null)
    @Serializable data class BiometricKeyList(val ready: Boolean, val keys: List<BiometricKey> = emptyList())
    @Serializable data class BiometricRemoved(val removed: Boolean)

    /**
     * Where the account is signed in (`auth.sessions`, `auth.endSession`,
     * `auth.endOtherSessions`, migration 0098): every session NetLet can end,
     * this one first. `ready` is false until 0098 is pasted; `id` is the
     * SHA-256 of the session's secret, which ending one takes.
     */
    @Serializable data class SignedInSession(
        val id: String,
        val side: String,
        val device: String? = null,
        val address: String? = null,
        val createdAt: String,
        val lastSeenAt: String,
        val current: Boolean = false,
    )
    @Serializable data class SignedInSessions(val ready: Boolean, val sessions: List<SignedInSession> = emptyList())
    @Serializable data class SessionInput(val id: String)
    @Serializable data class SessionEnded(val ended: Boolean, val signedOut: Boolean = false)
    @Serializable data class SessionsEnded(val ended: Int)

    val biometricChallenge = Procedure.mutation("auth.biometricChallenge", BiometricKeyInput.serializer(), BiometricChallenge.serializer())
    val biometricSignIn = Procedure.mutation("auth.biometricSignIn", BiometricSignIn.serializer(), User.serializer())
    val biometricRegister = Procedure.mutation("auth.biometricRegister", BiometricRegister.serializer(), BiometricRegistered.serializer())
    val biometricKeys = Procedure.query("auth.biometricKeys", BiometricKeyList.serializer())
    val biometricRemove = Procedure.mutation("auth.biometricRemove", BiometricKeyInput.serializer(), BiometricRemoved.serializer())
    val sessions = Procedure.query("auth.sessions", SignedInSessions.serializer())
    val endSession = Procedure.mutation("auth.endSession", SessionInput.serializer(), SessionEnded.serializer())
    val endOtherSessions = Procedure.mutation("auth.endOtherSessions", SessionsEnded.serializer())
    val paymentStart = Procedure.mutation("orders.paymentStart", PayStart.serializer(), com.netlet.marketplace.model.StartedPayment.serializer())
    val paymentTest = Procedure.mutation("orders.paymentTest", PayFinish.serializer(), com.netlet.marketplace.model.TestPayment.serializer())
    val signupOptions = Procedure.query("auth.signupOptions", SignupOptions.serializer())
    val providers = Procedure.query("auth.providers", com.netlet.marketplace.model.SignInProviders.serializer())
    val googleSignIn = Procedure.mutation("auth.googleSignIn", ProviderSignIn.serializer(), User.serializer())
    val signIn = Procedure.mutation("auth.login", SignIn.serializer(), User.serializer())
    val twoStepVerify = Procedure.mutation("auth.twoStepVerify", TwoStepVerify.serializer(), TwoStepSignedIn.serializer())
    val register = Procedure.mutation("auth.register", Register.serializer(), RegistrationResult.serializer())
    val verifyEmail = Procedure.mutation("auth.verifyEmail", Verify.serializer(), User.serializer())
    val codeStart = Procedure.mutation("auth.codeStart", Email.serializer(), CodeStarted.serializer())
    val codeSignIn = Procedure.mutation("auth.codeSignIn", CodeSignIn.serializer(), User.serializer())
    val signOut = Procedure.mutation("auth.logout", JsonElement.serializer())
    val updateProfile = Procedure.mutation("customer.profile.update", ProfileUpdate.serializer(), ProfileAnswer.serializer())
    val addresses = Procedure.query("customer.addresses.list", ListSerializer(SavedAddress.serializer()))
    val addAddress = Procedure.mutation("customer.addresses.add", AddressInput.serializer(), SavedAddress.serializer())
    val updateAddress = Procedure.mutation("customer.addresses.update", AddressUpdate.serializer(), SavedAddress.serializer())
    val setDefaultAddress = Procedure.mutation("customer.defaults.setAddress", kotlinx.serialization.json.JsonObject.serializer(), DefaultSaved.serializer())
    val defaults = Procedure.query("customer.defaults.get", com.netlet.marketplace.model.CustomerDefaults.serializer())
    val orders = Procedure.query("orders.list", OrderList.serializer(), OrderPage.serializer())
    val order = Procedure.query("orders.get", Reference.serializer(), OrderDetail.serializer().nullable)
    val placeOrder = Procedure.mutation("orders.place", PlaceOrder.serializer(), PlacedOrder.serializer())
}

/** Somebody else's published wishlist, as a giver sees it: found by number, name or link, a present claimed and let go. */
object GiftApi {
    @Serializable data class Token(val token: String)
    @Serializable data class Phone(val phone: String)
    @Serializable data class Name(val name: String)
    /** [shownAs] is the name the owner is shown once it arrives; null (left out) stays anonymous. */
    @Serializable data class Claim(val token: String, val productId: String, val shownAs: String? = null)
    @Serializable data class Release(val token: String, val productId: String)

    val byToken = Procedure.query("wishlists.byToken", Token.serializer(), com.netlet.marketplace.model.GiftList.serializer().nullable)
    val byPhone = Procedure.query("wishlists.findByPhone", Phone.serializer(), ListSerializer(com.netlet.marketplace.model.GiftList.serializer()))
    val byName = Procedure.query("wishlists.findByName", Name.serializer(), ListSerializer(com.netlet.marketplace.model.GiftList.serializer()))
    val claim = Procedure.mutation("wishlists.claim", Claim.serializer(), JsonElement.serializer())
    val release = Procedure.mutation("wishlists.release", Release.serializer(), JsonElement.serializer())
}

/** Saved items, the notices and the profile's details. */
object MoreAccountApi {
    @Serializable data class SavedChange(val productId: String, val saved: Boolean)
    @Serializable data class Ids(val ids: List<String>, val locale: String)
    @Serializable data class Page(val page: Int)
    @Serializable data class MarkRead(val ids: List<Int>? = null, val all: Boolean? = null)
    @Serializable data class RowId(val id: Int)
    @Serializable data class NameParts(val firstName: String, val lastName: String)
    @Serializable data class PhonePatch(val phone: String?)

    val saved = Procedure.query("customer.saved.list", ListSerializer(String.serializer()))
    val setSaved = Procedure.mutation("customer.saved.set", SavedChange.serializer(), ListSerializer(String.serializer()))
    val productsByIds = Procedure.query("commerce.products.byIds", Ids.serializer(), ListSerializer(com.netlet.marketplace.model.Product.serializer()))
    val notices = Procedure.query("notifications.list", Page.serializer(), com.netlet.marketplace.model.NoticePage.serializer())
    val markRead = Procedure.mutation("notifications.markRead", MarkRead.serializer(), JsonElement.serializer())
    val unread = Procedure.query("notifications.unread", Int.serializer())
    val supportUnread = Procedure.query("support.unread", Int.serializer())
    val removeAddress = Procedure.mutation("customer.addresses.remove", RowId.serializer(), JsonElement.serializer())
    val updateName = Procedure.mutation("auth.updateNameParts", NameParts.serializer(), User.serializer())
    val details = Procedure.query("customer.details.get", com.netlet.marketplace.model.ProfileDetails.serializer())
    val saveDetails = Procedure.mutation("customer.details.save", PhonePatch.serializer(), com.netlet.marketplace.model.ProfileDetails.serializer())
}

/** The wishlists, the points and the notice switches. */
object WishApi {
    @Serializable data class ListId(val listId: Int)
    @Serializable data class ListItemId(val listId: Int, val itemId: Int)
    @Serializable data class Wish(val productId: String, val visibility: String, val title: String)
    @Serializable data class Unwish(val productId: String)
    @Serializable data class NoticeSwitch(val kind: String, val enabled: Boolean)
    @Serializable data class EmailChoice(val allows: Boolean)

    val mine = Procedure.query("wishlists.mine", ListSerializer(com.netlet.marketplace.model.WishlistSummary.serializer()))
    val get = Procedure.query("wishlists.get", ListId.serializer(), com.netlet.marketplace.model.WishlistDetail.serializer())
    val removeItem = Procedure.mutation("wishlists.removeItem", ListItemId.serializer(), JsonElement.serializer())
    val wish = Procedure.mutation("wishlists.wish", Wish.serializer(), com.netlet.marketplace.model.WishAnswer.serializer())
    val wishedIds = Procedure.query("wishlists.wishedIds", ListSerializer(String.serializer()))
    val unwish = Procedure.mutation("wishlists.unwish", Unwish.serializer(), com.netlet.marketplace.model.UnwishAnswer.serializer())

    /** A new list, made from the Public or the Private tile: that kind at once. */
    @Serializable data class Create(val title: String, val visibility: String)
    /** What changes on a list; absent is unchanged, an empty `ownerName` clears it. */
    @Serializable data class Change(val listId: Int, val title: String? = null, val visibility: String? = null, val ownerName: String? = null)
    /** One item to the other kind of list or to Saved items, made under `title` if there is none. */
    @Serializable data class Move(val listId: Int, val itemId: Int, val to: String, val title: String)

    /** A published list's share token, asked for on the screen where somebody may share it; null for a private one. */
    val shareLink = Procedure.query("wishlists.shareLink", ListId.serializer(), String.serializer().nullable)
    val create = Procedure.mutation("wishlists.create", Create.serializer(), JsonElement.serializer())
    val update = Procedure.mutation("wishlists.update", Change.serializer(), JsonElement.serializer())
    val remove = Procedure.mutation("wishlists.remove", ListId.serializer(), JsonElement.serializer())
    val moveItem = Procedure.mutation("wishlists.moveItem", Move.serializer(), com.netlet.marketplace.model.WishMoveAnswer.serializer())
    /** The number a family finds the published lists by. */
    val phone = Procedure.query("wishlists.phone", String.serializer().nullable)
    val setPhone = Procedure.mutation("wishlists.setPhone", kotlinx.serialization.json.JsonObject.serializer(), String.serializer().nullable)
    val addItem = Procedure.mutation("wishlists.addItem", kotlinx.serialization.json.JsonObject.serializer(), JsonElement.serializer())

    /** The number, or null to stop being findable — said, since the server tells absent from null. */
    fun phoneInput(phone: String?): kotlinx.serialization.json.JsonObject = kotlinx.serialization.json.buildJsonObject {
        put("phone", phone?.let { kotlinx.serialization.json.JsonPrimitive(it) } ?: kotlinx.serialization.json.JsonNull)
    }

    /**
     * A product onto a list, or its note changed: the server keeps a note it
     * is not sent, so a note emptied is sent as null (the iPhone left it out,
     * and so could not clear one, until it was fixed the same way).
     */
    fun addItemInput(listId: Int, productId: String, note: NoteChange = NoteChange.Keep): kotlinx.serialization.json.JsonObject = kotlinx.serialization.json.buildJsonObject {
        put("listId", kotlinx.serialization.json.JsonPrimitive(listId))
        put("productId", kotlinx.serialization.json.JsonPrimitive(productId))
        when (note) {
            NoteChange.Keep -> {}
            NoteChange.Clear -> put("note", kotlinx.serialization.json.JsonNull)
            is NoteChange.Set -> put("note", kotlinx.serialization.json.JsonPrimitive(note.text))
        }
    }

    /** What happens to an item's note when it is sent. */
    sealed interface NoteChange {
        data object Keep : NoteChange
        data object Clear : NoteChange
        data class Set(val text: String) : NoteChange

        companion object {
            /** What the box holds, trimmed: nothing clears the note. */
            fun of(typed: String): NoteChange = typed.trim().let { if (it.isEmpty()) Clear else Set(it.take(MAX_NOTE)) }
            /** The server's ceiling on a note. */
            const val MAX_NOTE = 280
        }
    }
    val rewards = Procedure.query("rewards.mine", com.netlet.marketplace.model.Rewards.serializer())
    val cashOut = Procedure.mutation("rewards.cashOut", JsonElement.serializer())
    val noticeSwitches = Procedure.query("customer.notifications.list", ListSerializer(com.netlet.marketplace.model.NoticePreference.serializer()))
    val setNoticeSwitch = Procedure.mutation("customer.notifications.set", NoticeSwitch.serializer(), JsonElement.serializer())
    val channels = Procedure.query("notifications.channels", com.netlet.marketplace.model.NoticeChannels.serializer())
    val email = Procedure.query("notifications.email", Boolean.serializer())
    val setEmail = Procedure.mutation("notifications.setEmail", EmailChoice.serializer(), JsonElement.serializer())
}

/** What a shopper can do about an order: cancel it, send an item back, buy it again. */
object AfterSalesApi {
    @Serializable data class Reference(val reference: String)
    @Serializable data class AskReturn(val reference: String, val orderItemId: Int, val kind: String, val reason: String, val note: String? = null)
    /** `cartId` is nullable, not optional: it is always sent, a null included, which the client's JSON would otherwise leave out. */
    fun buyAgainInput(reference: String, cartId: String?): kotlinx.serialization.json.JsonObject =
        kotlinx.serialization.json.buildJsonObject {
            put("reference", kotlinx.serialization.json.JsonPrimitive(reference))
            put("cartId", cartId?.let { kotlinx.serialization.json.JsonPrimitive(it) } ?: kotlinx.serialization.json.JsonNull)
        }

    val cancel = Procedure.mutation("orders.cancel", Reference.serializer(), JsonElement.serializer())
    /** A delivery rated on its three parts, with a comment or none (left out, the server keeps none). */
    @Serializable data class RateParcel(val reference: String, val parcelKey: String, val speed: Int, val condition: Int, val conduct: Int, val comment: String? = null)
    val rateDelivery = Procedure.mutation("orders.rateDelivery", RateParcel.serializer(), JsonElement.serializer())
    /** Damage in transit reported on some of a parcel's items, at most what they were sold for. */
    @Serializable data class FileClaim(val reference: String, val lineIds: List<Int>, val amount: String, val description: String, val evidenceUrl: String? = null)
    val claimDamage = Procedure.mutation("orders.claimDamage", FileClaim.serializer(), JsonElement.serializer())
    @Serializable data class ReturnId(val requestId: Int)
    /** A return the shopper takes back while nobody has collected it. */
    val cancelReturn = Procedure.mutation("orders.cancelReturn", ReturnId.serializer(), JsonElement.serializer())
    val requestReturn = Procedure.mutation("orders.requestReturn", AskReturn.serializer(), com.netlet.marketplace.model.RequestedReturn.serializer())
    @Serializable data class MoveAddress(val reference: String, val addressId: Int)
    val changeAddress = Procedure.mutation("orders.changeAddress", MoveAddress.serializer(), com.netlet.marketplace.model.AddressMoved.serializer())
    /** The parcels on the road, with their driver while they share it (the iPhone's `TrackingPanel`); asked again every 20 seconds while shown. */
    val tracking = Procedure.query(
        "orders.tracking", Reference.serializer(),
        kotlinx.serialization.builtins.ListSerializer(com.netlet.marketplace.model.TrackedParcel.serializer()),
    )
    val buyAgain = Procedure.mutation("orders.buyAgain", kotlinx.serialization.json.JsonObject.serializer(), com.netlet.marketplace.model.BuyAgainAnswer.serializer())
    val myReturns = Procedure.query("orders.myReturns", ListSerializer(com.netlet.marketplace.model.ShopperReturn.serializer()))

    /** A warranty claim on a delivered item: what stopped working and up to four `/media/…` photos the shopper uploaded. */
    @Serializable data class FileWarranty(val reference: String, val orderItemId: Int, val problem: String, val photos: List<String>)
    @Serializable data class ClaimId(val id: Int)
    val fileWarranty = Procedure.mutation("warranty.file", FileWarranty.serializer(), JsonElement.serializer())
    val withdrawWarranty = Procedure.mutation("warranty.withdraw", ClaimId.serializer(), JsonElement.serializer())

    /** `RETURN_REASONS` in `Shared/commerce/returnRequests.ts`, in its order. */
    val REASONS = listOf("damaged", "defective", "wrongItem", "notAsDescribed", "tooSmall", "tooLarge", "changedMind", "other")
}

/**
 * Rating what arrived: a review is anchored to an order line, so it is always
 * a verified purchase. `photos` has no default, so it is always sent: on an
 * edit it is the whole set, and leaving it out would mean "no change".
 */
object ReviewApi {
    @Serializable data class Write(val orderItemId: Int, val rating: Int, val title: String? = null, val body: String? = null, val photos: List<String>)
    @Serializable data class Edit(val reviewId: Int, val rating: Int, val title: String? = null, val body: String? = null, val photos: List<String>)
    @Serializable data class ReviewId(val reviewId: Int)

    val write = Procedure.mutation("reviews.write", Write.serializer(), com.netlet.marketplace.model.ReviewOutcome.serializer())
    val edit = Procedure.mutation("reviews.edit", Edit.serializer(), com.netlet.marketplace.model.ReviewOutcome.serializer())
    val remove = Procedure.mutation("reviews.remove", ReviewId.serializer(), JsonElement.serializer())

    /** The orders a product's reviews can be read in (`REVIEW_SORTS`). */
    val SORTS = listOf("newest", "highest", "lowest")
    @Serializable data class ForProduct(val productId: String, val limit: Int, val sort: String)
    val forProduct = Procedure.query("reviews.forProduct", ForProduct.serializer(), com.netlet.marketplace.model.ProductReviewsPage.serializer())

    /** What stops a review going, and which box it is said under. */
    data class Problem(val field: String, val key: String, val max: Int? = null)

    /**
     * Said with the press, first problem first: no stars, a box over the
     * server's length, or words carrying contact details (the contact
     * filter, which the server asks again). Null when it may go.
     */
    fun problem(rating: Int, title: String, body: String, rules: com.netlet.marketplace.core.AccountRules): Problem? = when {
        rating < 1 || rating > rules.ratingMax -> Problem("rating", "review.ratingRequired")
        title.trim().length > rules.maxReviewTitle -> Problem("title", "ios.tooLong", rules.maxReviewTitle)
        body.trim().length > rules.maxReviewBody -> Problem("body", "ios.tooLong", rules.maxReviewBody)
        com.netlet.marketplace.core.ContactFilter.findings("$title\n$body").isNotEmpty() -> Problem("body", "review.offPlatform")
        else -> null
    }
}

/** Frequently bought: what the shopper buys again and again, at the option they buy and the amount they usually take. */
object FrequentApi {
    @Serializable data class Add(val productId: Int, val variantId: Int, val quantity: Int)
    @Serializable data class SetQuantity(val id: Int, val quantity: Int)
    @Serializable data class RowId(val id: Int)

    val list = Procedure.query("frequent.list", Api.LocaleOnly.serializer(), com.netlet.marketplace.model.FrequentList.serializer())
    val suggestions = Procedure.query("frequent.suggestions", Api.LocaleOnly.serializer(), ListSerializer(com.netlet.marketplace.model.FrequentSuggestion.serializer()))
    val add = Procedure.mutation("frequent.add", Add.serializer(), com.netlet.marketplace.model.FrequentSaved.serializer())
    val setQuantity = Procedure.mutation("frequent.setQuantity", SetQuantity.serializer(), com.netlet.marketplace.model.FrequentSaved.serializer())
    val remove = Procedure.mutation("frequent.remove", RowId.serializer(), JsonElement.serializer())
}

/** The password and the account itself, from "Your profile". */
object SecurityApi {
    @Serializable data class ChangePassword(val currentPassword: String, val newPassword: String)
    @Serializable data class ResetWithCode(val email: String, val code: String, val password: String, val remember: Boolean)
    @Serializable data class DeleteAccount(val currentPassword: String? = null, val phoneCode: String? = null)
    @Serializable data class Phone(val phone: String)

    val ways = Procedure.query("auth.myProviders", com.netlet.marketplace.model.SignInWays.serializer())
    val changePassword = Procedure.mutation("auth.changePassword", ChangePassword.serializer(), JsonElement.serializer())
    val requestReset = Procedure.mutation("auth.requestPasswordReset", AccountApi.Email.serializer(), JsonElement.serializer())
    val resetWithCode = Procedure.mutation("auth.resetWithCode", ResetWithCode.serializer(), com.netlet.marketplace.model.ResetAnswer.serializer())
    val deletionCheck = Procedure.query("auth.deletionCheck", com.netlet.marketplace.model.DeletionCheck.serializer())
    val deleteAccount = Procedure.mutation("auth.deleteAccount", DeleteAccount.serializer(), JsonElement.serializer())
    val phoneStart = Procedure.mutation("auth.phoneStart", Phone.serializer(), JsonElement.serializer())

    /** What a blocker the server names is said as (`DeleteAccount`'s table). */
    val BLOCKER = mapOf(
        "admin" to "account.deleteBlocked.admin",
        "team" to "account.deleteBlocked.team",
        "orderOpen" to "account.deleteBlocked.orderOpen",
        "returnOpen" to "account.deleteBlocked.returnOpen",
        "warrantyOpen" to "account.deleteBlocked.warrantyOpen",
        "cashOutOwed" to "account.deleteBlocked.cashOutOwed",
    )

    /** A typed code as six digits: Arabic-Indic digits folded, anything else dropped (`normaliseCode`). */
    fun codeDigits(typed: String): String = buildString {
        for (character in typed) {
            when (character) {
                in '0'..'9' -> append(character)
                in '\u0660'..'\u0669' -> append('0' + (character - '\u0660'))
                in '\u06F0'..'\u06F9' -> append('0' + (character - '\u06F0'))
            }
        }
    }
}

/** A product followed: "Notify me when back in stock" is its `backInStock` and nothing else. */
object FollowApi {
    @Serializable data class Follow(val productId: String, val priceDrop: Boolean? = null, val backInStock: Boolean? = null)
    @Serializable data class ProductId(val productId: String)

    val list = Procedure.query("customer.follows.list", ListSerializer(com.netlet.marketplace.model.ProductFollow.serializer()))
    val reach = Procedure.query("customer.follows.reach", com.netlet.marketplace.model.FollowReach.serializer())
    val demand = Procedure.query("customer.follows.demand", ProductId.serializer(), Int.serializer())
    val set = Procedure.mutation("customer.follows.set", Follow.serializer(), JsonElement.serializer())
}

/** The size guide's two reads: how a product's returned sizes lean, and the shopper's own past sizes in its department. */
object SizeGuideApi {
    val fit = Procedure.query("returns.fit", FollowApi.ProductId.serializer(), com.netlet.marketplace.model.FitFeedback.serializer())
    val mySizes = Procedure.query("returns.mySizes", FollowApi.ProductId.serializer(), ListSerializer(com.netlet.marketplace.model.PastSizeLine.serializer()))
}

/** Frequently bought for one product: which of its options are on the list (`frequent.forProduct`). */
object FrequentProductApi {
    @Serializable data class Product(val productId: Int)

    val forProduct = Procedure.query("frequent.forProduct", Product.serializer(), com.netlet.marketplace.model.FrequentForProduct.serializer())
}

/** Talking to NetLet: the conversations, opening one, replying, and the other ways to reach a person. */
object SupportApi {
    @Serializable data class RowId(val id: Int)
    @Serializable data class Open(val topic: String, val orderReference: String? = null, val body: String)
    @Serializable data class Reply(val id: Int, val body: String)

    val mine = Procedure.query("support.mine", ListSerializer(com.netlet.marketplace.model.SupportConversation.serializer()))
    val thread = Procedure.query("support.thread", RowId.serializer(), com.netlet.marketplace.model.SupportThread.serializer())
    val open = Procedure.mutation("support.open", Open.serializer(), com.netlet.marketplace.model.OpenedSupport.serializer())
    val reply = Procedure.mutation("support.reply", Reply.serializer(), JsonElement.serializer())
    val channels = Procedure.query("support.channels", com.netlet.marketplace.model.ShopContact.serializer())

    /** `SUPPORT_TOPICS`, in its order, and `MAX_SUPPORT_MESSAGE`, as `rules.json` carries them. */
    val TOPICS = listOf("order", "delivery", "return", "payment", "account", "other")
    const val MAX_MESSAGE = 2000

    /** What a message may not be, said under its box with the press: empty, or longer than the server takes. */
    fun messageProblem(body: String): String? = when {
        body.isBlank() -> "support.empty"
        body.trim().length > MAX_MESSAGE -> "support.tooLong"
        else -> null
    }
}

/** Asking a seller for a better price, and the prices asked (`offers.*`). */
object OffersApi {
    @Serializable data class VariantIds(val variantIds: List<Int>)
    @Serializable data class VariantId(val variantId: Int)
    @Serializable data class OfferId(val offerId: Int)
    @Serializable data class Ask(val variantId: Int, val askedPrice: String, val quantity: Int, val note: String? = null)

    private val requests = ListSerializer(com.netlet.marketplace.model.PriceRequest.serializer())

    /** Which of these options the seller takes requests on. */
    val openOn = Procedure.query("offers.openOn", VariantIds.serializer(), ListSerializer(Int.serializer()))
    val mine = Procedure.query("offers.mine", VariantId.serializer(), com.netlet.marketplace.model.PriceRequest.serializer().nullable)
    val ask = Procedure.mutation("offers.request", Ask.serializer(), JsonElement.serializer())
    val withdraw = Procedure.mutation("offers.withdraw", OfferId.serializer(), JsonElement.serializer())
    val list = Procedure.query("offers.list", requests)
}

/** The shop's switches (`features.states`): an advanced feature NetLet has turned off is not offered. */
object FeaturesApi {
    val states = Procedure.query("features.states", kotlinx.serialization.builtins.MapSerializer(String.serializer(), Boolean.serializer()))
}

/** Subscribe & Save: starting a standing order, the shopper's, and changing one (`subscriptions.*`). */
object SubscriptionsApi {
    @Serializable
    data class Subscribe(
        val variantId: Int,
        val quantity: Int,
        val intervalWeeks: Int,
        val addressId: Int,
        val firstRunOn: String,
        /** The price of one the panel showed: a price that moved since is refused, never promised unseen. */
        val expectPrice: String,
    )

    val create = Procedure.mutation("subscriptions.create", Subscribe.serializer(), com.netlet.marketplace.model.StartedSubscription.serializer())
    val mine = Procedure.query("subscriptions.mine", ListSerializer(com.netlet.marketplace.model.StandingOrder.serializer()))
    val change = Procedure.mutation("subscriptions.change", kotlinx.serialization.json.JsonObject.serializer(), JsonElement.serializer())

    /** A change as the server's discriminated union takes it: `{ id, change: { action, price? } }`. */
    fun changeInput(id: Int, action: String, price: String? = null): kotlinx.serialization.json.JsonObject =
        kotlinx.serialization.json.buildJsonObject {
            put("id", kotlinx.serialization.json.JsonPrimitive(id))
            put("change", kotlinx.serialization.json.buildJsonObject {
                put("action", kotlinx.serialization.json.JsonPrimitive(action))
                if (price != null) put("price", kotlinx.serialization.json.JsonPrimitive(price))
            })
        }
}


/**
 * Auto purchase (`autoPurchase.*`), the iPhone's procedures: a shopper's plans,
 * a new one, a product into one they have, and a change to a plan or an item —
 * the last two the server's discriminated unions, built by hand.
 */
object AutoPurchaseApi {
    @Serializable
    data class Item(
        val variantId: Int,
        val quantity: Int,
        /** The price of one the page showed: one that moved since is refused (`auto.priceMoved`). */
        val expectPrice: String? = null,
    )

    @Serializable
    data class Create(
        val name: String? = null,
        @kotlinx.serialization.SerialName("repeat") val cadence: String,
        val day: String,
        val hour: Int,
        /** Null takes the account's default address. */
        val addressId: Int? = null,
        val items: List<Item>,
    )

    @Serializable
    data class Add(val planId: Int, val variantId: Int, val quantity: Int, val expectPrice: String? = null)

    val mine = Procedure.query("autoPurchase.mine", com.netlet.marketplace.model.AutoPlans.serializer())
    val create = Procedure.mutation("autoPurchase.create", Create.serializer(), com.netlet.marketplace.model.CreatedAutoPurchase.serializer())
    val add = Procedure.mutation("autoPurchase.add", Add.serializer(), com.netlet.marketplace.model.AddedToAutoPurchase.serializer())
    val change = Procedure.mutation("autoPurchase.change", kotlinx.serialization.json.JsonObject.serializer(), JsonElement.serializer())
    val changeItem = Procedure.mutation("autoPurchase.changeItem", kotlinx.serialization.json.JsonObject.serializer(), JsonElement.serializer())
    val defaults = Procedure.query("customer.defaults.get", com.netlet.marketplace.model.CustomerDefaults.serializer())

    /** A change to a plan as the server reads it: `{ id, change: { action, … } }`. */
    sealed interface PlanChange {
        data object Pause : PlanChange
        data object Resume : PlanChange
        data object Skip : PlanChange
        data object Delete : PlanChange
        /** Null clears the name, sent as null. */
        data class Rename(val name: String?) : PlanChange
        data class Address(val addressId: Int) : PlanChange
        data class Schedule(val cadence: String, val day: String, val hour: Int) : PlanChange
    }

    /** A change to one item of a plan. */
    sealed interface ItemChange {
        data class Quantity(val quantity: Int) : ItemChange
        /** The price the page showed, so one that moved again is not agreed to. */
        data class AcceptPrice(val price: String) : ItemChange
        data object Remove : ItemChange
    }

    fun planInput(id: Int, change: PlanChange): kotlinx.serialization.json.JsonObject = kotlinx.serialization.json.buildJsonObject {
        put("id", kotlinx.serialization.json.JsonPrimitive(id))
        put("change", kotlinx.serialization.json.buildJsonObject {
            when (change) {
                PlanChange.Pause -> put("action", kotlinx.serialization.json.JsonPrimitive("pause"))
                PlanChange.Resume -> put("action", kotlinx.serialization.json.JsonPrimitive("resume"))
                PlanChange.Skip -> put("action", kotlinx.serialization.json.JsonPrimitive("skip"))
                PlanChange.Delete -> put("action", kotlinx.serialization.json.JsonPrimitive("delete"))
                is PlanChange.Rename -> {
                    put("action", kotlinx.serialization.json.JsonPrimitive("rename"))
                    put("name", change.name?.let { kotlinx.serialization.json.JsonPrimitive(it) } ?: kotlinx.serialization.json.JsonNull)
                }
                is PlanChange.Address -> {
                    put("action", kotlinx.serialization.json.JsonPrimitive("address"))
                    put("addressId", kotlinx.serialization.json.JsonPrimitive(change.addressId))
                }
                is PlanChange.Schedule -> {
                    put("action", kotlinx.serialization.json.JsonPrimitive("schedule"))
                    put("repeat", kotlinx.serialization.json.JsonPrimitive(change.cadence))
                    put("day", kotlinx.serialization.json.JsonPrimitive(change.day))
                    put("hour", kotlinx.serialization.json.JsonPrimitive(change.hour))
                }
            }
        })
    }

    fun itemInput(id: Int, change: ItemChange): kotlinx.serialization.json.JsonObject = kotlinx.serialization.json.buildJsonObject {
        put("id", kotlinx.serialization.json.JsonPrimitive(id))
        put("change", kotlinx.serialization.json.buildJsonObject {
            when (change) {
                is ItemChange.Quantity -> {
                    put("action", kotlinx.serialization.json.JsonPrimitive("quantity"))
                    put("quantity", kotlinx.serialization.json.JsonPrimitive(change.quantity))
                }
                is ItemChange.AcceptPrice -> {
                    put("action", kotlinx.serialization.json.JsonPrimitive("acceptPrice"))
                    put("price", kotlinx.serialization.json.JsonPrimitive(change.price))
                }
                ItemChange.Remove -> put("action", kotlinx.serialization.json.JsonPrimitive("remove"))
            }
        })
    }
}

/** The affiliate programme (`affiliates.*`), paid in NetLet points — the iPhone's procedures. */
object AffiliateApi {
    @Serializable
    data class Join(
        /** Null is the account's first name, the server's default. */
        val displayName: String? = null,
        val acceptDisclosure: Boolean,
    )

    @Serializable
    data class PageOnly(val page: Int)

    val mine = Procedure.query("affiliates.mine", com.netlet.marketplace.model.AffiliateDashboard.serializer().nullable)
    /** The code a member's Share carries, or null (3.7). */
    val code = Procedure.query("affiliates.code", com.netlet.marketplace.model.MemberCode.serializer().nullable)
    val join = Procedure.mutation("affiliates.join", Join.serializer(), JsonElement.serializer())
    val payout = Procedure.mutation("affiliates.payout", com.netlet.marketplace.model.PayoutRequested.serializer())
    /** The products stores offer to affiliates, each at its own rate (3.7.1); null for somebody no longer a member. */
    val products = Procedure.query("affiliates.products", PageOnly.serializer(), com.netlet.marketplace.model.AffiliateProductPage.serializer().nullable)
}
