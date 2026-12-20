package com.netlet.marketplace.ui.account

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.netlet.marketplace.BuildConfig
import com.netlet.marketplace.core.CaptchaRules
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.model.User
import com.netlet.marketplace.core.GoogleFailure
import com.netlet.marketplace.core.GoogleNonce
import com.netlet.marketplace.net.AccountApi
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.TickRow
import com.netlet.marketplace.ui.components.TwoWaySwitch
import com.netlet.marketplace.ui.components.assetBitmap
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll

/**
 * Signing in, the website's one form: "Welcome to NetLet" over the Sign in |
 * Create account switch, the boxes and one button. Signing in is by the
 * password or by a one-time code emailed, the shopper's choice; creating an
 * account proves the address first — a 6-digit code is emailed and the
 * account is made only when it comes back. Problems are said under their
 * boxes with the press.
 */
@Composable
fun AuthScreen(onDone: (User) -> Unit = {}) {
    val app = LocalApp.current
    var register by rememberSaveable { mutableStateOf(false) }
    /** How signing in goes: "password", "code" or "biometric", the last chosen kept on the phone (the iPhone's and the web's). */
    var method by rememberSaveable { mutableStateOf(app.signInMethod()) }
    /** The key this phone holds for the typed address, while NetLet still holds it too. */
    var biometricKey by remember { mutableStateOf<String?>(null) }
    /** A challenge fetched with that check, used for a press within 90 seconds (`BIOMETRIC_CHALLENGE_MS` is two minutes). */
    var pendingChallenge by remember { mutableStateOf<Triple<String, String, Long>?>(null) }
    val asker = rememberBiometricAsker()
    val byBiometric = !register && method == "biometric" && biometricKey != null
    val byCode = method == "code"
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var remember by rememberSaveable { mutableStateOf(true) }
    var tried by remember { mutableStateOf(false) }
    var refusal by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    /** Which code is awaited: none, the sign-up's ("verify") or a sign-in's ("signIn"). */
    var step by rememberSaveable { mutableStateOf<String?>(null) }
    /** The ticket for the authenticator app's code, once a door answered that the account has two-step on. */
    var secondStep by rememberSaveable { mutableStateOf<String?>(null) }
    var captchaKey by remember { mutableStateOf<String?>(null) }
    var captcha by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    // The tutorial's Create account or Sign in opens the form in that mode.
    LaunchedEffect(app.authModePreset) {
        val preset = app.authModePreset ?: return@LaunchedEffect
        register = preset
        step = null
        tried = false
        refusal = null
        app.authModePreset = null
    }
    LaunchedEffect(register) {
        if (register) captchaKey = runCatching { app.client.call(AccountApi.signupOptions).captchaSiteKey }.getOrNull()
    }
    /** What the app hands Google, only while the server says Android can sign in with Google — no button that cannot. */
    var googleServer by remember { mutableStateOf<String?>(null) }
    val google = rememberGoogleAsker()
    LaunchedEffect(Unit) {
        googleServer = runCatching { app.client.call(AccountApi.providers).google.android }.getOrNull()
    }
    // Whether this phone holds a key for the address, and, a moment after the typing stops,
    // whether NetLet still holds it — so nobody learns from the form whether an address has an account.
    LaunchedEffect(email, register) {
        val address = email.trim()
        val found = if (register || address.isEmpty() || app.biometrics.state != com.netlet.marketplace.core.BiometricState.READY) null else app.biometrics.keyId(address)
        biometricKey = found
        if (found == null) return@LaunchedEffect
        kotlinx.coroutines.delay(600)
        val answer = runCatching { app.client.call(AccountApi.biometricChallenge, AccountApi.BiometricKeyInput(found)) }.getOrNull() ?: return@LaunchedEffect
        if (answer.active) {
            pendingChallenge = Triple(found, answer.challenge, System.currentTimeMillis())
        } else if (biometricKey == found) {
            app.biometrics.forget(address)
            biometricKey = null
        }
    }
    val emailProblem = when {
        email.isBlank() -> app.t("auth.emailRequired")
        !Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]{2,}$").matches(email.trim()) -> app.t("auth.emailInvalid")
        else -> null
    }
    val verdict = app.passwords.check(password)
    val passwordProblem = when {
        register && com.netlet.marketplace.core.PasswordRules.Rule.LENGTH in verdict.unmet -> app.t("auth.passwordNeedsRules")
        register && !verdict.acceptable -> app.t("auth.passwordTooWeak")
        !register && !byCode && !byBiometric && password.isEmpty() -> app.t("auth.passwordRequired")
        else -> null
    }

    fun said(failure: Throwable): String = app.t((failure as? ApiError)?.sayKey ?: "error.serverProblem")

    /** A door that answered "the authenticator's code next" goes to the second step, as every door on the website and the iPhone does. */
    fun tookSecondStep(failure: Throwable): Boolean {
        val ticket = (failure as? ApiError.TwoStepNeeded)?.ticket ?: return false
        step = null
        refusal = null
        secondStep = ticket
        return true
    }

    /**
     * A challenge from the server, the fingerprint or face (the key signs only
     * after it), and the signature back. Closing the prompt says nothing; a key
     * NetLet no longer holds is forgotten here, and one the phone's enrolled set
     * changed under is put away for "Set up again" (the iPhone's `signInWithFaceID`).
     */
    fun signInWithBiometric() {
        val keyId = biometricKey ?: return
        val address = email.trim()
        busy = true
        scope.launch {
            try {
                val held = pendingChallenge?.takeIf { it.first == keyId && System.currentTimeMillis() - it.third < 90_000 }
                pendingChallenge = null
                val started = held?.let { AccountApi.BiometricChallenge(it.second, true) }
                    ?: app.client.call(AccountApi.biometricChallenge, AccountApi.BiometricKeyInput(keyId))
                if (!started.active) {
                    app.biometrics.forget(address)
                    biometricKey = null
                    refusal = app.t("android.biometric.off")
                    return@launch
                }
                val signature = app.biometrics.sign(address, started.challenge, asker, app.t("ios.biometric.prompt"), app.t("common.cancel"))
                finish(app, app.client.call(AccountApi.biometricSignIn, AccountApi.BiometricSignIn(keyId, started.challenge, signature, remember)), onDone)
            } catch (failure: com.netlet.marketplace.core.BiometricFailure) {
                when (failure) {
                    com.netlet.marketplace.core.BiometricFailure.Cancelled -> Unit
                    com.netlet.marketplace.core.BiometricFailure.Changed -> {
                        app.biometrics.retire(address)
                        biometricKey = null
                        refusal = app.t("android.biometric.changed")
                    }
                    com.netlet.marketplace.core.BiometricFailure.Failed -> refusal = app.t("auth.faceIdFailed")
                    com.netlet.marketplace.core.BiometricFailure.Unavailable -> refusal = app.t("android.biometric.unavailable")
                }
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                if (tookSecondStep(failure)) return@launch
                val key = (failure as? ApiError)?.sayKey ?: "error.serverProblem"
                if (key == "auth.faceIdOff") {
                    app.biometrics.forget(address)
                    biometricKey = null
                }
                refusal = app.t(AppModel.biometricSayKey(key))
            } finally {
                busy = false
            }
        }
    }

    /**
     * Continue with Google, the website's and the iPhone's: the phone's own
     * account picker hands a token for the nonce's hash, and the server signs
     * in or opens the account through Supabase (`providerSignIn`). Closing the
     * picker says nothing.
     */
    fun signInWithGoogle(server: String) {
        if (busy) return
        refusal = null
        scope.launch {
            val nonce = GoogleNonce.make()
            val token = try {
                google.ask(server, GoogleNonce.hashed(nonce))
            } catch (failure: GoogleFailure) {
                refusal = app.t(if (failure is GoogleFailure.Unavailable) "auth.googleUnavailable" else "auth.googleRefused")
                return@launch
            } ?: return@launch
            busy = true
            try {
                finish(app, app.client.call(AccountApi.googleSignIn, AccountApi.ProviderSignIn(token, nonce, remember)), onDone)
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                if (tookSecondStep(failure)) return@launch
                refusal = said(failure)
            } finally {
                busy = false
            }
        }
    }

    fun submit() {
        tried = true
        refusal = null
        if (byBiometric) {
            if (emailProblem == null) signInWithBiometric()
            return
        }
        if (emailProblem != null || (!byCode || register) && passwordProblem != null) return
        busy = true
        scope.launch {
            try {
                val address = email.trim()
                when {
                    register -> {
                        app.client.call(AccountApi.register, AccountApi.Register(address, password, name.trim().ifEmpty { null }, captcha))
                        step = "verify"
                    }
                    byCode -> {
                        app.client.call(AccountApi.codeStart, AccountApi.Email(address))
                        step = "signIn"
                    }
                    else -> {
                        try {
                            finish(app, app.client.call(AccountApi.signIn, AccountApi.SignIn(address, password, remember)), onDone)
                        } catch (failure: ApiError.Server) {
                            // A sign-up nobody confirmed goes to the code step, the website's rule.
                            if (failure.key == "auth.emailNotConfirmed" || failure.key == "auth.unconfirmed") step = "verify" else throw failure
                        }
                    }
                }
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                if (tookSecondStep(failure)) return@launch
                refusal = said(failure)
                captcha = null
            } finally {
                busy = false
            }
        }
    }

    // The page round it scrolls: a scrolling form inside a scrolling page is measured with no height and fails.
    Column(Modifier.fillMaxWidth().background(Brand.ground)) {
        Box(Modifier.fillMaxWidth().height(200.dp)) {
            assetBitmap(app.reference.assets.heroSlides.firstOrNull())?.let {
                Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        Column(
            Modifier.offset(y = (-24).dp).fillMaxWidth().clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).background(Brand.surface)
                .padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val ticket = secondStep
            if (ticket != null) {
                SecondStep(
                    ticket,
                    onBack = {
                        secondStep = null
                        password = ""
                        tried = false
                    },
                ) { user ->
                    secondStep = null
                    finish(app, user, onDone)
                }
                return@Column
            }
            val awaiting = step
            if (awaiting != null) {
                CodeStep(
                    email = email.trim(),
                    signIn = awaiting == "signIn",
                    onBack = { step = null },
                ) { code ->
                    val address = email.trim()
                    try {
                        finish(
                            app,
                            if (awaiting == "signIn") app.client.call(AccountApi.codeSignIn, AccountApi.CodeSignIn(address, code, remember))
                            else app.client.call(AccountApi.verifyEmail, AccountApi.Verify(address, password, code, name.trim().ifEmpty { null }, remember)),
                            onDone,
                        )
                    } catch (failure: ApiError.TwoStepNeeded) {
                        tookSecondStep(failure)
                    }
                }
                return@Column
            }
            Text(app.t("auth.welcome"), style = inter(26.sp, 700, Brand.ink))
            TwoWaySwitch(app.t("auth.signInTitle"), app.t("auth.modeRegister"), register) { register = it; tried = false; refusal = null }
            if (register) LabeledField(app.t("auth.name"), name, { name = it })
            LabeledField(app.t("auth.email"), email, { email = it }, keyboard = KeyboardType.Email, problem = if (tried) emailProblem else null, ltr = true)
            if (!register) {
                Text(app.t("auth.methodLabel"), style = inter(14.sp, 600, Brand.ink))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    fun choose(chosen: String) { method = chosen; app.rememberSignInMethod(chosen); tried = false; refusal = null }
                    MethodTile(app.t("auth.methodPassword"), !byCode && !byBiometric, Modifier.weight(1f)) { choose("password") }
                    MethodTile(app.t("auth.methodCode"), byCode, Modifier.weight(1f)) { choose("code") }
                    // Only where this phone holds a key for the address typed.
                    if (biometricKey != null) MethodTile(app.t("android.biometric.name"), byBiometric, Modifier.weight(1f)) { choose("biometric") }
                }
                if (byCode) Text(app.t("auth.methodCodeNote"), style = inter(13.sp, 400, Brand.body))
                if (byBiometric) Text(app.t("android.biometric.methodNote"), style = inter(13.sp, 400, Brand.body))
            }
            if (register || !byCode && !byBiometric) {
                LabeledField(app.t("auth.password"), password, { password = it }, keyboard = KeyboardType.Password, secret = true, problem = if (tried) passwordProblem else null, ltr = true)
                if (register) com.netlet.marketplace.ui.components.PasswordMeter(password)
            }
            if (!register) TickRow(app.t("auth.remember"), remember) { remember = it }
            val key = captchaKey
            if (register && key != null) Captcha(key, app) { captcha = it }
            refusal?.let { Text(it, style = inter(14.sp, 500, Brand.danger)) }
            NavyButton(
                when {
                    busy -> app.t("auth.signingIn")
                    register -> app.t("auth.continue")
                    byCode -> app.t("auth.sendSignInCode")
                    byBiometric -> app.t("android.biometric.signIn")
                    else -> app.t("auth.signInTitle")
                },
                Modifier.fillMaxWidth(),
                enabled = !busy,
                onClick = ::submit,
            )
            // What happens next, said once, quietly.
            if (register) Text(app.t("auth.codeWillBeSent"), style = inter(13.sp, 400, Brand.muted), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            // The other way in, under an "or" — one door for signing in and opening an account.
            googleServer?.let { server ->
                OrDivider()
                GoogleButton(working = busy) { signInWithGoogle(server) }
            }
            // What continuing agrees to, for either button.
            if (register) AgreeLine()
        }
    }
}


