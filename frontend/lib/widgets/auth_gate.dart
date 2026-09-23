import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../providers/auth_provider.dart';

/// Watches the auth state and sends the user to the right place:
///  - Not signed in  → /login
///  - Signed in      → the app's current route (defaults to /home)
///
/// Wrapped by the router as `redirect:` so it runs on every navigation.
class AuthGate extends ConsumerWidget {
  const AuthGate({super.key, required this.child});

  final Widget child;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final AuthState auth = ref.watch(authProvider);

    // Wait until session restore finishes, so we don't flash the
    // login screen for signed-in users on cold start.
    if (!auth.initialized) {
      return const _BootScreen();
    }

    return child;
  }
}

/// Plain loading screen shown while the session is being restored.
class _BootScreen extends StatelessWidget {
  const _BootScreen();

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      body: Center(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(
              Icons.shield,
              size: 56,
              color: Theme.of(context).colorScheme.primary,
            ),
            const SizedBox(height: 20),
            const CircularProgressIndicator(),
          ],
        ),
      ),
    );
  }
}

/// Called by the router to decide whether the current location is allowed.
/// Returns null to allow, or a redirect path.
String? authRedirect({
  required AuthState auth,
  required GoRouterState state,
}) {
  final bool goingToAuth =
      state.matchedLocation == '/login' || state.matchedLocation == '/register';
  final bool signedIn = auth.isSignedIn;

  if (!signedIn && !goingToAuth) return '/login';
  if (signedIn && goingToAuth) return '/home';
  return null;
}