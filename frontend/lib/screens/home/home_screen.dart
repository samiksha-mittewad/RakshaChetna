import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../core/risk_level.dart';
import '../../models/scenario.dart';
import '../../providers/simulator_state.dart';
import '../../widgets/risk_gauge.dart';
import '../../widgets/sos_button.dart';

class HomeScreen extends ConsumerWidget {
  const HomeScreen({super.key});

  void _openEmergency(BuildContext context) {
    context.push('/emergency');
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final ThemeData theme = Theme.of(context);
    final TextTheme text = theme.textTheme;
    final Color muted = theme.colorScheme.onSurfaceVariant;

    final RiskAssessment assessment = ref.watch(simulatorAssessmentProvider);
    final RiskLevel level = assessment.level;

    return Scaffold(
      appBar: AppBar(
        title: const Text('RakshaChetna'),
        actions: [
          IconButton(
            onPressed: () => context.push('/simulator'),
            icon: const Icon(Icons.science_outlined),
            tooltip: 'Simulator',
          ),
          IconButton(
            onPressed: () => context.push('/incidents'),
            icon: const Icon(Icons.history),
            tooltip: 'Incident history',
          ),
        ],
      ),
      body: SafeArea(
        child: Center(
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 480),
            child: ListView(
              padding: const EdgeInsets.fromLTRB(24, 8, 24, 32),
              children: [
                Text(
                  'Monitoring is on',
                  style: text.headlineSmall?.copyWith(
                    fontWeight: FontWeight.w800,
                  ),
                ),
                const SizedBox(height: 4),
                Text(
                  'Checked just now',
                  style: text.bodyMedium?.copyWith(color: muted),
                ),
                const SizedBox(height: 24),
                Center(
                  child: RiskGauge(
                    score: assessment.score,
                    level: level,
                  ),
                ),
                const SizedBox(height: 16),
                Text(
                  level.message,
                  textAlign: TextAlign.center,
                  style: text.titleMedium,
                ),
                const SizedBox(height: 32),
                const _StatusRow(
                  icon: Icons.location_on_outlined,
                  label: 'Location',
                  value: 'Active',
                ),
                const Divider(),
                const _StatusRow(
                  icon: Icons.favorite_border,
                  label: 'Heart rate',
                  value: 'Simulated',
                ),
                const Divider(),
                const _StatusRow(
                  icon: Icons.mic_none,
                  label: 'Microphone',
                  value: 'Listening',
                ),
                const Divider(),
                const _StatusRow(
                  icon: Icons.wifi,
                  label: 'Internet',
                  value: 'Online',
                ),
                const SizedBox(height: 32),
                Center(child: SosButton(onPressed: () => _openEmergency(context))),
                const SizedBox(height: 24),
                Text(
                  'Demo: force a scenario',
                  style: text.labelLarge?.copyWith(color: muted),
                ),
                const SizedBox(height: 8),
                Align(
                  alignment: Alignment.centerLeft,
                  child: OutlinedButton.icon(
                    onPressed: () => context.push('/simulator'),
                    icon: const Icon(Icons.science_outlined),
                    label: const Text('Open Simulator'),
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

class _StatusRow extends StatelessWidget {
  const _StatusRow({
    required this.icon,
    required this.label,
    required this.value,
  });

  final IconData icon;
  final String label;
  final String value;

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 14),
      child: Row(
        children: [
          Icon(icon, size: 22, color: theme.colorScheme.primary),
          const SizedBox(width: 14),
          Expanded(child: Text(label, style: theme.textTheme.bodyLarge)),
          Text(
            value,
            style: theme.textTheme.bodyMedium?.copyWith(
              color: theme.colorScheme.onSurfaceVariant,
            ),
          ),
        ],
      ),
    );
  }
}