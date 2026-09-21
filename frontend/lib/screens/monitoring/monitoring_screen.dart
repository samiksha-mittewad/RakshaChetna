import 'dart:async';
import 'dart:math' as math;

import 'package:flutter/material.dart';

import '../../core/risk_level.dart';
import '../../widgets/signal_row.dart';

/// Situations we can simulate. Each one sets what the sensors "read".
enum _Scenario {
  resting(
    label: 'Resting',
    summary: 'Everything looks normal.',
    activity: 'Still',
    areaRisk: 'Low',
    heartRate: 72.0,
    movement: 6.0,
    voice: 12.0,
    speed: 0.0,
  ),
  running(
    label: 'Running',
    summary: 'A high heart rate is expected while running, '
        'so this is not treated as an emergency.',
    activity: 'Running',
    areaRisk: 'Low',
    heartRate: 148.0,
    movement: 72.0,
    voice: 16.0,
    speed: 10.0,
  ),
  distress(
    label: 'Distress',
    summary: 'Several signals look unusual together, '
        'so the risk score is rising.',
    activity: 'Sudden movement',
    areaRisk: 'Medium',
    heartRate: 132.0,
    movement: 86.0,
    voice: 82.0,
    speed: 9.0,
  );

  const _Scenario({
    required this.label,
    required this.summary,
    required this.activity,
    required this.areaRisk,
    required this.heartRate,
    required this.movement,
    required this.voice,
    required this.speed,
  });

  final String label;
  final String summary;
  final String activity;
  final String areaRisk;
  final double heartRate;
  final double movement;
  final double voice;
  final double speed;
}

/// Live monitoring: the readings the system is watching, and how it reads
/// them in context. The numbers are simulated for now. Later they come from
/// the sensor simulator through the backend.
class MonitoringScreen extends StatefulWidget {
  const MonitoringScreen({super.key});

  @override
  State<MonitoringScreen> createState() => _MonitoringScreenState();
}

class _MonitoringScreenState extends State<MonitoringScreen> {
  static const int _maxPoints = 30;

  final math.Random _random = math.Random();
  Timer? _timer;
  _Scenario _scenario = _Scenario.resting;

