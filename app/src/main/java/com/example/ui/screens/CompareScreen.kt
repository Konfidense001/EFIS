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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.engine.IntelligenceEnhancements
import com.example.ui.EfisMainState
import com.example.ui.components.EmptyIntelligenceState
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassElevation
import com.example.ui.components.GlassFilterChip
import com.example.ui.components.GlassPill
import com.example.ui.components.ProbabilityTriBar
import com.example.ui.components.SectionHeader
import com.example.ui.theme.LocalEfisGlass
import java.util.Locale

@Composable
fun CompareTeamsScreen(
    state: EfisMainState,
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    val allTeams = remember(state.standings) {
        state.standings.values.flatten()
            .distinctBy { "${it.competitionSlug}_${it.teamName}" }
            .sortedByDescending { it.estimatedElo }
    }
    var homeKey by remember(allTeams) { mutableStateOf(allTeams.getOrNull(0)?.let { "${it.competitionSlug}_${it.teamName}" }) }
    var awayKey by remember(allTeams) { mutableStateOf(allTeams.getOrNull(1)?.let { "${it.competitionSlug}_${it.teamName}" }) }

    val homeRow = remember(allTeams, homeKey) {
        allTeams.firstOrNull { "${it.competitionSlug}_${it.teamName}" == homeKey } ?: allTeams.getOrNull(0)
    }
    val awayRow = remember(allTeams, awayKey) {
        allTeams.firstOrNull { "${it.competitionSlug}_${it.teamName}" == awayKey && it != homeRow }
            ?: allTeams.firstOrNull { it != homeRow }
    }
    val comparison = remember(homeRow, awayRow) {
        if (homeRow != null && awayRow != null) IntelligenceEnhancements.compareTeams(homeRow, awayRow) else null
    }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text("Team Compare", style = MaterialTheme.typography.headlineLarge, color = glass.textPrimary)
                Text("Side-by-side Dixon-Coles projection across loaded worldwide clubs", style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
            }
        }

        if (allTeams.size < 2) {
            item {
                EmptyIntelligenceState(
                    icon = Icons.Filled.CompareArrows,
                    title = "Standings Loading",
                    message = "Sync at least one league table with 2 or more clubs to unlock side-by-side team intelligence comparison."
                )
            }
        } else {
            item {
                GlassCard(warmTint = true, padding = PaddingValues(14.dp)) {
                    Text("HOME CLUB", style = MaterialTheme.typography.labelSmall, color = glass.accent)
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        allTeams.take(24).forEach { r ->
                            val key = "${r.competitionSlug}_${r.teamName}"
                            GlassFilterChip(
                                label = r.shortName,
                                selected = key == homeKey,
                                onClick = { homeKey = key }
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("AWAY CLUB", style = MaterialTheme.typography.labelSmall, color = glass.danger)
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        allTeams.take(24).forEach { r ->
                            val key = "${r.competitionSlug}_${r.teamName}"
                            GlassFilterChip(
                                label = r.shortName,
                                selected = key == awayKey,
                                onClick = { awayKey = key }
                            )
                        }
                    }
                }
            }

            if (comparison != null) {
                item {
                    GlassCard(elevation = GlassElevation.ELEVATED, accentRim = true, padding = PaddingValues(16.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(comparison.home.shortName, style = MaterialTheme.typography.titleLarge, color = glass.textPrimary)
                                Text(comparison.home.competitionName, style = MaterialTheme.typography.labelSmall, color = glass.textSubtle)
                                Spacer(Modifier.height(4.dp))
                                GlassPill(comparison.homeStyle, glass.accent, glass.accentSoft)
                            }
                            Text("VS", style = MaterialTheme.typography.titleMedium, color = glass.bronze)
                            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                                Text(comparison.away.shortName, style = MaterialTheme.typography.titleLarge, color = glass.textPrimary, textAlign = TextAlign.End)
                                Text(comparison.away.competitionName, style = MaterialTheme.typography.labelSmall, color = glass.textSubtle, textAlign = TextAlign.End)
                                Spacer(Modifier.height(4.dp))
                                GlassPill(comparison.awayStyle, glass.danger, glass.dangerSoft)
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        ProbabilityTriBar(
                            probs = comparison.projectedProbs,
                            homeLabel = comparison.home.shortName.take(4).uppercase(),
                            awayLabel = comparison.away.shortName.take(4).uppercase()
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(comparison.edgeSummary, style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            String.format(
                                Locale.US,
                                "Projected xG: %.2f – %.2f (modest home advantage included)",
                                comparison.expectedHomeGoals,
                                comparison.expectedAwayGoals
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = glass.bronze
                        )
                    }
                }

                item {
                    SectionHeader("Statistical Head-to-Head", "Verified season table metrics only")
                    Spacer(Modifier.height(6.dp))
                    GlassCard(padding = PaddingValues(14.dp)) {
                        CompareMetricRow("Dynamic Elo", "${comparison.home.estimatedElo.toInt()}", "${comparison.away.estimatedElo.toInt()}")
                        HorizontalDivider(color = glass.divider, modifier = Modifier.padding(vertical = 7.dp))
                        CompareMetricRow("Points / Match", fmt2(comparison.home.ppg), fmt2(comparison.away.ppg))
                        HorizontalDivider(color = glass.divider, modifier = Modifier.padding(vertical = 7.dp))
                        CompareMetricRow("Goals For / Match", fmt2(comparison.home.gfPerMatch), fmt2(comparison.away.gfPerMatch))
                        HorizontalDivider(color = glass.divider, modifier = Modifier.padding(vertical = 7.dp))
                        CompareMetricRow("Goals Against / Match", fmt2(comparison.home.gaPerMatch), fmt2(comparison.away.gaPerMatch))
                        HorizontalDivider(color = glass.divider, modifier = Modifier.padding(vertical = 7.dp))
                        CompareMetricRow("Goal Difference", "${comparison.home.goalDifference}", "${comparison.away.goalDifference}")
                        HorizontalDivider(color = glass.divider, modifier = Modifier.padding(vertical = 7.dp))
                        CompareMetricRow("Matches Played (N)", "${comparison.home.played}", "${comparison.away.played}")
                    }
                }
            }
        }
    }
}

@Composable
private fun CompareMetricRow(label: String, homeVal: String, awayVal: String) {
    val glass = LocalEfisGlass.current
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            homeVal,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = glass.accent,
            modifier = Modifier.weight(1f)
        )
        Text(label, style = MaterialTheme.typography.bodySmall, color = glass.textSecondary, textAlign = TextAlign.Center, modifier = Modifier.weight(1.4f))
        Text(
            awayVal,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = glass.danger,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}

private fun fmt2(v: Double): String = String.format(Locale.US, "%.2f", v)
