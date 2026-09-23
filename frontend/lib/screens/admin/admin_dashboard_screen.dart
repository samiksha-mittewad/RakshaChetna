import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../core/risk_level.dart';
import '../../models/feedback.dart';
import '../../models/incident_record.dart';
import '../../providers/feedback_provider.dart';
import '../../providers/incidents_provider.dart';
import 'admin_analytics.dart';
import 'admin_widgets.dart';

/// The wide, desktop-style safety dashboard for administrators
/// (Phase 5 of the synopsis). Reads the same incidents the app already
/// saves, and shows stat cards, a filterable table, analytics, and
/// a top-risk-area summary.
class AdminDashboardScreen extends ConsumerStatefulWidget {
  const AdminDashboardScreen({super.key});

  @override
  ConsumerState<AdminDashboardScreen> createState() =>
      _AdminDashboardScreenState();
}

enum _AdminSection { overview, incidents, analytics, areas, feedback }

class _AdminDashboardScreenState extends ConsumerState<AdminDashboardScreen> {
  _AdminSection _section = _AdminSection.overview;
  RiskLevel? _severityFilter;

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);
    final List<IncidentRecord> all = ref.watch(incidentsProvider);
    final List<IncidentRecord> visible = _severityFilter == null
        ? all
        : all.where((r) => r.severity == _severityFilter).toList();

    return Scaffold(
      backgroundColor: theme.scaffoldBackgroundColor,
      body: SafeArea(
        child: Center(
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 1200),
            child: Row(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                _AdminSidebar(
                  section: _section,
                  onSelect: (s) => setState(() => _section = s),
                ),
                const VerticalDivider(width: 1),
                Expanded(
                  child: _buildMain(context, all, visible),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }

  Widget _buildMain(
    BuildContext context,
    List<IncidentRecord> all,
    List<IncidentRecord> visible,
  ) {
    switch (_section) {
      case _AdminSection.overview:
        return _OverviewSection(all: all);
      case _AdminSection.incidents:
        return _IncidentsSection(
          visible: visible,
          severityFilter: _severityFilter,
          onFilterChanged: (level) => setState(() => _severityFilter = level),
        );
      case _AdminSection.analytics:
        return _AnalyticsSection(all: all);
      case _AdminSection.areas:
        return _AreasSection(all: all);
      case _AdminSection.feedback:
        return const _FeedbackSection();
    }
  }
}

// ---------------------------------------------------------------------------
// Sidebar (unchanged from before)
// ---------------------------------------------------------------------------

class _AdminSidebar extends StatelessWidget {
  const _AdminSidebar({required this.section, required this.onSelect});

  final _AdminSection section;
  final ValueChanged<_AdminSection> onSelect;

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);

    return Container(
      width: 240,
      color: theme.colorScheme.surface,
      padding: const EdgeInsets.symmetric(vertical: 20, horizontal: 12),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
            child: Row(
              children: [
                Icon(Icons.shield, color: theme.colorScheme.primary),
                const SizedBox(width: 10),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        'RakshaChetna',
                        style: theme.textTheme.titleSmall?.copyWith(
                          fontWeight: FontWeight.w800,
                        ),
                      ),
                      Text(
                        'Admin dashboard',
                        style: theme.textTheme.bodySmall?.copyWith(
                          color: theme.colorScheme.onSurfaceVariant,
                        ),
                      ),
                    ],
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(height: 16),
          _SidebarItem(
            icon: Icons.dashboard_outlined,
            label: 'Overview',
            selected: section == _AdminSection.overview,
            onTap: () => onSelect(_AdminSection.overview),
          ),
          _SidebarItem(
            icon: Icons.list_alt,
            label: 'Incidents',
            selected: section == _AdminSection.incidents,
            onTap: () => onSelect(_AdminSection.incidents),
          ),
          _SidebarItem(
            icon: Icons.insights_outlined,
            label: 'Analytics',
            selected: section == _AdminSection.analytics,
            onTap: () => onSelect(_AdminSection.analytics),
          ),
          _SidebarItem(
            icon: Icons.map_outlined,
            label: 'Top risk areas',
            selected: section == _AdminSection.areas,
            onTap: () => onSelect(_AdminSection.areas),
          ),
          _SidebarItem(
            icon: Icons.feedback_outlined,
            label: 'Feedback',
            selected: section == _AdminSection.feedback,
            onTap: () => onSelect(_AdminSection.feedback),
          ),
          const Spacer(),
          const Divider(),
          _SidebarItem(
            icon: Icons.home_outlined,
            label: 'Back to app',
            selected: false,
            onTap: () => context.go('/home'),
          ),
        ],
      ),
    );
  }
}

