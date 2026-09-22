import 'package:flutter/material.dart';

import '../../core/risk_level.dart';

/// Small row of colored dots explaining what each map color means.
class RiskLegend extends StatelessWidget {
  const RiskLegend({super.key});

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);

    return Wrap(
      spacing: 16,
      runSpacing: 4,
      children: [
        for (final RiskLevel level in RiskLevel.values)
          Row(
            mainAxisSize: MainAxisSize.min,
            children: [
              Container(
                width: 10,
                height: 10,
                decoration: BoxDecoration(
                  color: level.color,
                  shape: BoxShape.circle,
                ),
              ),
              const SizedBox(width: 6),
              Text(level.label, style: theme.textTheme.bodySmall),
            ],
          ),
      ],
    );
  }
}