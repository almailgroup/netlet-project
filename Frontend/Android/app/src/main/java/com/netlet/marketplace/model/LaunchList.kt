package com.netlet.marketplace.model

import kotlinx.serialization.Serializable

/**
 * What to do first, `inventory.launch` (`Shared/inventory/launch.ts`):
 * NetLet's own list before the shop opens, a store's before it sells. Every
 * step is read off what the shop holds, and only the ones this person can do
 * are sent, so the app decides nothing about it but which comes next.
 */
@Serializable
data class LaunchList(
    /** "netlet" or "store", which is whose list it is. */
    val audience: String,
    val steps: List<Step>,
) {
    @Serializable
    data class Step(
        /** Which step, and the end of its words' keys (`launch.step.<key>`). */
        val key: String,
        val done: Boolean,
        /** The portal page that does it; null for one done outside NetLet, whose note says how. */
        val href: String? = null,
        /** Done by this person and now NetLet's turn: a product being checked. */
        val waiting: Boolean = false,
    ) {
        val opens: Boolean get() = href?.let { PortalPage.parse(it) } != null
    }

    /** The step to do next: the first neither done nor waiting on somebody else. */
    val next: Step? get() = steps.firstOrNull { !it.done && !it.waiting }
    /** Whether there is a list to draw at all. */
    val isLeft: Boolean get() = steps.any { !it.done }
    val doneCount: Int get() = steps.count { it.done }
}
