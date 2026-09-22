import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../models/safe_zone.dart';
import '../../providers/safe_zones_provider.dart';
import 'safe_zone_form_page.dart';

/// Places the user has marked safe, such as home, college or work
/// (Phase 5: Geofencing & Location-Based Safety). Add, edit and remove
/// them here; the Safety Map draws these same zones.
class SafeZonesScreen extends ConsumerWidget {
  const SafeZonesScreen({super.key});

  Future<void> _addZone(BuildContext context, WidgetRef ref) async {
    final SafeZone? result = await showSafeZoneFormPage(context);
    if (result != null) {
      ref.read(safeZonesProvider.notifier).add(result);
    }
  }

  Future<void> _editZone(
    BuildContext context,
    WidgetRef ref,
    SafeZone zone,
  ) async {
    final SafeZone? result =
        await showSafeZoneFormPage(context, existing: zone);
    if (result != null) {
      ref.read(safeZonesProvider.notifier).update(result);
    }
  }

  Future<void> _confirmRemove(
    BuildContext context,
    WidgetRef ref,
    SafeZone zone,
  ) async {
    final bool? confirmed = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('Remove safe zone?'),
        content: Text(
          'You will no longer be notified when you enter or leave '
          '${zone.name}.',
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
      ref.read(safeZonesProvider.notifier).remove(zone.id);
    }
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final List<SafeZone> zones = ref.watch(safeZonesProvider);

    return Scaffold(
      appBar: AppBar(
        title: const Text('Safe zones'),
        actions: [
          IconButton(
            onPressed: () => _addZone(context, ref),
            icon: const Icon(Icons.add_location_alt_outlined),
            tooltip: 'Add safe zone',
          ),
        ],
      ),
      body: SafeArea(
        child: Center(
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 480),
            child: zones.isEmpty
                ? _EmptyState(onAdd: () => _addZone(context, ref))
                : ListView.separated(
                    padding: const EdgeInsets.fromLTRB(16, 16, 16, 24),
                    itemCount: zones.length,
                    separatorBuilder: (context, index) =>
                        const SizedBox(height: 8),
                    itemBuilder: (context, index) {
                      final SafeZone zone = zones[index];
                      return _SafeZoneTile(
                        zone: zone,
                        onTap: () => _editZone(context, ref, zone),
                        onDelete: () => _confirmRemove(context, ref, zone),
                      );
                    },
                  ),
          ),
        ),
      ),
    );
  }
}

class _SafeZoneTile extends StatelessWidget {
  const _SafeZoneTile({
    required this.zone,
    required this.onTap,
    required this.onDelete,
  });

  final SafeZone zone;
  final VoidCallback onTap;
  final VoidCallback onDelete;

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);

    return Card(
      margin: EdgeInsets.zero,
      elevation: 0,
      color: theme.colorScheme.surfaceContainerHighest.withValues(alpha: 0.4),
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14)),
      child: ListTile(
        onTap: onTap,
        contentPadding:
            const EdgeInsets.symmetric(horizontal: 16, vertical: 4),
        leading: CircleAvatar(
          backgroundColor: theme.colorScheme.primary,
          foregroundColor: theme.colorScheme.onPrimary,
          child: const Icon(Icons.shield_outlined),
        ),
        title: Text(
          zone.name,
          style: theme.textTheme.bodyLarge?.copyWith(
            fontWeight: FontWeight.w700,
          ),
        ),
        subtitle: Text('${zone.radiusMeters.round()} m radius'),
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
              Icons.shield_outlined,
              size: 56,
              color: theme.colorScheme.primary,
            ),
            const SizedBox(height: 16),
            Text(
              'No safe zones yet',
              style: theme.textTheme.titleMedium?.copyWith(
                fontWeight: FontWeight.w700,
              ),
            ),
            const SizedBox(height: 8),
            Text(
              'Mark places like home, college or work so the app knows '
              'when you are somewhere safe.',
              textAlign: TextAlign.center,
              style: theme.textTheme.bodyMedium?.copyWith(
                color: theme.colorScheme.onSurfaceVariant,
              ),
            ),
            const SizedBox(height: 20),
            FilledButton.icon(
              onPressed: onAdd,
              icon: const Icon(Icons.add_location_alt_outlined),
              label: const Text('Add your first safe zone'),
            ),
          ],
        ),
      ),
    );
  }
}