package com.example.ui.components

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.MatchFixture
import com.example.engine.FormMomentum
import com.example.engine.FullMatchForecast
import com.example.engine.GlossaryEntry
import com.example.engine.IntelligenceEnhancements
import com.example.engine.MatchContextSignals
import com.example.engine.MatchVerdictSummary
import com.example.engine.OutcomeProbs
import com.example.engine.WhatIfScenario
import com.example.ui.theme.LocalEfisGlass
import java.util.Locale
import kotlin.math.abs

@Composable
fun SimpleAnalystToggle(
    isAnalystMode: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(if (glass.isDark) Color.White.copy(alpha = 0.06f) else glass.glassFill)
            .border(1.dp, glass.glassBorderMid, RoundedCornerShape(50))
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ModeSegment(
            label = "Simple",
            selected = !isAnalystMode,
            onClick = { onToggle(false) },
            testTag = "mode_simple_btn"
        )
        ModeSegment(
            label = "Analyst",
            selected = isAnalystMode,
            onClick = { onToggle(true) },
            testTag = "mode_analyst_btn"
        )
    }
}

@Composable
private fun ModeSegment(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val glass = LocalEfisGlass.current
    Box(
        modifier = Modifier
            .height(40.dp)
            .clip(RoundedCornerShape(50))
            .background(if (selected) Color.White.copy(alpha = if (glass.isDark) 0.16f else 0.90f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            ),
            color = if (selected) glass.accent else glass.textSecondary,
            maxLines = 1
        )
    }
}

@Composable
fun VerdictAndDriversCard(
    verdict: MatchVerdictSummary,
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    val badgeColor = when {
        verdict.shouldSkip -> glass.danger
        verdict.readabilityScore >= 72 -> glass.live
        else -> glass.accent
    }
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        elevation = GlassElevation.ELEVATED,
        warmTint = verdict.shouldSkip,
        accentRim = !verdict.shouldSkip && verdict.readabilityScore >= 72,
        padding = PaddingValues(15.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "PLAIN-ENGLISH VERDICT",
                style = MaterialTheme.typography.labelSmall,
                color = glass.textSecondary
            )
            GlassPill(
                text = verdict.recommendationLabel,
                color = badgeColor,
                softBg = badgeColor.copy(alpha = 0.14f),
                dotColor = badgeColor
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = verdict.headline,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = glass.textPrimary
        )
        Spacer(Modifier.height(10.dp))

        // Readability & Data Completeness dual micro-bars
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MiniMeterBar(
                label = "Readability",
                percent = verdict.readabilityScore,
                color = badgeColor,
                modifier = Modifier.weight(1f)
            )
            MiniMeterBar(
                label = "Data Coverage",
                percent = verdict.dataCompletenessPercent,
                color = glass.bronze,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(12.dp))
        Text("KEY DRIVERS FOR THIS READ", style = MaterialTheme.typography.labelSmall, color = glass.textSubtle)
        Spacer(Modifier.height(5.dp))
        verdict.drivers.forEach { d ->
            Row(
                modifier = Modifier.padding(vertical = 2.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = glass.live,
                    modifier = Modifier.padding(top = 2.dp).size(14.dp)
                )
                Text(d, style = MaterialTheme.typography.bodySmall, color = glass.textPrimary)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(if (glass.isDark) Color.White.copy(alpha = 0.05f) else glass.dangerSoft)
                .border(1.dp, glass.danger.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.WarningAmber,
                contentDescription = "Main risk",
                tint = glass.danger,
                modifier = Modifier.padding(top = 1.dp).size(15.dp)
            )
            Text("Main Risk: ${verdict.mainRisk}", style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
        }
    }
}

@Composable
private fun MiniMeterBar(
    label: String,
    percent: Int,
    color: Color,
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    Column(modifier = modifier) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = glass.textSubtle)
            Text("$percent%", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = color)
        }
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(50))
                .background(if (glass.isDark) Color.White.copy(alpha = 0.08f) else Color(0x18061014))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth((percent / 100f).coerceIn(0.04f, 1f))
                    .height(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(color)
            )
        }
    }
}

