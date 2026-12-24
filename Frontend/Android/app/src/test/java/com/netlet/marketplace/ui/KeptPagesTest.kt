package com.netlet.marketplace.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a page keeps on Back, read off the source: whose it is, and that no two values share a name. */
class KeptPagesTest {
    private val pages = File("src/main/java/com/netlet/marketplace/ui").walkTopDown().filter { it.extension == "kt" && it.name != "Kept.kt" }.toList()
    private val kept = Regex("""remember(Kept|Own)(State)?(?:<.*?>)?\(\s*"([^"]*)"""")

    /**
     * A page of somebody's own is kept for them (`rememberOwn`), or the next
     * person to sign in on the phone is shown the last one's orders, address
     * book or desk. The guides and the public check of an invoice are
     * anybody's.
     */
    @Test fun anAccountsPagesAreKeptForThatAccount() {
        val anybodys = setOf("GuidesScreens.kt:GuidesScreen.state", "GuidesScreens.kt:GuideScreen.state", "InvoiceScreen.kt:InvoiceVerifyScreen.state")
        val own = pages.filter { it.parentFile.name in setOf("account", "portal", "cart", "checkout") }
        val names = own.flatMap { file -> kept.findAll(file.readText()).map { Triple(file.name, it.groupValues[1], it.groupValues[3]) } }
        assertTrue("the guard read ${names.size} kept values", names.size > 150)
        assertEquals(anybodys, names.filter { it.second == "Kept" }.map { "${it.first}:${it.third}" }.toSet())
    }

    @Test fun noPageKeepsTwoValuesUnderOneName() {
        for (file in pages) {
            val names = kept.findAll(file.readText()).map { it.groupValues[2] + it.groupValues[3] }.toList()
            assertEquals(file.name, names.distinct(), names)
        }
    }

    /** Every portal page keeps a box typed in, however far down the seller scrolls. */
    @Test fun aPortalPageKeepsWhatIsTypedInIt() {
        val frame = pages.map { it.readText() }.single { it.contains("fun PortalFrame(") }.substringAfter("fun PortalFrame(").substringBefore("\n}\n")
        assertTrue(frame.contains("keepUsed(content)"))
    }
}
