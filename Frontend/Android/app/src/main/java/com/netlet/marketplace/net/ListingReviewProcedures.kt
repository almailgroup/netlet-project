package com.netlet.marketplace.net

import com.netlet.marketplace.model.ModelAvailability
import com.netlet.marketplace.model.ModelFlagAnswer
import com.netlet.marketplace.model.ReviewedProduct
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonElement

/** The review queue: listings a store asked to publish that need a person (`inventory.products.*`). */
object ListingReviewApi {
    @Serializable data class Ids(val ids: List<Int>)
    val flags = Procedure.query("inventory.products.flags", Ids.serializer(), ListSerializer(ReviewedProduct.serializer()))
    /** Whether a model can be asked at all: the button is absent rather than answering nothing found. */
    val modelAvailable = Procedure.query("inventory.products.modelReviewAvailable", ModelAvailability.serializer())
    @Serializable data class Id(val id: Int)
    val modelFlag = Procedure.mutation("inventory.products.modelFlag", Id.serializer(), ModelFlagAnswer.serializer())
    /** Approve, or send back with a note the seller reads on the product. */
    @Serializable data class Decision(val id: Int, val approve: Boolean, val note: String? = null)
    val decide = Procedure.mutation("inventory.products.review", Decision.serializer(), JsonElement.serializer())
}