class _SidebarItem extends StatelessWidget {
  const _SidebarItem({
    required this.icon,
    required this.label,
    required this.selected,
    required this.onTap,
  });

  final IconData icon;
  final String label;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 2),
      child: Material(
        color: selected
            ? theme.colorScheme.primary.withValues(alpha: 0.12)
            : Colors.transparent,
        borderRadius: BorderRadius.circular(10),
        child: InkWell(
          onTap: onTap,
          borderRadius: BorderRadius.circular(10),
          child: Padding(
            padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
            child: Row(
              children: [
                Icon(
                  icon,
                  size: 20,
                  color: selected
                      ? theme.colorScheme.primary
                      : theme.colorScheme.onSurfaceVariant,
                ),
                const SizedBox(width: 12),
                Expanded(
                  child: Text(
                    label,
                    style: theme.textTheme.bodyMedium?.copyWith(
                      fontWeight: selected ? FontWeight.w700 : FontWeight.w500,
                      color: selected
                          ? theme.colorScheme.primary
                          : theme.colorScheme.onSurface,
                    ),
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

// ---------------------------------------------------------------------------
// Overview (unchanged)
// ---------------------------------------------------------------------------

class _OverviewSection extends StatelessWidget {
  const _OverviewSection({required this.all});

  final List<IncidentRecord> all;

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);
    final int total = all.length;
    final int critical =
        all.where((r) => r.severity == RiskLevel.critical).length;
    final int falseAlarms = all.where((r) => r.markedFalseAlarm).length;
    final int genuine = total - falseAlarms;
    final double avgSeconds = total == 0
        ? 0
        : all.map((r) => r.durationSeconds).reduce((a, b) => a + b) / total;

    return ListView(
      padding: const EdgeInsets.all(28),
      children: [
        Text(
          'Safety overview',
          style: theme.textTheme.headlineSmall?.copyWith(
            fontWeight: FontWeight.w800,
          ),
        ),
        const SizedBox(height: 4),
        Text(
          'Snapshot of all recorded incidents in this session.',
          style: theme.textTheme.bodyMedium?.copyWith(
            color: theme.colorScheme.onSurfaceVariant,
          ),
        ),
        const SizedBox(height: 20),
        GridView.count(
          crossAxisCount: 4,
          crossAxisSpacing: 16,
          mainAxisSpacing: 16,
          shrinkWrap: true,
          physics: const NeverScrollableScrollPhysics(),
          childAspectRatio: 1.8,
          children: [
            AdminStatCard(
              label: 'Total incidents',
              value: '$total',
              icon: Icons.list_alt,
            ),
            AdminStatCard(
              label: 'Critical',
              value: '$critical',
              icon: Icons.warning_amber_rounded,
              color: RiskLevel.critical.color,
            ),
            AdminStatCard(
              label: 'False alarms',
              value: '$falseAlarms',
              icon: Icons.report_gmailerrorred_outlined,
              color: RiskLevel.medium.color,
              caption: total == 0
                  ? null
                  : '${(falseAlarms * 100 / total).toStringAsFixed(0)}% of total',
            ),
            AdminStatCard(
              label: 'Genuine alerts',
              value: '$genuine',
              icon: Icons.verified_outlined,
              color: RiskLevel.low.color,
            ),
          ],
        ),
        const SizedBox(height: 24),
        AdminSection(
          title: 'Average response duration',
          subtitle: 'How long an alert stays active before it is closed.',
          child: Row(
            children: [
              Text(
                _formatDuration(avgSeconds.round()),
                style: theme.textTheme.displaySmall?.copyWith(
                  fontWeight: FontWeight.w800,
                  color: theme.colorScheme.primary,
                ),
              ),
              const SizedBox(width: 16),
              Expanded(
                child: Text(
                  'Across $total incident${total == 1 ? '' : 's'} recorded '
                  'in this session.',
                  style: theme.textTheme.bodyMedium?.copyWith(
                    color: theme.colorScheme.onSurfaceVariant,
                  ),
                ),
              ),
            ],
          ),
        ),
        const SizedBox(height: 24),
        AdminSection(
          title: 'Recent incidents',
          subtitle: 'Newest first.',
          child: all.isEmpty
              ? Text(
                  'No incidents recorded yet.',
                  style: theme.textTheme.bodyMedium?.copyWith(
                    color: theme.colorScheme.onSurfaceVariant,
                  ),
                )
              : Column(
                  children: [
                    for (final IncidentRecord record in all.take(5).toList())
                      Padding(
                        padding: const EdgeInsets.symmetric(vertical: 6),
                        child: Row(
                          children: [
                            SizedBox(
                              width: 110,
                              child: Text(
                                record.id,
                                style: theme.textTheme.bodyMedium?.copyWith(
                                  fontWeight: FontWeight.w700,
                                ),
                              ),
                            ),
                            Expanded(
                              child: Text(
                                _formatDateTime(record.startedAt),
                                style: theme.textTheme.bodyMedium,
                              ),
                            ),
                            SeverityChip(
                              level: record.severity,
                              compact: true,
                            ),
                            const SizedBox(width: 12),
                            SizedBox(
                              width: 90,
                              child: Text(
                                _formatDuration(record.durationSeconds),
                                style: theme.textTheme.bodyMedium,
                              ),
                            ),
                          ],
                        ),
                      ),
                  ],
                ),
        ),
      ],
    );
  }
}

// ---------------------------------------------------------------------------
// Incidents table (unchanged)
// ---------------------------------------------------------------------------

class _IncidentsSection extends StatelessWidget {
  const _IncidentsSection({
    required this.visible,
    required this.severityFilter,
    required this.onFilterChanged,
  });

  final List<IncidentRecord> visible;
  final RiskLevel? severityFilter;
  final ValueChanged<RiskLevel?> onFilterChanged;

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);

    return ListView(
      padding: const EdgeInsets.all(28),
      children: [
        Text(
          'Incidents',
          style: theme.textTheme.headlineSmall?.copyWith(
            fontWeight: FontWeight.w800,
          ),
        ),
        const SizedBox(height: 4),
        Text(
          'Filter by severity, tap a row for the full detail.',
          style: theme.textTheme.bodyMedium?.copyWith(
            color: theme.colorScheme.onSurfaceVariant,
          ),
        ),
        const SizedBox(height: 20),
        Wrap(
          spacing: 8,
          children: [
            ChoiceChip(
              label: const Text('All'),
              selected: severityFilter == null,
              onSelected: (_) => onFilterChanged(null),
            ),
            for (final RiskLevel level in RiskLevel.values)
              ChoiceChip(
                label: Row(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Container(
                      width: 8,
                      height: 8,
                      decoration: BoxDecoration(
                        color: level.color,
                        shape: BoxShape.circle,
                      ),
                    ),
                    const SizedBox(width: 6),
                    Text(level.label),
                  ],
                ),
                selected: severityFilter == level,
                onSelected: (_) => onFilterChanged(level),
              ),
          ],
        ),
        const SizedBox(height: 20),
        AdminSection(
          title: 'Recorded incidents',
          subtitle: '${visible.length} shown',
          child: visible.isEmpty
              ? Text(
                  'No incidents match this filter.',
                  style: theme.textTheme.bodyMedium?.copyWith(
                    color: theme.colorScheme.onSurfaceVariant,
                  ),
                )
              : Column(
                  children: [
                    Container(
                      padding: const EdgeInsets.symmetric(
                        horizontal: 12,
                        vertical: 8,
                      ),
                      decoration: BoxDecoration(
                        color: theme.colorScheme.surfaceContainerHighest
                            .withValues(alpha: 0.4),
                        borderRadius: BorderRadius.circular(10),
                      ),
                      child: Row(
                        children: [
                          SizedBox(
                            width: 110,
                            child: Text(
                              'ID',
                              style: theme.textTheme.labelMedium?.copyWith(
                                fontWeight: FontWeight.w700,
                              ),
                            ),
                          ),
                          Expanded(
                            flex: 2,
                            child: Text(
                              'When',
                              style: theme.textTheme.labelMedium?.copyWith(
                                fontWeight: FontWeight.w700,
                              ),
                            ),
                          ),
                          SizedBox(
                            width: 100,
                            child: Text(
                              'Severity',
                              style: theme.textTheme.labelMedium?.copyWith(
                                fontWeight: FontWeight.w700,
                              ),
                            ),
                          ),
                          SizedBox(
                            width: 90,
                            child: Text(
                              'Duration',
                              style: theme.textTheme.labelMedium?.copyWith(
                                fontWeight: FontWeight.w700,
                              ),
                            ),
                          ),
                          SizedBox(
                            width: 90,
                            child: Text(
                              'Contacts',
                              style: theme.textTheme.labelMedium?.copyWith(
                                fontWeight: FontWeight.w700,
                              ),
                            ),
                          ),
                          SizedBox(
                            width: 110,
                            child: Text(
                              'Status',
                              style: theme.textTheme.labelMedium?.copyWith(
                                fontWeight: FontWeight.w700,
                              ),
                            ),
                          ),
                          const SizedBox(width: 20),
                        ],
                      ),
                    ),
                    const SizedBox(height: 8),
                    for (final IncidentRecord record in visible)
                      IncidentTableRow(
                        id: record.id,
                        when: _formatDateTime(record.startedAt),
                        level: record.severity,
                        duration: _formatDuration(record.durationSeconds),
                        contacts: record.contactsNotified.length,
                        falseAlarm: record.markedFalseAlarm,
                        onTap: () => context.push(
                          '/incidents/detail',
                          extra: record,
                        ),
                      ),
                  ],
                ),
        ),
      ],
    );
  }
}

// ---------------------------------------------------------------------------
// Analytics (unchanged)
// ---------------------------------------------------------------------------

class _AnalyticsSection extends StatelessWidget {
  const _AnalyticsSection({required this.all});

  final List<IncidentRecord> all;

  @override
  Widget build(BuildContext context) {
    final Map<RiskLevel, int> bySeverity =
        countBySeverity(all.map((r) => r.severity));
    final int maxCount = bySeverity.values.isEmpty
        ? 0
        : bySeverity.values.reduce((a, b) => a > b ? a : b);

    final List<int> last7 = List<int>.filled(7, 0);
    final DateTime now = DateTime.now();
    for (final IncidentRecord record in all) {
      final int daysAgo = now.difference(record.startedAt).inDays;
      if (daysAgo >= 0 && daysAgo < 7) {
        last7[6 - daysAgo]++;
      }
    }

    return ListView(
      padding: const EdgeInsets.all(28),
      children: [
        Text(
          'Analytics',
          style: Theme.of(context).textTheme.headlineSmall?.copyWith(
                fontWeight: FontWeight.w800,
              ),
        ),
        const SizedBox(height: 4),
        Text(
          'Severity breakdown and incident trend.',
          style: Theme.of(context).textTheme.bodyMedium?.copyWith(
                color: Theme.of(context).colorScheme.onSurfaceVariant,
              ),
        ),
        const SizedBox(height: 20),
        AdminSection(
          title: 'Incidents by severity',
          subtitle: 'Across all recorded incidents.',
          child: Column(
            children: [
              for (final RiskLevel level in RiskLevel.values)
                SeverityBar(
                  level: level,
                  count: bySeverity[level] ?? 0,
                  maxCount: maxCount,
                ),
            ],
          ),
        ),
        const SizedBox(height: 20),
        AdminSection(
          title: 'Last 7 days',
          subtitle: 'Incidents per day, today on the right.',
          child: IncidentsOverTimeChart(
            counts: last7,
            labels: const ['6d', '5d', '4d', '3d', '2d', '1d', 'Today'],
          ),
        ),
      ],
    );
  }
}

// ---------------------------------------------------------------------------
// Areas (unchanged)
// ---------------------------------------------------------------------------

class _AreasSection extends StatelessWidget {
  const _AreasSection({required this.all});

  final List<IncidentRecord> all;

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);
    final Map<RiskLevel, int> bySeverity =
        countBySeverity(all.map((r) => r.severity));

    return ListView(
      padding: const EdgeInsets.all(28),
      children: [
        Text(
          'Top risk areas',
          style: theme.textTheme.headlineSmall?.copyWith(
            fontWeight: FontWeight.w800,
          ),
        ),
        const SizedBox(height: 4),
        Text(
          'Summary of incidents by severity. Full map is on the Map tab.',
          style: theme.textTheme.bodyMedium?.copyWith(
            color: theme.colorScheme.onSurfaceVariant,
          ),
        ),
        const SizedBox(height: 20),
        AdminSection(
          title: 'Severity distribution',
          child: Column(
            children: [
              for (final RiskLevel level in RiskLevel.values)
                Padding(
                  padding: const EdgeInsets.symmetric(vertical: 6),
                  child: Row(
                    children: [
                      Container(
                        width: 12,
                        height: 12,
                        decoration: BoxDecoration(
                          color: level.color,
                          shape: BoxShape.circle,
                        ),
                      ),
                      const SizedBox(width: 10),
                      Expanded(
                        child: Text(
                          '${level.label} risk',
                          style: theme.textTheme.bodyLarge,
                        ),
                      ),
                      Text(
                        '${bySeverity[level] ?? 0}',
                        style: theme.textTheme.bodyLarge?.copyWith(
                          fontWeight: FontWeight.w700,
                        ),
                      ),
                    ],
                  ),
                ),
            ],
          ),
        ),
      ],
    );
  }
}

