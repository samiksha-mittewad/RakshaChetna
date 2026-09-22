import 'dart:math' as math;

import 'package:latlong2/latlong.dart';

import '../core/risk_level.dart';
import '../models/incident.dart';

enum RiskTrend { rising, steady, falling }

/// One square of the map with its risk score.
class GridCell {
  const GridCell({
    required this.row,
    required this.col,
    required this.score,
    required this.level,
    required this.incidentCount,
    required this.trend,
  });

  final int row;
  final int col;

  /// 0 to 100.
  final double score;
  final RiskLevel level;
  final int incidentCount;
  final RiskTrend trend;
}

/// Turns incidents into area risk, the way the synopsis describes (Phase 5):
///
///   Incident -> Location -> Spatial cell -> Severity weight
///            -> Recency weight -> Area risk
///
/// - The map is cut into square cells.
/// - Every incident lands in one cell.
/// - Worse incidents count for more (severity weight).
/// - Older incidents count for less (recency weight): each [halfLifeDays]
///   an incident's influence halves, so an area is not marked dangerous
///   forever because of something old.
class RiskGrid {
  const RiskGrid({
    this.cellSize = 0.004, // degrees, roughly 440 m
    this.halfLifeDays = 14.0,
    this.scoreScale = 6.0,
    this.minVisibleScore = 8.0,
  });

  final double cellSize;
  final double halfLifeDays;

  /// Turns the weighted sum into a 0 to 100 score.
  final double scoreScale;

  /// Cells scoring below this are left off the map.
  final double minVisibleScore;

  static const Map<RiskLevel, double> _severityWeight = {
    RiskLevel.low: 1.0,
    RiskLevel.medium: 2.0,
    RiskLevel.high: 4.0,
    RiskLevel.critical: 8.0,
  };

  /// Which cell a point on the map falls into.
  (int, int) cellOf(LatLng point) {
    return (
      (point.latitude / cellSize).floor(),
      (point.longitude / cellSize).floor(),
    );
  }

  /// The four corners of a cell, for drawing it.
  List<LatLng> cornersOf(int row, int col) {
    final double south = row * cellSize;
    final double north = (row + 1) * cellSize;
    final double west = col * cellSize;
    final double east = (col + 1) * cellSize;
    return [
      LatLng(south, west),
      LatLng(south, east),
      LatLng(north, east),
      LatLng(north, west),
    ];
  }

  static RiskLevel levelForScore(double score) {
    if (score < 25) return RiskLevel.low;
    if (score < 50) return RiskLevel.medium;
    if (score < 75) return RiskLevel.high;
    return RiskLevel.critical;
  }

  /// Weighted sum for one cell. [shiftDays] moves "now" forward (positive)
  /// or back (negative). Incidents that had not happened yet are skipped.
  double _rawScore(List<Incident> incidents, double shiftDays) {
    double total = 0;
    for (final Incident incident in incidents) {
      final double age = incident.daysAgo + shiftDays;
      if (age < 0) continue;
      final double severity = _severityWeight[incident.severity] ?? 1.0;
      final double recency = math.pow(0.5, age / halfLifeDays).toDouble();
      total += severity * recency;
    }
    return total;
  }

  /// Risk for every cell that is worth showing.
  /// [extraDays] looks into the future with no new incidents, so you can see
  /// the risk fade.
  List<GridCell> compute(List<Incident> incidents, {double extraDays = 0}) {
    final Map<(int, int), List<Incident>> byCell = {};
    for (final Incident incident in incidents) {
      byCell.putIfAbsent(cellOf(incident.position), () => []).add(incident);
    }

    final List<GridCell> cells = [];
    for (final MapEntry<(int, int), List<Incident>> entry in byCell.entries) {
      final double now =
          math.min(100.0, _rawScore(entry.value, extraDays) * scoreScale);
      if (now < minVisibleScore) continue;

      // Compare with a week earlier to find the trend.
      final double weekAgo =
          math.min(100.0, _rawScore(entry.value, extraDays - 7) * scoreScale);
      final double change = now - weekAgo;
      final RiskTrend trend = change > 2
          ? RiskTrend.rising
          : change < -2
              ? RiskTrend.falling
              : RiskTrend.steady;

      cells.add(
        GridCell(
          row: entry.key.$1,
          col: entry.key.$2,
          score: now,
          level: levelForScore(now),
          incidentCount: entry.value.length,
          trend: trend,
        ),
      );
    }
    return cells;
  }
}
