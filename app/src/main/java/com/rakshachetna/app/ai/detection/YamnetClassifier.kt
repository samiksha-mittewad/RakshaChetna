package com.rakshachetna.app.ai.detection

import android.content.Context
import com.rakshachetna.app.domain.model.AcousticPattern

internal const val YamnetInputSamples = 15_600

internal data class AcousticPrediction(val label: String, val score: Double, val pattern: AcousticPattern)

// Owned by one worker thread for its entire lifetime.
internal class YamnetClassifier(context: Context) : AutoCloseable {
    private val runtime = YamnetRuntime(context.assets)
    private val silence = FloatArray(YamnetInputSamples)

    init {
        try {
            scores(silence)
        } catch (failure: Throwable) {
            close()
            throw failure
        }
    }

    internal fun scores(samples: FloatArray): FloatArray {
        require(samples.size == YamnetInputSamples)
        return runtime.run(samples, silence).also { result ->
            check(result.size == 521 && result.all { it.isFinite() && it in 0f..1f })
        }
    }

    fun classify(samples: FloatArray): AcousticPrediction {
        val result = scores(samples)
        val best = targetClasses.maxBy { (_, index) -> result[index] }
        val pattern = when (best.second) {
            11 -> AcousticPattern.Scream
            19 -> AcousticPattern.Crying
            else -> AcousticPattern.OrdinaryVocalization
        }
        return AcousticPrediction(best.first, result[best.second].toDouble(), pattern)
    }

    override fun close() = runtime.close()

    private companion object {
        // Indices are from the associated label file in the pinned MediaPipe YAMNet asset.
        val targetClasses = listOf(
            "Shout" to 6, "Yell" to 9, "Children shouting" to 10,
            "Screaming" to 11, "Crying or sobbing" to 19, "Infant crying" to 20
        )
    }
}
