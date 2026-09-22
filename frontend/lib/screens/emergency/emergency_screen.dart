import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../core/app_colors.dart';
import '../../core/risk_level.dart';
import '../../models/contact.dart';
import '../../models/incident_record.dart';
import '../../providers/contacts_provider.dart';
import '../../providers/incidents_provider.dart';
import '../../widgets/incident_timeline.dart';

/// The three stages of an emergency.
enum _Phase { countdown, active, resolved }

/// Opens when SOS is pressed.
/// 1. A 10-second countdown so a pressed-by-mistake SOS can be cancelled.
/// 2. The active alert: location, recording, contacts and a timeline.
/// 3. The resolved view once the user says they are safe. Ending the alert
///    saves an IncidentRecord to incidentsProvider, so it shows up in
///    Incident History.
///
/// Trusted contacts come from contactsProvider (the Contacts screen).
/// Everything else here is simulated for now; later it reads real data
/// from the backend.
class EmergencyScreen extends ConsumerStatefulWidget {
  const EmergencyScreen({super.key});

  @override
  ConsumerState<EmergencyScreen> createState() => _EmergencyScreenState();
}

class _EmergencyScreenState extends ConsumerState<EmergencyScreen> {
  static const int _countdownSeconds = 10;

  _Phase _phase = _Phase.countdown;
  int _countdown = _countdownSeconds;
  int _elapsed = 0;
  Timer? _timer;

  final DateTime _startedAt = DateTime.now();
  final String _incidentId =
      'RC-${DateTime.now().millisecondsSinceEpoch % 100000}';

