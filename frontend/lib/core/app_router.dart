import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../models/incident_record.dart';
import '../screens/admin/admin_dashboard_screen.dart';
import '../screens/contacts/contacts_screen.dart';
import '../screens/emergency/emergency_screen.dart';
import '../screens/home/home_screen.dart';
import '../screens/incidents/incident_detail_screen.dart';
import '../screens/incidents/incident_history_screen.dart';
import '../screens/map/safety_map_screen.dart';
import '../screens/monitoring/monitoring_screen.dart';
import '../screens/safe_zones/safe_zones_screen.dart';
import '../screens/settings/settings_screen.dart';
import '../widgets/app_shell.dart';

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
    GoRoute(
      path: '/incidents',
      builder: (context, state) => const IncidentHistoryScreen(),
    ),
    GoRoute(
      path: '/incidents/detail',
      builder: (context, state) {
        // The incident record is passed directly rather than encoded in the
        // URL, since it is not something the user would type or bookmark.
        final IncidentRecord record = state.extra! as IncidentRecord;
        return IncidentDetailScreen(record: record);
      },
    ),
    GoRoute(
      path: '/safe-zones',
      builder: (context, state) => const SafeZonesScreen(),
    ),
    // Admin dashboard: wide, desktop-style layout, sits outside the tabs.
    GoRoute(
      path: '/admin',
      builder: (context, state) => const AdminDashboardScreen(),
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
              builder: (context, state) => const MonitoringScreen(),
            ),
          ],
        ),
        StatefulShellBranch(
          routes: [
            GoRoute(
              path: '/map',
              builder: (context, state) => const SafetyMapScreen(),
            ),
          ],
        ),
        StatefulShellBranch(
          routes: [
            GoRoute(
              path: '/contacts',
              builder: (context, state) => const ContactsScreen(),
            ),
          ],
        ),
        StatefulShellBranch(
          routes: [
            GoRoute(
              path: '/settings',
              builder: (context, state) => const SettingsScreen(),
            ),
          ],
        ),
      ],
    ),
  ],
);