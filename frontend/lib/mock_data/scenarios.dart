import '../models/scenario.dart';

/// The scenarios shown in the Simulator panel.
/// Order matters: the first one is the default.
const List<Scenario> scenarios = [
  Scenario(
    id: 'resting',
    label: 'Resting',
    description: 'Everything looks normal. Sitting still at home.',
    heartRate: 72,
    movement: 6,
    voiceStress: 12,
    speed: 0,
    activity: 'Still',
    areaRisk: 'Low',
    timeOfDay: 'Day',
  ),
  Scenario(
    id: 'walking',
    label: 'Walking',
    description: 'Walking in a familiar area. Normal activity.',
    heartRate: 95,
    movement: 35,
    voiceStress: 20,
    speed: 4.5,
    activity: 'Walking',
    areaRisk: 'Low',
    timeOfDay: 'Day',
  ),
  Scenario(
    id: 'running',
    label: 'Running',
    description:
        'High heart rate and fast movement — but the activity matches, so '
        'the Smart Safety Brain does NOT escalate.',
    heartRate: 148,
    movement: 72,
    voiceStress: 16,
    speed: 10,
    activity: 'Running',
    areaRisk: 'Low',
    timeOfDay: 'Day',
  ),
  Scenario(
    id: 'night_walk',
    label: 'Night walk',
    description: 'Walking alone at night. Area risk is elevated.',
    heartRate: 98,
    movement: 32,
    voiceStress: 35,
    speed: 4.2,
    activity: 'Walking',
    areaRisk: 'High',
    timeOfDay: 'Night',
  ),
  Scenario(
    id: 'distress',
    label: 'Distress',
    description:
        'Sudden movement, high voice stress, elevated heart rate — the '
        'Smart Safety Brain escalates to High or Critical.',
    heartRate: 132,
    movement: 86,
    voiceStress: 82,
    speed: 9,
    activity: 'Sudden movement',
    areaRisk: 'Medium',
    timeOfDay: 'Night',
  ),
  Scenario(
    id: 'fall',
    label: 'Fall detected',
    description:
        'Sudden impact, no subsequent movement — the fusion treats this as '
        'a likely emergency.',
    heartRate: 110,
    movement: 95,
    voiceStress: 55,
    speed: 0,
    activity: 'Fall',
    areaRisk: 'Medium',
    timeOfDay: 'Day',
  ),
];