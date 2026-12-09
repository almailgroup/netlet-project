package com.netlet.marketplace.core

/** The two languages the shop is written in. */
enum class Language(val code: String) {
    EN("en"),
    AR("ar");

    val isRightToLeft: Boolean get() = this == AR

    /** Latin digits in both, as the web writes prices and counts. */
    val icuLocale: String get() = if (this == AR) "ar_KW@numbers=latn" else "en_US"

    /** The day before the month in English, as the website writes it. */
    val dateLocale: String get() = if (this == AR) "ar_KW@numbers=latn" else "en_GB"

    val other: Language get() = if (this == AR) EN else AR

    companion object {
        fun from(code: String?): Language? = entries.firstOrNull { it.code == code }

        /** The device's first choice, if it is Arabic; English otherwise. */
        fun preferred(tag: String): Language = if (tag.startsWith("ar")) AR else EN
    }
}
