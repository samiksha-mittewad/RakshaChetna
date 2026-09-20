import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'core/app_theme.dart';
import 'screens/home/home_screen.dart';

void main() {
  // ProviderScope is needed for Riverpod, which we will use for app state.
  runApp(const ProviderScope(child: RakshaChetnaApp()));
}

class RakshaChetnaApp extends StatelessWidget {
  const RakshaChetnaApp({super.key});

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'RakshaChetna',
      debugShowCheckedModeBanner: false,
      theme: AppTheme.light,
      darkTheme: AppTheme.dark,
      themeMode: ThemeMode.system, // follows the phone's light/dark setting
      home: const HomeScreen(),
    );
  }
}