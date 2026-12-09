package com.netlet.marketplace.model

import com.netlet.marketplace.core.Language
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** `Shared/commerce/placeParts.test.ts`'s `fillFromPlace` cases, and the pin's own rules from `geo.ts`. */
class PinFillTest {
    private val place = PlaceAnswer(AddressParts(area = "Salmiya", block = "5", street = "52", building = "6A"), "hawalli")

    @Test fun fillsAnEmptyFormAndItsGovernorate() {
        val fill = PinFill.apply(AddressParts(), null, place, emptyList())
        assertEquals(AddressParts(area = "Salmiya", block = "5", street = "52", building = "6A"), fill.parts)
        assertEquals("hawalli", fill.governorate)
        assertEquals(listOf("area", "block", "street", "building"), fill.filled)
        assertEquals(emptyList<String>(), fill.conflicts)
    }

    @Test fun keepsWhatTheShopperTypedAndNamesWhereThePinDisagrees() {
        val fill = PinFill.apply(AddressParts(area = "Salmiya", block = "7", building = "12", floor = "2"), "hawalli", place, emptyList())
        assertEquals(AddressParts(area = "Salmiya", block = "7", street = "52", building = "12", floor = "2"), fill.parts)
        assertEquals(listOf("block", "building"), fill.conflicts)
        assertEquals(listOf("area", "street"), fill.filled)
    }

    @Test fun takesThePinsOverWhatWasTypedWhenAsked() {
        val fill = PinFill.apply(AddressParts(block = "7"), "capital", place, emptyList(), force = true)
        assertEquals("5", fill.parts.block)
        assertEquals("hawalli", fill.governorate)
        assertEquals(emptyList<String>(), fill.conflicts)
    }

    @Test fun rewritesWhatAnEarlierPinWroteAndEmptiesWhatThisOneHasNoAnswerFor() {
        val first = PinFill.apply(AddressParts(), null, place, emptyList())
        val second = PinFill.apply(
            first.parts, first.governorate,
            PlaceAnswer(AddressParts(area = "Jabriya", block = "2", street = "Hamad Bin Mubarak Al-Mi'na'i"), "hawalli"),
            first.filled,
        )
        assertEquals(AddressParts(area = "Jabriya", block = "2", street = "Hamad Bin Mubarak Al-Mi'na'i", building = ""), second.parts)
        assertEquals(emptyList<String>(), second.conflicts)
    }

    @Test fun leavesAChosenGovernorateAloneUnlessThePinWroteTheArea() {
        assertEquals("capital", PinFill.apply(AddressParts(area = "Typed"), "capital", place, emptyList()).governorate)
        assertEquals("hawalli", PinFill.apply(AddressParts(), "capital", place, emptyList()).governorate)
    }

    @Test fun aTypedValueThePinAgreesWithIsNotAConflict() {
        // Arabic-Indic digits and spacing are the same block.
        val fill = PinFill.apply(AddressParts(block = "٥ "), null, place, emptyList())
        assertEquals(emptyList<String>(), fill.conflicts)
        assertEquals("5", fill.parts.block)
    }

    private val kuwait = Kuwait(
        governorates = listOf(Governorate("hawalli", "Hawalli", "حولي")),
        areas = mapOf("hawalli" to listOf(AreaName("Salmiya", "السالمية"))),
        partLabels = mapOf(
            "en" to mapOf("block" to "Block", "street" to "Street", "building" to "House"),
            "ar" to mapOf("block" to "قطعة", "street" to "شارع", "building" to "منزل"),
        ),
    )

    @Test fun thePartsAreOneLineInADriversOrder() {
        assertEquals("Salmiya, Block 5, Street 52, House 6A", place.parts.line(Language.EN, kuwait))
        assertEquals("السالمية، قطعة 5، شارع 52، منزل 6A", place.parts.line(Language.AR, kuwait))
    }

    @Test fun aPinIsKeptToFiveDecimalsAndOnlyInKuwait() {
        assertEquals(Pin(29.31234, 48.07891), Pin(29.312344, 48.078906).rounded())
        assertNull(Pin(29.3, 48.0).problem(kuwait))
        assertEquals("address.pinOutsideKuwait", Pin(51.5, -0.12).problem(kuwait))
        assertEquals("address.badPin", Pin(Double.NaN, 48.0).problem(kuwait))
    }
}
