package com.netlet.marketplace.model

import com.netlet.marketplace.core.Language
import com.netlet.marketplace.net.FrontBannerApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The home page's banner pictures (`Shared/commerce/homeBanner.ts`), on the
 * shared rule's own cases — the iPhone's `FrontBannerTests`.
 */
class FrontBannerTest {
    private val rules = FrontBannerRules()

    @Test fun aLinkIsAPageOnTheShopAndNothingElse() {
        assertNull(rules.linkProblem(null))
        assertNull(rules.linkProblem("/category/electronics"))
        assertNull(rules.linkProblem("/category/all?offer=1"))
        for (bad in listOf("https://example.com", "//example.com/x", "category/electronics", "/a b", "/a\\b", "/" + "a".repeat(200), "javascript:alert(1)")) {
            assertEquals(bad, "homeBanner.badLink", rules.linkProblem(bad))
        }
    }

    @Test fun anEmptyLinkOrNameIsNone() {
        assertNull(rules.cleanLink("  "))
        assertEquals("/deals", rules.cleanLink(" /deals "))
        assertEquals("Summer sale", rules.cleanName("  Summer   sale "))
        assertNull(rules.cleanName(""))
        assertNull(rules.nameProblem("a".repeat(120)))
        assertEquals("homeBanner.nameTooLong", rules.nameProblem("a".repeat(121)))
    }

    @Test fun aBannerIsNamedInTheLanguageReadElseTheOther() {
        val both = FrontBanner("/media/a.webp", "/deals", "Deals", "عروض")
        assertEquals("Deals", both.name(Language.EN))
        assertEquals("عروض", both.name(Language.AR))
        assertEquals("Deals", both.copy(nameAr = null).name(Language.AR))
        assertNull(both.copy(nameEn = null, nameAr = null).name(Language.EN))
        assertEquals("/deals", both.href(rules))
        assertEquals("with no link it opens the Categories page", "/categories", both.copy(link = null).href(rules))
    }

    @Test fun savingSendsEveryMissingLinkAndNameAsNull() {
        val sent = FrontBannerApi.setting(listOf(FrontBanner("/media/a.webp", null, "Phones", null))).jsonObject
        val first = sent.getValue("banners").jsonArray.single().jsonObject
        assertEquals(setOf("picture", "link", "nameEn", "nameAr"), first.keys)
        assertEquals(JsonNull, first["link"])
        assertEquals(JsonNull, first["nameAr"])
    }

    @Test fun aBannerFromTheServerDecodesWithItsNulls() {
        val json = """[{"picture":"/media/a.webp","link":"/category/electronics","nameEn":"Phones this week","nameAr":"هواتف هذا الأسبوع"},{"picture":"/media/b.webp","link":null,"nameEn":null,"nameAr":null}]"""
        val banners = Json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(FrontBanner.serializer()), json)
        assertEquals(2, banners.size)
        assertEquals("/category/electronics", banners[0].link)
        assertNull(banners[1].link)
    }
}
