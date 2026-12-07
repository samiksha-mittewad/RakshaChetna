package com.rakshachetna.app.safetybrain

import com.rakshachetna.app.domain.model.AcousticPattern
import com.rakshachetna.app.domain.model.ActivityPattern
import com.rakshachetna.app.domain.model.DetectionAvailability
import com.rakshachetna.app.domain.model.DetectionDetail
import com.rakshachetna.app.domain.model.DetectionMethod
import com.rakshachetna.app.domain.model.DetectionOutcome
import com.rakshachetna.app.domain.model.DetectionResult
import com.rakshachetna.app.domain.model.DetectionType
import com.rakshachetna.app.domain.model.ResponseConnectivity
import com.rakshachetna.app.domain.model.RiskAdjustment
import com.rakshachetna.app.domain.model.RiskAssessment
import com.rakshachetna.app.domain.model.RiskAvailability
import com.rakshachetna.app.domain.model.RiskContribution
import com.rakshachetna.app.domain.model.RiskInput
import com.rakshachetna.app.domain.model.RiskLevel
import com.rakshachetna.app.domain.model.SensorStatus
import com.rakshachetna.app.domain.model.SignalSource
import com.rakshachetna.app.domain.model.SupplementalRisk
import java.time.Instant
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class RiskFrame(
    val timestamp: Instant,
    val elapsedNanos: Long,
    val detections: List<DetectionResult>,
    val wearable: SupplementalRisk? = null,
    val geography: SupplementalRisk? = null
)

private val assessmentLimits = listOf(
    "Experimental index. It is not a probability or a guarantee of safety.",
    "Phone motion and background sounds can resemble distress. Automatic responses are disabled."
)

private val motionTypes = listOf(DetectionType.Activity, DetectionType.Fall, DetectionType.Shake, DetectionType.AbnormalMotion)
private val latestSupportedTime = Instant.parse("3000-01-01T00:00:00Z")

private data class Evidence(
    val contribution: RiskContribution,
    val nanos: Long,
    val persistent: Boolean = false,
    val corroborates: Boolean = false,
    val requiresPersistentPeer: Boolean = false
)

private data class Transition(val target: RiskLevel, val since: Long)
private data class FallEpisode(val impact: Long, val fall: Boolean, var quietSince: Long? = null, var lastQuiet: Long? = null)

/** Session-local, deterministic. Call from one owner with real observation timestamps. */
internal class SafetyBrain(private val config: RiskConfiguration = RiskConfiguration()) {
    private val windows = DetectionType.entries.associateWith { ObservationWindow() }
    private val baseline = MovementBaseline(config.baselineObservations)
    private var assessment = idleAssessment()
    private var pending: Transition? = null
    private var lastFrame = 0L
    private var fallEpisode: FallEpisode? = null
    private val wearableTrack = SupplementalTrack()
    private val geographyTrack = SupplementalTrack()

