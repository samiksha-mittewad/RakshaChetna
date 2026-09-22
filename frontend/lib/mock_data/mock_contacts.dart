import '../models/contact.dart';

/// Starting contacts for the demo, so the app is not empty on first run.
/// The user can edit, remove, or add to these from the Contacts screen.
final List<Contact> mockContacts = [
  const Contact(
    id: 'c1',
    name: 'Mom',
    phone: '+91 90000 00001',
    relationship: 'Mother',
  ),
  const Contact(
    id: 'c2',
    name: 'Sister',
    phone: '+91 90000 00002',
    relationship: 'Sister',
  ),
  const Contact(
    id: 'c3',
    name: 'Best friend',
    phone: '+91 90000 00003',
    relationship: 'Friend',
  ),
];