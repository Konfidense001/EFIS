package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import com.example.data.model.MatchFixture
import com.example.data.model.MatchTelemetryDetail
import com.example.data.model.StandingRow
import com.example.engine.AdaptiveCalibrationParams
import com.example.engine.FullMatchForecast
import com.example.engine.IntelligenceEnhancements
import com.example.engine.LiveDynamicForecast
import com.example.engine.MatchEventScanEngine
import com.example.engine.OutcomeProbs
import com.example.engine.PredictionPipeline
import com.example.ui.AiBriefingState
import com.example.ui.EfisMainState
import com.example.data.providers.MatchWeatherInfo
import com.example.ui.components.BeforeAfterLineupCard
import com.example.ui.components.ContextAndTacticalMatrixCard
import com.example.ui.components.EmptyIntelligenceState
import com.example.ui.components.ExportMatchPngButton
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassFilterChip
import com.example.ui.components.GlassPill
import com.example.ui.components.GlossaryChipsBar
import com.example.ui.components.GroundedAiAssistantCard
import com.example.ui.components.MatchEventScanCard
import com.example.ui.components.MatchWeatherAndEnrichmentCard
import com.example.ui.components.MetricTile
import com.example.ui.components.ProbabilityTriBar
import com.example.ui.components.ScoreMatrixHeatmap
import com.example.ui.components.SectionHeader
import com.example.ui.components.ShareBriefButton
import com.example.ui.components.SimpleAnalystToggle
import com.example.ui.components.SlipScannerBottomSheet
import com.example.ui.components.SlipScannerLaunchCard
import com.example.ui.components.VerdictAndDriversCard
import com.example.ui.components.WhatIfSimulatorCard
import com.example.ui.theme.LocalEfisGlass
import java.util.Locale

