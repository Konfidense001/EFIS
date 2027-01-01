package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.data.model.CompetitionRegion
import com.example.data.model.MatchFixture
import com.example.engine.OutcomeProbs
import com.example.ui.EfisMainState
import com.example.ui.components.EmptyIntelligenceState
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassElevation
import com.example.ui.components.GlassFilterChip
import com.example.ui.components.GlassPill
import com.example.ui.components.MetricTile
import com.example.ui.theme.LocalEfisGlass
import kotlinx.coroutines.delay

@Composable
fun FixturesScreen(
    state: EfisMainState,
    onSearchChange: (String) -> Unit,
    onSelectRegion: (CompetitionRegion) -> Unit,
    onSelectDateOffset: (Int) -> Unit,
    onRefresh: () -> Unit,
    onFixtureClick: (MatchFixture) -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    var selectedLeagueSlug by remember { mutableStateOf<String?>(null) }

    val availableLeagues = remember(state.fixtures) {
        state.fixtures
            .map { it.competitionSlug to it.competitionName }
            .distinctBy { it.first }
            .sortedBy { it.second }
    }

    val filtered = remember(state.fixtures, state.searchQuery, state.selectedRegion, selectedLeagueSlug) {
        val q = state.searchQuery.trim().lowercase()
        state.fixtures.filter { f ->
            val matchRegion = state.selectedRegion == CompetitionRegion.ALL || f.competitionRegion == state.selectedRegion
            val matchLeague = selectedLeagueSlug == null || f.competitionSlug == selectedLeagueSlug
            val matchQuery = q.isEmpty() ||
                f.homeTeam.name.lowercase().contains(q) ||
                f.awayTeam.name.lowercase().contains(q) ||
                f.competitionName.lowercase().contains(q)
            matchRegion && matchLeague && matchQuery
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Fixtures", style = MaterialTheme.typography.headlineLarge, color = glass.textPrimary)
                    Text(
                        "Worldwide verified schedule · ${filtered.size} matches",
                        style = MaterialTheme.typography.bodySmall,
                        color = glass.textSecondary
                    )
                }
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh fixtures", tint = glass.accent)
                }
            }
        }
        item {
            GlassCard(elevation = GlassElevation.SURFACE, warmTint = true, padding = PaddingValues(12.dp)) {
                GlassSearchBar(query = state.searchQuery, onQueryChange = onSearchChange)
                Spacer(Modifier.height(8.dp))
                DateOffsetRow(selectedOffset = state.selectedDateOffsetDays, onSelect = onSelectDateOffset)
                Spacer(Modifier.height(4.dp))
                RegionFilterRow(selected = state.selectedRegion, onSelect = {
                    selectedLeagueSlug = null
                    onSelectRegion(it)
                })
                if (availableLeagues.size > 1) {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassFilterChip(
                            label = "All Leagues",
                            selected = selectedLeagueSlug == null,
                            onClick = { selectedLeagueSlug = null }
                        )
                        availableLeagues.forEach { (slug, name) ->
                            GlassFilterChip(
                                label = name.take(16),
                                selected = selectedLeagueSlug == slug,
                                onClick = { selectedLeagueSlug = slug }
                            )
                        }
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                EmptyIntelligenceState(
                    icon = Icons.Filled.CalendarMonth,
                    title = if (state.isSyncing) "Syncing Worldwide Feeds..." else "No Fixtures Available",
                    message = if (state.isSyncing) {
                        "Fetching real scoreboards across selected regions."
                    } else {
                        "No verified matches matched your date or filter selection. Switch date, league, or retry sync."
                    },
                    actionLabel = if (state.isSyncing) null else "Retry Sync",
                    onAction = if (state.isSyncing) null else onRefresh
                )
            }
        } else {
            items(filtered, key = { it.id }) { fixture ->
                FixtureIntelligenceCard(
                    fixture = fixture,
                    forecast = state.forecasts[fixture.id],
                    onClick = { onFixtureClick(fixture) }
                )
            }
        }
    }
}

