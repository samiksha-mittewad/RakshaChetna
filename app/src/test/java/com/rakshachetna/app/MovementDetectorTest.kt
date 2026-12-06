package com.rakshachetna.app

import com.rakshachetna.app.ai.detection.MotionActivity
import com.rakshachetna.app.ai.detection.MovementDetector
import com.rakshachetna.app.domain.model.MotionVector
import com.rakshachetna.app.domain.model.Sample
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class MovementDetectorTest {
    private val detector = MovementDetector()
    private val now = 9_000_000_000L

    @Test fun completeFallPatternRequiresMultipleSignals() {
        val acceleration = motion { ms ->
            when (ms) {
                in 2_000..2_200 -> MotionVector(0f, 0f, 2f)
                2_400 -> MotionVector(0f, 0f, 29f)
                else -> gravity
            }
        }
        val rotation = motion { ms -> if (ms in 2_300..2_450) MotionVector(3.5f, 0f, 0f) else zero }
        val result = detector.analyze(acceleration, rotation, now)
        assertEquals(true, result.possibleFall)
        assertEquals(true, result.unusualMovement)
        val withoutRotation = detector.analyze(acceleration, motion { zero }, now)
        assertEquals(false, withoutRotation.possibleFall)
        assertNull(detector.analyze(acceleration, emptyList(), now).possibleFall)
    }

    @Test fun continuingMotionAfterImpactDoesNotMatchFall() {
        val acceleration = motion { ms -> when {
            ms in 1_900..2_100 -> MotionVector(0f, 0f, 2f)
            ms == 2_200 -> MotionVector(0f, 0f, 30f)
            ms > 2_200 -> MotionVector(0f, 0f, if (ms % 100 == 0) 5f else 14f)
            else -> gravity
        } }
        val rotation = motion { ms -> if (ms >= 2_100) MotionVector(3f, 0f, 0f) else zero }
        assertEquals(false, detector.analyze(acceleration, rotation, now).possibleFall)
    }

    @Test fun ordinaryStationaryWalkingAndRunningAreDistinguished() {
        val still = detector.analyze(motion { gravity }, motion { zero }, now)
        assertEquals(MotionActivity.Stationary, still.activity)
        assertEquals(true, still.features?.inactive)
        assertEquals(0.0, still.features?.accelerationVariance ?: -1.0, 0.00001)
        assertEquals(false, still.possibleFall)
        val walking = detector.analyze(cadence(600, 2.5), motion { MotionVector(0.9f, 0f, 0f) }, now)
        assertEquals(MotionActivity.Walking, walking.activity)
        assertEquals(false, walking.unusualMovement)
        val running = detector.analyze(cadence(350, 4.8), motion { MotionVector(1.4f, 0f, 0f) }, now)
        assertEquals(MotionActivity.Running, running.activity)
        assertEquals(false, running.possibleFall)
        assertEquals(false, running.suddenShake)
    }

    @Test fun shakeNeedsAlternatingReversalsRatherThanOneJolt() {
        val shake = motion { ms -> if (ms < 3_700) gravity
            else MotionVector(if ((ms / 150) % 2 == 0) 8f else -8f, 0f, 9.81f)
        }
        assertEquals(true, detector.analyze(shake, motion { zero }, now).suddenShake)
        val jolt = motion { ms -> if (ms == 4_600) MotionVector(0f, 0f, 32f) else gravity }
        val result = detector.analyze(jolt, motion { zero }, now)
        assertEquals(false, result.suddenShake)
        assertEquals(false, result.possibleFall)
        assertEquals(true, result.unusualMovement)
    }

    @Test fun staleOrInterruptedDataDoesNotSubstituteANegativeResult() {
        val stale = motion { gravity }.dropLast(20)
        assertNull(detector.analyze(stale, motion { zero }, now).features)
        val interrupted = motion { gravity }.filterIndexed { index, _ -> index < 75 || index > 96 }
        assertNull(detector.analyze(interrupted, motion { zero }, now).possibleFall)
        assertNull(detector.analyze(emptyList(), emptyList(), now).activity)
    }

    private fun motion(value: (Int) -> MotionVector): List<Sample<MotionVector>> =
        (0..5_000 step 50).map { Sample(value(it), now - (5_000 - it) * 1_000_000L) }

    private fun cadence(period: Int, amplitude: Double) = motion {
        MotionVector(0f, 0f, (9.81 + amplitude * sin(2 * PI * it / period)).toFloat())
    }

    private companion object {
        val gravity = MotionVector(0f, 0f, 9.81f)
        val zero = MotionVector(0f, 0f, 0f)
    }
}
