package com.netlet.marketplace.model

import kotlinx.serialization.Serializable

/**
 * A seller's application as NetLet's desk reads it (`inventory.applications.list`):
 * what the applicant gave, who sent it, how many of its papers nobody has
 * decided yet, and — once decided — NetLet's last word and the store it became.
 */
@Serializable
data class PendingApplication(
    val id: Int,
    val storeName: String,
    val contactEmail: String? = null,
    val contactPhone: String? = null,
    val governorate: String? = null,
    val addressLine: String? = null,
    val licenceNumber: String? = null,
    val licenceDocUrl: String? = null,
    val identityDocUrl: String? = null,
    val payoutIban: String? = null,
    val underPlatformLicence: Boolean = false,
    val proposedCommissionPercent: String? = null,
    /** A fixed amount per sale proposed instead of a percentage (3.3.2). */
    val proposedCommissionFixed: String? = null,
    val commissionNote: String? = null,
    val agreementVersion: String? = null,
    /** draft, submitted, more_needed, approved or rejected. */
    val status: String,
    val createdAt: String,
    val applicantEmail: String? = null,
    val documentsWaiting: Int = 0,
    /** NetLet's last word to the applicant, whichever answer it was. */
    val rejectionReason: String? = null,
    val reviewedAt: String? = null,
    /** The store an approved application became. */
    val vendorId: Int? = null,
) {
    /**
     * What approving still needs, as the form's labels (`missingFromApplication`):
     * the agreement accepted to *this* version, since a term added since is
     * not something they agreed to.
     */
    fun missing(currentAgreement: String): List<String> {
        fun blank(value: String?) = value.isNullOrBlank()
        return buildList {
            if (blank(contactEmail)) add("sell.fieldEmail")
            if (blank(contactPhone)) add("sell.fieldPhone")
            if (blank(governorate)) add("sell.fieldGovernorate")
            if (blank(addressLine)) add("sell.fieldAddress")
            if (blank(payoutIban)) add("sell.fieldIban")
            if (!underPlatformLicence && blank(licenceNumber)) add("sell.fieldLicence")
            if (agreementVersion != currentAgreement) add("sell.fieldAgreement")
        }
    }
}

@Serializable
data class ApplicationPage(
    val rows: List<PendingApplication> = emptyList(),
    val total: Int = 0,
    val page: Int = 1,
    val pageSize: Int = 50,
    /** How many are in each of the desk's views over the words typed; absent from an older server. */
    val counts: Map<String, Int>? = null,
)

/**
 * The applicant's own application (`inventory.applications.mine`), the
 * iPhone's `StoreApplication`: what they gave, where it stands, and NetLet's
 * last word to them.
 */
@Serializable
data class StoreApplication(
    val id: Int,
    val storeName: String,
    val storeNameAr: String? = null,
    val contactEmail: String? = null,
    val contactPhone: String? = null,
    val governorate: String? = null,
    val addressLine: String? = null,
    val licenceNumber: String? = null,
    val licenceDocUrl: String? = null,
    val identityDocUrl: String? = null,
    val payoutIban: String? = null,
    val underPlatformLicence: Boolean = false,
    val proposedCommissionPercent: String? = null,
    val proposedCommissionFixed: String? = null,
    val commissionNote: String? = null,
    val agreementVersion: String? = null,
    /** draft, submitted, more_needed, approved or rejected. */
    val status: String,
    val rejectionReason: String? = null,
)

/**
 * The applicant's form, as it is typed: every box as text, the switches as
 * they stand. Filled from the saved application, and turned back into what
 * `inventory.applications.save` takes (a blank box sent as nothing).
 */
data class ApplicationForm(
    val storeName: String = "",
    val storeNameAr: String = "",
    val contactEmail: String = "",
    val contactPhone: String = "",
    val governorate: String = "",
    val addressLine: String = "",
    val licenceNumber: String = "",
    val licenceDocUrl: String = "",
    val identityDocUrl: String = "",
    val payoutIban: String = "",
    val underPlatformLicence: Boolean = false,
    val agreed: Boolean = false,
    val proposing: Boolean = false,
    /** A lower percentage, or a fixed amount per sale (3.3.2) — one or the other. */
    val proposingFixed: Boolean = false,
    val proposedCommission: String = "",
    val proposedFixed: String = "",
    val commissionNote: String = "",
) {
    companion object {
        fun of(row: StoreApplication, agreementVersion: String) = ApplicationForm(
            storeName = row.storeName,
            storeNameAr = row.storeNameAr.orEmpty(),
            contactEmail = row.contactEmail.orEmpty(),
            contactPhone = row.contactPhone.orEmpty(),
            governorate = row.governorate.orEmpty(),
            addressLine = row.addressLine.orEmpty(),
            licenceNumber = row.licenceNumber.orEmpty(),
            licenceDocUrl = row.licenceDocUrl.orEmpty(),
            identityDocUrl = row.identityDocUrl.orEmpty(),
            payoutIban = row.payoutIban.orEmpty(),
            underPlatformLicence = row.underPlatformLicence,
            agreed = row.agreementVersion == agreementVersion,
            proposing = row.proposedCommissionPercent != null || row.proposedCommissionFixed != null,
            proposingFixed = row.proposedCommissionFixed != null,
            proposedCommission = row.proposedCommissionPercent?.let(ApplicationDesk::trimmedRate).orEmpty(),
            proposedFixed = row.proposedCommissionFixed.orEmpty(),
            commissionNote = row.commissionNote.orEmpty(),
        )
    }
}

/** The applicant's rules — the shared `sellerApplication.ts` and the iPhone's `ApplicationModel`, rule for rule. */
object ApplicationRules {
    /** Whether the form may still change: before it is sent, and once NetLet hands it back. */
    fun editable(status: String?): Boolean = status == null || status in setOf("draft", "rejected", "more_needed")

