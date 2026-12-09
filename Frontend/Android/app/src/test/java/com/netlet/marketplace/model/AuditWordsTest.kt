package com.netlet.marketplace.model

import com.netlet.marketplace.core.Language
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The trail's values in the page's words — the iPhone's `AuditWords` and the
 * web's `shownAuditValue`: a status by its own desk's word, a rank by its
 * name, money in full, a rate with its percent sign, anything else as written.
 */
class AuditWordsTest {
    private val words = setOf(
        "status.published", "status.draft", "vendorStatus.approved", "sponsor.statePaid",
        "catalogue.statusLive", "admin.roleManager", "occasions.status.hidden",
    )
    private fun has(key: String) = key in words
    private fun t(key: String) = "<$key>"
    private fun shown(field: String, value: kotlinx.serialization.json.JsonElement?, action: String, subjectType: String? = null) =
        AuditWords.shown(field, value, action, subjectType, Language.EN, ::has, ::t)

    @Test fun aStatusIsSaidByItsOwnDesk() {
        assertEquals("<sponsor.statePaid>", shown("status", JsonPrimitive("paid"), "sponsor.confirm"))
        assertEquals("<catalogue.statusLive>", shown("status", JsonPrimitive("live"), "product.catalogue.decide"))
        assertEquals("<occasions.status.hidden>", shown("status", JsonPrimitive("hidden"), "occasion.setStatus"))
        assertEquals("<vendorStatus.approved>", shown("status", JsonPrimitive("approved"), "vendor.setStatus", "vendor"))
        assertEquals("<status.published>", shown("status", JsonPrimitive("published"), "product.setStatus"))
        assertEquals("a status with no word of its own is shown as it is", "frozen", shown("status", JsonPrimitive("frozen"), "x.y"))
    }

    @Test fun aRankMoneyAndARate() {
        assertEquals("<admin.roleManager>", shown("role", JsonPrimitive("manager"), "vendor.member.setRole"))
        assertEquals("KWD 12.500", shown("price", JsonPrimitive("12.5"), "product.price"))
        assertEquals("12%", shown("commissionPercent", JsonPrimitive("12.00"), "vendor.setCommission"))
        assertEquals("7.5%", shown("commissionPercent", JsonPrimitive(7.5), "vendor.setCommission"))
        assertEquals("—", shown("price", JsonNull, "product.price"))
        assertEquals("—", shown("price", null, "product.price"))
    }

    @Test fun theChangeIsTheFirstFieldThatMoved() {
        val entry = Json { ignoreUnknownKeys = true }.decodeFromString(
            AuditEntry.serializer(),
            """{"id":1,"action":"product.update","before":{"status":"draft","price":"9.000"},"after":{"status":"draft","price":"10.000"},"createdAt":"2026-10-11T20:37:36.630Z"}""",
        )
        assertEquals("price", entry.change?.first)
        val none = Json { ignoreUnknownKeys = true }.decodeFromString(
            AuditEntry.serializer(), """{"id":2,"action":"guide.delete","before":null,"after":null,"createdAt":"2026-10-11T20:37:36.630Z"}""",
        )
        assertNull(none.change)
        val automatic = Json { ignoreUnknownKeys = true }.decodeFromString(
            AuditEntry.serializer(), """{"id":3,"action":"return.decide","after":{"automatic":true,"status":"approved"},"createdAt":"2026-10-11T20:37:36.630Z"}""",
        )
        assertTrue(automatic.automatic)
    }
}
