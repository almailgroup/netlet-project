package com.netlet.marketplace.model

import com.netlet.marketplace.core.ContactFilter
import com.netlet.marketplace.core.Language
import java.text.Normalizer
import java.time.LocalDate
import kotlinx.serialization.Serializable

/** When an occasion's shopping is on: a month and a day each way, by the Gregorian or the Umm al-Qura calendar; `to` before `from` wraps the year's end. */
@Serializable
data class OccasionWindow(val calendar: String = "gregorian", val from: List<Int> = emptyList(), val to: List<Int> = emptyList())

/**
 * One of the calendar's own occasions (`occasions.json`, `Shared/commerce/occasions.ts`):
 * its address, its name's key, the words a store tags a product with for it,
 * and when its shopping is on.
 */
@Serializable
data class CalendarOccasion(val slug: String, val label: String, val tags: List<String> = emptyList(), val window: OccasionWindow? = null) {
    /** Every folded word that puts a product on it; its address counts too. */
    val keys: Set<String> get() = (listOf(slug) + tags).map(OccasionRules::fold).filter { it.isNotEmpty() }.toSet()

    fun matches(productTags: List<String>): Boolean = keys.let { own -> productTags.any { OccasionRules.fold(it) in own } }

    /** Whether its shopping is on at this moment, on Kuwait's day (`isOccasionOn`). */
    fun isOn(at: java.time.Instant): Boolean {
        val window = window ?: return false
        if (window.from.size != 2 || window.to.size != 2) return false
        val (month, day) = OccasionCalendar.monthDay(at, hijri = window.calendar == "hijri") ?: return false
        return OccasionCalendar.inWindow(month, day, window.from, window.to)
    }
}

/** The day an occasion is read on: Kuwait's, by either calendar. */
object OccasionCalendar {
    private val KUWAIT = java.time.ZoneId.of("Asia/Kuwait")

    /** A month and a day on Kuwait's date, Gregorian or Umm al-Qura (Java's Hijrah calendar is Umm al-Qura). */
    fun monthDay(at: java.time.Instant, hijri: Boolean): Pair<Int, Int>? = runCatching {
        val day = at.atZone(KUWAIT).toLocalDate()
        if (!hijri) day.monthValue to day.dayOfMonth
        else java.time.chrono.HijrahDate.from(day).let {
            it.get(java.time.temporal.ChronoField.MONTH_OF_YEAR) to it.get(java.time.temporal.ChronoField.DAY_OF_MONTH)
        }
    }.getOrNull()

    /** Whether a month and day fall inside a window, which may wrap the year's end (`inWindow`). */
    fun inWindow(month: Int, day: Int, from: List<Int>, to: List<Int>): Boolean {
        val here = month * 100 + day
        val start = from[0] * 100 + from[1]
        val end = to[0] * 100 + to[1]
        return if (start <= end) here in start..end else here >= start || here <= end
    }
}

/** One of NetLet's own occasions as the shop shows it (`CuratedOccasion`). */
@Serializable
data class CuratedOccasion(
    val slug: String,
    val title: String = "",
    val titleAr: String = "",
    /** One of NetLet's own uploads, 3:1, as a `/media` path. */
    val imageUrl: String? = null,
    val includeTagged: Boolean = true,
) {
    fun name(language: Language): String = if (language == Language.AR && titleAr.isNotBlank()) titleAr else title

    /** The folded words that put a store's product on it: its address, both its names, and the calendar's own words when it took one over. */
    fun keys(calendar: List<CalendarOccasion>): Set<String> =
        calendar.firstOrNull { it.slug == slug }?.keys.orEmpty() + listOf(slug, title, titleAr).map(OccasionRules::fold).filter { it.isNotEmpty() }

    /** What it shows (`curatedProducts`): what was chosen, in its order, then — where it takes them — what the stores tagged, each once. */
    fun products(chosen: List<Product>, catalogue: List<Product>, calendar: List<CalendarOccasion>): List<Product> {
        val seen = mutableSetOf<String>()
        val out = chosen.filter { seen.add(it.id) }.toMutableList()
        if (!includeTagged) return out
        val keys = keys(calendar)
        for (product in catalogue) if (product.id !in seen && product.tags.any { OccasionRules.fold(it) in keys }) { seen += product.id; out += product }
        return out
    }
}

/** One of NetLet's occasions running today, its own fields beside the products chosen for it (`occasions.live`). */
@Serializable
data class LiveOccasionEntry(
    val slug: String,
    val title: String = "",
    val titleAr: String = "",
    val imageUrl: String? = null,
    val includeTagged: Boolean = true,
    val products: List<Product> = emptyList(),
) {
    val occasion: CuratedOccasion get() = CuratedOccasion(slug, title, titleAr, imageUrl, includeTagged)
}

/** NetLet's occasions running today and the calendar's it took over or switched off; not ready while the server has no occasions table. */
@Serializable
data class LiveOccasions(
    val ready: Boolean = false,
    val occasions: List<LiveOccasionEntry> = emptyList(),
    val replaced: List<String> = emptyList(),
    /** What the stores tagged for the occasions whose shopping is on, looked for over everything on sale. */
    val tagged: List<Product> = emptyList(),
) {
    companion object { val EMPTY = LiveOccasions() }
}