    /** What an administrator still needs, as the form's labels (`missingFromApplication`). */
    fun missing(form: ApplicationForm): List<String> = buildList {
        if (form.contactEmail.isBlank()) add("sell.fieldEmail")
        if (form.contactPhone.isBlank()) add("sell.fieldPhone")
        if (form.governorate.isBlank()) add("sell.fieldGovernorate")
        if (form.addressLine.isBlank()) add("sell.fieldAddress")
        if (form.payoutIban.isBlank()) add("sell.fieldIban")
        if (!form.underPlatformLicence && form.licenceNumber.isBlank()) add("sell.fieldLicence")
        if (!form.agreed) add("sell.fieldAgreement")
    }

    /** A proposed percentage: a rate at all, at most 100, and below the standard one (`proposalProblem`). */
    fun proposalProblem(proposed: String, standard: String): String? {
        val value = proposed.trim()
        if (value.isEmpty()) return null
        if (!Regex("^\\d{1,3}(\\.\\d{1,2})?$").matches(value) || value.toDouble() > 100) return "application.badCommission"
        return if (value.toDouble() >= (standard.toDoubleOrNull() ?: 10.0)) "application.commissionNotLower" else null
    }

    /** A proposed fixed amount per sale: an amount in dinars, three decimals at most (`fixedProposalProblem`). */
    fun fixedProposalProblem(fixed: String): String? {
        val value = fixed.trim()
        if (value.isEmpty()) return null
        return if (Regex("^\\d{1,9}(\\.\\d{1,3})?$").matches(value)) null else "application.badCommission"
    }

    /** The form's proposal, the kind it is: nothing when it proposes nothing. */
    fun formProblem(form: ApplicationForm, standard: String): String? = when {
        !form.proposing -> null
        form.proposingFixed -> fixedProposalProblem(digits(form.proposedFixed))
        else -> proposalProblem(digits(form.proposedCommission), standard)
    }

    /** A link an administrator will open is a web address or nothing. */
    fun badLink(value: String): Boolean = value.isNotBlank() && ApplicationDesk.webAddress(value.trim()) == null

    /** Arabic-Indic digits and the Arabic decimal mark read as an amount. */
    fun digits(typed: String): String = typed.map {
        when (it) {
            in '٠'..'٩' -> '0' + (it - '٠')
            '٫' -> '.'
            else -> it
        }
    }.joinToString("")
}

/** A paper uploaded with an application, and what the reviewer decided. */
@Serializable
data class ApplicationDocument(
    val id: Int,
    val kind: String,
    val fileName: String,
    val contentType: String? = null,
    val byteSize: Int = 0,
    /** pending, accepted or rejected. */
    val status: String,
    val reviewNote: String? = null,
    val createdAt: String,
)

/** The newest file of a kind, and an accepted one it would replace. */
data class CurrentDocument(val latest: ApplicationDocument, val replacing: ApplicationDocument?)

/**
 * The applications desk's words and rules — the web's `APPLICATION_DESK_VIEWS`
 * and the iPhone's `ApplicationDesk` and `DocumentWords`, rule for rule.
 */
object ApplicationDesk {
    /** What waits on NetLet, what went back to the applicant, then what was decided. */
    val views = listOf("submitted", "more_needed", "approved", "rejected")

    /** NetLet's words to the applicant, at most this long (the server's `max(400)`). */
    const val MAX_NOTE = 400

    fun label(status: String): String = when (status) {
        "draft" -> "admin.applicationStatusDraft"
        "approved" -> "admin.applicationStatusApproved"
        "rejected" -> "admin.applicationStatusRejected"
        "more_needed" -> "admin.applicationStatusMoreNeeded"
        else -> "admin.applicationStatusSubmitted"
    }

    fun tone(status: String): String = when (status) {
        "approved" -> "good"
        "rejected" -> "danger"
        "more_needed" -> "navy"
        else -> "warning"
    }

    fun documentLabel(kind: String): String = when (kind) {
        "trade_licence" -> "documents.kindTradeLicence"
        "signatory_id" -> "documents.kindSignatoryId"
        "iban_letter" -> "documents.kindIbanLetter"
        "authorisation" -> "documents.kindAuthorisation"
        "contract" -> "documents.kindContract"
        "signed_contract" -> "documents.kindSignedContract"
        else -> "documents.kindOther"
    }

    fun documentStatusKey(status: String): String = when (status) {
        "accepted" -> "documents.statusAccepted"
        "rejected" -> "documents.statusRejected"
        else -> "documents.statusPending"
    }

    /**
     * The newest file of a kind, and the accepted one it would replace
     * (`currentByKind`): an accepted file stands until its replacement is
     * accepted, so the reviewer sees what a new upload would take the place of.
     */
    fun current(kind: String, documents: List<ApplicationDocument>): CurrentDocument? {
        val sorted = documents.filter { it.kind == kind }.sortedWith(compareByDescending<ApplicationDocument> { it.createdAt }.thenByDescending { it.id })
        val latest = sorted.firstOrNull() ?: return null
        val replacing = if (latest.status == "accepted") null else sorted.drop(1).firstOrNull { it.status == "accepted" }
        return CurrentDocument(latest, replacing)
    }

    /** A rate as people write it: "10.00" is 10, "7.50" is 7.5. */
    fun trimmedRate(rate: String): String {
        if ('.' !in rate) return rate
        return rate.trimEnd('0').trimEnd('.')
    }

    /** A link an administrator will open is a web address or nothing. */
    fun webAddress(value: String?): String? =
        value?.takeIf { Regex("^https?://\\S+$", RegexOption.IGNORE_CASE).matches(it) }
}
