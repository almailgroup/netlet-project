package com.netlet.marketplace.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The opening's sound, `launch-chime.wav`, against the opening itself: a knock as the logo lands, then the whoosh of the zoom. */
@RunWith(RobolectricTestRunner::class)
class LaunchChimeTest {
    @Test fun theLogoLandsOnAKnockAndTheZoomKeepsItsWhoosh() {
        val sound = WavFile.asset("launch-chime.wav")
        val landing = LaunchMotion.LANDING.toDouble()
        val ends = LaunchMotion.ENDS.toDouble()
        val before = sound.loud(0.0, landing - 0.02)
        val knock = sound.loud(landing - 0.01, landing + 0.05)
        assertTrue("before it $before, the knock $knock", knock > before * 3)
        // The knock is over before the zoom: the old bell rang on under the whoosh at nearly half its loudness.
        val between = sound.loud(0.64, LaunchMotion.OPENS.toDouble())
        assertTrue("the knock $knock, between $between", knock > between * 8)
        // The whoosh is at its loudest as the window becomes the screen, and nothing follows it.
        val whoosh = sound.loud(ends - 0.16, ends)
        assertTrue("between $between, the whoosh $whoosh", whoosh > between * 5)
        assertTrue("after ${sound.loud(2.2, sound.seconds)}", sound.loud(2.2, sound.seconds) < whoosh / 50)
    }
}
