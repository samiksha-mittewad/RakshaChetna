import 'package:latlong2/latlong.dart';

/// A place the user has marked safe, such as home, college or work.
/// Used for geofencing: knowing when the user enters or leaves it.
class SafeZone {
  const SafeZone({
    required this.name,
    required this.position,
    required this.radiusMeters,
  });

  final String name;
  final LatLng position;
  final double radiusMeters;
}