import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../providers/theme_mode_provider.dart';
import '../../providers/auth_provider.dart';

/// Permissions, offline mode and privacy controls (from Phase 5 of the
/// synopsis). The theme mode control is fully working; the rest are
/// simulated switches for now, since they depend on real device permissions
/// and backend sync that come later.
class SettingsScreen extends ConsumerStatefulWidget {
  const SettingsScreen({super.key});

  @override
  ConsumerState<SettingsScreen> createState() => _SettingsScreenState();
}

class _SettingsScreenState extends ConsumerState<SettingsScreen> {
  bool _locationPermission = true;
  bool _microphonePermission = true;
  bool _cameraPermission = true;
  bool _notificationsPermission = true;
  bool _offlineMode = false;
  bool _shareEvidenceWithContacts = true;
  bool _appearOnHeatMap = true;

  @override
  Widget build(BuildContext context) {
    final ThemeMode themeMode = ref.watch(themeModeProvider);

    return Scaffold(
      appBar: AppBar(title: const Text('Settings')),
      body: SafeArea(
        child: Center(
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 480),
            child: ListView(
              padding: const EdgeInsets.fromLTRB(16, 8, 16, 32),
              children: [
                _SettingsSection(
                  title: 'Appearance',
                  children: [
                    Padding(
                      padding: const EdgeInsets.symmetric(
                        horizontal: 4,
                        vertical: 4,
                      ),
                      child: SegmentedButton<ThemeMode>(
                        showSelectedIcon: false,
                        segments: const [
                          ButtonSegment(
                            value: ThemeMode.light,
                            label: Text('Light'),
                            icon: Icon(Icons.light_mode_outlined),
                          ),
                          ButtonSegment(
                            value: ThemeMode.system,
                            label: Text('System'),
                            icon: Icon(Icons.smartphone),
                          ),
                          ButtonSegment(
                            value: ThemeMode.dark,
                            label: Text('Dark'),
                            icon: Icon(Icons.dark_mode_outlined),
                          ),
                        ],
                        selected: {themeMode},
                        onSelectionChanged: (Set<ThemeMode> selection) {
                          ref.read(themeModeProvider.notifier).state =
                              selection.first;
                        },
                      ),
                    ),
                  ],
                ),
                _SettingsSection(
                  title: 'Permissions',
                  children: [
                    _SwitchRow(
                      icon: Icons.location_on_outlined,
                      title: 'Location',
                      subtitle: 'Needed for live tracking and the safety map',
                      value: _locationPermission,
                      onChanged: (value) =>
                          setState(() => _locationPermission = value),
                    ),
                    _SwitchRow(
                      icon: Icons.mic_none,
                      title: 'Microphone',
                      subtitle: 'Needed for voice stress detection',
                      value: _microphonePermission,
                      onChanged: (value) =>
                          setState(() => _microphonePermission = value),
                    ),
                    _SwitchRow(
                      icon: Icons.camera_alt_outlined,
                      title: 'Camera',
                      subtitle: 'Used only for emergency evidence',
                      value: _cameraPermission,
                      onChanged: (value) =>
                          setState(() => _cameraPermission = value),
                    ),
                    _SwitchRow(
                      icon: Icons.notifications_none,
                      title: 'Notifications',
                      subtitle: 'Alerts about your safety status',
                      value: _notificationsPermission,
                      onChanged: (value) =>
                          setState(() => _notificationsPermission = value),
                    ),
                  ],
                ),
                _SettingsSection(
                  title: 'Offline safety',
                  children: [
                    _SwitchRow(
                      icon: Icons.wifi_off,
                      title: 'Offline mode',
                      subtitle:
                          'Keep monitoring and save incidents locally when '
                          'there is no internet',
                      value: _offlineMode,
                      onChanged: (value) =>
                          setState(() => _offlineMode = value),
                    ),
                  ],
                ),
                
                _SettingsSection(
                  title: 'Administration',
                  children: [
                    ListTile(
                      contentPadding: EdgeInsets.zero,
                      leading: Icon(
                        Icons.dashboard_outlined,
                        color: Theme.of(context).colorScheme.primary,
                      ),
                      title: const Text('Open Admin Dashboard'),
                      subtitle: const Text(
                        'Wide safety-analytics view (desktop-style)',
                      ),
                      trailing: const Icon(Icons.chevron_right),
                      onTap: () => context.push('/admin'),
                    ),
                  ],
                ),
                                _SettingsSection(
                  title: 'Account',
                  children: [
                    Consumer(
                      builder: (context, ref, _) {
                        final AuthState auth = ref.watch(authProvider);
                        final user = auth.user;
                        if (user == null) {
                          return const ListTile(
                            title: Text('Not signed in'),
                          );
                        }
                        return ListTile(
                          contentPadding: EdgeInsets.zero,
                          leading: CircleAvatar(
                            backgroundColor:
                                Theme.of(context).colorScheme.primary,
                            foregroundColor:
                                Theme.of(context).colorScheme.onPrimary,
                            child: Text(
                              user.firstName.isEmpty
                                  ? '?'
                                  : user.firstName[0].toUpperCase(),
                              style: const TextStyle(
                                fontWeight: FontWeight.w700,
                              ),
                            ),
                          ),
                          title: Text(
                            user.name,
                            style: Theme.of(context)
                                .textTheme
                                .bodyLarge
                                ?.copyWith(fontWeight: FontWeight.w600),
                          ),
                          subtitle: Text(user.email),
                        );
                      },
                    ),
                    ListTile(
                      contentPadding: EdgeInsets.zero,
                      leading: Icon(
                        Icons.logout,
                        color: Theme.of(context).colorScheme.error,
                      ),
                      title: Text(
                        'Sign out',
                        style: TextStyle(
                          color: Theme.of(context).colorScheme.error,
                          fontWeight: FontWeight.w600,
                        ),
                      ),
                      onTap: () async {
                        final bool? confirmed =
                            await showDialog<bool>(
                          context: context,
                          builder: (context) => AlertDialog(
                            title: const Text('Sign out?'),
                            content: const Text(
                              'Your monitoring will stop until you sign '
                              'back in. Trusted contacts and incident '
                              'history will be preserved.',
                            ),
                            actions: [
                              TextButton(
                                onPressed: () =>
                                    Navigator.of(context).pop(false),
                                child: const Text('Cancel'),
                              ),
                              FilledButton(
                                onPressed: () =>
                                    Navigator.of(context).pop(true),
                                child: const Text('Sign out'),
                              ),
                            ],
                          ),
                        );
                        if (confirmed == true) {
                          await ref
                              .read(authProvider.notifier)
                              .signOut();
                          // The router redirect will take over.
                        }
                      },
                    ),
                  ],
                ),
                                _SettingsSection(
                  title: 'Developer tools',
                  children: [
                    ListTile(
                      contentPadding: EdgeInsets.zero,
                      leading: Icon(
                        Icons.dashboard_outlined,
                        color: Theme.of(context).colorScheme.primary,
                      ),
                      title: const Text('Open Admin Dashboard'),
                      subtitle: const Text(
                        'Wide safety-analytics view (desktop-style)',
                      ),
                      trailing: const Icon(Icons.chevron_right),
                      onTap: () => context.push('/admin'),
                    ),
                    ListTile(
                      contentPadding: EdgeInsets.zero,
                      leading: Icon(
                        Icons.science_outlined,
                        color: Theme.of(context).colorScheme.primary,
                      ),
                      title: const Text('Open Simulator'),
                      subtitle: const Text(
                        'Force scenarios to test the Smart Safety Brain',
                      ),
                      trailing: const Icon(Icons.chevron_right),
                      onTap: () => context.push('/simulator'),
                    ),
                  ],
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

class _SettingsSection extends StatelessWidget {
  const _SettingsSection({required this.title, required this.children});

  final String title;
  final List<Widget> children;

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);

    return Padding(
      padding: const EdgeInsets.only(bottom: 20),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(4, 0, 4, 8),
            child: Text(
              title,
              style: theme.textTheme.labelLarge?.copyWith(
                color: theme.colorScheme.onSurfaceVariant,
                fontWeight: FontWeight.w700,
              ),
            ),
          ),
          Card(
            margin: EdgeInsets.zero,
            elevation: 0,
            color: theme.colorScheme.surfaceContainerHighest.withValues(
              alpha: 0.4,
            ),
            shape: RoundedRectangleBorder(
              borderRadius: BorderRadius.circular(14),
            ),
            child: Padding(
              padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 4),
              child: Column(children: children),
            ),
          ),
        ],
      ),
    );
  }
}

class _SwitchRow extends StatelessWidget {
  const _SwitchRow({
    required this.icon,
    required this.title,
    required this.subtitle,
    required this.value,
    required this.onChanged,
  });

