package com.rakshachetna.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rakshachetna.app.domain.model.RiskAvailability
import com.rakshachetna.app.domain.model.RiskLevel
import com.rakshachetna.app.domain.model.RiskPoint
import com.rakshachetna.app.domain.model.RiskSessionState

@Composable
internal fun RiskAssessmentPanel(state: RiskSessionState) {
    val assessment = state.assessment
    SafetyPanel {
        PanelTitle("Experimental risk assessment")
        Text(
            "${assessment.level.label} risk",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Text(assessment.index?.let { "Risk index $it / 100" } ?: "Risk index unavailable")
        SupportingText(assessment.explanation)
        assessment.lastLevelChange?.let { change ->
            if (change != assessment.explanation) {
                SupportingText("Last change from ${assessment.previousLevel.label.lowercase()} · $change")
            }
        }
        if (assessment.contributingSignals.isNotEmpty()) {
            PanelTitle("Contributing factors")
            assessment.contributingSignals.forEach { signal ->
                Text("${signal.input.label} · ${signal.explanation}")
            }
        }
        assessment.contextualAdjustments.forEach { SupportingText(it.explanation) }
        val available = assessment.coverage.filterValues { it == RiskAvailability.Available }.keys
        SupportingText(if (available.isEmpty()) "Available signals · None"
            else "Available signals · ${available.joinToString { it.label }}")
        if (assessment.level != RiskLevel.UNASSESSED || assessment.coverage.values.any { it != RiskAvailability.Inactive }) {
            assessment.coverage.entries.filter { it.value != RiskAvailability.Available }
                .groupBy({ it.value }, { it.key.label })
                .forEach { (status, inputs) -> SupportingText("${status.label} · ${inputs.joinToString()}") }
        }
        RiskTrend(state.history)
        SupportingText(assessment.limitations.first())
    }
}

@Composable
private fun RiskTrend(history: List<RiskPoint>) {
    val recent = history.takeLast(30)
    if (recent.count { it.index != null } < 2) {
        SupportingText("Recent risk trend · Waiting for assessed readings")
        return
    }
    val first = recent.firstNotNullOf { it.index }
    val last = recent.asReversed().firstNotNullOf { it.index }
    PanelTitle("Recent risk trend")
    val latest = if (recent.last().index == null) "latest assessed" else "latest"
    val description = "Risk index $first first, $last $latest in the recent session samples"
    SupportingText(description)
    val line = MaterialTheme.colorScheme.primary
    val marker = MaterialTheme.colorScheme.outlineVariant
    Canvas(Modifier.fillMaxWidth().height(46.dp).semantics { contentDescription = description }) {
        fun point(index: Int, score: Int) = Offset(
            size.width * index / recent.lastIndex,
            size.height * (1f - score / 100f)
        )
        drawLine(marker, Offset(0f, size.height), Offset(size.width, size.height))
        recent.forEachIndexed { index, item ->
            val current = item.index ?: return@forEachIndexed
            val before = recent.getOrNull(index - 1)?.index ?: return@forEachIndexed
            drawLine(line, point(index - 1, before), point(index, current), strokeWidth = 2.dp.toPx())
        }
    }
}
