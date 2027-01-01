package com.example.data.providers

import com.example.data.network.EspnApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.net.InetAddress
import java.net.URI

enum class ApiPingStatus {
    OFF,
    TESTING,
    LIVE_VERIFIED,
    ERROR_FAILED
}

data class ApiProviderSlotSpec(
    val id: String,
    val displayName: String,
    val category: String,
    val unlocksText: String,
    val requiresKey: Boolean,
    val requiresEndpoint: Boolean = false,
    val defaultEnabled: Boolean = false,
    val keyHint: String = "Paste API key...",
    val endpointHint: String = "https://your-proxy.example.com/health"
)

data class ApiConnectionState(
    val spec: ApiProviderSlotSpec,
    val hasStoredKey: Boolean = false,
    val maskedKeyPreview: String = "",
    val storedEndpoint: String = "",
    val enabled: Boolean = spec.defaultEnabled,
    val pingStatus: ApiPingStatus = if (spec.defaultEnabled) ApiPingStatus.OFF else ApiPingStatus.OFF,
    val httpCode: Int? = null,
    val latencyMs: Long? = null,
    val lastPingUtc: String? = null,
    val verificationNote: String = if (spec.requiresKey) "Add API key, toggle ON, and tap Ping to verify." else "Built-in public endpoint — tap Ping to verify live.",
    val planOrQuota: String? = null
)

object ApiProviderCatalog {
    val slots: List<ApiProviderSlotSpec> = listOf(
        ApiProviderSlotSpec(
            id = "api_football",
            displayName = "API-Football (v3)",
            category = "Primary Match & Event API",
            unlocksText = "Unlocks confirmed lineups, injuries, historical corners, shots, fouls, cards & referee stats.",
            requiresKey = true,
            keyHint = "API-Sports key (x-apisports-key)"
        ),
        ApiProviderSlotSpec(
            id = "sportmonks",
            displayName = "Sportmonks Football API (v3)",
            category = "Advanced xG & Tactical API",
            unlocksText = "Unlocks deeper xG, player event stats, referee strictness & advanced tactical metrics.",
            requiresKey = true,
            keyHint = "Sportmonks v3 API token"
        ),
        ApiProviderSlotSpec(
            id = "football_data_org",
            displayName = "Football-Data.org (v4)",
            category = "Competitions & Standings API",
            unlocksText = "Cross-verifies European league fixtures, standings & historical match results.",
            requiresKey = true,
            keyHint = "Football-Data.org X-Auth-Token"
        ),
        ApiProviderSlotSpec(
            id = "open_meteo",
            displayName = "Open-Meteo Weather",
            category = "Free Public Context API",
            unlocksText = "Adds wind, rain, temperature & kickoff condition checks (no API key required).",
            requiresKey = false,
            defaultEnabled = false
        ),
        ApiProviderSlotSpec(
            id = "espn_public",
            displayName = "ESPN Public Soccer Feed",
            category = "Built-In Active Primary Feed",
            unlocksText = "Live scores, worldwide fixtures, tables & available match telemetry.",
            requiresKey = false,
            defaultEnabled = true
        ),
        ApiProviderSlotSpec(
            id = "openligadb_public",
            displayName = "OpenLigaDB (Bundesliga)",
            category = "Built-In Active Backup Feed",
            unlocksText = "Cross-provider fallback & conflict checks for German Bundesliga 1 & 2.",
            requiresKey = false,
            defaultEnabled = true
        ),
        ApiProviderSlotSpec(
            id = "custom_proxy",
            displayName = "Custom Backend Proxy / StatsBomb",
            category = "Private HTTPS Server Proxy",
            unlocksText = "Connect your own HTTPS proxy for StatsBomb or licensed event feeds without putting secrets in the APK.",
            requiresKey = true,
            requiresEndpoint = true,
            keyHint = "Optional Bearer token",
            endpointHint = "https://your-api.example.com/health"
        )
    )

    fun maskKey(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return if (trimmed.length <= 6) "••••••"
        else "${trimmed.take(3)}••••${trimmed.takeLast(3)}"
    }
}

data class ApiPingOutcome(
    val isLiveVerified: Boolean,
    val httpCode: Int?,
    val latencyMs: Long,
    val checkedUtc: String,
    val message: String,
    val planOrQuota: String? = null
)

object ApiPingVerifier {

