package com.netlet.marketplace.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.NetLetApplication
import com.netlet.marketplace.app.AppModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The display currency: `Shared/commerce/currency.ts`'s own cases for the
 * conversion, and the shop's price — converted and marked "≈" on the
 * shopping screens, dinars wherever the currency is the dinar.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CurrencyTableTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val table: CurrencyTable get() = Reference.read(context.assets).currency

    @Test fun offersTheDinarFirstThenTheOwnersListAndEveryGulfCurrency() {
        assertEquals("KWD", table.currencies.first())
        for (code in listOf("USD", "GBP", "EUR", "SAR", "QAR", "AED", "BHD", "OMR")) assertTrue(code, table.knows(code))
        assertFalse(table.knows("JPY"))
    }

    @Test fun convertsOnceAndRoundsToTheCurrencysOwnMinorUnit() {
        assertEquals(10.0, table.convert(10_000, "KWD")!!, 0.0)
        assertEquals(32.57, table.convert(10_000, "USD", mapOf("USD" to 3.2567))!!, 0.0)
        assertEquals(29.879, table.convert(24_375, "BHD", mapOf("BHD" to 1.2258))!!, 0.0)
        assertEquals(3, table.minorDigits["OMR"])
        assertEquals(2, table.minorDigits["EUR"])
    }

    @Test fun takesTheReferenceRateWhenTheDaysHasNone() {
        assertEquals(table.convert(5_000, "GBP"), table.convert(5_000, "GBP", emptyMap()))
        assertNull(table.convert(5_000, "JPY", emptyMap()))
    }

    @Test fun namesACurrencyInThePagesLanguage() {
        assertEquals("US Dollar (USD)", CurrencyTable.name("USD", Language.EN))
        assertTrue(CurrencyTable.name("USD", Language.AR).endsWith("(USD)"))
        assertFalse(CurrencyTable.name("USD", Language.AR).startsWith("US Dollar"))
    }

    private fun model(currency: String?): AppModel {
        val prefs = context.getSharedPreferences("netlet.demo", Context.MODE_PRIVATE)
        prefs.edit().clear().putString(AppModel.LANGUAGE_KEY, "en").apply()
        currency?.let { prefs.edit().putString(AppModel.CURRENCY_KEY, it).apply() }
        return NetLetApplication.makeModel(context, demo = true)
    }

    @Test fun aPriceIsDinarsUntilAnotherCurrencyIsChosen() {
        val app = model(null)
        assertEquals("KWD", app.currency)
        assertEquals(app.money(Money(39_900)), app.price(Money(39_900)))
    }

    @Test fun aPriceInAnotherCurrencyIsConvertedAndSaidAsAnEstimate() {
        val app = model("USD")
        val shown = app.price(Money(10_000))
        assertTrue(shown, shown.startsWith("≈ "))
        assertTrue(shown, shown.contains("32.6") || shown.contains("32.60"))
        // Nothing is nothing in any currency: no "≈" on a zero.
        assertFalse(app.price(Money.ZERO).startsWith("≈"))
        // A record's price is dinars, whatever is chosen.
        assertTrue(app.money(Money(10_000)).contains("KWD"))
        assertTrue(app.priceOff(Money(1_000)), app.priceOff(Money(1_000)).startsWith("≈ −"))
    }

    @Test fun aChoiceIsKeptOnThePhoneAndAnUnknownCodeIsRefused() {
        val app = model(null)
        app.chooseCurrency("EUR")
        assertEquals("EUR", app.currency)
        val prefs = context.getSharedPreferences("netlet.demo", Context.MODE_PRIVATE)
        assertEquals("EUR", prefs.getString(AppModel.CURRENCY_KEY, null))
        app.chooseCurrency("JPY")
        assertEquals("EUR", app.currency)
        // A stored code the shop no longer offers reads as dinars.
        assertEquals("KWD", model("XYZ").currency)
    }
}
