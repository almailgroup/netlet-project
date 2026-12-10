package com.netlet.marketplace.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.netlet.marketplace.model.User
import com.netlet.marketplace.net.AccountApi
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.net.TrpcClient

/**
 * Who is signed in. A failed check is never "signed out": a shopper whose
 * phone was offline at launch is told the account could not be reached, and
 * asked again, rather than shown a sign-in form for an account they are in
 * (`useAuth`'s `unknown`, the iPhone's `unreachable`).
 */
class SessionModel(
    private val client: TrpcClient,
    private val cart: CartModel,
    private val saved: SavedModel,
    private val reminders: RemindersModel,
    /** Whether checkout is on screen: a sign-in there keeps the account's own lines out of that order. */
    private val atCheckout: () -> Boolean = { false },
    /** What a sign-out ends on this phone: the app lock, so the next person is not held behind somebody else's. */
    private val afterSignOut: () -> Unit = {},
    /** What waits on a sign-in: a guest's Notify me. */
    private val afterSignIn: suspend () -> Unit = {},
) {
    sealed interface State {
        data object Checking : State
        data object SignedOut : State
        data object Unreachable : State
        data class SignedIn(val user: User) : State
    }

    var state by mutableStateOf<State>(State.Checking)
        private set

    val user: User? get() = (state as? State.SignedIn)?.user

    suspend fun restore() {
        state = try {
            client.call(AccountApi.me)?.let { State.SignedIn(it) } ?: State.SignedOut
        } catch (failure: ApiError) {
            if (failure is ApiError.Server && failure.status in 400..499) State.SignedOut else State.Unreachable
        }
        if (state is State.SignedIn) {
            bringBagIn()
            saved.adoptAccount()
            reminders.load()
        }
    }

    /** After any sign-in: the account takes this device's bag in, and the device keeps the bag the account answers with. */
    suspend fun signedIn(user: User) {
        state = State.SignedIn(user)
        bringBagIn()
        saved.adoptAccount()
        reminders.load()
        afterSignIn()
    }

    fun renamed(user: User) {
        if (state is State.SignedIn) state = State.SignedIn(user)
    }

    private suspend fun bringBagIn() {
        val answer = runCatching { client.call(AccountApi.updateProfile, AccountApi.ProfileUpdate(cartId = cart.id)) }.getOrNull()
        answer?.cartId?.let { cart.adopt(it, answer.merged, atCheckout()) }
    }

    suspend fun signOut() {
        runCatching { client.call(AccountApi.signOut) }
        cart.forget()
        saved.signedOut()
        reminders.signedOut()
        state = State.SignedOut
        afterSignOut()
    }
}
