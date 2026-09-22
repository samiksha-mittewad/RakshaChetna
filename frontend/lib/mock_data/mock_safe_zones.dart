import 'package:latlong2/latlong.dart';

import '../models/safe_zone.dart';

/// Made-up safe zones for the demo. Later the user sets these up themselves
/// in the Safe Zones screen.
const List<SafeZone> mockSafeZones = [
  SafeZone(
    name: 'Home',
    position: LatLng(18.5293, 73.8444),
    radiusMeters: 150,
  ),
  SafeZone(
    name: 'College',
    position: LatLng(18.5052, 73.8562),
    radiusMeters: 200,
  ),
  SafeZone(
    name: 'Workplace',
    position: LatLng(18.5351, 73.8702),
    radiusMeters: 150,
  ),
];