    fun assess(frame: RiskFrame): RiskAssessment {
        val now = frame.elapsedNanos
        if (now <= lastFrame || frame.timestamp !in Instant.EPOCH..latestSupportedTime) return assessment
        lastFrame = now
        val notes = mutableListOf<String>()
        for (result in frame.detections) {
            val time = result.observedAtNanos ?: continue
            if (valid(result, frame.timestamp, now, time)) windows.getValue(result.type).add(StampedDetection(time, result))
            else notes += "${result.type.title} rejected: stale or invalid timestamp, score, or source."
        }
        val retention = maxOf(config.fallMillis, config.contextMillis, config.signalMillis, config.coverageMillis, config.speechMillis)
        windows.values.forEach { it.expire(now, retention) }

        val motion = windows.getValue(DetectionType.Activity).fresh(now, config.coverageMillis)
        for ((type, window) in windows) {
            val latest = window.latest ?: continue
            val ttl = when (type) {
                DetectionType.SpeechDistress -> config.speechMillis
                DetectionType.Fall, DetectionType.Impact -> config.fallMillis
                DetectionType.Context -> config.contextMillis
                else -> config.signalMillis
            }
            if ((ageMillis(now, latest.nanos) ?: Long.MAX_VALUE) >= ttl) notes += "${type.title} evidence expired."
        }
        val activity = motion?.result?.detail as? DetectionDetail.Activity
        val context = windows.getValue(DetectionType.Context).fresh(now, config.contextMillis)
            ?.result?.detail as? DetectionDetail.Context
        val adjustments = mutableListOf<RiskAdjustment>()
        val fall = fallEvidence(now, motion, activity, adjustments)
        val acoustic = listOfNotNull(acousticEvidence(now), speechEvidence(now)).maxByOrNull { it.contribution.points }
        val sound = windows.getValue(DetectionType.AcousticEvent).fresh(now, config.coverageMillis)?.result
        if (sound?.matched() == true && acousticEvidence(now) == null) {
            notes += "Acoustic match filtered by class, score floor, or persistence."
        }
        val text = textEvidence(now)
        val wearable = wearableTrack.update(frame.wearable, now, config.wearableMillis)
        val wearableEvidence = wearable?.takeIf { it.severity >= 0.5 }?.let {
            Evidence(RiskContribution(RiskInput.Wearable,
                config.wearable.points * it.severity * freshness(now, it.observedAtNanos, config.wearableMillis, config.signalGraceMillis),
                "An attributed wearable detector reported a concern."), it.observedAtNanos)
        }

        val mildAdjustments = mutableListOf<RiskAdjustment>()
        val mildMotion = mildMotionEvidence(now, activity, mildAdjustments)
        val motionEvidence = listOfNotNull(fall, mildMotion).maxByOrNull { it.contribution.points }
        if (motionEvidence === mildMotion && mildMotion != null) adjustments += mildAdjustments
        val signals = listOfNotNull(motionEvidence, acoustic, text, wearableEvidence)
            .filter { it.contribution.points > 0.0 }
        val hasRecentDistress = signals.isNotEmpty() || recentMatchedMotion(now) || recentDistressAcoustics(now)
        if (motion != null && !hasRecentDistress) {
            baseline.observe(activity?.pattern, activity?.accelerationDeviation, motion.nanos)
        }

        val geography = geographyTrack.update(frame.geography, now, config.contextMillis)
            ?.takeIf { context?.location == SensorStatus.Receiving }
        val coverage = coverage(frame, now, context, wearable, geography)
        if (context?.internetValidated == false) {
            adjustments += RiskAdjustment(0.0, "Internet is unvalidated. Network-based response availability may be limited.")
        }

        val corroboration = signals.filter { it.corroborates && it.contribution.points >= 12.0 }
        val pairs = corroboration.flatMapIndexed { index, first ->
            corroboration.drop(index + 1).filter {
                (!first.requiresPersistentPeer || it.persistent) &&
                    (!it.requiresPersistentPeer || first.persistent) &&
                    abs(it.nanos - first.nanos) / 1_000_000 <= config.correlationMillis
            }.map { first to it }
        }
        val persistentPair = pairs.any { (first, second) -> first.persistent && second.persistent }
        val correlation = if (pairs.isNotEmpty()) config.correlationPoints else 0.0
        val persistence = if (persistentPair) config.persistencePoints else 0.0
        val geographyBonus = if (signals.any { it.contribution.points >= 8.0 }) {
            (geography?.severity ?: 0.0) * config.geographicalCap
        } else 0.0
        if (correlation > 0) adjustments += RiskAdjustment(correlation, "Independent distress signals occurred close together.")
        if (persistence > 0) adjustments += RiskAdjustment(persistence, "Both corroborating signals persisted.")
        if (geographyBonus > 0) adjustments += RiskAdjustment(geographyBonus, "Verified map context adds limited weight to existing signals.")

        val enough = signals.any { it.contribution.points >= 8.0 } ||
            (coverage[RiskInput.Motion] == RiskAvailability.Available && coverage[RiskInput.Acoustic] == RiskAvailability.Available)
        val score = if (enough) {
            val ceiling = if (persistentPair) 100 else config.critical - 1
            (signals.sumOf { it.contribution.points } + correlation + persistence + geographyBonus)
                .roundToInt().coerceIn(0, ceiling)
        } else null
        val previous = assessment.level
        val (level, reason) = resolveLevel(score, now, previous, persistentPair)
        return RiskAssessment(
            level, score, frame.timestamp, signals.map { it.contribution }, adjustments,
            coverage, reason, if (previous != level) previous else assessment.previousLevel, assessmentLimits,
            if (previous != level) reason else assessment.lastLevelChange,
            when (context?.internetValidated) {
                true -> ResponseConnectivity.ValidatedInternet
                false -> ResponseConnectivity.UnvalidatedInternet
                null -> ResponseConnectivity.Unknown
            },
            notes.distinct()
        ).also { assessment = it }
    }

