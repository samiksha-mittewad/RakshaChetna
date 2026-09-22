import 'package:latlong2/latlong.dart';

/// A place the user has marked safe, such as home, college or work.
/// Used for geofencing: knowing when the user enters or leaves it.
class SafeZone {
  const SafeZone({
    required this.id,
    required this.name,
    required this.position,
    required this.radiusMeters,
  });

  final String id;
  final String name;
  final LatLng position;
  final double radiusMeters;

  SafeZone copyWith({String? name, LatLng? position, double? radiusMeters}) {
    return SafeZone(
      id: id,
      name: name ?? this.name,
      position: position ?? this.position,
      radiusMeters: radiusMeters ?? this.radiusMeters,
    );
  }
}