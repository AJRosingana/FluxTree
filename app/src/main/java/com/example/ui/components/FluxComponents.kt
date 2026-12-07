package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.FluxCurvePoint
import com.example.engine.PlanStage
import com.example.ui.theme.MonoFontFamily

@Composable
fun TacticalPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, contentColor.copy(alpha = 0.28f)),
        modifier = modifier
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun MetricStatTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.8f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Custom Compose Canvas plotting the Adaptive Dynamic Flux Cutoff curve (MB vs Free Space Ratio).
 * Uses DrawScope.size dynamically for responsive mobile/foldable/tablet rendering.
 */
@Composable
fun FluxCurveCanvas(
    points: List<FluxCurvePoint>,
    currentFreeRatio: Float,
    currentCodeMb: Float,
    currentMediaMb: Float,
    ceilingPercent: Int,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val error = MaterialTheme.colorScheme.error
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    val bgTop = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    val bgBottom = MaterialTheme.colorScheme.background

    Surface(
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        color = MaterialTheme.colorScheme.background,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(136.dp)
            ) {
                val w = size.width
                val h = size.height
                val padLeft = 10f
                val padRight = 10f
                val padTop = 12f
                val padBottom = 14f
                val chartW = (w - padLeft - padRight).coerceAtLeast(1f)
                val chartH = (h - padTop - padBottom).coerceAtLeast(1f)
                val maxMb = (points.maxOfOrNull { it.codeDocMb } ?: 180f).coerceAtLeast(60f)

                drawRect(
                    brush = Brush.verticalGradient(listOf(bgTop, bgBottom)),
                    size = size
                )

                // Draw danger zone (< (100 - ceilingPercent)% free space)
                val dangerFreeRatio = ((100 - ceilingPercent).coerceIn(5, 40) / 100f)
                drawRect(
                    color = error.copy(alpha = 0.10f),
                    topLeft = Offset(padLeft, padTop),
                    size = Size(chartW * dangerFreeRatio, chartH)
                )

                // Horizontal gridlines
                for (i in 0..3) {
                    val y = padTop + chartH * (i / 3f)
                    drawLine(
                        color = gridColor,
                        start = Offset(padLeft, y),
                        end = Offset(padLeft + chartW, y),
                        strokeWidth = 1.2f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                    )
                }

                if (points.size >= 2) {
                    val codePath = Path()
                    val codeFill = Path()
                    val mediaPath = Path()

                    points.forEachIndexed { idx, pt ->
                        val x = padLeft + pt.freeRatio.coerceIn(0f, 1f) * chartW
                        val yCode = padTop + chartH * (1f - (pt.codeDocMb / maxMb).coerceIn(0f, 1f))
                        val yMedia = padTop + chartH * (1f - (pt.mediaArchiveMb / maxMb).coerceIn(0f, 1f))
                        if (idx == 0) {
                            codePath.moveTo(x, yCode)
                            codeFill.moveTo(x, padTop + chartH)
                            codeFill.lineTo(x, yCode)
                            mediaPath.moveTo(x, yMedia)
                        } else {
                            codePath.lineTo(x, yCode)
                            codeFill.lineTo(x, yCode)
                            mediaPath.lineTo(x, yMedia)
                        }
                        if (idx == points.lastIndex) {
                            codeFill.lineTo(x, padTop + chartH)
                            codeFill.close()
                        }
                    }

                    drawPath(
                        path = codeFill,
                        brush = Brush.verticalGradient(
                            colors = listOf(primary.copy(alpha = 0.24f), Color.Transparent),
                            startY = padTop,
                            endY = padTop + chartH
                        )
                    )
                    drawPath(
                        path = codePath,
                        color = primary,
                        style = Stroke(width = 4.5f, cap = StrokeCap.Round)
                    )
                    drawPath(
                        path = mediaPath,
                        color = secondary,
                        style = Stroke(width = 3.5f, cap = StrokeCap.Round)
                    )

                    // Vertical crosshair at device's current free storage ratio
                    val curX = padLeft + currentFreeRatio.coerceIn(0f, 1f) * chartW
                    val curYCode = padTop + chartH * (1f - (currentCodeMb / maxMb).coerceIn(0f, 1f))
                    val curYMedia = padTop + chartH * (1f - (currentMediaMb / maxMb).coerceIn(0f, 1f))

                    drawLine(
                        color = Color.White.copy(alpha = 0.45f),
                        start = Offset(curX, padTop),
                        end = Offset(curX, padTop + chartH),
                        strokeWidth = 2f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
                    )
                    // Glow halo + dot for Code/Docs
                    drawCircle(color = primary.copy(alpha = 0.28f), radius = 14f, center = Offset(curX, curYCode))
                    drawCircle(color = primary, radius = 6.5f, center = Offset(curX, curYCode))
                    // Dot for Media/Archives
                    drawCircle(color = secondary.copy(alpha = 0.28f), radius = 12f, center = Offset(curX, curYMedia))
                    drawCircle(color = secondary, radius = 5.5f, center = Offset(curX, curYMedia))
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                LegendDot(color = primary, label = "Docs/Code: ${String.format("%.0f", currentCodeMb)} MB")
                LegendDot(color = secondary, label = "Media/Zip: ${String.format("%.0f", currentMediaMb)} MB")
                LegendDot(color = error, label = "Ceiling ${ceilingPercent}%")
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun PipelineGateStepper(
    currentStage: PlanStage,
    modifier: Modifier = Modifier
) {
    val stages = PlanStage.entries
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        stages.forEachIndexed { idx, stage ->
            val isCompleted = currentStage.stepIndex > stage.stepIndex
            val isActive = currentStage == stage
            val circleColor = when {
                isCompleted -> MaterialTheme.colorScheme.tertiary
                isActive -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.surfaceVariant
            }
            val textColor = when {
                isCompleted -> MaterialTheme.colorScheme.tertiary
                isActive -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(circleColor)
                ) {
                    if (isCompleted) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = "${stage.label} completed",
                            tint = MaterialTheme.colorScheme.onTertiary,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Text(
                            text = "${idx + 1}",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isActive) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stage.label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = if (isActive || isCompleted) FontWeight.Bold else FontWeight.Normal
                    ),
                    color = textColor,
                    maxLines = 1
                )
            }
        }
    }
}