    fun stop(at: Instant? = null): RiskAssessment {
        val previous = assessment.level
        resetWindows()
        baseline.clear()
        pending = null
        fallEpisode = null
        wearableTrack.clear()
        geographyTrack.clear()
        lastFrame = 0
        return idleAssessment(at, previous).also { assessment = it }
    }

    private fun fallEvidence(
        now: Long, motion: StampedDetection?, activity: DetectionDetail.Activity?, adjustments: MutableList<RiskAdjustment>
    ): Evidence? {
        val fallWindow = windows.getValue(DetectionType.Fall)
        val explicitLoss = fallWindow.latest?.result?.availability in setOf(DetectionAvailability.Unavailable, DetectionAvailability.Inactive)
        if (explicitLoss && fallEpisode?.fall == true) fallEpisode = null
        val match = fallWindow.lastMatch { it.matched() && it.detail is DetectionDetail.Fall }
        val impact = (match?.result?.detail as? DetectionDetail.Fall)?.impactNanos
        val impactOnly = windows.getValue(DetectionType.Impact).lastMatch { it.matched() }
            ?.let { (it.result.detail as? DetectionDetail.Fall)?.impactNanos }
        val current = fallEpisode
        if (impact != null && (current == null || impact > current.impact || impact == current.impact && !current.fall)) {
            fallEpisode = FallEpisode(impact, true)
        } else if (impactOnly != null && (current == null || !current.fall && impactOnly > current.impact)) {
            fallEpisode = FallEpisode(impactOnly, false)
        }
        val episode = fallEpisode ?: return null
        val freshness = freshness(now, episode.impact, config.fallMillis, config.fallGraceMillis)
        if (freshness == 0.0) {
            fallEpisode = null
            return null
        }

        if (motion == null || activity?.phoneInactive != true || motion.nanos <= episode.impact ||
            (ageMillis(now, motion.nanos) ?: Long.MAX_VALUE) > config.quietGapMillis
        ) {
            episode.quietSince = null
            episode.lastQuiet = null
        } else if (motion.nanos > (episode.lastQuiet ?: 0)) {
            if (episode.lastQuiet?.let { (ageMillis(motion.nanos, it) ?: Long.MAX_VALUE) <= config.quietGapMillis } != true) {
                episode.quietSince = motion.nanos
            }
            episode.lastQuiet = motion.nanos
        }
        val quiet = episode.quietSince?.let { since ->
            episode.lastQuiet?.let { (ageMillis(it, since) ?: 0) >= config.fallInactivityMillis }
        } == true
        if (!episode.fall) {
            if (!quiet || episode.quietSince?.let { ageMillis(it, episode.impact) in 1L..3_000L } != true) return null
            return Evidence(RiskContribution(RiskInput.Motion, config.impactQuietPoints * freshness,
                "Abrupt phone impact followed by inactivity. A human fall is unconfirmed."),
                episode.impact, corroborates = true, requiresPersistentPeer = true)
        }
        val extra = if (quiet) config.inactivity.points * freshness else 0.0
        if (quiet) adjustments += RiskAdjustment(extra, "Prolonged phone inactivity followed the possible fall.")
        return Evidence(RiskContribution(RiskInput.Motion, config.fall.points * freshness + extra,
            if (quiet) "Possible fall followed by sustained phone inactivity." else "Possible fall from phone motion."),
            episode.impact, persistent = quiet, corroborates = true)
    }

