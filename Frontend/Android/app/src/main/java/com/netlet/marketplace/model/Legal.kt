package com.netlet.marketplace.model

import com.netlet.marketplace.core.Language
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive

/**
 * The terms, the privacy policy and the seller agreement as the shared code
 * writes them (`content/legal.ts`, exported to `content.json`'s `legal`):
 * each a title, an introduction, and sections of paragraphs, every sentence a
 * dictionary key filled with the code's own figures.
 */
@Serializable
data class LegalContent(
    /** The day the text last changed, `yyyy-mm-dd`. */
    val updated: String = "",
    /** The figures the sentences quote: the return window, the standard rate, the agreement's day. */
    val figures: Map<String, JsonPrimitive> = emptyMap(),
    val documents: Map<String, LegalDocument> = emptyMap(),
)

@Serializable
data class LegalDocument(
    val title: String,
    /** With the operator's name. */
    val intro: String,
    /** Without one, for a shop with no company recorded. */
    val plain: String,
    val sections: List<LegalSection> = emptyList(),
)

@Serializable data class LegalSection(val id: String, val title: String, val body: List<LegalParagraph> = emptyList())

/** A sentence, and the service it is about when the shop may not run it (`email`, `tryOn`, `drivingTimes`, `analytics`). */
@Serializable data class LegalParagraph(val key: String, val only: String? = null)

/** The legal pages' small rules — the iPhone's `LegalView`, rule for rule. */
object LegalText {
    /** The three documents, by the address each answers to. */
    val documents = listOf("terms", "privacy", "sellers")

    /**
     * The figures as the sentences say them: the return window read live
     * when the shop has answered (the administrator's setting), and the
     * agreement's version said as the day it is (`dayWords`) — raw,
     * "2026-10-26" broke at its hyphen inside the Arabic sentence.
     */
    fun figures(legal: LegalContent, returnDays: Int?, dayWords: (String) -> String): Map<String, String> {
        val shown = legal.figures.mapValues { (_, value) -> value.content }.toMutableMap()
        returnDays?.let { shown["days"] = it.toString() }
        shown["version"]?.let { shown["version"] = dayWords(it) }
        return shown
    }

    /** A paragraph about a service is drawn only while the shop runs it. */
    fun shown(paragraph: LegalParagraph, running: Set<String>): Boolean = paragraph.only == null || paragraph.only in running

    /** Who runs the shop, as the introduction names them: their own full stop left to the sentence (`nameInSentence`). */
    fun operatorName(company: ShopContact.Company, language: Language): String {
        val name = if (language == Language.AR) company.nameAr?.takeIf { it.isNotBlank() } ?: company.name else company.name
        return name.trim().replace(Regex("[.\\s]+$"), "")
    }
}