// ---------------------------------------------------------------------------
// Feedback — now reads real data from feedbackProvider
// ---------------------------------------------------------------------------

class _FeedbackSection extends ConsumerWidget {
  const _FeedbackSection();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final ThemeData theme = Theme.of(context);
final List<UserFeedback> all = ref.watch(feedbackProvider);

    // Average rating.
    final double avg = all.isEmpty
        ? 0
        : all.map((f) => f.stars).reduce((a, b) => a + b) / all.length;

    // Counts per star rating (1..5).
    final Map<int, int> byStars = {for (int i = 1; i <= 5; i++) i: 0};
// AFTER:
for (final UserFeedback f in all) {
  byStars[f.stars] = (byStars[f.stars] ?? 0) + 1;
}


    final int maxCount = byStars.values.isEmpty
        ? 0
        : byStars.values.reduce((a, b) => a > b ? a : b);

    return ListView(
      padding: const EdgeInsets.all(28),
      children: [
        Text(
          'User feedback',
          style: theme.textTheme.headlineSmall?.copyWith(
            fontWeight: FontWeight.w800,
          ),
        ),
        const SizedBox(height: 4),
        Text(
          'Ratings collected after each resolved incident.',
          style: theme.textTheme.bodyMedium?.copyWith(
            color: theme.colorScheme.onSurfaceVariant,
          ),
        ),
        const SizedBox(height: 20),
        GridView.count(
          crossAxisCount: 3,
          crossAxisSpacing: 16,
          mainAxisSpacing: 16,
          shrinkWrap: true,
          physics: const NeverScrollableScrollPhysics(),
          childAspectRatio: 2.4,
          children: [
            AdminStatCard(
              label: 'Total ratings',
              value: '${all.length}',
              icon: Icons.star_outline,
            ),
            AdminStatCard(
              label: 'Average rating',
              value: all.isEmpty ? '—' : avg.toStringAsFixed(1),
              icon: Icons.star,
              color: const Color(0xFFF2A900),
              caption: all.isEmpty ? null : 'out of 5',
            ),
            AdminStatCard(
              label: '5-star ratings',
              value: '${byStars[5] ?? 0}',
              icon: Icons.thumb_up_alt_outlined,
              color: RiskLevel.low.color,
            ),
          ],
        ),
        const SizedBox(height: 20),
        AdminSection(
          title: 'Rating breakdown',
          subtitle: 'How many users picked each star rating.',
          child: Column(
            children: [
              for (int i = 5; i >= 1; i--)
                Padding(
                  padding: const EdgeInsets.symmetric(vertical: 6),
                  child: Row(
                    children: [
                      SizedBox(
                        width: 60,
                        child: Row(
                          children: [
                            Text(
                              '$i',
                              style: theme.textTheme.bodyMedium?.copyWith(
                                fontWeight: FontWeight.w700,
                              ),
                            ),
                            const SizedBox(width: 4),
                            const Icon(Icons.star,
                                size: 16, color: Color(0xFFF2A900)),
                          ],
                        ),
                      ),
                      const SizedBox(width: 8),
                      Expanded(
                        child: Stack(
                          children: [
                            Container(
                              height: 14,
                              decoration: BoxDecoration(
                                color: theme.colorScheme.surfaceContainerHighest
                                    .withValues(alpha: 0.5),
                                borderRadius: BorderRadius.circular(999),
                              ),
                            ),
                            FractionallySizedBox(
                              widthFactor: maxCount == 0
                                  ? 0
                                  : (byStars[i]! / maxCount).clamp(0.0, 1.0),
                              child: Container(
                                height: 14,
                                decoration: BoxDecoration(
                                  color: const Color(0xFFF2A900),
                                  borderRadius: BorderRadius.circular(999),
                                ),
                              ),
                            ),
                          ],
                        ),
                      ),
                      const SizedBox(width: 12),
                      SizedBox(
                        width: 32,
                        child: Text(
                          '${byStars[i] ?? 0}',
                          textAlign: TextAlign.right,
                          style: theme.textTheme.bodyMedium?.copyWith(
                            fontWeight: FontWeight.w700,
                          ),
                        ),
                      ),
                    ],
                  ),
                ),
            ],
          ),
        ),
        const SizedBox(height: 20),
        AdminSection(
          title: 'Recent comments',
          subtitle: all.isEmpty ? 'Nothing yet' : '${all.length} total',
          child: all.isEmpty
              ? Text(
                  'No feedback has been submitted yet.',
                  style: theme.textTheme.bodyMedium?.copyWith(
                    color: theme.colorScheme.onSurfaceVariant,
                  ),
                )
              : Column(
                  children: [
                    // AFTER:
                    for (final UserFeedback f in all.take(10))
                      Padding(
                        padding: const EdgeInsets.symmetric(vertical: 10),
                        child: Row(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            CircleAvatar(
                              radius: 18,
                              backgroundColor: theme.colorScheme.primary
                                  .withValues(alpha: 0.15),
                              child: Icon(
                                Icons.person_outline,
                                size: 18,
                                color: theme.colorScheme.primary,
                              ),
                            ),
                            const SizedBox(width: 12),
                            Expanded(
                              child: Column(
                                crossAxisAlignment: CrossAxisAlignment.start,
                                children: [
                                  Row(
                                    children: [
                                      Text(
                                        'Incident ${f.incidentId}',
                                        style: theme.textTheme.bodyMedium
                                            ?.copyWith(
                                          fontWeight: FontWeight.w700,
                                        ),
                                      ),
                                      const SizedBox(width: 8),
                                      Row(
                                        children: [
                                          for (int i = 0; i < f.stars; i++)
                                            const Icon(
                                              Icons.star,
                                              size: 14,
                                              color: Color(0xFFF2A900),
                                            ),
                                          for (int i = f.stars; i < 5; i++)
                                            Icon(
                                              Icons.star_border,
                                              size: 14,
                                              color: theme
                                                  .colorScheme.onSurfaceVariant,
                                            ),
                                        ],
                                      ),
                                    ],
                                  ),
                                  if (f.comment.isNotEmpty) ...[
                                    const SizedBox(height: 2),
                                    Text(
                                      f.comment,
                                      style: theme.textTheme.bodyMedium,
                                    ),
                                  ],
                                ],
                              ),
                            ),
                            Text(
                              _relativeTime(f.createdAt),
                              style: theme.textTheme.bodySmall?.copyWith(
                                color: theme.colorScheme.onSurfaceVariant,
                              ),
                            ),
                          ],
                        ),
                      ),
                  ],
                ),
        ),
      ],
    );
  }
}

