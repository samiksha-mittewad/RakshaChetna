/// The user currently signed in. Null on the auth screens.
class AppUser {
  const AppUser({
    required this.id,
    required this.name,
    required this.email,
    this.phone,
  });

  final String id;
  final String name;
  final String email;
  final String? phone;

  /// Just the first name, for a friendly greeting.
  String get firstName {
    final int space = name.indexOf(' ');
    return space == -1 ? name : name.substring(0, space);
  }
}