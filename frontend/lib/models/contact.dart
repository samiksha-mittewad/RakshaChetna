/// A trusted contact who gets notified during an emergency.
class Contact {
  const Contact({
    required this.id,
    required this.name,
    required this.phone,
    required this.relationship,
  });

  final String id;
  final String name;
  final String phone;

  /// e.g. "Mother", "Sister", "Friend".
  final String relationship;

  Contact copyWith({String? name, String? phone, String? relationship}) {
    return Contact(
      id: id,
      name: name ?? this.name,
      phone: phone ?? this.phone,
      relationship: relationship ?? this.relationship,
    );
  }
}