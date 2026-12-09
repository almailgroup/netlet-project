package com.netlet.marketplace.model

import kotlinx.serialization.Serializable

/**
 * A store's rules as both its forms ask them — the iPhone's `StoreRules`
 * and the web's `storeProfile.ts`, rule for rule: its web address from its
 * name, an IBAN checked by mod-97 with a Kuwaiti bank code read as letters,
 * a Kuwaiti phone, and what it still lacks (said, never refused).
 */
object StoreRules {
    val statuses = listOf("pending", "approved", "suspended")

    /** A store name as a web address (`storeSlug`): an unusable name gives an empty one, which the form asks about rather than inventing. */
    fun slug(name: String): String =
        name.lowercase().replace("&", " and ").replace(Regex("[^a-z0-9]+"), "-").trim('-')

    /** A logo is drawn as a picture on every store card: an absolute http(s) address or one of NetLet's uploads. Blank is no logo. */
    fun logoUrlProblem(value: String): String? =
        if (value.isBlank() || ListingChecks.photoUrlProblem(value) == null) null else "admin.logoUrlShape"

    /**
     * An IBAN as it is checked and saved (`normaliseIban`): no spaces or
     * hyphens, upper case, and in a Kuwaiti one the four-letter bank code read
     * as letters, so "NB0K" typed for the National Bank is NBOK.
     */
    fun normaliseIban(raw: String): String {
        val iban = raw.replace(Regex("[\\s-]"), "").uppercase()
        if (!iban.startsWith("KW") || iban.length < 8) return iban
        val bank = iban.substring(4, 8).replace('0', 'O').replace('1', 'I')
        return iban.take(4) + bank + iban.drop(8)
    }

    /** The IBAN as it will be saved, when that is not what was typed beyond its spaces and case (`ibanReadAs`). */
    fun ibanReadAs(raw: String): String? {
        val plain = raw.replace(Regex("[\\s-]"), "").uppercase()
        val read = normaliseIban(raw)
        return if (read != plain) read else null
    }

    /** IBAN check digits by the mod-97 rule (`isValidIban`): a transposed pair passes any length check and sends money nowhere. */
    fun isValidIban(raw: String): Boolean {
        val iban = normaliseIban(raw)
        if (!Regex("^[A-Z]{2}[0-9]{2}[A-Z0-9]{10,30}$").matches(iban)) return false
        var remainder = 0
        for (ch in iban.drop(4) + iban.take(4)) {
            remainder = if (ch in 'A'..'Z') (remainder * 100 + (ch - 'A' + 10)) % 97 else (remainder * 10 + (ch - '0')) % 97
        }
        return remainder == 1
    }

    /** Eight digits, optionally after +965 (`isValidKuwaitPhone`). */
    fun isValidKuwaitPhone(raw: String): Boolean =
        Regex("^(\\+?965)?[0-9]{8}$").matches(raw.replace(Regex("[\\s()-]"), ""))

    /** What a store still lacks, as the form's labels, in the form's order (`missingStoreDetails`) — said, never refused. */
    fun missing(email: String?, phone: String?, governorate: String?, address: String?, licence: String?, iban: String?): List<String> =
        listOf(
            "admin.contactEmail" to email, "admin.contactPhone" to phone, "admin.governorate" to governorate,
            "admin.addressLine" to address, "admin.licenceNumber" to licence, "admin.payoutIban" to iban,
        ).filter { it.second.isNullOrBlank() }.map { it.first }

    fun statusKey(status: String) = when (status) {
        "approved" -> "vendorStatus.approved"
        "suspended" -> "vendorStatus.suspended"
        else -> "vendorStatus.pending"
    }

    fun statusTone(status: String) = when (status) {
        "approved" -> "good"
        "suspended" -> "danger"
        else -> "warning"
    }

    /** "10.00" as "10%", the way the web prints a rate. */
    fun rateText(percent: String) = ApplicationDesk.trimmedRate(percent) + "%"

    /** An email as a portal form asks it: blank is fine where the box is optional. */
    fun optionalEmailProblem(email: String): String? {
        val value = email.trim()
        return if (value.isEmpty() || EMAIL.matches(value)) null else "auth.emailInvalid"
    }

    /** An email a login needs. */
    fun requiredEmailProblem(email: String): String? {
        val value = email.trim()
        if (value.isEmpty()) return "admin.formNeedEmail"
        return if (EMAIL.matches(value)) null else "auth.emailInvalid"
    }

    private val EMAIL = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$")

    fun badgeKey(badge: String) = when (badge) {
        "verified" -> "badge.verified"
        "highRating" -> "badge.highRating"
        else -> "badge.fastShipping"
    }

    fun roleWhat(role: String) = when (role) {
        "owner" -> "admin.roleOwnerWhat"
        "manager" -> "admin.roleManagerWhat"
        else -> "admin.roleStaffWhat"
    }

    fun speedKey(speed: String) = when (speed) {
        "same_day" -> "speed.same_day"
        "next_day" -> "speed.next_day"
        "two_to_four" -> "speed.two_to_four"
        "up_to_week" -> "speed.up_to_week"
        else -> "speed.made_to_order"
    }

