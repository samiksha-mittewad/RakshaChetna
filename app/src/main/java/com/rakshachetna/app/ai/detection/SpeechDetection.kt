package com.rakshachetna.app.ai.detection

import com.rakshachetna.app.domain.model.*
import java.time.Instant

private val classifier = EmergencyTextClassifier()

internal fun classifySpeech(text: String, at: Instant, nanos: Long): DetectionResult =
    classifier.classify(text, at).copy(
        type = DetectionType.SpeechDistress,
        source = SignalSource.Microphone,
        observedAtNanos = nanos,
        detail = DetectionDetail.Speech(classifier.repeatsRequest(text))
    )

internal fun speechStatus(at: Instant, nanos: Long, availability: DetectionAvailability) =
    DetectionResult(DetectionType.SpeechDistress, SignalSource.Microphone, DetectionMethod.Heuristic,
        availability, at,
        when (availability) {
            DetectionAvailability.Unavailable -> "Offline English speech model or microphone unavailable."
            DetectionAvailability.Inactive -> "Enable microphone monitoring to use offline English speech."
            else -> "Waiting for a finalized English utterance."
        }, observedAtNanos = nanos)
