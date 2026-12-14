package com.netlet.marketplace.ui.account

import android.content.Context
import android.content.ContextWrapper
import android.app.Activity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.core.GoogleAsker
import com.netlet.marketplace.core.GoogleFailure
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter

/** The phone's own account picker; a screen test hands over a stand-in, Credential Manager needing a real activity. */
val LocalGoogleAsker = staticCompositionLocalOf<GoogleAsker?> { null }

@Composable
fun rememberGoogleAsker(): GoogleAsker {
    LocalGoogleAsker.current?.let { return it }
    val context = LocalContext.current
    return remember(context) {
        GoogleAsker { server, hashed ->
            val activity = context.activity() ?: throw GoogleFailure.Unavailable
            CredentialAsker(activity).ask(server, hashed)
        }
    }
}

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

/**
 * "Sign in with Google" through Credential Manager: Google's own sheet of the
 * phone's Google accounts (and a way to add one), answering an identity
 * token issued to the web client — which Supabase already lists — with the
 * nonce's hash in it. Google answers only an app whose package and signing
 * key an Android client in the same project names (docs/SUPABASE-AUTH.md).
 */
private class CredentialAsker(private val activity: Activity) : GoogleAsker {
    override suspend fun ask(serverClientId: String, hashedNonce: String): String? {
        val option = GetSignInWithGoogleOption.Builder(serverClientId).setNonce(hashedNonce).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        return try {
            val credential = CredentialManager.create(activity).getCredential(activity, request).credential
            if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                GoogleIdTokenCredential.createFrom(credential.data).idToken
            } else {
                throw GoogleFailure.Failed
            }
        } catch (closed: GetCredentialCancellationException) {
            null
        } catch (none: NoCredentialException) {
            throw GoogleFailure.Unavailable
        } catch (refused: GetCredentialException) {
            throw GoogleFailure.Failed
        } catch (unreadable: GoogleIdTokenParsingException) {
            throw GoogleFailure.Failed
        }
    }
}

/** A line, "or", a line — between the form's own button and the other ways in (the web's and the iPhone's `OrDivider`). */
@Composable
fun OrDivider() {
    val app = LocalApp.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.weight(1f).height(1.dp).background(Brand.cardLine))
        Text(app.t("auth.or"), style = inter(13.sp, 500, Brand.muted))
        Box(Modifier.weight(1f).height(1.dp).background(Brand.cardLine))
    }
}

/**
 * "Continue with Google", drawn to Google's branding rules as the website's
 * and the iPhone's are: white, a grey rim, Google's four-colour G, the words
 * beside it, the height of the form's own button — the same in dark mode.
 */
@Composable
fun GoogleButton(working: Boolean, onClick: () -> Unit) {
    val app = LocalApp.current
    val label = app.t("auth.continueWithGoogle")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 50.dp).clip(RoundedCornerShape(50)).background(Color.White)
            .border(1.dp, Color(0xFF747775), RoundedCornerShape(50))
            .clickable(enabled = !working, onClick = onClick)
            .clearAndSetSemantics { role = Role.Button; contentDescription = label }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        if (working) CircularProgressIndicator(Modifier.size(18.dp), color = Color(0xFF1F1F1F), strokeWidth = 2.dp)
        else GoogleMark(Modifier.size(18.dp))
        Text(label, style = inter(15.sp, 600, Color(0xFF1F1F1F)), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Google's G, in its four colours, on a 48 grid — the iPhone's `GoogleMark`. Never mirrored: it is a letter. */
@Composable
fun GoogleMark(modifier: Modifier = Modifier) {
    val parts = remember { GOOGLE_PARTS.map { (d, colour) -> PathParser().parsePathString(d).toPath() to colour } }
    // A canvas is never mirrored on the Arabic page, so the G stays a G.
    Canvas(modifier) {
        val unit = minOf(size.width, size.height) / 48f
        scale(unit, unit, pivot = Offset.Zero) {
            for ((path, colour) in parts) drawPath(path, colour)
        }
    }
}

private val GOOGLE_PARTS = listOf(
    "M 24 9.5 C 27.54 9.5 30.71 10.72 33.21 13.1 L 40.06 6.25 C 35.9 2.38 30.47 0 24 0 C 14.62 0 6.51 5.38 2.56 13.22 L 10.54 19.41 C 12.43 13.72 17.74 9.5 24 9.5 Z" to Color(0xFFEA4335),
    "M 46.98 24.55 C 46.98 22.98 46.83 21.46 46.6 20 L 24 20 L 24 29.02 L 36.94 29.02 C 36.36 31.98 34.68 34.5 32.16 36.2 L 39.89 42.2 C 44.4 38.02 46.98 31.84 46.98 24.55 Z" to Color(0xFF4285F4),
    "M 10.53 28.59 C 10.05 27.14 9.77 25.6 9.77 24 C 9.77 22.4 10.04 20.86 10.53 19.41 L 2.55 13.22 C 0.92 16.46 0 20.12 0 24 C 0 27.88 0.92 31.54 2.56 34.78 L 10.53 28.59 Z" to Color(0xFFFBBC05),
    "M 24 48 C 30.48 48 35.93 45.87 39.89 42.19 L 32.16 36.19 C 30.01 37.64 27.24 38.49 24 38.49 C 17.74 38.49 12.43 34.27 10.53 28.58 L 2.55 34.77 C 6.51 42.62 14.62 48 24 48 Z" to Color(0xFF34A853),
)
