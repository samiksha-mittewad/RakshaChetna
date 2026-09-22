import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/app_colors.dart';
import '../../models/incident_record.dart';
import '../../providers/incidents_provider.dart';
import '../../widgets/incident_timeline.dart';

/// Full detail for one past incident: what happened, who was notified,
/// and a note about the record being tamper-resistant (Phase 4:
/// Immutable/Tamper-Resistant Storage). Reached from Incident History.
class IncidentDetailScreen extends ConsumerWidget {
  const IncidentDetailScreen({super.key, required this.record});

  final IncidentRecord record;

  String _formatDateTime(DateTime dateTime) {
    const List<String> months = [
      'Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun',
      'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec',
    ];
    final String hour12 =
        (dateTime.hour % 12 == 0 ? 12 : dateTime.hour % 12).toString();
    final String minute = dateTime.minute.toString().padLeft(2, '0');
    final String period = dateTime.hour >= 12 ? 'PM' : 'AM';
    return '${dateTime.day} ${months[dateTime.month - 1]} '
        '${dateTime.year}, $hour12:$minute $period';
  }

  String _formatDuration(int seconds) {
    final int minutes = seconds ~/ 60;
    final int remaining = seconds % 60;
    if (minutes == 0) return '${remaining}s';
    return '${minutes}m ${remaining}s';
  }

  /// A short made-up hash, just to visualise the idea of a tamper-resistant
  /// record. A real backend would compute this from the actual data.
  String _mockHash() {
    final int value = record.id.hashCode ^
        record.startedAt.millisecondsSinceEpoch ^
        record.durationSeconds;
    return value.toRadixString(16).padLeft(8, '0').substring(0, 8);
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final ThemeData theme = Theme.of(context);
    final TextTheme text = theme.textTheme;
    final Color muted = theme.colorScheme.onSurfaceVariant;

    return Scaffold(
      appBar: AppBar(title: Text('Incident ${record.id}')),
      body: SafeArea(
        child: Center(
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 480),
            child: ListView(
              padding: const EdgeInsets.fromLTRB(24, 8, 24, 32),
              children: [
                Row(
                  children: [
                    Container(
                      width: 14,
                      height: 14,
                      decoration: BoxDecoration(
                        color: record.severity.color,
                        shape: BoxShape.circle,
                      ),
                    ),
                    const SizedBox(width: 10),
                    Text(
                      '${record.severity.label} risk emergency',
                      style: text.titleLarge?.copyWith(
                        fontWeight: FontWeight.w800,
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: 4),
                Text(
                  _formatDateTime(record.startedAt),
                  style: text.bodyMedium?.copyWith(color: muted),
                ),
                Text(
                  'Lasted ${_formatDuration(record.durationSeconds)}',
                  style: text.bodyMedium?.copyWith(color: muted),
                ),
                const SizedBox(height: 20),
                Container(
                  padding: const EdgeInsets.all(12),
                  decoration: BoxDecoration(
                    color: theme.colorScheme.primary.withValues(alpha: 0.08),
                    borderRadius: BorderRadius.circular(12),
                  ),
                  child: Row(
                    children: [
                      Icon(
                        Icons.verified_outlined,
                        size: 20,
                        color: theme.colorScheme.primary,
                      ),
                      const SizedBox(width: 10),
                      Expanded(
                        child: Text(
                          'Record protected · checksum ${_mockHash()}',
                          style: text.bodySmall?.copyWith(
                            color: theme.colorScheme.primary,
                            fontWeight: FontWeight.w600,
                          ),
                        ),
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: 24),
                Text(
                  'Trusted contacts notified',
                  style: text.titleMedium?.copyWith(fontWeight: FontWeight.w700),
                ),
                const SizedBox(height: 4),
                for (final String name in record.contactsNotified)
                  Padding(
                    padding: const EdgeInsets.symmetric(vertical: 8),
                    child: Row(
                      children: [
                        Icon(Icons.person_outline,
                            size: 20, color: theme.colorScheme.primary),
                        const SizedBox(width: 12),
                        Expanded(child: Text(name, style: text.bodyLarge)),
                        const Icon(
                          Icons.check_circle,
                          size: 20,
                          color: AppColors.riskLow,
                        ),
                      ],
                    ),
                  ),
                const Divider(height: 32),
                Text(
                  'What happened',
                  style: text.titleMedium?.copyWith(fontWeight: FontWeight.w700),
                ),
                const SizedBox(height: 16),
                IncidentTimeline(
                  steps: const [
                    TimelineStep(title: 'Detected', state: TimelineStepState.done),
                    TimelineStep(
                        title: 'Risk escalated', state: TimelineStepState.done),
                    TimelineStep(
                        title: 'Contacts notified',
                        state: TimelineStepState.done),
                    TimelineStep(
                        title: 'Response started', state: TimelineStepState.done),
                    TimelineStep(title: 'Resolved', state: TimelineStepState.done),
                  ],
                ),
                const Divider(height: 32),
                SwitchListTile(
                  contentPadding: EdgeInsets.zero,
                  title: const Text('Mark as false alarm'),
                  subtitle: const Text(
                    'Helps improve detection for situations like this',
                  ),
                  value: record.markedFalseAlarm,
                  onChanged: (value) {
                    ref
                        .read(incidentsProvider.notifier)
                        .setFalseAlarm(record.id, value);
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