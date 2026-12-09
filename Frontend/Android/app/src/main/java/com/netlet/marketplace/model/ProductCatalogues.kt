package com.netlet.marketplace.model

import com.netlet.marketplace.core.Language
import kotlinx.serialization.Serializable

/**
 * A catalogue on a product's page (`catalogues.forProduct`), the iPhone's
 * `CatalogueCard`: its titles, its file's name and size. It is named by its
 * title in the page's language, the other's, or its file's name.
 */
@Serializable
data class CatalogueCard(
    val id: Int,
    val title: String? = null,
    val titleAr: String? = null,
    val fileName: String,
    val sizeBytes: Int,
    val createdAt: String? = null,
) {
    fun name(language: Language): String {
        val own = if (language == Language.AR) titleAr else title
        val other = if (language == Language.AR) title else titleAr
        own?.takeIf(String::isNotBlank)?.let { return it }
        other?.takeIf(String::isNotBlank)?.let { return it }
        val bare = fileName.replace(Regex("\\.pdf$", RegexOption.IGNORE_CASE), "")
        return bare.ifEmpty { fileName }
    }
}

/** What a PDF starts with; a file that does not is not shown as one. */
object CataloguePdf {
    fun isPdf(bytes: ByteArray): Boolean =
        bytes.size >= 5 && bytes[0] == 0x25.toByte() && bytes[1] == 0x50.toByte() && bytes[2] == 0x44.toByte() && bytes[3] == 0x46.toByte() && bytes[4] == 0x2D.toByte()
}
