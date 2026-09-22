import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../core/risk_level.dart';
import '../../widgets/risk_gauge.dart';
import '../../widgets/sos_button.dart';

class HomeScreen extends StatefulWidget {
  const HomeScreen({super.key});

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> {
  RiskLevel _level = RiskLevel.low;

  // Temporary demo scores. Later these come from the backend / simulator.
  static const Map<RiskLevel, double> _demoScores = {
    RiskLevel.low: 12.0,
    RiskLevel.medium: 38.0,
    RiskLevel.high: 65.0,
    RiskLevel.critical: 90.0,
  };

  void _openEmergency() {
    context.push('/emergency');
  }

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);
    final TextTheme text = theme.textTheme;
    final Color muted = theme.colorScheme.onSurfaceVariant;

    return Scaffold(
      appBar: AppBar(
        title: const Text('RakshaChetna'),
        actions: [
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
            // Keeps the layout phone-sized when you run it in Chrome.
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
                    score: _demoScores[_level]!,
                    level: _level,
                  ),
                ),
                const SizedBox(height: 16),
                Text(
                  _level.message,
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
                  value: 'Not connected',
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
                Center(child: SosButton(onPressed: _openEmergency)),
                const SizedBox(height: 32),
                Text(
                  'Demo: try a risk level',
                  style: text.labelLarge?.copyWith(color: muted),
                ),
                const SizedBox(height: 8),
                SegmentedButton<RiskLevel>(
                  showSelectedIcon: false,
                  segments: [
                    for (final RiskLevel level in RiskLevel.values)
                      ButtonSegment<RiskLevel>(
                        value: level,
                        label: Text(level.label),
                      ),
                  ],
                  selected: {_level},
                  onSelectionChanged: (Set<RiskLevel> selection) {
                    setState(() => _level = selection.first);
                  },
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

/// One line of sensor status: icon, name, and current state.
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