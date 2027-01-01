package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.CompetitionCatalog
import com.example.data.model.WatchlistTeamRecord
import com.example.engine.AdaptiveCalibrationParams
import com.example.engine.AuditMetricsSummary
import com.example.engine.MissDiagnosis
import com.example.engine.SelfLearningEvaluationReport
import com.example.ui.EfisMainState
import com.example.ui.components.AttackDefenseScatterChart
import com.example.ui.components.CalibrationCurveChart
import com.example.ui.components.EmptyIntelligenceState
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassFilterChip
import com.example.ui.components.GlassPill
import com.example.ui.components.MetricTile
import com.example.ui.components.SectionHeader
import com.example.ui.components.SelfCalibrationAndMissesCard
import com.example.ui.theme.LocalEfisGlass
import java.util.Locale

@Composable
fun CompetitionsScreen(
    state: EfisMainState,
    onSelectCompetitionTable: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    val tableRows = state.standings[state.selectedCompetitionForTable].orEmpty()

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text("Competitions", style = MaterialTheme.typography.headlineLarge, color = glass.textPrimary)
                Text("${CompetitionCatalog.all.size} global, lower, African, intl & women's leagues", style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CompetitionCatalog.all.forEach { comp ->
                    GlassFilterChip(
                        label = "${comp.shortName} · ${comp.country}",
                        selected = state.selectedCompetitionForTable == comp.slug,
                        onClick = { onSelectCompetitionTable(comp.slug) }
                    )
                }
            }
        }
        item {
            val activeComp = CompetitionCatalog.bySlug(state.selectedCompetitionForTable)
            SectionHeader(
                title = activeComp?.name ?: "Standings",
                subtitle = "Live points table powering Elo & Bayesian priors"
            )
        }
        if (tableRows.isEmpty()) {
            item {
                EmptyIntelligenceState(
                    icon = Icons.Filled.EmojiEvents,
                    title = "Standings Unavailable",
                    message = "This competition either uses a knockout format or its standings endpoint did not return rows. EFIS will not synthesize fake tables."
                )
            }
        } else {
            item {
                GlassCard(padding = PaddingValues(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("#", style = MaterialTheme.typography.labelSmall, color = glass.textSubtle, modifier = Modifier.width(24.dp))
                        Text("CLUB", style = MaterialTheme.typography.labelSmall, color = glass.textSubtle, modifier = Modifier.weight(1f))
                        Text("P", style = MaterialTheme.typography.labelSmall, color = glass.textSubtle, modifier = Modifier.width(28.dp))
                        Text("GD", style = MaterialTheme.typography.labelSmall, color = glass.textSubtle, modifier = Modifier.width(34.dp))
                        Text("PTS", style = MaterialTheme.typography.labelSmall, color = glass.accent, modifier = Modifier.width(34.dp))
                    }
                    HorizontalDivider(color = glass.divider, modifier = Modifier.padding(vertical = 8.dp))
                    tableRows.forEachIndexed { idx, row ->
                        if (idx > 0) HorizontalDivider(color = glass.divider.copy(alpha = 0.4f), modifier = Modifier.padding(vertical = 6.dp))
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("${row.rank}", style = MaterialTheme.typography.labelMedium, color = glass.textSecondary, modifier = Modifier.width(24.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(row.teamName, style = MaterialTheme.typography.titleSmall, color = glass.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("Elo ${row.estimatedElo.toInt()} · PPG ${String.format(Locale.US, "%.2f", row.ppg)}", style = MaterialTheme.typography.labelSmall, color = glass.textSubtle)
                            }
                            Text("${row.played}", style = MaterialTheme.typography.labelMedium, color = glass.textSecondary, modifier = Modifier.width(28.dp))
                            Text(if (row.goalDifference >= 0) "+${row.goalDifference}" else "${row.goalDifference}", style = MaterialTheme.typography.labelMedium, color = glass.textSecondary, modifier = Modifier.width(34.dp))
                            Text("${row.points}", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = glass.accent, modifier = Modifier.width(34.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AnalyticsScreen(
    state: EfisMainState,
    auditSummary: AuditMetricsSummary,
    selfLearningReport: SelfLearningEvaluationReport,
    calibration: AdaptiveCalibrationParams = AdaptiveCalibrationParams.DEFAULT,
    missDiagnoses: List<MissDiagnosis> = emptyList(),
    onFeedback: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    val driftColor = when (selfLearningReport.driftStatus) {
        "STABLE" -> glass.live
        "DRIFT_DETECTED" -> MaterialTheme.colorScheme.error
        else -> glass.cyan
    }
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text("Performance Centre", style = MaterialTheme.typography.headlineLarge, color = glass.textPrimary)
                Text("Calibration, baselines, drift monitor & tactical clusters", style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
            }
        }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile("Brier Score", auditSummary.meanBrierScore?.let { String.format(Locale.US, "%.3f", it) } ?: "N/A", "Lower is better", glass.accent, Modifier.weight(1f))
                MetricTile("Log Loss", auditSummary.meanLogLoss?.let { String.format(Locale.US, "%.3f", it) } ?: "N/A", "Cross-entropy", glass.cyan, Modifier.weight(1f))
                MetricTile("ECE", auditSummary.expectedCalibrationError?.let { String.format(Locale.US, "%.3f", it) } ?: "N/A", "Calibration err", glass.live, Modifier.weight(1f))
            }
        }
        item {
            SelfCalibrationAndMissesCard(
                summary = auditSummary,
                report = selfLearningReport,
                calibration = calibration,
                missDiagnoses = missDiagnoses,
                onFeedback = onFeedback
            )
        }
        item {
            SectionHeader("Baseline Benchmark & Market Brier", "Self-learning evaluation vs simple references")
            Spacer(Modifier.height(6.dp))
            GlassCard(warmTint = true) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile(
                        "Uniform 3-Way",
                        String.format(Locale.US, "%.3f", selfLearningReport.uniformBaselineBrier),
                        selfLearningReport.brierSkillScoreVsUniform?.let { String.format(Locale.US, "BSS %+.2f", it) } ?: "No audits",
                        glass.textSecondary,
                        Modifier.weight(1f)
                    )
                    MetricTile(
                        "Naive Home",
                        selfLearningReport.naiveHomeBaselineBrier?.let { String.format(Locale.US, "%.3f", it) } ?: "—",
                        "45/27/28 prior",
                        glass.bronze,
                        warmTint = true,
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        "BTTS / O2.5",
                        selfLearningReport.marketBttsBrier?.let { String.format(Locale.US, "%.3f", it) } ?: "—",
                        "O2.5 ${selfLearningReport.marketOver25Brier?.let { String.format(Locale.US, "%.3f", it) } ?: "—"}",
                        glass.accent,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("ROLLING DRIFT MONITOR", style = MaterialTheme.typography.labelSmall, color = glass.bronze)
                    GlassPill(selfLearningReport.driftStatus.replace("_", " "), driftColor, driftColor.copy(alpha = 0.16f))
                }
                Spacer(Modifier.height(4.dp))
                Text(selfLearningReport.driftNote, style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
                Spacer(Modifier.height(4.dp))
                Text("Weakness check: ${selfLearningReport.recurringWeakness}", style = MaterialTheme.typography.bodySmall, color = glass.textPrimary)
                Spacer(Modifier.height(4.dp))
                Text(selfLearningReport.approvalGateStatus, style = MaterialTheme.typography.labelSmall, color = glass.textSubtle)
            }
        }
        if (selfLearningReport.competitionBreakdown.isNotEmpty()) {
            item {
                SectionHeader("Performance by Competition", "Verified immutable audit ledger rows only")
                Spacer(Modifier.height(6.dp))
                GlassCard(padding = PaddingValues(12.dp)) {
                    selfLearningReport.competitionBreakdown.forEachIndexed { idx, row ->
                        if (idx > 0) HorizontalDivider(color = glass.divider.copy(alpha = 0.45f), modifier = Modifier.padding(vertical = 6.dp))
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(row.competitionName, style = MaterialTheme.typography.titleSmall, color = glass.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("N=${row.totalAudited} · Hit ${(row.hitRate * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = glass.textSecondary)
                            }
                            Text(
                                String.format(Locale.US, "B %.3f · LL %.3f", row.meanBrier, row.meanLogLoss),
                                style = MaterialTheme.typography.labelSmall,
                                color = glass.cyan
                            )
                        }
                    }
                }
            }
        }
        item {
            SectionHeader("Reliability Calibration Curve", "Predicted confidence vs verified outcome rate")
            Spacer(Modifier.height(6.dp))
            if (auditSummary.reliabilityBins.isEmpty()) {
                EmptyIntelligenceState(
                    icon = Icons.Filled.Analytics,
                    title = "Awaiting Audited Predictions",
                    message = "Lock predictions prior to kickoff and settle final scores in Prediction History to populate real calibration curves."
                )
            } else {
                GlassCard {
                    CalibrationCurveChart(auditSummary.reliabilityBins)
                }
            }
        }
        if (state.teamClusters.isNotEmpty()) {
            item {
                SectionHeader("Engine B · Attack vs Defense Clusters", "Derived from real league standings (${state.teamClusters.size} clubs)")
                Spacer(Modifier.height(6.dp))
                GlassCard {
                    AttackDefenseScatterChart(state.teamClusters)
                }
            }
        }
        if (state.anomalies.isNotEmpty()) {
            item { SectionHeader("Z-Score Anomaly Signals", "|z| ≥ 1.9σ scoring outliers") }
            items(state.anomalies, key = { "${it.teamName}_${it.metric}" }) { a ->
                GlassCard(padding = PaddingValues(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${a.teamName} · ${a.competitionName}", style = MaterialTheme.typography.titleSmall, color = glass.textPrimary)
                            Text(a.explanation, style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
                        }
                        GlassPill(text = String.format(Locale.US, "%+.1fσ", a.zScore), color = glass.accent, softBg = glass.accentSoft)
                    }
                }
            }
        }
        item {
            SectionHeader("Engine B · ML Runtime Transparency", "Honest status of non-linear model modules")
            Spacer(Modifier.height(6.dp))
            GlassCard(warmTint = true) {
                Text("• Active on-device: Softmax Logistic Regression baseline, K-Means style clustering, Z-score anomaly detection.", style = MaterialTheme.typography.bodySmall, color = glass.live)
                Spacer(Modifier.height(4.dp))
                Text("• Requires server training pipeline: XGBoost, LightGBM, Random Forest, PyTorch Neural Nets & LSTM/GRU temporal models require ≥500 verified historical matches with full feature snapshots before honest deployment.", style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
            }
        }
    }
}

@Composable
fun TeamIntelligenceScreen(
    state: EfisMainState,
    watchlist: List<WatchlistTeamRecord>,
    onSearchChange: (String) -> Unit,
    onToggleWatch: (String, String, String, String, String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    val allTeams = state.standings.values.flatten()
        .distinctBy { "${it.competitionSlug}_${it.teamName}" }
        .filter { r ->
            val q = state.searchQuery.trim().lowercase()
            q.isEmpty() || r.teamName.lowercase().contains(q) || r.competitionName.lowercase().contains(q)
        }
        .sortedByDescending { it.estimatedElo }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text("Team Intelligence", style = MaterialTheme.typography.headlineLarge, color = glass.textPrimary)
                Text("Dynamic Elo ratings, attack/defense efficiency & watchlist", style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
            }
        }
        item { GlassSearchBar(query = state.searchQuery, onQueryChange = onSearchChange, placeholder = "Search clubs or leagues...") }

        if (watchlist.isNotEmpty()) {
            item { SectionHeader("Tracked Watchlist", "${watchlist.size} saved clubs") }
            items(watchlist, key = { it.id }) { w ->
                GlassCard(padding = PaddingValues(12.dp), accentRim = true) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(w.teamName, style = MaterialTheme.typography.titleSmall, color = glass.textPrimary)
                            Text(w.competitionName, style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
                        }
                        IconButton(onClick = { onToggleWatch(w.id, w.teamName, w.competitionId, w.competitionName, w.badgeUrl) }) {
                            Icon(Icons.Filled.Bookmark, contentDescription = "Remove from watchlist", tint = glass.accent)
                        }
                    }
                }
            }
        }

        item { SectionHeader("Global Elo Ranking (Synced Leagues)", "${allTeams.size} clubs ranked") }
        items(allTeams.take(40), key = { "${it.competitionSlug}_${it.teamId}_${it.teamName}" }) { team ->
            val watched = watchlist.any { it.teamName.equals(team.teamName, ignoreCase = true) }
            GlassCard(padding = PaddingValues(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(team.teamName, style = MaterialTheme.typography.titleSmall, color = glass.textPrimary)
                        Text(
                            "${team.competitionName} · GF/m ${String.format(Locale.US, "%.2f", team.gfPerMatch)} · GA/m ${String.format(Locale.US, "%.2f", team.gaPerMatch)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = glass.textSecondary
                        )
                    }
                    GlassPill(text = "Elo ${team.estimatedElo.toInt()}", color = glass.accent, softBg = glass.accentSoft)
                    IconButton(onClick = { onToggleWatch(team.teamId, team.teamName, team.competitionSlug, team.competitionName, team.logoUrl) }) {
                        Icon(
                            imageVector = if (watched) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                            contentDescription = "Toggle watchlist for ${team.teamName}",
                            tint = if (watched) glass.accent else glass.textSecondary
                        )
                    }
                }
            }
        }
    }
}