  // Recent readings, oldest first. They start at the "resting" values.
  final List<double> _heartRate =
      List<double>.filled(_maxPoints, 72.0, growable: true);
  final List<double> _movement =
      List<double>.filled(_maxPoints, 6.0, growable: true);
  final List<double> _voice =
      List<double>.filled(_maxPoints, 12.0, growable: true);
  final List<double> _speed =
      List<double>.filled(_maxPoints, 0.0, growable: true);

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
      _push(_heartRate, _scenario.heartRate, 3, 40, 200);
      _push(_movement, _scenario.movement, 6, 0, 100);
      _push(_voice, _scenario.voice, 5, 0, 100);
      _push(_speed, _scenario.speed, 0.3, 0, 20);
    });
  }

  /// Moves the latest reading part of the way toward the scenario's target,
  /// with a little random wobble, so the charts look natural.
  void _push(
    List<double> history,
    double target,
    double wobble,
    double min,
    double max,
  ) {
    final double last = history.last;
    final double jitter = (_random.nextDouble() - 0.5) * 2 * wobble;
    final double next =
        (last + (target - last) * 0.3 + jitter).clamp(min, max).toDouble();
    history.add(next);
    if (history.length > _maxPoints) {
      history.removeAt(0);
    }
  }

  // ---------- How each reading is interpreted ----------
  // The same number can mean different things in different situations.

  (RiskLevel, String) _heartRateStatus() {
    final double hr = _heartRate.last;
    if (_scenario == _Scenario.running) {
      return (RiskLevel.low, 'Normal while running');
    }
    if (hr > 110) return (RiskLevel.high, 'Well above your usual');
    if (hr > 90) return (RiskLevel.medium, 'Above your usual');
    return (RiskLevel.low, 'Normal for you');
  }

  (RiskLevel, String) _movementStatus() {
    final double m = _movement.last;
    if (m < 30) return (RiskLevel.low, 'Calm');
    if (m < 65) return (RiskLevel.low, 'Active');
    if (_scenario == _Scenario.running) {
      return (RiskLevel.low, 'Vigorous, matches running');
    }
    return (RiskLevel.high, 'Sudden, intense movement');
  }

  (RiskLevel, String) _voiceStatus() {
    final double v = _voice.last;
    if (v < 35) return (RiskLevel.low, 'Calm');
    if (v < 60) return (RiskLevel.medium, 'Raised');
    return (RiskLevel.high, 'Signs of distress');
  }

  (RiskLevel, String) _speedStatus() {
    final double s = _speed.last;
    if (s < 1) return (RiskLevel.low, 'Standing still');
    if (s < 7) return (RiskLevel.low, 'Walking pace');
    if (_scenario == _Scenario.running) {
      return (RiskLevel.low, 'Running pace');
    }
    return (RiskLevel.medium, 'Moving fast');
  }

  String get _timeOfDay {
    final int hour = DateTime.now().hour;
    return (hour >= 19 || hour < 6) ? 'Night' : 'Day';
  }

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);
    final TextTheme text = theme.textTheme;
    final Color muted = theme.colorScheme.onSurfaceVariant;

    final (hrLevel, hrStatus) = _heartRateStatus();
    final (moveLevel, moveStatus) = _movementStatus();
    final (voiceLevel, voiceStatus) = _voiceStatus();
    final (speedLevel, speedStatus) = _speedStatus();

    return Scaffold(
      appBar: AppBar(title: const Text('Live monitoring')),
      body: SafeArea(
        child: Center(
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 480),
            child: ListView(
              // Extra space at the bottom so the SOS button never hides content.
              padding: const EdgeInsets.fromLTRB(24, 8, 24, 100),
              children: [
                Text(
                  'Simulated readings',
                  style: text.titleMedium?.copyWith(
                    fontWeight: FontWeight.w700,
                  ),
                ),
                const SizedBox(height: 2),
                Text(
                  'Refreshed every second. Real sensor data will replace this.',
                  style: text.bodySmall?.copyWith(color: muted),
                ),
                const SizedBox(height: 20),
                Text(
                  'Try a situation',
                  style: text.labelLarge?.copyWith(color: muted),
                ),
                const SizedBox(height: 8),
                SegmentedButton<_Scenario>(
                  showSelectedIcon: false,
                  segments: [
                    for (final _Scenario s in _Scenario.values)
                      ButtonSegment<_Scenario>(value: s, label: Text(s.label)),
                  ],
                  selected: {_scenario},
                  onSelectionChanged: (Set<_Scenario> selection) {
                    setState(() => _scenario = selection.first);
                  },
                ),
                const SizedBox(height: 20),
                Text(_scenario.summary, style: text.titleMedium),
                const SizedBox(height: 12),
                const Divider(),
                SignalRow(
                  icon: Icons.favorite_border,
                  label: 'Heart rate',
                  value: _heartRate.last.round().toString(),
                  unit: 'bpm',
                  status: hrStatus,
                  level: hrLevel,
                  history: List<double>.of(_heartRate),
                  minValue: 40,
                  maxValue: 200,
                ),
                const Divider(),
                SignalRow(
                  icon: Icons.directions_run,
                  label: 'Movement',
                  value: _movement.last.round().toString(),
                  unit: 'out of 100',
                  status: moveStatus,
                  level: moveLevel,
                  history: List<double>.of(_movement),
                  minValue: 0,
                  maxValue: 100,
                ),
                const Divider(),
                SignalRow(
                  icon: Icons.mic_none,
                  label: 'Voice stress',
                  value: _voice.last.round().toString(),
                  unit: 'out of 100',
                  status: voiceStatus,
                  level: voiceLevel,
                  history: List<double>.of(_voice),
                  minValue: 0,
                  maxValue: 100,
                ),
                const Divider(),
                SignalRow(
                  icon: Icons.location_on_outlined,
                  label: 'Speed',
                  value: _speed.last.toStringAsFixed(1),
                  unit: 'km/h',
                  status: speedStatus,
                  level: speedLevel,
                  history: List<double>.of(_speed),
                  minValue: 0,
                  maxValue: 20,
                ),
                const Divider(),
                const SizedBox(height: 24),
                Text(
                  'Context',
                  style: text.titleMedium?.copyWith(
                    fontWeight: FontWeight.w700,
                  ),
                ),
                const SizedBox(height: 4),
                _ContextRow(label: 'Activity', value: _scenario.activity),
                const Divider(),
                _ContextRow(label: 'Time of day', value: _timeOfDay),
                const Divider(),
                _ContextRow(label: 'Area risk', value: _scenario.areaRisk),
                const Divider(),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

/// A plain label and value line, used for the context section.
class _ContextRow extends StatelessWidget {
  const _ContextRow({required this.label, required this.value});

  final String label;
  final String value;

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 14),
      child: Row(
        children: [
          Expanded(child: Text(label, style: theme.textTheme.bodyLarge)),
          Text(
            value,
            style: theme.textTheme.bodyLarge?.copyWith(
              fontWeight: FontWeight.w600,
            ),
          ),
        ],
      ),
    );
  }
}
