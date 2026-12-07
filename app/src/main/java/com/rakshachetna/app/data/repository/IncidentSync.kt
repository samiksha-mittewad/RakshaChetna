package com.rakshachetna.app.data.repository

import com.rakshachetna.app.data.local.IncidentQueue
import com.rakshachetna.app.data.remote.IncidentFailure
import com.rakshachetna.app.data.remote.IncidentInput
import kotlin.random.Random

internal enum class SyncOutcome { Complete, Retry, NeedsAccount }

internal fun incidentBackoffMillis(attempt: Int, retryAfterMillis: Long?, jitter: Long): Long {
    val delay = (10_000L shl attempt.coerceIn(0, 8)).coerceAtMost(900_000)
    return maxOf(delay + jitter.coerceIn(0, 10_000), retryAfterMillis ?: 0)
}

internal class IncidentSync(
    private val queue: IncidentQueue,
    private val create: suspend (String, IncidentInput) -> Unit,
    private val now: () -> Long = System::currentTimeMillis,
    private val jitter: () -> Long = { Random.nextLong(0, 10_001) }
) {
    suspend fun drain(owner: String): SyncOutcome {
        val state = queue.read(owner)
        val pending = state.entries.filter { it.issue == null }
        if (pending.isEmpty()) return SyncOutcome.Complete
        if (state.notBeforeMillis > now()) return SyncOutcome.Retry
        for (entry in pending.take(20)) {
            try {
                create(owner, entry.input)
                queue.remove(owner, entry.input.id)
                queue.resetBackoff(owner)
            } catch (failure: IncidentFailure) {
                when {
                    failure.code == 401 -> return SyncOutcome.NeedsAccount
                    failure.temporary -> {
                        val current = now()
                        val wait = incidentBackoffMillis(queue.read(owner).retryCount, failure.retryAfterMillis, jitter())
                        queue.backOff(owner, current + wait.coerceAtMost(Long.MAX_VALUE - current))
                        return SyncOutcome.Retry
                    }
                    failure.code in setOf(400, 404, 409, 410, 413, 422) ->
                        queue.reject(owner, entry.input.id, failure.messageForUser)
                    else -> return SyncOutcome.NeedsAccount
                }
            }
        }
        return if (queue.read(owner).entries.any { it.issue == null }) SyncOutcome.Retry else SyncOutcome.Complete
    }
}
