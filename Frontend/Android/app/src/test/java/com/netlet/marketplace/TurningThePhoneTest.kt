package com.netlet.marketplace

import android.content.ComponentName
import android.content.Context
import android.content.pm.ActivityInfo
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Turning the phone, dark mode coming on at sunset and a bigger text size
 * each started the screen again by Android's default, and with it went every
 * form half filled in, a chosen filter and an open sheet. The app is drawn in
 * Compose, which lays itself out again without that.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TurningThePhoneTest {
    @Test fun theScreenIsNotStartedAgain() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val handled = context.packageManager.getActivityInfo(ComponentName(context, MainActivity::class.java), 0).configChanges
        val changes = mapOf(
            "orientation" to ActivityInfo.CONFIG_ORIENTATION,
            "screenSize" to ActivityInfo.CONFIG_SCREEN_SIZE,
            "smallestScreenSize" to ActivityInfo.CONFIG_SMALLEST_SCREEN_SIZE,
            "screenLayout" to ActivityInfo.CONFIG_SCREEN_LAYOUT,
            "uiMode" to ActivityInfo.CONFIG_UI_MODE,
            "density" to ActivityInfo.CONFIG_DENSITY,
            "fontScale" to ActivityInfo.CONFIG_FONT_SCALE,
            "locale" to ActivityInfo.CONFIG_LOCALE,
            "layoutDirection" to ActivityInfo.CONFIG_LAYOUT_DIRECTION,
            "keyboard" to ActivityInfo.CONFIG_KEYBOARD,
            "keyboardHidden" to ActivityInfo.CONFIG_KEYBOARD_HIDDEN,
        )
        assertEquals(emptyList<String>(), changes.filter { handled and it.value == 0 }.keys.toList())
    }
}