@Composable
fun BeforeAfterLineupCard(
    beforeProbs: OutcomeProbs,
    afterProbs: OutcomeProbs,
    lineupStatus: String,
    isRefreshing: Boolean = false,
    onRefreshCheck: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    val dH = (afterProbs.home - beforeProbs.home) * 100
    val dD = (afterProbs.draw - beforeProbs.draw) * 100
    val dA = (afterProbs.away - beforeProbs.away) * 100
    val hasMeaningfulShift = abs(dH) >= 0.4 || abs(dD) >= 0.4 || abs(dA) >= 0.4

    GlassCard(
        modifier = modifier.fillMaxWidth(),
        warmTint = true,
        padding = PaddingValues(13.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("ON-DEMAND LINEUP & INJURY CHECK", style = MaterialTheme.typography.labelSmall, color = glass.bronze)
            GlassPill(
                text = lineupStatus,
                color = if (lineupStatus == "CONFIRMED") glass.live else glass.accent,
                softBg = if (lineupStatus == "CONFIRMED") glass.liveSoft else glass.accentSoft
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            DeltaStat("Home", dH, glass.accent, Modifier.weight(1f))
            DeltaStat("Draw", dD, glass.bronze, Modifier.weight(1f))
            DeltaStat("Away", dA, glass.danger, Modifier.weight(1f))
        }
        if (!hasMeaningfulShift) {
            Spacer(Modifier.height(4.dp))
            Text(
                "No major lineup swing detected yet; tap Re-Check before kickoff to pull late team news.",
                style = MaterialTheme.typography.bodySmall,
                color = glass.textSecondary
            )
        }
        if (onRefreshCheck != null) {
            Spacer(Modifier.height(8.dp))
            androidx.compose.material3.OutlinedButton(
                onClick = onRefreshCheck,
                enabled = !isRefreshing,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Text(
                    if (isRefreshing) "Checking Lineups & Injuries..." else "Re-Check Lineup Impact (On-Demand)",
                    style = MaterialTheme.typography.labelMedium,
                    color = glass.accent
                )
            }
        }
    }
}

@Composable
private fun DeltaStat(label: String, deltaPct: Double, color: Color, modifier: Modifier = Modifier) {
    val glass = LocalEfisGlass.current
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = glass.textSubtle)
        Text(
            text = String.format(Locale.US, "%+.1f%%", deltaPct),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = if (abs(deltaPct) >= 0.5) color else glass.textSecondary
        )
    }
}

@Composable
fun ContextAndTacticalMatrixCard(
    context: MatchContextSignals,
    homeShort: String,
    awayShort: String,
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    GlassCard(modifier = modifier.fillMaxWidth(), padding = PaddingValues(14.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("CONTEXT & STYLE MATCHUP", style = MaterialTheme.typography.labelSmall, color = glass.textSubtle)
                Text(context.styleMatchupTitle, style = MaterialTheme.typography.titleSmall, color = glass.textPrimary)
            }
            GlassPill(
                text = "XI: ${context.lineupStatus}",
                color = when (context.lineupStatus) {
                    "CONFIRMED" -> glass.live
                    "PARTIAL" -> glass.warning
                    else -> glass.textSecondary
                },
                softBg = if (context.lineupStatus == "CONFIRMED") glass.liveSoft else Color.White.copy(alpha = 0.08f)
            )
        }

        if (context.homeForm != null || context.awayForm != null) {
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                FormBadgeStrip(homeShort, context.homeForm, Modifier.weight(1f))
                Spacer(Modifier.width(10.dp))
                FormBadgeStrip(awayShort, context.awayForm, Modifier.weight(1f), alignEnd = true)
            }
        }

        Spacer(Modifier.height(12.dp))
        context.styleBars.forEach { bar ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(bar.homeText, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = glass.accent)
                Text(bar.label, style = MaterialTheme.typography.labelSmall, color = glass.textSecondary)
                Text(bar.awayText, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = glass.danger)
            }
            Spacer(Modifier.height(3.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.07f)),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(bar.homeValue)
                            .height(6.dp)
                            .clip(RoundedCornerShape(50))
                            .background(glass.accent)
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.07f)),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(bar.awayValue)
                            .height(6.dp)
                            .clip(RoundedCornerShape(50))
                            .background(glass.danger)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        HorizontalDivider(color = glass.divider, modifier = Modifier.padding(vertical = 4.dp))
        Text(
            text = (if (context.isCongestedFixture) "⚠ " else "• ") + context.restNote,
            style = MaterialTheme.typography.bodySmall,
            color = if (context.isCongestedFixture) glass.warning else glass.textSecondary
        )
        if (!context.venueDisplay.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text("• Venue: ${context.venueDisplay}", style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
        }
        Spacer(Modifier.height(2.dp))
        Text("• ${context.externalContextNote}", style = MaterialTheme.typography.bodySmall, color = glass.textSubtle)
    }
}

