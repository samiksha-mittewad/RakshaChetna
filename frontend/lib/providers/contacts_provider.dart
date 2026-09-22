import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../mock_data/mock_contacts.dart';
import '../models/contact.dart';

/// Holds the trusted-contacts list so any screen can read or change it.
/// The Contacts screen adds/edits/removes; the Emergency screen only reads.
class ContactsNotifier extends Notifier<List<Contact>> {
  @override
  List<Contact> build() => List<Contact>.of(mockContacts);

  void add(Contact contact) {
    state = [...state, contact];
  }

  void update(Contact updated) {
    state = [
      for (final Contact contact in state)
        if (contact.id == updated.id) updated else contact,
    ];
  }

  void remove(String id) {
    state = state.where((contact) => contact.id != id).toList();
  }
}

final NotifierProvider<ContactsNotifier, List<Contact>> contactsProvider =
    NotifierProvider<ContactsNotifier, List<Contact>>(ContactsNotifier.new);