@Composable
fun LiveCentreScreen(
    state: EfisMainState,
    onRefresh: () -> Unit,
    onPollLive: () -> Unit,
    onFixtureClick: (MatchFixture) -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    val liveMatches = remember(state.fixtures) { state.fixtures.filter { it.isLive } }
    val healthyFeeds = state.feedHealth.count { it.isHealthy }
    val totalFeeds = state.feedHealth.size

    LaunchedEffect(state.budgetTurboMode) {
        if (!state.budgetTurboMode) {
            while (true) {
                delay(45_000L)
                onPollLive()
            }
        }
    }

    val isStale = state.liveConnectionStatus == "DELAYED" || state.liveConnectionStatus == "OFFLINE"
    val statusColor = when (state.liveConnectionStatus) {
        "CONNECTED" -> glass.live
        "POLLING" -> glass.accent
        "DELAYED" -> glass.warning
        else -> glass.danger
    }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Live Centre", style = MaterialTheme.typography.headlineLarge, color = glass.textPrimary)
                        GlassPill(
                            text = "${liveMatches.size} LIVE",
                            color = glass.live,
                            softBg = glass.liveSoft,
                            dotColor = glass.live
                        )
                        if (state.budgetTurboMode) {
                            GlassPill(
                                text = "TURBO",
                                color = glass.bronze,
                                softBg = glass.bronzeSoft
                            )
                        }
                    }
                    Text(
                        if (state.budgetTurboMode) {
                            "Turbo Mode active · manual live polling to save battery & data"
                        } else {
                            "Engine F real-time remaining-time probability terminal"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = glass.textSecondary
                    )
                }
                IconButton(onClick = onPollLive) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Reconnect and poll live matches", tint = glass.live)
                }
            }
        }

        // Live Terminal Health & Freshness Bar
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricTile(
                    label = "Feed Status",
                    value = state.liveConnectionStatus,
                    caption = if (isStale) "Data may be stale" else "Fresh UTC stream",
                    accent = statusColor,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "Feed Health",
                    value = if (totalFeeds > 0) "$healthyFeeds/$totalFeeds" else "—",
                    caption = "${liveMatches.size} active matches",
                    accent = if (totalFeeds > 0 && healthyFeeds == totalFeeds) glass.live else glass.bronze,
                    warmTint = true,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            GlassCard(
                elevation = GlassElevation.ELEVATED,
                accentRim = !isStale,
                warmTint = isStale,
                padding = PaddingValues(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isStale) "STALE / FALLBACK NOTICE" else "REAL-TIME POLLING PROTOCOL",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isStale) glass.danger else glass.accent
                    )
                    GlassPill(
                        text = if (isStale) "STALE" else "FRESH",
                        color = if (isStale) glass.danger else glass.live,
                        softBg = if (isStale) glass.dangerSoft else glass.liveSoft,
                        dotColor = if (isStale) glass.danger else glass.live
                    )
                }
                Spacer(Modifier.height(5.dp))
                Text(
                    "HTTP polling every 45s while Live Centre is open. Last verified UTC poll: ${state.liveLastPollUtc ?: "Pending"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = glass.textSecondary
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    "Tap any live match to inspect real shots, possession, corners, red cards, substitutions & key events.",
                    style = MaterialTheme.typography.labelSmall,
                    color = glass.bronze
                )
            }
        }

        if (liveMatches.isEmpty()) {
            item {
                EmptyIntelligenceState(
                    icon = Icons.Filled.Radar,
                    title = "No Matches Currently In-Play",
                    message = "Across the active worldwide feeds, no verified live matches are underway right now. EFIS never simulates live scores.",
                    actionLabel = "Poll Live Feeds",
                    onAction = onRefresh
                )
            }
        } else {
            items(liveMatches, key = { it.id }) { fixture ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FixtureIntelligenceCard(
                        fixture = fixture,
                        forecast = state.forecasts[fixture.id],
                        onClick = { onFixtureClick(fixture) }
                    )
                    val history = state.liveProbHistory[fixture.id].orEmpty()
                    GlassCard(elevation = GlassElevation.SURFACE, warmTint = true, padding = PaddingValues(13.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("LIVE PROBABILITY TIMELINE", style = MaterialTheme.typography.labelSmall, color = glass.bronze)
                            Text("${history.size} verified polls", style = MaterialTheme.typography.labelSmall, color = glass.accent)
                        }
                        Spacer(Modifier.height(6.dp))
                        if (history.size < 2) {
                            Text(
                                "Collecting live poll snapshots (graph draws after ≥2 verified polls).",
                                style = MaterialTheme.typography.bodySmall,
                                color = glass.textSecondary
                            )
                        } else {
                            LiveProbabilityTimelineCanvas(
                                history = history,
                                homeColor = glass.accent,
                                drawColor = glass.bronze,
                                awayColor = glass.danger
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveProbabilityTimelineCanvas(
    history: List<OutcomeProbs>,
    homeColor: Color,
    drawColor: Color,
    awayColor: Color
) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(74.dp)
    ) {
        val stepX = if (history.size > 1) size.width / (history.size - 1).toFloat() else size.width
        fun buildPath(selector: (OutcomeProbs) -> Double): Path {
            return Path().apply {
                history.forEachIndexed { idx, pt ->
                    val x = idx * stepX
                    val y = size.height * (1f - selector(pt).toFloat().coerceIn(0f, 1f))
                    if (idx == 0) moveTo(x, y) else lineTo(x, y)
                }
            }
        }
        val stroke = Stroke(width = 3.5f)
        drawLine(
            color = drawColor.copy(alpha = 0.25f),
            start = Offset(0f, size.height * 0.5f),
            end = Offset(size.width, size.height * 0.5f),
            strokeWidth = 1f
        )
        drawPath(buildPath { it.draw }, color = drawColor, style = stroke)
        drawPath(buildPath { it.away }, color = awayColor, style = stroke)
        drawPath(buildPath { it.home }, color = homeColor, style = stroke)
    }
    Spacer(Modifier.height(6.dp))
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("● Home", style = MaterialTheme.typography.labelSmall, color = homeColor)
        Text("● Draw", style = MaterialTheme.typography.labelSmall, color = drawColor)
        Text("● Away", style = MaterialTheme.typography.labelSmall, color = awayColor)
    }
}
