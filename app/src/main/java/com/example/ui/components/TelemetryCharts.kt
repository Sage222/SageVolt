package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.domain.model.BatteryHistoryPoint
import com.example.ui.theme.LocalTelemetryAccents
import com.example.ui.theme.TelemetryMonoStyle
import com.example.ui.util.TelemetryFormatters
import kotlin.math.roundToInt

/**
 * Radial precision instrument arc gauge for Battery % or RAM %.
 */
@Composable
fun TelemetryRadialGauge(
    progress: Float,
    primaryValue: String,
    subtitle: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 116.dp
) {
    val trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val clamped = progress.coerceIn(0f, 1f)

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val strokePx = 10.dp.toPx()
            val inset = strokePx / 2f + 2.dp.toPx()
            val arcSize = Size(this.size.width - inset * 2f, this.size.height - inset * 2f)
            val topLeft = Offset(inset, inset)

            // Track
            drawArc(
                color = trackColor,
                startAngle = 140f,
                sweepAngle = 260f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )

            // Active luminous sweep
            drawArc(
                brush = Brush.sweepGradient(
                    colors = listOf(accentColor.copy(alpha = 0.65f), accentColor, accentColor)
                ),
                startAngle = 140f,
                sweepAngle = 260f * clamped,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = primaryValue,
                style = MaterialTheme.typography.headlineSmall.merge(TelemetryMonoStyle),
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Interactive multi-layer Canvas chart for dumpsys batterystats history:
 * - Smooth battery % discharge curve with vertical gradient fill
 * - Bottom ribbon bands for Screen-On (amber), Wakelock-Held (coral), Charging (emerald), Deep Doze (violet)
 * - Touch & drag scrubbing to inspect exact timestamp, battery %, voltage, temperature, and wake state
 */
@Composable
fun BatteryHistoryCurveChart(
    points: List<BatteryHistoryPoint>,
    useFahrenheit: Boolean,
    modifier: Modifier = Modifier
) {
    val accents = LocalTelemetryAccents.current
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    var selectedIdx by remember(points) { mutableIntStateOf(-1) }

    if (points.size < 2) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(140.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLowest),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Not enough battery history events recorded yet since last charge.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp)
            )
        }
        return
    }

    val activePoint = selectedIdx.takeIf { it in points.indices }?.let { points[it] } ?: points.last()

    Column(modifier = modifier.fillMaxWidth()) {
        // Scrub readout strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${activePoint.batteryPct}%",
                    style = MaterialTheme.typography.titleMedium.merge(TelemetryMonoStyle),
                    color = accents.emerald,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "+${TelemetryFormatters.formatCompactDuration(activePoint.relativeTimeMs)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                activePoint.voltageMv?.let { mv ->
                    Text(
                        text = "${mv}mV",
                        style = MaterialTheme.typography.labelMedium,
                        color = accents.cyan
                    )
                }
                activePoint.tempDeciC?.let { deci ->
                    Text(
                        text = TelemetryFormatters.formatTemperature(deci / 10f, useFahrenheit),
                        style = MaterialTheme.typography.labelMedium,
                        color = accents.amber
                    )
                }
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .border(1.dp, accents.cardBorder.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                .pointerInput(points) {
                    detectTapGestures { offset ->
                        val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        selectedIdx = (frac * (points.lastIndex)).roundToInt()
                    }
                }
                .pointerInput(points) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, _ ->
                            val frac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            selectedIdx = (frac * (points.lastIndex)).roundToInt()
                        }
                    )
                }
                .padding(horizontal = 10.dp, vertical = 12.dp)
        ) {
            val chartHeight = size.height - 22.dp.toPx()
            val width = size.width
            val stepX = width / (points.size - 1).coerceAtLeast(1)

            // Horizontal dashed gridlines at 25%, 50%, 75%, 100%
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
            for (level in listOf(0, 25, 50, 75, 100)) {
                val y = chartHeight * (1f - level / 100f)
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(width, y),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = if (level == 0 || level == 100) null else dashEffect
                )
            }

            // Build curve + fill path
            val linePath = Path()
            val fillPath = Path()
            points.forEachIndexed { idx, pt ->
                val x = idx * stepX
                val y = chartHeight * (1f - pt.batteryPct / 100f)
                if (idx == 0) {
                    linePath.moveTo(x, y)
                    fillPath.moveTo(x, chartHeight)
                    fillPath.lineTo(x, y)
                } else {
                    linePath.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
            }
            fillPath.lineTo(width, chartHeight)
            fillPath.close()

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        accents.emerald.copy(alpha = 0.28f),
                        accents.emerald.copy(alpha = 0.02f)
                    ),
                    startY = 0f,
                    endY = chartHeight
                )
            )
            drawPath(
                path = linePath,
                color = accents.emerald,
                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // State ribbons below the curve (Screen On, Wakelock, Charging/Doze)
            val bandTop = chartHeight + 6.dp.toPx()
            val bandHeight = 4.dp.toPx()
            val segW = (stepX + 1f).coerceAtLeast(2f)
            points.forEachIndexed { idx, pt ->
                val x = idx * stepX
                if (pt.screenOn) {
                    drawRect(
                        color = accents.amber,
                        topLeft = Offset(x, bandTop),
                        size = Size(segW, bandHeight)
                    )
                }
                if (pt.wakeLockHeld && !pt.screenOn) {
                    drawRect(
                        color = accents.coral,
                        topLeft = Offset(x, bandTop + 6.dp.toPx()),
                        size = Size(segW, bandHeight)
                    )
                } else if (pt.dozeActive) {
                    drawRect(
                        color = accents.violet,
                        topLeft = Offset(x, bandTop + 6.dp.toPx()),
                        size = Size(segW, bandHeight)
                    )
                }
                if (pt.charging) {
                    drawRect(
                        color = accents.cyan,
                        topLeft = Offset(x, bandTop + 12.dp.toPx()),
                        size = Size(segW, 3.dp.toPx())
                    )
                }
            }

            // Active scrub vertical indicator
            val hiIdx = if (selectedIdx in points.indices) selectedIdx else points.lastIndex
            val hiX = hiIdx * stepX
            val hiY = chartHeight * (1f - points[hiIdx].batteryPct / 100f)
            drawLine(
                color = accents.cyan.copy(alpha = 0.7f),
                start = Offset(hiX, 0f),
                end = Offset(hiX, chartHeight),
                strokeWidth = 1.2.dp.toPx()
            )
            drawCircle(
                color = accents.cyan,
                radius = 4.5.dp.toPx(),
                center = Offset(hiX, hiY)
            )
        }

        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ChartLegendDot("Battery %", accents.emerald)
            ChartLegendDot("Screen On", accents.amber)
            ChartLegendDot("Wakelock", accents.coral)
            ChartLegendDot("Doze", accents.violet)
        }
    }
}

