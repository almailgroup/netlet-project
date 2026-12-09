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
    @Serializable data class ProfileUpdate(val locale: String? = null, val cartId: String? = null)
    @Serializable data class OrderList(val page: Int? = null, val pageSize: Int? = null)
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
    )

    val me = Procedure.query("auth.me", User.serializer().nullable)
    val signupOptions = Procedure.query("auth.signupOptions", SignupOptions.serializer())
    val signIn = Procedure.mutation("auth.login", SignIn.serializer(), User.serializer())
    val register = Procedure.mutation("auth.register", Register.serializer(), RegistrationResult.serializer())
    val verifyEmail = Procedure.mutation("auth.verifyEmail", Verify.serializer(), User.serializer())
    val codeStart = Procedure.mutation("auth.codeStart", Email.serializer(), CodeStarted.serializer())
    val codeSignIn = Procedure.mutation("auth.codeSignIn", CodeSignIn.serializer(), User.serializer())
    val signOut = Procedure.mutation("auth.logout", JsonElement.serializer())
    val updateProfile = Procedure.mutation("customer.profile.update", ProfileUpdate.serializer(), ProfileAnswer.serializer())
    val addresses = Procedure.query("customer.addresses.list", ListSerializer(SavedAddress.serializer()))
    val addAddress = Procedure.mutation("customer.addresses.add", AddressInput.serializer(), SavedAddress.serializer())
    val orders = Procedure.query("orders.list", OrderList.serializer(), OrderPage.serializer())
    val order = Procedure.query("orders.get", Reference.serializer(), OrderDetail.serializer().nullable)
    val placeOrder = Procedure.mutation("orders.place", PlaceOrder.serializer(), PlacedOrder.serializer())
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
    val removeAddress = Procedure.mutation("customer.addresses.remove", RowId.serializer(), JsonElement.serializer())
    val updateName = Procedure.mutation("auth.updateNameParts", NameParts.serializer(), User.serializer())
    val details = Procedure.query("customer.details.get", com.netlet.marketplace.model.ProfileDetails.serializer())
    val saveDetails = Procedure.mutation("customer.details.save", PhonePatch.serializer(), com.netlet.marketplace.model.ProfileDetails.serializer())
}
