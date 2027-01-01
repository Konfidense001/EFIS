package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.NetworkPing
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.providers.ApiConnectionState
import com.example.data.providers.ApiPingStatus
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassElevation
import com.example.ui.components.GlassPill
import com.example.ui.components.MetricTile
import com.example.ui.theme.LocalEfisGlass

@Composable
fun ApiConnectionsScreen(
    connections: List<ApiConnectionState>,
    onSaveCredential: (providerId: String, apiKey: String, customEndpoint: String) -> Unit,
    onToggleEnabled: (providerId: String, enabled: Boolean) -> Unit,
    onPingProvider: (providerId: String) -> Unit,
    onPingAllEnabled: () -> Unit,
    onClearCredential: (providerId: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    val liveCount = remember(connections) { connections.count { it.enabled && it.pingStatus == ApiPingStatus.LIVE_VERIFIED } }
    val errorCount = remember(connections) { connections.count { it.pingStatus == ApiPingStatus.ERROR_FAILED || (!it.enabled && it.spec.requiresKey) } }
    val enabledCount = remember(connections) { connections.count { it.enabled } }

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
                    Text("API Connections", style = MaterialTheme.typography.headlineLarge, color = glass.textPrimary)
                    Text(
                        "Manage keys, toggle feeds ON/OFF & run live verification pings",
                        style = MaterialTheme.typography.bodySmall,
                        color = glass.textSecondary
                    )
                }
                OutlinedButton(
                    onClick = onPingAllEnabled,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.height(48.dp).testTag("ping_all_apis_button")
                ) {
                    Icon(Icons.Filled.NetworkPing, contentDescription = null, tint = glass.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Ping All", style = MaterialTheme.typography.labelMedium, color = glass.accent)
                }
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile("Live Verified", "$liveCount", "Green & working", glass.live, modifier = Modifier.weight(1f))
                MetricTile("Off / Issue", "$errorCount", "Red / needs key", glass.danger, warmTint = true, modifier = Modifier.weight(1f))
                MetricTile("Toggled On", "$enabledCount", "of ${connections.size} APIs", glass.accent, modifier = Modifier.weight(1f))
            }
        }

        item {
            GlassCard(warmTint = true, padding = PaddingValues(13.dp)) {
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Shield, contentDescription = null, tint = glass.bronze, modifier = Modifier.padding(top = 2.dp).size(18.dp))
                    Column {
                        Text("Encrypted On-Device Vault", style = MaterialTheme.typography.titleSmall, color = glass.textPrimary)
                        Text(
                            "Keys are encrypted with Android Keystore AES-256-GCM, never logged, and never synced to Firestore. Status turns green ONLY after a real HTTPS ping verifies your key. For public production releases, route commercial keys through a server proxy.",
                            style = MaterialTheme.typography.bodySmall,
                            color = glass.textSecondary
                        )
                    }
                }
            }
        }

        items(connections, key = { it.spec.id }) { conn ->
            ApiConnectionCard(
                conn = conn,
                onSaveCredential = onSaveCredential,
                onToggleEnabled = onToggleEnabled,
                onPingProvider = onPingProvider,
                onClearCredential = onClearCredential
            )
        }
    }
}

