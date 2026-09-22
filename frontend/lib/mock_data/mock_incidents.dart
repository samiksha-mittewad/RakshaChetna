import 'package:latlong2/latlong.dart';

import '../core/risk_level.dart';
import '../models/incident.dart';

/// Made-up incidents for the demo. They are grouped so the map shows a bit of
/// everything:
///  - Cluster A: recent and severe, so a critical area whose risk is rising.
///  - Cluster B: several moderate incidents, so a medium area that is falling.
///  - Cluster C: two small incidents, so a low area.
///  - Cluster D: a few recent incidents, so a medium area.
///  - Cluster E: very old incidents, which have faded and do not show.
///
/// Later these come from the backend.
const List<Incident> mockIncidents = [
  // Cluster A
  Incident(
    position: LatLng(18.5216, 73.8568),
    severity: RiskLevel.critical,
    daysAgo: 1,
  ),
  Incident(
    position: LatLng(18.5219, 73.8571),
    severity: RiskLevel.high,
    daysAgo: 3,
  ),
  Incident(
    position: LatLng(18.5212, 73.8562),
    severity: RiskLevel.medium,
    daysAgo: 5,
  ),
  Incident(
    position: LatLng(18.5220, 73.8559),
    severity: RiskLevel.high,
    daysAgo: 9,
  ),
  Incident(
    position: LatLng(18.5209, 73.8575),
    severity: RiskLevel.medium,
    daysAgo: 20,
  ),
  Incident(
    position: LatLng(18.5225, 73.8588),
    severity: RiskLevel.low,
    daysAgo: 2,
  ),

  // Cluster B
  Incident(
    position: LatLng(18.5126, 73.8702),
    severity: RiskLevel.high,
    daysAgo: 15,
  ),
  Incident(
    position: LatLng(18.5129, 73.8708),
    severity: RiskLevel.medium,
    daysAgo: 20,
  ),
  Incident(
    position: LatLng(18.5122, 73.8699),
    severity: RiskLevel.high,
    daysAgo: 25,
  ),
  Incident(
    position: LatLng(18.5131, 73.8711),
    severity: RiskLevel.critical,
    daysAgo: 28,
  ),
  Incident(
    position: LatLng(18.5124, 73.8706),
    severity: RiskLevel.medium,
    daysAgo: 10,
  ),
  Incident(
    position: LatLng(18.5128, 73.8703),
    severity: RiskLevel.low,
    daysAgo: 18,
  ),

  // Cluster C
  Incident(
    position: LatLng(18.5293, 73.8444),
    severity: RiskLevel.medium,
    daysAgo: 4,
  ),
  Incident(
    position: LatLng(18.5290, 73.8442),
    severity: RiskLevel.low,
    daysAgo: 8,
  ),

  // Cluster D
  Incident(
    position: LatLng(18.5052, 73.8562),
    severity: RiskLevel.high,
    daysAgo: 6,
  ),
  Incident(
    position: LatLng(18.5049, 73.8564),
    severity: RiskLevel.medium,
    daysAgo: 9,
  ),
  Incident(
    position: LatLng(18.5055, 73.8566),
    severity: RiskLevel.low,
    daysAgo: 14,
  ),

  // Cluster E (old)
  Incident(
    position: LatLng(18.5351, 73.8702),
    severity: RiskLevel.critical,
    daysAgo: 120,
  ),
  Incident(
    position: LatLng(18.5348, 73.8698),
    severity: RiskLevel.high,
    daysAgo: 150,
  ),
];