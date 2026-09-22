import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../core/app_colors.dart';
import '../../core/risk_level.dart';
import '../../mock_data/scenarios.dart';
import '../../models/scenario.dart';
import '../../providers/simulator_state.dart';
import '../../widgets/risk_gauge.dart';
import 'simulator_widgets.dart';

/// The Simulator panel: a dev tool to force scenarios and see how the
/// Smart Safety Brain (Phase 3 of the synopsis) would react. Changing the
/// scenario here immediately updates the Home screen's risk gauge.
class SimulatorScreen extends ConsumerWidget {
  const SimulatorScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final ThemeData theme = Theme.of(context);
    final TextTheme text = theme.textTheme;
    final Color muted = theme.colorScheme.onSurfaceVariant;

    final Scenario active = ref.watch(simulatorProvider);
    final RiskAssessment assessment = ref.watch(simulatorAssessmentProvider);
    final double maxWeight = assessment.contributions.isEmpty
        ? 0
        : assessment.contributions
            .map((c) => c.weight)
            .reduce((a, b) => a > b ? a : b);

    return Scaffold(
            appBar: AppBar(
        title: const Text('Simulator'),
        actions: [
          IconButton(
            onPressed: () => context.go('/home'),        // ← go, not push
            icon: const Icon(Icons.home_outlined),
            tooltip: 'Go to Home',
          ),
        ],
      ),
      body: SafeArea(
        child: Center(
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 520),
            child: ListView(
              padding: const EdgeInsets.fromLTRB(20, 8, 20, 32),
              children: [
                Text(
                  'Force a scenario',
                  style: text.titleMedium?.copyWith(
                    fontWeight: FontWeight.w800,
                  ),
                ),
                const SizedBox(height: 2),
                Text(
                  'Tap one to drive the risk gauge on the Home tab. Nothing '
                  'is sent to trusted contacts from here.',
                  style: text.bodySmall?.copyWith(color: muted),
                ),
                const SizedBox(height: 16),

                // Live gauge.
                Center(
                  child: RiskGauge(
                    score: assessment.score,
                    level: assessment.level,
                  ),
                ),
                const SizedBox(height: 12),
                Center(
                  child: Text(
                    assessment.level.message,
                    textAlign: TextAlign.center,
                    style: text.titleMedium,
                  ),
                ),
                const SizedBox(height: 20),

                // Fusion breakdown.
                Container(
                  padding: const EdgeInsets.all(16),
                  decoration: BoxDecoration(
                    color: theme.colorScheme.surface,
                    borderRadius: BorderRadius.circular(14),
                    border: Border.all(
                      color: theme.colorScheme.outlineVariant
                          .withValues(alpha: 0.6),
                    ),
                  ),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        'Smart Safety Brain',
                        style: text.titleSmall?.copyWith(
                          fontWeight: FontWeight.w800,
                        ),
                      ),
                      const SizedBox(height: 2),
                      Text(
                        'How each signal contributed to the score.',
                        style: text.bodySmall?.copyWith(color: muted),
                      ),
                      const SizedBox(height: 12),
                      for (final c in assessment.contributions)
                        SignalContributionCard(
                          signal: c.signal,
                          weight: c.weight,
                          maxWeight: maxWeight,
                          level: assessment.level,
                        ),
                    ],
                  ),
                ),
                const SizedBox(height: 24),

                // Scenario list.
                Text(
                  'Scenarios',
                  style: text.titleMedium?.copyWith(
                    fontWeight: FontWeight.w800,
                  ),
                ),
                const SizedBox(height: 8),
                for (final Scenario s in scenarios)
                  Padding(
                    padding: const EdgeInsets.only(bottom: 8),
                    child: ScenarioCard(
                      scenario: s,
                      selected: s.id == active.id,
                      onTap: () => ref
                          .read(simulatorProvider.notifier)
                          .setScenario(s),
                    ),
                  ),
                const SizedBox(height: 8),

                // Reset + link to Home.
                OutlinedButton.icon(
                  onPressed: () => ref
                      .read(simulatorProvider.notifier)
                      .setScenarioById(scenarios.first.id),
                  icon: const Icon(Icons.restart_alt),
                  label: const Text('Reset to resting'),
                ),
                const SizedBox(height: 12),
                Container(
                  padding: const EdgeInsets.all(12),
                  decoration: BoxDecoration(
                    color: AppColors.riskLow.withValues(alpha: 0.10),
                    borderRadius: BorderRadius.circular(12),
                  ),
                  child: Row(
                    children: [
                      const Icon(Icons.info_outline,
                          size: 18, color: AppColors.riskLowText),
                      const SizedBox(width: 10),
                      Expanded(
                        child: Text(
                          'Tip: on Home, the risk gauge follows the '
                          'Simulator. Open the Monitor tab to see the '
                          'underlying signals update.',
                          style: text.bodySmall?.copyWith(
                            color: AppColors.riskLowText,
                          ),
                        ),
                      ),
                    ],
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