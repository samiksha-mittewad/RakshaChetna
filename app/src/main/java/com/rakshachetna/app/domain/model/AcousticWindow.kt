package com.rakshachetna.app.domain.model

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

internal class AcousticWindow {
    private var sumSquares = 0.0
    private var peak = 0.0
    private var crossings = 0
    private var previous = 0
    var count = 0
        private set

    fun add(samples: ShortArray, length: Int) {
        for (index in 0 until length) {
            val current = samples[index].toInt()
            val normalized = current / 32768.0
            sumSquares += normalized * normalized
            peak = max(peak, abs(normalized))
            if (current != 0) {
                val sign = if (current < 0) -1 else 1
                if (previous != 0 && sign != previous) crossings++
                previous = sign
            }
            count++
        }
    }

    fun features(): AcousticFeatures? = if (count == 0) null else AcousticFeatures(
        rms = sqrt(sumSquares / count),
        peak = peak,
        zeroCrossingRate = if (count > 1) crossings.toDouble() / (count - 1) else 0.0
    )
}
