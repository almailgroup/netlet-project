package com.netlet.marketplace.core

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.ui.components.SecureWhileShown
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.w3c.dom.Element

/**
 * The security patches for the app: nothing leaves the phone in a backup or a
 * move to a new phone, every connection is TLS on the phone's own
 * certificates, NetLet keeps a task of its own, the captcha box loads only
 * Google's widget and hands over only a token (the iPhone's
 * `AppSecurityTests`, case for case), a driver's password goes on the
 * clipboard marked sensitive, and a screen holding a secret is kept out of
 * screenshots and the recent apps while it is shown.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppSecurityTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val android = "http://schemas.android.com/apk/res/android"
    private fun xml(path: String): Element =
        DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(File(path)).documentElement

    @Test fun nothingLeavesThePhoneInABackupOrAMove() {
        val manifest = xml("src/main/AndroidManifest.xml")
        val application = manifest.getElementsByTagName("application").item(0) as Element
        assertEquals("false", application.getAttributeNS(android, "allowBackup"))
        assertEquals("@xml/data_extraction_rules", application.getAttributeNS(android, "dataExtractionRules"))
        val rules = xml("src/main/res/xml/data_extraction_rules.xml")
        val every = listOf("root", "file", "database", "sharedpref", "external", "device_root", "device_file", "device_database", "device_sharedpref")
        for (section in listOf("cloud-backup", "device-transfer")) {
            val node = rules.getElementsByTagName(section).item(0) as Element
            val excluded = (0 until node.getElementsByTagName("exclude").length).map { node.getElementsByTagName("exclude").item(it) as Element }
                .filter { it.getAttribute("path") == "." }.map { it.getAttribute("domain") }
            assertEquals(section, every.sorted(), excluded.sorted())
            assertEquals(section, 0, node.getElementsByTagName("include").length)
        }
    }

    @Test fun everyConnectionIsTlsOnThePhonesOwnCertificates() {
        val manifest = xml("src/main/AndroidManifest.xml")
        val application = manifest.getElementsByTagName("application").item(0) as Element
        assertEquals("@xml/network_security_config", application.getAttributeNS(android, "networkSecurityConfig"))
        assertEquals("", application.getAttributeNS(android, "usesCleartextTraffic"))
        val config = xml("src/main/res/xml/network_security_config.xml")
        val base = config.getElementsByTagName("base-config").item(0) as Element
        assertEquals("false", base.getAttribute("cleartextTrafficPermitted"))
        val anchors = config.getElementsByTagName("certificates")
        assertEquals(1, anchors.length)
        assertEquals("system", (anchors.item(0) as Element).getAttribute("src"))
        assertEquals(0, config.getElementsByTagName("debug-overrides").length + config.getElementsByTagName("domain-config").length)
    }

    @Test fun netletKeepsATaskOfItsOwn() {
        val manifest = xml("src/main/AndroidManifest.xml")
        val activities = manifest.getElementsByTagName("activity")
        val main = (0 until activities.length).map { activities.item(it) as Element }.single { it.getAttributeNS(android, "name") == ".MainActivity" }
        assertTrue(main.hasAttributeNS(android, "taskAffinity"))
        assertEquals("", main.getAttributeNS(android, "taskAffinity"))
    }

    @Test fun theCaptchaBoxLoadsOnlyItsPageAndGooglesFrames() {
        val origin = "https://netlet.net"
        fun allows(url: String?, main: Boolean) = CaptchaRules.allows(url, main, origin)
        assertTrue(allows("https://netlet.net", true))
        assertTrue(allows("https://netlet.net/", true))
        assertTrue(allows("about:blank", true))
        assertFalse(allows("https://netlet.net/account", true))
        assertFalse(allows("https://www.google.com/intl/en/policies/privacy/", true))
        assertFalse(allows("https://evil.example", true))
        assertFalse(allows("http://netlet.net", true))
        assertTrue(allows("https://www.google.com/recaptcha/api2/anchor?k=x", false))
        assertTrue(allows("https://www.gstatic.com/recaptcha/releases/x/recaptcha__en.js", false))
        assertTrue(allows("https://www.recaptcha.net/recaptcha/api2/bframe", false))
        assertTrue(allows("about:srcdoc", false))
        assertFalse(allows("https://notgoogle.com/recaptcha", false))
        assertFalse(allows("https://google.com.evil.example/recaptcha", false))
        assertFalse(allows("http://www.google.com/recaptcha/api2/anchor", false))
        assertFalse(allows("javascript:alert(1)", false))
        assertFalse(allows(null, true))
    }

    @Test fun theCaptchaHandsOverOnlyAToken() {
        assertEquals("03AFcWeA6_x-Yz.9", CaptchaRules.token("03AFcWeA6_x-Yz.9"))
        assertNull(CaptchaRules.token(""))
        assertNull(CaptchaRules.token(null))
        assertNull(CaptchaRules.token("a b"))
        assertNull(CaptchaRules.token("<script>"))
        assertNull(CaptchaRules.token("اختبار"))
        assertNull(CaptchaRules.token("a".repeat(4001)))
        assertNotNull(CaptchaRules.token("a".repeat(4000)))
    }

    @Test fun aDriversPasswordGoesOnTheClipboardMarkedSensitive() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        copySecret(context, "Driver", "Password: sun-river-42")
        val clip = context.getSystemService(ClipboardManager::class.java).primaryClip
        assertEquals("Password: sun-river-42", clip?.getItemAt(0)?.text?.toString())
        assertEquals(true, clip?.description?.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE))
    }

    @Test fun aScreenHoldingASecretIsKeptOutOfScreenshotsWhileShown() {
        var shown by mutableStateOf(true)
        compose.setContent { if (shown) SecureWhileShown() }
        compose.waitForIdle()
        assertTrue(compose.activity.isSecure())
        shown = false
        compose.waitForIdle()
        assertFalse(compose.activity.isSecure())
    }
}
