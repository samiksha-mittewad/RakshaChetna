import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../mock_data/mock_incident_records.dart';
import '../models/incident_record.dart';

/// Holds the incident history: two sample past incidents plus whatever the
/// user creates in this session by ending an alert on the Emergency screen.
class IncidentsNotifier extends Notifier<List<IncidentRecord>> {
  @override
  List<IncidentRecord> build() => buildMockIncidentRecords();

  /// Adds a new incident to the top of the list (most recent first).
  void add(IncidentRecord record) {
    state = [record, ...state];
  }

  /// Phase 5: False Alarm Management.
  void setFalseAlarm(String id, bool value) {
    state = [
      for (final IncidentRecord record in state)
        if (record.id == id)
          record.copyWith(markedFalseAlarm: value)
        else
          record,
    ];
  }
}

final NotifierProvider<IncidentsNotifier, List<IncidentRecord>>
    incidentsProvider =
    NotifierProvider<IncidentsNotifier, List<IncidentRecord>>(
  IncidentsNotifier.new,
);