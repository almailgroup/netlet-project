package com.netlet.marketplace.core

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The door's QR read out of a frame's brightness as the camera hands it over. */
class QrDecoderTest {
    private val scanAddress = "https://delivery.netlet.net/dispatch/scan#h=h1.42.AbCdEfGhIjKlMnOpQrStUvWx"

    /** A frame of `width` x `height` with the code drawn in its middle, each row `stride` bytes long. */
    private fun frame(text: String, width: Int = 480, height: Int = 360, stride: Int = width, light: Boolean = false): ByteArray {
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 240, 240, mapOf(EncodeHintType.MARGIN to 2))
        val (ink, paper) = if (light) 235.toByte() to 20.toByte() else 10.toByte() to 245.toByte()
        val bytes = ByteArray(stride * height) { paper }
        val left = (width - matrix.width) / 2
        val top = (height - matrix.height) / 2
        for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
            if (matrix[x, y]) bytes[(top + y) * stride + left + x] = ink
        }
        return bytes
    }

    @Test fun aCodeInTheFrameIsRead() {
        assertEquals(scanAddress, QrDecoder.decode(frame(scanAddress), 480, 360))
    }

    @Test fun aRowLongerThanTheFrameIsRead() {
        // A camera's rows are often padded past the picture's width.
        assertEquals(scanAddress, QrDecoder.decode(frame(scanAddress, stride = 512), 480, 360, rowStride = 512))
    }

    @Test fun theLastRowNeedNotBePadded() {
        val padded = frame(scanAddress, stride = 512)
        val trimmed = padded.copyOf(512 * 359 + 480)
        assertEquals(scanAddress, QrDecoder.decode(trimmed, 480, 360, rowStride = 512))
    }

    @Test fun aCodeLightOnDarkIsRead() {
        // A shopper's phone in dark mode.
        assertEquals(scanAddress, QrDecoder.decode(frame(scanAddress, light = true), 480, 360))
    }

    @Test fun aFrameWithNoCodeIsNothing() {
        val noise = java.util.Random(7).let { random -> ByteArray(480 * 360) { random.nextInt(256).toByte() } }
        assertNull(QrDecoder.decode(noise, 480, 360))
        assertNull(QrDecoder.decode(ByteArray(480 * 360) { 128.toByte() }, 480, 360))
    }

    @Test fun aFrameShorterThanItSaysIsNothing() {
        assertNull(QrDecoder.decode(ByteArray(100), 480, 360))
        assertNull(QrDecoder.decode(frame(scanAddress), 480, 360, rowStride = 400))
    }
}