/**
 * "By continuing, you agree to NetLet's Terms of use and Privacy policy",
 * each a link that opens the document over the form, so reading it loses
 * nothing typed (the iPhone's `agreeLine`).
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun AgreeLine() {
    val app = LocalApp.current
    var reading by remember { mutableStateOf<String?>(null) }
    val marker = "\u2063"
    val parts = app.t("auth.agreeTerms", "terms" to marker, "privacy" to marker).split(marker)
    val text = buildAnnotatedString {
        append(parts.getOrElse(0) { "" })
        listOf("terms" to "footer.terms", "privacy" to "footer.privacy").forEachIndexed { index, (document, label) ->
            if (parts.size > index + 1) {
                withLink(
                    LinkAnnotation.Clickable(document, TextLinkStyles(SpanStyle(color = Brand.navy, fontWeight = FontWeight.SemiBold, textDecoration = TextDecoration.Underline))) {
                        reading = document
                    },
                ) { append(app.t(label)) }
                append(parts[index + 1])
            }
        }
    }
    Text(text, style = inter(13.sp, 400, Brand.muted), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    reading?.let { document ->
        val sheet = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
        androidx.compose.material3.ModalBottomSheet(onDismissRequest = { reading = null }, sheetState = sheet, containerColor = Brand.ground) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
                LegalContentView(document)
            }
        }
    }
}

private suspend fun finish(app: AppModel, user: User, onDone: (User) -> Unit) {
    app.session.signedIn(user)
    onDone(user)
}

@Composable
private fun MethodTile(label: String, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.heightIn(min = 56.dp).clip(RoundedCornerShape(14.dp)).background(if (chosen) Brand.tint else Brand.surface)
            .border(if (chosen) 2.dp else 1.dp, if (chosen) Brand.navy else Brand.line, RoundedCornerShape(14.dp))
            .selectable(selected = chosen, role = androidx.compose.ui.semantics.Role.RadioButton, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = inter(14.sp, if (chosen) 700 else 500, Brand.navy), textAlign = TextAlign.Center) }
}

/** The emailed code: six digits in one box, sent by itself on the sixth, Arabic digits read as digits. */
@Composable
private fun CodeStep(email: String, signIn: Boolean, onBack: () -> Unit, send: suspend (String) -> Unit) {
    val app = LocalApp.current
    var code by rememberSaveable { mutableStateOf("") }
    var refusal by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun check() {
        if (code.length != 6) { refusal = app.t("auth.codeRequired"); return }
        busy = true
        refusal = null
        scope.launch {
            try { send(code) } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                refusal = app.t((failure as? ApiError)?.sayKey ?: "error.serverProblem")
            } finally { busy = false }
        }
    }
    Text(app.t("auth.verifyTitle"), style = inter(26.sp, 700, Brand.ink))
    Text(app.t(if (signIn) "auth.signInCodeBody" else "auth.verifyBody", "email" to email), style = inter(15.sp, 400, Brand.body))
    LabeledField(
        app.t("auth.codeLabel"),
        code,
        { typed ->
            code = typed.map { if (it in '٠'..'٩') '0' + (it - '٠') else it }.filter { it.isDigit() }.joinToString("").take(6)
            if (code.length == 6 && !busy) check()
        },
        keyboard = KeyboardType.NumberPassword,
        problem = refusal,
        ltr = true,
    )
    NavyButton(if (busy) app.t("auth.verifying") else app.t(if (signIn) "auth.verifySignIn" else "auth.verifyCreate"), Modifier.fillMaxWidth(), enabled = !busy, onClick = ::check)
    if (signIn) {
        Text(app.t("auth.usePasswordInstead"), style = inter(15.sp, 600, Brand.navy), modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onBack).padding(8.dp))
    }
    Spacer(Modifier.height(4.dp))
}

