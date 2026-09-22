import 'package:flutter/material.dart';
import 'package:flutter_map/flutter_map.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:latlong2/latlong.dart';

import '../../core/risk_level.dart';
import '../../mock_data/mock_incidents.dart';
import '../../models/safe_zone.dart';
import '../../providers/safe_zones_provider.dart';
import '../../services/risk_grid.dart';
import 'risk_legend.dart';

/// The dynamic safety heat map from the synopsis (Phase 5): the map is cut
/// into cells, each cell's risk comes from nearby incidents (worse and more
/// recent incidents count for more), and old incidents fade over time.
/// Safe zones come from safeZonesProvider, so edits made on the Safe Zones
/// screen appear here immediately. Incidents are mock data for now; later
/// they come from the backend.
class SafetyMapScreen extends ConsumerStatefulWidget {
  const SafetyMapScreen({super.key});

  @override
  ConsumerState<SafetyMapScreen> createState() => _SafetyMapScreenState();
}

class _SafetyMapScreenState extends ConsumerState<SafetyMapScreen> {
  static const RiskGrid _grid = RiskGrid();
  static const LatLng _center = LatLng(18.5204, 73.8567); // Pune

  final MapController _mapController = MapController();

  /// Days into the future to preview, with no new incidents added.
  /// Moving this slider shows old incidents fading (Time-Based Risk Decay).
  double _previewDays = 0;

  GridCell? _selectedCell;

  List<GridCell> get _cells =>
      _grid.compute(mockIncidents, extraDays: _previewDays);

  /// GridCell is recomputed on every build, so we compare by position
  /// (row/col) rather than by object identity.
  bool _isSelected(GridCell cell) {
    final GridCell? selected = _selectedCell;
    return selected != null &&
        selected.row == cell.row &&
        selected.col == cell.col;
  }

  void _selectCell(LatLng point) {
    final (int row, int col) = _grid.cellOf(point);
    final List<GridCell> cells = _cells;
    GridCell? match;
    for (final GridCell cell in cells) {
      if (cell.row == row && cell.col == col) {
        match = cell;
        break;
      }
    }
    setState(() => _selectedCell = match);
  }

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);
    final TextTheme text = theme.textTheme;
    final List<GridCell> cells = _cells;
    final List<SafeZone> safeZones = ref.watch(safeZonesProvider);

    return Scaffold(
      appBar: AppBar(
        title: const Text('Safety map'),
        actions: [
          IconButton(
            onPressed: () => context.push('/safe-zones'),
            icon: const Icon(Icons.shield_outlined),
            tooltip: 'Manage safe zones',
          ),
        ],
      ),
      body: Stack(
        children: [
          FlutterMap(
            mapController: _mapController,
            options: MapOptions(
              initialCenter: _center,
              initialZoom: 14,
              minZoom: 11,
              maxZoom: 18,
              onTap: (tapPosition, point) => _selectCell(point),
            ),
            children: [
              TileLayer(
                urlTemplate: 'https://tile.openstreetmap.org/{z}/{x}/{y}.png',
                userAgentPackageName: 'com.example.raksha_chetna',
              ),
              PolygonLayer(
                polygons: [
                  for (final GridCell cell in cells)
                    Polygon(
                      points: _grid.cornersOf(cell.row, cell.col),
                      color: cell.level.color.withValues(
                        alpha: _isSelected(cell) ? 0.55 : 0.35,
                      ),
                      borderColor: cell.level.color,
                      borderStrokeWidth: _isSelected(cell) ? 2.5 : 1,
                    ),
                ],
              ),
              CircleLayer(
                circles: [
                  for (final SafeZone zone in safeZones)
                    CircleMarker(
                      point: zone.position,
                      radius: zone.radiusMeters,
                      useRadiusInMeter: true,
                      color: theme.colorScheme.primary.withValues(alpha: 0.12),
                      borderColor: theme.colorScheme.primary,
                      borderStrokeWidth: 2,
                    ),
                ],
              ),
              MarkerLayer(
                markers: [
                  for (final SafeZone zone in safeZones)
                    Marker(
                      point: zone.position,
                      width: 130,
                      height: 40,
                      alignment: Alignment.topCenter,
                      child: _SafeZoneLabel(name: zone.name),
                    ),
                ],
              ),
              RichAttributionWidget(
                attributions: [
                  TextSourceAttribution(
                    'OpenStreetMap contributors',
                  ),
                ],
              ),
            ],
          ),

          // Day slider: preview how the risk fades over time.
          Positioned(
            left: 16,
            right: 16,
            top: 16,
            child: _Panel(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    children: [
                      Icon(
                        Icons.schedule,
                        size: 18,
                        color: theme.colorScheme.primary,
                      ),
                      const SizedBox(width: 8),
                      Expanded(
                        child: Text(
                          _previewDays == 0
                              ? 'Risk right now'
                              : 'Preview: ${_previewDays.round()} days from '
                                  'now, no new incidents',
                          style: text.bodyMedium?.copyWith(
                            fontWeight: FontWeight.w600,
                          ),
                        ),
                      ),
                    ],
                  ),
                  Slider(
                    value: _previewDays,
                    min: 0,
                    max: 30,
                    divisions: 30,
                    label: '${_previewDays.round()} d',
                    onChanged: (value) {
                      setState(() {
                        _previewDays = value;
                        _selectedCell = null;
                      });
                    },
                  ),
                ],
              ),
            ),
          ),

          // Tapped-cell info panel.
          if (_selectedCell != null)
            Positioned(
              left: 16,
              right: 16,
              bottom: 16,
              child: _Panel(
                child: _CellDetails(
                  cell: _selectedCell!,
                  onClose: () => setState(() => _selectedCell = null),
                ),
              ),
            ),

          // Legend.
          Positioned(
            left: 16,
            bottom: _selectedCell != null ? null : 16,
            top: _selectedCell != null ? 16 : null,
            child: _selectedCell != null
                ? const SizedBox.shrink() // avoid overlapping the panel
                : _Panel(child: const RiskLegend()),
          ),
        ],
      ),
    );
  }
}

