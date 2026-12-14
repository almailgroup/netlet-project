package com.netlet.marketplace.model

import com.netlet.marketplace.core.Money
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** A delivery's rating and a damage report, held to `deliveryRatings.ts` and `damageClaims.ts`. */
class ParcelCareTest {
    private val ceiling = Money.parse("11.000")!!

    @Test fun theOverallIsThePartsAverageHalfUp() {
        assertEquals(4, ParcelCare.overall(4, 4, 5))
        assertEquals(5, ParcelCare.overall(4, 5, 5))
        assertEquals(1, ParcelCare.overall(1, 1, 2))
        assertEquals(3, ParcelCare.overall(1, 3, 5))
    }

    @Test fun aReportSaysEachProblemUnderItsBox() {
        assertEquals(
            mapOf("lines" to "claims.noLines", "description" to "claims.needsDescription"),
            ParcelCare.claimProblems(emptySet(), "", ceiling, " ", ""),
        )
        assertEquals("claims.badAmount", ParcelCare.claimProblems(setOf(1), "abc", ceiling, "Crushed", "")["amount"])
        assertEquals("claims.badAmount", ParcelCare.claimProblems(setOf(1), "0", ceiling, "Crushed", "")["amount"])
        assertEquals("claims.overValue", ParcelCare.claimProblems(setOf(1), "11.001", ceiling, "Crushed", "")["amount"])
        assertEquals("claims.badEvidence", ParcelCare.claimProblems(setOf(1), "", ceiling, "Crushed", "http://photos.example/a.jpg")["evidence"])
        assertEquals("claims.badEvidence", ParcelCare.claimProblems(setOf(1), "", ceiling, "Crushed", "not a link")["evidence"])
    }

    @Test fun aBlankAmountClaimsWhatTheItemsWereSoldFor() {
        assertTrue(ParcelCare.claimProblems(setOf(1), "", ceiling, "Crushed", "https://photos.example/a.jpg").isEmpty())
        // An Arabic keyboard's digits are digits.
        assertTrue(ParcelCare.claimProblems(setOf(1), "١١٫٠٠٠", ceiling, "Crushed", "").isEmpty())
        assertEquals("11.000" to null, ClaimWords.award("١١٫٠٠٠", ceiling))
    }

    @Test fun aRecordedCarriedParcelCanBeReportedAndRated() {
        val detail = order("demo.orders.get.carried.json")
        val parcel = ParcelCare.shown(detail.parcels).single()
        assertNull("a company carried it, so it can be reported", parcel.claimRefusal)
        assertTrue(parcel.ratingState.allowed)
        assertEquals(Money.parse("11.000"), parcel.ceiling(parcel.lines.map { it.lineId }.toSet()))
        assertEquals(Money(0), parcel.ceiling(emptySet()))
    }

    @Test fun aReportedParcelSaysItsClaimNotItsRefusal() {
        val parcel = order("demo.orders.get.cared.json").parcels.single()
        assertEquals("open", parcel.claim?.status)
        assertEquals("claims.alreadyOpen", parcel.claimRefusal)
        assertFalse("an open report is drawn as its state, not as a refusal", ParcelCare.saysRefusal(parcel))
        assertEquals(listOf(5, 4, 5), listOf(parcel.rating?.speed, parcel.rating?.condition, parcel.rating?.conduct))
    }

    @Test fun aSellersOwnDeliveryCannotBeReportedAndSaysWhy() {
        val parcel = order("../../iOS/NetLet/Resources/Demo/demo.orders.get.json", local = false).parcels.single()
        assertEquals("claims.noCourier", parcel.claimRefusal)
        assertTrue(ParcelCare.saysRefusal(parcel))
    }

    /** A recording: Android's own (the debug assets) or the iPhone's, which the demo reads too; tests run in the module's folder. */
    private fun order(name: String, local: Boolean = true): OrderDetail {
        val text = File(if (local) "src/debug/assets/$name" else name).readText()
        val json = Json { ignoreUnknownKeys = true }
        val body = json.parseToJsonElement(text).jsonObject["result"]!!.jsonObject["data"]!!.jsonObject["json"]!!
        return json.decodeFromJsonElement(OrderDetail.serializer(), body)
    }
}
