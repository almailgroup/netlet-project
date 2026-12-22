package com.netlet.marketplace.model

/**
 * What waits, counted by the menu page that clears it — the web's
 * `menuBadges.ts` and the iPhone's `PortalMenuBadges`, rule for rule, tested
 * on their cases.
 *
 * The portal's front page lists each queue with something in it ("Orders to
 * pack", "Returns waiting"); the menu says the same beside the page's own
 * link. One list feeds both, so the two cannot disagree: this is only the
 * adding up. A queue's link may carry a view (`/admin/orders?view=toDo`) or
 * name one thing under its page (`/admin/vendors/3`), and each counts toward
 * the page the menu links to; a queue whose page is not in this person's menu
 * counts nowhere.
 */
object PortalMenuBadges {
    /**
     * One queue: where it is worked, and how much is in it. `menu` is false
     * for a standing level rather than a queue (a shelf sold out): the front
     * page lists it, the menu does not wear it for good.
     */
    data class Queue(val href: String, val value: Int, val menu: Boolean = true)

    /** The overview's own link: every page is under its address, and none is its. */
    const val FRONT = "/admin"

    /** Where the phone keeps the folded groups, by their label keys (the iPhone's key). */
    const val FOLDED_KEY = "netlet.portalMenuFolded"

    /** A link's page: its path, with no view and no place on the page. */
    fun pageOf(href: String): String {
        val cut = href.indexOfFirst { it == '?' || it == '#' }
        val path = (if (cut >= 0) href.substring(0, cut) else href).trimEnd('/')
        return path.ifEmpty { "/" }
    }

    /** The menu link a path belongs under: itself, or the longest one above it — never the overview for a page under it. */
    fun menuPageFor(path: String, pages: Collection<String>): String? {
        var best: String? = null
        for (page in pages) {
            val under = path == page || (page != FRONT && path.startsWith("$page/"))
            if (under && page.length > (best?.length ?: -1)) best = page
        }
        return best
    }

    /** How much waits behind each menu page. Pages with nothing are left out. */
    fun badgesFor(queues: List<Queue>, pages: Collection<String>): Map<String, Int> {
        val counts = LinkedHashMap<String, Int>()
        for (queue in queues) {
            if (!queue.menu || queue.value <= 0) continue
            val page = menuPageFor(pageOf(queue.href), pages) ?: continue
            counts[page] = (counts[page] ?: 0) + queue.value
        }
        return counts
    }

    /** A count as a badge draws it: past 99 it says "99+", so a badge stays a badge. */
    fun text(count: Int): String = if (count > 99) "99+" else count.toString()

    /** The folded groups as the phone keeps them, and back. */
    fun parseFolded(stored: String?): Set<String> =
        stored.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    fun serialiseFolded(folded: Set<String>): String = folded.sorted().joinToString(",")
}