@Composable
fun PredictionsScreen(
    state: EfisMainState,
    calibration: AdaptiveCalibrationParams = AdaptiveCalibrationParams.DEFAULT,
    onSearchChange: (String) -> Unit,
    onFixtureClick: (MatchFixture) -> Unit,
    onRefresh: () -> Unit,
    onToggleAnalystMode: (Boolean) -> Unit = {},
    onFeedback: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    var filterMode by remember { mutableStateOf("ALL") } // ALL, READABLE, HIGH, GOALS, SKIP
    var showSlipScanner by remember { mutableStateOf(false) }

    val allPaired = remember(state.fixtures, state.forecasts) {
        state.fixtures.mapNotNull { fix ->
            state.forecasts[fix.id]?.let { fc ->
                Triple(fix, fc, IntelligenceEnhancements.buildVerdictSummary(fix, fc, null))
            }
        }
    }
    val highEdgeCount = remember(allPaired) {
        allPaired.count { (_, fc, verdict) -> !verdict.shouldSkip && (fc.confidenceTier == "HIGH" || fc.calibratedProbs.maxProb >= 0.52) }
    }
    val goalMarketCount = remember(allPaired) {
        allPaired.count { (_, fc, _) -> fc.over25Prob >= 0.55 || fc.bttsProb >= 0.55 }
    }
    val paired = remember(allPaired, state.searchQuery, filterMode, state.weatherByFixture, state.enrichmentSourceByFixture) {
        val q = state.searchQuery.trim().lowercase()
        allPaired.filter { (fix, fc, verdict) ->
            val matchQ = q.isEmpty() ||
                fix.homeTeam.name.lowercase().contains(q) ||
                fix.awayTeam.name.lowercase().contains(q) ||
                fix.competitionName.lowercase().contains(q)
            val matchMode = when (filterMode) {
                "READABLE" -> !verdict.shouldSkip && verdict.readabilityScore >= 58
                "HIGH" -> !verdict.shouldSkip && (fc.confidenceTier == "HIGH" || fc.calibratedProbs.maxProb >= 0.52)
                "GOALS" -> fc.over25Prob >= 0.55 || fc.bttsProb >= 0.55
                "LOW_UNC" -> fc.maxModelSpread < 0.12 && !fc.isPriorOnly
                "WEATHER" -> state.weatherByFixture[fix.id]?.let { it.tempoMultiplier < 0.99 } == true
                "ENRICHED" -> state.enrichmentSourceByFixture.containsKey(fix.id)
                "SKIP" -> verdict.shouldSkip
                else -> true
            }
            matchQ && matchMode
        }.sortedByDescending { if (filterMode == "READABLE") it.third.readabilityScore.toDouble() else it.second.calibratedProbs.maxProb }
    }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Predictions", style = MaterialTheme.typography.headlineLarge, color = glass.textPrimary)
                    Text(
                        if (state.isAnalystMode) "Analyst mode · MC ${state.monteCarloIterations} trials" else "Simple mode · clear verdicts & key risks",
                        style = MaterialTheme.typography.bodySmall,
                        color = glass.textSecondary
                    )
                }
                SimpleAnalystToggle(isAnalystMode = state.isAnalystMode, onToggle = onToggleAnalystMode)
            }
        }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile("Total", "${allPaired.size}", "Active models", glass.accent, modifier = Modifier.weight(1f))
                MetricTile("Strong Read", "$highEdgeCount", "Low variance", glass.live, modifier = Modifier.weight(1f))
                MetricTile("Goal Mkts", "$goalMarketCount", "O2.5 / BTTS ≥55%", glass.bronze, warmTint = true, modifier = Modifier.weight(1f))
            }
        }
        if (allPaired.size >= 2) {
            item {
                SlipScannerLaunchCard(
                    fixtureCount = allPaired.size,
                    onOpenScanner = { showSlipScanner = true }
                )
            }
        }
        item {
            GlassCard(warmTint = true, padding = PaddingValues(12.dp)) {
                GlassSearchBar(query = state.searchQuery, onQueryChange = onSearchChange)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GlassFilterChip("All", filterMode == "ALL", { filterMode = "ALL" })
                    GlassFilterChip("Best Read", filterMode == "READABLE", { filterMode = "READABLE" })
                    GlassFilterChip("High Edge", filterMode == "HIGH", { filterMode = "HIGH" })
                    GlassFilterChip("Low Uncertainty", filterMode == "LOW_UNC", { filterMode = "LOW_UNC" })
                    GlassFilterChip("Goal Markets", filterMode == "GOALS", { filterMode = "GOALS" })
                    GlassFilterChip("Weather Impact", filterMode == "WEATHER", { filterMode = "WEATHER" })
                    GlassFilterChip("Enriched API", filterMode == "ENRICHED", { filterMode = "ENRICHED" })
                    GlassFilterChip("Skip / Noisy", filterMode == "SKIP", { filterMode = "SKIP" })
                }
                Spacer(Modifier.height(6.dp))
                GlossaryChipsBar()
            }
        }

        if (paired.isEmpty()) {
            item {
                EmptyIntelligenceState(
                    icon = Icons.Filled.Insights,
                    title = "No Forecasts Match Filter",
                    message = "Sync additional regions or switch filter mode to inspect calibrated match predictions.",
                    actionLabel = "Refresh",
                    onAction = onRefresh
                )
            }
        } else {
            items(paired, key = { it.first.id }) { (fixture, fc, verdict) ->
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    FixtureIntelligenceCard(
                        fixture = fixture,
                        forecast = fc,
                        onClick = { onFixtureClick(fixture) }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            verdict.headline,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (verdict.shouldSkip) glass.danger else glass.textSecondary,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        GlassPill(
                            text = if (verdict.shouldSkip) "SKIP · ${verdict.readabilityScore}%" else "READ ${verdict.readabilityScore}%",
                            color = if (verdict.shouldSkip) glass.danger else if (verdict.readabilityScore >= 72) glass.live else glass.accent,
                            softBg = (if (verdict.shouldSkip) glass.danger else if (verdict.readabilityScore >= 72) glass.live else glass.accent).copy(alpha = 0.14f)
                        )
                    }
                }
            }
        }
    }

    if (showSlipScanner) {
        SlipScannerBottomSheet(
            fixtures = state.fixtures,
            forecasts = state.forecasts,
            weatherByFixture = state.weatherByFixture,
            calibration = calibration,
            onDismiss = { showSlipScanner = false },
            onFeedback = onFeedback
        )
    }
}

