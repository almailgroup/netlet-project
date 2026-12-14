package com.netlet.marketplace.model

import com.netlet.marketplace.core.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The order writer's own sum, on `Shared/commerce/vouchers.test.ts`, `tax.test.ts` and `referral.test.ts`'s cases. */
class TillTest {
    private fun m(amount: String) = Money.parse(amount)!!

    @Test fun appliesTheCodeThenThePointsThenTheCard() {
        val bill = Till.settle(m("100.000"), m("1.500"), discount = m("10.000"), points = m("1.500"), giftCard = m("20.000"))
        assertEquals(Till.Bill(m("10.000"), m("1.500"), m("20.000"), m("70.000")), bill)
    }

    @Test fun neverLeavesANegativeBillWhateverEachCouldCover() {
        val bill = Till.settle(m("10.000"), m("1.500"), discount = m("20.000"), points = m("20.000"), giftCard = m("20.000"))
        assertEquals(Till.Bill(m("11.500"), m("0.000"), m("0.000"), m("0.000")), bill)
    }

    @Test fun isThePlainTotalWhenNothingWasApplied() {
        val bill = Till.settle(m("24.500"), m("1.500"))
        assertEquals(m("26.000"), bill.payable)
        assertFalse(bill.reduced)
    }

    @Test fun addsTaxBeforeTheCodeThePointsAndTheCard() {
        val bill = Till.settle(m("20.000"), m("2.000"), tax = m("1.000"), discount = m("3.000"), points = m("1.000"), giftCard = m("50.000"))
        assertEquals(Till.Bill(m("3.000"), m("1.000"), m("19.000"), m("0.000")), bill)
        assertEquals(m("23.000"), Till.settle(m("20.000"), m("2.000"), tax = m("1.000")).payable)
    }

    @Test fun pointsAreADiscountNeverMoreThanTheTotal() {
        assertEquals(m("1.500"), Till.spendValue(1500, 1))
        assertEquals(m("0.000"), Till.spendValue(-500, 1))
        assertEquals(2000, Till.pointsSpendable(9000, m("2.000"), 1))
        assertEquals(500, Till.pointsSpendable(500, m("2.000"), 1))
    }

    @Test fun aGiftCardPaysTheLesserOfWhatIsLeftAndWhatIsOwed() {
        assertEquals(m("5.000"), Till.giftCardPayment(m("5.000"), m("9.300")))
        assertEquals(m("2.000"), Till.giftCardPayment(m("5.000"), m("2.000")))
    }

    @Test fun aCodeIsReadAsTheShopReadsIt() {
        assertEquals("GIFT5KWD", Till.normalise(" gift-5 kwd "))
    }

    /** A bag of 9.500 of goods, a 0.750 delivery and a product's own code of 0.950. */
    private val bag = Cart(
        id = "c1",
        subtotal = m("9.500"),
        delivery = CartDelivery(total = m("0.750")),
        codeDiscount = m("0.950"),
        total = m("9.300"),
    )

    @Test fun aBillTakesTheCodeThePointsAndTheCardOffTheBag() {
        val code = VoucherQuote(ok = true, kind = "discount", amount = m("0.950"))
        val card = VoucherQuote(ok = true, kind = "gift", amount = m("5.000"), remaining = m("5.000"))
        val bill = Till.bill(bag, code, card, balance = 1000, usePoints = true, filsPerPoint = 1)
        assertEquals(m("0.950"), bill.discount)
        assertEquals(m("1.000"), bill.points)
        assertEquals(m("5.000"), bill.giftCard)
        assertEquals(m("2.350"), bill.payable)
        assertTrue(bill.reduced)
    }

    @Test fun aRefusedCodeOrOneOfTheOtherKindTakesNothingOff() {
        val refused = VoucherQuote(ok = false, reason = "voucher.unknown")
        val card = VoucherQuote(ok = true, kind = "gift", amount = m("5.000"), remaining = m("5.000"))
        val bill = Till.bill(bag, refused, VoucherQuote(ok = true, kind = "discount", amount = m("1.000")), 0, false, 1)
        assertEquals(m("9.300"), bill.payable)
        assertEquals(m("0.000"), Till.bill(bag, card, null, 0, false, 1).discount)
    }
}
