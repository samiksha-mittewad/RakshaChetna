import 'package:flutter/material.dart';

/// Opens the "Rate this incident" bottom sheet.
/// Returns (stars, comment) if the user submitted, or null if they closed it.
Future<({int stars, String comment})?> showFeedbackSheet(
  BuildContext context, {
  required String incidentId,
  int initialStars = 0,
  String initialComment = '',
}) {
  return showModalBottomSheet<({int stars, String comment})>(
    context: context,
    isScrollControlled: true,
    builder: (context) => FeedbackSheet(
      incidentId: incidentId,
      initialStars: initialStars,
      initialComment: initialComment,
    ),
  );
}

class FeedbackSheet extends StatefulWidget {
  const FeedbackSheet({
    super.key,
    required this.incidentId,
    this.initialStars = 0,
    this.initialComment = '',
  });

  final String incidentId;
  final int initialStars;
  final String initialComment;

  @override
  State<FeedbackSheet> createState() => _FeedbackSheetState();
}

class _FeedbackSheetState extends State<FeedbackSheet> {
  late int _stars;
  late final TextEditingController _commentController;

  @override
  void initState() {
    super.initState();
    _stars = widget.initialStars;
    _commentController = TextEditingController(text: widget.initialComment);
  }

  @override
  void dispose() {
    _commentController.dispose();
    super.dispose();
  }

  String get _moodLabel {
    switch (_stars) {
      case 1:
        return 'Not helpful';
      case 2:
        return 'Could be better';
      case 3:
        return 'Okay';
      case 4:
        return 'Good';
      case 5:
        return 'Excellent';
      default:
        return 'Tap a star to rate';
    }
  }

  void _submit() {
    if (_stars == 0) return;
    Navigator.of(context).pop(
      (stars: _stars, comment: _commentController.text.trim()),
    );
  }

  @override
  Widget build(BuildContext context) {
    final ThemeData theme = Theme.of(context);
    final bool canSubmit = _stars > 0;

    return Padding(
      padding: EdgeInsets.only(
        bottom: MediaQuery.viewInsetsOf(context).bottom,
      ),
      child: SafeArea(
        child: Padding(
          padding: const EdgeInsets.fromLTRB(24, 20, 24, 24),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text(
                'Rate this incident',
                style: theme.textTheme.titleLarge?.copyWith(
                  fontWeight: FontWeight.w800,
                ),
              ),
              const SizedBox(height: 4),
              Text(
                'Incident ${widget.incidentId}',
                style: theme.textTheme.bodySmall?.copyWith(
                  color: theme.colorScheme.onSurfaceVariant,
                ),
              ),
              const SizedBox(height: 24),
              Semantics(
                label: 'Rating: $_stars out of 5. $_moodLabel',
                child: ExcludeSemantics(
                  child: Row(
                    mainAxisAlignment: MainAxisAlignment.center,
                    children: [
                      for (int i = 1; i <= 5; i++)
                        IconButton(
                          onPressed: () => setState(() => _stars = i),
                          iconSize: 40,
                          tooltip: '$i star${i == 1 ? '' : 's'}',
                          icon: Icon(
                            i <= _stars ? Icons.star : Icons.star_border,
                            color: i <= _stars
                                ? const Color(0xFFF2A900)
                                : theme.colorScheme.onSurfaceVariant,
                          ),
                        ),
                    ],
                  ),
                ),
              ),
              const SizedBox(height: 8),
              Text(
                _moodLabel,
                textAlign: TextAlign.center,
                style: theme.textTheme.titleMedium?.copyWith(
                  fontWeight: FontWeight.w700,
                  color: canSubmit
                      ? theme.colorScheme.primary
                      : theme.colorScheme.onSurfaceVariant,
                ),
              ),
              const SizedBox(height: 20),
              TextField(
                controller: _commentController,
                maxLines: 3,
                maxLength: 200,
                textCapitalization: TextCapitalization.sentences,
                decoration: const InputDecoration(
                  labelText: 'Add a comment (optional)',
                  hintText: 'Anything that would help improve detection?',
                  alignLabelWithHint: true,
                ),
              ),
              const SizedBox(height: 12),
              FilledButton(
                onPressed: canSubmit ? _submit : null,
                child: const Text('Submit feedback'),
              ),
            ],
          ),
        ),
      ),
    );
  }
}