package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.example.data.providers.MatchWeatherInfo
import com.example.engine.AdaptiveCalibrationParams
import com.example.engine.AuditMetricsSummary
import com.example.engine.FullMatchForecast
import com.example.engine.MatchEventScanSummary
import com.example.engine.MatchVerdictSummary
import com.example.engine.MissDiagnosis
import com.example.engine.SelfLearningEvaluationReport
import com.example.export.DailyBriefingEntry
import com.example.export.PngReportCardExporter
import com.example.ui.AiBriefingState
import com.example.ui.theme.LocalEfisGlass
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun DailyBriefingCard(
    entries: List<DailyBriefingEntry>,
    calibration: AdaptiveCalibrationParams,
    isCachedSnapshot: Boolean,
    watchedCount: Int,
    onSelectFixture: (MatchFixture) -> Unit,
    onFeedback: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showExportSheet by remember { mutableStateOf(false) }

    GlassCard(
        elevation = GlassElevation.ELEVATED,
        padding = PaddingValues(14.dp),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("DAILY TOP-3 DIGEST", style = MaterialTheme.typography.labelSmall, color = glass.accent)
                    if (isCachedSnapshot) {
                        GlassPill("CACHED", glass.warning, glass.warning.copy(alpha = 0.14f))
                    } else {
                        GlassPill("LIVE", glass.live, glass.liveSoft)
                    }
                }
                Text(
                    if (watchedCount > 0) "Top ${entries.size} clearest · $watchedCount pinned club(s)" else "Top ${entries.size} clearest matchups today",
                    style = MaterialTheme.typography.titleSmall,
                    color = glass.textPrimary
                )
            }
            OutlinedButton(
                onClick = { showExportSheet = true },
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier.height(48.dp).testTag("export_daily_png_button")
            ) {
                Icon(Icons.Filled.Image, contentDescription = null, tint = glass.accent, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp))
                Text("Top-3 PNG", style = MaterialTheme.typography.labelSmall, color = glass.accent)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            calibration.calibrationNote,
            style = MaterialTheme.typography.bodySmall,
            color = glass.textSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (entries.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            entries.take(3).forEachIndexed { idx, entry ->
                if (idx > 0) HorizontalDivider(color = glass.divider.copy(alpha = 0.4f), modifier = Modifier.padding(vertical = 5.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "${entry.fixture.homeTeam.shortName} vs ${entry.fixture.awayTeam.shortName}",
                            style = MaterialTheme.typography.labelLarge,
                            color = glass.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            entry.verdict.headline,
                            style = MaterialTheme.typography.bodySmall,
                            color = glass.textSubtle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = { onSelectFixture(entry.fixture) },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("READ ${entry.verdict.readabilityScore}%", style = MaterialTheme.typography.labelSmall, color = glass.live)
                    }
                }
            }
        }
    }

    if (showExportSheet) {
        ExportPngActionSheet(
            title = "Export Daily Briefing PNG",
            subtitle = "Crisp 1080×1520 frosted glass card ready to save or share.",
            onDismiss = { showExportSheet = false },
            onShare = {
                showExportSheet = false
                scope.launch {
                    val res = PngReportCardExporter.renderAndShareDailyBriefCard(context, entries, calibration, saveToGallery = false)
                    onFeedback(res.getOrElse { "Export failed: ${it.localizedMessage ?: "Error"}" })
                }
            },
            onSave = {
                showExportSheet = false
                scope.launch {
                    val res = PngReportCardExporter.renderAndShareDailyBriefCard(context, entries, calibration, saveToGallery = true)
                    onFeedback(res.getOrElse { "Save failed: ${it.localizedMessage ?: "Error"}" })
                }
            }
        )
    }
}

