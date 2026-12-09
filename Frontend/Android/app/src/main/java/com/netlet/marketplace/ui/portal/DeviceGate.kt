package com.netlet.marketplace.ui.portal

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.DeviceAccessAnswer
import com.netlet.marketplace.model.DeviceGateWords
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.net.DeviceApi
import com.netlet.marketplace.ui.account.shopDateTime
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * What the portal shows an account whose rights are held back on this
 * install — the iPhone's `DeviceGateView`, the web's `DeviceGate`
 * (`Shared/auth/adminDevice.ts`), on the owner's word: "only authorised
 * devices get access to the admin panel". Nothing of the portal is drawn,
 * only where this install stands and the one thing that can be done about it:
 * wait for the owner (asked again every five seconds, so the portal opens by
 * itself once they approve), ask if it has not asked yet, or — for the owner —
 * authorise it with a code emailed to the owner's own address.
 */
@Composable
fun DeviceGate(onAuthorised: suspend () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var answer by remember { mutableStateOf<DeviceAccessAnswer?>(null) }
    var failed by remember { mutableStateOf<ApiError?>(null) }
    var refusal by remember { mutableStateOf<String?>(null) }
    var asking by remember { mutableStateOf(false) }
    /** Bumped to start watching again: after asking, or a read that failed. */
    var round by remember { mutableIntStateOf(0) }

    suspend fun read(): DeviceAccessAnswer? = try {
        app.client.call(DeviceApi.access).also { answer = it; failed = null }
    } catch (failure: Throwable) {
        if (failure is kotlinx.coroutines.CancellationException) throw failure
        if (answer == null) failed = failure.asApiError()
        null
    }

    LaunchedEffect(round) {
        // Opening the portal is asking: an install that has not asked yet asks at once.
        val first = read()
        if (first?.access == "none" && first.applies == true) {
            try { app.client.call(DeviceApi.request) } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
            }
        }
        while (true) {
            val now = read() ?: answer ?: return@LaunchedEffect
            if (now.access == "trusted" || !now.heldBack) {
                onAuthorised()
                return@LaunchedEffect
            }
            if (now.access != "pending") return@LaunchedEffect
            delay(5_000)
        }
    }

    val shown = answer
    when {
        shown != null -> Column(PortalCard.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val state = shown.gateState
            val refused = state == "denied" || state == "revoked"
            ShieldMark(refused = refused, closed = state == "closed")
            Text(app.t(DeviceGateWords.title(state)), style = inter(20.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
            Text(app.t(DeviceGateWords.body(state)), style = inter(15.sp, 400, Brand.body))
            shown.deviceName?.let { name ->
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.tint).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("${app.t("devices.thisDevice")}: ⁨$name⁩", style = inter(14.sp, 600, Brand.navy))
                    if (state == "pending") shown.requestedAt?.let { asked ->
                        Text("${app.t("devices.askedAt")}: ${shopDateTime(asked, app.language)}", style = inter(13.sp, 400, Brand.muted))
                    }
                }
            }
            if (state == "pending") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(Modifier.size(16.dp), color = Brand.muted, strokeWidth = 2.dp)
                    Text(app.t("devices.waitingLive"), style = inter(13.sp, 400, Brand.muted))
                }
                if (shown.owner == true) OwnerDeviceCode(onAuthorised)
            }
            if (state == "none") {
                NavyButton(app.t("devices.askButton"), Modifier.fillMaxWidth(), enabled = !asking) {
                    asking = true
                    scope.launch {
                        try {
                            app.client.call(DeviceApi.request)
                            refusal = null
                            round += 1
                        } catch (failure: Throwable) {
                            if (failure is kotlinx.coroutines.CancellationException) throw failure
                            refusal = (failure as? ApiError)?.sayKey ?: "error.serverProblem"
                        } finally { asking = false }
                    }
                }
                refusal?.let { Text(app.t(it), style = inter(13.sp, 500, Brand.danger)) }
            }
        }
        failed != null -> LoadFailed(failed!!) { round += 1 }
        else -> Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Brand.navy)
        }
    }
}

