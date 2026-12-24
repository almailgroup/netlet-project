package com.netlet.marketplace.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LocalPinnableContainer

/**
 * Keeps the lazy list's item this is drawn in while [open]: a sheet or a
 * dialog the item opened stays up however the page behind it moves. A lazy
 * list lets an item go once it is off the screen, and a sheet drawn inside it
 * goes with it, so a section pushed below the screen by a card above it
 * growing (the editor's views card answering late) closed the maker's sheet
 * the seller had just opened. Pinned, the item stays composed until it is not
 * needed open any more. Outside a lazy list it does nothing.
 */
@Composable
fun KeepWhileOpen(open: Boolean) {
    val pinnable = LocalPinnableContainer.current
    DisposableEffect(open, pinnable) {
        val handle = if (open) pinnable?.pin() else null
        onDispose { handle?.release() }
    }
}

/**
 * A long page whose items are forms: an item somebody has pressed or typed
 * in is kept for as long as the page is, however far it is scrolled away.
 * A lazy list lets an item go once it is well off the screen, and what was
 * typed in it and not yet saved went too — a product's new name was the old
 * one again after a look at its sizes. A scroll that starts on an item is
 * not using it. Every portal page is drawn through this (`PortalFrame`).
 */
fun LazyListScope.keepUsed(content: LazyListScope.() -> Unit) = KeepingUsed(this).content()

private class KeepingUsed(private val list: LazyListScope) : LazyListScope by list {
    override fun item(key: Any?, contentType: Any?, content: @Composable LazyItemScope.() -> Unit) =
        list.item(key, contentType) { OnceUsed { content() } }

    override fun items(count: Int, key: ((index: Int) -> Any)?, contentType: (index: Int) -> Any?, itemContent: @Composable LazyItemScope.(index: Int) -> Unit) =
        list.items(count, key, contentType) { index -> OnceUsed { itemContent(index) } }
}

@Composable
private fun OnceUsed(content: @Composable () -> Unit) {
    var used by remember { mutableStateOf(false) }
    KeepWhileOpen(used)
    Column(
        Modifier
            // Typing always has the focus first, whatever put it there.
            .onFocusChanged { if (it.hasFocus) used = true }
            .pointerInput(Unit) {
                awaitEachGesture {
                    // Watched on the way down and never consumed: the control pressed still gets it.
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var pressed = true
                    while (pressed) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                        if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) return@awaitEachGesture
                        pressed = change.pressed
                    }
                    used = true
                }
            },
    ) { content() }
}
