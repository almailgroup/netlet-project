package com.netlet.marketplace.model

import kotlinx.serialization.Serializable
import java.time.Instant

/**
 * One device on the owner's Devices page — `devices.desk`, the iPhone's
 * `AdminDeviceRow` (`Shared/auth/adminDevice.ts`).
 */
@Serializable
data class AdminDevice(
    val id: Int,
    val userId: Int,
    val account: String? = null,
    val accountName: String? = null,
    val owner: Boolean = false,
    val name: String? = null,
    /** `pending`, `approved`, `denied` (turned away while it waited) or `revoked` (after it was authorised). */
    val status: String,
    val requestedIp: String? = null,
    /** `email-code` or `owner`. */
    val approvedHow: String? = null,
    val approvedBy: String? = null,
    val createdAt: String,
    val decidedAt: String? = null,
    val lastSignInAt: String? = null,
    val lastSeenAt: String? = null,
    val lastIp: String? = null,
    /** The device this page is being read on. */
    val current: Boolean = false,
    /** Why to look twice at one that is asking: `accountBlocked`, `addressBlocked`. */
    val warnings: List<String> = emptyList(),
) {
    val blocked: Boolean get() = status == "denied" || status == "revoked"

    /** In use now: authorised and seen in the last five minutes (`deviceActive`). */
    fun active(now: Instant = Instant.now()): Boolean {
        if (status != "approved") return false
        val seen = DeviceWords.instant(lastSeenAt) ?: return false
        return now.toEpochMilli() - seen.toEpochMilli() < DeviceWords.ACTIVE_MS
    }

    /** When a blocked device last tried to sign in, if it has since it was blocked. */
    val triedAt: String?
        get() {
            if (!blocked) return null
            val tried = DeviceWords.instant(lastSignInAt) ?: return null
            val decided = DeviceWords.instant(decidedAt) ?: return null
            return if (tried.isAfter(decided)) lastSignInAt else null
        }

    /** The account and the device's name, as a question names it. */
    fun label(unnamed: String): String = "${account ?: "#$userId"} · ${name ?: unnamed}"
}

/** One sign-in to the admin side, from the audit trail. */
@Serializable
data class AdminSignIn(
    val id: Int,
    val at: String,
    val account: String? = null,
    val address: String? = null,
    val device: String? = null,
    /** `authorised`, `waiting`, `refused`, or `unknown` for one from before devices. */
    val outcome: String,
)

/** The owner's Devices page — `devices.desk`. `ready` false before 0079 is pasted. */
@Serializable
data class DeviceDesk(
    val ready: Boolean,
    val devices: List<AdminDevice> = emptyList(),
    val signIns: List<AdminSignIn> = emptyList(),
    /** How many are blocked in all, where the list shows only the newest. */
    val blockedTotal: Int? = null,
    /** When the owner last cleared the sign-ins from this list (the audit trail keeps them), or null. */
    val signInsClearedAt: String? = null,
) {
    val waiting: List<AdminDevice> get() = devices.filter { it.status == "pending" }
    val authorised: List<AdminDevice> get() = devices.filter { it.status == "approved" }
    val blocked: List<AdminDevice> get() = devices.filter { it.blocked }

    /** "Remove all other devices" is offered only with this device authorised and another beside it. */
    val othersToRemove: Boolean get() = authorised.any { it.current } && authorised.any { !it.current }
}

@Serializable data class DevicesRemoved(val removed: Int)

/** `devices.clearSignIns`: how many sign-ins left the list. */
@Serializable data class SignInsCleared(val hidden: Int)
@Serializable data class DeviceDecided(val id: Int, val status: String)

/** The Devices page's small rules, the iPhone's on its own cases. */
object DeviceWords {
    /** `DEVICE_ACTIVE_MS`. */
    const val ACTIVE_MS = 5 * 60 * 1000L
    /** The longest name a device takes (`devices.rename`). */
    const val NAME_MAX = 80

    fun instant(iso: String?): Instant? = iso?.let { runCatching { Instant.parse(it) }.getOrNull() }

    /** A phone or a tablet, by the name the device gave, for its picture. */
    fun isPhone(name: String?): Boolean = listOf("iPhone", "iPad", "Android").any { name.orEmpty().contains(it) }

    fun outcomeKey(outcome: String): String = when (outcome) {
        "authorised" -> "devices.outcomeAuthorised"
        "waiting" -> "devices.outcomeWaiting"
        "refused" -> "devices.outcomeRefused"
        else -> "devices.outcomeUnknown"
    }

    fun outcomeTone(outcome: String): String = when (outcome) {
        "authorised" -> "good"
        "waiting" -> "warning"
        "refused" -> "danger"
        else -> "neutral"
    }

    fun warningKey(warning: String): String? = when (warning) {
        "accountBlocked" -> "devices.warnAccount"
        "addressBlocked" -> "devices.warnAddress"
        else -> null
    }

    fun howKey(how: String?): String? = when (how) {
        "email-code" -> "devices.howCode"
        "owner" -> "devices.howOwner"
        else -> null
    }

    /** A name as it is saved: trimmed, at most [NAME_MAX]; null when nothing is left. */
    fun name(typed: String): String? = typed.trim().take(NAME_MAX).takeIf { it.isNotEmpty() }
}

/**
 * Where this install stands for an administrator's rights — `devices.access`,
 * `Shared/auth/adminDevice.ts`, the iPhone's `DeviceAccessAnswer`. `access` is
 * `trusted`, `pending`, `none`, `denied`, `revoked` or `closed` (before 0079).
 */
@Serializable
data class DeviceAccessAnswer(
    val signedIn: Boolean = false,
    val rule: Boolean = false,
    val applies: Boolean? = null,
    val access: String? = null,
    val owner: Boolean? = null,
    val deviceName: String? = null,
    val requestedAt: String? = null,
) {
    /** The account is one the rule is about, and this install may not carry its rights. */
    val heldBack: Boolean get() = signedIn && rule && applies == true && access != "trusted"

    /** What the gate says: a trusted answer while rights are still held back reads as waiting. */
    val gateState: String get() = when (access) {
        "trusted" -> "pending"
        null -> "none"
        else -> access
    }
}

@Serializable data class DeviceAccessReply(val access: String)
@Serializable data class DeviceCodeSent(val sent: Boolean = false, val email: String = "")

/** The device gate's words, by where the install stands (the iPhone's `DeviceGateView`). */
object DeviceGateWords {
    fun title(state: String): String = when (state) {
        "pending" -> "devices.waitingTitle"
        "denied" -> "devices.deniedTitle"
        "revoked" -> "devices.revokedTitle"
        "closed" -> "devices.closedTitle"
        else -> "devices.noneTitle"
    }

    fun body(state: String): String = when (state) {
        "pending" -> "devices.waitingBody"
        "denied" -> "devices.deniedBody"
        "revoked" -> "devices.revokedBody"
        "closed" -> "devices.closedBody"
        else -> "devices.noneBody"
    }

    /** Six digits, Arabic-Indic ones read as digits, anything else dropped. */
    fun code(typed: String): String =
        typed.map { if (it in '٠'..'٩') '0' + (it - '٠') else it }.filter { it in '0'..'9' }.joinToString("").take(6)
}
