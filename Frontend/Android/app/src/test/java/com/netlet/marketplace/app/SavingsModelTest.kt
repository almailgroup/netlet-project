package com.netlet.marketplace.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.model.Cart
import com.netlet.marketplace.model.CartDelivery
import com.netlet.marketplace.net.DemoTransport
import com.netlet.marketplace.net.HttpRequest
import com.netlet.marketplace.net.HttpResponse
import com.netlet.marketplace.net.Transport
import com.netlet.marketplace.net.TrpcClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Checkout's code, gift card and points over the answers recorded off a real
 * server, the iPhone's `SavingsBalanceTests` and `SavingsRequoteTests` with
 * them: a code goes in the box it belongs in, one of each per order, a failed
 * re-check keeps the last answer, and a balance that could not be read is not
 * zero.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SavingsModelTest {
    private val demo = DemoTransport(ApplicationProvider.getApplicationContext<Context>().assets)

    /** The demo's answers until `offline`, then a phone with no connection. */
    private class Switchable(private val inner: Transport) : Transport {
        var offline = false
        override suspend fun send(request: HttpRequest): HttpResponse =
            if (offline) throw java.io.IOException("offline") else inner.send(request)
    }

    private val bag = Cart(id = "c1", subtotal = Money.parse("9.500")!!, delivery = CartDelivery(total = Money.parse("0.750")!!), total = Money.parse("10.250")!!)

    private fun model(transport: Transport = demo) = SavingsModel(TrpcClient("https://netlet.net", transport), { 1 }, { emptyList() })

    @Test fun aDiscountCodeTakesItsAmountOff() = runBlocking {
        val savings = model()
        assertTrue(savings.apply("save10", SavingsModel.Box.DISCOUNT, "c1"))
        assertEquals("save10", savings.code)
        assertEquals(Money.parse("0.950"), savings.bill(bag).discount)
        assertEquals(Money.parse("9.300"), savings.bill(bag).payable)
        assertEquals(SavingsModel.OrderFields("save10", null, null), savings.orderFields(bag))
    }

    @Test fun aGiftCardTypedAsACodeGoesToItsOwnBoxAndSaysSo() = runBlocking {
        val savings = model()
        assertTrue(savings.apply("GIFT-5KWD", SavingsModel.Box.DISCOUNT, "c1"))
        assertEquals("", savings.code)
        assertEquals("GIFT-5KWD", savings.giftCard)
        assertEquals(SavingsModel.Note("cart.codeIsGift", true), savings.notes[SavingsModel.Box.DISCOUNT])
        assertEquals(Money.parse("5.000"), savings.bill(bag).giftCard)
        assertEquals(SavingsModel.OrderFields(null, "GIFT-5KWD", null), savings.orderFields(bag))
    }

    @Test fun aCodeNobodyHasIsSaidAndKeptOutOfTheOrder() = runBlocking {
        val savings = model()
        assertFalse(savings.apply("WHATEVER", SavingsModel.Box.DISCOUNT, "c1"))
        assertEquals(SavingsModel.Note("voucher.unknown", false), savings.notes[SavingsModel.Box.DISCOUNT])
        assertEquals(SavingsModel.OrderFields(null, null, null), savings.orderFields(bag))
    }

    @Test fun anOrderTakesOneCodeOfEachKind() = runBlocking {
        val savings = model()
        assertTrue(savings.apply("SAVE10", SavingsModel.Box.DISCOUNT, "c1"))
        assertTrue(savings.apply("GIFT-5KWD", SavingsModel.Box.GIFT, "c1"))
        // The same code again is the one held; another of the same kind waits for the first to come off.
        assertTrue(savings.apply("save-10", SavingsModel.Box.DISCOUNT, "c1"))
        val bill = savings.bill(bag)
        assertEquals(Money.parse("4.300"), bill.payable)
        savings.remove(SavingsModel.Box.GIFT)
        assertEquals("", savings.giftCard)
        assertEquals(Money.parse("9.300"), savings.bill(bag).payable)
    }

    @Test fun anotherBagStartsAfresh() = runBlocking {
        val savings = model()
        assertTrue(savings.apply("SAVE10", SavingsModel.Box.DISCOUNT, "c1"))
        savings.follow("c2")
        assertEquals("", savings.code)
        assertNull(savings.codeQuote)
        // A bill for a bag the code was not chosen for takes nothing off.
        assertEquals(Money.parse("10.250"), savings.bill(bag).payable)
    }

    @Test fun aFailedRequoteKeepsTheCodesDiscount() = runBlocking {
        val transport = Switchable(demo)
        val savings = model(transport)
        assertTrue(savings.apply("SAVE10", SavingsModel.Box.DISCOUNT, "c1"))
        transport.offline = true
        savings.requote("c1")
        assertEquals("a re-check that failed must not drop the discount while the order still sends the code", Money.parse("0.950"), savings.codeQuote?.amount)
    }

    @Test fun aBalanceThatCouldNotBeReadIsNotZero() = runBlocking {
        val transport = Switchable(demo).apply { offline = true }
        val savings = model(transport)
        savings.loadBalance(signedIn = true)
        assertNull(savings.balance)
        assertTrue(savings.balanceFailed)
    }

    @Test fun theRecordedBalanceIsReadAndAGuestHasNone() = runBlocking {
        val savings = model()
        savings.loadBalance(signedIn = true)
        assertTrue((savings.balance ?: -1) >= 0)
        assertFalse(savings.balanceFailed)
        savings.usePoints = true
        savings.loadBalance(signedIn = false)
        assertEquals(0, savings.balance)
        assertFalse(savings.usePoints)
    }
}
