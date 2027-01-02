package com.netlet.marketplace.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.app.ComparisonModel
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.core.Reference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Comparing products, `Shared/commerce/compare.ts` in Kotlin, on
 * `compare.test.ts`'s own cases, and the specification rows both the product
 * page and the comparison read (`SpecRules.rows`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CompareRulesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val reference = Reference.read(context.assets)

    private fun product(
        id: String, kind: String? = "Electronics", sub: String? = null, fils: Long = 10_000,
        options: List<ProductOption> = emptyList(), specs: List<Triple<String, String, String>> = emptyList(),
    ) = Product(
        id = id, handle = "p-$id", title = "Product $id", productType = kind, subcategory = sub, options = options,
        attributes = specs.map { ProductAttribute("spec", it.first, it.second, it.third) },
        priceRange = PriceRange(Money(fils), Money(fils)),
    )

    private fun rows(vararg products: Product, language: Language = Language.EN) = CompareRules.rows(reference, products.toList(), language)

    // Which products are compared.

    @Test fun addsOneAtTheEndAndOneAlreadyThereChangesNothing() {
        val one = CompareRules.with(emptyList(), CompareRules.entry(product("1"))).list
        assertEquals(listOf("1", "2"), CompareRules.with(one, CompareRules.entry(product("2"))).list.map { it.id })
        assertEquals(CompareRules.Added(one, false), CompareRules.with(one, CompareRules.entry(product("1"))))
    }

    @Test fun anotherKindOfThingStartsANewComparison() {
        val phones = listOf(CompareRules.entry(product("1")), CompareRules.entry(product("2")))
        assertEquals(listOf(CompareRules.Entry("9", "Style")), CompareRules.with(phones, CompareRules.entry(product("9", kind = "Style"))).list)
    }

    @Test fun aFifthIsRefusedRatherThanDroppingOneTheShopperChose() {
        val four = listOf("1", "2", "3", "4").map { CompareRules.Entry(it, "Electronics") }
        assertEquals(CompareRules.Added(four, true), CompareRules.with(four, CompareRules.Entry("5", "Electronics")))
    }

    @Test fun readsBackOnlyWhatIsWellFormedOnceEachOfOneKind() {
        val stored = listOf("1" to "Electronics", "1" to "Electronics", "2" to "Style", "" to "Electronics", "4" to "Electronics").map { CompareRules.Entry(it.first, it.second) }
        assertEquals(listOf("1", "4"), CompareRules.clean(stored).map { it.id })
    }

    @Test fun writesAndReadsItsLink() {
        assertEquals("/compare?ids=12,40", CompareRules.path(listOf("12", "40")))
        assertEquals("/compare", CompareRules.path(emptyList()))
        assertEquals(listOf("12", "40", "7", "1"), CompareRules.fromLink("12,40,12, 7 ,<b>,1,2,3"))
        assertEquals(emptyList<String>(), CompareRules.fromLink(null))
        assertEquals(AppLink.Compare(listOf("12", "40")), AppLink.parse("https://netlet.net/compare?ids=12,40"))
        assertEquals(AppLink.Compare(emptyList()), AppLink.parse("/compare"))
    }

    @Test fun offersTheSameKindAloneNeverOneAlreadyThere() {
        val candidates = listOf(product("1"), product("2"), product("3", kind = "Style"), product("2"), product("4"))
        assertEquals(listOf("2", "4"), CompareRules.suggestions(listOf(product("1")), candidates).map { it.id })
        // A phone beside a phone before a phone beside headphones.
        val mixed = listOf(product("2", sub = "audio"), product("3", sub = "phones"), product("4"))
        assertEquals(listOf("3", "2", "4"), CompareRules.suggestions(listOf(product("1", sub = "phones")), mixed).map { it.id })
    }

    @Test fun thePhoneKeepsTheListAndRefusesAFifth() {
        val prefs = context.getSharedPreferences("compare-test", Context.MODE_PRIVATE)
        val list = ComparisonModel(prefs)
        for (id in listOf("1", "2", "3", "4")) assertTrue(list.add(product(id)))
        assertFalse(list.add(product("5")))
        assertEquals(listOf("1", "2", "3", "4"), ComparisonModel(prefs).ids)
        list.keep(emptyList())
        assertEquals(emptyList<String>(), ComparisonModel(prefs).ids)
    }

    // The rows.

    /** Failed on the old product page, which drew "Ram Size" and "12" as the seller typed them, in English on the Arabic page too. */
    @Test fun putsOneRowsAnswersSideBySideInTheFieldsOwnNameAndUnit() {
        val found = rows(
            product("1", specs = listOf(Triple("ram", "Ram Size", "12"), Triple("colour", "Colour", "Blue"))),
            product("2", specs = listOf(Triple("ram", "Memory (GB)", "12GB"))),
        )
        assertEquals(CompareRules.Row("ram", "Memory", listOf("12 GB", "12 GB"), false), found.first { it.key == "ram" })
        val colour = found.first { "Blue" in it.values }
        assertEquals(listOf("Blue", null), colour.values)
        assertTrue(colour.differs)
        assertEquals(SpecRow("ram", "الذاكرة", "12 GB"), SpecRules.rows(reference, product("1", specs = listOf(Triple("ram", "Ram Size", "12"))), Language.AR).single())
    }

    @Test fun aSubcategorysFieldIsKnownToo() {
        val row = SpecRules.rows(reference, product("1", specs = listOf(Triple("batterycapacity", "Battery", "5000"))), Language.AR).single()
        val field = reference.editor.subcategorySchema.getValue("electronics").getValue("phones").first { it.key == "batterycapacity" }
        assertEquals(SpecRow("batterycapacity", field.labelAr, "5000 mAh"), row)
    }

    @Test fun onlyABareNumberTakesTheUnit() {
        assertEquals("12 GB", SpecField.withUnit("12", "GB"))
        assertEquals("12 GB", SpecField.withUnit("12gb", "GB"))
        assertEquals("1TB", SpecField.withUnit("1TB", "GB"))
        assertEquals("about 12", SpecField.withUnit("about 12", "GB"))
        assertEquals("Blue", SpecField.withUnit("Blue", null))
    }

    @Test fun keepsARowNoSchemaKnowsByTheSellersLabelWhateverItsCase() {
        assertEquals(
            listOf(CompareRules.Row("own:box contents", "Box Contents", listOf("Cable", "Case"), true)),
            rows(product("1", specs = listOf(Triple("x1", "Box Contents", "Cable"))), product("2", specs = listOf(Triple("y2", "box contents", "Case")))),
        )
    }

    @Test fun leadsWithTheOptionsAndJoinsAnAnswerGivenTwice() {
        val found = rows(
            product("1", options = listOf(ProductOption("Size", listOf("S", "M"))), specs = listOf(Triple("x", "Fit", "Loose"), Triple("y", "Fit", "Long"))),
            product("2", options = listOf(ProductOption("size", listOf("M")))),
        )
        assertEquals(listOf("Size", "Fit"), found.map { it.label })
        assertEquals(listOf("S, M", "M"), found[0].values)
        assertEquals(listOf("Loose, Long", null), found[1].values)
    }

    @Test fun countsAMissingAnswerAsADifferenceAndSpacingAndCaseAsNone() {
        assertFalse(CompareRules.differs(reference, listOf("12 GB", "12gb")))
        assertTrue(CompareRules.differs(reference, listOf("12 GB", null)))
    }

    @Test fun namesTheCheapestAndNobodyWhenTheyCostTheSame() {
        assertEquals(listOf(1, 2), CompareRules.cheapest(listOf(product("1", fils = 30_000), product("2", fils = 9_500), product("3", fils = 9_500))))
        assertEquals(emptyList<Int>(), CompareRules.cheapest(listOf(product("1"), product("2"))))
        assertEquals(emptyList<Int>(), CompareRules.cheapest(listOf(product("1"))))
    }

    /** Failed before: a page whose products all cost the same offered a price filter with nothing to choose between. */
    @Test fun onePriceIsNoFilter() {
        assertNull(Facets(listOf(product("1"), product("2"))).priceBounds)
        assertEquals(95 to 120, Facets(listOf(product("1", fils = 95_000), product("2", fils = 120_000))).priceBounds)
    }
}
