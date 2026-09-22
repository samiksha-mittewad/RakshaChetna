import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../mock_data/mock_feedback.dart';
import '../models/feedback.dart';

/// Holds all the feedback users have left.
/// Starts with a few mock entries so the Admin Dashboard is not empty,
/// and grows as the user rates incidents from the Incident Detail screen.
class FeedbackNotifier extends Notifier<List<UserFeedback>> {
  @override
  List<UserFeedback> build() => buildMockFeedback();

  /// Adds a new feedback on top (most recent first).
  /// Returns the saved UserFeedback so callers can show a confirmation.
  UserFeedback add({
    required String incidentId,
    required int stars,
    required String comment,
  }) {
    final UserFeedback feedback = UserFeedback(
      id: 'fb-${DateTime.now().millisecondsSinceEpoch}',
      incidentId: incidentId,
      stars: stars,
      comment: comment.trim(),
      createdAt: DateTime.now(),
    );
    state = [feedback, ...state];
    return feedback;
  }

  /// All feedback for one incident, newest first.
  List<UserFeedback> forIncident(String incidentId) {
    return state.where((f) => f.incidentId == incidentId).toList();
  }
}

final NotifierProvider<FeedbackNotifier, List<UserFeedback>> feedbackProvider =
    NotifierProvider<FeedbackNotifier, List<UserFeedback>>(
  FeedbackNotifier.new,
);

/// Convenience: feedback for a single incident, as a provider family.
/// Rebuilt automatically whenever feedbackProvider changes.
final feedbackForIncidentProvider =
    Provider.family<List<UserFeedback>, String>((ref, incidentId) {
  final List<UserFeedback> all = ref.watch(feedbackProvider);
  return all.where((f) => f.incidentId == incidentId).toList();
});