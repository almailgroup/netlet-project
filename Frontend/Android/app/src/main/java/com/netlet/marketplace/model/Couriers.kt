package com.netlet.marketplace.model

import kotlinx.serialization.Serializable
import java.time.LocalDate

/**
 * A delivery company with everything it carries (migration 0097), the web's
 * `dispatch.couriers.details` and the iPhone's `CourierDetails`: who NetLet
 * deals with, its office, its papers, where and when it delivers, what it
 * drives, its cash, where NetLet would pay it, NetLet's own notes, and how
 * many drivers have a login.
 */
@Serializable
data class CourierDetails(
    val id: Int,
    val name: String,
    val nameAr: String? = null,
    val contactPhone: String? = null,
    val contactEmail: String? = null,
    /** active or suspended. */
    val status: String,
    val contactName: String? = null,
    val addressLine: String? = null,
    val governorate: String? = null,
    val commercialRegistration: String? = null,
    val tradeLicence: String? = null,
    /** `yyyy-mm-dd`, a Kuwaiti calendar day. */
    val licenceExpiresOn: String? = null,
    val areas: List<String>? = null,
    val vehicles: List<String>? = null,
    val workDays: List<String>? = null,
    /** `hh:mm` or `hh:mm:ss`, as Postgres keeps a time. */
    val worksFrom: String? = null,
    val worksUntil: String? = null,
    val collectsCash: Boolean = true,
    val cashLimit: String? = null,
    val payoutIban: String? = null,
    val payoutAccountName: String? = null,
    val notes: String? = null,
    val drivers: Int = 0,
) {
    val active: Boolean get() = status == "active"
}

/** Every company, and whether 0097 is pasted (`ready`): before it, a company keeps its name, phone and email and nothing more. */
@Serializable
data class CourierDetailsList(val ready: Boolean, val companies: List<CourierDetails>)

/** Somebody who signs in for a delivery company (`dispatch.couriers.members`); an account made with a phone alone has no email. */
@Serializable
data class CourierMember(
    val id: Int,
    val userId: Int,
    val courierId: Int,
    val email: String? = null,
    val name: String? = null,
    val phone: String? = null,
) {
    /** How to reach it: the email, else the number as people read one. */
    val contact: String? get() = email?.takeIf(String::isNotEmpty) ?: phone?.takeIf(String::isNotEmpty)?.let { com.netlet.marketplace.ui.account.displayNumber(it) }

    /** What it is called: the name, else how to reach it, else its number in NetLet's records. */
    val shownName: String get() = name?.takeIf(String::isNotEmpty) ?: contact ?: "#$userId"
}

/** A driver's login, made (`dispatch.couriers.addNewDriver`). */
@Serializable
data class DriverMade(val userId: Int, val email: String)

/** A company's form as typed — `CourierDraft` in `Shared/inventory/courierProfile.ts`. */
data class CourierDraft(
    val name: String = "",
    val nameAr: String = "",
    val contactName: String = "",
    val contactPhone: String = "",
    val contactEmail: String = "",
    val addressLine: String = "",
    val governorate: String = "",
    val commercialRegistration: String = "",
    val tradeLicence: String = "",
    /** `yyyy-mm-dd`, or empty. */
    val licenceExpiresOn: String = "",
    val areas: List<String> = emptyList(),
    val vehicles: List<String> = emptyList(),
    val workDays: List<String> = emptyList(),
    /** `hh:mm`, or empty. */
    val worksFrom: String = "",
    val worksUntil: String = "",
    val collectsCash: Boolean = true,
    val cashLimit: String = "",
    val payoutIban: String = "",
    val payoutAccountName: String = "",
    val notes: String = "",
)

/**
 * The rule the website's form and the server ask (`courierProblems` and its
 * neighbours in `Shared/inventory/courierProfile.ts`), in Kotlin: every detail
 * optional, what is wrong refused. Tested on the TypeScript's own cases.
 */
