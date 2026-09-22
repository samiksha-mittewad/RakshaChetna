import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'core/app_router.dart';
import 'core/app_theme.dart';
import 'providers/theme_mode_provider.dart';

void main() {
  // ProviderScope is needed for Riverpod, which holds shared app state
  // such as trusted contacts and the theme mode.
  runApp(const ProviderScope(child: RakshaChetnaApp()));
}

class RakshaChetnaApp extends ConsumerWidget {
  const RakshaChetnaApp({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final ThemeMode themeMode = ref.watch(themeModeProvider);

    return MaterialApp.router(
      title: 'RakshaChetna',
      debugShowCheckedModeBanner: false,
      theme: AppTheme.light,
      darkTheme: AppTheme.dark,
      themeMode: themeMode,
      routerConfig: appRouter,
    );
  }
}