package com.netlet.marketplace.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A picture is never decoded while a screen is drawn (`remember { BitmapFactory… }`):
 * that runs on the main thread, at the picture's whole size. The maker's
 * pictures were decoded that way, originals of 4,000 pixels a side, which
 * stalled the sheet and could run the phone out of memory; they go through
 * `rememberPreview` now, off the main thread and no larger than the tile.
 * Read from the source, and counted, so a guard that finds no files cannot
 * pass by finding nothing.
 */
class NoDecodeWhileDrawingTest {
    private val screens = File("src/main/java/com/netlet/marketplace/ui")
    private val decodedWhileDrawn = Regex("""remember\(.*\)\s*\{.*BitmapFactory\.decode""")

    @Test fun noScreenDecodesAPictureWhileItIsDrawn() {
        val files = screens.walkTopDown().filter { it.extension == "kt" }.toList()
        assertTrue("read the screens' source (found ${files.size})", files.size >= 100)
        val found = files.flatMap { file ->
            file.readLines().mapIndexedNotNull { index, line -> if (decodedWhileDrawn.containsMatchIn(line)) "${file.name}:${index + 1}" else null }
        }
        assertEquals("pictures decoded while drawing", emptyList<String>(), found)
    }
}