    suspend fun ping(
        spec: ApiProviderSlotSpec,
        apiKey: String,
        customEndpoint: String = ""
    ): ApiPingOutcome = withContext(Dispatchers.IO) {
        val utc = UtcClock.nowIso()
        val key = apiKey.trim()

        if (spec.requiresKey && !spec.requiresEndpoint && key.isEmpty()) {
            return@withContext ApiPingOutcome(
                isLiveVerified = false,
                httpCode = null,
                latencyMs = 0L,
                checkedUtc = utc,
                message = "Missing API key — paste your ${spec.displayName} key and save first."
            )
        }

        val req: Request = try {
            when (spec.id) {
                "api_football" -> Request.Builder()
                    .url("https://v3.football.api-sports.io/status")
                    .header("x-apisports-key", key)
                    .header("Accept", "application/json")
                    .build()

                "sportmonks" -> Request.Builder()
                    .url("https://api.sportmonks.com/v3/football/leagues?per_page=1")
                    .header("Authorization", key)
                    .header("Accept", "application/json")
                    .build()

                "football_data_org" -> Request.Builder()
                    .url("https://api.football-data.org/v4/competitions")
                    .header("X-Auth-Token", key)
                    .header("Accept", "application/json")
                    .build()

                "open_meteo" -> Request.Builder()
                    .url("https://api.open-meteo.com/v1/forecast?latitude=51.5072&longitude=-0.1276&current=temperature_2m,wind_speed_10m")
                    .header("Accept", "application/json")
                    .build()

                "espn_public" -> Request.Builder()
                    .url("https://site.api.espn.com/apis/site/v2/sports/soccer/eng.1/scoreboard")
                    .header("Accept", "application/json")
                    .build()

                "openligadb_public" -> Request.Builder()
                    .url("https://api.openligadb.de/getmatchdata/bl1")
                    .header("Accept", "application/json")
                    .build()

                "custom_proxy" -> {
                    val safeUrl = validateExternalHttpsUrl(customEndpoint)
                        ?: return@withContext ApiPingOutcome(
                            isLiveVerified = false,
                            httpCode = null,
                            latencyMs = 0L,
                            checkedUtc = utc,
                            message = "Invalid proxy URL. Must use public https:// host (private/local IPs blocked)."
                        )
                    val b = Request.Builder()
                        .url(safeUrl)
                        .header("Accept", "application/json")
                    if (key.isNotEmpty()) b.header("Authorization", "Bearer $key")
                    b.build()
                }

                else -> return@withContext ApiPingOutcome(
                    isLiveVerified = false,
                    httpCode = null,
                    latencyMs = 0L,
                    checkedUtc = utc,
                    message = "Unsupported provider slot."
                )
            }
        } catch (e: Exception) {
            return@withContext ApiPingOutcome(
                isLiveVerified = false,
                httpCode = null,
                latencyMs = 0L,
                checkedUtc = utc,
                message = "Request build error: ${e.localizedMessage ?: "Invalid input"}"
            )
        }

        val start = System.currentTimeMillis()
        try {
            EspnApiClient.okHttpClient.newCall(req).execute().use { resp ->
                val latency = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                val code = resp.code
                val body = resp.body?.string().orEmpty()

                if (!resp.isSuccessful) {
                    val reason = when (code) {
                        401, 403 -> "Rejected (HTTP $code): check that this is the valid required API key."
                        429 -> "Rate limited (HTTP 429): key accepted but quota temporarily exceeded."
                        else -> "Server returned HTTP $code."
                    }
                    return@withContext ApiPingOutcome(
                        isLiveVerified = false,
                        httpCode = code,
                        latencyMs = latency,
                        checkedUtc = utc,
                        message = reason
                    )
                }

                validateResponsePayload(spec.id, body, code, latency, utc)
            }
        } catch (e: Exception) {
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            ApiPingOutcome(
                isLiveVerified = false,
                httpCode = null,
                latencyMs = latency,
                checkedUtc = utc,
                message = "Connection failed: ${e.localizedMessage ?: "Network unreachable"}"
            )
        }
    }

