package com.netlet.marketplace.app

import android.graphics.BitmapFactory
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.netlet.marketplace.net.Procedure
import com.netlet.marketplace.net.TrpcClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/** Whether the shop keeps profile photos, and the account's own photo's address, if any (`customer.photo.get`). */
@Serializable
data class ProfilePhotoInfo(val ready: Boolean = false, val url: String? = null)

object ProfilePhotoApi {
    val get = Procedure.query("customer.photo.get", ProfilePhotoInfo.serializer())
    val remove = Procedure.mutation("customer.photo.remove", ProfilePhotoInfo.serializer())

    /** The photo goes up as its own bytes, not JSON; the route answers `{ error }` when it refuses one. */
    const val UPLOAD = "/api/media/profile"
}

/**
 * The account's profile photo (`Shared/commerce/profilePhoto.ts`), the
 * iPhone's `ProfilePhotoModel`: held by the app model, so the account's card
 * and "Your profile" draw the same one.
 *
 * The picture is read with the session cookie from its owner's own route
 * (`GET /api/profile/photo/<id>`, which answers nobody else) and kept in
 * memory only — never on disk — and forgotten at sign-out, so the next person
 * on the phone never sees it. `ready` is false until the shop keeps photos
 * (migration 0076), and nothing is offered then.
 */
class ProfilePhotoModel(private val client: TrpcClient) {
    var ready by mutableStateOf(false)
        private set
    var image by mutableStateOf<ImageBitmap?>(null)
        private set
    var saving by mutableStateOf(false)
        private set
    private var shownUrl by mutableStateOf<String?>(null)

    val hasPhoto: Boolean get() = shownUrl != null

    /** Reads whether the shop keeps photos and the account's own; a read that fails leaves what is shown. */
    suspend fun load() {
        val info = try {
            client.call(ProfilePhotoApi.get)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            return
        }
        ready = info.ready
        show(info.url)
    }

    private suspend fun show(url: String?) {
        if (url == shownUrl && (url == null || image != null)) return
        shownUrl = url
        if (url == null) { image = null; return }
        val bytes = try {
            client.fetchFile(url, "media.failed").bytes
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            null
        }
        // A later answer may have moved on while this one was on its way.
        if (shownUrl != url) return
        image = bytes?.let { decode(it) }
    }

    /** Sends the prepared square and shows it at once, without asking for it back. */
    suspend fun save(jpeg: ByteArray, picture: ImageBitmap) {
        saving = true
        try {
            val info = client.postFile(ProfilePhotoApi.UPLOAD, "image/jpeg", jpeg, emptyMap(), "media.failed", ProfilePhotoInfo.serializer())
            ready = info.ready
            shownUrl = info.url
            image = if (info.url == null) null else picture
        } finally {
            saving = false
        }
    }

    suspend fun remove() {
        saving = true
        try {
            val info = client.call(ProfilePhotoApi.remove)
            ready = info.ready
            shownUrl = null
            image = null
        } finally {
            saving = false
        }
    }

    fun signedOut() {
        ready = false
        shownUrl = null
        image = null
    }

    companion object {
        suspend fun decode(bytes: ByteArray): ImageBitmap? = withContext(Dispatchers.Default) {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }
    }
}