  final IconData icon;
  final String title;
  final String subtitle;
  final bool value;
  final ValueChanged<bool> onChanged;

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);

    return SwitchListTile(
      contentPadding: EdgeInsets.zero,
      secondary: Icon(icon, color: theme.colorScheme.primary),
      title: Text(
        title,
        style: theme.textTheme.bodyLarge?.copyWith(fontWeight: FontWeight.w600),
      ),
      subtitle: Text(
        subtitle,
        style: theme.textTheme.bodySmall?.copyWith(
          color: theme.colorScheme.onSurfaceVariant,
        ),
      ),
      value: value,
      onChanged: onChanged,
    );
  }
}

class _InfoRow extends StatelessWidget {
  const _InfoRow({
    required this.icon,
    required this.title,
    required this.subtitle,
  });

  final IconData icon;
  final String title;
  final String subtitle;

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);

    return ListTile(
      contentPadding: EdgeInsets.zero,
      leading: Icon(icon, color: theme.colorScheme.primary),
      title: Text(
        title,
        style: theme.textTheme.bodyLarge?.copyWith(fontWeight: FontWeight.w600),
      ),
      subtitle: Text(
        subtitle,
        style: theme.textTheme.bodySmall?.copyWith(
          color: theme.colorScheme.onSurfaceVariant,
        ),
      ),
    );
  }
}