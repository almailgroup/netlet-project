package com.netlet.marketplace.net

import com.netlet.marketplace.model.ApplicationDocument
import com.netlet.marketplace.model.ApplicationPage
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/**
 * NetLet's applications desk (`inventory.applications.*`): the applications by
 * where they stand, searched on the server; their papers to accept or turn
 * down; and the three answers — approve at a rate, hand back for more papers,
 * or reject — each with words the applicant reads.
 */
object ApplicationsApi {
    @Serializable data class Query(val status: String? = null, val query: String? = null, val page: Int? = null)
    @Serializable data class ApplicationId(val applicationId: Int)
    @Serializable data class DocumentDecision(val id: Int, val decision: String, val note: String? = null)
    @Serializable data class Rejection(val id: Int, val reason: String)
    @Serializable data class MoreNeeded(val id: Int, val note: String)

    val list = Procedure.query("inventory.applications.list", Query.serializer(), ApplicationPage.serializer())
    val waiting = Procedure.query("inventory.applications.waiting", Int.serializer())
    val documents = Procedure.query("inventory.applications.documents", ApplicationId.serializer(), ListSerializer(ApplicationDocument.serializer()))
    /** Answers the paper's new status, "accepted" or "rejected". */
    val reviewDocument = Procedure.mutation("inventory.applications.reviewDocument", DocumentDecision.serializer(), String.serializer())
    val approve = Procedure.mutation("inventory.applications.approve", JsonElement.serializer(), JsonElement.serializer())
    val reject = Procedure.mutation("inventory.applications.reject", Rejection.serializer(), JsonElement.serializer())
    val requestMore = Procedure.mutation("inventory.applications.requestMore", MoreNeeded.serializer(), JsonElement.serializer())

    /**
     * Approving at a rate and a fixed amount, each said as null when it is
     * left empty (the standard rate, no fixed amount), built by hand since the
     * client leaves nulls out.
     */
    fun approval(id: Int, percent: String?, fixed: String?): JsonElement = buildJsonObject {
        put("id", JsonPrimitive(id))
        put("commissionPercent", percent?.let(::JsonPrimitive) ?: JsonNull)
        put("commissionFixed", fixed?.let(::JsonPrimitive) ?: JsonNull)
    }

    /**
     * NetLet's final contract goes up on the applicant's own document route,
     * naming the application (3.3.1): only an administrator may.
     */
    fun contractHeaders(applicationId: Int, fileName: String): Map<String, String> = mapOf(
        "X-NetLet-Document-Kind" to "contract",
        "X-NetLet-Application-Id" to applicationId.toString(),
        "X-NetLet-File-Name" to (DeskApi.headerWords(fileName) ?: "contract"),
    )
}
