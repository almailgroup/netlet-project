package com.netlet.marketplace.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * An onward or back chevron is drawn (`ChevronGlyph`), never typed as "‹" or
 * "›" and swapped by language: those two are mirrored by the text's own
 * layout on an Arabic page, so a swap mirrors them twice and every one points
 * the wrong way — the account's rows, the wallet's, an order's tracker pill,
 * the portal's tiles and the catalogue's page arrows all did. "←" and "→" are
 * not mirrored and may be swapped. Read from the source, and counted, so a
 * guard that finds no files cannot pass by finding nothing.
 */
class TextChevronsTest {
    private val app = File("src/main/java/com/netlet/marketplace")
    private val swapped = Regex("""(isRightToLeft|rtl)\)\s*"[‹›]"\s*else\s*"[‹›]"""")

    @Test fun noChevronIsTypedAndSwappedByLanguage() {
        val files = app.walkTopDown().filter { it.extension == "kt" }.toList()
        assertTrue("read the app's source (found ${files.size})", files.size >= 150)
        val found = files.flatMap { file ->
            file.readLines().mapIndexedNotNull { index, line -> if (swapped.containsMatchIn(line)) "${file.name}:${index + 1}" else null }
        }
        assertEquals("text chevrons swapped by language", emptyList<String>(), found)
    }
}
