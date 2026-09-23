import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../models/incident_record.dart';
import '../providers/auth_provider.dart';
import '../screens/admin/admin_dashboard_screen.dart';
import '../screens/auth/login_screen.dart';
import '../screens/auth/register_screen.dart';
import '../screens/contacts/contacts_screen.dart';
import '../screens/emergency/emergency_screen.dart';
import '../screens/home/home_screen.dart';
import '../screens/incidents/incident_detail_screen.dart';
import '../screens/incidents/incident_history_screen.dart';
import '../screens/map/safety_map_screen.dart';
import '../screens/monitoring/monitoring_screen.dart';
import '../screens/safe_zones/safe_zones_screen.dart';
import '../screens/settings/settings_screen.dart';
import '../screens/simulator/simulator_screen.dart';
import '../widgets/app_shell.dart';

/// The router is built once and kept alive. When the auth state changes,
/// we call `router.refresh()` so the redirect runs again and moves the
/// user to the right screen. We deliberately do NOT rebuild the router
/// itself, because that resets the whole navigation stack.
final Provider<GoRouter> appRouterProvider = Provider<GoRouter>((ref) {
  final GoRouter router = GoRouter(
    initialLocation: '/home',
    debugLogDiagnostics: true, // helpful while debugging
    redirect: (context, state) {
      // Read the CURRENT auth state each time redirect runs.
      final AuthState auth = ref.read(authProvider);
      final String location = state.matchedLocation;
      final bool goingToAuth = location == '/login' || location == '/register';
      final bool signedIn = auth.isSignedIn;

      // Still loading the session? Stay put (the AuthGate shows a loader).
      if (!auth.initialized) return null;

      if (!signedIn && !goingToAuth) return '/login';
      if (signedIn && goingToAuth) return '/home';
      return null;
    },
    routes: [
      GoRoute(
        path: '/login',
        builder: (context, state) => const LoginScreen(),
      ),
      GoRoute(
        path: '/register',
        builder: (context, state) => const RegisterScreen(),
      ),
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
          final IncidentRecord record = state.extra! as IncidentRecord;
          return IncidentDetailScreen(record: record);
        },
      ),
      GoRoute(
        path: '/safe-zones',
        builder: (context, state) => const SafeZonesScreen(),
      ),
      GoRoute(
        path: '/admin',
        builder: (context, state) => const AdminDashboardScreen(),
      ),
      GoRoute(
        path: '/simulator',
        builder: (context, state) => const SimulatorScreen(),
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

  // Tell the router to re-evaluate `redirect` whenever auth changes.
  ref.listen<AuthState>(authProvider, (previous, next) {
    router.refresh();
  });

  return router;
});