@Composable
fun MatchWeatherAndEnrichmentCard(
    weather: MatchWeatherInfo?,
    enrichmentSource: String?,
    restHomeLabel: String?,
    restAwayLabel: String?,
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    GlassCard(padding = PaddingValues(13.dp), modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Filled.Cloud, contentDescription = null, tint = glass.cyan, modifier = Modifier.size(16.dp))
                Text("REAL-WORLD MATCH CONTEXT", style = MaterialTheme.typography.labelSmall, color = glass.cyan)
            }
            if (enrichmentSource != null) {
                GlassPill(enrichmentSource, glass.live, glass.liveSoft, dotColor = glass.live)
            } else {
                GlassPill("OPEN-METEO", glass.accent, glass.accentSoft)
            }
        }
        Spacer(Modifier.height(8.dp))
        if (weather != null) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "${weather.conditionLabel} · ${weather.temperatureC.toInt()}°C",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = glass.textPrimary
                )
                Text(
                    "Wind ${weather.windSpeedKmh.toInt()} km/h · Rain ${String.format(Locale.US, "%.1f", weather.precipitationMm)}mm · ${weather.humidityPct}% RH",
                    style = MaterialTheme.typography.bodySmall,
                    color = glass.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(3.dp))
            Text("${weather.locationLabel}: ${weather.impactNote}", style = MaterialTheme.typography.bodySmall, color = glass.textSubtle)
        } else {
            Text("Stadium weather unavailable or venue not published by feed.", style = MaterialTheme.typography.bodySmall, color = glass.textSubtle)
        }
        if (restHomeLabel != null || restAwayLabel != null) {
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                restHomeLabel?.let { Text("Home: $it", style = MaterialTheme.typography.labelSmall, color = glass.bronze) }
                restAwayLabel?.let { Text("Away: $it", style = MaterialTheme.typography.labelSmall, color = glass.bronze) }
            }
        }
    }
}

