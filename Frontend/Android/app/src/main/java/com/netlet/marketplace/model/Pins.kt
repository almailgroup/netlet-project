package com.netlet.marketplace.model

import com.netlet.marketplace.core.Language
import kotlinx.serialization.Serializable
import kotlin.math.roundToLong

/** A pin kept to five decimals, about a metre (`roundPin`, `Shared/commerce/geo.ts`). */
fun Pin.rounded(): Pin = Pin((lat * 100_000).roundToLong() / 100_000.0, (lng * 100_000).roundToLong() / 100_000.0)

/** Why this pin cannot be kept, or null (`pinProblem`): it is not a place, or it is outside Kuwait. */
fun Pin.problem(kuwait: Kuwait): String? = when {
    !lat.isFinite() || !lng.isFinite() -> "address.badPin"
    !kuwait.bounds.contains(this) -> "address.pinOutsideKuwait"
    else -> null
}

/**
 * What a dropped pin reads — the area, block, street and house at that spot
 * (`maps.placeAt`, the web's `PlaceAnswer`). The server reads it; the app
 * shows it and fills the boxes from it, so the three read one rule
 * (`Shared/commerce/placeParts.ts`).
 */
@Serializable
data class PlaceAnswer(
    val parts: AddressParts = AddressParts(),
    /** A governorate id, or null. */
    val governorate: String? = null,
    /** "osm" or "apple": OpenStreetMap asks to be credited where its data is shown. */
    val source: String = "osm",
)

/** A part by its key, as `AddressPartsFields` names them. */
fun AddressParts.value(key: String): String? = when (key) {
    "area" -> area
    "block" -> block
    "street" -> street
    "avenue" -> avenue
    "building" -> building
    "floor" -> floor
    "apartment" -> apartment
    "paciNumber" -> paciNumber
    else -> null
}

/** The parts with one part set. */
fun AddressParts.with(key: String, value: String): AddressParts = when (key) {
    "area" -> copy(area = value)
    "block" -> copy(block = value)
    "street" -> copy(street = value)
    "avenue" -> copy(avenue = value)
    "building" -> copy(building = value)
    "floor" -> copy(floor = value)
    "apartment" -> copy(apartment = value)
    "paciNumber" -> copy(paciNumber = value)
    else -> this
}

/**
 * The parts as one line in a language, in a driver's order (`composeAddressLine`):
 * the area by its name, then "Block 5, Street 52…", then the PACI number.
 */
fun AddressParts.line(language: Language, kuwait: Kuwait): String {
    val labels = kuwait.partLabels[language.code] ?: kuwait.partLabels["en"].orEmpty()
    val pieces = mutableListOf<String>()
    area?.trim()?.takeIf { it.isNotEmpty() }?.let { pieces += kuwait.areaName(it, language) }
    for (key in listOf("block", "street", "avenue", "building", "floor", "apartment")) {
        val part = value(key)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
        pieces += "${labels[key] ?: key} $part"
    }
    paciNumber?.trim()?.takeIf { it.isNotEmpty() }?.let { pieces += "PACI $it" }
    return pieces.joinToString(if (language == Language.AR) "، " else ", ")
}

/**
 * The form's parts after a pin — the web's `fillFromPlace`, rule for rule
 * (the iPhone's `PinFill`, on the same cases).
 *
 * **A pin writes what is empty or was the pin's**, never over what the
 * shopper typed: where it disagrees with a typed box that box is a conflict
 * the form names, with a press that takes the pin's (`force`). A part an
 * earlier pin wrote and this one has no answer for is emptied. The
 * governorate follows an area the pin wrote; otherwise it is filled only
 * when none was chosen.
 */
object PinFill {
    val KEYS = listOf("area", "block", "street", "avenue", "building")

    data class Result(
        val parts: AddressParts,
        val governorate: String?,
        /** The parts the pin wrote, so the form can say which and a later pin may write them again. */
        val filled: List<String>,
        /** Parts the shopper typed that the pin disagrees with, left as typed. */
        val conflicts: List<String>,
    )

    fun apply(current: AddressParts, governorate: String?, place: PlaceAnswer, byPin: List<String>, force: Boolean = false): Result {
        var parts = current
        val filled = mutableListOf<String>()
        val conflicts = mutableListOf<String>()
        for (key in KEYS) {
            val value = place.parts.value(key)?.trim().orEmpty()
            val typed = current.value(key)?.trim().orEmpty()
            val mine = key in byPin
            if (value.isEmpty()) {
                if (mine) parts = parts.with(key, "")
                continue
            }
            if (typed.isEmpty() || mine || force || same(typed, value)) {
                parts = parts.with(key, value)
                filled += key
            } else {
                conflicts += key
            }
        }
        val zone = governorate?.trim()?.takeIf { it.isNotEmpty() }
        val follows = "area" in filled || zone == null || force
        return Result(parts, if (place.governorate != null && follows) place.governorate else zone, filled, conflicts)
    }

    /** Two values the same for a form: digits folded, case and spacing ignored. */
    fun same(a: String, b: String): Boolean {
        fun norm(text: String) = CourierRules.latinDigits(text).trim().split(Regex("\\s+")).joinToString(" ").lowercase()
        return norm(a) == norm(b)
    }
}
