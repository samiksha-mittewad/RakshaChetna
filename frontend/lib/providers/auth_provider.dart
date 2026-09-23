import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../models/auth_state.dart';
import '../services/auth_service.dart';

/// The auth service (mock for now).
final authServiceProvider = Provider<AuthService>((ref) => AuthService());

/// The state of the auth layer.
class AuthState {
  const AuthState({
    this.user,
    this.loading = false,
    this.error,
    this.initialized = false,
  });

  /// The signed-in user, or null.
  final AppUser? user;

  /// True while a login/register call is in flight.
  final bool loading;

  /// The last error message, if any.
  final String? error;

  /// True once we've checked storage on app start.
  final bool initialized;

  bool get isSignedIn => user != null;

  AuthState copyWith({
    AppUser? user,
    bool? loading,
    String? error,
    bool? initialized,
    bool clearError = false,
  }) {
    return AuthState(
      user: user ?? this.user,
      loading: loading ?? this.loading,
      error: clearError ? null : (error ?? this.error),
      initialized: initialized ?? this.initialized,
    );
  }
}

class AuthNotifier extends Notifier<AuthState> {
  @override
  AuthState build() {
    // Seed the demo account, then restore any previous session.
    Future.microtask(() async {
      await ref.read(authServiceProvider).seedDemoAccount();
      await _restore();
    });
    return const AuthState();
  }

  Future<void> _restore() async {
    final AppUser? user =
        await ref.read(authServiceProvider).restoreSession();
    state = AuthState(user: user, initialized: true);
  }

  Future<bool> login({
    required String email,
    required String password,
  }) async {
    state = state.copyWith(loading: true, clearError: true);
    try {
      final AppUser user = await ref.read(authServiceProvider).login(
            email: email,
            password: password,
          );
      state = AuthState(user: user, initialized: true);
      return true;
    } on AuthException catch (e) {
      state = state.copyWith(loading: false, error: e.message);
      return false;
    } catch (_) {
      state = state.copyWith(
        loading: false,
        error: 'Something went wrong. Please try again.',
      );
      return false;
    }
  }

  Future<bool> register({
    required String name,
    required String email,
    required String password,
    String? phone,
  }) async {
    state = state.copyWith(loading: true, clearError: true);
    try {
      final AppUser user = await ref.read(authServiceProvider).register(
            name: name,
            email: email,
            password: password,
            phone: phone,
          );
      state = AuthState(user: user, initialized: true);
      return true;
    } on AuthException catch (e) {
      state = state.copyWith(loading: false, error: e.message);
      return false;
    } catch (_) {
      state = state.copyWith(
        loading: false,
        error: 'Something went wrong. Please try again.',
      );
      return false;
    }
  }

  Future<void> signOut() async {
    await ref.read(authServiceProvider).signOut();
    state = const AuthState(initialized: true);
  }

  void clearError() {
    state = state.copyWith(clearError: true);
  }
}

final NotifierProvider<AuthNotifier, AuthState> authProvider =
    NotifierProvider<AuthNotifier, AuthState>(AuthNotifier.new);