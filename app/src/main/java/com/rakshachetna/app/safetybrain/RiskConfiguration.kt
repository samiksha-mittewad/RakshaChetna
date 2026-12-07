package com.rakshachetna.app.safetybrain

internal data class EvidenceWeight(val severity: Double, val reliability: Double) {
    init {
        require(severity in 0.0..100.0 && reliability in 0.0..1.0)
    }
    val points get() = severity * reliability
}

internal data class RiskConfiguration(
    val medium: Int = 25,
    val high: Int = 55,
    val critical: Int = 80,
    val hysteresisMargin: Int = 5,
    val escalationMillis: Long = 1_200,
    val deescalationMillis: Long = 3_000,
    val coverageMillis: Long = 3_000,
    val signalMillis: Long = 4_000,
    val signalGraceMillis: Long = 1_300,
    val fallMillis: Long = 14_000,
    val fallGraceMillis: Long = 5_000,
    val fallInactivityMillis: Long = 2_400,
    val quietGapMillis: Long = 1_100,
    val persistenceMillis: Long = 1_600,
    val persistenceObservations: Int = 3,
    val audioGapMillis: Long = 1_800,
    val correlationMillis: Long = 7_000,
    val contextMillis: Long = 12_000,
    val wearableMillis: Long = 6_000,
    val screamScoreFloor: Double = 0.55,
    val cryingScoreFloor: Double = 0.65,
    val fall: EvidenceWeight = EvidenceWeight(50.0, 0.8),
    val inactivity: EvidenceWeight = EvidenceWeight(30.0, 0.8),
    val shake: EvidenceWeight = EvidenceWeight(22.0, 0.65),
    val abnormal: EvidenceWeight = EvidenceWeight(20.0, 0.6),
    val scream: EvidenceWeight = EvidenceWeight(36.0, 0.7),
    val crying: EvidenceWeight = EvidenceWeight(18.0, 0.6),
    val text: EvidenceWeight = EvidenceWeight(38.0, 0.85),
    val wearable: EvidenceWeight = EvidenceWeight(28.0, 0.55),
    val correlationPoints: Double = 12.0,
    val persistencePoints: Double = 8.0,
    val speechMillis: Long = 8_000,
    val speechGraceMillis: Long = 4_000,
    val repeatedSpeechPoints: Double = 30.0,
    val singleSpeechPoints: Double = 14.0,
    val impactQuietPoints: Double = 28.0,
    val geographicalCap: Double = 8.0,
    val baselineCap: Double = 4.0,
    val baselineObservations: Int = 12
) {
    init {
        require(medium in 1 until high && high < critical && critical <= 100)
        require(hysteresisMargin in 0 until medium && escalationMillis >= 0 && deescalationMillis >= 0)
        require(signalGraceMillis in 0 until signalMillis && fallGraceMillis in 0 until fallMillis)
        require(persistenceObservations in 2..32 && baselineObservations >= 2)
        require(screamScoreFloor in 0.0..1.0 && cryingScoreFloor in 0.0..1.0)
        require(listOf(correlationPoints, persistencePoints, geographicalCap, baselineCap).all { it in 0.0..100.0 })
        require(listOf(coverageMillis, fallInactivityMillis, quietGapMillis, persistenceMillis,
            audioGapMillis, correlationMillis, contextMillis, wearableMillis).all { it > 0 })
    }
}
