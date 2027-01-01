package com.example.ui.screens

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
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.providers.ProviderOperationalState
import com.example.data.providers.SystemLogEntry
import com.example.data.providers.SystemLogLevel
import com.example.engine.SelfLearningEvaluationReport
import com.example.ui.EfisMainState
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassPill
import com.example.ui.components.MetricTile
import com.example.ui.components.SectionHeader
import com.example.ui.theme.LocalEfisGlass
import java.util.Locale

@Composable
fun AdminDashboardScreen(
    state: EfisMainState,
    userEmail: String?,
    selfLearningReport: SelfLearningEvaluationReport,
    systemLogs: List<SystemLogEntry>,
    onRefreshHealth: () -> Unit,
    onResetCircuits: () -> Unit,
    onClearLogs: () -> Unit,
    onTriggerEvaluationCheck: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    val activeProviders = state.providerSnapshots.count { it.state == ProviderOperationalState.ACTIVE }
    val quality = state.dataQualityReport

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Admin Console", style = MaterialTheme.typography.headlineLarge, color = glass.textPrimary)
                        GlassPill("OPS", glass.accent, glass.accentSoft, glass.accent)
                    }
                    Text(
                        "Authenticated operator: ${userEmail ?: "Session user"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = glass.textSecondary
                    )
                }
                Icon(
                    imageVector = Icons.Filled.AdminPanelSettings,
                    contentDescription = "Admin operations console",
                    tint = glass.accent,
                    modifier = Modifier.size(28.dp)
                )
            }
        }

        // Security Notice Banner
        item {
            GlassCard(warmTint = true, accentRim = false, padding = PaddingValues(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Security, contentDescription = null, tint = glass.bronze, modifier = Modifier.size(18.dp))
                    Text("ZERO-EXPOSURE CREDENTIAL & RBAC NOTICE", style = MaterialTheme.typography.labelSmall, color = glass.bronze)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "No private third-party API keys are stored in this Android APK. Commercial providers (API-Football, Sportmonks, StatsBomb) and Python/FastAPI/PostgreSQL/Redis/MLflow retraining pipelines must run behind a protected server-side API gateway with RBAC claims.",
                    style = MaterialTheme.typography.bodySmall,
                    color = glass.textSecondary
                )
            }
        }

        // System KPIs
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile(
                    label = "Providers",
                    value = "$activeProviders/${state.providerSnapshots.size}",
                    caption = "Active feeds",
                    accent = if (activeProviders > 0) glass.live else MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "Data Quality",
                    value = quality?.let { "${it.qualityScorePercent}%" } ?: "—",
                    caption = "${quality?.conflicts?.size ?: 0} conflicts",
                    accent = glass.cyan,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "Model",
                    value = "v1.0",
                    caption = selfLearningReport.driftStatus.take(10),
                    accent = glass.accent,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Action Controls
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onRefreshHealth,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = glass.accent, contentColor = glass.onAccent),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("admin_refresh_button")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Poll Status", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = onResetCircuits,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("admin_reset_circuits_button")
                ) {
                    Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp), tint = glass.cyan)
                    Spacer(Modifier.width(6.dp))
                    Text("Reset Breakers", style = MaterialTheme.typography.labelMedium, color = glass.cyan)
                }
            }
        }

        // API Provider Adapters Matrix
        item {
            SectionHeader("Provider Integration Layer", "Circuit breakers, rate limits & credential status")
        }
        items(state.providerSnapshots, key = { it.providerId }) { p ->
            val pillColor = when (p.state) {
                ProviderOperationalState.ACTIVE -> glass.live
                ProviderOperationalState.DEGRADED -> glass.warning
                ProviderOperationalState.CIRCUIT_OPEN -> glass.danger
                ProviderOperationalState.MISSING_CREDENTIALS -> glass.bronze
                ProviderOperationalState.LICENSE_RESTRICTED -> glass.textSubtle
            }
            val pillBg = pillColor.copy(alpha = 0.16f)
            GlassCard(padding = PaddingValues(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(p.displayName, style = MaterialTheme.typography.titleSmall, color = glass.textPrimary)
                        Text("Circuit: ${p.circuitState} · ${if (p.rateLimitQuota > 0) "${p.rateLimitRemaining}/${p.rateLimitQuota} req/min" else "No quota allocated"}", style = MaterialTheme.typography.labelSmall, color = glass.textSecondary)
                    }
                    GlassPill(p.state.name.replace("_", " "), pillColor, pillBg)
                }
                Spacer(Modifier.height(6.dp))
                Text(p.note, style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
                if (!p.requiredSecretName.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text("Missing Secret: ${p.requiredSecretName}", style = MaterialTheme.typography.labelSmall, color = glass.accent)
                }
                if (p.lastLatencyMs != null || !p.lastSyncUtc.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Latency: ${p.lastLatencyMs ?: "—"}ms · UTC: ${p.lastSyncUtc ?: "—"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = glass.textSubtle
                    )
                }
            }
        }

        // Data Quality & Conflicts
        if (quality != null) {
            item {
                SectionHeader("Data Quality & Conflict Audit", "Cross-provider check (ESPN vs OpenLigaDB)")
                Spacer(Modifier.height(6.dp))
                GlassCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.HealthAndSafety, contentDescription = null, tint = glass.live, modifier = Modifier.size(18.dp))
                        Text("Quality Score: ${quality.qualityScorePercent}% · Evaluated ${quality.evaluatedAtUtc}", style = MaterialTheme.typography.labelMedium, color = glass.textPrimary)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Fixtures: ${quality.totalFixtures} · Missing live scores: ${quality.missingScoresOnLive} · Standings gaps: ${quality.missingStandingsTeams} · Telemetry missing: ${quality.missingTelemetryCount}",
                        style = MaterialTheme.typography.bodySmall,
                        color = glass.textSecondary
                    )
                    if (quality.conflicts.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text("CONFLICTS DETECTED (${quality.conflicts.size})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                        quality.conflicts.forEach { c ->
                            Text(
                                "• ${c.fixtureKey} (${c.field}): ${c.primarySource}=${c.primaryValue} vs ${c.secondarySource}=${c.secondaryValue}",
                                style = MaterialTheme.typography.bodySmall,
                                color = glass.textPrimary
                            )
                        }
                    }
                }
            }
        }

        // Model Versions & Retraining Gate
        item {
            SectionHeader("Model Registry & Retraining Gate", "Chronological validation required before promotion")
            Spacer(Modifier.height(6.dp))
            GlassCard(warmTint = true) {
                Text("Active Production: EFIS-v1.0-hybrid", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = glass.live)
                Spacer(Modifier.height(4.dp))
                Text(selfLearningReport.approvalGateStatus, style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
                Spacer(Modifier.height(6.dp))
                Text("Recurring Weakness: ${selfLearningReport.recurringWeakness}", style = MaterialTheme.typography.bodySmall, color = glass.textPrimary)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Uniform 3-way Brier baseline: ${String.format(Locale.US, "%.3f", selfLearningReport.uniformBaselineBrier)} · EFIS Brier: ${selfLearningReport.efisMeanBrier?.let { String.format(Locale.US, "%.3f", it) } ?: "N/A"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = glass.cyan
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onTriggerEvaluationCheck,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Run Chronological Drift Check", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        // Real System Logs
        item {
            SectionHeader(
                title = "System Diagnostics Log",
                subtitle = "${systemLogs.size} real runtime event(s)",
                actionLabel = if (systemLogs.isNotEmpty()) "Clear" else null,
                onAction = if (systemLogs.isNotEmpty()) onClearLogs else null
            )
            Spacer(Modifier.height(6.dp))
            GlassCard(padding = PaddingValues(12.dp)) {
                if (systemLogs.isEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.DeleteSweep, contentDescription = null, tint = glass.textSubtle, modifier = Modifier.size(16.dp))
                        Text("No diagnostic log events recorded in this session yet.", style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
                    }
                } else {
                    systemLogs.take(20).forEachIndexed { idx, log ->
                        if (idx > 0) HorizontalDivider(color = glass.divider.copy(alpha = 0.45f), modifier = Modifier.padding(vertical = 6.dp))
                        val lvlColor = when (log.level) {
                            SystemLogLevel.INFO -> glass.cyan
                            SystemLogLevel.WARN -> glass.warning
                            SystemLogLevel.ERROR -> MaterialTheme.colorScheme.error
                        }
                        Text(
                            text = "[${log.level.name}] ${log.component} · ${log.timestampUtc}",
                            style = MaterialTheme.typography.labelSmall,
                            color = lvlColor
                        )
                        Text(log.message, style = MaterialTheme.typography.bodySmall, color = glass.textPrimary)
                    }
                }
            }
        }
    }
}
