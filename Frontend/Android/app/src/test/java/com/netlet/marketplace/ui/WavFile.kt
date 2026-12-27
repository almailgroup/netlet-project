package com.netlet.marketplace.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/** One of the app's 16-bit sounds, measured: how long it is, and how loud between two moments. */
class WavFile private constructor(private val bytes: ByteArray) {
    private val wav = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    private var byteRate = 0
    private var frame = 0
    private var start = 0
    private var length = 0

    init {
        check(String(bytes, 0, 4) == "RIFF")
        var at = 12
        while (at + 8 <= bytes.size) {
            val id = String(bytes, at, 4)
            val size = wav.getInt(at + 4)
            if (id == "fmt ") {
                byteRate = wav.getInt(at + 16)
                frame = wav.getShort(at + 20).toInt()
                check(wav.getShort(at + 22).toInt() == 16)
            }
            if (id == "data") {
                start = at + 8
                length = size
                break
            }
            at += 8 + size + (size and 1)
        }
    }

    val seconds: Double get() = length.toDouble() / byteRate

    /** The loudness from one moment to another, on the samples' own scale (0 to 32,767). */
    fun loud(from: Double, to: Double): Double {
        val first = start + (from * byteRate).toInt() / frame * frame
        val last = minOf(start + length, start + (to * byteRate).toInt() / frame * frame)
        var sum = 0.0
        for (i in first until last step 2) sum += wav.getShort(i).toDouble().let { it * it }
        return sqrt(sum / ((last - first) / 2))
    }

    companion object {
        fun asset(name: String): WavFile =
            WavFile(ApplicationProvider.getApplicationContext<Context>().assets.open(name).use { it.readBytes() })
    }
}
