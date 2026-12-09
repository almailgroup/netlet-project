package com.netlet.marketplace.model

import com.netlet.marketplace.core.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The price for the quantity chosen, on `Shared/commerce/quantityPrice.test.ts`'s own cases (the iPhone's `QuantityPriceTests`). */
class QuantityPriceTest {
    private fun kwd(amount: String) = Money.parse(amount)!!

    @Test fun itIsThePriceAtOneWithTheUnitTheSame() {
        val quote = QuantityPrice.of(kwd("12.500"), quantity = 1)
        assertEquals(kwd("12.500"), quote.total)
        assertEquals(kwd("12.500"), quote.unit)
        assertEquals(1, quote.quantity)
        assertNull(quote.wasTotal)
        assertNull(quote.step)
        assertEquals("product.priceEach", quote.unitLineKey)
    }

    @Test fun itMultipliesInFilsNeverInFloats() {
        assertEquals(kwd("37.125"), QuantityPrice.of(kwd("12.375"), quantity = 3).total)
        assertEquals(kwd("0.300"), QuantityPrice.of(kwd("0.100"), quantity = 3).total)
        assertEquals(kwd("2474.010"), QuantityPrice.of(kwd("24.990"), quantity = 99).total)
        assertEquals("product.priceEachTimes", QuantityPrice.of(kwd("12.375"), quantity = 3).unitLineKey)
    }

    @Test fun theExtrasTickedAreInEachUnitAndSaidSo() {
        val quote = QuantityPrice.of(kwd("120.000"), quantity = 2, extras = listOf(kwd("15.000"), kwd("9.500")))
        assertEquals(kwd("144.500"), quote.unit)
        assertEquals(kwd("289.000"), quote.total)
        assertEquals("product.priceEachTimesExtras", quote.unitLineKey)
        assertEquals("product.priceEachExtras", QuantityPrice.of(kwd("120.000"), quantity = 1, extras = listOf(kwd("15.000"))).unitLineKey)
    }

    @Test fun theWasPriceIsStruckForTheSameManyExtrasAlike() {
        val quote = QuantityPrice.of(kwd("40.000"), kwd("50.000"), quantity = 3, extras = listOf(kwd("5.000")))
        assertEquals(kwd("135.000"), quote.total)
        assertEquals(kwd("165.000"), quote.wasTotal)
    }

    @Test fun nothingIsStruckWhenTheWasPriceIsNotAboveThePrice() {
        assertNull(QuantityPrice.of(kwd("40.000"), kwd("40.000"), quantity = 2).wasTotal)
        assertNull(QuantityPrice.of(kwd("40.000"), kwd("35.000"), quantity = 2).wasTotal)
        assertNull(QuantityPrice.of(kwd("40.000"), null, quantity = 2).wasTotal)
    }

    @Test fun theQuantityIsAtLeastOne() {
        for (quantity in listOf(0, -3)) assertEquals(1, QuantityPrice.of(kwd("5.000"), quantity = quantity).quantity)
    }

    @Test fun somethingSoldByWeightNamesItsStepNotEach() {
        val quote = QuantityPrice.of(kwd("0.500"), quantity = 3, measure = Measure("g", 500.0))
        assertEquals(QuantityPrice.Step(500.0, "g"), quote.step)
        assertEquals(kwd("1.500"), quote.total)
        assertEquals("product.pricePerStepTimes", quote.unitLineKey)
        val kilo = QuantityPrice.of(kwd("2.000"), quantity = 1, measure = Measure("kg", 1.0))
        assertEquals(QuantityPrice.Step(1.0, "kg"), kilo.step)
        assertEquals("product.pricePerStep", kilo.unitLineKey)
        assertNull(QuantityPrice.of(kwd("2.000"), quantity = 1, measure = Measure("each", 1.0)).step)
        // 1500 g is 1.5 kg, as `measureOf` writes it.
        assertEquals(QuantityPrice.Step(1.5, "kg"), QuantityPrice.stepOf(Measure("g", 1500.0)))
    }
}
