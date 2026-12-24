package com.netlet.marketplace.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/**
 * What NetLet is drawn in: the shopper's choice in Preferences — Light,
 * Dark, or the phone's own setting — the iPhone's `Appearance`, kept under
 * its key (`netlet.appearance`). **It starts Light until the dark pictures
 * have been looked at**, as the iPhone's does, so a phone set to dark is not
 * handed a dark shop before anybody has seen one.
 */
enum class Appearance(val key: String, val titleKey: String) {
    LIGHT("light", "ios.appearance.light"),
    DARK("dark", "ios.appearance.dark"),
    SYSTEM("system", "ios.appearance.system");

    /** Whether this choice draws dark, given what the phone is set to. */
    fun isDark(phoneIsDark: Boolean) = when (this) {
        LIGHT -> false
        DARK -> true
        SYSTEM -> phoneIsDark
    }

    companion object {
        const val KEY = "netlet.appearance"
        /** Light until the dark pictures are approved; then "Same as the phone". */
        val fallback = LIGHT

        fun from(stored: String?) = entries.firstOrNull { it.key == stored } ?: fallback

        /** Whether the phone itself is set to dark. */
        fun phoneIsDark(context: Context) = phoneIsDark(context.resources.configuration)

        fun phoneIsDark(configuration: android.content.res.Configuration) =
            (configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
    }
}

/**
 * Material's own parts — a sheet's handle, a dialog, a menu, a switch's
 * thumb, a date picker, a spinner — in NetLet's colours, light or dark, so
 * nothing the app draws through Material falls back to its baseline purple
 * or stays light in the dark. Read from `Brand` as it is now.
 */
fun netletColors(dark: Boolean): ColorScheme {
    val common = { scheme: ColorScheme ->
        scheme.copy(
            primary = Brand.control, onPrimary = Color.White,
            primaryContainer = Brand.tint, onPrimaryContainer = Brand.navy,
            secondary = Brand.control, onSecondary = Color.White,
            secondaryContainer = Brand.tint, onSecondaryContainer = Brand.navy,
            tertiary = Brand.orange, onTertiary = Brand.deepNavy,
            background = Brand.ground, onBackground = Brand.ink,
            surface = Brand.surface, onSurface = Brand.ink,
            surfaceVariant = Brand.well, onSurfaceVariant = Brand.muted,
            surfaceTint = Color.Transparent,
            surfaceBright = Brand.surface, surfaceDim = Brand.ground,
            surfaceContainerLowest = Brand.surface, surfaceContainerLow = Brand.surface,
            surfaceContainer = Brand.surface, surfaceContainerHigh = Brand.surface,
            surfaceContainerHighest = Brand.well,
            inverseSurface = Brand.ink, inverseOnSurface = Brand.surface, inversePrimary = Brand.tint,
            outline = Brand.line, outlineVariant = Brand.cardLine,
            error = Brand.danger, onError = Color.White,
            errorContainer = Brand.dangerWash, onErrorContainer = Brand.danger,
            scrim = Color.Black,
        )
    }
    return common(if (dark) darkColorScheme() else lightColorScheme())
}

/**
 * The app's root theme: Material in NetLet's colours for `Brand.dark`, and
 * the status and navigation bars' icons light on a dark page and dark on a
 * light one — the phone's setting alone would leave dark icons on a dark
 * page when the shopper chose Dark on a light phone.
 */
@Composable
fun NetLetTheme(content: @Composable () -> Unit) {
    val dark = Brand.dark
    val colors = remember(dark) { netletColors(dark) }
    val context = LocalContext.current
    LaunchedEffect(dark) {
        val activity = context.findActivity() as? ComponentActivity ?: return@LaunchedEffect
        val transparent = AndroidColor.TRANSPARENT
        val style = if (dark) SystemBarStyle.dark(transparent) else SystemBarStyle.light(transparent, transparent)
        activity.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
        activity.window?.decorView?.setBackgroundColor(Brand.ground.toArgbInt())
    }
    MaterialTheme(colorScheme = colors, content = content)
}

private fun Color.toArgbInt(): Int = android.graphics.Color.argb((alpha * 255).toInt(), (red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt())

private fun Context.findActivity(): Activity? {
    var at: Context? = this
    while (at is ContextWrapper) {
        if (at is Activity) return at
        at = at.baseContext
    }
    return null
}
