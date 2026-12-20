package com.netlet.marketplace.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
