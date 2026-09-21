import 'package:flutter/material.dart';

/// A tiny line chart of recent readings.
/// The line grows in from the right until it fills [maxPoints] readings,
/// then slides left as new readings arrive.
class Sparkline extends StatelessWidget {
  const Sparkline({
    super.key,
    required this.values,
    required this.color,
    required this.minValue,
    required this.maxValue,
    this.maxPoints = 30,
    this.height = 44,
  });

  final List<double> values;
  final Color color;

  /// The values that sit at the bottom and top of the chart.
  final double minValue;
  final double maxValue;

  /// How many readings fit across the full width.
  final int maxPoints;
  final double height;

  @override
  Widget build(BuildContext context) {
    return SizedBox(
      height: height,
      width: double.infinity,
      child: CustomPaint(
        painter: _SparklinePainter(
          values: values,
          color: color,
          minValue: minValue,
          maxValue: maxValue,
          maxPoints: maxPoints,
        ),
      ),
    );
  }
}

class _SparklinePainter extends CustomPainter {
  _SparklinePainter({
    required this.values,
    required this.color,
    required this.minValue,
    required this.maxValue,
    required this.maxPoints,
  });

  final List<double> values;
  final Color color;
  final double minValue;
  final double maxValue;
  final int maxPoints;

  @override
  void paint(Canvas canvas, Size size) {
    if (values.length < 2) return;

    const double pad = 4; // keeps the line and end dot inside the box
    final double usableWidth = size.width - pad * 2;
    final double step = usableWidth / (maxPoints - 1);
    final double range = (maxValue - minValue) == 0 ? 1 : (maxValue - minValue);

    Offset pointAt(int i) {
      final double x = pad + usableWidth - (values.length - 1 - i) * step;
      final double t = ((values[i] - minValue) / range).clamp(0.0, 1.0).toDouble();
      final double y = pad + (size.height - pad * 2) * (1 - t);
      return Offset(x, y);
    }

    final Path path = Path()..moveTo(pointAt(0).dx, pointAt(0).dy);
    for (int i = 1; i < values.length; i++) {
      final Offset p = pointAt(i);
      path.lineTo(p.dx, p.dy);
    }

    final Paint line = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = 2.5
      ..strokeCap = StrokeCap.round
      ..strokeJoin = StrokeJoin.round
      ..color = color;
    canvas.drawPath(path, line);

    // A dot marks the newest reading.
    canvas.drawCircle(pointAt(values.length - 1), 4, Paint()..color = color);
  }

  @override
  bool shouldRepaint(_SparklinePainter oldDelegate) => true;
}