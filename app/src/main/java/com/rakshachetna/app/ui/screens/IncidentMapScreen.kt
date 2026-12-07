package com.rakshachetna.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rakshachetna.app.data.remote.IncidentHeatMap
import com.rakshachetna.app.ui.IncidentUiState
import com.rakshachetna.app.ui.IncidentViewModel
import com.rakshachetna.app.ui.components.PageHeading
import com.rakshachetna.app.ui.components.PanelTitle
import com.rakshachetna.app.ui.components.SafetyPage
import com.rakshachetna.app.ui.components.SafetyPanel
import com.rakshachetna.app.ui.components.SupportingText
import java.util.Locale

@Composable
internal fun HeatMapScreen(state: IncidentUiState, model: IncidentViewModel, onLogin: () -> Unit) {
    var days by remember(state.owner) { mutableStateOf(30) }
    LaunchedEffect(state.owner, state.configured, days) {
        if (state.owner != null && state.configured) model.refreshAnalytics(days)
    }
    SafetyPage {
        PageHeading("Personal incident map", "Coarse locations from your own recorded high and critical incidents.")
        if (!state.configured || state.owner == null) {
            IncidentAccessPanel(state, onLogin)
        } else {
            androidx.compose.foundation.layout.Row {
                for (window in listOf(7, 30, 90)) {
                    androidx.compose.material3.FilterChip(
                        selected = days == window, enabled = !state.analytics.loading,
                        onClick = { days = window }, label = { Text("$window days") }
                    )
                }
            }
            TextButton(onClick = { model.refreshAnalytics(days) }, enabled = !state.analytics.loading) {
                Text("Refresh reports")
            }
            if (state.analytics.loading) LinearProgressIndicator()
            state.analytics.error?.let { SupportingText(it) }
            state.analytics.data?.takeIf { it.report.days == days && it.heatMap.days == days }?.let { (report, map) ->
                SafetyPanel {
                    PanelTitle("Incident report · ${report.days} days")
                    Text("${report.total} synced incidents")
                    if (report.total == 0) SupportingText("No records in this reporting window.")
                    report.byKind.toSortedMap().forEach { (kind, count) ->
                        SupportingText("${if (kind == "sos") "SOS" else "Incident"} · $count")
                    }
                    report.byRisk.toSortedMap().forEach { (risk, count) ->
                        SupportingText("${risk.replaceFirstChar { it.titlecase() }} risk · $count")
                    }
                }
                SafetyPanel {
                    PanelTitle("Historical heat map · ${map.days} days")
                    SupportingText("Cell size ${map.cellDegrees}° · at least ${map.minimumCount} records per cell")
                    if (map.cells.isEmpty()) {
                        SupportingText("No cells met the reporting criteria. Geographic risk is unknown.")
                    } else {
                        HeatCells(map)
                        if (map.truncated) SupportingText("The server limited the number of cells returned.")
                    }
                }
            }
        }
    }
}

@Composable
private fun HeatCells(map: IncidentHeatMap) {
    val cells = map.cells
    val lowX = cells.minOf { it.longitudeFloor }
    val lowY = cells.minOf { it.latitudeFloor }
    val highX = cells.maxOf { it.longitudeFloor } + map.cellDegrees
    val highY = cells.maxOf { it.latitudeFloor } + map.cellDegrees
    val peak = cells.maxOf { it.count }.coerceAtLeast(1)
    val color = MaterialTheme.colorScheme.primary
    val surface = MaterialTheme.colorScheme.surfaceContainer
    var visible by remember(map) { mutableStateOf(8) }
    Canvas(
        Modifier.fillMaxWidth().height(180.dp).background(surface).semantics {
            contentDescription = "${cells.size} historical incident cells. The cell counts are listed below."
        }
    ) {
        val pad = 12.dp.toPx()
        val width = size.width - 2 * pad
        val height = size.height - 2 * pad
        val scale = minOf(width / (highX - lowX), height / (highY - lowY))
        val left = (size.width - scale * (highX - lowX)).toFloat() / 2
        val top = (size.height - scale * (highY - lowY)).toFloat() / 2
        val side = (map.cellDegrees * scale).toFloat().coerceAtLeast(2.dp.toPx())
        cells.forEach {
            val x = left + ((it.longitudeFloor - lowX) * scale).toFloat()
            val y = top + ((highY - it.latitudeFloor - map.cellDegrees) * scale).toFloat()
            drawRect(color.copy(alpha = 0.42f + 0.58f * it.count / peak), Offset(x, y), Size(side, side))
        }
    }
    cells.take(visible).forEach {
        val coordinates = String.format(Locale.ROOT, "%.1f°, %.1f°", it.latitudeFloor, it.longitudeFloor)
        SupportingText("$coordinates · ${it.count} recorded incidents")
    }
    if (visible < cells.size) {
        TextButton(onClick = { visible += 8 }) { Text("Show more cells") }
    }
}
