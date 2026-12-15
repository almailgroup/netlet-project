package com.netlet.marketplace.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Reference
import com.netlet.marketplace.net.PortalApi
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The specification rows and the size chart's rule, on
 * `Shared/commerce/attributeSchema.test.ts` and `sizeGuide.test.ts`'s own
 * cases, over `portal.json`'s `editor` block as the app reads it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SpecRulesTest {
    private val reference = Reference.read(ApplicationProvider.getApplicationContext<Context>().assets)
    private val rules = reference.editor

    private val rating = ProductAttribute("reviews", "rating", "Rating", "4.5")
    private val custom = ProductAttribute("spec", "boxcontents", "In the box", "Cable, manual")
    private val ram = ProductAttribute("spec", "ram", "Memory", "16")

    @Test fun aDepartmentItKnowsOffersItsRowsAndOneItDoesNotOffersNone() {
        assertTrue(SpecRules.fields(rules, "electronics").any { it.key == "ram" })
        assertTrue(SpecRules.fields(rules, "grocery").any { it.key == "origin" })
        assertTrue(SpecRules.fields(rules, "sporting-goods").isEmpty())
        assertTrue(SpecRules.fields(rules, null).isEmpty())
        // The unit belongs to the field, so "16 GB" and "16" cannot split a facet in two.
        assertEquals("GB", SpecRules.fields(rules, "electronics").first { it.key == "ram" }.unit)
        assertNull(SpecRules.fields(rules, "electronics").first { it.key == "brand" }.unit)
    }

    @Test fun aTypeNamesItsSubcategoryWhoseRowsFollowTheDepartments() {
        val style = reference.department("style")
        assertEquals("bags", SpecRules.subOfType(style, "Bags"))
        assertEquals("bags", SpecRules.subOfType(style, "bags"))
        assertEquals("bags", SpecRules.subOfType(style, style!!.subcategories.first { it.slug == "bags" }.nameAr))
        assertNull(SpecRules.subOfType(style, "Hats"))
        assertNull(SpecRules.subOfType(style, " "))
        val keys = SpecRules.fields(rules, "style", "bags").map { it.key }
        assertEquals("the department's own first", SpecRules.fields(rules, "style").map { it.key }, keys.take(SpecRules.fields(rules, "style").size))
        assertTrue("then the bag's own", "colour" in keys && "for" in keys)
        assertEquals("a key the department asks is not asked twice", keys.size, keys.toSet().size)
    }

    @Test fun aRecordedValueIsFoundByItsKey() {
        assertEquals("16", SpecRules.valueOf(listOf(ram), "ram"))
        assertEquals("", SpecRules.valueOf(listOf(ram), "storage"))
    }

    @Test fun theFreeFormRowsAreKeptAndTheScoreAndConditionLeftOut() {
        val condition = ProductAttribute("spec", "condition", "Condition", "refurbished")
        assertEquals(listOf(custom), SpecRules.freeFormRows(rules, listOf(rating, ram, custom, condition), "electronics"))
        assertTrue(SpecRules.isRefurbished(listOf(ram, condition)))
        assertFalse(SpecRules.isRefurbished(listOf(ram)))
    }

    @Test fun writingBackFillsTheSchemaAndKeepsEverythingElse() {
        val next = SpecRules.mergeAttributes(rules, listOf(rating, custom), "electronics", mapOf("ram" to "32", "brand" to "Acme"))
        assertTrue(rating in next && custom in next)
        assertEquals(listOf(ProductAttribute("spec", "ram", "Memory", "32")), next.filter { it.namespace == "spec" && it.key == "ram" })
        assertEquals("a row the schema knows nothing of is not dropped", listOf(custom), SpecRules.mergeAttributes(rules, listOf(custom), "electronics", emptyMap()))
        assertFalse("a blank clears its row", SpecRules.mergeAttributes(rules, listOf(ram), "electronics", mapOf("ram" to "   ")).any { it.key == "ram" })
        assertEquals("trimmed", "Acme", SpecRules.mergeAttributes(rules, emptyList(), "electronics", mapOf("brand" to "  Acme  "))[0].value)
        val once = SpecRules.mergeAttributes(rules, emptyList(), "electronics", mapOf("ram" to "16"))
        val twice = SpecRules.mergeAttributes(rules, once, "electronics", mapOf("ram" to "32"))
        assertEquals("replaced, not duplicated", 1, twice.count { it.key == "ram" })
        assertEquals("32", SpecRules.valueOf(twice, "ram"))
        // The condition is its own control's: the form keeps it as it was.
        val condition = ProductAttribute("spec", "condition", "Condition", "refurbished")
        assertTrue(condition in SpecRules.mergeAttributes(rules, listOf(condition), "electronics", mapOf("ram" to "8")))
    }

    @Test fun anAnswerIsShownInThePagesLanguage() {
        val type = SpecRules.fields(rules, "style").first { it.key == "type" }
        val bags = type.optionsAr!![type.options!!.indexOf("Bags")]
        assertEquals(bags, type.shownOption("bags", Language.AR))
        assertEquals("Bags", type.shownOption("Bags", Language.EN))
        assertEquals("Hats", type.shownOption("Hats", Language.AR))
    }

    @Test fun aSizeTakesTheVehicleItNeeds() {
        assertEquals(listOf("small", "medium", "large", "oversize"), rules.sizeClasses)
        assertEquals("bike", SpecRules.vehicleFor(rules, "small"))
        assertEquals("truck", SpecRules.vehicleFor(rules, "oversize"))
        assertNull(SpecRules.vehicleFor(rules, null))
    }

    private val shirts = SizeChart(
        "Size", listOf("chest", "waist"),
        listOf(
            SizeChart.Row("S", mapOf("chest" to listOf(86.0, 91.0), "waist" to listOf(71.0, 76.0))),
            SizeChart.Row("M", mapOf("chest" to listOf(92.0, 97.0), "waist" to listOf(77.0, 82.0))),
            SizeChart.Row("L", mapOf("chest" to listOf(98.0, 103.0), "waist" to listOf(83.0, 88.0))),
            SizeChart.Row("XL", mapOf("chest" to listOf(104.0, 109.0), "waist" to listOf(89.0, 94.0))),
        ),
    )

    @Test fun aChartIsAcceptedWhenEverySizeGivesEveryRange() {
        assertNull(SpecRules.chartProblem(rules, shirts))
    }

    @Test fun aChartIsRefusedForWhatWouldMakeARecommendationWrong() {
        assertEquals("sizeGuide.noMeasures", SpecRules.chartProblem(rules, shirts.copy(measures = emptyList())))
        assertEquals("sizeGuide.noRows", SpecRules.chartProblem(rules, shirts.copy(rows = emptyList())))
        assertEquals("sizeGuide.duplicateSize", SpecRules.chartProblem(rules, shirts.copy(rows = shirts.rows + SizeChart.Row("m", shirts.rows[1].ranges))))
        assertEquals("sizeGuide.missingRange", SpecRules.chartProblem(rules, shirts.copy(rows = listOf(SizeChart.Row("S", mapOf("chest" to listOf(86.0, 91.0)))))))
        assertEquals("sizeGuide.badRange", SpecRules.chartProblem(rules, shirts.copy(rows = listOf(SizeChart.Row("S", mapOf("chest" to listOf(91.0, 86.0), "waist" to listOf(71.0, 76.0)))))))
        assertEquals("sizeGuide.badRange", SpecRules.chartProblem(rules, shirts.copy(rows = listOf(SizeChart.Row("S", mapOf("chest" to listOf(86.0, 900.0), "waist" to listOf(71.0, 76.0)))))))
        assertEquals("sizeGuide.badSize", SpecRules.chartProblem(rules, shirts.copy(rows = listOf(SizeChart.Row(" ", shirts.rows[0].ranges)))))
        assertEquals("sizeGuide.noMeasures", SpecRules.chartProblem(rules, shirts.copy(measures = listOf("chest", "shoulder"))))
        // A box left empty is no number, so the chart is refused rather than saved with a hole in it.
        assertEquals("sizeGuide.badRange", SpecRules.chartProblem(rules, shirts.copy(measures = listOf("chest"), rows = listOf(SizeChart.Row("S", mapOf("chest" to listOf(Double.NaN, 91.0)))))))
        assertEquals("sizeGuide.tooManyRows", SpecRules.chartProblem(rules, shirts.copy(measures = listOf("chest"), rows = (1..21).map { SizeChart.Row("S$it", mapOf("chest" to listOf(86.0, 91.0))) })))
    }

    @Test fun aChartIsSentTrimmedToATenthAndNullRemovesIt() {
        val sent = PortalApi.chartInput(12, SizeChart(" Size ", listOf("chest"), listOf(SizeChart.Row(" S ", mapOf("chest" to listOf(86.04, 91.06), "waist" to listOf(1.0, 2.0))))))
        val chart = sent.jsonObject["chart"]!!.jsonObject
        assertEquals("Size", chart["axis"]!!.jsonPrimitive.content)
        val row = chart["rows"]!!.jsonArray[0].jsonObject
        assertEquals("S", row["size"]!!.jsonPrimitive.content)
        assertEquals(listOf("86.0", "91.1"), row["ranges"]!!.jsonObject["chest"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertNull("a measure the chart does not declare is not sent", row["ranges"]!!.jsonObject["waist"])
        assertEquals("null", PortalApi.chartInput(12, null).jsonObject["chart"].toString())
        assertEquals("null", PortalApi.speedInput(12, null).jsonObject["speed"].toString())
        assertEquals("null", PortalApi.takesAsksInput(12, null).jsonObject["accepts"].toString())
    }

    @Test fun theRecordedHandbagDecodesWithItsRowsAndDelivery() {
        val text = ApplicationProvider.getApplicationContext<Context>().assets.open("demo.inventory.products.get.12.json").bufferedReader().use { it.readText() }
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; coerceInputValues = true }
        val data = json.parseToJsonElement(text).jsonObject["result"]!!.jsonObject["data"]!!.jsonObject["json"]!!
        val product = json.decodeFromJsonElement(EditableProduct.serializer(), data)
        assertEquals("two_to_four", product.deliverySpeed)
        assertEquals("small", product.sizeClass)
        assertEquals(true, product.acceptsOffers)
        assertEquals("Bags", SpecRules.valueOf(product.attributes, "type"))
        assertFalse(product.isRefurbished)
        assertEquals("the strap is no row of the bag's", listOf("strap"),
            SpecRules.freeFormRows(rules, product.attributes, "style", SpecRules.subOfType(reference.department("style"), "Bags")).map { it.key })
    }
}