@Composable
fun MatchIntelligenceDetailScreen(
    fixture: MatchFixture,
    forecast: FullMatchForecast,
    telemetry: MatchTelemetryDetail?,
    allFixtures: List<MatchFixture> = emptyList(),
    homeRow: StandingRow? = null,
    awayRow: StandingRow? = null,
    preLineupProbs: OutcomeProbs? = null,
    isAnalystMode: Boolean = false,
    onToggleAnalystMode: (Boolean) -> Unit = {},
    isDetailLoading: Boolean,
    detailError: String?,
    liveForecast: LiveDynamicForecast?,
    aiState: AiBriefingState,
    weather: MatchWeatherInfo? = null,
    enrichmentSource: String? = null,
    onBack: () -> Unit,
    onGenerateAiBriefing: () -> Unit,
    onAskAiFollowUp: (String) -> Unit = {},
    onLockPrediction: () -> Unit,
    onRefreshLineupCheck: () -> Unit = {},
    onFeedback: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }
    val glass = LocalEfisGlass.current
    val marketBreakdown = remember(forecast) { PredictionPipeline.buildMarketBreakdown(forecast) }
    val pipelineStages = remember(fixture.id, forecast, telemetry) {
        PredictionPipeline.traceStages(fixture, forecast, telemetry)
    }
    val verdict = remember(fixture, forecast, telemetry) {
        IntelligenceEnhancements.buildVerdictSummary(fixture, forecast, telemetry)
    }
    val contextSignals = remember(fixture, allFixtures, homeRow, awayRow, telemetry) {
        IntelligenceEnhancements.buildContextSignals(fixture, allFixtures, homeRow, awayRow, telemetry)
    }
    val eventScan = remember(fixture, forecast, telemetry) {
        MatchEventScanEngine.buildScan(fixture, forecast, telemetry)
    }
    var showPipelineTrace by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header bar
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("detail_back_button")) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = glass.textPrimary
                    )
                }
                Text(
                    text = fixture.competitionName.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = glass.accent
                )
                GlassPill(
                    text = forecast.confidenceTier,
                    color = if (forecast.confidenceTier == "HIGH") glass.live else glass.accent,
                    softBg = if (forecast.confidenceTier == "HIGH") glass.liveSoft else glass.accentSoft
                )
            }
        }

        // 1. Match Overview Hero
        item {
            GlassCard(accentRim = true, elevated = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "1 · MATCH OVERVIEW",
                        style = MaterialTheme.typography.labelSmall,
                        color = glass.bronze
                    )
                    Text(
                        fixture.statusDetail,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (fixture.isLive) glass.live else glass.textSecondary
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(fixture.homeTeam.name, style = MaterialTheme.typography.headlineMedium, color = glass.textPrimary)
                        Text("Elo ${forecast.homeElo.toInt()} · N=${forecast.dataSampleHome}", style = MaterialTheme.typography.labelSmall, color = glass.textSecondary)
                    }
                    Text(
                        text = if (fixture.homeScore != null && fixture.awayScore != null) {
                            "${fixture.homeScore} – ${fixture.awayScore}"
                        } else "VS",
                        style = MaterialTheme.typography.headlineLarge,
                        color = if (fixture.isLive) glass.live else glass.accent,
                        modifier = Modifier.padding(horizontal = 10.dp)
                    )
                    Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                        Text(fixture.awayTeam.name, style = MaterialTheme.typography.headlineMedium, color = glass.textPrimary)
                        Text("Elo ${forecast.awayElo.toInt()} · N=${forecast.dataSampleAway}", style = MaterialTheme.typography.labelSmall, color = glass.textSecondary)
                    }
                }
                Spacer(Modifier.height(14.dp))
                ProbabilityTriBar(
                    probs = liveForecast?.probs ?: forecast.calibratedProbs,
                    homeLabel = fixture.homeTeam.abbreviation.take(4),
                    awayLabel = fixture.awayTeam.abbreviation.take(4)
                )
                Spacer(Modifier.height(8.dp))
                Text(forecast.confidenceReason, style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
                Spacer(Modifier.height(6.dp))
                Text(marketBreakdown.confidenceIntervalNote, style = MaterialTheme.typography.labelSmall, color = glass.cyan)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Source: ${fixture.dataSource}",
                        style = MaterialTheme.typography.labelSmall,
                        color = glass.textSubtle
                    )
                    GlassPill(
                        text = forecast.modelVersion,
                        color = glass.bronze,
                        softBg = glass.bronzeSoft
                    )
                }
            }
        }

        // 1B. Plain-English Verdict + Top 3 Drivers + 1 Risk
        item {
            VerdictAndDriversCard(verdict = verdict)
        }

        // 1B-ii. One-Glance Match Event Scan & Timing Breakdown
        item {
            MatchEventScanCard(
                scan = eventScan,
                homeShort = fixture.homeTeam.shortName,
                awayShort = fixture.awayTeam.shortName
            )
        }

        // 1C. On-Demand Lineup & Injury Impact Check
        item {
            BeforeAfterLineupCard(
                beforeProbs = preLineupProbs ?: forecast.calibratedProbs,
                afterProbs = forecast.calibratedProbs,
                lineupStatus = contextSignals.lineupStatus,
                isRefreshing = isDetailLoading,
                onRefreshCheck = onRefreshLineupCheck
            )
        }

        // Action Buttons: AI Briefing, Audit Lock & Share Brief
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onGenerateAiBriefing,
                    enabled = aiState !is AiBriefingState.Loading,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = glass.accent, contentColor = glass.onAccent),
                    modifier = Modifier.weight(1.2f).height(48.dp).testTag("ai_briefing_button")
                ) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("AI Brief", style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = onLockPrediction,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(0.9f).height(48.dp).testTag("lock_audit_button")
                ) {
                    Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(15.dp), tint = glass.cyan)
                    Spacer(Modifier.width(4.dp))
                    Text("Lock", style = MaterialTheme.typography.labelLarge, color = glass.cyan)
                }
                ExportMatchPngButton(
                    fixture = fixture,
                    forecast = forecast,
                    verdict = verdict,
                    eventScan = eventScan,
                    weather = weather,
                    onFeedback = onFeedback
                )
                ShareBriefButton(fixture = fixture, forecast = forecast, verdict = verdict)
            }
        }

        // Real-World Context: Open-Meteo Weather & Verified API Enrichment
        item {
            MatchWeatherAndEnrichmentCard(
                weather = weather,
                enrichmentSource = enrichmentSource,
                restHomeLabel = if (contextSignals.isCongestedFixture) "Congested run" else null,
                restAwayLabel = contextSignals.restNote.takeIf { it.isNotBlank() }
            )
        }

        // 1D. Simple/Analyst View Toggle + Tap-to-Explain Glossary
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Detail Depth", style = MaterialTheme.typography.titleSmall, color = glass.textPrimary)
                SimpleAnalystToggle(isAnalystMode = isAnalystMode, onToggle = onToggleAnalystMode)
            }
            Spacer(Modifier.height(6.dp))
            GlossaryChipsBar()
        }

        // 1E. Context & Style Matchup Matrix (Always visible — intuitive!)
        item {
            ContextAndTacticalMatrixCard(
                context = contextSignals,
                homeShort = fixture.homeTeam.shortName,
                awayShort = fixture.awayTeam.shortName
            )
        }

        // 1F. Interactive What-If Scenario Simulator
        item {
            WhatIfSimulatorCard(
                baseForecast = forecast,
                homeShort = fixture.homeTeam.shortName,
                awayShort = fixture.awayTeam.shortName
            )
        }

        // Grounded AI Briefing & Interactive Follow-Up Q&A
        item {
            GroundedAiAssistantCard(
                aiState = aiState,
                onAskFollowUp = onAskAiFollowUp
            )
        }

        // Engine F: Live Dynamic Update
        if (liveForecast != null) {
            item {
                SectionHeader("Engine F · Live In-Play Dynamics", liveForecast.momentumLabel)
                Spacer(Modifier.height(6.dp))
                GlassCard(accentRim = true) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricTile("Rem λ Home", fmt2(liveForecast.liveLambdaHome), "min ${liveForecast.minute}'", glass.accent, Modifier.weight(1f))
                        MetricTile("Rem μ Away", fmt2(liveForecast.liveLambdaAway), "${(liveForecast.remainingFraction * 100).toInt()}% left", glass.cyan, Modifier.weight(1f))
                        MetricTile("Live O2.5", "${(liveForecast.over25Prob * 100).toInt()}%", "BTTS ${(liveForecast.bttsProb * 100).toInt()}%", glass.live, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(10.dp))
                    liveForecast.factorsApplied.forEach { f ->
                        Text("• $f", style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
                    }
                }
            }
        }

        // 2. Statistical Analysis & Confidence KPIs
        item {
            SectionHeader("2 · Statistical Analysis & Confidence", "Expected goals, goal markets & model spread")
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile("Expected Goals", "${fmt2(forecast.expectedHomeGoals)}–${fmt2(forecast.expectedAwayGoals)}", "Dixon-Coles λ/μ", glass.accent, modifier = Modifier.weight(1f))
                MetricTile("BTTS / O2.5", "${(forecast.bttsProb * 100).toInt()}%", "O2.5 ${(forecast.over25Prob * 100).toInt()}%", glass.live, modifier = Modifier.weight(1f))
                MetricTile(
                    "Disagreement",
                    "${(forecast.maxModelSpread * 100).toInt()}%",
                    "JS ${String.format(Locale.US, "%.3f", forecast.disagreementJsDiv)}",
                    if (forecast.maxModelSpread >= 0.16) glass.danger else glass.bronze,
                    warmTint = true,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Engine A: Dixon-Coles Matrix Heatmap + Top Scorelines
        item {
            GlassCard {
                if (isAnalystMode) {
                    ScoreMatrixHeatmap(
                        matrix = forecast.scoreMatrix,
                        homeShort = fixture.homeTeam.abbreviation.take(3),
                        awayShort = fixture.awayTeam.abbreviation.take(3)
                    )
                    Spacer(Modifier.height(12.dp))
                }
                Text("TOP SCORELINES & MARKETS", style = MaterialTheme.typography.labelSmall, color = glass.textSubtle)
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    forecast.topScorelines.take(4).forEach { sl ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(glass.glassFillElevated)
                                .border(1.dp, glass.divider, RoundedCornerShape(10.dp))
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("${sl.homeGoals}–${sl.awayGoals}", style = MaterialTheme.typography.labelLarge, color = glass.textPrimary)
                                Text("${String.format(Locale.US, "%.1f", sl.probability * 100)}%", style = MaterialTheme.typography.labelSmall, color = glass.accent)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = String.format(
                        Locale.US,
                        "O1.5: %.1f%% · O3.5: %.1f%% · 1H (44%% share): H %.0f%% / D %.0f%% / A %.0f%%",
                        forecast.over15Prob * 100,
                        forecast.over35Prob * 100,
                        forecast.firstHalfProbs.home * 100,
                        forecast.firstHalfProbs.draw * 100,
                        forecast.firstHalfProbs.away * 100
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = glass.textSecondary
                )
                HorizontalDivider(color = glass.divider.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 10.dp))
                Text("DOUBLE CHANCE & TEAM GOALS", style = MaterialTheme.typography.labelSmall, color = glass.textSubtle)
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile(
                        "1X / 12 / X2",
                        "${(marketBreakdown.doubleChance1X * 100).toInt()}%",
                        "12 ${(marketBreakdown.doubleChance12 * 100).toInt()}% · X2 ${(marketBreakdown.doubleChanceX2 * 100).toInt()}%",
                        glass.accent,
                        Modifier.weight(1f)
                    )
                    MetricTile(
                        "${fixture.homeTeam.abbreviation.take(3)} Goals",
                        "O0.5 ${(marketBreakdown.homeOver05 * 100).toInt()}%",
                        "O1.5 ${(marketBreakdown.homeOver15 * 100).toInt()}%",
                        glass.cyan,
                        Modifier.weight(1f)
                    )
                    MetricTile(
                        "${fixture.awayTeam.abbreviation.take(3)} Goals",
                        "O0.5 ${(marketBreakdown.awayOver05 * 100).toInt()}%",
                        "O1.5 ${(marketBreakdown.awayOver15 * 100).toInt()}%",
                        glass.live,
                        Modifier.weight(1f)
                    )
                }
            }
        }

        // 3. Model Disagreement & Ensemble Breakdown (Analyst mode or tap toggle)
        if (isAnalystMode) {
            item {
                SectionHeader("3 · Model Disagreement & Ensemble", "Weighted logarithmic opinion pool (not flat average)")
                Spacer(Modifier.height(6.dp))
                GlassCard {
                forecast.modelContributions.forEachIndexed { idx, m ->
                    if (idx > 0) HorizontalDivider(color = glass.divider, modifier = Modifier.padding(vertical = 8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(m.modelName, style = MaterialTheme.typography.titleSmall, color = glass.textPrimary)
                                Text("[${m.status} · w=${fmt2(m.weight)}]", style = MaterialTheme.typography.labelSmall, color = glass.bronze)
                            }
                            Text(m.note, style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
                        }
                        Text(
                            text = "${(m.probs.home * 100).toInt()} / ${(m.probs.draw * 100).toInt()} / ${(m.probs.away * 100).toInt()}",
                            style = MaterialTheme.typography.labelMedium,
                            color = glass.accent
                        )
                    }
                }
                }
            }
        }

        // 4. Tactical Intelligence & Game Theory (Espresso Bronze Glass)
        item {
            SectionHeader("4 · Tactical Intelligence & Game Theory")
            Spacer(Modifier.height(6.dp))
            GlassCard(warmTint = true) {
                if (forecast.gameTheory.isAvailable) {
                    Text(
                        "${forecast.gameTheory.homeStrategyLabel} vs ${forecast.gameTheory.awayStrategyLabel}",
                        style = MaterialTheme.typography.titleSmall,
                        color = glass.bronze
                    )
                } else {
                    Text("Insufficient Tactical Data", style = MaterialTheme.typography.titleSmall, color = glass.textSubtle)
                }
                Spacer(Modifier.height(4.dp))
                Text(forecast.gameTheory.equilibriumNote, style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
                Spacer(Modifier.height(8.dp))
                Text("Home: ${forecast.tactical.homeEfficiencyNote}", style = MaterialTheme.typography.labelSmall, color = glass.accent)
                Text("Away: ${forecast.tactical.awayEfficiencyNote}", style = MaterialTheme.typography.labelSmall, color = glass.danger)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Unavailable on public tier: ${forecast.tactical.unavailableMetrics.joinToString(", ")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = glass.textSubtle
                )
            }
        }

        // 5. Team & Squad Intelligence
        item {
            SectionHeader("5 · Team & Squad Intelligence")
            Spacer(Modifier.height(6.dp))
            GlassCard {
                when {
                    isDetailLoading -> {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = glass.accent)
                            Text("Loading verified summary feed...", style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
                        }
                    }
                    !detailError.isNullOrBlank() -> {
                        Text(detailError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    telemetry != null -> {
                        Text(forecast.squad.summaryNote, style = MaterialTheme.typography.titleSmall, color = glass.textPrimary)
                        Spacer(Modifier.height(8.dp))
                        StatCompareRow("Possession", telemetry.homePossession?.let { "${it.toInt()}%" } ?: "—", telemetry.awayPossession?.let { "${it.toInt()}%" } ?: "—")
                        StatCompareRow("Shots", telemetry.homeShots?.toString() ?: "—", telemetry.awayShots?.toString() ?: "—")
                        StatCompareRow("On Target", telemetry.homeShotsOnTarget?.toString() ?: "—", telemetry.awayShotsOnTarget?.toString() ?: "—")
                        StatCompareRow("Corners", telemetry.homeCorners?.toString() ?: "—", telemetry.awayCorners?.toString() ?: "—")
                        StatCompareRow("Cards (Y/R)", "${telemetry.homeYellowCards ?: 0}/${telemetry.homeRedCards ?: 0}", "${telemetry.awayYellowCards ?: 0}/${telemetry.awayRedCards ?: 0}")
                        if (telemetry.injuries.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Text("VERIFIED INJURY / AVAILABILITY", style = MaterialTheme.typography.labelSmall, color = glass.accent)
                            telemetry.injuries.take(6).forEach { inj ->
                                Text("• ${inj.playerName} (${inj.teamName}) — ${inj.status}", style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
                            }
                        }
                        if (telemetry.events.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Text("KEY EVENTS", style = MaterialTheme.typography.labelSmall, color = glass.cyan)
                            telemetry.events.take(6).forEach { ev ->
                                Text("${ev.minuteDisplay} · ${ev.type} ${ev.playerName ?: ""}", style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        telemetry.missingNotices.forEach { n ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = glass.textSubtle, modifier = Modifier.size(13.dp))
                                Text(n, style = MaterialTheme.typography.bodySmall, color = glass.textSubtle)
                            }
                        }
                    }
                }
            }
        }

        // 6. 15-Stage Traceable Prediction Workflow (Espresso Bronze Glass)
        item {
            GlassCard(
                warmTint = true,
                onClick = { showPipelineTrace = !showPipelineTrace },
                padding = PaddingValues(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("15-Stage Prediction Pipeline Trace", style = MaterialTheme.typography.titleSmall, color = glass.textPrimary)
                        val doneCount = pipelineStages.count { it.status == "DONE" || it.status == "READY" }
                        Text("$doneCount/${pipelineStages.size} stages complete · Tap to ${if (showPipelineTrace) "collapse" else "inspect"}", style = MaterialTheme.typography.labelSmall, color = glass.textSecondary)
                    }
                    Icon(
                        imageVector = if (showPipelineTrace) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = "Toggle pipeline trace",
                        tint = glass.accent
                    )
                }
                AnimatedVisibility(visible = showPipelineTrace) {
                    Column(modifier = Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        pipelineStages.forEach { st ->
                            val stColor = when (st.status) {
                                "DONE" -> glass.live
                                "READY" -> glass.cyan
                                "PARTIAL" -> glass.warning
                                else -> glass.textSubtle
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text("${st.step}. ${st.name}", style = MaterialTheme.typography.labelMedium, color = glass.textPrimary)
                                    Text(st.detail, style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
                                }
                                GlassPill(st.status, stColor, stColor.copy(alpha = 0.14f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatCompareRow(label: String, home: String, away: String) {
    val glass = LocalEfisGlass.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(home, style = MaterialTheme.typography.labelMedium, color = glass.accent, modifier = Modifier.weight(1f))
        Text(label, style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
        Text(away, style = MaterialTheme.typography.labelMedium, color = glass.cyan, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
}

private fun fmt2(v: Double): String = String.format(Locale.US, "%.2f", v)
