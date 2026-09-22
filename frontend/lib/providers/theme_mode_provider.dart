import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

/// The app's current theme mode. Starts by following the phone's setting,
/// and the Settings screen can override it to always-light or always-dark.
final StateProvider<ThemeMode> themeModeProvider =
    StateProvider<ThemeMode>((ref) => ThemeMode.system);