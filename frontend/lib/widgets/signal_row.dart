import 'package:flutter/material.dart';

import '../core/risk_level.dart';
import 'sparkline.dart';

/// One live signal: icon, name, a plain-language status, the current value,
/// and a small chart of recent readings.
class SignalRow extends StatelessWidget {
  const SignalRow({
    super.key,
    required this.icon,
    required this.label,
    required this.value,
    required this.unit,
    required this.status,
    required this.level,
    required this.history,
    required this.minValue,
    required this.maxValue,
  });

  final IconData icon;
  final String label;
  final String value;
  final String unit;

  /// Plain words, e.g. "Calm" or "Signs of distress".
  final String status;

  /// How concerning this reading is. Low means normal.
  final RiskLevel level;

  final List<double> history;
  final double minValue;
  final double maxValue;

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);
    final Color statusColor = level.textColor(theme.brightness);
    final Color lineColor =
        level == RiskLevel.low ? theme.colorScheme.primary : level.color;

    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 16),
      child: Semantics(
        label: '$label $value $unit. $status.',
        child: ExcludeSemantics(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                children: [
                  Icon(icon, size: 22, color: theme.colorScheme.primary),
                  const SizedBox(width: 12),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          label,
                          style: theme.textTheme.bodyLarge?.copyWith(
                            fontWeight: FontWeight.w600,
                          ),
                        ),
                        Text(
                          status,
                          style: theme.textTheme.bodySmall?.copyWith(
                            color: statusColor,
                            fontWeight: FontWeight.w600,
                          ),
                        ),
                      ],
                    ),
                  ),
                  Text(
                    value,
                    style: theme.textTheme.headlineSmall?.copyWith(
                      fontWeight: FontWeight.w800,
                    ),
                  ),
                  const SizedBox(width: 4),
                  Text(
                    unit,
                    style: theme.textTheme.bodySmall?.copyWith(
                      color: theme.colorScheme.onSurfaceVariant,
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 12),
              Sparkline(
                values: history,
                color: lineColor,
                minValue: minValue,
                maxValue: maxValue,
              ),
            ],
          ),
        ),
      ),
    );
  }
}