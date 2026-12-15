package com.netlet.marketplace.model

import kotlinx.serialization.Serializable

/**
 * A store's commission proposal (`commission.list`, 3.3.2): a percentage or a
 * fixed amount per sale, for the whole store or one product, with what it is
 * charged now and NetLet's answer once there is one.
 */
@Serializable
data class CommissionProposal(
    val id: Int,
    val vendorId: Int,
    val vendorName: String,
    val productId: Int? = null,
    val productTitle: String? = null,
    val percent: String? = null,
    val fixed: String? = null,
    val reason: String? = null,
    /** pending, accepted, declined or withdrawn. */
    val status: String = "pending",
    val decisionNote: String? = null,
    val decidedAt: String? = null,
    val createdAt: String,
    val current: Figure = Figure(),
) {
    @Serializable data class Figure(val percent: String? = null, val fixed: String? = null)
}

@Serializable
data class CommissionProposalPage(val rows: List<CommissionProposal>, val total: Int, val page: Int, val pageSize: Int)

/** A store's rate on the commission desk: its rate and nothing else about it. */
@Serializable
data class CommissionStore(
    val id: Int,
    val name: String,
    val nameAr: String? = null,
    val status: String = "approved",
    val commissionPercent: String = "0",
    val commissionFixed: String? = null,
)

@Serializable
data class CommissionStorePage(val rows: List<CommissionStore>, val total: Int, val page: Int, val pageSize: Int)

/** The desk's words and the server's rules for a rate (`percentSchema`, `moneySchema`). */
object CommissionWords {
    /** `MAX_DECISION_NOTE` in `Shared/inventory/commissionProposals.ts`. */
    const val MAX_DECISION_NOTE = 400

    fun status(status: String) = when (status) {
        "accepted" -> "commission.statusAccepted"
        "declined" -> "commission.statusDeclined"
        "withdrawn" -> "commission.statusWithdrawn"
        else -> "commission.statusPending"
    }

    fun tone(status: String) = when (status) {
        "accepted" -> "good"
        "declined" -> "danger"
        "withdrawn" -> "neutral"
        else -> "warning"
    }

    /** "8.00" said as 8, "7.50" as 7.5: a rate written the way a person writes it. */
    fun trimmedNumber(text: String): String {
        val value = text.toDoubleOrNull() ?: return text
        return if (value == Math.rint(value)) value.toLong().toString() else value.toString()
    }

    /** A percentage up to 100 with at most two decimals (empty is none), an Arabic keyboard's digits read as digits. */
    fun percentProblem(typed: String): String? {
        val text = UploadPlan.figure(typed.trim())
        if (text.isEmpty()) return null
        if (!PERCENT.matches(text) || (text.toDoubleOrNull() ?: 101.0) > 100.0) return "commission.badPercent"
        return null
    }

    /** An amount in dinars with at most three decimals, or nothing. */
    fun fixedProblem(typed: String): String? {
        val text = UploadPlan.figure(typed.trim())
        if (text.isEmpty()) return null
        return if (AMOUNT.matches(text)) null else "commission.badFixed"
    }

    private val PERCENT = Regex("^\\d{1,3}(\\.\\d{1,2})?$")
    private val AMOUNT = Regex("^\\d{1,9}(\\.\\d{1,3})?$")
}

/**
 * The product editor's money rules, the shared functions they are named after,
 * an Arabic keyboard's digits read as digits first, as the server reads Latin
 * alone.
 */
object EditorMoney {
    /** `MAX_REASON` in `Shared/inventory/commissionProposals.ts`. */
    const val MAX_REASON = 500

    private val PERCENT = Regex("^\\d{1,3}(\\.\\d{1,2})?$")
    private val MONEY = Regex("^\\d{1,9}(\\.\\d{1,3})?$")
    private val AFFILIATE = Regex("^\\d{1,2}(\\.\\d{1,2})?$")

    /** A product's own rate (`commissionPercentProblem`): empty is no rate of its own, else 0 to 100 with at most two decimals. */
    fun productPercentProblem(typed: String): String? {
        val value = UploadPlan.figure(typed.trim())
        if (value.isEmpty()) return null
        return if (PERCENT.matches(value) && (value.toDoubleOrNull() ?: 101.0) <= 100.0) null else "admin.commissionPercentInvalid"
    }

    /** A store's proposal (`proposalFigureProblem`): one figure, a percentage up to 100 or an amount in dinars. */
    fun proposalProblem(percent: String?, fixed: String?): String? {
        val p = percent?.let { UploadPlan.figure(it.trim()) }?.takeIf { it.isNotEmpty() }
        val f = fixed?.let { UploadPlan.figure(it.trim()) }?.takeIf { it.isNotEmpty() }
        if ((p == null) == (f == null)) return "commission.oneFigure"
        if (p != null && (!PERCENT.matches(p) || (p.toDoubleOrNull() ?: 101.0) > 100.0)) return "commission.badPercent"
        if (f != null && !MONEY.matches(f)) return "commission.badFixed"
        return null
    }

    /**
     * The rate a store offers a product to affiliates at (`storeAffiliateRate`):
     * above nothing, at most the ceiling, two decimals — normalised to two
     * places, or null when it is not one.
     */
    fun storeAffiliateRate(typed: String, ceiling: Double = 20.0): String? {
        val value = UploadPlan.figure(typed.trim())
        if (!AFFILIATE.matches(value)) return null
        val number = value.toDoubleOrNull() ?: return null
        if (number <= 0 || number > ceiling) return null
        return String.format(java.util.Locale.ROOT, "%.2f", number)
    }

    /** "8%" or "KWD 0.500 per sale": a commission figure as the desk and the store read it. */
    fun figureKey(percent: String?): String = if (percent != null) "commission.figurePercent" else "commission.figureFixed"
}