/** One occasion's page (`occasions.bySlug`): NetLet's published occasion at that address with what it chose, or none — and whether it is a calendar occasion switched off, whose page shows nothing. */
@Serializable
data class OccasionPage(val occasion: CuratedOccasion? = null, val hidden: Boolean = false, val products: List<Product> = emptyList())

/** Where one of NetLet's occasions stands today (`OccasionSeason`): "on", "upcoming", "ended" or "outOfSeason". */
@Serializable
data class OccasionSeason(val state: String, val daysLeft: Int? = null, val days: Int? = null)

/** One of NetLet's occasions as the desk lists it (`AdminOccasion`). */
@Serializable
data class AdminOccasion(
    val id: Int,
    val slug: String,
    val title: String,
    val titleAr: String = "",
    val imageUrl: String? = null,
    val startsOn: String? = null,
    val endsOn: String? = null,
    val includeTagged: Boolean = true,
    /** "draft", "published" or "hidden". */
    val status: String,
    /** Its address is one of the calendar's, which it takes over once published. */
    val calendar: Boolean = false,
    val season: OccasionSeason = OccasionSeason("outOfSeason"),
    /** Products chosen for it, and of those how many the shop shows today. */
    val chosen: Int = 0,
    val live: Int = 0,
    /** Products the stores tagged for it that the shop shows, beyond the chosen. */
    val tagged: Int = 0,
) {
    fun name(language: Language): String = if (language == Language.AR && titleAr.isNotBlank()) titleAr else title

    /** What the home page has to draw from: the chosen it shows, and the tagged when they follow. */
    val has: Int get() = live + if (includeTagged) tagged else 0
}

/** One of the calendar's own occasions, with NetLet's row over it if it has one (`CalendarEntry`). */
@Serializable
data class OccasionCalendarEntry(val slug: String, val on: Boolean = false, val tagged: Int = 0, val row: Row? = null) {
    @Serializable data class Row(val id: Int, val status: String)
}

/** The desk (`occasions.list`): NetLet's own, and the calendar's ten. False `ready` until migration 0081 is pasted. */
@Serializable
data class OccasionDesk(
    val ready: Boolean = false,
    val rows: List<AdminOccasion> = emptyList(),
    val calendar: List<OccasionCalendarEntry> = emptyList(),
)

/** A product chosen for an occasion, as the editor lists it. */
@Serializable
data class OccasionProduct(
    val id: Int,
    val title: String,
    val titleAr: String? = null,
    val vendorName: String? = null,
    val imageUrl: String? = null,
    /** Whether the shop shows it today. */
    val live: Boolean = false,
) {
    fun name(language: Language): String = if (language == Language.AR && !titleAr.isNullOrBlank()) titleAr else title
}

/**
 * One of NetLet's occasions with the products chosen for it (`OccasionDetail`):
 * the server sends the occasion's own fields beside its products, in one object.
 */
@Serializable
data class OccasionDetail(
    val id: Int,
    val slug: String,
    val title: String,
    val titleAr: String = "",
    val imageUrl: String? = null,
    val startsOn: String? = null,
    val endsOn: String? = null,
    val includeTagged: Boolean = true,
    val status: String,
    val calendar: Boolean = false,
    val season: OccasionSeason = OccasionSeason("outOfSeason"),
    val chosen: Int = 0,
    val live: Int = 0,
    val tagged: Int = 0,
    val products: List<OccasionProduct> = emptyList(),
) {
    val draft: OccasionDraft get() = OccasionDraft(slug, title, titleAr, imageUrl, startsOn, endsOn, includeTagged, products.map { it.id })
}

/** What an administrator writes (`OccasionContent`), and the products chosen in order. */
data class OccasionDraft(
    val slug: String = "",
    val title: String = "",
    val titleAr: String = "",
    val imageUrl: String? = null,
    val startsOn: String? = null,
    val endsOn: String? = null,
    val includeTagged: Boolean = true,
    val productIds: List<Int> = emptyList(),
)

/**
 * `Shared/commerce/occasionDesk.ts` in Kotlin: what is wrong with an occasion
 * as written, by the box it is wrong in, so the editor says it under the box
 * before the server would refuse it. Tested on the TypeScript's own cases.
 */
object OccasionRules {
    enum class Field { TITLE, TITLE_AR, SLUG, IMAGE_URL, STARTS_ON, ENDS_ON }

    /** The occasions desk's limits (`portal.json`'s `occasions`). */
    data class Limits(val titleMax: Int = 80, val slugMax: Int = 40, val maxProducts: Int = 60, val maxDays: Int = 366)

    /** The most occasions the home page draws at once (`MAX_OCCASIONS`). */
    const val MOST = 2

    private val UPLOADED = Regex("^/media/[A-Za-z0-9_-]{16,64}\\.(?:webp|jpg)$")

