/// One piece of feedback a user left after an incident was resolved.
/// Phase 5 of the synopsis: "Collect feedback: Emoji/stars-based quick
/// rating system".
///
/// Named UserFeedback so it does not clash with Flutter's built-in
/// Feedback widget class.
class UserFeedback {
  const UserFeedback({
    required this.id,
    required this.incidentId,
    required this.stars,
    required this.comment,
    required this.createdAt,
  });

  final String id;
  final String incidentId;

  /// 1 to 5 stars.
  final int stars;

  /// Optional short comment. Empty string if the user skipped it.
  final String comment;

  final DateTime createdAt;
}