// ---------------------------------------------------------------------------
// Helpers
// ---------------------------------------------------------------------------

String _formatDateTime(DateTime dateTime) {
  const List<String> months = [
    'Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun',
    'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec',
  ];
  final String hour12 =
      (dateTime.hour % 12 == 0 ? 12 : dateTime.hour % 12).toString();
  final String minute = dateTime.minute.toString().padLeft(2, '0');
  final String period = dateTime.hour >= 12 ? 'PM' : 'AM';
  return '${dateTime.day} ${months[dateTime.month - 1]}, '
      '$hour12:$minute $period';
}

String _formatDuration(int seconds) {
  final int minutes = seconds ~/ 60;
  final int remaining = seconds % 60;
  if (minutes == 0) return '${remaining}s';
  return '${minutes}m ${remaining}s';
}

String _relativeTime(DateTime when) {
  final Duration diff = DateTime.now().difference(when);
  if (diff.inDays >= 7) {
    final int weeks = diff.inDays ~/ 7;
    return '$weeks week${weeks == 1 ? '' : 's'} ago';
  }
  if (diff.inDays >= 1) {
    return '${diff.inDays} day${diff.inDays == 1 ? '' : 's'} ago';
  }
  if (diff.inHours >= 1) {
    return '${diff.inHours} hour${diff.inHours == 1 ? '' : 's'} ago';
  }
  if (diff.inMinutes >= 1) {
    return '${diff.inMinutes} min ago';
  }
  return 'just now';
}