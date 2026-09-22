import 'package:flutter/material.dart';
import 'package:flutter_map/flutter_map.dart';
import 'package:latlong2/latlong.dart';

import '../../models/safe_zone.dart';

/// Opens the add/edit safe zone form as a full page (it needs room for a
/// map). Returns the finished SafeZone, or null if the user cancelled.
Future<SafeZone?> showSafeZoneFormPage(
  BuildContext context, {
  SafeZone? existing,
}) {
  return Navigator.of(context).push<SafeZone>(
    MaterialPageRoute(builder: (context) => SafeZoneFormPage(existing: existing)),
  );
}

class SafeZoneFormPage extends StatefulWidget {
  const SafeZoneFormPage({super.key, this.existing});

  /// Null when adding a new zone; set when editing one.
  final SafeZone? existing;

  @override
  State<SafeZoneFormPage> createState() => _SafeZoneFormPageState();
}

class _SafeZoneFormPageState extends State<SafeZoneFormPage> {
  static const LatLng _defaultCenter = LatLng(18.5204, 73.8567); // Pune

  late final TextEditingController _nameController;
  late LatLng _position;
  late double _radius;

  @override
  void initState() {
    super.initState();
    final SafeZone? existing = widget.existing;
    _nameController = TextEditingController(text: existing?.name ?? '');
    _position = existing?.position ?? _defaultCenter;
    _radius = existing?.radiusMeters ?? 150;
  }

  @override
  void dispose() {
    _nameController.dispose();
    super.dispose();
  }

  bool get _canSave => _nameController.text.trim().isNotEmpty;

  void _save() {
    if (!_canSave) return;
    final SafeZone result = SafeZone(
      id: widget.existing?.id ??
          DateTime.now().millisecondsSinceEpoch.toString(),
      name: _nameController.text.trim(),
      position: _position,
      radiusMeters: _radius,
    );
    Navigator.of(context).pop(result);
  }

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);
    final bool isEditing = widget.existing != null;

    return Scaffold(
      appBar: AppBar(
        title: Text(isEditing ? 'Edit safe zone' : 'Add safe zone'),
        actions: [
          TextButton(
            onPressed: _canSave ? _save : null,
            child: const Text('Save'),
          ),
        ],
      ),
      body: Column(
        children: [
          Expanded(
            flex: 3,
            child: Stack(
              children: [
                FlutterMap(
                  options: MapOptions(
                    initialCenter: _position,
                    initialZoom: 15,
                    minZoom: 11,
                    maxZoom: 18,
                    onTap: (tapPosition, point) {
                      setState(() => _position = point);
                    },
                  ),
                  children: [
                    TileLayer(
                      urlTemplate:
                          'https://tile.openstreetmap.org/{z}/{x}/{y}.png',
                      userAgentPackageName: 'com.example.raksha_chetna',
                    ),
                    CircleLayer(
                      circles: [
                        CircleMarker(
                          point: _position,
                          radius: _radius,
                          useRadiusInMeter: true,
                          color:
                              theme.colorScheme.primary.withValues(alpha: 0.15),
                          borderColor: theme.colorScheme.primary,
                          borderStrokeWidth: 2,
                        ),
                      ],
                    ),
                    MarkerLayer(
                      markers: [
                        Marker(
                          point: _position,
                          width: 36,
                          height: 36,
                          alignment: Alignment.topCenter,
                          child: Icon(
                            Icons.location_on,
                            color: theme.colorScheme.primary,
                            size: 36,
                          ),
                        ),
                      ],
                    ),
                    RichAttributionWidget(
                      attributions: [
                        TextSourceAttribution('OpenStreetMap contributors'),
                      ],
                    ),
                  ],
                ),
                Positioned(
                  left: 12,
                  right: 12,
                  top: 12,
                  child: Material(
                    color: theme.colorScheme.surface,
                    elevation: 2,
                    borderRadius: BorderRadius.circular(10),
                    child: const Padding(
                      padding: EdgeInsets.symmetric(
                        horizontal: 12,
                        vertical: 8,
                      ),
                      child: Text('Tap the map to set the location'),
                    ),
                  ),
                ),
              ],
            ),
          ),
          Expanded(
            flex: 2,
            child: SingleChildScrollView(
              padding: const EdgeInsets.fromLTRB(24, 16, 24, 24),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  TextField(
                    controller: _nameController,
                    textCapitalization: TextCapitalization.words,
                    decoration: const InputDecoration(
                      labelText: 'Name',
                      hintText: 'e.g. Home, College, Workplace',
                      prefixIcon: Icon(Icons.label_outline),
                    ),
                    onChanged: (_) => setState(() {}),
                  ),
                  const SizedBox(height: 20),
                  Row(
                    children: [
                      const Icon(Icons.radar),
                      const SizedBox(width: 8),
                      Text(
                        'Radius: ${_radius.round()} m',
                        style: theme.textTheme.bodyLarge?.copyWith(
                          fontWeight: FontWeight.w600,
                        ),
                      ),
                    ],
                  ),
                  Slider(
                    value: _radius,
                    min: 50,
                    max: 500,
                    divisions: 45,
                    label: '${_radius.round()} m',
                    onChanged: (value) => setState(() => _radius = value),
                  ),
                ],
              ),
            ),
          ),
        ],
      ),
    );
  }
}