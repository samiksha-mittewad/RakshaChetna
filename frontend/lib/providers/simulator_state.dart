import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../mock_data/scenarios.dart';
import '../models/scenario.dart';

/// Holds the simulator's current state: which scenario is active, and the
/// fused risk assessment computed from it.
///
/// The Home screen watches `simulatorAssessmentProvider` so that changing
/// the scenario in the Simulator panel immediately moves the risk gauge.
class SimulatorNotifier extends Notifier<Scenario> {
  @override
  Scenario build() => scenarios.first;

  void setScenario(Scenario scenario) {
    state = scenario;
  }

  void setScenarioById(String id) {
    final Scenario match =
        scenarios.firstWhere((s) => s.id == id, orElse: () => scenarios.first);
    state = match;
  }
}

final NotifierProvider<SimulatorNotifier, Scenario> simulatorProvider =
    NotifierProvider<SimulatorNotifier, Scenario>(SimulatorNotifier.new);

/// The Smart Safety Brain, exposed as a provider so any screen can reuse it.
final smartSafetyBrainProvider = Provider<SmartSafetyBrain>(
  (ref) => const SmartSafetyBrain(),
);

/// The current risk assessment, recomputed whenever the scenario changes.
final simulatorAssessmentProvider = Provider<RiskAssessment>((ref) {
  final Scenario scenario = ref.watch(simulatorProvider);
  final SmartSafetyBrain brain = ref.watch(smartSafetyBrainProvider);
  return brain.assess(scenario);
});