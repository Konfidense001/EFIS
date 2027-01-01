package com.example.ui.screens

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.MatchFixture
import com.example.data.model.PredictionAuditRecord
import com.example.engine.AuditMetricsSummary
import com.example.ui.CloudListState
import com.example.ui.EfisMainState
import com.example.ui.components.EmptyIntelligenceState
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassFilterChip
import com.example.ui.components.GlassPill
import com.example.ui.components.MetricTile
import com.example.ui.components.SectionHeader
import com.example.ui.theme.LocalEfisGlass
import java.util.Locale

@Composable
fun PredictionHistoryScreen(
    auditsState: CloudListState<List<PredictionAuditRecord>>,
    auditSummary: AuditMetricsSummary,
    availableFixtures: List<MatchFixture>,
    onSettleAudit: (PredictionAuditRecord, Int, Int) -> Unit,
    onAutoVerify: (PredictionAuditRecord) -> Unit,
    onDeletePending: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    var settleTarget by remember { mutableStateOf<PredictionAuditRecord?>(null) }
    var homeInput by remember { mutableStateOf("") }
    var awayInput by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text("Prediction History", style = MaterialTheme.typography.headlineLarge, color = glass.textPrimary)
                Text("Engine H immutable audit ledger · Post-match records are locked permanently", style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
            }
        }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile("Locked", "${auditSummary.totalPredictions}", "${auditSummary.pendingCount} pending", glass.bronze, Modifier.weight(1f), warmTint = true)
                MetricTile("Audited", "${auditSummary.auditedCount}", "Immutable", glass.live, Modifier.weight(1f))
                MetricTile("Mean Brier", auditSummary.meanBrierScore?.let { String.format(Locale.US, "%.3f", it) } ?: "—", "Verified", glass.accent, Modifier.weight(1f))
            }
        }

        when (auditsState) {
            is CloudListState.Loading -> {
                item {
                    GlassCard { Text("Loading immutable audit records...", style = MaterialTheme.typography.bodyMedium, color = glass.textSecondary) }
                }
            }
            is CloudListState.Error -> {
                item {
                    EmptyIntelligenceState(
                        icon = Icons.Filled.History,
                        title = "Audit Ledger Error",
                        message = auditsState.message
                    )
                }
            }
            is CloudListState.Success -> {
                val records = auditsState.data
                if (records.isEmpty()) {
                    item {
                        EmptyIntelligenceState(
                            icon = Icons.Filled.Lock,
                            title = "No Locked Predictions Yet",
                            message = "Open any fixture and tap 'Lock Audit' before kickoff to record an immutable snapshot with model version, probabilities, and data inputs."
                        )
                    }
                } else {
                    items(records, key = { it.id }) { audit ->
                        GlassCard(accentRim = audit.isAudited, warmTint = !audit.isAudited, padding = PaddingValues(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(audit.competitionName.uppercase(), style = MaterialTheme.typography.labelSmall, color = glass.textSubtle)
                                GlassPill(
                                    text = if (audit.isAudited) "AUDITED · LOCKED" else "PENDING",
                                    color = if (audit.isAudited) glass.live else glass.bronze,
                                    softBg = if (audit.isAudited) glass.liveSoft else glass.bronzeSoft
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text("${audit.homeTeam} vs ${audit.awayTeam}", style = MaterialTheme.typography.titleMedium, color = glass.textPrimary)
                            Text(
                                String.format(
                                    Locale.US,
                                    "Snapshot: H %.1f%% · D %.1f%% · A %.1f%% | xG %.2f–%.2f",
                                    audit.probHome * 100, audit.probDraw * 100, audit.probAway * 100,
                                    audit.expectedHomeGoals, audit.expectedAwayGoals
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = glass.textSecondary
                            )
                            Text("Model: ${audit.modelVersion} · ${audit.confidenceTier}", style = MaterialTheme.typography.bodySmall, color = glass.textSubtle)
                            Spacer(Modifier.height(8.dp))
                            if (audit.isAudited) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(
                                        "Final: ${audit.actualHomeScore ?: 0}–${audit.actualAwayScore ?: 0} (${audit.predictionError})",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = if (audit.predictionError == "CORRECT") glass.live else glass.danger
                                    )
                                    Text(
                                        "Brier ${String.format(Locale.US, "%.3f", audit.brierScore ?: 0.0)} · LogLoss ${String.format(Locale.US, "%.3f", audit.logLoss ?: 0.0)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = glass.cyan
                                    )
                                }
                            } else {
                                val feedMatch = availableFixtures.firstOrNull {
                                    it.id == audit.fixtureId && it.isCompleted && it.homeScore != null && it.awayScore != null
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (feedMatch != null) {
                                        OutlinedButton(
                                            onClick = { onAutoVerify(audit) },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.fillMaxWidth().height(48.dp)
                                        ) {
                                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = glass.live)
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                "Auto-Verify Feed Score (${feedMatch.homeScore}–${feedMatch.awayScore})",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = glass.live
                                            )
                                        }
                                    }
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Button(
                                            onClick = {
                                                homeInput = ""
                                                awayInput = ""
                                                settleTarget = audit
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = glass.accent, contentColor = glass.onAccent),
                                            modifier = Modifier.weight(1f).height(48.dp)
                                        ) {
                                            Icon(Icons.Filled.CheckCircle, contentDescription = null)
                                            Spacer(Modifier.width(6.dp))
                                            Text("Settle Score", style = MaterialTheme.typography.labelMedium)
                                        }
                                        IconButton(onClick = { onDeletePending(audit.id) }) {
                                            Icon(Icons.Filled.Delete, contentDescription = "Remove pending draft", tint = glass.textSecondary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    settleTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { settleTarget = null },
            title = { Text("Permanent Audit Settlement") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Enter verified final score for ${target.homeTeam} vs ${target.awayTeam}. Once audited, Firestore security rules lock this record permanently.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = homeInput,
                            onValueChange = { if (it.all(Char::isDigit) && it.length <= 2) homeInput = it },
                            label = { Text("Home") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = awayInput,
                            onValueChange = { if (it.all(Char::isDigit) && it.length <= 2) awayInput = it },
                            label = { Text("Away") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val h = homeInput.toIntOrNull()
                        val a = awayInput.toIntOrNull()
                        if (h != null && a != null) {
                            onSettleAudit(target, h, a)
                            settleTarget = null
                        }
                    }
                ) { Text("Lock Forever") }
            },
            dismissButton = {
                TextButton(onClick = { settleTarget = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun SettingsScreen(
    state: EfisMainState,
    userEmail: String?,
    isDarkTheme: Boolean,
    onToggleTheme: (Boolean) -> Unit,
    onToggleAnalystMode: (Boolean) -> Unit = {},
    onToggleSmartAlerts: (Boolean) -> Unit = {},
    onToggleBudgetTurbo: (Boolean) -> Unit = {},
    onSetMonteCarlo: (Int) -> Unit,
    onOpenApiConnections: () -> Unit = {},
    onSignOut: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text("Settings", style = MaterialTheme.typography.headlineLarge, color = glass.textPrimary)
                Text("Terminal theme, engine tuning & feed health diagnostics", style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
            }
        }
        item {
            GlassCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Liquid-Glass Dark Mode", style = MaterialTheme.typography.titleSmall, color = glass.textPrimary)
                        Text("Switch between Pitch-Black Cyan and Platinum Light glass", style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
                    }
                    Switch(
                        checked = isDarkTheme,
                        onCheckedChange = onToggleTheme,
                        modifier = Modifier.testTag("settings_theme_switch")
                    )
                }
                HorizontalDivider(color = glass.divider, modifier = Modifier.padding(vertical = 10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Analyst Detail Mode", style = MaterialTheme.typography.titleSmall, color = glass.textPrimary)
                        Text("Show model disagreement weights & deep statistical diagnostics by default", style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
                    }
                    Switch(
                        checked = state.isAnalystMode,
                        onCheckedChange = onToggleAnalystMode,
                        modifier = Modifier.testTag("settings_analyst_switch")
                    )
                }
                HorizontalDivider(color = glass.divider, modifier = Modifier.padding(vertical = 10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Smart Watchlist Alerts", style = MaterialTheme.typography.titleSmall, color = glass.textPrimary)
                        Text("Highlight followed club kickoffs, lineup drops & high-divergence shifts", style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
                    }
                    Switch(
                        checked = state.smartAlertsEnabled,
                        onCheckedChange = onToggleSmartAlerts,
                        modifier = Modifier.testTag("settings_alerts_switch")
                    )
                }
                HorizontalDivider(color = glass.divider, modifier = Modifier.padding(vertical = 10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Budget / Low-RAM Turbo Mode", style = MaterialTheme.typography.titleSmall, color = glass.textPrimary)
                        Text("Caps simulations at 1.5k trials, pauses background polling & disables glow shaders", style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
                    }
                    Switch(
                        checked = state.budgetTurboMode,
                        onCheckedChange = onToggleBudgetTurbo,
                        modifier = Modifier.testTag("settings_turbo_mode_switch")
                    )
                }
            }
        }
        item {
            GlassCard(onClick = onOpenApiConnections, warmTint = true) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("API Connections & Live Ping", style = MaterialTheme.typography.titleSmall, color = glass.textPrimary)
                        Text("Add API keys, toggle feeds ON/OFF & verify live red→green status", style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
                    }
                    Text("Open →", style = MaterialTheme.typography.labelLarge, color = glass.accent)
                }
            }
        }
        item {
            SectionHeader(
                "Monte Carlo Simulation Depth",
                if (state.budgetTurboMode) "Turbo Mode active: effective depth capped at 1,500 trials" else "Higher iterations reduce sampling variance"
            )
            Spacer(Modifier.height(6.dp))
            GlassCard(warmTint = true) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1000, 5000, 10000, 20000).forEach { count ->
                        GlassFilterChip(
                            label = "${count / 1000}k",
                            selected = state.monteCarloIterations == count,
                            onClick = { onSetMonteCarlo(count) }
                        )
                    }
                }
            }
        }
        item {
            SectionHeader("Data Feed Health Monitor", "Live HTTP diagnostics per competition")
            Spacer(Modifier.height(6.dp))
            GlassCard(padding = PaddingValues(12.dp)) {
                if (state.feedHealth.isEmpty()) {
                    Text("No sync telemetry recorded yet.", style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
                } else {
                    state.feedHealth.forEachIndexed { idx, h ->
                        if (idx > 0) HorizontalDivider(color = glass.divider.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 6.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(h.competitionName, style = MaterialTheme.typography.titleSmall, color = glass.textPrimary)
                                Text(h.statusMessage, style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
                            }
                            GlassPill(
                                text = if (h.isHealthy) "${h.httpCode ?: 200} · ${h.latencyMs}ms" else "ERR ${h.httpCode ?: "-"}",
                                color = if (h.isHealthy) glass.live else glass.danger,
                                softBg = if (h.isHealthy) glass.liveSoft else glass.dangerSoft
                            )
                        }
                    }
                }
            }
        }
        item {
            GlassCard(warmTint = true) {
                Text("Account & Integrity", style = MaterialTheme.typography.titleSmall, color = glass.textPrimary)
                Spacer(Modifier.height(4.dp))
                Text(
                    when {
                        !userEmail.isNullOrBlank() -> userEmail
                        onSignOut != null -> "Signed in with Google"
                        else -> "Standalone Local Mode (On-device persistence active)"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = glass.textSecondary
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "EFIS is strictly an analytical football intelligence terminal. Zero betting, odds, wagers, or fabricated metrics.",
                    style = MaterialTheme.typography.bodySmall,
                    color = glass.textSubtle
                )
                if (onSignOut != null) {
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = onSignOut,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("sign_out_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Sign Out")
                    }
                }
            }
        }
    }
}
