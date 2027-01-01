package com.example.ui.components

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.engine.OutcomeProbs
import com.example.engine.ReliabilityBin
import com.example.engine.TeamCluster
import com.example.ui.theme.LocalEfisGlass
import java.util.Locale

@Composable
fun ProbabilityTriBar(
    probs: OutcomeProbs,
    homeLabel: String = "HOME",
    awayLabel: String = "AWAY",
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    val hWeight = probs.home.toFloat().coerceAtLeast(0.04f)
    val dWeight = probs.draw.toFloat().coerceAtLeast(0.04f)
    val aWeight = probs.away.toFloat().coerceAtLeast(0.04f)

    val homeColor = glass.accent
    val drawColor = glass.bronze
    val awayColor = glass.danger
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(RoundedCornerShape(50)),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Box(Modifier.weight(hWeight).height(7.dp).background(homeColor))
            Box(Modifier.weight(dWeight).height(7.dp).background(drawColor))
            Box(Modifier.weight(aWeight).height(7.dp).background(awayColor))
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "$homeLabel ${pct(probs.home)}",
                style = MaterialTheme.typography.labelSmall,
                color = homeColor
            )
            Text(
                text = "DRAW ${pct(probs.draw)}",
                style = MaterialTheme.typography.labelSmall,
                color = drawColor
            )
            Text(
                text = "$awayLabel ${pct(probs.away)}",
                style = MaterialTheme.typography.labelSmall,
                color = awayColor
            )
        }
    }
}

@Composable
fun ScoreMatrixHeatmap(
    matrix: Array<DoubleArray>,
    homeShort: String,
    awayShort: String,
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    var maxCell = 0.01
    for (h in 0..4) for (a in 0..4) if (matrix[h][a] > maxCell) maxCell = matrix[h][a]

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "DIXON-COLES SCORELINE PROBABILITY MATRIX ($homeShort ROWS × $awayShort COLS)",
            style = MaterialTheme.typography.labelSmall,
            color = glass.textSubtle
        )
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.size(28.dp))
            for (a in 0..4) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text("$a", style = MaterialTheme.typography.labelSmall, color = glass.textSecondary)
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        for (h in 0..4) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                    Text("$h", style = MaterialTheme.typography.labelSmall, color = glass.textSecondary)
                }
                for (a in 0..4) {
                    val v = matrix[h][a]
                    val intensity = (v / maxCell).toFloat().coerceIn(0.06f, 1f)
                    val bgColor = glass.accent.copy(alpha = 0.08f + intensity * 0.72f)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(bgColor),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = String.format(Locale.US, "%.1f", v * 100),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (intensity > 0.65f) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (intensity > 0.56f && glass.isDark) glass.onAccent else glass.textPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CalibrationCurveChart(
    bins: List<ReliabilityBin>,
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    if (bins.isEmpty()) return

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(170.dp)
            .padding(8.dp)
    ) {
        val w = size.width
        val h = size.height
        // Grid lines
        for (i in 0..4) {
            val y = h * (i / 4f)
            drawLine(glass.divider, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
        }
        // Perfect calibration diagonal
        drawLine(
            color = glass.textSubtle.copy(alpha = 0.45f),
            start = Offset(0f, h),
            end = Offset(w, 0f),
            strokeWidth = 2f
        )
        // Actual curve
        val sorted = bins.sortedBy { it.avgPredicted }
        if (sorted.size >= 2) {
            val path = Path()
            sorted.forEachIndexed { idx, b ->
                val x = (b.avgPredicted.toFloat().coerceIn(0f, 1f)) * w
                val y = h - (b.actualHitRate.toFloat().coerceIn(0f, 1f)) * h
                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, color = glass.accent, style = Stroke(width = 4f, cap = StrokeCap.Round))
        }
        sorted.forEach { b ->
            val x = (b.avgPredicted.toFloat().coerceIn(0f, 1f)) * w
            val y = h - (b.actualHitRate.toFloat().coerceIn(0f, 1f)) * h
            drawCircle(glass.accentSoft, radius = 14f, center = Offset(x, y))
            drawCircle(glass.accent, radius = 6f, center = Offset(x, y))
        }
    }
}

@Composable
fun AttackDefenseScatterChart(
    clusters: List<TeamCluster>,
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    if (clusters.isEmpty()) return

    val maxAtk = (clusters.maxOf { it.attackPerMatch }.coerceAtLeast(1.5)).toFloat() * 1.15f
    val maxDef = (clusters.maxOf { it.concededPerMatch }.coerceAtLeast(1.5)).toFloat() * 1.15f
    val avgAtk = clusters.map { it.attackPerMatch }.average().toFloat()
    val avgDef = clusters.map { it.concededPerMatch }.average().toFloat()

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .padding(8.dp)
        ) {
            val w = size.width
            val h = size.height
            val cx = (avgAtk / maxAtk) * w
            val cy = (avgDef / maxDef) * h

            drawRect(glass.divider, Offset.Zero, Size(w, h), style = Stroke(width = 1.5f))
            drawLine(glass.textSubtle.copy(alpha = 0.45f), Offset(cx, 0f), Offset(cx, h), strokeWidth = 1.5f)
            drawLine(glass.textSubtle.copy(alpha = 0.45f), Offset(0f, cy), Offset(w, cy), strokeWidth = 1.5f)

            clusters.forEach { c ->
                val x = ((c.attackPerMatch.toFloat() / maxAtk).coerceIn(0.03f, 0.97f)) * w
                val y = ((c.concededPerMatch.toFloat() / maxDef).coerceIn(0.03f, 0.97f)) * h
                val dotColor = when (c.clusterLabel) {
                    "Dominant" -> glass.live
                    "Open Attack" -> glass.accent
                    "Compact" -> glass.bronze
                    else -> glass.danger
                }
                drawCircle(dotColor.copy(alpha = 0.25f), radius = 12f, center = Offset(x, y))
                drawCircle(dotColor, radius = 5.5f, center = Offset(x, y))
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Attack GF/m →", style = MaterialTheme.typography.labelSmall, color = glass.textSubtle)
            Text("Lower GA/m = Stronger Defense (top)", style = MaterialTheme.typography.labelSmall, color = glass.textSubtle)
        }
    }
}

private fun pct(v: Double): String = String.format(Locale.US, "%.1f%%", v * 100.0)
