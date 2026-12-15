package com.netlet.marketplace.model

import com.netlet.marketplace.net.CatalogDraft

/** A specification row on the new-product form, by the department's own key. */
data class DraftSpec(val key: String, val value: String)

/** What the new-product form holds that a model's draft can fill. */
data class ListingFill(
    val draft: ProductDraft = ProductDraft(),
    val descriptionAr: String = "",
    val categoryId: Int? = null,
    val tags: String = "",
    val specs: List<DraftSpec> = emptyList(),
)

/**
 * "Generate with AI" on the new-product form — the web's `GenerateDraft` and
 * the iPhone's `NewListingViewModel.use`, rule for rule.
 */
object GeneratedListing {
    /** The warranty a draft writes goes to the warranty box, never a row of its own. */
    const val WARRANTY = "warranty"

    /**
     * The draft put into the boxes: what it has replaces a box and what it
     * lacks leaves it alone; a department the seller had chosen stands; the
     * rows are the draft's, the warranty apart.
     */
    fun use(fill: ListingFill, generated: CatalogDraft, categories: List<PortalCategory>): ListingFill {
        val warranty = generated.attributes.firstOrNull { it.key == WARRANTY }?.value.orEmpty()
        var draft = fill.draft
        if (generated.title.en.isNotEmpty()) draft = draft.copy(title = generated.title.en)
        if (generated.title.ar.isNotEmpty()) draft = draft.copy(titleAr = generated.title.ar)
        if (generated.description.en.isNotEmpty()) draft = draft.copy(description = generated.description.en)
        if (warranty.isNotEmpty()) draft = draft.copy(warranty = warranty)
        return fill.copy(
            draft = draft,
            descriptionAr = generated.description.ar.ifEmpty { fill.descriptionAr },
            categoryId = fill.categoryId ?: categories.firstOrNull { it.slug == generated.department }?.id,
            tags = if (generated.tags.isEmpty()) fill.tags else generated.tags.joinToString(", "),
            specs = generated.attributes.filter { it.key != WARRANTY }.map { DraftSpec(it.key, it.value) },
        )
    }

    /** The rows shown and sent: only the ones the chosen department asks for. */
    fun shownSpecs(specs: List<DraftSpec>, rules: EditorRules, departmentSlug: String?): List<DraftSpec> {
        val known = SpecRules.fields(rules, departmentSlug).map { it.key }.toSet()
        return specs.filter { it.key in known }
    }

    /** What the seller is told when a draft did not come — never the gateway's code. */
    fun messageFor(code: String) = when (code) {
        "rate_limited" -> "admin.genErrorBusy"
        "too_large" -> "admin.genErrorTooLarge"
        "model_refused" -> "admin.genErrorRefused"
        else -> "admin.genErrorFailed"
    }
}
