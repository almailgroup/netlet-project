package com.netlet.marketplace.model

import com.netlet.marketplace.core.Department
import com.netlet.marketplace.core.Language
import kotlinx.serialization.Serializable

/**
 * One row a department expects (`AttributeField` in `attributeSchema.ts`, the
 * iPhone's `ListingRules.Field`): the key a shopper compares on, its label in
 * both languages, the unit that belongs to the field rather than the value,
 * and the answers to choose from where there are few.
 */
@Serializable
data class SpecField(
    val key: String,
    val label: String,
    val labelAr: String = label,
    val unit: String? = null,
    val options: List<String>? = null,
    /** The same answers in Arabic, in the same order; the English is stored. */
    val optionsAr: List<String>? = null,
    /** Other names a seller gives the same thing as a variant's option. */
    val aliases: List<String>? = null,
) {
    fun shown(language: Language) = if (language == Language.AR) labelAr else label

    /** A recorded answer in the page's language (`shownOption`): the Arabic of one of the field's own options, else as written. */
    fun shownOption(value: String, language: Language): String {
        if (language != Language.AR || options == null || optionsAr == null) return value
        val index = options.indexOfFirst { it.equals(value.trim(), ignoreCase = true) }
        return if (index in optionsAr.indices) optionsAr[index] else value
    }
}

/** A measurement's sensible range in centimetres (`MEASURE_BOUNDS`). */
@Serializable
data class MeasureBounds(val min: Double, val max: Double)

/**
 * The specification rows and the size chart's rule, the shared
 * `attributeSchema.ts` and `sizeGuide.ts` in Kotlin, over `portal.json`'s
 * `editor` block — so the editor offers exactly the rows the department asks
 * and refuses a chart the server would.
 */
object SpecRules {
    const val SPEC = "spec"

    /** The row that says a product is refurbished: its own control writes it, never the specification form. */
    fun isConditionRow(row: ProductAttribute) = row.namespace == SPEC && row.key == "condition"

    /** Whether a product is in the refurbished section (`conditionOf`). */
    fun isRefurbished(attributes: List<ProductAttribute>) = attributes.any { isConditionRow(it) && it.value == "refurbished" }

    /** The department's rows, and with a subcategory its own after them (`fieldsFor`). */
    fun fields(rules: EditorRules, department: String?, sub: String? = null): List<SpecField> {
        if (department == null) return emptyList()
        val own = rules.attributeSchema[department].orEmpty()
        val extra = sub?.let { rules.subcategorySchema[department]?.get(it) }.orEmpty().filter { field -> own.none { it.key == field.key } }
        return if (extra.isEmpty()) own else own + extra
    }

    /** The subcategory a Type answer names, in either language (`subOfType`), or null. */
    fun subOfType(department: Department?, type: String?): String? {
        val wanted = type?.trim().orEmpty()
        if (wanted.isEmpty() || department == null) return null
        return department.subcategories.firstOrNull { it.name.equals(wanted, ignoreCase = true) || it.nameAr == wanted }?.slug
    }

    /** What the seller recorded for one schema row, or "" (`valueOf`). */
    fun valueOf(attributes: List<ProductAttribute>, key: String) = attributes.firstOrNull { it.namespace == SPEC && it.key == key }?.value.orEmpty()

    /**
     * Rows that are not part of this department's schema, kept and shown
     * (`freeFormRows`): a schema that deletes merchant data on first save is
     * one nobody uses twice. The review score and the condition are left out.
     */
    fun freeFormRows(rules: EditorRules, attributes: List<ProductAttribute>, department: String?, sub: String? = null): List<ProductAttribute> {
        val known = fields(rules, department, sub).map { it.key }.toSet()
        return attributes.filter { it.namespace != "reviews" && !isConditionRow(it) && !(it.namespace == SPEC && it.key in known) }
    }

    /**
     * The schema's values written back, everything else exactly as it was
     * (`mergeAttributes`); a blank clears its row rather than storing "".
     */
    fun mergeAttributes(rules: EditorRules, attributes: List<ProductAttribute>, department: String?, values: Map<String, String>, sub: String? = null): List<ProductAttribute> {
        val rest = freeFormRows(rules, attributes, department, sub)
        val kept = attributes.filter { it.namespace == "reviews" || isConditionRow(it) }
        val filled = fields(rules, department, sub).mapNotNull { field ->
            val value = values[field.key].orEmpty().trim()
            if (value.isEmpty()) null else ProductAttribute(SPEC, field.key, field.label, value)
        }
        return kept + filled + rest
    }

    /** The vehicle a declared size needs (`vehicle.ts`). */
    fun vehicleFor(rules: EditorRules, sizeClass: String?): String? = sizeClass?.let { rules.vehicleByClass[it] }

    /**
     * What is wrong with a chart, or null when it can be saved
     * (`chartProblem`): every size gives a range for every measure it declares,
     * each inside that measure's bounds and low to high, sizes unique and short.
     */
    fun chartProblem(rules: EditorRules, chart: SizeChart): String? {
        if (chart.measures.isEmpty() || chart.measures.toSet().size != chart.measures.size || !chart.measures.all { it in rules.measures }) return "sizeGuide.noMeasures"
        if (chart.rows.isEmpty()) return "sizeGuide.noRows"
        if (chart.rows.size > rules.maxSizes) return "sizeGuide.tooManyRows"
        val seen = mutableSetOf<String>()
        for (row in chart.rows) {
            val size = row.size.trim()
            if (size.isEmpty() || size.length > rules.maxSizeLabel) return "sizeGuide.badSize"
            if (!seen.add(size.lowercase())) return "sizeGuide.duplicateSize"
            for (measure in chart.measures) {
                val pair = row.ranges[measure]?.takeIf { it.size == 2 } ?: return "sizeGuide.missingRange"
                val (low, high) = pair[0] to pair[1]
                val bounds = rules.measureBounds[measure] ?: MeasureBounds(0.0, Double.MAX_VALUE)
                if (!low.isFinite() || !high.isFinite() || low > high || low < bounds.min || high > bounds.max) return "sizeGuide.badRange"
            }
        }
        return null
    }

    /** A range as a box shows it: no ".0" on a whole number. */
    fun rangeText(value: Double): String = if (value == Math.floor(value) && value.isFinite()) value.toLong().toString() else value.toString()
}