@Composable
private fun FormBadgeStrip(
    teamShort: String,
    form: FormMomentum?,
    modifier: Modifier = Modifier,
    alignEnd: Boolean = false
) {
    val glass = LocalEfisGlass.current
    Column(
        modifier = modifier,
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start
    ) {
        Text(
            text = "$teamShort ${form?.trendLabel?.let { "· $it" } ?: ""}",
            style = MaterialTheme.typography.labelSmall,
            color = glass.textSubtle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(4.dp))
        if (form == null) {
            Text("Form pending", style = MaterialTheme.typography.labelSmall, color = glass.textSubtle)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                form.rawForm.forEach { ch ->
                    val bg = when (ch) {
                        'W' -> glass.liveSoft
                        'D' -> glass.bronzeSoft
                        else -> glass.dangerSoft
                    }
                    val fg = when (ch) {
                        'W' -> glass.live
                        'D' -> glass.bronze
                        else -> glass.danger
                    }
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(bg)
                            .border(1.dp, fg.copy(alpha = 0.4f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(ch.toString(), style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = fg)
                    }
                }
            }
        }
    }
}

@Composable
fun WhatIfSimulatorCard(
    baseForecast: FullMatchForecast,
    homeShort: String,
    awayShort: String,
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    var scenario by remember(baseForecast.fixtureId) { mutableStateOf(WhatIfScenario()) }
    val sim = remember(baseForecast, scenario) {
        IntelligenceEnhancements.simulateWhatIf(baseForecast, scenario)
    }

    GlassCard(modifier = modifier.fillMaxWidth(), warmTint = scenario.isModified, padding = PaddingValues(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Filled.Tune, contentDescription = null, tint = glass.accent, modifier = Modifier.size(16.dp))
                Text("INTERACTIVE WHAT-IF SIMULATOR", style = MaterialTheme.typography.labelSmall, color = glass.accent)
            }
            if (scenario.isModified) {
                Surface(
                    onClick = { scenario = WhatIfScenario() },
                    shape = RoundedCornerShape(50),
                    color = Color.White.copy(alpha = 0.08f),
                    modifier = Modifier.height(36.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Filled.RestartAlt, contentDescription = "Reset scenario", tint = glass.textSecondary, modifier = Modifier.size(14.dp))
                        Text("Reset", style = MaterialTheme.typography.labelSmall, color = glass.textSecondary)
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "Test how missing stars, red cards, or an early goal shift Dixon-Coles probabilities.",
            style = MaterialTheme.typography.bodySmall,
            color = glass.textSecondary
        )
        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GlassFilterChip(
                label = "$homeShort Key Out",
                selected = scenario.homeKeyPlayerOut,
                onClick = { scenario = scenario.copy(homeKeyPlayerOut = !scenario.homeKeyPlayerOut) }
            )
            GlassFilterChip(
                label = "$awayShort Key Out",
                selected = scenario.awayKeyPlayerOut,
                onClick = { scenario = scenario.copy(awayKeyPlayerOut = !scenario.awayKeyPlayerOut) }
            )
            GlassFilterChip(
                label = "$homeShort Red Card",
                selected = scenario.homeRedCard,
                onClick = { scenario = scenario.copy(homeRedCard = !scenario.homeRedCard) }
            )
            GlassFilterChip(
                label = "$awayShort Red Card",
                selected = scenario.awayRedCard,
                onClick = { scenario = scenario.copy(awayRedCard = !scenario.awayRedCard) }
            )
            GlassFilterChip(
                label = "$homeShort 1–0 Lead",
                selected = scenario.openingGoalState == 1,
                onClick = { scenario = scenario.copy(openingGoalState = if (scenario.openingGoalState == 1) 0 else 1) }
            )
            GlassFilterChip(
                label = "$awayShort 0–1 Lead",
                selected = scenario.openingGoalState == -1,
                onClick = { scenario = scenario.copy(openingGoalState = if (scenario.openingGoalState == -1) 0 else -1) }
            )
        }

        Spacer(Modifier.height(10.dp))
        ProbabilityTriBar(
            probs = sim.probs,
            homeLabel = homeShort.take(4),
            awayLabel = awayShort.take(4)
        )
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            DeltaStat("Home Δ", sim.deltaHome * 100, glass.accent, Modifier.weight(1f))
            DeltaStat("Draw Δ", sim.deltaDraw * 100, glass.bronze, Modifier.weight(1f))
            DeltaStat("Away Δ", sim.deltaAway * 100, glass.danger, Modifier.weight(1f))
        }
    }
}

