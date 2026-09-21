import 'package:flutter/material.dart';

/// Where a step is: finished, happening now, or still to come.
enum TimelineStepState { done, current, pending }

/// One line of the timeline, e.g. "Contacts notified".
class TimelineStep {
  const TimelineStep({
    required this.title,
    required this.state,
    this.detail,
  });

  final String title;
  final TimelineStepState state;
  final String? detail;
}

/// A vertical timeline. Used on the Emergency screen now,
/// and reused later on the Incident detail screen.
class IncidentTimeline extends StatelessWidget {
  const IncidentTimeline({super.key, required this.steps});

  final List<TimelineStep> steps;

  @override
  Widget build(BuildContext context) {
    return Column(
      children: [
        for (int i = 0; i < steps.length; i++)
          _TimelineRow(step: steps[i], isLast: i == steps.length - 1),
      ],
    );
  }
}

class _TimelineRow extends StatelessWidget {
  const _TimelineRow({required this.step, required this.isLast});

  final TimelineStep step;
  final bool isLast;

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);
    final ColorScheme scheme = theme.colorScheme;
    final bool done = step.state == TimelineStepState.done;
    final bool pending = step.state == TimelineStepState.pending;

    return IntrinsicHeight(
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          SizedBox(
            width: 24,
            child: Column(
              children: [
                _Dot(state: step.state),
                if (!isLast)
                  Expanded(
                    child: Container(
                      width: 2,
                      margin: const EdgeInsets.symmetric(vertical: 4),
                      color: done ? scheme.primary : scheme.outlineVariant,
                    ),
                  ),
              ],
            ),
          ),
          const SizedBox(width: 14),
          Expanded(
            child: Padding(
              padding: EdgeInsets.only(bottom: isLast ? 0 : 20),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    step.title,
                    style: theme.textTheme.bodyLarge?.copyWith(
                      fontWeight: pending ? FontWeight.w400 : FontWeight.w700,
                      color: pending ? scheme.onSurfaceVariant : null,
                    ),
                  ),
                  if (step.detail != null)
                    Text(
                      step.detail!,
                      style: theme.textTheme.bodySmall?.copyWith(
                        color: scheme.onSurfaceVariant,
                      ),
                    ),
                ],
              ),
            ),
          ),
        ],
      ),
    );
  }
}

/// The round marker: a tick when done, a thick ring for the current step,
/// a thin ring for steps still to come.
class _Dot extends StatelessWidget {
  const _Dot({required this.state});

  final TimelineStepState state;

  @override
  Widget build(BuildContext context) {
    final ColorScheme scheme = Theme.of(context).colorScheme;

    return switch (state) {
      TimelineStepState.done => Container(
          width: 22,
          height: 22,
          decoration: BoxDecoration(
            color: scheme.primary,
            shape: BoxShape.circle,
          ),
          child: Icon(Icons.check, size: 14, color: scheme.onPrimary),
        ),
      TimelineStepState.current => Container(
          width: 22,
          height: 22,
          decoration: BoxDecoration(
            shape: BoxShape.circle,
            border: Border.all(color: scheme.primary, width: 4),
          ),
        ),
      TimelineStepState.pending => Container(
          width: 22,
          height: 22,
          decoration: BoxDecoration(
            shape: BoxShape.circle,
            border: Border.all(color: scheme.outlineVariant, width: 2),
          ),
        ),
    };
  }
}