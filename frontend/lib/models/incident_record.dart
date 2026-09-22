import '../core/risk_level.dart';

/// A completed emergency, saved to the user's Incident History.
/// Created when an alert on the Emergency screen ends.
class IncidentRecord {
  const IncidentRecord({
    required this.id,
    required this.startedAt,
    required this.endedAt,
    required this.severity,
    required this.durationSeconds,
    required this.contactsNotified,
    this.markedFalseAlarm = false,
  });

  final String id;
  final DateTime startedAt;
  final DateTime endedAt;
  final RiskLevel severity;
  final int durationSeconds;

  /// Names of the trusted contacts who were notified.
  final List<String> contactsNotified;

  /// Set when the user marks this incident as a false alarm
  /// (Phase 5: False Alarm Management).
  final bool markedFalseAlarm;

  IncidentRecord copyWith({bool? markedFalseAlarm}) {
    return IncidentRecord(
      id: id,
      startedAt: startedAt,
      endedAt: endedAt,
      severity: severity,
      durationSeconds: durationSeconds,
      contactsNotified: contactsNotified,
      markedFalseAlarm: markedFalseAlarm ?? this.markedFalseAlarm,
    );
  }
}