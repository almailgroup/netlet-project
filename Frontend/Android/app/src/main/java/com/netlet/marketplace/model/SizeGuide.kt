package com.netlet.marketplace.model

import kotlinx.serialization.Serializable
import java.time.Instant

/**
 * A seller's size chart (`Shared/commerce/sizeGuide.ts`, the iPhone's
 * `SizeChart`): a range in centimetres per measurement per size, smallest
 * first. The server sends a chart only once `chartProblem` passes it.
 */
@Serializable
data class SizeChart(
    /** The variant option the sizes are values of, e.g. "Size". */
    val axis: String,
    val measures: List<String> = emptyList(),
    val rows: List<Row> = emptyList(),
) {
    @Serializable
    data class Row(val size: String, val ranges: Map<String, List<Double>> = emptyMap()) {
        fun range(measure: String): ClosedFloatingPointRange<Double>? =
            ranges[measure]?.takeIf { it.size == 2 }?.let { it[0]..it[1] }
    }

    /**
     * The chart's size a variant title names, matched whole and without case
     * (`sizeOnChart`): "Navy / xl" is XL, "Large" is nothing on a chart in letters.
     */
    fun sizeNamed(variantTitle: String?): String? {
        if (variantTitle == null) return null
        val whole = variantTitle.trim().lowercase()
        val parts = variantTitle.split(Regex("\\s*[/,|·-]\\s*|\\s+")).map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        return (rows.firstOrNull { it.size.lowercase() == whole } ?: rows.firstOrNull { it.size.lowercase() in parts })?.size
    }
}

/**
 * Which size fits, worked out on the phone (`recommendSize`): nothing about
 * anybody's body is sent anywhere. Every measurement inside a size's ranges is
 * a fit; otherwise most held, then nearest, then the larger size — a little
 * loose is worn, a little tight goes back.
 */
sealed class SizeAnswer {
    data class Comparison(val measure: String, val value: Double, val low: Double, val high: Double, val verdict: Verdict)
    enum class Verdict { WITHIN, BELOW, ABOVE }

    data class Fits(val fitting: String, val comparisons: List<Comparison>) : SizeAnswer()
    data class Closest(val nearest: String, val comparisons: List<Comparison>) : SizeAnswer()
    data object BelowChart : SizeAnswer()
    data object AboveChart : SizeAnswer()
    data object NothingToCompare : SizeAnswer()

    /** The size answered, when one is. */
    val size: String? get() = when (this) {
        is Fits -> fitting
        is Closest -> nearest
        else -> null
    }

    companion object {
        fun recommend(chart: SizeChart, measurements: Map<String, Double>): SizeAnswer {
            val given = chart.measures.filter { measure -> measurements[measure]?.let { it.isFinite() && it > 0 } == true }
            if (given.isEmpty() || chart.rows.isEmpty()) return NothingToCompare
            class Scored(val row: SizeChart.Row, val index: Int, val comparisons: List<Comparison>) {
                /** How far outside its ranges this size is, in centimetres, summed. */
                val distance = comparisons.sumOf {
                    when (it.verdict) {
                        Verdict.BELOW -> it.low - it.value
                        Verdict.ABOVE -> it.value - it.high
                        Verdict.WITHIN -> 0.0
                    }
                }
                val within = comparisons.count { it.verdict == Verdict.WITHIN }
            }
            val scored = chart.rows.mapIndexed { index, row ->
                Scored(row, index, given.mapNotNull { measure ->
                    val range = row.range(measure) ?: return@mapNotNull null
                    val value = measurements.getValue(measure)
                    val verdict = when {
                        value < range.start -> Verdict.BELOW
                        value > range.endInclusive -> Verdict.ABOVE
                        else -> Verdict.WITHIN
                    }
                    Comparison(measure, value, range.start, range.endInclusive, verdict)
                })
            }
            scored.firstOrNull { it.within == given.size }?.let { return Fits(it.row.size, it.comparisons) }
            // Smaller than the smallest size, or larger than the largest, on every measurement.
            if (scored.first().comparisons.all { it.verdict == Verdict.BELOW }) return BelowChart
            if (scored.last().comparisons.all { it.verdict == Verdict.ABOVE }) return AboveChart
            val best = scored.sortedWith(
                compareByDescending<Scored> { it.within }.thenBy { it.distance }.thenByDescending { it.index },
            ).first()
            return Closest(best.row.size, best.comparisons)
        }
    }
}

/** How a product's returned sizes lean (`returns.fit`, `fitTendency`). */
@Serializable
data class FitFeedback(val tooSmall: Int = 0, val tooLarge: Int = 0) {
    enum class Tendency { RUNS_SMALL, RUNS_LARGE }

