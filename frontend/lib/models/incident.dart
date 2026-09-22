import 'package:latlong2/latlong.dart';

import '../core/risk_level.dart';

/// One reported incident. Only the parts the safety map needs for now.
/// Later this will match the incident records from the backend.
class Incident {
  const Incident({
    required this.position,
    required this.severity,
    required this.daysAgo,
  });

  final LatLng position;
  final RiskLevel severity;

  /// How many days ago it happened. Recent incidents count for more.
  final double daysAgo;
}