/// A rounded, slightly elevated card used for the overlays on the map.
class _Panel extends StatelessWidget {
  const _Panel({required this.child});

  final Widget child;

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);
    return Material(
      color: theme.colorScheme.surface,
      elevation: 3,
      borderRadius: BorderRadius.circular(14),
      child: Padding(
        padding: const EdgeInsets.all(12),
        child: child,
      ),
    );
  }
}

/// The small pill under a safe zone circle.
class _SafeZoneLabel extends StatelessWidget {
  const _SafeZoneLabel({required this.name});

  final String name;

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
      decoration: BoxDecoration(
        color: theme.colorScheme.surface,
        borderRadius: BorderRadius.circular(999),
        border: Border.all(color: theme.colorScheme.primary),
      ),
      child: Text(
        name,
        textAlign: TextAlign.center,
        style: theme.textTheme.labelSmall?.copyWith(
          color: theme.colorScheme.primary,
          fontWeight: FontWeight.w700,
        ),
      ),
    );
  }
}

/// What is shown when a cell on the map is tapped.
class _CellDetails extends StatelessWidget {
  const _CellDetails({required this.cell, required this.onClose});

  final GridCell cell;
  final VoidCallback onClose;

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);
    final TextTheme text = theme.textTheme;
    final (IconData trendIcon, String trendLabel) = switch (cell.trend) {
      RiskTrend.rising => (Icons.trending_up, 'Rising'),
      RiskTrend.falling => (Icons.trending_down, 'Falling'),
      RiskTrend.steady => (Icons.trending_flat, 'Steady'),
    };

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Row(
          children: [
            Container(
              width: 12,
              height: 12,
              decoration: BoxDecoration(
                color: cell.level.color,
                shape: BoxShape.circle,
              ),
            ),
            const SizedBox(width: 8),
            Expanded(
              child: Text(
                '${cell.level.label} risk area',
                style: text.titleMedium?.copyWith(fontWeight: FontWeight.w700),
              ),
            ),
            IconButton(
              onPressed: onClose,
              icon: const Icon(Icons.close),
              visualDensity: VisualDensity.compact,
            ),
          ],
        ),
        const SizedBox(height: 4),
        Text(
          '${cell.incidentCount} incident'
          '${cell.incidentCount == 1 ? '' : 's'} nearby · '
          'Score ${cell.score.round()}/100',
          style: text.bodyMedium?.copyWith(
            color: theme.colorScheme.onSurfaceVariant,
          ),
        ),
        const SizedBox(height: 4),
        Row(
          children: [
            Icon(trendIcon, size: 16, color: theme.colorScheme.onSurfaceVariant),
            const SizedBox(width: 4),
            Text(
              trendLabel,
              style: text.bodySmall?.copyWith(
                color: theme.colorScheme.onSurfaceVariant,
              ),
            ),
          ],
        ),
      ],
    );
  }
}