    /** Said only once [MIN_RETURNS] size returns agree by [SHARE]: two are an anecdote, a split vote no tendency. */
    val tendency: Tendency? get() {
        val total = tooSmall + tooLarge
        if (total < MIN_RETURNS) return null
        if (tooSmall.toDouble() / total >= SHARE) return Tendency.RUNS_SMALL
        if (tooLarge.toDouble() / total >= SHARE) return Tendency.RUNS_LARGE
        return null
    }

    /**
     * The next size for somebody near the edge of theirs, beside the chart's
     * answer and never instead of it (`adviseForFit`).
     */
    fun advice(chart: SizeChart, answer: SizeAnswer): String? = advise(chart, answer, tendency)

    companion object {
        const val MIN_RETURNS = 3
        const val SHARE = 0.6

        fun advise(chart: SizeChart, answer: SizeAnswer, tendency: Tendency?): String? {
            if (tendency == null) return null
            val size = answer.size ?: return null
            val index = chart.rows.indexOfFirst { it.size == size }
            val next = chart.rows.getOrNull(index + if (tendency == Tendency.RUNS_SMALL) 1 else -1)
            if (index < 0 || next == null) return null
            val leaning = when (answer) {
                is SizeAnswer.Closest -> true
                is SizeAnswer.Fits -> answer.comparisons.any { entry ->
                    val middle = (entry.low + entry.high) / 2
                    if (tendency == Tendency.RUNS_SMALL) entry.value >= middle else entry.value <= middle
                }
                else -> false
            }
            return if (leaning) next.size else null
        }
    }
}

/**
 * One of the shopper's own past lines in a product's department
 * (`returns.mySizes`): the variant's title as frozen on the order line, and
 * whether it was kept or sent back as too small or too large.
 */
@Serializable
data class PastSizeLine(val variantTitle: String? = null, val outcome: String, val at: String)

/** The size a shopper's own purchases suggest, and the counts behind it (`sizeFromPurchases`). */
data class PurchaseSuggestion(val size: String, val kept: Int, val tooSmall: Int, val tooLarge: Int) {
    companion object {
        /**
         * Each past line votes: one kept for its own size, one too small for the
         * next size up, one too large for the next size down; a size the chart
         * lacks casts none. Most votes wins, a tie going to the most recent.
         */
        fun from(chart: SizeChart, past: List<PastSizeLine>): PurchaseSuggestion? {
            class Tally(var count: Int = 0, var latest: Long = Long.MIN_VALUE, var kept: Int = 0, var tooSmall: Int = 0, var tooLarge: Int = 0)
            val votes = LinkedHashMap<String, Tally>()
            for (line in past) {
                val size = chart.sizeNamed(line.variantTitle) ?: continue
                val index = chart.rows.indexOfFirst { it.size == size }
                val targetIndex = when (line.outcome) {
                    "kept" -> index
                    "tooSmall" -> index + 1
                    else -> index - 1
                }
                val target = chart.rows.getOrNull(targetIndex)?.size ?: continue
                val tally = votes.getOrPut(target) { Tally() }
                tally.count += 1
                tally.latest = maxOf(tally.latest, instantOf(line.at))
                when (line.outcome) {
                    "kept" -> tally.kept += 1
                    "tooSmall" -> tally.tooSmall += 1
                    else -> tally.tooLarge += 1
                }
            }
            var best: Map.Entry<String, Tally>? = null
            for (entry in votes) {
                val current = best
                if (current == null || entry.value.count > current.value.count ||
                    (entry.value.count == current.value.count && entry.value.latest > current.value.latest)
                ) best = entry
            }
            return best?.let { PurchaseSuggestion(it.key, it.value.kept, it.value.tooSmall, it.value.tooLarge) }
        }

        /** A day or an instant, as the server writes `at`; one it cannot read counts as the oldest. */
        private fun instantOf(at: String): Long = runCatching { Instant.parse(at).toEpochMilli() }
            .recoverCatching { java.time.LocalDate.parse(at).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli() }
            .getOrDefault(0L)
    }
}

/** The dictionary key for a measurement's name. */
fun measureLabelKey(measure: String): String = when (measure) {
    "chest" -> "sizeGuide.chest"
    "waist" -> "sizeGuide.waist"
    "hips" -> "sizeGuide.hips"
    "inseam" -> "sizeGuide.inseam"
    "footLength" -> "sizeGuide.footLength"
    else -> "sizeGuide.height"
}

/** A centimetre figure as the chart writes it: whole without a decimal, else to one place. */
fun measureNumber(value: Double): String =
    if (value == Math.rint(value)) value.toLong().toString() else String.format(java.util.Locale.ROOT, "%.1f", value)
