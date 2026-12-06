package com.rakshachetna.app

import com.rakshachetna.app.domain.model.AcousticPattern
import com.rakshachetna.app.domain.model.ActivityPattern
import com.rakshachetna.app.domain.model.DetectionAvailability
import com.rakshachetna.app.domain.model.DetectionDetail
import com.rakshachetna.app.domain.model.DetectionMethod
import com.rakshachetna.app.domain.model.DetectionOutcome
import com.rakshachetna.app.domain.model.DetectionResult
import com.rakshachetna.app.domain.model.DetectionType
import com.rakshachetna.app.domain.model.ResponseConnectivity
import com.rakshachetna.app.domain.model.RiskAvailability
import com.rakshachetna.app.domain.model.RiskInput
import com.rakshachetna.app.domain.model.RiskLevel
import com.rakshachetna.app.domain.model.SensorStatus
import com.rakshachetna.app.domain.model.SignalSource
import com.rakshachetna.app.domain.model.SupplementalRisk
import com.rakshachetna.app.safetybrain.EvidenceWeight
import com.rakshachetna.app.safetybrain.RiskConfiguration
import com.rakshachetna.app.safetybrain.RiskFrame
import com.rakshachetna.app.safetybrain.RiskMonitor
import com.rakshachetna.app.safetybrain.SafetyBrain
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class SafetyBrainTest {
    @Test fun ordinaryWalkingRunningAndStationaryRemainLowWithCoverage() {
        for (pattern in listOf(ActivityPattern.Walking, ActivityPattern.Running, ActivityPattern.Stationary)) {
            val report = SafetyBrain().assess(frame(1000, activity(1000, pattern), audio(1000, null),
                motion(DetectionType.AbnormalMotion, 1000, pattern == ActivityPattern.Running)))
            assertEquals(pattern.name, RiskLevel.LOW, report.level)
            assertEquals(0, report.index)
            assertTrue(report.contributingSignals.isEmpty())
        }
    }

    @Test fun loudOrdinaryAudioAndSingleCryingWindowDoNotIncreaseRisk() {
        for (kind in listOf(AcousticPattern.OrdinaryVocalization, AcousticPattern.Crying)) {
            val report = SafetyBrain().assess(frame(1000, activity(1000), audio(1000, kind, 0.99)))
            assertEquals(RiskLevel.LOW, report.level)
            assertEquals(0, report.index)
        }
        val isolatedScream = SafetyBrain().assess(frame(1000, audio(1000, AcousticPattern.Scream, 0.99)))
        assertEquals(RiskLevel.LOW, isolatedScream.level)
        assertEquals(19, isolatedScream.index)
    }

    @Test fun possibleFallCountsMotionOnlyOnce() {
        val report = SafetyBrain().assess(frame(1000, fall(1000, 600),
            motion(DetectionType.Shake, 1000, true), motion(DetectionType.AbnormalMotion, 1000, true)))
        assertEquals(RiskLevel.MEDIUM, report.level)
        assertEquals(40, report.index)
        assertEquals(listOf(RiskInput.Motion), report.contributingSignals.map { it.input })
    }

    @Test fun prolongedFreshInactivityEscalatesAFall() {
        val brain = SafetyBrain()
        assertEquals(40, brain.assess(frame(1000, fall(1000, 600), activity(1000, inactive = true))).index)
        for (t in listOf(1800L, 2600L)) brain.assess(frame(t, activity(t, inactive = true)))
        val candidate = brain.assess(frame(3400, activity(3400, inactive = true)))
        assertEquals(64, candidate.index)
        assertEquals(RiskLevel.MEDIUM, candidate.level)
        brain.assess(frame(4200, activity(4200, inactive = true)))
        val high = brain.assess(frame(4600, activity(4600, inactive = true)))
        assertEquals(RiskLevel.HIGH, high.level)
        assertEquals(RiskLevel.MEDIUM, high.previousLevel)
        assertTrue(high.explanation.contains("Escalated"))
        assertEquals(40, brain.assess(frame(5700, activity(5700, inactive = false))).index)
    }

    @Test fun independentPersistentDistressCanReachCritical() {
        val brain = SafetyBrain()
        val initial = brain.assess(frame(1000, fall(1000, 600), activity(1000, inactive = true),
            audio(1000, AcousticPattern.Scream, 0.85)))
        assertEquals(RiskLevel.HIGH, initial.level)
        assertEquals(71, initial.index)
        assertEquals(2, initial.contributingSignals.size)
        for (t in listOf(1800L, 2600L, 3400L, 4200L)) {
            brain.assess(frame(t, activity(t, inactive = true), audio(t, AcousticPattern.Scream, 0.85)))
        }
        val critical = brain.assess(frame(4600, activity(4600, inactive = true), audio(4600, AcousticPattern.Scream, 0.85)))
        assertEquals(100, critical.index)
        assertEquals(RiskLevel.CRITICAL, critical.level)
        assertTrue(critical.contextualAdjustments.any { it.explanation.contains("Both corroborating") })
        val lostAudio = audio(4700, null).copy(availability = DetectionAvailability.Inactive, outcome = null, score = null)
        val reduced = brain.assess(frame(4700, lostAudio, activity(4700, inactive = true)))
        assertEquals(RiskLevel.HIGH, reduced.level)
        assertTrue(reduced.explanation.contains("corroboration ended"))
    }

    @Test fun duplicateAudioAndSameFamilyVariantsNeverCreateIndependentPersistence() {
        val brain = SafetyBrain()
        val duplicate = audio(1000, AcousticPattern.Scream, 0.95)
        brain.assess(frame(1000, fall(1000, 600), activity(1000, inactive = true), duplicate))
        for (t in listOf(1800L, 2600L, 3400L, 4200L)) {
            brain.assess(frame(t, activity(t, inactive = true), duplicate, duplicate))
        }
        val report = brain.assess(frame(4550, duplicate, activity(4550, inactive = true)))
        assertEquals(RiskLevel.HIGH, report.level)
        assertTrue(report.index!! < 80)
        assertFalse(report.contextualAdjustments.any { it.explanation.contains("Both corroborating") })
    }

    @Test fun freshCoverageCanExpireAndLateSamplesCannotRestoreIt() {
        val brain = SafetyBrain()
        assertEquals(RiskLevel.UNASSESSED, brain.assess(frame(1000, activity(1000))).level)
        assertEquals(RiskLevel.LOW, brain.assess(frame(1100, activity(1100), audio(1100, null))).level)
        val stale = brain.assess(frame(6000, activity(1050), audio(1050, null)))
        assertEquals(RiskLevel.UNASSESSED, stale.level)
        assertNull(stale.index)
        assertEquals(RiskAvailability.Waiting, stale.coverage[RiskInput.Motion])
        assertEquals(RiskLevel.LOW, stale.previousLevel)
    }

    @Test fun locationNightAndPoorConnectivityDoNotAddDistress() {
        val brain = SafetyBrain()
        val inputs = frame(1000, context(1000), activity(1000))
            .copy(geography = SupplementalRisk(1.0, time(1000)))
        val report = brain.assess(inputs)
        assertEquals(RiskLevel.UNASSESSED, report.level)
        assertNull(report.index)
        assertEquals(RiskAvailability.Available, report.coverage[RiskInput.Geography])
        assertEquals(RiskAvailability.Available, report.coverage[RiskInput.Connectivity])
        assertEquals(ResponseConnectivity.UnvalidatedInternet, report.responseConnectivity)
        assertFalse(report.contextualAdjustments.any { it.points > 0 })
        assertTrue(report.contextualAdjustments.any { it.explanation.contains("response availability") })
    }

    @Test fun manualTextTestIsExcludedButDedicatedSourceHasEvidence() {
        val brain = SafetyBrain()
        val manual = text(1000).copy(source = SignalSource.ManualText)
        val report = brain.assess(frame(1000, manual))
        assertEquals(RiskLevel.UNASSESSED, report.level)
        assertEquals(RiskAvailability.TestOnly, report.coverage[RiskInput.EmergencyText])
        val dedicated = brain.assess(frame(1100, text(1100)))
        assertEquals(RiskLevel.MEDIUM, dedicated.level)
        assertEquals(32, dedicated.index)
    }

    @Test fun downshiftUsesHysteresisMarginAndDwellAfterDecay() {
        val brain = SafetyBrain(RiskConfiguration(text = EvidenceWeight(25.0, 1.0)))
        val initial = brain.assess(frame(1000, text(1000), activity(1000), audio(1000, null)))
        assertEquals(RiskLevel.MEDIUM, initial.level)
        val withinMargin = brain.assess(frame(2500, activity(2500), audio(2500, null)))
        assertEquals(23, withinMargin.index)
        assertEquals(RiskLevel.MEDIUM, withinMargin.level)
        assertTrue(withinMargin.explanation.contains("hysteresis"))
        val below = brain.assess(frame(3200, activity(3200), audio(3200, null)))
        assertEquals(RiskLevel.MEDIUM, below.level)
        assertEquals(17, below.index)
        assertEquals(RiskLevel.MEDIUM, brain.assess(frame(6000, activity(6000), audio(6000, null))).level)
        val low = brain.assess(frame(6200, activity(6200), audio(6200, null)))
        assertEquals(0, low.index)
        assertEquals(RiskLevel.LOW, low.level)
        assertTrue(low.explanation.contains("De-escalated"))
    }

    @Test fun baselineLearnsOrdinaryMovementAndCanOnlyReduceMildMotion() {
        val adapted = SafetyBrain()
        for (t in 1000L..12_000L step 1000) {
            adapted.assess(frame(t, activity(t, ActivityPattern.Walking, deviation = 0.5), audio(t, null)))
        }
        val signals = frame(13_000, activity(13_000, ActivityPattern.Walking, deviation = 0.6),
            audio(13_000, null), motion(DetectionType.AbnormalMotion, 13_000, true))
        val report = adapted.assess(signals)
        assertEquals(2, report.index)
        assertEquals(6, SafetyBrain().assess(signals).index)
        assertTrue(report.contextualAdjustments.any { it.points == -4.0 })
        val possibleFall = adapted.assess(frame(14_000, fall(14_000, 13_600),
            activity(14_000, ActivityPattern.Walking, deviation = 0.6)))
        assertEquals(40, possibleFall.index)
        assertFalse(possibleFall.contextualAdjustments.any { it.points < 0 })
    }

    @Test fun distressWindowsAreNotLearnedAsBaseline() {
        val brain = SafetyBrain()
        for (t in 1000L..12_000L step 1000) {
            brain.assess(frame(t, activity(t, ActivityPattern.Walking, deviation = 3.0),
                audio(t, AcousticPattern.Scream, 0.95), motion(DetectionType.AbnormalMotion, t, true)))
        }
        val disabled = audio(13_000, null).copy(availability = DetectionAvailability.Inactive, outcome = null, score = null)
        val after = brain.assess(frame(13_000, activity(13_000, ActivityPattern.Walking, deviation = 3.0),
            disabled, motion(DetectionType.AbnormalMotion, 13_000, true)))
        assertFalse(after.contextualAdjustments.any { it.explanation.contains("baseline") })
    }

    @Test fun outOfOrderInvalidAndFutureObservationsDoNotAffectIndex() {
        val brain = SafetyBrain()
        val low = brain.assess(frame(1000, activity(1000), audio(1000, null)))
        assertSame(low, brain.assess(frame(999, fall(999, 600))))
        val result = brain.assess(frame(1100, audio(1100, AcousticPattern.Scream, Double.NaN),
            fall(1090, 11_000), text(1200), text(1095).copy(timestamp = null),
            text(1097).copy(confidence = Double.POSITIVE_INFINITY), text(1098).copy(timestamp = at(20_000))))
        assertEquals(0, result.index)
        val next = brain.assess(frame(1200, audio(950, AcousticPattern.Scream, 0.9)))
        assertEquals(0, next.index)
        assertSame(next, brain.assess(frame(1300).copy(timestamp = Instant.MIN)))
    }

    @Test fun shutdownClearsHistoryBaselineAndAssessment() {
        val monitor = RiskMonitor()
        for (t in 1000L..130_000L step 1000) {
            monitor.update(frame(t, activity(t), audio(t, null)))
        }
        assertEquals(120, monitor.state.value.history.size)
        assertEquals(RiskLevel.LOW, monitor.state.value.assessment.level)
        monitor.stop(at(131_000))
        val stopped = monitor.state.value
        assertEquals(RiskLevel.UNASSESSED, stopped.assessment.level)
        assertEquals(RiskLevel.LOW, stopped.assessment.previousLevel)
        assertNull(stopped.assessment.index)
        assertTrue(stopped.history.isEmpty())
        monitor.update(frame(132_000))
        assertNull(monitor.state.value.assessment.index)
    }

    private fun frame(t: Long, vararg detections: DetectionResult) = RiskFrame(at(t), time(t), detections.toList())
    private fun time(t: Long) = (10_000 + t) * 1_000_000
    private fun at(t: Long) = Instant.EPOCH.plusMillis(10_000 + t)

    private fun activity(t: Long, pattern: ActivityPattern = ActivityPattern.Stationary,
        inactive: Boolean = false, deviation: Double = 0.2) =
        DetectionResult(DetectionType.Activity, SignalSource.Accelerometer, DetectionMethod.Heuristic,
            DetectionAvailability.Available, at(t), "Activity", DetectionOutcome.Observed,
            observedAtNanos = time(t), detail = DetectionDetail.Activity(pattern, deviation, inactive))

    private fun motion(type: DetectionType, t: Long, positive: Boolean) =
        DetectionResult(type, if (type == DetectionType.Fall) SignalSource.MotionSensors else SignalSource.Accelerometer,
            DetectionMethod.Heuristic, DetectionAvailability.Available, at(t), "Motion",
            if (positive) DetectionOutcome.Detected else DetectionOutcome.NotDetected,
            if (positive) 1.0 else 0.0, observedAtNanos = time(t))

    private fun fall(t: Long, impact: Long) =
        motion(DetectionType.Fall, t, true).copy(detail = DetectionDetail.Fall(time(impact)))

    private fun audio(t: Long, kind: AcousticPattern?, value: Double = 0.05) =
        DetectionResult(DetectionType.AcousticEvent, SignalSource.Microphone, DetectionMethod.MLModel,
            DetectionAvailability.Available, at(t), "Sound",
            if (kind == null) DetectionOutcome.NotDetected else DetectionOutcome.Detected,
            value, observedAtNanos = time(t), detail = kind?.let { DetectionDetail.Acoustic(it) })

    private fun text(t: Long) =
        DetectionResult(DetectionType.EmergencyText, SignalSource.EmergencyTextInput, DetectionMethod.Heuristic,
            DetectionAvailability.Available, at(t), "Text", DetectionOutcome.Detected, 1.0, observedAtNanos = time(t))

    private fun context(t: Long) =
        DetectionResult(DetectionType.Context, SignalSource.DeviceContext, DetectionMethod.Heuristic,
            DetectionAvailability.Available, at(t), "Context", DetectionOutcome.Observed,
            observedAtNanos = time(t), detail = DetectionDetail.Context(SensorStatus.Receiving, false, false))
}