    private fun mildMotionEvidence(
        now: Long, activity: DetectionDetail.Activity?, adjustments: MutableList<RiskAdjustment>
    ): Evidence? {
        val shakeWindow = windows.getValue(DetectionType.Shake)
        val shake = shakeWindow.lastMatch(DetectionResult::matched)?.let {
            val sustained = shakeWindow.persistent(it, config, config.quietGapMillis, DetectionResult::matched)
            val relevance = if (activity?.pattern == ActivityPattern.Running && !sustained) 0.0 else 1.0
            Evidence(RiskContribution(RiskInput.Motion,
                config.shake.points * (if (sustained) 1.0 else 0.65) * relevance * signalFreshness(now, it.nanos),
                if (sustained) "Repeated phone shake pattern." else "Brief phone shake pattern."), it.nanos)
        }
        val abnormal = windows.getValue(DetectionType.AbnormalMotion).lastMatch(DetectionResult::matched)?.let {
            val relevance = when (activity?.pattern) {
                ActivityPattern.Running -> 0.0
                ActivityPattern.Walking -> 0.5
                else -> 1.0
            }
            val raw = config.abnormal.points * signalFreshness(now, it.nanos)
            val contextual = raw * relevance
            val reduction = if (baseline.typical(activity?.pattern, activity?.accelerationDeviation)) {
                minOf(config.baselineCap, contextual)
            } else 0.0
            if (raw > contextual) adjustments += RiskAdjustment(contextual - raw, "Ordinary movement cadence reduces unusual-motion weight.")
            if (reduction > 0) adjustments += RiskAdjustment(-reduction, "Session movement baseline reduced mild motion weight.")
            Evidence(RiskContribution(RiskInput.Motion, contextual - reduction, "Unusual phone movement."), it.nanos)
        }
        return listOfNotNull(shake, abnormal).maxByOrNull { it.contribution.points }
    }

    private fun acousticEvidence(now: Long): Evidence? {
        val window = windows.getValue(DetectionType.AcousticEvent)
        fun candidate(pattern: AcousticPattern, floor: Double, weight: EvidenceWeight, strong: Boolean): Evidence? {
            fun matches(result: DetectionResult): Boolean = result.matched() &&
                (result.detail as? DetectionDetail.Acoustic)?.pattern == pattern && (result.score ?: 0.0) >= floor
            val match = window.lastMatch(::matches) ?: return null
            val sustained = window.persistent(match, config, config.audioGapMillis, ::matches)
            if (!strong && !sustained) return null
            val points = weight.points * (if (sustained) 1.0 else 0.75) * signalFreshness(now, match.nanos)
            return Evidence(RiskContribution(RiskInput.Acoustic, points,
                if (strong) "YAMNet screaming match." else "Repeated YAMNet crying matches."),
                match.nanos, sustained, corroborates = strong)
        }
        return listOfNotNull(
            candidate(AcousticPattern.Scream, config.screamScoreFloor, config.scream, true),
            candidate(AcousticPattern.Crying, config.cryingScoreFloor, config.crying, false)
        ).maxByOrNull { it.contribution.points }
    }

    private fun speechEvidence(now: Long): Evidence? {
        val window = windows.getValue(DetectionType.SpeechDistress)
        val match = window.lastMatch { it.matched() } ?: return null
        val repeated = (match.result.detail as? DetectionDetail.Speech)?.repeatedInUtterance == true ||
            window.hasMatchBefore(match.nanos, 600..config.speechMillis, DetectionResult::matched)
        val full = if (repeated) config.repeatedSpeechPoints else config.singleSpeechPoints
        val points = full * freshness(now, match.nanos, config.speechMillis, config.speechGraceMillis)
        return Evidence(RiskContribution(RiskInput.Acoustic, points,
            if (repeated) "Repeated recognized emergency phrases." else "One recognized emergency phrase."),
            match.nanos, persistent = repeated, corroborates = repeated)
    }

