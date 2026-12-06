package com.rakshachetna.app

import com.rakshachetna.app.domain.model.AcousticWindow
import com.rakshachetna.app.domain.model.MotionVector
import com.rakshachetna.app.domain.model.Reading
import com.rakshachetna.app.domain.model.Sample
import com.rakshachetna.app.domain.model.SensorSnapshot
import com.rakshachetna.app.domain.model.SensorStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorSnapshotTest {
    @Test fun magnitudeUsesAllThreeAxes() {
        assertEquals(13.0, MotionVector(3f, -4f, 12f).magnitude, 0.0001)
    }

    @Test fun audioFeaturesUseRealSamplesIncludingAcrossBlocks() {
        val window = AcousticWindow()
        assertNull(window.features())
        window.add(shortArrayOf(16_384, 16_384), 2)
        window.add(shortArrayOf(-16_384, -16_384), 2)
        val features = requireNotNull(window.features())
        assertEquals(0.5, features.rms, 0.0001)
        assertEquals(0.5, features.peak, 0.0001)
        assertEquals(1.0 / 3, features.zeroCrossingRate, 0.0001)
    }

    @Test fun staleAndMissingReadingsAreDistinct() {
        val reading = Reading(SensorStatus.Receiving, Sample(MotionVector(1f, 2f, 3f), 1_000_000_000))
        assertEquals(SensorStatus.Receiving, reading.synchronizedAt(2_500_000_000, 1_500).status)
        val stale = reading.synchronizedAt(2_501_000_000, 1_500)
        assertEquals(SensorStatus.Stale, stale.status)
        assertEquals(reading.sample, stale.sample)
        val missing = Reading<MotionVector>(SensorStatus.PermissionRequired).synchronizedAt(2_000_000_000, 1_500)
        assertEquals(SensorStatus.PermissionRequired, missing.status)
        assertNull(missing.sample)
        assertNull(reading.sample?.ageMillis(999_000_000))
    }

    @Test fun emptySnapshotContainsNoInventedReadings() {
        val snapshot = SensorSnapshot()
        assertTrue(snapshot.motion.isEmpty())
        assertNull(snapshot.location.sample)
        assertNull(snapshot.microphone.sample)
        assertNull(snapshot.device)
    }
}