/** Google's "I'm not a robot", in a web view of its own on NetLet's address, when the shop asks for it. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun Captcha(siteKey: String, app: AppModel, onToken: (String?) -> Unit) {
    val key = siteKey.filter { it.isLetterOrDigit() || it == '-' || it == '_' }
    val page = """
        <!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
        <script src="https://www.google.com/recaptcha/api.js?hl=${app.language.code}" async defer></script>
        </head><body style="margin:0;background:transparent;display:flex;justify-content:center">
        <div class="g-recaptcha" data-sitekey="$key" data-callback="done" data-expired-callback="lapsed" data-error-callback="lapsed"></div>
        <script>function done(t){ NetLet.token(t); } function lapsed(){ NetLet.token(""); }</script></body></html>
    """.trimIndent()
    AndroidView(
        factory = { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = true
                // Nothing on the phone and no new window: the box is Google's widget alone.
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.setSupportMultipleWindows(false)
                settings.javaScriptCanOpenWindowsAutomatically = false
                setBackgroundColor(0)
                // Only the page itself and Google's own frames load (`CaptchaRules`), so
                // nothing else ever runs beside the bridge below.
                webViewClient = CaptchaClient(BuildConfig.API_BASE_URL)
                addJavascriptInterface(object {
                    @JavascriptInterface fun token(value: String) { post { onToken(CaptchaRules.token(value)) } }
                }, "NetLet")
                loadDataWithBaseURL(BuildConfig.API_BASE_URL, page, "text/html", "utf-8", null)
            }
        },
        modifier = Modifier.fillMaxWidth().height(84.dp),
    )
}

/** Refuses every load the captcha box was not made for (`CaptchaRules.allows`). */
internal class CaptchaClient(private val origin: String) : WebViewClient() {
    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
        !CaptchaRules.allows(request.url?.toString(), request.isForMainFrame, origin)
}
