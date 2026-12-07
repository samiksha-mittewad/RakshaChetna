package com.rakshachetna.app.domain.model

import java.time.Instant

internal data class LabelScore(val label: String, val score: Double)
internal data class DiagnosticEvent(val at: Instant, val summary: String)

internal class DiagnosticTimeline(private val capacity: Int = 60) {
    private val events = ArrayDeque<DiagnosticEvent>()
    private var previous: String? = null

    fun observe(at: Instant, summary: String): List<DiagnosticEvent> {
        if (summary != previous) {
            if (events.size == capacity) events.removeFirst()
            events.addLast(DiagnosticEvent(at, summary))
            previous = summary
        }
        return events.toList()
    }

    fun clear() {
        events.clear()
        previous = null
    }
}