    /** Lower-case letters, digits and single hyphens (`isOccasionSlug`). */
    fun isSlug(value: String, limits: Limits = Limits()): Boolean =
        value.isNotEmpty() && value.length <= limits.slugMax && value.split("-").all { part -> part.isNotEmpty() && part.all { it in 'a'..'z' || it in '0'..'9' } }

    /** The address a name would have (`occasionSlug`): "White Friday 2026" → `white-friday-2026`. */
    fun slug(title: String, limits: Limits = Limits()): String {
        val out = StringBuilder()
        var gap = false
        for (char in title.lowercase()) {
            if (char in 'a'..'z' || char in '0'..'9') {
                if (gap && out.isNotEmpty()) out.append('-')
                out.append(char)
                gap = false
            } else gap = true
        }
        return out.toString().take(limits.slugMax).trimEnd('-').ifEmpty { "occasion" }
    }

    /** A `yyyy-mm-dd` day as a count of days, or null when it is not a real day. */
    fun dayNumber(day: String?): Long? {
        if (day == null || !Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(day)) return null
        return runCatching { LocalDate.parse(day).toEpochDay() }.getOrNull()
    }

    /** `occasionProblems`: the first thing wrong in each box, as a dictionary key. */
    fun problems(draft: OccasionDraft, calendar: List<CalendarOccasion>, limits: Limits = Limits()): Map<Field, String> {
        val problems = linkedMapOf<Field, String>()
        val title = draft.title.trim()
        val titleAr = draft.titleAr.trim()
        when {
            title.isEmpty() -> problems[Field.TITLE] = "occasions.needTitle"
            title.length > limits.titleMax -> problems[Field.TITLE] = "occasions.titleTooLong"
            ContactFilter.findings(title).isNotEmpty() -> problems[Field.TITLE] = "occasions.contactDetails"
        }
        when {
            titleAr.isEmpty() -> problems[Field.TITLE_AR] = "occasions.needTitleAr"
            titleAr.length > limits.titleMax -> problems[Field.TITLE_AR] = "occasions.titleTooLong"
            ContactFilter.findings(titleAr).isNotEmpty() -> problems[Field.TITLE_AR] = "occasions.contactDetails"
        }
        if (!isSlug(draft.slug, limits)) problems[Field.SLUG] = "occasions.badSlug"
        if (draft.imageUrl != null && !UPLOADED.matches(draft.imageUrl)) problems[Field.IMAGE_URL] = "occasions.badPicture"

        val hasStart = !draft.startsOn.isNullOrEmpty()
        val hasEnd = !draft.endsOn.isNullOrEmpty()
        if (!hasStart && !hasEnd) {
            if (calendar.none { it.slug == draft.slug }) problems[Field.STARTS_ON] = "occasions.needDates"
            return problems
        }
        val from = dayNumber(draft.startsOn)
        val to = dayNumber(draft.endsOn)
        if (!hasStart) problems[Field.STARTS_ON] = "occasions.needBothDates" else if (from == null) problems[Field.STARTS_ON] = "occasions.badDate"
        if (!hasEnd) problems[Field.ENDS_ON] = "occasions.needBothDates" else if (to == null) problems[Field.ENDS_ON] = "occasions.badDate"
        if (from != null && to != null) {
            if (to < from) problems[Field.ENDS_ON] = "occasions.endsBeforeStart"
            else if (to - from + 1 > limits.maxDays) problems[Field.ENDS_ON] = "occasions.tooLong"
        }
        return problems
    }

    /** The first problem in the form's own order. */
    fun first(problems: Map<Field, String>): Pair<Field, String>? = Field.entries.firstNotNullOfOrNull { field -> problems[field]?.let { field to it } }

    /** The status's name and pill tone on the desk. */
    fun statusKey(status: String): String = when (status) {
        "published" -> "occasions.status.published"
        "hidden" -> "occasions.status.hidden"
        else -> "occasions.status.draft"
    }

    fun statusTone(status: String): String = when (status) {
        "published" -> "good"
        "hidden" -> "warning"
        else -> "neutral"
    }

    /** `foldTag`: a word as tags are compared, whatever its case, marks or spelling of alif. */
    fun fold(tag: String): String = Normalizer.normalize(tag, Normalizer.Form.NFC)
        .lowercase()
        .replace(Regex("[ً-ْـ]"), "")
        .replace(Regex("[أإآ]"), "ا")
        .replace("ة", "ه")
        .replace("ى", "ي")
        .replace(Regex("[^\\p{L}\\p{N}]+"), "")

    /** The words a store can tag a product with for it, each said once however it is spelled. */
    fun tagWords(draft: OccasionDraft, calendar: List<CalendarOccasion>): List<String> {
        val all = listOf(draft.title, draft.titleAr) + calendar.firstOrNull { it.slug == draft.slug }?.tags.orEmpty()
        val seen = mutableSetOf<String>()
        return all.map(String::trim).filter { word -> fold(word).let { it.isNotEmpty() && seen.add(it) } }
    }
}
