package com.rakshachetna.app.safetybrain

import com.rakshachetna.app.domain.model.ActivityPattern
import kotlin.math.sqrt

// Per-activity online mean and variance. Nothing from this baseline is persisted.
internal class MovementBaseline(private val minimum: Int) {
    private data class Stats(var count: Int = 0, var mean: Double = 0.0, var squared: Double = 0.0, var last: Long = 0)
    private val ordinary = setOf(ActivityPattern.Walking, ActivityPattern.Running, ActivityPattern.Stationary)
    private val observations = mutableMapOf<ActivityPattern, Stats>()

    fun observe(activity: ActivityPattern?, deviation: Double?, time: Long) {
        if (activity == null || activity !in ordinary || deviation == null || !deviation.isFinite() || deviation < 0) return
        val stats = observations.getOrPut(activity) { Stats() }
        if (time <= stats.last || (stats.last > 0 && (ageMillis(time, stats.last) ?: 0) < 1_000)) return
        stats.last = time
        stats.count++
        val delta = deviation - stats.mean
        stats.mean += delta / stats.count
        stats.squared += delta * (deviation - stats.mean)
    }

    fun typical(activity: ActivityPattern?, deviation: Double?): Boolean {
        val stats = observations[activity] ?: return false
        if (stats.count < minimum || deviation == null || !deviation.isFinite()) return false
        val spread = sqrt((stats.squared / (stats.count - 1)).coerceAtLeast(0.0)).coerceAtLeast(0.25)
        return deviation >= 0 && deviation <= stats.mean + 2 * spread
    }

    fun clear() = observations.clear()
}
