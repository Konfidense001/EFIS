package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.AlertSeverity
import com.example.data.model.CompetitionRegion
import com.example.data.model.IntelligenceAlert
import com.example.data.model.MatchFixture
import com.example.engine.AdaptiveCalibrationParams
import com.example.engine.AuditMetricsSummary
import com.example.engine.IntelligenceEnhancements
import com.example.export.DailyBriefingEntry
import com.example.ui.EfisMainState
import com.example.ui.components.DailyBriefingCard
import com.example.ui.components.EmptyIntelligenceState
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassElevation
import com.example.ui.components.GlassFilterChip
import com.example.ui.components.GlassPill
import com.example.ui.components.GlossaryChipsBar
import com.example.ui.components.MetricTile
import com.example.ui.components.SectionHeader
import com.example.ui.components.SimpleAnalystToggle
import com.example.ui.components.SlipScannerBottomSheet
import com.example.ui.components.SlipScannerLaunchCard
import com.example.ui.navigation.EfisDestination
import com.example.ui.theme.LocalEfisGlass
import java.util.Locale
import kotlin.math.exp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    state: EfisMainState,
    auditSummary: AuditMetricsSummary,
    calibration: AdaptiveCalibrationParams = AdaptiveCalibrationParams.DEFAULT,
    watchedCount: Int = 0,
    onRefresh: () -> Unit,
    onSearchChange: (String) -> Unit,
    onSelectRegion: (CompetitionRegion) -> Unit,
    onFixtureClick: (MatchFixture) -> Unit,
    onNavigate: (EfisDestination) -> Unit,
    onToggleAnalystMode: (Boolean) -> Unit = {},
    onFeedback: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    var showAlertsSheet by remember { mutableStateOf(false) }
    var showSlipScanner by remember { mutableStateOf(false) }
    var marketFilter by remember { mutableStateOf("ALL") } // ALL, READ, O25, BTTS, EVENTS, CS

    val filtered = state.fixtures.filter { f ->
        val q = state.searchQuery.trim().lowercase()
        q.isEmpty() ||
            f.homeTeam.name.lowercase().contains(q) ||
            f.awayTeam.name.lowercase().contains(q) ||
            f.competitionName.lowercase().contains(q)
    }
    val liveMatches = filtered.filter { it.isLive }
    val upcomingMatches = filtered.filter { it.isUpcoming }
    val completedMatches = filtered.filter { it.isCompleted }
    val marketFilteredUpcoming = remember(upcomingMatches, filtered, state.forecasts, state.enrichmentSourceByFixture, marketFilter) {
        val base = upcomingMatches.ifEmpty { filtered }
        if (marketFilter == "ALL") {
            base
        } else {
            base.filter { fix ->
                val fc = state.forecasts[fix.id] ?: return@filter false
                when (marketFilter) {
                    "READ" -> {
                        val v = IntelligenceEnhancements.buildVerdictSummary(fix, fc, null)
                        !v.shouldSkip && v.readabilityScore >= 58
                    }
                    "O25" -> fc.over25Prob >= 0.55
                    "BTTS" -> fc.bttsProb >= 0.55
                    "EVENTS" -> state.enrichmentSourceByFixture.containsKey(fix.id) ||
                        (fc.expectedHomeGoals + fc.expectedAwayGoals >= 2.70 && fc.bttsProb >= 0.52)
                    "CS" -> {
                        val homeCs = exp(-fc.expectedAwayGoals)
                        val awayCs = exp(-fc.expectedHomeGoals)
                        homeCs >= 0.36 || awayCs >= 0.36
                    }
                    else -> true
                }
            }
        }
    }
    val highConfidence = remember(filtered, state.forecasts) {
        filtered
            .mapNotNull { fix ->
                state.forecasts[fix.id]?.let { fc ->
                    val verdict = IntelligenceEnhancements.buildVerdictSummary(fix, fc, null)
                    Triple(fix, fc, verdict)
                }
            }
            .filter { !it.second.isPriorOnly && !it.third.shouldSkip }
            .sortedByDescending { it.third.readabilityScore }
            .take(3)
    }

    val healthyCount = state.feedHealth.count { it.isHealthy }
    val totalFeeds = state.feedHealth.size
    val avgLatency = if (state.feedHealth.any { it.isHealthy }) {
        state.feedHealth.filter { it.isHealthy }.map { it.latencyMs }.average().toLong()
    } else 0L
    val activeCompetitions = remember(state.fixtures, state.feedHealth) {
        val slugs = (state.fixtures.map { it.competitionSlug } + state.feedHealth.filter { it.isHealthy }.map { it.competitionSlug }).toSet()
        slugs.size
    }

    val heroPreview = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_efis_cyan_hero_1798779978987)
    } else null

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Compact Command Centre Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    EfisBrandMark()
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "EFIS",
                                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                color = glass.textPrimary
                            )
                            val statusColor = when {
                                state.isSyncing -> glass.cyan
                                liveMatches.isNotEmpty() -> glass.live
                                totalFeeds > 0 && healthyCount == 0 -> glass.danger
                                else -> glass.accent
                            }
                            val statusText = when {
                                state.isSyncing -> "SYNCING"
                                liveMatches.isNotEmpty() -> "LIVE"
                                totalFeeds > 0 && healthyCount == 0 -> "OFFLINE"
                                else -> "ONLINE"
                            }
                            GlassPill(
                                text = statusText,
                                color = statusColor,
                                softBg = statusColor.copy(alpha = 0.14f),
                                dotColor = statusColor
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
                            text = "Football Intelligence Command Centre",
                            style = MaterialTheme.typography.bodySmall,
                            color = glass.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { showAlertsSheet = true },
                        modifier = Modifier.testTag("notifications_button")
                    ) {
                        Box {
                            Icon(
                                imageVector = if (state.alerts.isNotEmpty()) Icons.Filled.Notifications else Icons.Outlined.Notifications,
                                contentDescription = "Intelligence alerts",
                                tint = if (state.alerts.isNotEmpty()) glass.accent else glass.textSecondary,
                                modifier = Modifier.size(22.dp)
                            )
                            if (state.alerts.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .align(Alignment.TopEnd)
                                        .clip(CircleShape)
                                        .background(glass.accent)
                                        .border(1.dp, glass.canvasStart, CircleShape)
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = { onNavigate(EfisDestination.SETTINGS) },
                        modifier = Modifier.testTag("header_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = "Open settings",
                            tint = glass.textSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }

        // 2. Elevated Liquid-Glass Command Centre Hero
        item {
            val heroShape = RoundedCornerShape(26.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(
                        elevation = 18.dp,
                        shape = heroShape,
                        ambientColor = Color.Black.copy(alpha = 0.80f),
                        spotColor = Color.Black.copy(alpha = 0.55f)
                    )
                    .clip(heroShape)
                    .background(Color(0xFF050A0E))
                    .drawWithContent {
                        drawContent()
                        drawRoundRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.White.copy(alpha = 0.48f),
                                    Color.White.copy(alpha = 0.22f),
                                    Color.Transparent
                                )
                            ),
                            topLeft = Offset(size.width * 0.10f, 1.dp.toPx()),
                            size = Size(size.width * 0.80f, 1.dp.toPx()),
                            cornerRadius = CornerRadius(2f, 2f)
                        )
                    }
                    .border(
                        width = 1.dp,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.42f),
                                Color.White.copy(alpha = 0.16f),
                                Color.White.copy(alpha = 0.08f)
                            )
                        ),
                        shape = heroShape
                    )
            ) {
                AsyncImage(
                    model = R.drawable.img_efis_cyan_hero_1798779978987,
                    contentDescription = "Abstract cyan football tactical pitch backdrop",
                    placeholder = heroPreview,
                    error = heroPreview,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    Color(0xEE030506),
                                    Color(0xC2050B10),
                                    Color(0x45050B10)
                                )
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GlassPill(
                            text = if (state.isSyncing) "ENGINES SYNCING" else "ENGINE A–G ONLINE",
                            color = glass.accent,
                            softBg = glass.accent.copy(alpha = 0.14f),
                            dotColor = if (state.isSyncing) glass.warning else glass.live
                        )
                        IconButton(
                            onClick = onRefresh,
                            modifier = Modifier.testTag("refresh_feeds_button")
                        ) {
                            if (state.isSyncing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = glass.accent
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = "Refresh live football feeds",
                                    tint = glass.accent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        HeroCounter(
                            value = "${liveMatches.size}",
                            label = "Live",
                            valueColor = if (liveMatches.isNotEmpty()) glass.live else Color(0xFFF3FAFC),
                            modifier = Modifier.weight(1f)
                        )
                        HeroCounter(
                            value = "${upcomingMatches.size}",
                            label = "Upcoming",
                            valueColor = Color(0xFF00E5FF),
                            modifier = Modifier.weight(1f)
                        )
                        HeroCounter(
                            value = "${completedMatches.size}",
                            label = "Completed",
                            valueColor = Color(0xFFF3FAFC),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Text(
                        text = "Hybrid statistical ensemble · Dixon-Coles · Elo · Monte Carlo (${state.monteCarloIterations} trials)",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF91A4AC),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // 3. Compact 2×2 Intelligence Metric Grid
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricTile(
                        label = "Feed Health",
                        value = if (totalFeeds > 0) "$healthyCount/$totalFeeds" else "—",
                        caption = if (avgLatency > 0) "${avgLatency}ms avg latency" else "Awaiting sync",
                        accent = if (totalFeeds > 0 && healthyCount == totalFeeds) glass.live else glass.accent,
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        label = "Model Perf.",
                        value = auditSummary.meanBrierScore?.let { String.format(Locale.US, "%.3f", it) } ?: "N/A",
                        caption = "Brier · ${auditSummary.auditedCount} audited",
                        accent = glass.accent,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricTile(
                        label = "Calibration",
                        value = auditSummary.expectedCalibrationError?.let { String.format(Locale.US, "%.3f", it) }
                            ?: auditSummary.accuracyRate?.let { "${(it * 100).toInt()}%" }
                            ?: "N/A",
                        caption = if (auditSummary.expectedCalibrationError != null) "ECE · ${auditSummary.pendingCount} locked" else "${auditSummary.pendingCount} pending locks",
                        accent = glass.bronze,
                        warmTint = true,
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        label = "Competitions",
                        value = if (activeCompetitions > 0) "$activeCompetitions" else "—",
                        caption = "${state.fixtures.size} matches loaded",
                        accent = glass.textPrimary,
                        warmTint = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 3B. Quick Usability Bar: Simple/Analyst Mode & Tap-to-Explain Glossary
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Terminal View", style = MaterialTheme.typography.titleSmall, color = glass.textPrimary)
                    SimpleAnalystToggle(
                        isAnalystMode = state.isAnalystMode,
                        onToggle = onToggleAnalystMode
                    )
                }
                GlossaryChipsBar()
            }
        }

        // 3B-ii. Daily Top-3 PNG Digest & Multi-Match Edge Scanner
        if (highConfidence.isNotEmpty() || state.isShowingCachedSnapshot) {
            item {
                DailyBriefingCard(
                    entries = highConfidence.map { DailyBriefingEntry(it.first, it.second, it.third) },
                    calibration = calibration,
                    isCachedSnapshot = state.isShowingCachedSnapshot,
                    watchedCount = watchedCount,
                    onSelectFixture = onFixtureClick,
                    onFeedback = onFeedback
                )
            }
        }
        if (state.forecasts.size >= 2) {
            item {
                SlipScannerLaunchCard(
                    fixtureCount = state.forecasts.size,
                    onOpenScanner = { showSlipScanner = true }
                )
            }
        }

        // 3C. Best Readability Today (skips noisy/high-variance fixtures)
        if (highConfidence.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Best Readability Today",
                    subtitle = "Strongest data coverage & tightest model agreement",
                    actionLabel = "Compare",
                    onAction = { onNavigate(EfisDestination.COMPARE) }
                )
            }
            items(highConfidence, key = { "read_${it.first.id}" }) { (fix, fc, verdict) ->
                GlassCard(
                    onClick = { onFixtureClick(fix) },
                    padding = PaddingValues(13.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${fix.homeTeam.shortName} vs ${fix.awayTeam.shortName}",
                                style = MaterialTheme.typography.titleSmall,
                                color = glass.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(verdict.headline, style = MaterialTheme.typography.bodySmall, color = glass.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            GlassPill(
                                text = "READ ${verdict.readabilityScore}%",
                                color = if (verdict.readabilityScore >= 72) glass.live else glass.accent,
                                softBg = if (verdict.readabilityScore >= 72) glass.liveSoft else glass.accentSoft
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                "xG ${String.format(Locale.US, "%.1f", fc.expectedHomeGoals + fc.expectedAwayGoals)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = glass.textSubtle
                            )
                        }
                    }
                }
            }
        }

        // 4. Intelligence Alerts (Horizontal Glass Panels)
        if (state.alerts.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Intelligence Alerts",
                    subtitle = "Statistical signals, model divergences & feed status",
                    actionLabel = if (state.alerts.size > 3) "View All" else null,
                    onAction = if (state.alerts.size > 3) ({ showAlertsSheet = true }) else null
                )
            }
            items(state.alerts.take(3), key = { it.id }) { alert ->
                AlertGlassRow(
                    alert = alert,
                    onClick = alert.fixtureId?.let { id ->
                        { state.fixtures.firstOrNull { it.id == id }?.let(onFixtureClick) }
                    }
                )
            }
        }

        // 5. Search, Region & One-Tap Market Filter Chips
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassSearchBar(
                    query = state.searchQuery,
                    onQueryChange = onSearchChange
                )
                RegionFilterRow(
                    selected = state.selectedRegion,
                    onSelect = onSelectRegion
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GlassFilterChip("All Markets", marketFilter == "ALL", { marketFilter = "ALL" })
                    GlassFilterChip("High Confidence", marketFilter == "READ", { marketFilter = "READ" })
                    GlassFilterChip("Over 2.5", marketFilter == "O25", { marketFilter = "O25" })
                    GlassFilterChip("BTTS", marketFilter == "BTTS", { marketFilter = "BTTS" })
                    GlassFilterChip("Cards / Corners", marketFilter == "EVENTS", { marketFilter = "EVENTS" })
                    GlassFilterChip("Clean Sheet", marketFilter == "CS", { marketFilter = "CS" })
                }
            }
        }

        // Sync Error Banner
        if (!state.syncError.isNullOrBlank() && state.fixtures.isEmpty()) {
            item {
                EmptyIntelligenceState(
                    icon = Icons.Filled.CloudOff,
                    title = "Live Feeds Unreachable",
                    message = state.syncError,
                    actionLabel = "Retry Sync",
                    onAction = onRefresh
                )
            }
        }

        // 6. Live Matches Section
        if (liveMatches.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Live Matches",
                    subtitle = "Real-time Engine F probability updater active",
                    actionLabel = "Live Centre",
                    onAction = { onNavigate(EfisDestination.LIVE_CENTRE) }
                )
            }
            items(liveMatches.take(3), key = { "live_${it.id}" }) { fixture ->
                FixtureIntelligenceCard(
                    fixture = fixture,
                    forecast = state.forecasts[fixture.id],
                    onClick = { onFixtureClick(fixture) }
                )
            }
        }

        // 7. Upcoming Fixtures
        item {
            SectionHeader(
                title = "Upcoming Fixtures",
                subtitle = if (marketFilter == "ALL") {
                    "Verified worldwide schedule (${filtered.size} loaded)"
                } else {
                    "Market filter active (${marketFilteredUpcoming.size} matching)"
                },
                actionLabel = "View All",
                onAction = { onNavigate(EfisDestination.FIXTURES) }
            )
        }
        if (marketFilteredUpcoming.isEmpty() && !state.isSyncing && state.syncError == null) {
            item {
                EmptyIntelligenceState(
                    icon = Icons.Filled.Refresh,
                    title = "No Fixtures Matched",
                    message = if (marketFilter == "ALL") {
                        "No real fixtures were returned for this date or filter. EFIS never invents placeholder games."
                    } else {
                        "No loaded fixtures hit this market threshold. Tap All Markets or sync more leagues."
                    },
                    actionLabel = if (marketFilter == "ALL") "Sync Again" else "All Markets",
                    onAction = if (marketFilter == "ALL") onRefresh else ({ marketFilter = "ALL" })
                )
            }
        } else {
            items(marketFilteredUpcoming.take(5), key = { "up_${it.id}" }) { fixture ->
                FixtureIntelligenceCard(
                    fixture = fixture,
                    forecast = state.forecasts[fixture.id],
                    onClick = { onFixtureClick(fixture) }
                )
            }
        }

        // 8. Highest-Confidence Forecasts
        if (highConfidence.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Highest-Confidence Forecasts",
                    subtitle = "Standings-backed ensemble consensus",
                    actionLabel = "All Predictions",
                    onAction = { onNavigate(EfisDestination.PREDICTIONS) }
                )
            }
            items(highConfidence, key = { "hc_${it.first.id}" }) { (fixture, fc) ->
                FixtureIntelligenceCard(
                    fixture = fixture,
                    forecast = fc,
                    onClick = { onFixtureClick(fixture) }
                )
            }
        }

        // 9. Recently Completed
        if (completedMatches.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Recently Completed",
                    subtitle = "Verified results ready for Engine H audit",
                    actionLabel = "Audit Log",
                    onAction = { onNavigate(EfisDestination.HISTORY) }
                )
            }
            items(completedMatches.take(3), key = { "ft_${it.id}" }) { fixture ->
                FixtureIntelligenceCard(
                    fixture = fixture,
                    forecast = state.forecasts[fixture.id],
                    onClick = { onFixtureClick(fixture) }
                )
            }
        }

        // Footer Transparency Note
        item {
            Text(
                text = "Analytical intelligence only · Zero betting odds, wagers, or fabricated metrics.",
                style = MaterialTheme.typography.bodySmall,
                color = glass.textSubtle,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }

    if (showAlertsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showAlertsSheet = false },
            sheetState = sheetState,
            containerColor = glass.glassFillFloating
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Intelligence Alerts", style = MaterialTheme.typography.headlineMedium, color = glass.textPrimary)
                    GlassPill("${state.alerts.size} ACTIVE", glass.accent, glass.accentSoft)
                }
                if (state.alerts.isEmpty()) {
                    Text(
                        "No live divergences, statistical anomalies, or feed warnings detected right now.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = glass.textSecondary,
                        modifier = Modifier.padding(vertical = 18.dp)
                    )
                } else {
                    state.alerts.forEachIndexed { idx, alert ->
                        if (idx > 0) HorizontalDivider(color = glass.divider.copy(alpha = 0.5f))
                        AlertGlassRow(
                            alert = alert,
                            onClick = alert.fixtureId?.let { id ->
                                {
                                    showAlertsSheet = false
                                    state.fixtures.firstOrNull { it.id == id }?.let(onFixtureClick)
                                }
                            }
                        )
                    }
                }
                Spacer(Modifier.height(20.dp))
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
private fun EfisBrandMark() {
    val glass = LocalEfisGlass.current
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(
                Brush.linearGradient(
                    listOf(Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.04f))
                )
            )
            .border(1.dp, Color.White.copy(alpha = 0.34f), RoundedCornerShape(13.dp)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(22.dp)) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val r = size.minDimension * 0.40f
            val diamond = Path().apply {
                moveTo(cx, cy - r)
                lineTo(cx + r, cy)
                lineTo(cx, cy + r)
                lineTo(cx - r, cy)
                close()
            }
            drawPath(diamond, color = glass.accent, style = Stroke(width = 2.2.dp.toPx()))
            drawCircle(color = glass.accent, radius = 2.6.dp.toPx(), center = Offset(cx, cy))
        }
    }
}