    private fun textEvidence(now: Long): Evidence? =
        windows.getValue(DetectionType.EmergencyText).lastMatch { it.matched() }?.let {
            Evidence(RiskContribution(RiskInput.EmergencyText, config.text.points * signalFreshness(now, it.nanos),
                "A dedicated emergency-text source matched a request."), it.nanos, corroborates = true)
        }

    private fun recentDistressAcoustics(now: Long): Boolean =
        windows.getValue(DetectionType.AcousticEvent).lastMatch {
            val score = it.score ?: 0.0
            it.matched() && when ((it.detail as? DetectionDetail.Acoustic)?.pattern) {
                AcousticPattern.Scream -> score >= config.screamScoreFloor
                AcousticPattern.Crying -> score >= config.cryingScoreFloor
                else -> false
            }
        }?.let { signalFreshness(now, it.nanos) > 0 } == true

    private fun recentMatchedMotion(now: Long): Boolean = motionTypes.any { type ->
        windows.getValue(type).lastMatch(DetectionResult::matched)?.let { signalFreshness(now, it.nanos) > 0 } == true
    }

    private fun coverage(
        frame: RiskFrame, now: Long, context: DetectionDetail.Context?,
        wearable: SupplementalRisk?, geography: SupplementalRisk?
    ): Map<RiskInput, RiskAvailability> {
        val motion = motionTypes.map { availability(it, now) }
        return mapOf(
            RiskInput.Motion to when {
                RiskAvailability.Available in motion -> RiskAvailability.Available
                motion.all { it == RiskAvailability.Unavailable } -> RiskAvailability.Unavailable
                else -> RiskAvailability.Waiting
            },
            RiskInput.Acoustic to availability(DetectionType.AcousticEvent, now),
            RiskInput.EmergencyText to when {
                windows.getValue(DetectionType.EmergencyText).fresh(now, config.coverageMillis) != null ->
                    RiskAvailability.Available
                frame.detections.any { it.type == DetectionType.EmergencyText && it.source == SignalSource.ManualText } ->
                    RiskAvailability.TestOnly
                else -> RiskAvailability.Inactive
            },
            RiskInput.Location to when (context?.location) {
                SensorStatus.Receiving -> RiskAvailability.Available
                SensorStatus.Waiting, SensorStatus.Stale -> RiskAvailability.Waiting
                SensorStatus.Ready, null -> RiskAvailability.Inactive
                else -> RiskAvailability.Unavailable
            },
            RiskInput.Time to present(context?.daytime),
            RiskInput.Connectivity to present(context?.internetValidated),
            RiskInput.Wearable to present(wearable),
            RiskInput.Geography to present(geography)
        )
    }

    private fun present(value: Any?) = if (value == null) RiskAvailability.Unavailable else RiskAvailability.Available

    private fun availability(type: DetectionType, now: Long): RiskAvailability {
        val window = windows.getValue(type)
        if (window.fresh(now, config.coverageMillis) != null) return RiskAvailability.Available
        return when (window.latest?.result?.availability) {
            DetectionAvailability.Inactive -> RiskAvailability.Inactive
            DetectionAvailability.Unavailable -> RiskAvailability.Unavailable
            else -> RiskAvailability.Waiting
        }
    }

