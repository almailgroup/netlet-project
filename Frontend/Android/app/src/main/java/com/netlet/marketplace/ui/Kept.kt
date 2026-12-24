package com.netlet.marketplace.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * What a page holds while another is over it.
 *
 * Navigation takes a page off the screen the moment the next one covers it,
 * and everything it kept in a plain `remember` goes too: a department
 * narrowed to one store and sorted by price came back whole, in the shop's
 * order and at its top, and an orders desk searched for one shopper came
 * back unsearched. The page's own entry in the history outlives that, so
 * what has to be there on Back is kept on it — and goes with it, once the
 * page has been left for good.
 */
class PageKeep : ViewModel() {
    private val held = HashMap<List<Any?>, Any>()

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> get(key: List<Any?>, make: () -> T): T = held.getOrPut(key, make) as T

    fun put(key: List<Any?>, value: Any) { held[key] = value }
}

/**
 * `remember`, kept for as long as the page is in the history. `key` starts
 * with a name no other kept value on the page has, then what the value is
 * about: another product, another language is another value.
 */
@Composable
fun <T : Any> rememberKept(vararg key: Any?, make: () -> T): T {
    val owner = LocalViewModelStoreOwner.current ?: return remember(*key) { make() }
    val keep = viewModel(owner) { PageKeep() }
    return remember(keep, *key) { keep.get(key.toList(), make) }
}

@Composable
fun <T> rememberKeptState(vararg key: Any?, initial: () -> T): MutableState<T> = rememberKept("state", *key) { mutableStateOf(initial()) }

/**
 * `rememberKept` for a page that is somebody's own — an order, the address
 * book, a portal desk. It is kept for the account that opened the page and
 * nobody else, so what one person read is never drawn for the next to sign
 * in; a guest's is not kept at all, there being nobody to keep it for.
 */
@Composable
fun <T : Any> rememberOwn(vararg key: Any?, make: () -> T): T {
    val app = LocalApp.current
    val now = app.session.user?.id
    // Settled as the page is drawn: the account arriving a moment later must not empty the page under its own read.
    val who = remember { now }
    if (who != null) return rememberKept("own", who, *key, make = make)
    val value = remember(*key) { make() }
    // A page a link or a notification opened is drawn before the app knows who is signed in: it is theirs once it does.
    val owner = LocalViewModelStoreOwner.current ?: return value
    val keep = viewModel(owner) { PageKeep() }
    val theirs = remember(*key) { BooleanArray(1) }
    SideEffect {
        if (now != null && !theirs[0]) {
            theirs[0] = true
            keep.put(listOf("own", now, *key), value)
        }
    }
    return value
}

@Composable
fun <T> rememberOwnState(vararg key: Any?, initial: () -> T): MutableState<T> = rememberOwn("state", *key) { mutableStateOf(initial()) }

/**
 * A read asked again and again — as the page comes back, after a save, when
 * its filters change — and the question it last answered.
 *
 * A refresh that fails leaves the page as it was, the rule the website and
 * the iPhone keep: an order just changed on a flaky connection turned into
 * an error page. Only a page with nothing to show, or one whose answer was
 * to another question (another filter, another page of the list), says what
 * could not be loaded. Two reads in flight are answered by the later one.
 */
class Answer<T>(private val state: MutableState<LoadState<T>> = mutableStateOf(LoadState.Loading)) : MutableState<LoadState<T>> by state {
    private var answered: Any? = null
    private var asks = 0

    suspend fun ask(question: Any? = Unit, read: suspend () -> T) {
        val mine = ++asks
        val next = try {
            LoadState.Loaded(read())
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            if (value is LoadState.Loaded && answered == question) return
            LoadState.Failed(failure.asApiError())
        }
        if (mine != asks) return
        answered = question
        value = next
    }
}

/** How long typing has to pause before a desk is searched (the web's `SEARCH_PAUSE_MS`). */
const val SEARCH_PAUSE_MS = 300L

/**
 * The words a list is asked for: what was typed, once typing has paused, and
 * an emptied box at once. `onNew` runs with them, so a new search starts at
 * its first page in the same breath. Each desk waited 300ms and then read
 * itself whatever the words were, so it asked twice as it opened, and coming
 * back to page three of a search put it on page one.
 */
@Composable
fun pausedWords(words: String, onNew: () -> Unit = {}): State<String> {
    val asked = rememberOwnState("paused words") { words.trim() }
    LaunchedEffect(words) {
        if (words.trim() == asked.value) return@LaunchedEffect
        if (words.isNotBlank()) delay(SEARCH_PAUSE_MS)
        onNew()
        asked.value = words.trim()
    }
    return asked
}