@Composable
private fun HeroCounter(
    value: String,
    label: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.07f))
            .border(1.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
            color = valueColor,
            maxLines = 1
        )
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF91A4AC),
            maxLines = 1
        )
    }
}

@Composable
private fun AlertGlassRow(
    alert: IntelligenceAlert,
    onClick: (() -> Unit)?
) {
    val glass = LocalEfisGlass.current
    val (severityColor, categoryLabel, useWarm) = when (alert.severity) {
        AlertSeverity.HIGH_SIGNAL -> Triple(glass.live, "LIVE SIGNAL", false)
        AlertSeverity.WARNING -> Triple(glass.danger, "DIVERGENCE", true)
        AlertSeverity.INFO -> Triple(glass.bronze, "ANOMALY", true)
    }
    GlassCard(
        elevation = GlassElevation.SURFACE,
        warmTint = useWarm,
        padding = PaddingValues(13.dp),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(44.dp)
                    .clip(RoundedCornerShape(50))
                    .background(severityColor)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassPill(
                        text = categoryLabel,
                        color = severityColor,
                        softBg = severityColor.copy(alpha = 0.14f)
                    )
                    Text(
                        text = alert.competitionName,
                        style = MaterialTheme.typography.labelSmall,
                        color = glass.textSubtle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = alert.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = glass.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = alert.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = glass.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