    private fun validateResponsePayload(
        providerId: String,
        body: String,
        code: Int,
        latencyMs: Long,
        utc: String
    ): ApiPingOutcome {
        return when (providerId) {
            "api_football" -> {
                val json = runCatching { JSONObject(body) }.getOrNull()
                    ?: return ApiPingOutcome(false, code, latencyMs, utc, "Unexpected non-JSON response from API-Football.")
                val errs = json.opt("errors")
                val hasErrorObj = errs is JSONObject && errs.length() > 0
                val hasErrorArr = errs is org.json.JSONArray && errs.length() > 0
                if (hasErrorObj || hasErrorArr) {
                    val errText = if (errs is JSONObject) errs.keys().asSequence().firstOrNull()?.let { errs.optString(it) }
                    else "API key rejected"
                    return ApiPingOutcome(false, code, latencyMs, utc, "API-Football error: ${errText ?: "Invalid key"}")
                }
                val respObj = json.optJSONObject("response")
                val sub = respObj?.optJSONObject("subscription")
                val reqObj = respObj?.optJSONObject("requests")
                val plan = sub?.optString("plan")?.takeIf { it.isNotBlank() }
                val used = reqObj?.optInt("current", -1) ?: -1
                val limit = reqObj?.optInt("limit_day", -1) ?: -1
                val quotaText = if (plan != null && used >= 0 && limit > 0) "$plan · $used/$limit today" else plan
                ApiPingOutcome(true, code, latencyMs, utc, "Live & verified API-Football key (${latencyMs}ms).", quotaText)
            }

            "sportmonks" -> {
                val json = runCatching { JSONObject(body) }.getOrNull()
                    ?: return ApiPingOutcome(false, code, latencyMs, utc, "Unexpected non-JSON response from Sportmonks.")
                val hasMsg = json.optString("message").contains("Unauthenticated", ignoreCase = true)
                val hasData = json.has("data")
                if (hasMsg || !hasData) {
                    return ApiPingOutcome(false, code, latencyMs, utc, "Sportmonks rejected token or returned unexpected payload.")
                }
                ApiPingOutcome(true, code, latencyMs, utc, "Live & verified Sportmonks v3 token (${latencyMs}ms).")
            }

            "football_data_org" -> {
                val json = runCatching { JSONObject(body) }.getOrNull()
                    ?: return ApiPingOutcome(false, code, latencyMs, utc, "Unexpected non-JSON response from Football-Data.org.")
                val count = json.optInt("count", 0)
                if (count <= 0 && !json.has("competitions")) {
                    return ApiPingOutcome(false, code, latencyMs, utc, "Football-Data.org response missing competitions list.")
                }
                ApiPingOutcome(true, code, latencyMs, utc, "Live & verified Football-Data.org token (${latencyMs}ms).", "$count competitions")
            }

            "open_meteo" -> {
                val json = runCatching { JSONObject(body) }.getOrNull()
                val temp = json?.optJSONObject("current")?.optDouble("temperature_2m", Double.NaN)
                if (temp == null || temp.isNaN()) {
                    return ApiPingOutcome(false, code, latencyMs, utc, "Open-Meteo returned unexpected weather format.")
                }
                ApiPingOutcome(true, code, latencyMs, utc, "Live & working (${latencyMs}ms) · London ${temp}°C")
            }

            "espn_public" -> {
                if (!body.contains("events")) {
                    return ApiPingOutcome(false, code, latencyMs, utc, "ESPN feed reached but events array missing.")
                }
                ApiPingOutcome(true, code, latencyMs, utc, "Live & working ESPN public feed (${latencyMs}ms).")
            }

            "openligadb_public" -> {
                if (!body.trimStart().startsWith("[")) {
                    return ApiPingOutcome(false, code, latencyMs, utc, "OpenLigaDB response not a match array.")
                }
                ApiPingOutcome(true, code, latencyMs, utc, "Live & working OpenLigaDB feed (${latencyMs}ms).")
            }

            else -> ApiPingOutcome(true, code, latencyMs, utc, "Endpoint reachable & HTTP $code OK (${latencyMs}ms).")
        }
    }

    /** Strict HTTPS validation blocking localhost, loopback, and private/metadata IP ranges. */
    private fun validateExternalHttpsUrl(raw: String): String? {
        val trimmed = raw.trim()
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        if (!"https".equals(uri.scheme, ignoreCase = true)) return null
        val host = uri.host?.lowercase() ?: return null
        if (host == "localhost" || host == "::1" || host.endsWith(".local")) return null
        val resolved = runCatching { InetAddress.getByName(host) }.getOrNull() ?: return null
        if (resolved.isLoopbackAddress || resolved.isSiteLocalAddress || resolved.isLinkLocalAddress || resolved.isAnyLocalAddress) {
            return null
        }
        return trimmed
    }
}