    /** The discount permit's state (`discountAllowed`): a number and an end in the future, a number with no end, an expired one, or none. */
    sealed class Permit {
        data class Valid(val until: String) : Permit()
        data object NoExpiry : Permit()
        data class Expired(val on: String) : Permit()
        data object Missing : Permit()
    }

    fun permit(number: String?, expiresAt: String?, now: java.time.Instant = java.time.Instant.now()): Permit {
        if (number.isNullOrBlank()) return Permit.Missing
        val end = expiresAt?.let { runCatching { java.time.OffsetDateTime.parse(it).toInstant() }.getOrNull() } ?: return Permit.NoExpiry
        return if (end.isBefore(now)) Permit.Expired(expiresAt) else Permit.Valid(expiresAt)
    }

    /** The Kuwaiti day a moment falls on, as the date box holds it (`yyyy-mm-dd`). */
    fun kuwaitDay(iso: String): String? = runCatching {
        java.time.OffsetDateTime.parse(iso).withOffsetSameInstant(java.time.ZoneOffset.ofHours(3)).toLocalDate().toString()
    }.getOrNull()
}

/** What Create answers: the store opened. */
@Serializable
data class CreatedStore(val vendor: Vendor) {
    @Serializable data class Vendor(val id: Int)
}

/** One store whole, with its figures (`inventory.vendors.get`). */
@Serializable
data class StoreDetail(
    val id: Int,
    val slug: String,
    val name: String,
    val nameAr: String? = null,
    val status: String,
    val commissionPercent: String = "",
    val commissionFixed: String? = null,
    val autoPublish: Boolean = false,
    val discountLicenceNumber: String? = null,
    val discountLicenceExpiresAt: String? = null,
    val deliveryFlat: String? = null,
    val deliveryFreeOver: String? = null,
    val deliverySpeed: String? = null,
    val deliveryProvider: String? = null,
    /** The fast trip (3.2.5): its own fee and band; null is no fast option. */
    val fastDeliveryFee: String? = null,
    val fastDeliverySpeed: String? = null,
    /** Who carries the store's parcels (3.3.13): "netlet", or "own" with its company. */
    val deliveryMode: String? = null,
    val deliveryCourierId: Int? = null,
    val underPlatformLicence: Boolean? = null,
    val subscriptionPercent: String? = null,
    val badges: List<String>? = null,
    val contactEmail: String? = null,
    val contactPhone: String? = null,
    val description: String? = null,
    val descriptionAr: String? = null,
    val logoUrl: String? = null,
    val governorate: String? = null,
    val addressLine: String? = null,
    val licenceNumber: String? = null,
    /** Masked (`KW•••• 0101`) for a role that neither edits nor pays the store. */
    val payoutIban: String? = null,
    val stats: Stats = Stats(),
) {
    @Serializable data class Stats(val products: Int = 0, val live: Int = 0, val inReview: Int = 0, val drafts: Int = 0, val members: Int = 0)

    val missing: List<String> get() = StoreRules.missing(contactEmail, contactPhone, governorate, addressLine, licenceNumber, payoutIban)

    /** Only the badge a person awards is read from the row (`awardedBadges`). */
    fun awarded(allowed: List<String>): List<String> = badges.orEmpty().filter { it in allowed }
}

/** A warning NetLet issued a store (`warnings.list`, 3.3.18). */
@Serializable
data class StoreWarning(
    val id: Int,
    val reason: String,
    val productId: Int? = null,
    val productTitle: String? = null,
    val productTitleAr: String? = null,
    val createdAt: String,
    val expiresAt: String,
    val withdrawnAt: String? = null,
    /** standing, lapsed, withdrawn, or cleared (before the store was reinstated). */
    val state: String,
    /** Who issued it — NetLet's own people see it, never the store. */
    val issuedBy: String? = null,
)

@Serializable
data class StoreWarnings(val rows: List<StoreWarning> = emptyList(), val standing: Int = 0, val suspendAt: Int = 3)

/** `Shared/inventory/warnings.ts`: how long a warning stands, how many suspend, and what a reason must be. */
object WarningRules {
    const val DAYS = 365
    const val SUSPEND_AT = 3
    const val MAX_REASON = 400

    fun reasonProblem(reason: String): String? = when {
        reason.isBlank() -> "warnings.needsReason"
        reason.trim().length > MAX_REASON -> "warnings.tooLong"
        else -> null
    }

    fun stateKey(state: String) = when (state) {
        "standing" -> "warnings.stateStanding"
        "withdrawn" -> "warnings.stateWithdrawn"
        "cleared" -> "warnings.stateCleared"
        else -> "warnings.stateLapsed"
    }
}

@Serializable
data class WarningIssued(val id: Int, val standing: Int = 0, val suspended: Boolean = false)

/** A delivery company NetLet works with, as a store that carries its own parcels chooses one (`dispatch.couriers.list`). */
@Serializable
data class DeliveryCompany(val id: Int, val name: String, val nameAr: String? = null, val status: String = "active")

/** A password reset link sent to a store's member: whether it went, and where. */
@Serializable
data class ResetSent(val sent: Boolean, val email: String? = null)
