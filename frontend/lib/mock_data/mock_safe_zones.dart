import 'package:latlong2/latlong.dart';

import '../models/safe_zone.dart';

/// Made-up starting safe zones for the demo. The user can add, edit and
/// remove these from the Safe Zones screen.
final List<SafeZone> mockSafeZones = [
  const SafeZone(
    id: 'sz1',
    name: 'Home',
    position: LatLng(18.5293, 73.8444),
    radiusMeters: 150,
  ),
  const SafeZone(
    id: 'sz2',
    name: 'College',
    position: LatLng(18.5052, 73.8562),
    radiusMeters: 200,
  ),
  const SafeZone(
    id: 'sz3',
    name: 'Workplace',
    position: LatLng(18.5351, 73.8702),
    radiusMeters: 150,
  ),
];