package com.netlet.marketplace.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter

/**
 * A box with its label above it and its problem under it — the sign-in
 * form's calm colours: a soft blue-grey that turns white with a navy ring
 * on focus. A problem is said under the box with the press, and leaves with
 * the fix; the button beside it is never greyed out over an empty box.
 */
@Composable
fun LabeledField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    keyboard: KeyboardType = KeyboardType.Text,
    secret: Boolean = false,
    problem: String? = null,
    placeholder: String? = null,
    ltr: Boolean = false,
    focus: FocusRequester? = null,
    /** A fixed start the shopper does not type ("+965"), read left to right with the number in either language. */
    prefix: String? = null,
    /** Off, the box is shown and cannot be typed in (a store's cash limit while cash is off). */
    enabled: Boolean = true,
    /** A search box that asks on the keyboard's Search key (the invoices list), not as it is typed. */
    onSearch: (() -> Unit)? = null,
    /** Words always written right to left (an Arabic name on the English page): the box and its example read from the right, the label stays the page's. */
    rtl: Boolean = false,
    /** Filled by a dropped pin and not changed since: drawn pale orange, the web's `.from-pin`. */
    fromPin: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    Column(if (enabled) modifier else modifier.alpha(0.55f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = inter(14.sp, 600, Brand.ink))
        val writing = if (rtl) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.platform.LocalLayoutDirection.current
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides writing) {
        Box(
            Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(14.dp))
                .background(when { focused -> Brand.surface; fromPin -> Brand.fromPin; else -> CalmField })
                .border(if (focused) 2.dp else 1.dp, when { problem != null -> Brand.danger; focused -> Brand.navy; fromPin -> Brand.fromPinRim; else -> CalmRim }, RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (value.isEmpty() && placeholder != null) Text(placeholder, style = inter(16.sp, 400, Brand.muted), maxLines = 1)
            val field = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
                .semantics { contentDescription = label; if (problem != null) error(problem) }
            val box = @Composable { boxModifier: Modifier ->
                BasicTextField(
                    value = value,
                    onValueChange = onChange,
                    enabled = enabled,
                    singleLine = true,
                    textStyle = inter(16.sp, 400, Brand.ink).let {
                        when {
                            ltr -> it.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr, textAlign = androidx.compose.ui.text.style.TextAlign.Left)
                            rtl -> it.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Rtl, textAlign = androidx.compose.ui.text.style.TextAlign.Right)
                            else -> it
                        }
                    },
                    cursorBrush = SolidColor(Brand.navy),
                    keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = if (onSearch != null) androidx.compose.ui.text.input.ImeAction.Search else androidx.compose.ui.text.input.ImeAction.Default),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { onSearch?.invoke() }),
                    visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
                    modifier = if (focus != null) boxModifier.focusRequester(focus) else boxModifier,
                )
            }
            if (prefix == null) box(field)
            else androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
                androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(prefix, style = inter(16.sp, 500, Brand.body))
                    androidx.compose.foundation.layout.Spacer(Modifier.width(10.dp))
                    box(field)
                }
            }
        }
        }
        if (problem != null) Text(problem, style = inter(13.sp, 500, Brand.danger))
    }
}

val CalmField: androidx.compose.ui.graphics.Color get() = Brand.of(0xFFF5F8FC, 0xFF1A293D)
val CalmRim: androidx.compose.ui.graphics.Color get() = Brand.of(0xFFD6DFEB, 0xFF344256)

/** A choice between two, the sign-in's Sign in | Create account: the chosen half a white pill on a pale sky track. */
@Composable
fun TwoWaySwitch(left: String, right: String, rightChosen: Boolean, onChoose: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(50)).background(Brand.of(0xFFE6EEF8, 0xFF1A283D)).padding(4.dp),
    ) {
        for ((index, label) in listOf(left, right).withIndex()) {
            val on = (index == 1) == rightChosen
            Box(
                Modifier.weight(1f).fillMaxWidth().height(40.dp).clip(RoundedCornerShape(50))
                    .background(if (on) Brand.surface else androidx.compose.ui.graphics.Color.Transparent)
                    .clickable { onChoose(index == 1) },
                contentAlignment = Alignment.Center,
            ) { Text(label, style = inter(15.sp, if (on) 700 else 500, if (on) Brand.navy else Brand.body)) }
        }
    }
}

/** A tick box drawn as the shop's own, the whole row its press. */
@Composable
fun TickRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(8.dp)).clickable { onChange(!checked) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)).background(if (checked) Brand.navyFill else Brand.surface)
                .border(1.5.dp, if (checked) Brand.navyFill else CalmRim, RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center,
        ) { if (checked) Text("✓", style = inter(14.sp, 700, androidx.compose.ui.graphics.Color.White)) }
        Text(label, style = inter(14.sp, 500, Brand.ink), modifier = Modifier.padding(start = 10.dp))
    }
}
