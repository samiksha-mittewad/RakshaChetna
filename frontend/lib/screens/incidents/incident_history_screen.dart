import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../core/risk_level.dart';
import '../../models/incident_record.dart';
import '../../providers/incidents_provider.dart';

/// A filter for the incident list. `null` means "All".
typedef _Filter = RiskLevel?;

/// Past incidents (Phase 5: Incident History). Filter by severity, tap one
/// to see its full timeline and details.
class IncidentHistoryScreen extends ConsumerStatefulWidget {
  const IncidentHistoryScreen({super.key});

  @override
  ConsumerState<IncidentHistoryScreen> createState() =>
      _IncidentHistoryScreenState();
}

class _IncidentHistoryScreenState
    extends ConsumerState<IncidentHistoryScreen> {
  _Filter _filter;

  String _formatDate(DateTime dateTime) {
    const List<String> months = [
      'Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun',
      'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec',
    ];
    final String hour12 =
        (dateTime.hour % 12 == 0 ? 12 : dateTime.hour % 12).toString();
    final String minute = dateTime.minute.toString().padLeft(2, '0');
    final String period = dateTime.hour >= 12 ? 'PM' : 'AM';
    return '${dateTime.day} ${months[dateTime.month - 1]} · '
        '$hour12:$minute $period';
  }

  String _formatDuration(int seconds) {
    final int minutes = seconds ~/ 60;
    final int remaining = seconds % 60;
    if (minutes == 0) return '${remaining}s';
    return '${minutes}m ${remaining}s';
  }

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);
    final List<IncidentRecord> all = ref.watch(incidentsProvider);
    final List<IncidentRecord> visible = _filter == null
        ? all
        : all.where((record) => record.severity == _filter).toList();

    return Scaffold(
      appBar: AppBar(title: const Text('Incident history')),
      body: SafeArea(
        child: Center(
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 480),
            child: Column(
              children: [
                Padding(
                  padding: const EdgeInsets.fromLTRB(16, 12, 16, 4),
                  child: SingleChildScrollView(
                    scrollDirection: Axis.horizontal,
                    child: Row(
                      children: [
                        _FilterChip(
                          label: 'All',
                          selected: _filter == null,
                          onTap: () => setState(() => _filter = null),
                        ),
                        for (final RiskLevel level in RiskLevel.values)
                          Padding(
                            padding: const EdgeInsets.only(left: 8),
                            child: _FilterChip(
                              label: level.label,
                              color: level.color,
                              selected: _filter == level,
                              onTap: () => setState(() => _filter = level),
                            ),
                          ),
                      ],
                    ),
                  ),
                ),
                Expanded(
                  child: visible.isEmpty
                      ? Center(
                          child: Text(
                            'No incidents match this filter.',
                            style: theme.textTheme.bodyMedium?.copyWith(
                              color: theme.colorScheme.onSurfaceVariant,
                            ),
                          ),
                        )
                      : ListView.separated(
                          padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
                          itemCount: visible.length,
                          separatorBuilder: (context, index) =>
                              const SizedBox(height: 8),
                          itemBuilder: (context, index) {
                            final IncidentRecord record = visible[index];
                            return _IncidentTile(
                              record: record,
                              dateLabel: _formatDate(record.startedAt),
                              durationLabel:
                                  _formatDuration(record.durationSeconds),
                              onTap: () => context.push(
                                '/incidents/detail',
                                extra: record,
                              ),
                            );
                          },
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

class _FilterChip extends StatelessWidget {
  const _FilterChip({
    required this.label,
    required this.selected,
    required this.onTap,
    this.color,
  });

  final String label;
  final bool selected;
  final VoidCallback onTap;
  final Color? color;

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);
    final Color dotColor = color ?? theme.colorScheme.primary;

    return ChoiceChip(
      label: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          if (color != null) ...[
            Container(
              width: 8,
              height: 8,
              decoration: BoxDecoration(color: dotColor, shape: BoxShape.circle),
            ),
            const SizedBox(width: 6),
          ],
          Text(label),
        ],
      ),
      selected: selected,
      onSelected: (_) => onTap(),
    );
  }
}

class _IncidentTile extends StatelessWidget {
  const _IncidentTile({
    required this.record,
    required this.dateLabel,
    required this.durationLabel,
    required this.onTap,
  });

  final IncidentRecord record;
  final String dateLabel;
  final String durationLabel;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);

    return Card(
      margin: EdgeInsets.zero,
      elevation: 0,
      color: theme.colorScheme.surfaceContainerHighest.withValues(alpha: 0.4),
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14)),
      child: ListTile(
        onTap: onTap,
        contentPadding: const EdgeInsets.symmetric(horizontal: 16, vertical: 6),
        leading: Container(
          width: 12,
          height: 12,
          margin: const EdgeInsets.only(top: 4),
          decoration: BoxDecoration(
            color: record.severity.color,
            shape: BoxShape.circle,
          ),
        ),
        title: Text(
          '${record.severity.label} · Incident ${record.id}',
          style: theme.textTheme.bodyLarge?.copyWith(fontWeight: FontWeight.w700),
        ),
        subtitle: Text('$dateLabel · Lasted $durationLabel'),
        trailing: record.markedFalseAlarm
            ? Chip(
                label: const Text('False alarm'),
                visualDensity: VisualDensity.compact,
                labelStyle: theme.textTheme.labelSmall,
              )
            : const Icon(Icons.chevron_right),
      ),
    );
  }
}
