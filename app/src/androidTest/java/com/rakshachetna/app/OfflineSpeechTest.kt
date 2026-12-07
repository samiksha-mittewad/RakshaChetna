package com.rakshachetna.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rakshachetna.app.ai.detection.OfflineSpeech
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OfflineSpeechTest {
    @Test fun bundledEnglishModelLoadsAndDecodesSilenceLocally() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        OfflineSpeech(context).use { speech ->
            val silence = ShortArray(3_200)
            repeat(10) { assertNull(speech.accept(silence, silence.size)) }
            assertNull(speech.finish())
        }
    }
}
