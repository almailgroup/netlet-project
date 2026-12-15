package com.netlet.marketplace.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.core.Reference
import com.netlet.marketplace.net.CatalogDraft
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A model's draft put into the new-product form — the iPhone's
 * `NewListingViewModel.use` and `shownSpecs`, rule for rule.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GeneratedListingTest {
    private val reference = Reference.read(ApplicationProvider.getApplicationContext<Context>().assets)
    private val categories = listOf(PortalCategory(1, "electronics", "Electronics", "إلكترونيات"), PortalCategory(2, "beauty", "Beauty", "الجمال"))

    private val draft = CatalogDraft(
        title = CatalogDraft.Words("Galaxy A55", "جالكسي A55"),
        description = CatalogDraft.Words("A bright screen.", ""),
        department = "electronics",
        tags = listOf("phone", "samsung"),
        attributes = listOf(CatalogDraft.Row("storage", "256"), CatalogDraft.Row("warranty", "One year")),
    )

    @Test fun whatTheDraftHasReplacesABoxAndWhatItLacksLeavesItAlone() {
        val before = ListingFill(
            draft = ProductDraft(title = "phone", price = "120.000", sku = "A55", description = "typed"),
            descriptionAr = "ما كتبه البائع", tags = "old",
        )
        val after = GeneratedListing.use(before, draft, categories)
        assertEquals("Galaxy A55", after.draft.title)
        assertEquals("جالكسي A55", after.draft.titleAr)
        assertEquals("A bright screen.", after.draft.description)
        // The draft has no Arabic description, so the seller's stays.
        assertEquals("ما كتبه البائع", after.descriptionAr)
        // The price and the SKU are the seller's to set: a draft never touches them.
        assertEquals("120.000", after.draft.price)
        assertEquals("A55", after.draft.sku)
        assertEquals("phone, samsung", after.tags)
        assertEquals(1, after.categoryId)
    }

    @Test fun theWarrantyGoesToItsBoxAndNeverARow() {
        val after = GeneratedListing.use(ListingFill(), draft, categories)
        assertEquals("One year", after.draft.warranty)
        assertEquals(listOf(DraftSpec("storage", "256")), after.specs)
    }

    @Test fun aDepartmentTheSellerChoseStands() {
        val after = GeneratedListing.use(ListingFill(categoryId = 2), draft, categories)
        assertEquals(2, after.categoryId)
        // A department NetLet does not have is none.
        assertEquals(null, GeneratedListing.use(ListingFill(), draft.copy(department = "garden"), categories).categoryId)
    }

    @Test fun onlyTheRowsTheDepartmentAsksForAreShown() {
        val rows = listOf(DraftSpec("storage", "256"), DraftSpec("shade", "warm"))
        assertEquals(listOf(DraftSpec("storage", "256")), GeneratedListing.shownSpecs(rows, reference.editor, "electronics"))
        assertEquals(emptyList<DraftSpec>(), GeneratedListing.shownSpecs(rows, reference.editor, null))
    }

    /** The recordings the form's screen test reads, decoded by the app's own models. */
    @Test fun theGenerateRecordingsDecode() = kotlinx.coroutines.runBlocking {
        val client = com.netlet.marketplace.net.TrpcClient("https://netlet.net", com.netlet.marketplace.net.DemoTransport(ApplicationProvider.getApplicationContext<Context>().assets, "generate"))
        assertEquals(true, client.call(com.netlet.marketplace.net.AIApi.available).catalog)
        assertEquals(true, client.call(com.netlet.marketplace.net.PortalApi.arabicDraftAvailable))
        assertEquals("draft", client.call(com.netlet.marketplace.net.PortalApi.draftArabicTitle, com.netlet.marketplace.net.PortalApi.ArabicTitleAsk(2, "Brass lamp")).kind)
        val session = client.call(com.netlet.marketplace.net.AIApi.catalogSession, com.netlet.marketplace.net.AIApi.CatalogScope(2))
        assertEquals("https://ai.netlet.test", session.url)
    }

    @Test fun aRefusalIsSaidInTheSellersWords() {
        assertEquals("admin.genErrorBusy", GeneratedListing.messageFor("rate_limited"))
        assertEquals("admin.genErrorTooLarge", GeneratedListing.messageFor("too_large"))
        assertEquals("admin.genErrorRefused", GeneratedListing.messageFor("model_refused"))
        assertEquals("admin.genErrorFailed", GeneratedListing.messageFor("not_configured"))
    }
}