@Composable
fun ExportMatchPngButton(
    fixture: MatchFixture,
    forecast: FullMatchForecast,
    verdict: MatchVerdictSummary,
    eventScan: MatchEventScanSummary,
    weather: MatchWeatherInfo?,
    onFeedback: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showSheet by remember { mutableStateOf(false) }

    OutlinedButton(
        onClick = { showSheet = true },
        shape = RoundedCornerShape(16.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
        modifier = modifier.height(48.dp).testTag("export_match_png_button")
    ) {
        Icon(Icons.Filled.Image, contentDescription = "Export PNG report card", tint = glass.textPrimary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(5.dp))
        Text("PNG", style = MaterialTheme.typography.labelLarge, color = glass.textPrimary)
    }

    if (showSheet) {
        ExportPngActionSheet(
            title = "Match PNG Report Card",
            subtitle = "${fixture.homeTeam.shortName} vs ${fixture.awayTeam.shortName} · 1080×1520 frosted glass image",
            onDismiss = { showSheet = false },
            onShare = {
                showSheet = false
                scope.launch {
                    val res = PngReportCardExporter.renderAndShareMatchCard(context, fixture, forecast, verdict, eventScan, weather, saveToGallery = false)
                    onFeedback(res.getOrElse { "Share failed: ${it.localizedMessage ?: "Error"}" })
                }
            },
            onSave = {
                showSheet = false
                scope.launch {
                    val res = PngReportCardExporter.renderAndShareMatchCard(context, fixture, forecast, verdict, eventScan, weather, saveToGallery = true)
                    onFeedback(res.getOrElse { "Save failed: ${it.localizedMessage ?: "Error"}" })
                }
            }
        )
    }
}

@Composable
fun GroundedAiAssistantCard(
    aiState: AiBriefingState,
    onAskFollowUp: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    var question by remember { mutableStateOf("") }
    val quickPrompts = listOf(
        "What could flip this?",
        "How does weather affect tempo?",
        "Why do models disagree?"
    )

    GlassCard(accentRim = true, modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = glass.accent, modifier = Modifier.size(18.dp))
            Text("GROUNDED AI ANALYST", style = MaterialTheme.typography.labelSmall, color = glass.accent)
        }
        Spacer(Modifier.height(8.dp))
        when (aiState) {
            is AiBriefingState.Idle -> Text(
                "Tap AI Brief above or ask a focused follow-up question below — answers stay grounded strictly in verified EFIS data.",
                style = MaterialTheme.typography.bodySmall,
                color = glass.textSecondary
            )
            is AiBriefingState.Loading -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = glass.accent)
                Text("Synthesizing verified telemetry...", style = MaterialTheme.typography.bodyMedium, color = glass.textSecondary)
            }
            is AiBriefingState.Streaming -> Text(aiState.text, style = MaterialTheme.typography.bodyMedium, color = glass.textPrimary)
            is AiBriefingState.Success -> Text(aiState.text, style = MaterialTheme.typography.bodyMedium, color = glass.textPrimary)
            is AiBriefingState.Error -> Text(aiState.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            quickPrompts.forEach { q ->
                GlassFilterChip(label = q, selected = false, onClick = { onAskFollowUp(q) })
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = question,
                onValueChange = { question = it },
                singleLine = true,
                placeholder = { Text("Ask about this match...") },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = glass.glassBorderTop,
                    unfocusedBorderColor = glass.glassBorderMid,
                    focusedTextColor = glass.textPrimary,
                    unfocusedTextColor = glass.textPrimary
                ),
                modifier = Modifier.weight(1f).testTag("ai_followup_input")
            )
            IconButton(
                onClick = {
                    val trimmed = question.trim()
                    if (trimmed.isNotEmpty()) {
                        onAskFollowUp(trimmed)
                        question = ""
                    }
                },
                enabled = aiState !is AiBriefingState.Loading && question.isNotBlank(),
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (question.isNotBlank()) glass.accent else glass.glassFillElevated)
                    .border(1.dp, glass.glassBorderMid, RoundedCornerShape(14.dp))
                    .testTag("ai_followup_send_button")
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Ask follow-up question",
                    tint = if (question.isNotBlank()) Color(0xFF030506) else glass.textSubtle,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun SelfCalibrationAndMissesCard(
    summary: AuditMetricsSummary,
    report: SelfLearningEvaluationReport,
    calibration: AdaptiveCalibrationParams,
    missDiagnoses: List<MissDiagnosis>,
    onFeedback: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showSheet by remember { mutableStateOf(false) }

    GlassCard(warmTint = true, modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Filled.Verified, contentDescription = null, tint = if (calibration.isActive) glass.live else glass.bronze, modifier = Modifier.size(17.dp))
                Text("SELF-CALIBRATION LOOP", style = MaterialTheme.typography.labelSmall, color = if (calibration.isActive) glass.live else glass.bronze)
            }
            OutlinedButton(
                onClick = { showSheet = true },
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier.height(48.dp).testTag("export_audit_png_button")
            ) {
                Icon(Icons.Filled.Image, contentDescription = null, tint = glass.accent, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("PNG Report", style = MaterialTheme.typography.labelSmall, color = glass.accent)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(calibration.calibrationNote, style = MaterialTheme.typography.bodySmall, color = glass.textPrimary)

        if (missDiagnoses.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = glass.divider.copy(alpha = 0.5f))
            Spacer(Modifier.height(8.dp))
            Text("WHY WE MISSED (LATEST AUDITS)", style = MaterialTheme.typography.labelSmall, color = glass.danger)
            Spacer(Modifier.height(6.dp))
            missDiagnoses.take(4).forEach { m ->
                Column(modifier = Modifier.padding(vertical = 3.dp)) {
                    Text("${m.matchLabel} · ${m.tag.replace("_", " ")}", style = MaterialTheme.typography.labelMedium, color = glass.textPrimary)
                    Text(m.explanation, style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
                }
            }
        }
    }

    if (showSheet) {
        ExportPngActionSheet(
            title = "Export Performance PNG Report",
            subtitle = "Includes Brier score, Log Loss, ECE, drift status & league breakdown.",
            onDismiss = { showSheet = false },
            onShare = {
                showSheet = false
                scope.launch {
                    val res = PngReportCardExporter.renderAndShareAuditCard(context, summary, report, calibration, saveToGallery = false)
                    onFeedback(res.getOrElse { "Share failed: ${it.localizedMessage ?: "Error"}" })
                }
            },
            onSave = {
                showSheet = false
                scope.launch {
                    val res = PngReportCardExporter.renderAndShareAuditCard(context, summary, report, calibration, saveToGallery = true)
                    onFeedback(res.getOrElse { "Save failed: ${it.localizedMessage ?: "Error"}" })
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExportPngActionSheet(
    title: String,
    subtitle: String,
    onDismiss: () -> Unit,
    onShare: () -> Unit,
    onSave: () -> Unit
) {
    val glass = LocalEfisGlass.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = glass.glassFillFloating
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(title, style = MaterialTheme.typography.headlineSmall, color = glass.textPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onShare,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = glass.accent, contentColor = Color(0xFF030506)),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("png_sheet_share_button")
            ) {
                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(8.dp))
                Text("Share PNG Card", style = MaterialTheme.typography.labelLarge)
            }
            OutlinedButton(
                onClick = onSave,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("png_sheet_save_button")
            ) {
                Icon(Icons.Filled.Download, contentDescription = null, tint = glass.live, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(8.dp))
                Text("Save to Pictures/EFIS", style = MaterialTheme.typography.labelLarge, color = glass.live)
            }
            Spacer(Modifier.height(18.dp))
        }
    }
}