@Composable
fun ShareBriefButton(
    fixture: MatchFixture,
    forecast: FullMatchForecast,
    verdict: MatchVerdictSummary,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val glass = LocalEfisGlass.current
    OutlinedButton(
        onClick = {
            val brief = IntelligenceEnhancements.buildShareBriefText(fixture, forecast, verdict)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "EFIS Brief: ${fixture.homeTeam.shortName} vs ${fixture.awayTeam.shortName}")
                putExtra(Intent.EXTRA_TEXT, brief)
            }
            context.startActivity(Intent.createChooser(intent, "Share Match Brief"))
        },
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.height(48.dp).testTag("share_brief_button")
    ) {
        Icon(Icons.Filled.Share, contentDescription = "Share brief", tint = glass.textPrimary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text("Share", style = MaterialTheme.typography.labelLarge, color = glass.textPrimary)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlossaryChipsBar(
    modifier: Modifier = Modifier,
    entries: List<GlossaryEntry> = IntelligenceEnhancements.glossaryEntries
) {
    val glass = LocalEfisGlass.current
    var activeEntry by remember { mutableStateOf<GlossaryEntry?>(null) }
    var showFullGlossary by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                onClick = { showFullGlossary = true },
                shape = RoundedCornerShape(50),
                color = Color.White.copy(alpha = if (glass.isDark) 0.08f else 0.85f),
                modifier = Modifier.height(48.dp).testTag("glossary_all_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Filled.MenuBook, contentDescription = "Open glossary", tint = glass.accent, modifier = Modifier.size(16.dp))
                    Text("Glossary", style = MaterialTheme.typography.labelMedium, color = glass.accent)
                }
            }
            entries.take(6).forEach { entry ->
                GlassFilterChip(
                    label = "${entry.term} ?",
                    selected = false,
                    onClick = { activeEntry = entry }
                )
            }
        }
    }

    activeEntry?.let { entry ->
        ModalBottomSheet(
            onDismissRequest = { activeEntry = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = glass.glassFillFloating
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)) {
                Text(entry.term, style = MaterialTheme.typography.headlineMedium, color = glass.accent)
                Spacer(Modifier.height(6.dp))
                Text(entry.shortDef, style = MaterialTheme.typography.bodyMedium, color = glass.textPrimary)
                Spacer(Modifier.height(10.dp))
                GlassCard(warmTint = true, padding = PaddingValues(12.dp)) {
                    Text("Quick Tip: ${entry.tip}", style = MaterialTheme.typography.bodySmall, color = glass.bronze)
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showFullGlossary) {
        ModalBottomSheet(
            onDismissRequest = { showFullGlossary = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = glass.glassFillFloating
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
                Text("EFIS Plain-English Glossary", style = MaterialTheme.typography.headlineMedium, color = glass.textPrimary)
                Text("Tap any term to understand how the numbers work", style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
                Spacer(Modifier.height(10.dp))
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 28.dp),
                    modifier = Modifier.height(360.dp)
                ) {
                    items(entries, key = { it.term }) { e ->
                        GlassCard(padding = PaddingValues(12.dp)) {
                            Text(e.term, style = MaterialTheme.typography.titleSmall, color = glass.accent)
                            Spacer(Modifier.height(3.dp))
                            Text(e.shortDef, style = MaterialTheme.typography.bodySmall, color = glass.textPrimary)
                            Spacer(Modifier.height(2.dp))
                            Text(e.tip, style = MaterialTheme.typography.labelSmall, color = glass.bronze)
                        }
                    }
                }
            }
        }
    }
}
