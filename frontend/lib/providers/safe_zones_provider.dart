import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../mock_data/mock_safe_zones.dart';
import '../models/safe_zone.dart';

/// Holds the safe zones list, so the Safe Zones screen (add/edit/remove) and
/// the Safety Map (which draws them) always show the same data.
class SafeZonesNotifier extends Notifier<List<SafeZone>> {
  @override
  List<SafeZone> build() => List<SafeZone>.of(mockSafeZones);

  void add(SafeZone zone) {
    state = [...state, zone];
  }

  void update(SafeZone updated) {
    state = [
      for (final SafeZone zone in state)
        if (zone.id == updated.id) updated else zone,
    ];
  }

  void remove(String id) {
    state = state.where((zone) => zone.id != id).toList();
  }
}

final NotifierProvider<SafeZonesNotifier, List<SafeZone>> safeZonesProvider =
    NotifierProvider<SafeZonesNotifier, List<SafeZone>>(SafeZonesNotifier.new);