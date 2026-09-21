import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../screens/emergency/emergency_screen.dart';
import '../screens/home/home_screen.dart';
import '../widgets/app_shell.dart';
import '../widgets/coming_soon_screen.dart';

/// All the app's screens and their addresses.
/// Each tab is a "branch", so it remembers where you were when you switch tabs.
final GoRouter appRouter = GoRouter(
  initialLocation: '/home',
  routes: [
    // Full-screen: sits outside the tabs, so there is no bottom bar.
    GoRoute(
      path: '/emergency',
      builder: (context, state) => const EmergencyScreen(),
    ),
    StatefulShellRoute.indexedStack(
      builder: (context, state, navigationShell) {
        return AppShell(navigationShell: navigationShell);
      },
      branches: [
        StatefulShellBranch(
          routes: [
            GoRoute(
              path: '/home',
              builder: (context, state) => const HomeScreen(),
            ),
          ],
        ),
        StatefulShellBranch(
          routes: [
            GoRoute(
              path: '/monitor',
              builder: (context, state) => const ComingSoonScreen(
                title: 'Live monitoring',
                description:
                    'Movement, heart rate, voice and location readings will '
                    'appear here once the simulator is connected.',
                icon: Icons.monitor_heart_outlined,
              ),
            ),
          ],
        ),
        StatefulShellBranch(
          routes: [
            GoRoute(
              path: '/map',
              builder: (context, state) => const ComingSoonScreen(
                title: 'Safety map',
                description: 'The safety heat map will appear here.',
                icon: Icons.map_outlined,
              ),
            ),
          ],
        ),
        StatefulShellBranch(
          routes: [
            GoRoute(
              path: '/contacts',
              builder: (context, state) => const ComingSoonScreen(
                title: 'Trusted contacts',
                description: 'The people who get your alerts will appear here.',
                icon: Icons.people_outline,
              ),
            ),
          ],
        ),
        StatefulShellBranch(
          routes: [
            GoRoute(
              path: '/settings',
              builder: (context, state) => const ComingSoonScreen(
                title: 'Settings',
                description:
                    'Permissions, offline mode and privacy controls will '
                    'appear here.',
                icon: Icons.settings_outlined,
              ),
            ),
          ],
        ),
      ],
    ),
  ],
);