package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.providers.ApiConnectionState
import com.example.data.providers.ApiPingStatus
import com.example.data.providers.ApiPingVerifier
import com.example.data.providers.ApiProviderCatalog
import com.example.data.providers.EfisSystemLogger
import com.example.security.ApiCredentialStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ApiConnectionsViewModel(
    private val credentialStore: ApiCredentialStore
) : ViewModel() {

    private val _connections = MutableStateFlow(
        ApiProviderCatalog.slots.map { ApiConnectionState(spec = it) }
    )
    val connections: StateFlow<List<ApiConnectionState>> = _connections.asStateFlow()

    init {
        loadSavedConfigs()
    }

    private fun loadSavedConfigs() {
        viewModelScope.launch {
            val loaded = ApiProviderCatalog.slots.map { spec ->
                val stored = credentialStore.loadConfig(spec.id, spec.defaultEnabled)
                val hasKey = stored.apiKey.isNotBlank()
                ApiConnectionState(
                    spec = spec,
                    hasStoredKey = hasKey,
                    maskedKeyPreview = ApiProviderCatalog.maskKey(stored.apiKey),
                    storedEndpoint = stored.customEndpoint,
                    enabled = stored.enabled,
                    pingStatus = ApiPingStatus.OFF,
                    verificationNote = when {
                        spec.requiresKey && !hasKey && stored.customEndpoint.isBlank() ->
                            "Add API key, toggle ON, and tap Ping to verify."
                        stored.enabled -> "Tap Ping & Verify to check live connection."
                        else -> "Currently OFF. Toggle ON or tap Ping to verify."
                    }
                )
            }
            _connections.value = loaded
        }
    }

    fun saveCredential(providerId: String, apiKey: String, customEndpoint: String) {
        val spec = ApiProviderCatalog.slots.firstOrNull { it.id == providerId } ?: return
        viewModelScope.launch {
            val existing = credentialStore.loadConfig(providerId, spec.defaultEnabled)
            val finalKey = if (apiKey.isNotBlank()) apiKey.trim() else existing.apiKey
            val finalUrl = if (customEndpoint.isNotBlank()) customEndpoint.trim() else existing.customEndpoint
            credentialStore.saveCredential(providerId, finalKey, finalUrl)
            credentialStore.setEnabled(providerId, true)

            _connections.update { list ->
                list.map { c ->
                    if (c.spec.id == providerId) {
                        c.copy(
                            hasStoredKey = finalKey.isNotBlank(),
                            maskedKeyPreview = ApiProviderCatalog.maskKey(finalKey),
                            storedEndpoint = finalUrl,
                            enabled = true,
                            pingStatus = ApiPingStatus.OFF,
                            verificationNote = "Encrypted key saved — verifying connection..."
                        )
                    } else c
                }
            }
            // Never log the key itself — only provider ID
            EfisSystemLogger.info("API_VAULT", "Saved encrypted credential for ${spec.displayName}")
            pingProvider(providerId)
        }
    }

    fun toggleEnabled(providerId: String, enabled: Boolean) {
        val spec = ApiProviderCatalog.slots.firstOrNull { it.id == providerId } ?: return
        viewModelScope.launch {
            credentialStore.setEnabled(providerId, enabled)
            _connections.update { list ->
                list.map { c ->
                    if (c.spec.id == providerId) {
                        c.copy(
                            enabled = enabled,
                            pingStatus = if (!enabled) ApiPingStatus.OFF else c.pingStatus,
                            verificationNote = if (!enabled) {
                                "Turned OFF by user."
                            } else if (c.spec.requiresKey && !c.hasStoredKey && c.storedEndpoint.isBlank()) {
                                "Toggle is ON, but no key is saved yet — add key and ping."
                            } else {
                                "Checking live connection..."
                            }
                        )
                    } else c
                }
            }
            if (enabled) {
                val stored = credentialStore.loadConfig(providerId, spec.defaultEnabled)
                if (!spec.requiresKey || stored.apiKey.isNotBlank() || stored.customEndpoint.isNotBlank()) {
                    pingProvider(providerId)
                }
            }
        }
    }

    fun pingProvider(providerId: String) {
        val spec = ApiProviderCatalog.slots.firstOrNull { it.id == providerId } ?: return
        viewModelScope.launch {
            val stored = credentialStore.loadConfig(providerId, spec.defaultEnabled)
            _connections.update { list ->
                list.map { c ->
                    if (c.spec.id == providerId) {
                        c.copy(pingStatus = ApiPingStatus.TESTING, verificationNote = "Running live HTTPS verification ping...")
                    } else c
                }
            }
            val result = ApiPingVerifier.ping(spec, stored.apiKey, stored.customEndpoint)
            if (result.isLiveVerified && !stored.enabled) {
                credentialStore.setEnabled(providerId, true)
            }
            _connections.update { list ->
                list.map { c ->
                    if (c.spec.id == providerId) {
                        c.copy(
                            enabled = if (result.isLiveVerified) true else c.enabled,
                            pingStatus = if (result.isLiveVerified) ApiPingStatus.LIVE_VERIFIED else ApiPingStatus.ERROR_FAILED,
                            httpCode = result.httpCode,
                            latencyMs = result.latencyMs,
                            lastPingUtc = result.checkedUtc,
                            verificationNote = result.message,
                            planOrQuota = result.planOrQuota
                        )
                    } else c
                }
            }
            EfisSystemLogger.info(
                "API_PING",
                "${spec.displayName}: ${if (result.isLiveVerified) "LIVE" else "FAIL"} HTTP=${result.httpCode ?: "-"} ${result.latencyMs}ms"
            )
        }
    }

    fun pingAllEnabled() {
        val enabledIds = _connections.value.filter { it.enabled }.map { it.spec.id }
        enabledIds.forEach { pingProvider(it) }
    }

    fun clearCredential(providerId: String) {
        val spec = ApiProviderCatalog.slots.firstOrNull { it.id == providerId } ?: return
        viewModelScope.launch {
            credentialStore.clearCredential(providerId)
            _connections.update { list ->
                list.map { c ->
                    if (c.spec.id == providerId) {
                        c.copy(
                            hasStoredKey = false,
                            maskedKeyPreview = "",
                            storedEndpoint = "",
                            enabled = false,
                            pingStatus = ApiPingStatus.OFF,
                            httpCode = null,
                            latencyMs = null,
                            planOrQuota = null,
                            verificationNote = "Saved key removed from encrypted vault."
                        )
                    } else c
                }
            }
            EfisSystemLogger.info("API_VAULT", "Removed saved credential for ${spec.displayName}")
        }
    }
}