    private fun resolveLevel(score: Int?, now: Long, current: RiskLevel, persistentPair: Boolean): Pair<RiskLevel, String> {
        if (score == null) {
            pending = null
            return RiskLevel.UNASSESSED to if (current == RiskLevel.UNASSESSED) "Insufficient fresh signal coverage."
            else "Evidence expired or coverage dropped. Assessment paused."
        }
        val target = when {
            score >= config.critical -> RiskLevel.CRITICAL
            score >= config.high -> RiskLevel.HIGH
            score >= config.medium -> RiskLevel.MEDIUM
            else -> RiskLevel.LOW
        }
        if (current == RiskLevel.UNASSESSED) {
            pending = null
            return target to "Assessment started with fresh evidence."
        }
        if (current == RiskLevel.CRITICAL && !persistentPair) {
            pending = null
            return target to "Persistent independent corroboration ended."
        }
        val lowerBound = when (current) {
            RiskLevel.CRITICAL -> config.critical
            RiskLevel.HIGH -> config.high
            RiskLevel.MEDIUM -> config.medium
            else -> 0
        }
        if (current == target || (target < current && score >= lowerBound - config.hysteresisMargin)) {
            pending = null
            return current to if (target < current) "Holding the level inside the hysteresis band."
            else if (score == 0) "No weighted distress pattern matched in the available signals."
            else "Current level reflects the contributing signals."
        }
        val candidate = pending?.takeIf { it.target == target } ?: Transition(target, now)
        pending = candidate
        val required = if (target > current) config.escalationMillis else config.deescalationMillis
        if ((ageMillis(now, candidate.since) ?: 0) < required) return current to "Waiting for the index change to persist."
        pending = null
        return target to if (target > current) "Escalated after the higher index persisted."
        else "De-escalated after the lower index persisted."
    }

    private fun valid(result: DetectionResult, assessedAt: Instant, now: Long, time: Long): Boolean {
        if ((ageMillis(now, time) ?: Long.MAX_VALUE) >= maxOf(config.coverageMillis, config.contextMillis, config.fallMillis) ||
            result.timestamp?.let { it in Instant.EPOCH..latestSupportedTime &&
                it <= assessedAt.plusMillis(2_000) } != true ||
            result.score?.let { it !in 0.0..1.0 } == true || result.confidence?.let { it !in 0.0..1.0 } == true
        ) return false
        val source = when (result.type) {
            DetectionType.Fall -> SignalSource.MotionSensors
            DetectionType.AcousticEvent, DetectionType.SpeechDistress -> SignalSource.Microphone
            DetectionType.Context -> SignalSource.DeviceContext
            DetectionType.EmergencyText -> SignalSource.EmergencyTextInput
            else -> SignalSource.Accelerometer
        }
        if (result.source != source) return false
        if (result.availability != DetectionAvailability.Available) return true
        if (result.outcome == null) return false
        val method = if (result.type == DetectionType.AcousticEvent) DetectionMethod.MLModel else DetectionMethod.Heuristic
        if (result.method != method) return false
        if (result.outcome in setOf(DetectionOutcome.Detected, DetectionOutcome.NotDetected)) {
            val score = result.score ?: return false
            if (method == DetectionMethod.Heuristic && score != (if (result.matched()) 1.0 else 0.0)) return false
        }
        val impact = (result.detail as? DetectionDetail.Fall)?.impactNanos
        return if (result.type == DetectionType.Fall && result.matched()) {
            impact != null && (ageMillis(time, impact) ?: Long.MAX_VALUE) < config.fallMillis
        } else true
    }

    private fun ObservationWindow.fresh(now: Long, ttl: Long): StampedDetection? =
        latest?.takeIf { it.result.availability == DetectionAvailability.Available &&
            (ageMillis(now, it.nanos) ?: Long.MAX_VALUE) < ttl }

    private fun signalFreshness(now: Long, then: Long): Double =
        freshness(now, then, config.signalMillis, config.signalGraceMillis)

    private fun freshness(now: Long, then: Long, ttl: Long, grace: Long): Double {
        val age = ageMillis(now, then) ?: return 0.0
        if (age >= ttl) return 0.0
        val fullUntil = minOf(grace, ttl - 1)
        return if (age <= fullUntil) 1.0 else (ttl - age).toDouble() / (ttl - fullUntil)
    }

    private fun resetWindows() = windows.values.forEach { it.clear() }
}

private fun DetectionResult.matched() = outcome == DetectionOutcome.Detected

internal fun idleAssessment(at: Instant? = null, previous: RiskLevel = RiskLevel.UNASSESSED) = RiskAssessment(
    RiskLevel.UNASSESSED, null, at, emptyList(), emptyList(),
    RiskInput.entries.associateWith { RiskAvailability.Inactive },
    "Monitoring is stopped.", previous, assessmentLimits
)