object CourierRules {
    val governorates = listOf("capital", "hawalli", "farwaniya", "ahmadi", "jahra", "mubarak-al-kabeer")
    val vehicles = listOf("bike", "car", "van", "truck")
    val weekDays = listOf("sun", "mon", "tue", "wed", "thu", "fri", "sat")

    /** `COURIER_LIMITS`. */
    object Limits {
        const val NAME = 160
        const val NAME_AR = 160
        const val CONTACT_NAME = 120
        const val CONTACT_PHONE = 40
        const val CONTACT_EMAIL = 320
        const val ADDRESS_LINE = 300
        const val COMMERCIAL_REGISTRATION = 60
        const val TRADE_LICENCE = 60
        const val PAYOUT_ACCOUNT_NAME = 160
        const val NOTES = 1000
    }

    /** The fields a problem can be said under, in the form's order. */
    enum class Field { NAME, CONTACT_PHONE, CONTACT_EMAIL, LICENCE_EXPIRES_ON, WORKS_FROM, WORKS_UNTIL, CASH_LIMIT, PAYOUT_IBAN }

    /** The words for each problem, in the portal's dictionary. */
    fun key(problem: String) = "courier.problem.$problem"

    private val EMAIL = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
    private val TIME = Regex("^([01]\\d|2[0-3]):[0-5]\\d(:[0-5]\\d)?$")
    private val MONEY = Regex("^\\d{1,9}(\\.\\d{1,3})?$")

    fun latinDigits(value: String): String = buildString {
        for (ch in value) append(
            when (ch) {
                in '٠'..'٩' -> '0' + (ch - '٠')
                in '۰'..'۹' -> '0' + (ch - '۰')
                '٫' -> '.'
                else -> ch
            },
        )
    }

    /** A real calendar day written `yyyy-mm-dd`, from 1900 to 2200. */
    fun isCalendarDay(value: String): Boolean {
        if (!Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(value)) return false
        val day = runCatching { LocalDate.parse(value) }.getOrNull() ?: return false
        return day.year in 1900..2200
    }

    /** Minutes after midnight of `hh:mm`, or null. */
    fun minutes(value: String): Int? {
        if (!TIME.matches(value)) return null
        val (hours, minutes) = value.split(":").take(2).map(String::toInt)
        return hours * 60 + minutes
    }

    /** A cash limit as typed, or null when it is not an amount above nothing. */
    fun readCashLimit(value: String): String? {
        val typed = latinDigits(value.trim())
        if (!MONEY.matches(typed) || (typed.toDoubleOrNull() ?: 0.0) <= 0) return null
        return typed
    }

    /** What is wrong, field by field (`courierProblems`). */
    fun problems(draft: CourierDraft): Map<Field, String> {
        val problems = linkedMapOf<Field, String>()
        if (draft.name.isBlank()) problems[Field.NAME] = "nameNeeded"
        if (draft.contactPhone.isNotBlank() && !StoreRules.isValidKuwaitPhone(latinDigits(draft.contactPhone))) problems[Field.CONTACT_PHONE] = "phoneShape"
        if (draft.contactEmail.isNotBlank() && !EMAIL.matches(draft.contactEmail.trim())) problems[Field.CONTACT_EMAIL] = "emailShape"
        if (draft.licenceExpiresOn.isNotEmpty() && !isCalendarDay(draft.licenceExpiresOn)) problems[Field.LICENCE_EXPIRES_ON] = "dayInvalid"
        val from = if (draft.worksFrom.isEmpty()) null else minutes(draft.worksFrom)
        val until = if (draft.worksUntil.isEmpty()) null else minutes(draft.worksUntil)
        if (draft.worksFrom.isEmpty() != draft.worksUntil.isEmpty() || (draft.worksFrom.isNotEmpty() && from == null) || (draft.worksUntil.isNotEmpty() && until == null)) {
            problems[Field.WORKS_FROM] = "hoursBoth"
        } else if (from != null && until != null && until <= from) {
            problems[Field.WORKS_UNTIL] = "hoursOrder"
        }
        if (draft.collectsCash && draft.cashLimit.isNotBlank() && readCashLimit(draft.cashLimit) == null) problems[Field.CASH_LIMIT] = "cashLimitShape"
        if (draft.payoutIban.isNotBlank() && !StoreRules.isValidIban(draft.payoutIban)) problems[Field.PAYOUT_IBAN] = "ibanInvalid"
        return problems
    }

