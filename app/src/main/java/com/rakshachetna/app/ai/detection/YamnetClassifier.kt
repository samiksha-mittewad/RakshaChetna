package com.rakshachetna.app.ai.detection

import android.content.Context
import com.rakshachetna.app.domain.model.LabelScore
import com.rakshachetna.app.domain.model.AcousticPattern

internal const val YamnetInputSamples = 15_600

internal fun selectVocalClass(scores: FloatArray): Int {
    val strongest = listOf(6, 9, 10, 11, 19, 20).maxBy { scores[it] }
    // YAMNet labels can overlap. A qualifying scream may coexist with a nearby shout score.
    return if (scores[11] >= 0.55f && scores[strongest] - scores[11] <= 0.08f) 11 else strongest
}

internal data class AcousticPrediction(val label: String, val score: Double, val pattern: AcousticPattern, val top: List<LabelScore>)

// Owned by one worker thread for its entire lifetime.
internal class YamnetClassifier(context: Context) : AutoCloseable {
    private val labels = context.assets.open("yamnet_labels.txt").bufferedReader().use {
        it.readLines().also { labels -> check(labels.size == 521) }
    }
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
        val best = selectVocalClass(result)
        val pattern = when (best) {
            11 -> AcousticPattern.Scream
            19 -> AcousticPattern.Crying
            else -> AcousticPattern.OrdinaryVocalization
        }
        val top = result.indices.sortedByDescending { result[it] }.take(5)
            .map { LabelScore(labels[it], result[it].toDouble()) }
        return AcousticPrediction(labels[best], result[best].toDouble(), pattern, top)
    }

    override fun close() = runtime.close()


}
