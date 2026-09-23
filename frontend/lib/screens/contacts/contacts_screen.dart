import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../models/contact.dart';
import '../../providers/contacts_provider.dart';
import 'contact_form_sheet.dart';

/// The people who get notified during an emergency (Phase 4 of the
/// synopsis). Add, edit and remove them here; the Emergency screen reads
/// this same list.
class ContactsScreen extends ConsumerWidget {
  const ContactsScreen({super.key});

  Future<void> _addContact(BuildContext context, WidgetRef ref) async {
    final Contact? result = await showContactFormSheet(context);
    if (result != null) {
      ref.read(contactsProvider.notifier).add(result);
    }
  }

  Future<void> _editContact(
    BuildContext context,
    WidgetRef ref,
    Contact contact,
  ) async {
    final Contact? result =
        await showContactFormSheet(context, existing: contact);
    if (result != null) {
      ref.read(contactsProvider.notifier).update(result);
    }
  }

  Future<void> _confirmRemove(
    BuildContext context,
    WidgetRef ref,
    Contact contact,
  ) async {
    final bool? confirmed = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('Remove contact?'),
        content: Text(
          '${contact.name} will no longer be notified during an emergency.',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(context).pop(false),
            child: const Text('Cancel'),
          ),
          FilledButton(
            onPressed: () => Navigator.of(context).pop(true),
            child: const Text('Remove'),
          ),
        ],
      ),
    );
    if (confirmed == true) {
      ref.read(contactsProvider.notifier).remove(contact.id);
    }
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final List<Contact> contacts = ref.watch(contactsProvider);

    return Scaffold(
      appBar: AppBar(title: const Text('Trusted contacts')),
      floatingActionButton: FloatingActionButton.extended(
        heroTag: 'add-contact-fab',                       // ← add this
        onPressed: () => _addContact(context, ref),
        icon: const Icon(Icons.person_add_alt_1),
        label: const Text('Add contact'),
      ),
      body: SafeArea(
        child: Center(
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 480),
            child: contacts.isEmpty
                ? _EmptyState(onAdd: () => _addContact(context, ref))
                : ListView.separated(
                    padding: const EdgeInsets.fromLTRB(16, 16, 16, 96),
                    itemCount: contacts.length,
                    separatorBuilder: (context, index) =>
                        const SizedBox(height: 8),
                    itemBuilder: (context, index) {
                      final Contact contact = contacts[index];
                      return _ContactTile(
                        contact: contact,
                        onTap: () => _editContact(context, ref, contact),
                        onDelete: () => _confirmRemove(context, ref, contact),
                      );
                    },
                  ),
          ),
        ),
      ),
    );
  }
}

class _ContactTile extends StatelessWidget {
  const _ContactTile({
    required this.contact,
    required this.onTap,
    required this.onDelete,
  });

  final Contact contact;
  final VoidCallback onTap;
  final VoidCallback onDelete;

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);
    final String initial =
        contact.name.isEmpty ? '?' : contact.name[0].toUpperCase();

    return Card(
      margin: EdgeInsets.zero,
      elevation: 0,
      color: theme.colorScheme.surfaceContainerHighest.withValues(alpha: 0.4),
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14)),
      child: ListTile(
        onTap: onTap,
        contentPadding: const EdgeInsets.symmetric(horizontal: 16, vertical: 4),
        leading: CircleAvatar(
          backgroundColor: theme.colorScheme.primary,
          foregroundColor: theme.colorScheme.onPrimary,
          child: Text(initial, style: const TextStyle(fontWeight: FontWeight.w700)),
        ),
        title: Text(
          contact.name,
          style: theme.textTheme.bodyLarge?.copyWith(fontWeight: FontWeight.w700),
        ),
        subtitle: Text('${contact.relationship} · ${contact.phone}'),
        trailing: IconButton(
          icon: const Icon(Icons.delete_outline),
          tooltip: 'Remove',
          onPressed: onDelete,
        ),
      ),
    );
  }
}

class _EmptyState extends StatelessWidget {
  const _EmptyState({required this.onAdd});

  final VoidCallback onAdd;

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);

    return Center(
      child: Padding(
        padding: const EdgeInsets.symmetric(horizontal: 40),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(
              Icons.people_outline,
              size: 56,
              color: theme.colorScheme.primary,
            ),
            const SizedBox(height: 16),
            Text(
              'No trusted contacts yet',
              style: theme.textTheme.titleMedium?.copyWith(
                fontWeight: FontWeight.w700,
              ),
            ),
            const SizedBox(height: 8),
            Text(
              'Add the people who should be notified if you ever send an SOS.',
              textAlign: TextAlign.center,
              style: theme.textTheme.bodyMedium?.copyWith(
                color: theme.colorScheme.onSurfaceVariant,
              ),
            ),
            const SizedBox(height: 20),
            FilledButton.icon(
              onPressed: onAdd,
              icon: const Icon(Icons.person_add_alt_1),
              label: const Text('Add your first contact'),
            ),
          ],
        ),
      ),
    );
  }
}