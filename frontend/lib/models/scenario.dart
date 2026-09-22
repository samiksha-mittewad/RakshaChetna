import '../core/risk_level.dart';

/// A predefined situation the simulator can force.
/// Each scenario defines what every sensor "reads", plus context that the
/// Smart Safety Brain uses to interpret those readings (e.g. a high heart
/// rate while running is not an emergency).
class Scenario {
  const Scenario({
    required this.id,
    required this.label,
    required this.description,
    required this.heartRate,
    required this.movement,
    required this.voiceStress,
    required this.speed,
    required this.activity,
    required this.areaRisk,
    required this.timeOfDay,
  });

  final String id;
  final String label;
  final String description;

  /// Simulated sensor readings.
  final double heartRate; // bpm
  final double movement; // 0..100
  final double voiceStress; // 0..100
  final double speed; // km/h

  /// Context that the fusion step uses.
  final String activity; // "Still", "Walking", "Running", "Sudden movement"
  final String areaRisk; // "Low", "Medium", "High", "Critical"
  final String timeOfDay; // "Day", "Night"
}

/// The output of the Smart Safety Brain: a fused risk score plus a short
/// explanation of which signals drove it. Mirrors Phase 3 of the synopsis.
class RiskAssessment {
  const RiskAssessment({
    required this.score,
    required this.level,
    required this.contributions,
  });

  /// 0..100.
  final double score;
  final RiskLevel level;

  /// Human-readable list of "which signal pushed the score".
  /// Each entry is (signal name, contribution weight 0..1).
  final List<({String signal, double weight})> contributions;
}

/// The fusion logic. This is a simple weighted sum, but it demonstrates the
/// key idea: context matters. High heart rate while running is not a threat;
/// high voice stress while still is.
class SmartSafetyBrain {
  const SmartSafetyBrain();

  RiskAssessment assess(Scenario s) {
    // --- Signal scores, each 0..1 ---

    // Heart rate: mild contribution. Running context halves it.
    double hrScore = ((s.heartRate - 70) / 100).clamp(0.0, 1.0);
    if (s.activity == 'Running') hrScore *= 0.4;

    // Movement: sudden > active.
    final double moveScore =
        (s.movement / 100).clamp(0.0, 1.0) * (s.activity == 'Running' ? 0.5 : 1.0);

    // Voice stress: direct.
    final double voiceScore = (s.voiceStress / 100).clamp(0.0, 1.0);

    // Speed: moderate. Running doesn't count.
    double speedScore = (s.speed / 15).clamp(0.0, 1.0);
    if (s.activity == 'Running') speedScore *= 0.3;

    // Area risk: mild.
    final double areaScore = switch (s.areaRisk) {
      'Critical' => 0.9,
      'High' => 0.7,
      'Medium' => 0.4,
      _ => 0.1,
    };

    // Night multiplier (applied to voice + movement only).
    final double night = s.timeOfDay == 'Night' ? 1.15 : 1.0;

    final double v = voiceScore * night;
    final double m = moveScore * night;

    // Weights from the synopsis: voice and movement weigh more than
    // heart rate alone, since a single signal is never enough.
    const double wVoice = 0.35;
    const double wMove = 0.25;
    const double wHeart = 0.20;
    const double wSpeed = 0.10;
    const double wArea = 0.10;

    final double raw =
        v * wVoice + m * wMove + hrScore * wHeart + speedScore * wSpeed + areaScore * wArea;

    final double score = (raw * 100).clamp(0.0, 100.0);

    return RiskAssessment(
      score: score,
      level: _levelFor(score),
      contributions: [
        (signal: 'Voice stress', weight: v * wVoice),
        (signal: 'Movement', weight: m * wMove),
        (signal: 'Heart rate', weight: hrScore * wHeart),
        (signal: 'Speed', weight: speedScore * wSpeed),
        (signal: 'Area risk', weight: areaScore * wArea),
      ]..sort((a, b) => b.weight.compareTo(a.weight)),
    );
  }

  static RiskLevel _levelFor(double score) {
    if (score < 25) return RiskLevel.low;
    if (score < 50) return RiskLevel.medium;
    if (score < 75) return RiskLevel.high;
    return RiskLevel.critical;
  }
}