/**
 * Real-time line sparkline chart used on Overview for live Room telemetry history
 * (Instantaneous Power / Current Draw, RAM Usage %, and Battery Temperature).
 */
@Composable
fun LiveSeriesSparklineChart(
    values: List<Float>,
    accentColor: Color,
    unitLabel: String,
    minFloor: Float? = null,
    maxCeil: Float? = null,
    modifier: Modifier = Modifier
) {
    val accents = LocalTelemetryAccents.current
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)

    if (values.size < 2) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(110.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLowest),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Recording live telemetry samples…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    val rawMin = values.minOrNull() ?: 0f
    val rawMax = values.maxOrNull() ?: 1f
    val minVal = minFloor ?: (rawMin - ((rawMax - rawMin).coerceAtLeast(1f) * 0.12f))
    val maxVal = maxCeil ?: (rawMax + ((rawMax - rawMin).coerceAtLeast(1f) * 0.12f))
    val span = (maxVal - minVal).coerceAtLeast(0.01f)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Min ${String.format("%.1f", rawMin)}$unitLabel",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Now ${String.format("%.1f", values.last())}$unitLabel",
                style = MaterialTheme.typography.labelMedium,
                color = accentColor,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Max ${String.format("%.1f", rawMax)}$unitLabel",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(6.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(104.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .border(1.dp, accents.cardBorder.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                .padding(horizontal = 8.dp, vertical = 10.dp)
        ) {
            val w = size.width
            val h = size.height
            val stepX = w / (values.size - 1).coerceAtLeast(1)

            // Midline grid
            drawLine(
                color = gridColor,
                start = Offset(0f, h / 2f),
                end = Offset(w, h / 2f),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
            )

            val strokePath = Path()
            val areaPath = Path()
            values.forEachIndexed { idx, v ->
                val x = idx * stepX
                val norm = ((v - minVal) / span).coerceIn(0f, 1f)
                val y = h * (1f - norm)
                if (idx == 0) {
                    strokePath.moveTo(x, y)
                    areaPath.moveTo(x, h)
                    areaPath.lineTo(x, y)
                } else {
                    strokePath.lineTo(x, y)
                    areaPath.lineTo(x, y)
                }
            }
            areaPath.lineTo(w, h)
            areaPath.close()

            drawPath(
                path = areaPath,
                brush = Brush.verticalGradient(
                    colors = listOf(accentColor.copy(alpha = 0.28f), Color.Transparent),
                    startY = 0f,
                    endY = h
                )
            )
            drawPath(
                path = strokePath,
                color = accentColor,
                style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // Terminal live pulse dot
            val lastNorm = ((values.last() - minVal) / span).coerceIn(0f, 1f)
            drawCircle(
                color = accentColor.copy(alpha = 0.25f),
                radius = 7.dp.toPx(),
                center = Offset(w, h * (1f - lastNorm))
            )
            drawCircle(
                color = accentColor,
                radius = 3.5.dp.toPx(),
                center = Offset(w, h * (1f - lastNorm))
            )
        }
    }
}

data class BarSegment(
    val label: String,
    val value: Float,
    val formattedValue: String,
    val color: Color
)

/**
 * Multi-segment proportional horizontal bar with crisp mono legend
 * (used for RAM Composition, Power States Screen/Awake/Deep Sleep/Doze, and App Deep Memory Categories).
 */
@Composable
fun SegmentedDistributionBar(
    segments: List<BarSegment>,
    modifier: Modifier = Modifier,
    barHeight: Dp = 14.dp
) {
    val nonZero = segments.filter { it.value > 0f }
    val total = nonZero.sumOf { it.value.toDouble() }.toFloat().coerceAtLeast(0.001f)
    val trackBg = MaterialTheme.colorScheme.surfaceContainerHigh

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeight)
                .clip(RoundedCornerShape(barHeight / 2))
                .background(trackBg),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            nonZero.forEach { seg ->
                val weight = (seg.value / total).coerceAtLeast(0.015f)
                Box(
                    modifier = Modifier
                        .weight(weight)
                        .height(barHeight)
                        .background(seg.color)
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            segments.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    pair.forEach { seg ->
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(seg.color)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = seg.label,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                                maxLines = 1
                            )
                            Text(
                                text = seg.formattedValue,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(end = 10.dp)
                            )
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
fun ChartLegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
