package com.audionovel.app.audio

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

/** Test-only: writes a mono 24 kHz / 16-bit LE sine tone of [ms] milliseconds. */
internal object PcmTestTones {

    fun write(dir: File, name: String, ms: Int, freqHz: Double = 220.0): File {
        val samples = PcmFormat.SAMPLE_RATE_HZ * ms / 1000
        val buffer = ByteBuffer.allocate(samples * PcmFormat.BYTES_PER_SAMPLE)
            .order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until samples) {
            val amplitude = sin(2.0 * PI * freqHz * i / PcmFormat.SAMPLE_RATE_HZ) * 12_000
            buffer.putShort(amplitude.toInt().toShort())
        }
        return File(dir, name).apply { writeBytes(buffer.array()) }
    }
}
