package com.rakshachetna.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

internal object ScreenSpacing {
    val page = 20.dp
    val section = 16.dp
    val item = 8.dp
}

@Composable
internal fun SafetyPage(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = ScreenSpacing.page, vertical = ScreenSpacing.section),
            verticalArrangement = Arrangement.spacedBy(ScreenSpacing.section),
            content = content
        )
    }
}

@Composable
internal fun PageHeading(title: String, supporting: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.headlineLarge,
            modifier = Modifier.semantics { heading() }
        )
        if (supporting != null) SupportingText(supporting)
    }
}

@Composable
internal fun SupportingText(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
}

@Composable
internal fun SafetyPanel(content: @Composable ColumnScope.() -> Unit) {
    val shape = MaterialTheme.shapes.large
    Surface(
        modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
        shape = shape,
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            Modifier.padding(ScreenSpacing.section),
            verticalArrangement = Arrangement.spacedBy(ScreenSpacing.item),
            content = content
        )
    }
}

@Composable
internal fun PanelTitle(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
}

@Composable
internal fun BrandMark(modifier: Modifier = Modifier) {
    Box(
        modifier.size(44.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        SafetyIcon(Symbol.Shield, MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

internal enum class Symbol { Shield, Home, Pulse, Map, Profile }

@Composable
internal fun SafetyIcon(symbol: Symbol, color: Color) {
    Canvas(Modifier.size(24.dp)) {
        fun point(x: Float, y: Float) = Offset(size.width * x, size.height * y)
        fun trace(points: List<Offset>, closed: Boolean = false) {
            val path = Path().apply {
                moveTo(points.first().x, points.first().y)
                points.drop(1).forEach { lineTo(it.x, it.y) }
                if (closed) close()
            }
            drawPath(path, color, style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        when (symbol) {
            Symbol.Shield -> trace(listOf(
                point(.5f, .09f), point(.83f, .23f), point(.81f, .59f),
                point(.7f, .76f), point(.5f, .9f), point(.3f, .76f),
                point(.19f, .59f), point(.17f, .23f)
            ), closed = true)
            Symbol.Home -> trace(listOf(
                point(.13f, .46f), point(.5f, .14f), point(.87f, .46f), point(.79f, .46f),
                point(.79f, .84f), point(.57f, .84f), point(.57f, .63f), point(.43f, .63f),
                point(.43f, .84f), point(.21f, .84f), point(.21f, .46f)
            ), closed = true)
            Symbol.Pulse -> trace(listOf(
                point(.1f, .52f), point(.3f, .52f), point(.43f, .24f),
                point(.58f, .77f), point(.7f, .52f), point(.9f, .52f))
            )
            Symbol.Map -> {
                trace(listOf(point(.14f, .28f), point(.38f, .16f), point(.63f, .28f), point(.86f, .16f),
                    point(.86f, .73f), point(.63f, .86f), point(.38f, .73f), point(.14f, .86f)), closed = true)
                trace(listOf(point(.38f, .16f), point(.38f, .73f)))
                trace(listOf(point(.63f, .28f), point(.63f, .86f)))
            }
            Symbol.Profile -> {
                drawCircle(color, size.width * .16f, point(.5f, .3f), style = Stroke(1.8.dp.toPx()))
                trace(listOf(point(.2f, .84f), point(.25f, .66f), point(.38f, .57f), point(.62f, .57f),
                    point(.75f, .66f), point(.8f, .84f)))
            }
        }
    }
}
