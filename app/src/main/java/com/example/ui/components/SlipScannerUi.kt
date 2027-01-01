package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.MatchFixture
import com.example.data.providers.MatchWeatherInfo
import com.example.engine.AdaptiveCalibrationParams
import com.example.engine.FullMatchForecast
import com.example.engine.IntelligenceEnhancements
import com.example.engine.SlipScannerEngine
import com.example.export.DailyBriefingEntry
import com.example.export.PngReportCardExporter
import com.example.ui.theme.LocalEfisGlass
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun SlipScannerLaunchCard(
    fixtureCount: Int,
    onOpenScanner: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    GlassCard(
        onClick = onOpenScanner,
        warmTint = true,
        padding = PaddingValues(13.dp),
        modifier = modifier.testTag("open_slip_scanner_card")
    ) {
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
                Icon(
                    imageVector = Icons.Filled.Shield,
                    contentDescription = null,
                    tint = glass.bronze,
                    modifier = Modifier.size(22.dp)
                )
                Column {
                    Text(
                        text = "Multi-Match Edge & Risk Scanner",
                        style = MaterialTheme.typography.titleSmall,
                        color = glass.textPrimary
                    )
                    Text(
                        text = "Combine 2–5 of $fixtureCount fixtures to audit variance & correlation",
                        style = MaterialTheme.typography.bodySmall,
                        color = glass.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            GlassPill(
                text = "SCAN",
                color = glass.accent,
                softBg = glass.accentSoft
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SlipScannerBottomSheet(
    fixtures: List<MatchFixture>,
    forecasts: Map<String, FullMatchForecast>,
    weatherByFixture: Map<String, MatchWeatherInfo>,
    calibration: AdaptiveCalibrationParams,
    onDismiss: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val glass = LocalEfisGlass.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val candidateFixtures = remember(fixtures, forecasts) {
        fixtures
            .filter { forecasts.containsKey(it.id) }
            .sortedByDescending { fix ->
                val fc = forecasts[fix.id]!!
                IntelligenceEnhancements.buildVerdictSummary(fix, fc, null).readabilityScore
            }
    }

    val selectedIds = remember {
        mutableStateListOf<String>().apply {
            addAll(candidateFixtures.take(3).map { it.id })
        }
    }
    var conservativeMode by remember { mutableStateOf(false) }

    val selectedFixtures = remember(candidateFixtures, selectedIds.toList()) {
        candidateFixtures.filter { it.id in selectedIds }
    }
    val report = remember(selectedFixtures, forecasts, weatherByFixture, conservativeMode) {
        SlipScannerEngine.scan(
            selectedFixtures = selectedFixtures,
            forecasts = forecasts,
            weatherByFixture = weatherByFixture,
            useConservativeMode = conservativeMode
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = glass.glassFillFloating
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp),
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Multi-Match Edge Scanner",
                            style = MaterialTheme.typography.headlineSmall,
                            color = glass.textPrimary
                        )
                        Text(
                            "Select 2–5 matches · Zero extra API calls",
                            style = MaterialTheme.typography.bodySmall,
                            color = glass.textSecondary
                        )
                    }
                    val gradeColor = when (report.riskGrade) {
                        "LOW VARIANCE" -> glass.live
                        "HIGH VOLATILITY", "VOLATILE" -> glass.danger
                        else -> glass.bronze
                    }
                    GlassPill(
                        text = report.riskGrade,
                        color = gradeColor,
                        softBg = gradeColor.copy(alpha = 0.14f)
                    )
                }
            }

            // Combined summary metrics
            item {
                GlassCard(elevation = GlassElevation.ELEVATED, accentRim = true, padding = PaddingValues(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("COMBINED HIT PROB", style = MaterialTheme.typography.labelSmall, color = glass.textSubtle)
                            Text(
                                text = String.format(Locale.US, "%.1f%%", report.combinedProbability * 100),
                                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (report.combinedProbability >= 0.38) glass.live else glass.accent
                            )
                        }
                        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("LEGS", style = MaterialTheme.typography.labelSmall, color = glass.textSubtle)
                            Text(
                                "${report.legs.size}/5",
                                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                color = glass.textPrimary
                            )
                        }
                        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                            Text("AVG READABILITY", style = MaterialTheme.typography.labelSmall, color = glass.textSubtle)
                            Text(
                                "${report.avgReadability}%",
                                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                color = glass.bronze
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Conservative Floor Mode", style = MaterialTheme.typography.labelLarge, color = glass.textPrimary)
                            Text(
                                "Prefer Double Chance or Over 1.5 goal floors",
                                style = MaterialTheme.typography.bodySmall,
                                color = glass.textSecondary
                            )
                        }
                        Switch(
                            checked = conservativeMode,
                            onCheckedChange = { conservativeMode = it },
                            modifier = Modifier.testTag("slip_conservative_switch")
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(report.recommendation, style = MaterialTheme.typography.bodySmall, color = glass.accent)
                }
            }

            // Correlation & volatility warnings
            if (report.warnings.isNotEmpty()) {
                item {
                    GlassCard(warmTint = true, padding = PaddingValues(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = glass.warning, modifier = Modifier.size(16.dp))
                            Text("CORRELATION & RISK WARNINGS", style = MaterialTheme.typography.labelSmall, color = glass.warning)
                        }
                        Spacer(Modifier.height(6.dp))
                        report.warnings.forEach { warn ->
                            Text("• $warn", style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
                        }
                    }
                }
            }

            // Selected Legs Breakdown
            if (report.legs.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("SELECTED LEGS", style = MaterialTheme.typography.labelSmall, color = glass.textSubtle)
                        OutlinedButton(
                            onClick = {
                                val entries = report.legs.take(3).map {
                                    DailyBriefingEntry(it.fixture, it.forecast, it.verdict)
                                }
                                scope.launch {
                                    val res = PngReportCardExporter.renderAndShareDailyBriefCard(
                                        context,
                                        entries,
                                        calibration,
                                        saveToGallery = false
                                    )
                                    onFeedback(res.getOrElse { "Export failed: ${it.localizedMessage ?: "Error"}" })
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            modifier = Modifier.height(48.dp).testTag("export_slip_png_button")
                        ) {
                            Icon(Icons.Filled.Image, contentDescription = null, tint = glass.accent, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Share PNG", style = MaterialTheme.typography.labelSmall, color = glass.accent)
                        }
                    }
                }
                items(report.legs, key = { "leg_${it.fixture.id}" }) { leg ->
                    GlassCard(padding = PaddingValues(11.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "${leg.fixture.homeTeam.shortName} vs ${leg.fixture.awayTeam.shortName}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = glass.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${leg.marketLabel} · ${(leg.marketProb * 100).toInt()}%",
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (leg.isHighRisk) glass.warning else glass.live
                                )
                                leg.riskReason?.let { reason ->
                                    Text(reason, style = MaterialTheme.typography.labelSmall, color = glass.danger)
                                }
                            }
                            GlassPill(
                                text = "READ ${leg.verdict.readabilityScore}%",
                                color = if (leg.isHighRisk) glass.warning else glass.accent,
                                softBg = (if (leg.isHighRisk) glass.warning else glass.accent).copy(alpha = 0.14f)
                            )
                        }
                    }
                }
            }

            // Pick/Toggle Fixtures from Slate
            item {
                HorizontalDivider(color = glass.divider.copy(alpha = 0.5f))
                Spacer(Modifier.height(6.dp))
                Text("TAP FIXTURES TO ADD / REMOVE (MAX 5)", style = MaterialTheme.typography.labelSmall, color = glass.textSubtle)
            }
            items(candidateFixtures.take(15), key = { "pick_${it.id}" }) { fix ->
                val isSelected = fix.id in selectedIds
                val fc = forecasts[fix.id]
                GlassCard(
                    onClick = {
                        if (isSelected) {
                            selectedIds.remove(fix.id)
                        } else if (selectedIds.size < 5) {
                            selectedIds.add(fix.id)
                        } else {
                            onFeedback("Maximum 5 matches per edge scan.")
                        }
                    },
                    warmTint = isSelected,
                    accentRim = isSelected,
                    padding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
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
                            Text(
                                "${fix.competitionName} · O2.5 ${((fc?.over25Prob ?: 0.0) * 100).toInt()}%",
                                style = MaterialTheme.typography.bodySmall,
                                color = glass.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = if (isSelected) Icons.Filled.CheckCircle else Icons.Filled.AddCircleOutline,
                            contentDescription = if (isSelected) "Remove match from slip" else "Add match to slip",
                            tint = if (isSelected) glass.live else glass.textSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            item {
                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = glass.accent, contentColor = glass.onAccent),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Done", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                }
            }
        }
    }
}