@Composable
private fun ApiConnectionCard(
    conn: ApiConnectionState,
    onSaveCredential: (String, String, String) -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit,
    onPingProvider: (String) -> Unit,
    onClearCredential: (String) -> Unit
) {
    val glass = LocalEfisGlass.current
    var keyDraft by remember(conn.spec.id) { mutableStateOf("") }
    var endpointDraft by remember(conn.spec.id, conn.storedEndpoint) { mutableStateOf(conn.storedEndpoint) }
    var showKey by remember { mutableStateOf(false) }

    val isLive = conn.enabled && conn.pingStatus == ApiPingStatus.LIVE_VERIFIED
    val isTesting = conn.pingStatus == ApiPingStatus.TESTING
    val targetStatusColor = when {
        isLive -> glass.live
        isTesting -> glass.warning
        else -> glass.danger
    }
    val statusColor by animateColorAsState(targetValue = targetStatusColor, label = "apiStatusColor")
    val statusLabel = when {
        isTesting -> "PINGING..."
        isLive -> "LIVE & WORKING"
        conn.pingStatus == ApiPingStatus.ERROR_FAILED -> "FAILED · INVALID"
        conn.enabled && conn.spec.requiresKey && !conn.hasStoredKey -> "NO KEY ADDED"
        conn.enabled -> "UNVERIFIED · PING"
        else -> "OFFLINE"
    }

    GlassCard(
        elevation = if (isLive) GlassElevation.ELEVATED else GlassElevation.SURFACE,
        padding = PaddingValues(15.dp)
    ) {
        // Header: Status indicator (RED -> GREEN) + Name + Toggle Switch
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(statusColor)
                        .border(2.dp, statusColor.copy(alpha = 0.35f), CircleShape)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        conn.spec.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = glass.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        conn.spec.category,
                        style = MaterialTheme.typography.labelSmall,
                        color = glass.textSubtle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Switch(
                checked = conn.enabled,
                onCheckedChange = { onToggleEnabled(conn.spec.id, it) },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = if (isLive) glass.live else glass.warning,
                    uncheckedThumbColor = glass.textPrimary,
                    uncheckedTrackColor = glass.danger.copy(alpha = 0.45f)
                ),
                modifier = Modifier.testTag("api_toggle_${conn.spec.id}")
            )
        }

        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassPill(
                text = statusLabel,
                color = statusColor,
                softBg = statusColor.copy(alpha = 0.14f),
                dotColor = statusColor
            )
            if (conn.latencyMs != null && conn.httpCode != null) {
                Text(
                    "HTTP ${conn.httpCode} · ${conn.latencyMs}ms",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = statusColor
                )
            } else if (conn.hasStoredKey) {
                Text(
                    "Saved: ${conn.maskedKeyPreview}",
                    style = MaterialTheme.typography.labelSmall,
                    color = glass.textSecondary
                )
            }
        }

        Spacer(Modifier.height(6.dp))
        Text(conn.spec.unlocksText, style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)

        if (conn.spec.requiresEndpoint) {
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = endpointDraft,
                onValueChange = { endpointDraft = it },
                singleLine = true,
                label = { Text("HTTPS Proxy URL") },
                placeholder = { Text(conn.spec.endpointHint) },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = glass.glassBorderTop,
                    unfocusedBorderColor = glass.glassBorderMid,
                    focusedTextColor = glass.textPrimary,
                    unfocusedTextColor = glass.textPrimary
                ),
                modifier = Modifier.fillMaxWidth().testTag("api_url_${conn.spec.id}")
            )
        }

        if (conn.spec.requiresKey) {
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = keyDraft,
                onValueChange = { keyDraft = it },
                singleLine = true,
                label = { Text(if (conn.hasStoredKey) "Replace API Key (encrypted)" else "Enter API Key") },
                placeholder = { Text(conn.spec.keyHint) },
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showKey = !showKey }) {
                        Icon(
                            imageVector = if (showKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = if (showKey) "Hide API key" else "Show API key",
                            tint = glass.textSecondary
                        )
                    }
                },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = glass.glassBorderTop,
                    unfocusedBorderColor = glass.glassBorderMid,
                    focusedTextColor = glass.textPrimary,
                    unfocusedTextColor = glass.textPrimary
                ),
                modifier = Modifier.fillMaxWidth().testTag("api_key_input_${conn.spec.id}")
            )
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (conn.spec.requiresKey) {
                Button(
                    onClick = {
                        onSaveCredential(conn.spec.id, keyDraft, endpointDraft)
                        keyDraft = ""
                    },
                    enabled = keyDraft.isNotBlank() || (conn.spec.requiresEndpoint && endpointDraft.isNotBlank()),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White.copy(alpha = if (glass.isDark) 0.16f else 0.90f),
                        contentColor = glass.textPrimary
                    ),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("api_save_${conn.spec.id}")
                ) {
                    Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Save", style = MaterialTheme.typography.labelLarge)
                }
            }
            Button(
                onClick = { onPingProvider(conn.spec.id) },
                enabled = !isTesting,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isLive) glass.live else glass.accent,
                    contentColor = Color(0xFF030506)
                ),
                modifier = Modifier.weight(1.2f).height(48.dp).testTag("api_ping_${conn.spec.id}")
            ) {
                if (isTesting) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color(0xFF030506))
                } else {
                    Icon(Icons.Filled.NetworkPing, contentDescription = null, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(5.dp))
                Text(if (isTesting) "Verifying" else "Ping & Verify", style = MaterialTheme.typography.labelLarge)
            }
            if (conn.hasStoredKey || conn.storedEndpoint.isNotBlank()) {
                IconButton(
                    onClick = {
                        keyDraft = ""
                        endpointDraft = ""
                        onClearCredential(conn.spec.id)
                    },
                    modifier = Modifier.testTag("api_clear_${conn.spec.id}")
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = "Remove saved key", tint = glass.danger)
                }
            }
        }

        HorizontalDivider(color = glass.divider, modifier = Modifier.padding(vertical = 10.dp))
        Text(conn.verificationNote, style = MaterialTheme.typography.bodySmall, color = statusColor)
        if (!conn.planOrQuota.isNullOrBlank() || !conn.lastPingUtc.isNullOrBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(
                listOfNotNull(
                    conn.planOrQuota?.let { "Plan: $it" },
                    conn.lastPingUtc?.let { "UTC: $it" }
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = glass.textSubtle
            )
        }
    }
}
