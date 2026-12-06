package com.rakshachetna.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rakshachetna.app.ai.detection.YamnetClassifier
import com.rakshachetna.app.ai.detection.YamnetInputSamples
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.sin

@RunWith(AndroidJUnit4::class)
class YamnetInferenceTest {
    @Test
    fun loadsPinnedModelAndInfersDifferentSignalsWithoutMicrophoneAccess() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val executor = Executors.newSingleThreadExecutor()
        try {
            executor.submit {
                YamnetClassifier(context).use { model ->
                    val silence = model.scores(FloatArray(YamnetInputSamples))
                    val tone = model.scores(FloatArray(YamnetInputSamples) {
                        (0.35 * sin(2 * PI * 440 * it / 16_000)).toFloat()
                    })
                    assertEquals(521, silence.size)
                    assertEquals(521, tone.size)
                    assertTrue(tone.all { it.isFinite() && it in 0f..1f })
                    assertFalse(silence.contentEquals(tone))
                }
            }.get(45, TimeUnit.SECONDS)
        } finally {
            executor.shutdownNow()
        }
    }
}
