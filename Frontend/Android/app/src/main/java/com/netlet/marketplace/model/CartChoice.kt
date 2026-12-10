package com.netlet.marketplace.model

import kotlinx.serialization.Serializable

/**
 * Which lines of the bag a checkout takes — `Shared/commerce/cartChoice.ts`
 * in Kotlin, as the iPhone's `CartChoice` is, on the same cases. The device
 * keeps what is *not* chosen (the skip list), so a line added later is chosen
 * without anybody choosing it, and a set is chosen or left out whole. The cart
 * draws no circles: only Buy now ever leaves a line out, for the checkout it
 * opens (`only`), and opening the cart chooses everything again.
 */
object CartChoice {
    data class Line(val lineId: String, val bundleId: String? = null)

    /** `MAX_SKIPPED_LINES`: the server takes no more. */
    const val MAX_SKIPPED = 100

    fun lines(items: List<CartItem>): List<Line> = items.map { Line(it.lineId, it.bundleId) }

    private fun inSets(line: Line, sets: Set<String>): Boolean = line.bundleId?.let { it in sets } ?: false

    /** Every line left out, a set member taking its whole set with it. */
    fun skipped(lines: List<Line>, skip: List<String>): Set<String> {
        val asked = skip.toSet()
        val sets = lines.filter { it.lineId in asked }.mapNotNull { it.bundleId }.toSet()
        return lines.filter { it.lineId in asked || inSets(it, sets) }.map { it.lineId }.toSet()
    }

    fun chosenIds(lines: List<Line>, skip: List<String>): List<String> {
        val out = skipped(lines, skip)
        return lines.map { it.lineId }.filterNot { it in out }
    }

    /** The skip list less any id the bag no longer has, a set kept whole. */
    fun prune(lines: List<Line>, skip: List<String>): List<String> {
        val out = skipped(lines, skip)
        return lines.map { it.lineId }.filter { it in out }
    }

    fun choose(lines: List<Line>, skip: List<String>, lineIds: List<String>, chosen: Boolean): List<String> {
        val pressed = lineIds.toSet()
        val sets = lines.filter { it.lineId in pressed }.mapNotNull { it.bundleId }.toSet()
        val touched = lines.filter { it.lineId in pressed || inSets(it, sets) }.map { it.lineId }.toSet()
        val before = skipped(lines, skip)
        return lines.map { it.lineId }.filter { if (it in touched) !chosen else it in before }
    }

    /** Only these lines chosen, everything else left out: Buy now's choice. */
    fun only(lines: List<Line>, lineIds: List<String>): List<String> {
        val wanted = lineIds.toSet()
        val sets = lines.filter { it.lineId in wanted }.mapNotNull { it.bundleId }.toSet()
        val kept = lines.filter { it.lineId in wanted || inSets(it, sets) }.map { it.lineId }.toSet()
        return lines.map { it.lineId }.filterNot { it in kept }
    }

    @Serializable
    data class MergedLine(val from: String, val to: String)

    /**
     * The skip list after a guest's bag joined the account's (`skipAfterMerge`):
     * a guest line chosen stays chosen, one left out stays out, and a line the
     * account had alone stays out of a checkout in progress, or of one Buy now
     * had narrowed.
     */
    fun afterMerge(lines: List<MergedLine>, all: List<String>, guestSkip: List<String>, atCheckout: Boolean): List<String> {
        val left = guestSkip.toSet()
        val chosen = lines.filterNot { it.from in left }.map { it.to }.toSet()
        val out = lines.filter { it.from in left }.map { it.to }.toSet()
        val aside = atCheckout || out.isNotEmpty()
        return all.filter { it !in chosen && (it in out || aside) }.take(MAX_SKIPPED)
    }

    enum class State { ALL, NONE, SOME }

    fun state(lines: List<Line>, skip: List<String>, of: List<String>? = null): State {
        val among = of?.let { ids -> lines.filter { it.lineId in ids } } ?: lines
        if (among.isEmpty()) return State.NONE
        val out = skipped(lines, skip)
        val left = among.count { it.lineId in out }
        return when (left) {
            0 -> State.ALL
            among.size -> State.NONE
            else -> State.SOME
        }
    }
}