/** The owner's own install: a code to the owner's address, sent by itself on the sixth digit. */
@Composable
private fun OwnerDeviceCode(onAuthorised: suspend () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var sentTo by remember { mutableStateOf<String?>(null) }
    var code by remember { mutableStateOf("") }
    var lastTried by remember { mutableStateOf("") }
    var refusal by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }

    fun send() {
        working = true
        scope.launch {
            try {
                sentTo = app.client.call(DeviceApi.codeStart).email
                refusal = null
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                refusal = (failure as? ApiError)?.sayKey ?: "error.serverProblem"
            } finally { working = false }
        }
    }

    fun verify(digits: String) {
        if (digits.length != 6) {
            refusal = if (digits.isEmpty()) "auth.codeRequired" else "auth.codeShape"
            return
        }
        working = true
        scope.launch {
            try {
                app.client.call(DeviceApi.codeVerify, DeviceApi.Code(digits))
                refusal = null
                onAuthorised()
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                refusal = (failure as? ApiError)?.sayKey ?: "error.serverProblem"
            } finally { working = false }
        }
    }

    Column(
        Modifier.fillMaxWidth().border(1.dp, Brand.cardLine, RoundedCornerShape(12.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val to = sentTo
        if (to != null) {
            Text(app.t("devices.codeSentTo", "email" to "⁨$to⁩"), style = inter(14.sp, 400, Brand.body))
            LabeledField(
                app.t("auth.codeLabel"),
                code,
                { typed ->
                    code = DeviceGateWords.code(typed)
                    if (refusal == "auth.codeWrong") refusal = null
                    if (code.length == 6 && code != lastTried && !working) {
                        lastTried = code
                        verify(code)
                    }
                },
                keyboard = KeyboardType.NumberPassword,
                problem = refusal?.let { app.t(it) },
                ltr = true,
            )
            NavyButton(app.t("devices.authoriseButton"), Modifier.fillMaxWidth(), enabled = !working) { verify(code) }
            OutlineButton(app.t("auth.resendCode"), enabled = !working) { send() }
        } else {
            Text(app.t("devices.ownerCodeNote"), style = inter(14.sp, 400, Brand.body))
            NavyButton(app.t("devices.emailMeCode"), Modifier.fillMaxWidth(), enabled = !working) { send() }
            refusal?.let { Text(app.t(it), style = inter(13.sp, 500, Brand.danger)) }
        }
    }
}

/** A shield in a circle: a tick while it waits or is fine, a cross once turned away, a mark before 0079. */
@Composable
private fun ShieldMark(refused: Boolean, closed: Boolean) {
    val ink = if (refused) Brand.danger else Brand.navy
    val ground = if (refused) Brand.danger.copy(alpha = 0.1f) else Brand.tint
    Box(Modifier.size(48.dp).clip(CircleShape).background(ground).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(26.dp)) {
            val w = size.width
            val h = size.height
            val stroke = Stroke(width = w * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val shield = Path().apply {
                moveTo(w * 0.5f, h * 0.06f)
                lineTo(w * 0.88f, h * 0.2f)
                cubicTo(w * 0.88f, h * 0.58f, w * 0.72f, h * 0.82f, w * 0.5f, h * 0.95f)
                cubicTo(w * 0.28f, h * 0.82f, w * 0.12f, h * 0.58f, w * 0.12f, h * 0.2f)
                close()
            }
            drawPath(shield, ink, style = stroke)
            when {
                refused -> {
                    drawLine(ink, Offset(w * 0.37f, h * 0.38f), Offset(w * 0.63f, h * 0.64f), stroke.width, StrokeCap.Round)
                    drawLine(ink, Offset(w * 0.63f, h * 0.38f), Offset(w * 0.37f, h * 0.64f), stroke.width, StrokeCap.Round)
                }
                closed -> {
                    drawLine(ink, Offset(w * 0.5f, h * 0.32f), Offset(w * 0.5f, h * 0.56f), stroke.width, StrokeCap.Round)
                    drawCircle(ink, stroke.width * 0.6f, Offset(w * 0.5f, h * 0.7f))
                }
                else -> {
                    val tick = Path().apply {
                        moveTo(w * 0.35f, h * 0.5f)
                        lineTo(w * 0.46f, h * 0.61f)
                        lineTo(w * 0.66f, h * 0.39f)
                    }
                    drawPath(tick, ink, style = stroke)
                }
            }
        }
    }
}
