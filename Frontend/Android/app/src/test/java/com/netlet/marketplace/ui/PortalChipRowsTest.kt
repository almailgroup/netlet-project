package com.netlet.marketplace.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A portal page's choices wrap onto a second line and never scroll sideways —
 * the web's `Segmented` and the iPhone's `PortalSegmented`: scrolled, the last
 * chip was cut at the screen's edge (the affiliates desk's "waiting" one, in
 * Arabic) and read as broken rather than as more to see. Read from the source,
 * and counted, so a guard that finds no files cannot pass by finding nothing.
 */
class PortalChipRowsTest {
    private val portal = File("src/main/java/com/netlet/marketplace/ui/portal")

    @Test fun noPortalPageScrollsItsChoicesSideways() {
        val files = portal.listFiles { file -> file.extension == "kt" }.orEmpty()
        assertTrue("read the portal's pages (found ${files.size})", files.size >= 25)
        val scrolling = files.filter { "horizontalScroll(" in it.readText() }.map { it.name }.sorted()
        assertEquals("pages whose row scrolls sideways", emptyList<String>(), scrolling)
    }
}
