import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/app_colors.dart';
import '../../models/feedback.dart';
import '../../models/incident_record.dart';
import '../../providers/feedback_provider.dart';
import '../../providers/incidents_provider.dart';
import '../../widgets/feedback_sheet.dart';
import '../../widgets/incident_timeline.dart';

/// Full detail for one past incident: what happened, who was notified,
/// a note about the record being tamper-resistant, and (Phase 5) a
/// place to rate what happened. The rating feeds the Admin Dashboard.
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

  String _mockHash() {
    final int value = record.id.hashCode ^
        record.startedAt.millisecondsSinceEpoch ^
        record.durationSeconds;
    return value.toRadixString(16).padLeft(8, '0').substring(0, 8);
  }

  Future<void> _rate(BuildContext context, WidgetRef ref) async {
    final List<UserFeedback> existing =
    ref.read(feedbackForIncidentProvider(record.id));
final UserFeedback? latest = existing.isEmpty ? null : existing.first;

    final result = await showFeedbackSheet(
      context,
      incidentId: record.id,
      initialStars: latest?.stars ?? 0,
      initialComment: latest?.comment ?? '',
    );
    if (result == null) return;

    ref.read(feedbackProvider.notifier).add(
          incidentId: record.id,
          stars: result.stars,
          comment: result.comment,
        );

    if (context.mounted) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('Thanks — your feedback was saved.')),
      );
    }
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final ThemeData theme = Theme.of(context);
    final TextTheme text = theme.textTheme;
    final Color muted = theme.colorScheme.onSurfaceVariant;

    final List<UserFeedback> feedback =
    ref.watch(feedbackForIncidentProvider(record.id));
final UserFeedback? latest = feedback.isEmpty ? null : feedback.first;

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
                    TimelineStep(
                        title: 'Detected', state: TimelineStepState.done),
                    TimelineStep(
                        title: 'Risk escalated', state: TimelineStepState.done),
                    TimelineStep(
                        title: 'Contacts notified',
                        state: TimelineStepState.done),
                    TimelineStep(
                        title: 'Response started', state: TimelineStepState.done),
                    TimelineStep(
                        title: 'Resolved', state: TimelineStepState.done),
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
                const Divider(height: 32),

                // ---- Feedback section (Phase 5) ----
                Row(
                  children: [
                    Expanded(
                      child: Text(
                        'Your feedback',
                        style: text.titleMedium?.copyWith(
                          fontWeight: FontWeight.w700,
                        ),
                      ),
                    ),
                    if (latest != null)
                      TextButton.icon(
                        onPressed: () => _rate(context, ref),
                        icon: const Icon(Icons.edit, size: 18),
                        label: const Text('Update'),
                      ),
                  ],
                ),
                const SizedBox(height: 8),
                if (latest == null)
                  _FeedbackPrompt(onTap: () => _rate(context, ref))
                else
                  _FeedbackCard(feedback: latest),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

class _FeedbackPrompt extends StatelessWidget {
  const _FeedbackPrompt({required this.onTap});

  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);
    return Container(
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: theme.colorScheme.primary.withValues(alpha: 0.06),
        borderRadius: BorderRadius.circular(14),
        border: Border.all(
          color: theme.colorScheme.primary.withValues(alpha: 0.25),
        ),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            'How did this go?',
            style: theme.textTheme.titleSmall?.copyWith(
              fontWeight: FontWeight.w700,
            ),
          ),
          const SizedBox(height: 4),
          Text(
            'A quick rating helps improve detection for everyone.',
            style: theme.textTheme.bodySmall?.copyWith(
              color: theme.colorScheme.onSurfaceVariant,
            ),
          ),
          const SizedBox(height: 12),
          FilledButton.icon(
            onPressed: onTap,
            icon: const Icon(Icons.star_outline),
            label: const Text('Rate this incident'),
          ),
        ],
      ),
    );
  }
}

class _FeedbackCard extends StatelessWidget {
  const _FeedbackCard({required this.feedback});

  final UserFeedback feedback;

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);

    return Container(
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: theme.colorScheme.surfaceContainerHighest.withValues(alpha: 0.4),
        borderRadius: BorderRadius.circular(14),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              for (int i = 1; i <= 5; i++)
                Icon(
                  i <= feedback.stars ? Icons.star : Icons.star_border,
                  size: 22,
                  color: i <= feedback.stars
                      ? const Color(0xFFF2A900)
                      : theme.colorScheme.onSurfaceVariant,
                ),
              const Spacer(),
              Text(
                'Saved',
                style: theme.textTheme.labelMedium?.copyWith(
                  color: theme.colorScheme.primary,
                  fontWeight: FontWeight.w700,
                ),
              ),
            ],
          ),
          if (feedback.comment.isNotEmpty) ...[
            const SizedBox(height: 10),
            Text(
              feedback.comment,
              style: theme.textTheme.bodyMedium,
            ),
          ],
        ],
      ),
    );
  }
}