package com.netlet.marketplace.app

import com.netlet.marketplace.net.ApiError

/**
 * A read in one of its four states. A failed read is never drawn as an empty
 * list: a page says what could not be loaded and offers to try again, the
 * web's `QueryGate` rule.
 */
sealed interface LoadState<out T> {
    data object Idle : LoadState<Nothing>
    data object Loading : LoadState<Nothing>
    data class Loaded<T>(val data: T) : LoadState<T>
    data class Failed(val error: ApiError) : LoadState<Nothing>

    val value: T? get() = (this as? Loaded<T>)?.data
}

fun Throwable.asApiError(): ApiError = this as? ApiError ?: ApiError.Offline(this)
