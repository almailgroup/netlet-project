package com.netlet.marketplace.model

/**
 * A long list whose first page has been read again, with the older pages
 * already under it kept: coming back to the third page of My orders put the
 * shopper on the first. `held` and `first` run newest first; what is kept is
 * what follows the first page's last row, so a row that has left the list
 * goes with the refresh. When the two no longer meet — more came in than a
 * page holds — the first page starts the list again.
 */
fun <T> withFirstPage(held: List<T>, first: List<T>, id: (T) -> Any): List<T> {
    val meets = first.lastOrNull()?.let { last -> held.indexOfFirst { id(it) == id(last) } } ?: -1
    if (meets < 0) return first
    val shown = first.map(id).toSet()
    return first + held.drop(meets + 1).filter { id(it) !in shown }
}
