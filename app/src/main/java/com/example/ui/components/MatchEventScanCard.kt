package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.EventFeedBadge
import com.example.engine.MatchEventScanSummary
import com.example.ui.theme.LocalEfisGlass
import java.util.Locale

@Composable
fun MatchEventScanCard(
    scan: MatchEventScanSummary,
    homeShort: String,
    awayShort: String,
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        elevation = GlassElevation.ELEVATED,
        padding = PaddingValues(15.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("ONE-GLANCE EVENT SCAN", style = MaterialTheme.typography.labelSmall, color = glass.textSubtle)
                Text(scan.gameScriptLabel, style = MaterialTheme.typography.titleMedium, color = glass.textPrimary)
            }
            GlassPill(
                text = scan.goalBandLabel,
                color = glass.accent,
                softBg = glass.accentSoft
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(scan.gameScriptNote, style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)

        Spacer(Modifier.height(12.dp))
        Text("TOTAL GOALS BANDS (DIXON-COLES)", style = MaterialTheme.typography.labelSmall, color = glass.textSubtle)
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            GoalBandPill("O0.5", scan.over05, Modifier.weight(1f))
            GoalBandPill("O1.5", scan.over15, Modifier.weight(1f))
            GoalBandPill("O2.5", scan.over25, Modifier.weight(1f))
            GoalBandPill("O3.5", scan.over35, Modifier.weight(1f))
            GoalBandPill("O4.5", scan.over45, Modifier.weight(1f))
        }

        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MiniScanStat("BTTS", pct(scan.btts), glass.live, Modifier.weight(1f))
            MiniScanStat("$homeShort CS", pct(scan.homeCleanSheet), glass.accent, Modifier.weight(1f))
            MiniScanStat("$awayShort CS", pct(scan.awayCleanSheet), glass.bronze, Modifier.weight(1f))
        }
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MiniScanStat("$homeShort Win-to-Nil", pct(scan.homeWinToNil), glass.accent, Modifier.weight(1f))
            MiniScanStat("$awayShort Win-to-Nil", pct(scan.awayWinToNil), glass.danger, Modifier.weight(1f))
        }

        Spacer(Modifier.height(12.dp))
        Text("FIRST-TO-SCORE PROFILE", style = MaterialTheme.typography.labelSmall, color = glass.textSubtle)
        Spacer(Modifier.height(5.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("$homeShort ${pct(scan.firstToScoreHome)}", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = glass.accent)
            Text("0–0 ${pct(scan.noGoalProb)}", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = glass.bronze)
            Text("$awayShort ${pct(scan.firstToScoreAway)}", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = glass.danger)
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(50)),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Box(Modifier.weight(scan.firstToScoreHome.toFloat().coerceAtLeast(0.02f)).height(8.dp).background(glass.accent))
            Box(Modifier.weight(scan.noGoalProb.toFloat().coerceAtLeast(0.02f)).height(8.dp).background(glass.bronze))
            Box(Modifier.weight(scan.firstToScoreAway.toFloat().coerceAtLeast(0.02f)).height(8.dp).background(glass.danger))
        }

        Spacer(Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("GOAL TIMING WINDOWS", style = MaterialTheme.typography.labelSmall, color = glass.textSubtle)
            Text("Empirical league share", style = MaterialTheme.typography.labelSmall, color = glass.bronze)
        }
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            scan.timingWindows.forEach { w ->
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(pct(w.goalChance), style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = glass.textPrimary)
                    Spacer(Modifier.height(3.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = if (glass.isDark) 0.06f else 0.35f)),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height((30f * w.goalChance.toFloat().coerceIn(0.08f, 1f)).dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (w.goalChance >= 0.50) glass.accent.copy(alpha = 0.72f)
                                    else glass.bronze.copy(alpha = 0.65f)
                                )
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(w.label, style = MaterialTheme.typography.labelSmall, color = glass.textSecondary)
                }
            }
        }

        HorizontalDivider(color = glass.divider, modifier = Modifier.padding(vertical = 12.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("DISCIPLINE, SET-PIECES & PROPS", style = MaterialTheme.typography.labelSmall, color = glass.textSubtle)
            Text("Analytical only", style = MaterialTheme.typography.labelSmall, color = glass.textSubtle)
        }
        Spacer(Modifier.height(8.dp))
        scan.eventMetrics.chunked(2).forEach { pair ->
            Row(modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { metric ->
                    val dotColor = when (metric.status) {
                        EventFeedBadge.VERIFIED_LIVE -> glass.live
                        EventFeedBadge.MODEL_DERIVED -> glass.accent
                        EventFeedBadge.NEEDS_EVENT_FEED -> glass.bronze
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (glass.isDark) Color.White.copy(alpha = 0.04f) else Color.White.copy(alpha = 0.55f))
                            .border(1.dp, glass.glassBorderMid, RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Box(Modifier.size(6.dp).clip(CircleShape).background(dotColor))
                            Text(
                                metric.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = glass.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            metric.displayValue,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (metric.status == EventFeedBadge.VERIFIED_LIVE) glass.textPrimary else glass.bronze,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            metric.note,
                            style = MaterialTheme.typography.labelSmall,
                            color = glass.textSubtle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            "• EFIS never invents cards, free kicks, corners, or red-card counts. Connect API-Football, Sportmonks, or StatsBomb via backend proxy for verified referee & historical event feeds.",
            style = MaterialTheme.typography.bodySmall,
            color = glass.textSubtle
        )
    }
}

@Composable
private fun GoalBandPill(label: String, prob: Double, modifier: Modifier = Modifier) {
    val glass = LocalEfisGlass.current
    val strong = prob >= 0.60
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (strong) glass.accentSoft else Color.White.copy(alpha = if (glass.isDark) 0.05f else 0.45f))
            .border(1.dp, if (strong) glass.accent.copy(alpha = 0.35f) else glass.glassBorderMid, RoundedCornerShape(12.dp))
            .padding(vertical = 7.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = glass.textSecondary)
        Text(
            pct(prob),
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = if (strong) glass.accent else glass.textPrimary,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun MiniScanStat(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    val glass = LocalEfisGlass.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (glass.isDark) Color.White.copy(alpha = 0.04f) else Color.White.copy(alpha = 0.55f))
            .border(1.dp, glass.glassBorderMid, RoundedCornerShape(10.dp))
            .padding(horizontal = 9.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = glass.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = color)
    }
}

private fun pct(v: Double): String = String.format(Locale.US, "%d%%", (v * 100).toInt())
