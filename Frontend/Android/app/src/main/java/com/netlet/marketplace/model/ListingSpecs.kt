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

    companion object {
        /**
         * A value with its field's unit (`withUnit`): only a bare number takes
         * it ("12" is "12 GB"), one that already ends on it is spaced ("12GB"
         * is "12 GB"), and anything else says what it is already.
         */
        fun withUnit(value: String, unit: String?): String {
            val trimmed = value.trim()
            if (unit.isNullOrEmpty() || trimmed.isEmpty()) return trimmed
            if (trimmed.all { figure(it) || it.isWhitespace() }) return "$trimmed $unit"
            if (!trimmed.endsWith(unit, ignoreCase = true)) return trimmed
            val number = trimmed.dropLast(unit.length).trim()
            return if (number.isNotEmpty() && number.all(::figure)) "$number $unit" else trimmed
        }

        private fun figure(character: Char) = character in '0'..'9' || character in '٠'..'٩' || character == '.' || character == ','
    }
}

/**
 * One specification as a page reads it: the schema's key where the department
 * or one of its subcategories knows the row, else the seller's own name for
 * it, which is what lines up the same fact on two products.
 */
data class SpecRow(val key: String, val label: String, val value: String)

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

    /** The department's field for a key, its own or one of its subcategories' (`fieldFor`). */
    fun field(rules: EditorRules, department: String?, key: String): SpecField? {
        if (department == null) return null
        return rules.attributeSchema[department].orEmpty().firstOrNull { it.key == key }
            ?: rules.subcategorySchema[department].orEmpty().toSortedMap().values.firstNotNullOfOrNull { fields -> fields.firstOrNull { it.key == key } }
    }

    /**
     * A product's specification rows as a page reads them
     * (`specificationRows`): a row the schema knows takes its label and a
     * chosen answer in the page's language and the field's own unit
     * ("Memory: 12 GB", where the seller typed 12); anything else is shown as
     * the seller wrote it.
     */
    fun rows(reference: com.netlet.marketplace.core.Reference, product: Product, language: Language): List<SpecRow> {
        // `specsFrom` first: a grocery product names no department and its rows still follow Grocery's schema.
        val department = product.specsFrom ?: reference.departmentNamed(product.productType)?.slug
        return product.specifications.map { row ->
            val field = field(reference.editor, department, row.key)
                ?: return@map SpecRow("own:" + reference.search.fold(row.label).trim(), row.label, row.value.trim())
            SpecRow(field.key, field.shown(language), SpecField.withUnit(field.shownOption(row.value, language), field.unit))
        }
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
