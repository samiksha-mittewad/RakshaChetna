import '../core/risk_level.dart';
import '../models/incident_record.dart';

/// Two made-up past incidents, so Incident History has something to show
/// before the user has triggered any real SOS in this session.
List<IncidentRecord> buildMockIncidentRecords() {
  final DateTime now = DateTime.now();

  final DateTime firstStart = now.subtract(const Duration(days: 3, minutes: 14));
  const int firstDuration = 300;

  final DateTime secondStart = now.subtract(const Duration(days: 11, hours: 2));
  const int secondDuration = 210;

  return [
    IncidentRecord(
      id: 'RC-88213',
      startedAt: firstStart,
      endedAt: firstStart.add(const Duration(seconds: firstDuration)),
      severity: RiskLevel.high,
      durationSeconds: firstDuration,
      contactsNotified: const ['Mom', 'Sister'],
    ),
    IncidentRecord(
      id: 'RC-77410',
      startedAt: secondStart,
      endedAt: secondStart.add(const Duration(seconds: secondDuration)),
      severity: RiskLevel.critical,
      durationSeconds: secondDuration,
      contactsNotified: const ['Mom', 'Sister', 'Best friend'],
      markedFalseAlarm: true,
    ),
  ];
}