    /** Before 0097, only the company's own four fields are judged. */
    fun basicsFine(draft: CourierDraft): Boolean {
        val problems = problems(draft)
        return Field.NAME !in problems && Field.CONTACT_PHONE !in problems && Field.CONTACT_EMAIL !in problems
    }

    /** "250.500" as a person types it, "250.5" — the web's `String(Number(…))`, on the digits. */
    fun plainAmount(stored: String): String {
        var text = stored.trim()
        if ('.' !in text) return text
        text = text.trimEnd('0')
        return text.trimEnd('.')
    }

    /** A stored company back into the form (`courierDraftOf`). */
    fun draftOf(company: CourierDetails) = CourierDraft(
        name = company.name,
        nameAr = company.nameAr.orEmpty(),
        contactName = company.contactName.orEmpty(),
        contactPhone = company.contactPhone.orEmpty(),
        contactEmail = company.contactEmail.orEmpty(),
        addressLine = company.addressLine.orEmpty(),
        governorate = company.governorate?.takeIf { it in governorates }.orEmpty(),
        commercialRegistration = company.commercialRegistration.orEmpty(),
        tradeLicence = company.tradeLicence.orEmpty(),
        licenceExpiresOn = company.licenceExpiresOn.orEmpty(),
        areas = governorates.filter { company.areas?.contains(it) == true },
        vehicles = vehicles.filter { company.vehicles?.contains(it) == true },
        workDays = weekDays.filter { company.workDays?.contains(it) == true },
        worksFrom = company.worksFrom?.take(5).orEmpty(),
        worksUntil = company.worksUntil?.take(5).orEmpty(),
        collectsCash = company.collectsCash,
        cashLimit = company.cashLimit?.let(::plainAmount).orEmpty(),
        payoutIban = company.payoutIban.orEmpty(),
        payoutAccountName = company.payoutAccountName.orEmpty(),
        notes = company.notes.orEmpty(),
    )

    /** Whether a licence's last day has passed on Kuwait's calendar, or ends within a month (`licenceState`). */
    fun licenceState(expiresOn: String?, today: String): String {
        if (expiresOn.isNullOrEmpty()) return "none"
        if (expiresOn < today) return "expired"
        val soon = runCatching { LocalDate.parse(today).plusDays(30).toString() }.getOrNull() ?: return "valid"
        return if (expiresOn <= soon) "soon" else "valid"
    }

    /** Adds a choice or takes it away, keeping the rule's own order. */
    fun toggled(list: List<String>, value: String, order: List<String>): List<String> =
        if (value in list) list - value else order.filter { it in list || it == value }

    /**
     * A password NetLet suggests for a driver's new login: three groups of
     * four from characters nobody mixes up (`makePassword` on the web), held
     * to the shop's own floor like any typed one.
     */
    fun makePassword(acceptable: (String) -> Boolean, random: java.util.Random = java.security.SecureRandom()): String {
        val letters = "abcdefghjkmnpqrtuvwxyzABCDEFGHJKLMNPQRTUVWXYZ"
        val digits = "23456789"
        val capitals = "ABCDEFGHJKLMNPQRTUVWXYZ"
        val alphabet = letters + digits
        while (true) {
            val characters = CharArray(12) { alphabet[random.nextInt(alphabet.length)] }
            characters[1] = digits[random.nextInt(digits.length)]
            characters[4] = capitals[random.nextInt(capitals.length)]
            val password = String(characters, 0, 4) + "-" + String(characters, 4, 4) + "-" + String(characters, 8, 4)
            if (acceptable(password)) return password
        }
    }
}
