import '../models/feedback.dart';

/// A few made-up ratings, so the Admin Dashboard's Feedback section is not
/// empty on first run. Real ratings from the Incident Detail screen get
/// added on top of these.
List<UserFeedback> buildMockFeedback() {
  final DateTime now = DateTime.now();

  return [
    UserFeedback(
      id: 'fb-1',
      incidentId: 'RC-88213',
      stars: 5,
      comment: 'Alert reached my sister within seconds. Very reassuring.',
      createdAt: now.subtract(const Duration(days: 3)),
    ),
    UserFeedback(
      id: 'fb-2',
      incidentId: 'RC-77410',
      stars: 4,
      comment: 'Good, but I wish the voice check was less sensitive.',
      createdAt: now.subtract(const Duration(days: 5)),
    ),
    UserFeedback(
      id: 'fb-3',
      incidentId: 'RC-88213',
      stars: 3,
      comment: 'False alarm triggered while running. The context helped.',
      createdAt: now.subtract(const Duration(days: 7)),
    ),
  ];
}