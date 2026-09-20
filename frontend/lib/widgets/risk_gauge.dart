import 'dart:math' as math;

import 'package:flutter/material.dart';

import '../core/risk_level.dart';

/// A 270-degree gauge showing the current risk score (0 to 100).
/// The arc sweeps to the new score and shifts color when the level changes.
class RiskGauge extends StatelessWidget {
  const RiskGauge({
    super.key,
    required this.score,
    required this.level,
    this.size = 260,
  });

  /// Risk score from 0 to 100.
  final double score;
  final RiskLevel level;
  final double size;

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);
    final bool reduceMotion = MediaQuery.disableAnimationsOf(context);
    final Duration duration =
        reduceMotion ? Duration.zero : const Duration(milliseconds: 700);
    final Color textColor = level.textColor(theme.brightness);
    final double target = (score.clamp(0.0, 100.0)) / 100.0;

    return Semantics(
      label: 'Risk score ${score.round()} out of 100. ${level.label} risk.',
      child: ExcludeSemantics(
        child: TweenAnimationBuilder<Color?>(
          tween: ColorTween(end: level.color),
          duration: duration,
          builder: (context, animatedColor, _) {
            return TweenAnimationBuilder<double>(
              tween: Tween<double>(end: target),
              duration: duration,
              curve: Curves.easeOutCubic,
              builder: (context, progress, _) {
                return SizedBox(
                  width: size,
                  height: size,
                  child: Stack(
                    alignment: Alignment.center,
                    children: [
                      CustomPaint(
                        size: Size(size, size),
                        painter: _GaugePainter(
                          progress: progress,
                          color: animatedColor ?? level.color,
                          trackColor: theme.colorScheme.onSurface
                              .withValues(alpha: 0.10),
                        ),
                      ),
                      Column(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          Text(
                            '${(progress * 100).round()}',
                            style: theme.textTheme.displayLarge?.copyWith(
                              fontSize: size * 0.28,
                              fontWeight: FontWeight.w800,
                              height: 1,
                              color: textColor,
                            ),
                          ),
                          const SizedBox(height: 4),
                          Text(
                            'risk score',
                            style: theme.textTheme.bodyMedium?.copyWith(
                              color: theme.colorScheme.onSurfaceVariant,
                            ),
                          ),
                          const SizedBox(height: 12),
                          _LevelPill(level: level),
                        ],
                      ),
                    ],
                  ),
                );
              },
            );
          },
        ),
      ),
    );
  }
}

/// Small rounded label under the score, e.g. "Low risk".
class _LevelPill extends StatelessWidget {
  const _LevelPill({required this.level});

  final RiskLevel level;

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 6),
      decoration: BoxDecoration(
        color: level.color.withValues(alpha: 0.16),
        borderRadius: BorderRadius.circular(999),
      ),
      child: Text(
        '${level.label} risk',
        style: theme.textTheme.labelLarge?.copyWith(
          color: level.textColor(theme.brightness),
          fontWeight: FontWeight.w700,
        ),
      ),
    );
  }
}

/// Draws the grey track and the colored progress arc.
class _GaugePainter extends CustomPainter {
  _GaugePainter({
    required this.progress,
    required this.color,
    required this.trackColor,
  });

  final double progress; // 0.0 to 1.0
  final Color color;
  final Color trackColor;

  @override
  void paint(Canvas canvas, Size size) {
    const double strokeWidth = 18;
    const double startAngle = math.pi * 0.75; // bottom-left
    const double totalSweep = math.pi * 1.5; // 270 degrees

    final Rect rect = Rect.fromLTWH(
      strokeWidth / 2,
      strokeWidth / 2,
      size.width - strokeWidth,
      size.height - strokeWidth,
    );

    final Paint track = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = strokeWidth
      ..strokeCap = StrokeCap.round
      ..color = trackColor;

    final Paint fill = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = strokeWidth
      ..strokeCap = StrokeCap.round
      ..color = color;

    canvas.drawArc(rect, startAngle, totalSweep, false, track);

    final double sweep = totalSweep * progress.clamp(0.0, 1.0);
    if (sweep > 0) {
      canvas.drawArc(rect, startAngle, sweep, false, fill);
    }
  }

  @override
  bool shouldRepaint(_GaugePainter oldDelegate) {
    return oldDelegate.progress != progress ||
        oldDelegate.color != color ||
        oldDelegate.trackColor != trackColor;
  }
}
