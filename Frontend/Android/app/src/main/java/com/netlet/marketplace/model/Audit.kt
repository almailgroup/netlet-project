package com.netlet.marketplace.model

import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Money
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/**
 * One act on the audit trail (`inventory.auditPage`): what was done, to what,
 * by whom with the rank they held then, who authorised them, and the values
 * before and after as the act wrote them.
 */
@Serializable
data class AuditEntry(
    val id: Int,
    val action: String,
    val subjectType: String? = null,
    val subjectLabel: String? = null,
    val actorEmail: String? = null,
    val actorRole: String? = null,
    val authorisedByEmail: String? = null,
    val before: JsonElement? = null,
    val after: JsonElement? = null,
    val createdAt: String,
) {
    private val beforeValues: Map<String, JsonElement> get() = before as? JsonObject ?: emptyMap()
    private val afterValues: Map<String, JsonElement> get() = after as? JsonObject ?: emptyMap()

    /** The first of the fields a person reads that changed (`summarise`), the iPhone's `change`. */
    val change: Triple<String, JsonElement?, JsonElement?>?
        get() {
            for (key in AuditWords.READ_FIELDS) {
                val was = beforeValues[key]
                val now = afterValues[key]
                if (was == null && now == null) continue
                if (AuditWords.raw(was) == AuditWords.raw(now)) continue
                return Triple(key, was, now)
            }
            return null
        }

    /** Written by the shop itself — a scheduled run, an automatic decision. */
    val automatic: Boolean get() = (afterValues["automatic"] as? JsonPrimitive)?.booleanOrNull == true
}

@Serializable
data class AuditPage(val rows: List<AuditEntry> = emptyList(), val total: Int = 0, val page: Int = 1, val pageSize: Int = 50)

/** What the sellers changed that this administrator has not read (`inventory.sellerChanges`). */
@Serializable
data class SellerChanges(val rows: List<AuditEntry> = emptyList(), val unseen: Int = 0)

/**
 * A value on the trail as the page says it (`shownAuditValue`, the iPhone's
 * `AuditWords`): a status by its own desk's word, a rank by its name, money
 * in full and a rate with its percent sign; anything else as it was written.
 */
object AuditWords {
    val READ_FIELDS = listOf("status", "role", "price", "commissionPercent", "commissionFixed")

    private val ROLES = mapOf(
        "admin" to "admin.roleAdmin", "owner" to "admin.roleOwner", "manager" to "admin.roleManager",
        "staff" to "admin.roleStaff", "user" to "admin.auditRoleShopper",
    )

    /** `String(value ?? "—")`, as the web's summary prints it. */
    fun raw(value: JsonElement?): String = when (value) {
        null, JsonNull -> "—"
        is JsonPrimitive -> when {
            value.isString -> value.content
            value.booleanOrNull != null -> value.content
            else -> value.doubleOrNull?.let { number ->
                if (number == Math.rint(number) && kotlin.math.abs(number) < 1e15) number.toLong().toString() else number.toString()
            } ?: value.content
        }
        is JsonObject, is JsonArray -> "…"
    }

    /** A status as its own desk says it: a catalogue's, a sponsorship's, an affiliate's, a proposal's, a claim's, an occasion's, a store's; then the shop's general words. */
    fun statusKey(status: String, action: String, subjectType: String?, has: (String) -> Boolean): String? {
        val capitalised = status.replaceFirstChar { it.uppercase() }
        val candidates = buildList {
            if (action.startsWith("product.catalogue.")) add("catalogue.status$capitalised")
            if (action.startsWith("sponsor.")) add("sponsor.state$capitalised")
            if (action.startsWith("affiliate.")) add("affiliate.status$capitalised")
            if (action.startsWith("commission.")) add("commission.status$capitalised")
            if (action.startsWith("delivery.")) add("claims.status$capitalised")
            if (action.startsWith("occasion.")) add("occasions.status.$status")
            if (subjectType == "vendor") add("vendorStatus.$status")
            add("status.$status")
            add("vendorStatus.$status")
        }
        return candidates.firstOrNull(has)
    }

    fun shown(field: String, value: JsonElement?, action: String, subjectType: String?, language: Language, has: (String) -> Boolean, t: (String) -> String): String {
        if (value == null || value == JsonNull) return "—"
        val raw = raw(value)
        if (raw.isEmpty()) return "—"
        return when (field) {
            "status" -> statusKey(raw, action, subjectType, has)?.let(t) ?: raw
            "role" -> ROLES[raw]?.let(t) ?: raw
            "price", "commissionFixed" -> Money.parse(raw)?.exact(language) ?: raw
            "commissionPercent" -> raw.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { percent ->
                (if (percent == Math.rint(percent)) percent.toLong().toString() else percent.toString()) + "%"
            } ?: raw
            else -> raw
        }
    }
}
