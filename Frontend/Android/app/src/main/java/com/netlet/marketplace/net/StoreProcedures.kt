package com.netlet.marketplace.net

import com.netlet.marketplace.model.CreatedStore
import com.netlet.marketplace.model.StoreListPage
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.nullable

/** NetLet's stores (`inventory.vendors.*`): the list, searched and filtered on the server, and opening a store with its first login. */
object StoresApi {
    @Serializable data class DeskQuery(val page: Int? = null, val query: String? = null, val status: String? = null)
    @Serializable data class Owner(val email: String, val password: String, val name: String? = null, val role: String)
    /** A store, its first login and its terms in one call; an empty box is left out, which the server reads as none. */
    @Serializable data class NewStore(
        val name: String,
        val slug: String,
        val status: String,
        val commissionPercent: String,
        val commissionFixed: String? = null,
        val autoPublish: Boolean,
        val nameAr: String? = null,
        val contactEmail: String? = null,
        val contactPhone: String? = null,
        val governorate: String? = null,
        val addressLine: String? = null,
        val licenceNumber: String? = null,
        val payoutIban: String? = null,
        val description: String? = null,
        val descriptionAr: String? = null,
        val logoUrl: String? = null,
        val owner: Owner? = null,
    )

    val list = Procedure.query("inventory.vendors.list", DeskQuery.serializer(), StoreListPage.serializer())
    val create = Procedure.mutation("inventory.vendors.create", NewStore.serializer(), CreatedStore.serializer())
}

/** One store's page: its whole record, each section's save, its status, rate and badge, its warnings and its team. */
object StoreApi {
    @Serializable data class StoreId(val vendorId: Int)
    @Serializable data class Status(val vendorId: Int, val status: String)
    @Serializable data class AutoPublish(val vendorId: Int, val autoPublish: Boolean)
    @Serializable data class Badges(val vendorId: Int, val badges: List<String>)
    @Serializable data class NewLogin(val vendorId: Int, val email: String, val password: String, val name: String? = null, val role: String)
    @Serializable data class ResetFor(val userId: Int, val locale: String)
    @Serializable data class WarningScope(val vendorId: Int? = null)
    @Serializable data class Warning(val vendorId: Int, val productId: Int? = null, val reason: String)
    @Serializable data class WarningId(val warningId: Int)
    @Serializable data class WarningCount(val standing: Int = 0)

    val get = Procedure.query("inventory.vendors.get", StoreId.serializer(), com.netlet.marketplace.model.StoreDetail.serializer().nullable)
    /** One section's fields: a key left out is not touched, and an emptied box is said as null, built by hand ([patch]). */
    val updateProfile = Procedure.mutation("inventory.vendors.updateProfile", kotlinx.serialization.json.JsonElement.serializer(), kotlinx.serialization.json.JsonElement.serializer())
    val setStatus = Procedure.mutation("inventory.vendors.setStatus", Status.serializer(), kotlinx.serialization.json.JsonElement.serializer())
    val setAutoPublish = Procedure.mutation("inventory.vendors.setAutoPublish", AutoPublish.serializer(), kotlinx.serialization.json.JsonElement.serializer())
    val setCommission = Procedure.mutation("inventory.vendors.setCommission", kotlinx.serialization.json.JsonElement.serializer(), kotlinx.serialization.json.JsonElement.serializer())
    val setBadges = Procedure.mutation("inventory.vendors.setBadges", Badges.serializer(), kotlinx.serialization.json.JsonElement.serializer())
    val addNewMember = Procedure.mutation("inventory.vendors.addNewMember", NewLogin.serializer(), kotlinx.serialization.json.JsonElement.serializer())
    val sendReset = Procedure.mutation("inventory.vendors.sendPasswordReset", ResetFor.serializer(), com.netlet.marketplace.model.ResetSent.serializer())
    val warnings = Procedure.query("warnings.list", WarningScope.serializer(), com.netlet.marketplace.model.StoreWarnings.serializer())
    val issueWarning = Procedure.mutation("warnings.issue", Warning.serializer(), com.netlet.marketplace.model.WarningIssued.serializer())
    val withdrawWarning = Procedure.mutation("warnings.withdraw", WarningId.serializer(), WarningCount.serializer())
    val deliveryCompanies = Procedure.query("dispatch.couriers.list", kotlinx.serialization.builtins.ListSerializer(com.netlet.marketplace.model.DeliveryCompany.serializer()))

    /** A section's save: each key given is the box as typed, a blank one said as null so the server clears it. */
    fun patch(vendorId: Int, fields: Map<String, Any?>): kotlinx.serialization.json.JsonElement = kotlinx.serialization.json.buildJsonObject {
        put("vendorId", kotlinx.serialization.json.JsonPrimitive(vendorId))
        fields.forEach { (key, value) ->
            put(key, when (value) {
                null -> kotlinx.serialization.json.JsonNull
                is Boolean -> kotlinx.serialization.json.JsonPrimitive(value)
                is Number -> kotlinx.serialization.json.JsonPrimitive(value)
                is String -> value.trim().ifEmpty { null }?.let { kotlinx.serialization.json.JsonPrimitive(it) } ?: kotlinx.serialization.json.JsonNull
                else -> kotlinx.serialization.json.JsonPrimitive(value.toString())
            })
        }
    }

    /** The store's rate and fixed amount, the fixed amount said as null when cleared. */
    fun commission(vendorId: Int, percent: String, fixed: String): kotlinx.serialization.json.JsonElement = kotlinx.serialization.json.buildJsonObject {
        put("vendorId", kotlinx.serialization.json.JsonPrimitive(vendorId))
        put("percent", kotlinx.serialization.json.JsonPrimitive(percent))
        put("fixed", fixed.trim().ifEmpty { null }?.let { kotlinx.serialization.json.JsonPrimitive(it) } ?: kotlinx.serialization.json.JsonNull)
    }
}

/** A product's catalogues for its page (`catalogues.forProduct`): the storefront's id is a string, and one that is not a row's simply has none. */
object CatalogueApi {
    @kotlinx.serialization.Serializable data class ForProduct(val productId: String)

    val forProduct = Procedure.query("catalogues.forProduct", ForProduct.serializer(), kotlinx.serialization.builtins.ListSerializer(com.netlet.marketplace.model.CatalogueCard.serializer()))
}
