import 'package:flutter/material.dart';

import 'app_colors.dart';

/// The four risk levels from the synopsis (Phase 3 and Phase 4).
enum RiskLevel {
  low(
    label: 'Low',
    message: 'All good. We are quietly keeping watch.',
    color: AppColors.riskLow,
    strongColor: AppColors.riskLowText,
  ),
  medium(
    label: 'Medium',
    message: 'Something looks unusual. Monitoring has increased.',
    color: AppColors.riskMedium,
    strongColor: AppColors.riskMediumText,
  ),
  high(
    label: 'High',
    message: 'Your trusted contacts are being notified.',
    color: AppColors.riskHigh,
    strongColor: AppColors.riskHighText,
  ),
  critical(
    label: 'Critical',
    message: 'Emergency response has started.',
    color: AppColors.riskCritical,
    strongColor: AppColors.riskCriticalText,
  );

  const RiskLevel({
    required this.label,
    required this.message,
    required this.color,
    required this.strongColor,
  });

  final String label;
  final String message;

  /// Bright color for arcs, fills and tints.
  final Color color;

  /// Darker color for text on light backgrounds.
  final Color strongColor;

  /// Picks the readable text color for the current theme.
  Color textColor(Brightness brightness) {
    return brightness == Brightness.dark ? color : strongColor;
  }
}
