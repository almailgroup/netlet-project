package com.netlet.marketplace.core

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader

/**
 * Reads a QR out of a camera frame's brightness — the Y plane of the frame the
 * camera hands over, row by row with its own stride — by ZXing, which the app
 * already carries to draw the invoice's code. Nothing of Google Play's, so a
 * phone without it (a Huawei, common in Kuwait) reads the shopper's code too.
 *
 * A shopper's phone in dark mode shows the code light on dark, so a frame that
 * reads as nothing is tried once more inverted. A QR's finder patterns are found
 * at any turn, so the frame's rotation does not matter.
 */
object QrDecoder {
    private val hints = mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE))

    fun decode(luminance: ByteArray, width: Int, height: Int, rowStride: Int = width): String? {
        if (width <= 0 || height <= 0 || rowStride < width || luminance.size < rowStride * (height - 1) + width) return null
        val source = PlanarYUVLuminanceSource(luminance, rowStride, height, 0, 0, width, height, false)
        return read(source) ?: read(source.invert())
    }

    private fun read(source: LuminanceSource): String? =
        try {
            QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source)), hints).text
        } catch (_: ReaderException) {
            null
        }
}
