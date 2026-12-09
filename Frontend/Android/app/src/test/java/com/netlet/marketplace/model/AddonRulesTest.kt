package com.netlet.marketplace.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Phrasebook
import com.netlet.marketplace.core.Reference
import com.netlet.marketplace.model.AddonRules.Problem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Warranty and installation as a seller fills them in, on
 * `Shared/commerce/addons.test.ts`'s own cases (the iPhone's
 * `AddonRulesTests`): what is refused, what is named for the seller, and what
 * a save sends.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AddonRulesTest {
    private val assets = ApplicationProvider.getApplicationContext<Context>().assets
    private val editor = Reference.read(assets).editor
    private val rules = AddonRules(
        Phrasebook.read(
            assets.open("dictionary.json").bufferedReader().use { it.readText() },
            assets.open("plurals.json").bufferedReader().use { it.readText() },
        ),
        editor.warrantyMonths, editor.maxAddons, editor.addonNameMax,
    )

    private fun draft(kind: String = "installation", label: String = "", labelAr: String = "", price: String = "5.000", months: Int? = null) =
        AddonRules.Draft(kind, label, labelAr, price, months)

    @Test fun theLengthsAndCeilingsAreTheServers() {
        assertEquals(listOf(6, 12, 24, 36, 48, 60), editor.warrantyMonths)
        assertEquals(10, editor.maxAddons)
        assertEquals(160, editor.addonNameMax)
    }

    /* A free extra is a feature of the product, and a check box that changes no figure is the dead-control rule. */
    @Test fun refusesAFreeExtraAndAPriceThatIsNotOne() {
        assertEquals(listOf(listOf(Problem.PRICE)), rules.problems(listOf(draft(price = "0.000"))))
        assertEquals(listOf(listOf(Problem.PRICE)), rules.problems(listOf(draft(price = "abc"))))
        assertEquals(listOf(listOf(Problem.PRICE)), rules.problems(listOf(draft(price = "1.2345"))))
        assertEquals(listOf(listOf(Problem.PRICE)), rules.problems(listOf(draft(price = "١٢"))))
    }

    @Test fun namesInstallationAndAPlanWithALengthForTheSellerAndNothingElse() {
        assertEquals(listOf(emptyList<Problem>()), rules.problems(listOf(draft())))
        assertEquals(listOf(emptyList<Problem>()), rules.problems(listOf(draft("warranty", months = 24))))
        assertEquals(listOf(listOf(Problem.NAME)), rules.problems(listOf(draft("other"))))
        assertEquals(listOf(emptyList<Problem>()), rules.problems(listOf(draft("other", labelAr = "تغليف هدية"))))
    }

    /* A plan with no length and no name says nothing a shopper can compare. */
    @Test fun asksAWarrantyPlanForItsLengthUnlessItHasANameOfItsOwn() {
        assertEquals(listOf(listOf(Problem.WARRANTY_LENGTH)), rules.problems(listOf(draft("warranty"))))
        assertEquals(listOf(emptyList<Problem>()), rules.problems(listOf(draft("warranty", label = "Two extra years"))))
    }

    @Test fun refusesTwoPlansOfOneLengthOnTheSecond() {
        assertEquals(
            listOf(emptyList(), emptyList(), listOf(Problem.WARRANTY_TWICE)),
            rules.problems(listOf(draft("warranty", months = 12), draft("warranty", months = 24), draft("warranty", months = 12, price = "9.000"))),
        )
    }

    @Test fun refusesALengthThatIsNotOfferedAndANamePastTheColumn() {
        assertEquals(listOf(listOf(Problem.WARRANTY_LENGTH)), rules.problems(listOf(draft("warranty", months = 7))))
        assertEquals(listOf(listOf(Problem.NAME_LONG)), rules.problems(listOf(draft("other", label = "x".repeat(161)))))
    }

    /* The names the server writes for a blank one (`storedAddon`), counted by the plural forms. */
    @Test fun aBlankNameIsTheDefaultInBothLanguages() {
        assertEquals("Installation", rules.defaultName("installation", null, Language.EN))
        assertEquals("التركيب", rules.defaultName("installation", null, Language.AR))
        assertEquals("2-year extended warranty", rules.defaultName("warranty", 24, Language.EN))
        assertEquals("ضمان ممتد لمدة سنتين", rules.defaultName("warranty", 24, Language.AR))
        assertEquals("1-year extended warranty", rules.defaultName("warranty", 12, Language.EN))
        assertEquals("ضمان ممتد لمدة سنة", rules.defaultName("warranty", 12, Language.AR))
        assertEquals("ضمان ممتد لمدة 3 سنوات", rules.defaultName("warranty", 36, Language.AR))
        assertEquals("6-month extended warranty", rules.defaultName("warranty", 6, Language.EN))
        assertEquals("ضمان ممتد لمدة 6 أشهر", rules.defaultName("warranty", 6, Language.AR))
        assertEquals(null, rules.defaultName("other", null, Language.EN))
        assertEquals(null, rules.defaultName("warranty", null, Language.EN))
        assertEquals("2 years", rules.lengthWords(24, Language.EN))
        assertEquals("سنتان", rules.lengthWords(24, Language.AR))
    }

    /* The editor shows a default name blank again, so a new length renames the plan. */
    @Test fun showsADefaultNameAsBlankInTheEditorAndASellersOwnAsTyped() {
        assertEquals(draft("warranty", months = 24), rules.draft("warranty", "2-year extended warranty", "ضمان ممتد لمدة سنتين", "5.000", 24))
        assertEquals(draft("warranty", months = 24), rules.draft("warranty", "2-year extended warranty", null, "5.000", 24))
        assertEquals(draft("warranty", "Gold care", price = "9.000", months = 36), rules.draft("warranty", "Gold care", null, "9.000", 36))
        // A kind the editor does not know is an "other" extra; a length belongs to a warranty alone.
        assertEquals(draft("other", "Gift wrap", price = "1.000"), rules.draft("wrapping", "Gift wrap", null, "1.000", 24))
        assertEquals(draft("installation", "Wall mounting"), rules.draft("installation", "Wall mounting", null, "5.000", 24))
    }

    @Test fun aRowAddedAndLeftBlankIsNotSent() {
        assertTrue(rules.isBlank(draft(price = "")))
        assertTrue(rules.isBlank(draft("warranty", price = " ")))
        assertFalse(rules.isBlank(draft("warranty", price = "", months = 12)))
        assertFalse(rules.isBlank(draft("other", label = "Gift wrap", price = "")))
    }

    @Test fun aSaveSendsTheRowItCameFromTrimmed() {
        assertEquals(
            AddonRules.Input(id = 7, kind = "warranty", label = "Gold care", labelAr = "", price = "9.000", warrantyMonths = 36),
            rules.input(7, draft("warranty", " Gold care ", price = " 9.000", months = 36)),
        )
        assertEquals(
            AddonRules.Input(id = null, kind = "installation", label = "", labelAr = "", price = "5.000", warrantyMonths = null),
            rules.input(null, draft(months = 24)),
        )
    }
}
