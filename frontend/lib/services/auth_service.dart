import 'dart:convert';

import 'package:flutter_secure_storage/flutter_secure_storage.dart';

import '../models/auth_state.dart';

/// Frontend-only auth service.
///
/// Registered accounts are stored locally so the demo behaves like a real
/// app: you must register before you can log in, and login checks the
/// password you signed up with.
///
/// When a real backend is ready, replace the three public methods with
/// HTTP calls — the rest of the app talks only to AuthNotifier.
class AuthService {
  AuthService({FlutterSecureStorage? storage})
      : _storage = storage ?? const FlutterSecureStorage();

  final FlutterSecureStorage _storage;

  static const String _kUserKey = 'auth_user';
  static const String _kTokenKey = 'auth_token';
  static const String _kAccountsKey = 'auth_accounts';

  // ---------------------------------------------------------------------------
  // Public API
  // ---------------------------------------------------------------------------

  /// Called once at startup. Creates the demo account if it doesn't exist.
  Future<void> seedDemoAccount() async {
    final Map<String, Map<String, dynamic>> accounts = await _readAccounts();
    if (accounts.containsKey('demo@rakshachetna.app')) return;
    accounts['demo@rakshachetna.app'] = {
      'name': 'Demo User',
      'phone': null,
      'passwordHash': _hash('demo1234'),
    };
    await _writeAccounts(accounts);
  }

  /// Register: fails if the email already exists.
  Future<AppUser> register({
    required String name,
    required String email,
    required String password,
    String? phone,
  }) async {
    await Future<void>.delayed(const Duration(milliseconds: 600));

    final String cleanEmail = email.trim().toLowerCase();

    if (name.trim().isEmpty) {
      throw const AuthException('Please enter your name.');
    }
    if (!_emailLooksValid(cleanEmail)) {
      throw const AuthException('Please enter a valid email address.');
    }
    if (password.length < 6) {
      throw const AuthException('Password must be at least 6 characters.');
    }

    final Map<String, Map<String, dynamic>> accounts = await _readAccounts();
    if (accounts.containsKey(cleanEmail)) {
      throw const AuthException(
        'An account with this email already exists.',
      );
    }

    accounts[cleanEmail] = {
      'name': name.trim(),
      'phone': phone?.trim().isEmpty == true ? null : phone?.trim(),
      'passwordHash': _hash(password),
    };
    await _writeAccounts(accounts);

    final AppUser user = AppUser(
      id: 'u-${DateTime.now().millisecondsSinceEpoch}',
      name: name.trim(),
      email: cleanEmail,
      phone: phone?.trim().isEmpty == true ? null : phone?.trim(),
    );
    await _persist(user);
    return user;
  }

  /// Login: checks the stored account and password.
  Future<AppUser> login({
    required String email,
    required String password,
  }) async {
    await Future<void>.delayed(const Duration(milliseconds: 600));

    final String cleanEmail = email.trim().toLowerCase();

    if (!_emailLooksValid(cleanEmail)) {
      throw const AuthException('Please enter a valid email address.');
    }
    if (password.length < 6) {
      throw const AuthException('Password must be at least 6 characters.');
    }

    final Map<String, Map<String, dynamic>> accounts = await _readAccounts();
    final Map<String, dynamic>? account = accounts[cleanEmail];

    if (account == null) {
      throw const AuthException(
        'No account found for this email. Please create one.',
      );
    }
    if (account['passwordHash'] != _hash(password)) {
      throw const AuthException('Incorrect password. Please try again.');
    }

    final AppUser user = AppUser(
      id: 'u-${cleanEmail.hashCode.toUnsigned(32)}',
      name: (account['name'] as String?) ?? _nameFromEmail(cleanEmail),
      email: cleanEmail,
      phone: account['phone'] as String?,
    );
    await _persist(user);
    return user;
  }

  Future<AppUser?> restoreSession() async {
    try {
      final String? raw = await _storage.read(key: _kUserKey);
      if (raw == null) return null;
      final Map<String, dynamic> json =
          jsonDecode(raw) as Map<String, dynamic>;
      return AppUser(
        id: json['id'] as String,
        name: json['name'] as String,
        email: json['email'] as String,
        phone: json['phone'] as String?,
      );
    } catch (_) {
      await _storage.deleteAll();
      return null;
    }
  }

  Future<void> signOut() async {
    await _storage.delete(key: _kUserKey);
    await _storage.delete(key: _kTokenKey);
  }

  // ---------------------------------------------------------------------------
  // Internal
  // ---------------------------------------------------------------------------

  /// Reads the "accounts table" from secure storage.
  /// Format: { email: { name, phone, passwordHash } }
  Future<Map<String, Map<String, dynamic>>> _readAccounts() async {
    final String? raw = await _storage.read(key: _kAccountsKey);
    if (raw == null) return {};
    try {
      final Map<String, dynamic> decoded =
          jsonDecode(raw) as Map<String, dynamic>;
      return decoded.map(
        (k, v) => MapEntry(k, Map<String, dynamic>.from(v as Map)),
      );
    } catch (_) {
      return {};
    }
  }

  Future<void> _writeAccounts(
    Map<String, Map<String, dynamic>> accounts,
  ) async {
    await _storage.write(key: _kAccountsKey, value: jsonEncode(accounts));
  }

  /// Not real cryptography. Just enough that the plaintext password is not
  /// sitting in storage. A real backend hashes on the server.
  String _hash(String password) =>
      base64Url.encode(utf8.encode(password.split('').reversed.join()));

  Future<void> _persist(AppUser user) async {
    final Map<String, dynamic> json = {
      'id': user.id,
      'name': user.name,
      'email': user.email,
      'phone': user.phone,
    };
    await _storage.write(key: _kUserKey, value: jsonEncode(json));
    await _storage.write(
      key: _kTokenKey,
      value: 'demo-token-${DateTime.now().millisecondsSinceEpoch}',
    );
  }

  bool _emailLooksValid(String email) {
    final RegExp re = RegExp(r'^[\w\.\-]+@[\w\-]+(\.[\w\-]+)+$');
    return re.hasMatch(email.trim());
  }

  String _nameFromEmail(String email) {
    final String local = email.split('@').first;
    if (local.isEmpty) return 'User';
    return local
        .replaceAll(RegExp(r'[._\-]+'), ' ')
        .split(' ')
        .where((s) => s.isNotEmpty)
        .map((s) => s[0].toUpperCase() + s.substring(1))
        .join(' ');
  }
}

class AuthException implements Exception {
  const AuthException(this.message);
  final String message;

  @override
  String toString() => message;
}