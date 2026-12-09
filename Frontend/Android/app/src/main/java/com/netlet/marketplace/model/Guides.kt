package com.netlet.marketplace.model

import com.netlet.marketplace.core.ContactFilter
import kotlinx.serialization.Serializable

/** One step of a guide: its words in both languages and its picture, one of NetLet's own uploads. */
@Serializable
data class GuideStep(
    val title: String = "",
    val titleAr: String = "",
    val body: String = "",
    val bodyAr: String = "",
    val imageUrl: String? = null,
) {
    val hasWords: Boolean get() = (title + titleAr + body + bodyAr).isNotEmpty() || imageUrl != null
}

/** A guide as NetLet's desk edits it — the shape `guides.save` takes and every guide procedure answers with (`GuideContent`). */
@Serializable
data class GuideContent(
    /** "shopper" or "seller". */
    val audience: String = "shopper",
    val title: String = "",
    val titleAr: String = "",
    val summary: String = "",
    val summaryAr: String = "",
    val steps: List<GuideStep> = listOf(GuideStep()),
) {
    /** Whether a model's draft would replace anything typed. */
    val hasWords: Boolean get() = (title + titleAr + summary + summaryAr).isNotEmpty() || steps.any { it.hasWords }
}

/** A saved guide (`guides.get`, `guides.list`'s rows): its content beside its address and state, in one object. */
@Serializable
data class AdminGuide(
    val id: Int,
    val slug: String,
    /** "draft" or "published". */
    val status: String,
    val audience: String = "shopper",
    val title: String = "",
    val titleAr: String = "",
    val summary: String = "",
    val summaryAr: String = "",
    val steps: List<GuideStep> = emptyList(),
    val updatedAt: String? = null,
) {
    val content: GuideContent get() = GuideContent(audience, title, titleAr, summary, summaryAr, steps)
}

@Serializable
data class AdminGuidePage(val rows: List<AdminGuide> = emptyList(), val total: Int = 0, val page: Int = 1, val pageSize: Int = 20)

/**
 * `Shared/commerce/guides.ts` in Kotlin: what stops a guide being published
 * (`guideProblems`), as message keys, so the desk says it before the server
 * refuses. Tested on the TypeScript's own cases.
 */
object GuideRules {
    /** The guide editor's lengths (`portal.json`'s `guides`). */
    data class Limits(
        val titleMax: Int = 140,
        val summaryMax: Int = 400,
        val stepTitleMax: Int = 120,
        val stepBodyMax: Int = 1000,
        val maxSteps: Int = 10,
        val topicMax: Int = 200,
    )

    private val UPLOADED = Regex("^/media/[A-Za-z0-9_-]{16,64}\\.(?:webp|jpg)$")

    fun problems(guide: GuideContent): List<String> {
        val problems = mutableListOf<String>()
        if (guide.title.isBlank() || guide.titleAr.isBlank()) problems += "guides.needTitle"
        if (guide.steps.isEmpty()) problems += "guides.needSteps"
        if (guide.steps.any { it.title.isBlank() || it.titleAr.isBlank() || it.body.isBlank() || it.bodyAr.isBlank() }) problems += "guides.stepIncomplete"
        if (guide.steps.any { !acceptableImage(it.imageUrl) }) problems += "guides.badPicture"
        val words = listOf(guide.title, guide.titleAr, guide.summary, guide.summaryAr) + guide.steps.flatMap { listOf(it.title, it.titleAr, it.body, it.bodyAr) }
        if (words.any { ContactFilter.findings(it).isNotEmpty() }) problems += "guides.contactDetails"
        return problems
    }

    /** Only NetLet's own uploads (`acceptableGuideImage`). */
    fun acceptableImage(value: String?): Boolean = value == null || UPLOADED.matches(value)

    /** The title in the page's language, then the other, or nothing. */
    fun title(title: String, titleAr: String, arabic: Boolean): String? {
        val first = if (arabic) titleAr else title
        return first.ifEmpty { listOf(title, titleAr).firstOrNull { it.isNotEmpty() } }
    }
}