  @override
  void initState() {
    super.initState();
    _timer = Timer.periodic(const Duration(seconds: 1), (_) => _tick());
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  void _tick() {
    setState(() {
      switch (_phase) {
        case _Phase.countdown:
          _countdown--;
          if (_countdown <= 0) {
            _startAlert();
          }
        case _Phase.active:
          _elapsed++;
        case _Phase.resolved:
          break;
      }
    });
  }

  // Call inside setState.
  void _startAlert() {
    _phase = _Phase.active;
    _elapsed = 0;
  }

  void _endAlert() {
    _timer?.cancel();

    // Save this incident to history (Phase 5: Incident History).
    final List<Contact> contacts = ref.read(contactsProvider);
    ref.read(incidentsProvider.notifier).add(
          IncidentRecord(
            id: _incidentId,
            startedAt: _startedAt,
            endedAt: DateTime.now(),
            severity: RiskLevel.critical,
            durationSeconds: _elapsed,
            contactsNotified: [for (final Contact c in contacts) c.name],
          ),
        );

    setState(() => _phase = _Phase.resolved);
  }

  String _mmss(int seconds) {
    final String m = (seconds ~/ 60).toString().padLeft(2, '0');
    final String s = (seconds % 60).toString().padLeft(2, '0');
    return '$m:$s';
  }

  /// The five steps from the synopsis. In this demo, contacts are notified
  /// after 2 seconds and the response starts after 4 seconds.
  List<TimelineStep> _buildTimeline() {
    const List<String> titles = [
      'Detected',
      'Risk escalated',
      'Contacts notified',
      'Response started',
      'Resolved',
    ];
    final bool resolved = _phase == _Phase.resolved;
    final List<bool> done = [
      true,
      true,
      resolved || _elapsed >= 2,
      resolved || _elapsed >= 4,
      resolved,
    ];

    final List<TimelineStep> steps = [];
    bool currentAssigned = false;
    for (int i = 0; i < titles.length; i++) {
      final TimelineStepState state;
      if (done[i]) {
        state = TimelineStepState.done;
      } else if (!currentAssigned) {
        state = TimelineStepState.current;
        currentAssigned = true;
      } else {
        state = TimelineStepState.pending;
      }
      steps.add(TimelineStep(title: titles[i], state: state));
    }
    return steps;
  }

  @override
  Widget build(BuildContext context) {
    if (_phase == _Phase.countdown) {
      return _buildCountdown(context);
    }
    return _buildIncident(context);
  }

  // ---------- Stage 1: countdown ----------

  Widget _buildCountdown(BuildContext context) {
    final TextTheme text = Theme.of(context).textTheme;
    final bool reduceMotion = MediaQuery.disableAnimationsOf(context);
    final Color softWhite = Colors.white.withValues(alpha: 0.9);

    return Scaffold(
      backgroundColor: AppColors.riskCritical,
      body: SafeArea(
        child: Center(
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 480),
            child: Padding(
              padding: const EdgeInsets.all(24),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  const Spacer(),
                  Text(
                    'Sending your alert in',
                    textAlign: TextAlign.center,
                    style: text.titleMedium?.copyWith(color: softWhite),
                  ),
                  Semantics(
                    liveRegion: true,
                    label: 'Sending alert in $_countdown seconds',
                    excludeSemantics: true,
                    child: AnimatedSwitcher(
                      duration: reduceMotion
                          ? Duration.zero
                          : const Duration(milliseconds: 250),
                      transitionBuilder: (child, animation) {
                        return FadeTransition(
                          opacity: animation,
                          child: ScaleTransition(
                            scale: Tween<double>(begin: 0.85, end: 1)
                                .animate(animation),
                            child: child,
                          ),
                        );
                      },
                      child: Text(
                        '$_countdown',
                        key: ValueKey<int>(_countdown),
                        textAlign: TextAlign.center,
                        style: text.displayLarge?.copyWith(
                          fontSize: 140,
                          fontWeight: FontWeight.w800,
                          height: 1.1,
                          color: Colors.white,
                        ),
                      ),
                    ),
                  ),
                  Text(
                    'Your trusted contacts will get your location.',
                    textAlign: TextAlign.center,
                    style: text.bodyLarge?.copyWith(color: softWhite),
                  ),
                  const Spacer(),
                  FilledButton(
                    onPressed: () => context.pop(),
                    style: FilledButton.styleFrom(
                      backgroundColor: Colors.white,
                      foregroundColor: AppColors.riskCriticalText,
                      minimumSize: const Size.fromHeight(56),
                      textStyle: text.titleMedium?.copyWith(
                        fontWeight: FontWeight.w700,
                      ),
                    ),
                    child: const Text("I'm safe, cancel"),
                  ),
                  const SizedBox(height: 8),
                  TextButton(
                    onPressed: () => setState(_startAlert),
                    style: TextButton.styleFrom(
                      foregroundColor: Colors.white,
                      minimumSize: const Size.fromHeight(48),
                    ),
                    child: const Text('Send now'),
                  ),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }

  // ---------- Stages 2 and 3: active alert and resolved ----------

  Widget _buildIncident(BuildContext context) {
    final ThemeData theme = Theme.of(context);
    final TextTheme text = theme.textTheme;
    final Color muted = theme.colorScheme.onSurfaceVariant;
    final bool resolved = _phase == _Phase.resolved;
    final bool notified = resolved || _elapsed >= 2;
    final List<Contact> contacts = ref.watch(contactsProvider);

    return Scaffold(
      body: SafeArea(
        child: Center(
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 480),
            child: ListView(
              padding: const EdgeInsets.fromLTRB(24, 16, 24, 24),
              children: [
                Row(
                  children: [
                    Icon(
                      resolved
                          ? Icons.check_circle
                          : Icons.warning_amber_rounded,
                      size: 32,
                      color: resolved
                          ? AppColors.riskLow
                          : AppColors.riskCritical,
                    ),
                    const SizedBox(width: 12),
                    Expanded(
                      child: Text(
                        resolved ? 'Alert ended' : 'Emergency active',
                        style: text.headlineSmall?.copyWith(
                          fontWeight: FontWeight.w800,
                        ),
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: 8),
                Text(
                  resolved
                      ? 'This incident is saved to your history.'
                      : 'Running for ${_mmss(_elapsed)}',
                  style: text.bodyLarge?.copyWith(color: muted),
                ),
                Text(
                  'Incident $_incidentId',
                  style: text.bodyMedium?.copyWith(color: muted),
                ),
                const SizedBox(height: 24),
                _InfoTile(
                  icon: Icons.location_on_outlined,
                  title: resolved
                      ? 'Location sharing stopped'
                      : 'Sharing live location',
                  subtitle: resolved
                      ? 'Last location saved'
                      : 'Updates every 10 seconds',
                  trailing: resolved
                      ? const SizedBox.shrink()
                      : Text(
                          'Live',
                          style: text.bodyMedium?.copyWith(
                            color: theme.colorScheme.primary,
                            fontWeight: FontWeight.w700,
                          ),
                        ),
                ),
                const Divider(),
                _InfoTile(
                  icon: Icons.mic_none,
                  title: resolved ? 'Recording saved' : 'Recording audio',
                  subtitle: 'Kept securely with this incident',
                  trailing: Text(_mmss(_elapsed), style: text.bodyMedium),
                ),
                const Divider(),
                const SizedBox(height: 24),
                Text(
                  'Trusted contacts',
                  style: text.titleMedium?.copyWith(
                    fontWeight: FontWeight.w700,
                  ),
                ),
                const SizedBox(height: 4),
                if (contacts.isEmpty)
                  Padding(
                    padding: const EdgeInsets.symmetric(vertical: 12),
                    child: Text(
                      'No trusted contacts added yet. Add some from the '
                      'Contacts tab.',
                      style: text.bodyMedium?.copyWith(color: muted),
                    ),
                  )
                else
                  for (final Contact contact in contacts) ...[
                    _InfoTile(
                      icon: Icons.person_outline,
                      title: contact.name,
                      subtitle: notified ? 'Alert delivered' : 'Sending alert',
                      trailing: notified
                          ? const Icon(
                              Icons.check_circle,
                              size: 22,
                              color: AppColors.riskLow,
                            )
                          : const SizedBox(
                              width: 18,
                              height: 18,
                              child: CircularProgressIndicator(strokeWidth: 2),
                            ),
                    ),
                    const Divider(),
                  ],
                const SizedBox(height: 24),
                Text(
                  'What is happening',
                  style: text.titleMedium?.copyWith(
                    fontWeight: FontWeight.w700,
                  ),
                ),
                const SizedBox(height: 16),
                IncidentTimeline(steps: _buildTimeline()),
              ],
            ),
          ),
        ),
      ),
      bottomNavigationBar: SafeArea(
        child: Padding(
          padding: const EdgeInsets.fromLTRB(24, 8, 24, 16),
          child: Center(
            heightFactor: 1,
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 480),
              child: FilledButton(
                onPressed: resolved ? () => context.pop() : _endAlert,
                style: FilledButton.styleFrom(
                  minimumSize: const Size.fromHeight(56),
                  textStyle: text.titleMedium?.copyWith(
                    fontWeight: FontWeight.w700,
                  ),
                ),
                child: Text(resolved ? 'Back to home' : "I'm safe, end alert"),
              ),
            ),
          ),
        ),
      ),
    );
  }
}

/// One row: icon, title, small subtitle, and something on the right.
class _InfoTile extends StatelessWidget {
  const _InfoTile({
    required this.icon,
    required this.title,
    required this.subtitle,
    required this.trailing,
  });

  final IconData icon;
  final String title;
  final String subtitle;
  final Widget trailing;

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);

    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 14),
      child: Row(
        children: [
          Icon(icon, size: 22, color: theme.colorScheme.primary),
          const SizedBox(width: 14),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  title,
                  style: theme.textTheme.bodyLarge?.copyWith(
                    fontWeight: FontWeight.w600,
                  ),
                ),
                Text(
                  subtitle,
                  style: theme.textTheme.bodySmall?.copyWith(
                    color: theme.colorScheme.onSurfaceVariant,
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(width: 12),
          trailing,
        ],
      ),
    );
  }
}