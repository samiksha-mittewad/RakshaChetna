import 'dart:math' as math;

import 'package:flutter/material.dart';

import '../../core/risk_level.dart';

/// A tiny line chart drawn with CustomPainter.
/// Each point is one day (or one bucket). No external package needed.
class IncidentsOverTimeChart extends StatelessWidget {
  const IncidentsOverTimeChart({
    super.key,
    required this.counts,
    required this.labels,
    this.height = 160,
  });

  final List<int> counts;
  final List<String> labels;
  final double height;

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);

    return SizedBox(
      height: height,
      width: double.infinity,
      child: CustomPaint(
        painter: _LineChartPainter(
          counts: counts,
          lineColor: theme.colorScheme.primary,
          fillColor: theme.colorScheme.primary.withValues(alpha: 0.15),
          gridColor: theme.colorScheme.outlineVariant.withValues(alpha: 0.5),
          labelColor: theme.colorScheme.onSurfaceVariant,
        ),
      ),
    );
  }
}

class _LineChartPainter extends CustomPainter {
  _LineChartPainter({
    required this.counts,
    required this.lineColor,
    required this.fillColor,
    required this.gridColor,
    required this.labelColor,
  });

  final List<int> counts;
  final Color lineColor;
  final Color fillColor;
  final Color gridColor;
  final Color labelColor;

  @override
  void paint(Canvas canvas, Size size) {
    if (counts.isEmpty) return;

    const double leftPad = 8;
    const double rightPad = 8;
    const double topPad = 12;
    const double bottomPad = 24;

    final double usableWidth = size.width - leftPad - rightPad;
    final double usableHeight = size.height - topPad - bottomPad;

    final int maxCount = counts.reduce(math.max);
    final int safeMax = maxCount == 0 ? 1 : maxCount;

    // Horizontal grid lines (3).
    final Paint grid = Paint()
      ..color = gridColor
      ..strokeWidth = 1;
    for (int i = 0; i <= 3; i++) {
      final double y = topPad + usableHeight * (i / 3);
      canvas.drawLine(Offset(leftPad, y), Offset(size.width - rightPad, y), grid);
    }

    // Points.
    final List<Offset> points = [];
    for (int i = 0; i < counts.length; i++) {
      final double x = counts.length == 1
          ? leftPad + usableWidth / 2
          : leftPad + usableWidth * (i / (counts.length - 1));
      final double y =
          topPad + usableHeight * (1 - counts[i] / safeMax);
      points.add(Offset(x, y));
    }

    // Fill area under the line.
    final Path fillPath = Path()..moveTo(points.first.dx, topPad + usableHeight);
    for (final Offset p in points) {
      fillPath.lineTo(p.dx, p.dy);
    }
    fillPath.lineTo(points.last.dx, topPad + usableHeight);
    fillPath.close();
    canvas.drawPath(fillPath, Paint()..color = fillColor);

    // Line.
    final Path linePath = Path()..moveTo(points.first.dx, points.first.dy);
    for (int i = 1; i < points.length; i++) {
      linePath.lineTo(points[i].dx, points[i].dy);
    }
    canvas.drawPath(
      linePath,
      Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = 2.5
        ..strokeCap = StrokeCap.round
        ..strokeJoin = StrokeJoin.round
        ..color = lineColor,
    );

    // Dots.
    final Paint dot = Paint()..color = lineColor;
    for (final Offset p in points) {
      canvas.drawCircle(p, 3.5, dot);
    }
  }

  @override
  bool shouldRepaint(_LineChartPainter oldDelegate) => true;
}

/// Counts incidents per risk level from a list of levels.
Map<RiskLevel, int> countBySeverity(Iterable<RiskLevel> levels) {
  final Map<RiskLevel, int> result = {
    for (final RiskLevel level in RiskLevel.values) level: 0,
  };
  for (final RiskLevel level in levels) {
    result[level] = (result[level] ?? 0) + 1;
  }
  return result;
}