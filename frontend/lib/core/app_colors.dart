import 'package:flutter/material.dart';

/// Every color used in RakshaChetna lives here.
/// Change a color once and it changes across the whole app.
class AppColors {
  AppColors._();

  // Brand: deep teal
  static const Color primary = Color(0xFF0F766E);

  // Risk levels: used for the gauge arc, fills and tints
  static const Color riskLow = Color(0xFF22A06B);
  static const Color riskMedium = Color(0xFFF2A900);
  static const Color riskHigh = Color(0xFFF26B21);
  static const Color riskCritical = Color(0xFFD92D3A);

  // Risk levels: darker versions used for TEXT on light backgrounds,
  // so amber and orange stay readable.
  static const Color riskLowText = Color(0xFF0B6B45);
  static const Color riskMediumText = Color(0xFF8A5A00);
  static const Color riskHighText = Color(0xFFB34A0C);
  static const Color riskCriticalText = Color(0xFFB01F2B);

  // Light theme
  static const Color lightBackground = Color(0xFFF2F7F6);
  static const Color lightSurface = Color(0xFFFFFFFF);
  static const Color lightText = Color(0xFF10201E);
  static const Color lightDivider = Color(0xFFDCE6E4);

  // Dark theme
  static const Color darkBackground = Color(0xFF0C1413);
  static const Color darkSurface = Color(0xFF142120);
  static const Color darkText = Color(0xFFE8F1EF);
  static const Color darkDivider = Color(0xFF243634);
}
