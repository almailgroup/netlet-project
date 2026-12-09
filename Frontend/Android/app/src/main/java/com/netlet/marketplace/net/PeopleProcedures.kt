package com.netlet.marketplace.net

import com.netlet.marketplace.model.PeoplePage
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/** NetLet's People desk: everybody with an account, administrators made and revoked, store memberships, and one permission granted on its own. */
object PeopleApi {
    @Serializable data class Query(val query: String? = null, val page: Int? = null)
    @Serializable data class SetAdmin(val userId: Int, val isAdmin: Boolean)
    /** An email, or a Kuwaiti mobile for an account made with a phone. */
    @Serializable data class AddToStore(val vendorId: Int, val account: String, val role: String)
    @Serializable data class Membership(val vendorId: Int, val userId: Int)
    @Serializable data class SetGrant(val userId: Int, val capability: String, val granted: Boolean)

    val list = Procedure.query("inventory.people.list", Query.serializer(), PeoplePage.serializer())
    val setAdmin = Procedure.mutation("inventory.people.setAdmin", SetAdmin.serializer(), JsonElement.serializer())
    val addToStore = Procedure.mutation("inventory.people.addToVendor", AddToStore.serializer(), JsonElement.serializer())
    val removeFromStore = Procedure.mutation("inventory.people.removeFromVendor", Membership.serializer(), JsonElement.serializer())
    val setGrant = Procedure.mutation("inventory.people.setGrant", SetGrant.serializer(), JsonElement.serializer())
}
