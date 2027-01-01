package com.example.data.providers

import com.example.data.model.CompetitionInfo
import com.example.data.model.MatchFixture
import com.example.data.model.MatchStatus
import com.example.data.model.MatchTelemetryDetail
import com.example.data.model.StandingRow
import com.example.data.model.TeamRef
import com.example.data.network.EspnApiClient
import okhttp3.Request
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Secondary REAL unauthenticated public adapter: OpenLigaDB (German Bundesliga / 2. Bundesliga).
 * Enables cross-provider fallback & conflict detection without requiring API keys.
 */
class OpenLigaDbAdapter : FootballDataProvider {
    override val id: String = "openligadb"
    override val displayName: String = "OpenLigaDB (Public)"
    override val authType: ProviderAuthType = ProviderAuthType.PUBLIC_NO_KEY
    override val requiredSecretName: String? = null
    override val capabilities: List<ProviderCapability> = listOf(
        ProviderCapability.FIXTURES,
        ProviderCapability.LIVE_SCORES,
        ProviderCapability.STANDINGS,
        ProviderCapability.HISTORICAL_RESULTS
    )

    private val circuit = ProviderCircuitBreaker(failureThreshold = 3, openCooldownMs = 30_000L)
    private val limiter = ProviderRateLimiter(quotaPerMinute = 30)
    private val fixturesCache = TtlCache<String, ProviderFetchResult<List<MatchFixture>>>(ttlMs = 120_000L)
    @Volatile private var lastLatencyMs: Long? = null
    @Volatile private var lastSyncUtc: String? = null
    @Volatile private var lastError: String? = null

    override fun isConfigured(): Boolean = true

    override fun statusSnapshot(): ProviderHealthSnapshot {
        val state = when (circuit.state) {
            CircuitState.OPEN -> ProviderOperationalState.CIRCUIT_OPEN
            CircuitState.HALF_OPEN -> ProviderOperationalState.DEGRADED
            CircuitState.CLOSED -> if (lastError != null) ProviderOperationalState.DEGRADED else ProviderOperationalState.ACTIVE
        }
        return ProviderHealthSnapshot(
            providerId = id,
            displayName = displayName,
            authType = authType,
            state = state,
            circuitState = circuit.state.name,
            rateLimitRemaining = limiter.remaining(),
            rateLimitQuota = limiter.quotaPerMinute,
            lastLatencyMs = lastLatencyMs,
            lastSyncUtc = lastSyncUtc,
            requiredSecretName = null,
            capabilities = capabilities,
            note = lastError ?: "Active public backup for German leagues (bl1, bl2)"
        )
    }

    fun resetCircuit() {
        circuit.reset()
        lastError = null
        EfisSystemLogger.info("OpenLigaDB", "Circuit breaker manually reset")
    }

    private fun leagueShortcut(slug: String): String? = when (slug) {
        "ger.1" -> "bl1"
        "ger.2" -> "bl2"
        else -> null
    }

    override suspend fun fetchFixtures(
        competition: CompetitionInfo,
        dateParam: String?
    ): Result<ProviderFetchResult<List<MatchFixture>>> = withContext(Dispatchers.IO) {
        val shortcut = leagueShortcut(competition.slug)
            ?: return@withContext Result.failure(UnsupportedOperationException("OpenLigaDB does not cover ${competition.slug}"))

        val cacheKey = "${shortcut}_${dateParam ?: "current"}"
        fixturesCache.get(cacheKey)?.let { cached ->
            return@withContext Result.success(cached.copy(fromCache = true))
        }
        if (!circuit.allowRequest()) {
            return@withContext Result.failure(IllegalStateException("OpenLigaDB circuit breaker OPEN"))
        }
        if (!limiter.tryAcquire()) {
            return@withContext Result.failure(IllegalStateException("OpenLigaDB rate limit reached"))
        }

        val start = System.currentTimeMillis()
        try {
            val req = Request.Builder()
                .url("https://api.openligadb.de/getmatchdata/$shortcut")
                .header("Accept", "application/json")
                .header("User-Agent", "EFIS-Android/1.0")
                .build()
            EspnApiClient.okHttpClient.newCall(req).execute().use { resp ->
                val latency = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                lastLatencyMs = latency
                val utc = UtcClock.nowIso()
                lastSyncUtc = utc
                if (!resp.isSuccessful) {
                    circuit.recordFailure()
                    lastError = "HTTP ${resp.code}"
                    return@withContext Result.failure(IllegalStateException("OpenLigaDB HTTP ${resp.code}"))
                }
                val raw = resp.body?.string().orEmpty()
                val fixtures = parseMatches(competition, raw)
                circuit.recordSuccess()
                lastError = null
                val out = ProviderFetchResult(fixtures, displayName, utc, latency, false)
                fixturesCache.put(cacheKey, out)
                EfisSystemLogger.info("OpenLigaDB", "Synced ${fixtures.size} ${shortcut.uppercase()} fixtures (${latency}ms)")
                Result.success(out)
            }
        } catch (e: Exception) {
            circuit.recordFailure()
            lastError = e.localizedMessage ?: "Network error"
            EfisSystemLogger.warn("OpenLigaDB", "Fetch failed: $lastError")
            Result.failure(e)
        }
    }

    override suspend fun fetchStandings(competition: CompetitionInfo): Result<ProviderFetchResult<List<StandingRow>>> =
        Result.failure(UnsupportedOperationException("Use primary standings adapter"))

    override suspend fun fetchMatchDetail(fixture: MatchFixture): Result<ProviderFetchResult<MatchTelemetryDetail>> =
        Result.failure(UnsupportedOperationException("OpenLigaDB summary detail not available"))

    private fun parseMatches(comp: CompetitionInfo, raw: String): List<MatchFixture> {
        if (raw.isBlank()) return emptyList()
        val arr = JSONArray(raw)
        val out = mutableListOf<MatchFixture>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = "oldb_${obj.optLong("matchID")}"
            val dateUtc = obj.optString("matchDateTimeUTC")
            val finished = obj.optBoolean("matchIsFinished", false)
            val t1 = obj.optJSONObject("team1") ?: continue
            val t2 = obj.optJSONObject("team2") ?: continue
            val results = obj.optJSONArray("matchResults")
            var hs: Int? = null
            var as_: Int? = null
            if (results != null && results.length() > 0) {
                val finalRes = results.optJSONObject(results.length() - 1)
                if (finalRes != null) {
                    hs = finalRes.optInt("pointsTeam1")
                    as_ = finalRes.optInt("pointsTeam2")
                }
            }
            out.add(
                MatchFixture(
                    id = id,
                    competitionSlug = comp.slug,
                    competitionName = comp.name,
                    competitionRegion = comp.region,
                    kickoffIso = dateUtc,
                    kickoffEpochMs = parseUtcIso(dateUtc),
                    status = if (finished) MatchStatus.COMPLETED else MatchStatus.SCHEDULED,
                    statusDetail = if (finished) "FT" else "Scheduled",
                    clockMinute = null,
                    venue = obj.optJSONObject("location")?.optString("locationStadium")?.takeIf { it.isNotBlank() },
                    homeTeam = TeamRef(
                        id = t1.optString("teamId"),
                        name = t1.optString("teamName"),
                        shortName = t1.optString("shortName").ifBlank { t1.optString("teamName") },
                        abbreviation = t1.optString("shortName").take(3).uppercase(Locale.US),
                        logoUrl = t1.optString("teamIconUrl").takeIf { it.isNotBlank() },
                        form = null,
                        recordSummary = null
                    ),
                    awayTeam = TeamRef(
                        id = t2.optString("teamId"),
                        name = t2.optString("teamName"),
                        shortName = t2.optString("shortName").ifBlank { t2.optString("teamName") },
                        abbreviation = t2.optString("shortName").take(3).uppercase(Locale.US),
                        logoUrl = t2.optString("teamIconUrl").takeIf { it.isNotBlank() },
                        form = null,
                        recordSummary = null
                    ),
                    homeScore = hs,
                    awayScore = as_,
                    dataSource = displayName
                )
            )
        }
        return out
    }

    private fun parseUtcIso(iso: String): Long {
        if (iso.isBlank()) return Long.MAX_VALUE
        return try {
            val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            fmt.parse(iso)?.time ?: Long.MAX_VALUE
        } catch (_: Exception) {
            Long.MAX_VALUE
        }
    }
}

/**
 * Honest unconfigured adapters for commercial/credentialed football data providers.
 * Never fabricates responses; reports exact credential or licensing requirements.
 */
class CredentialedProviderAdapter(
    override val id: String,
    override val displayName: String,
    override val authType: ProviderAuthType,
    override val requiredSecretName: String?,
    override val capabilities: List<ProviderCapability>,
    private val note: String
) : FootballDataProvider {
    override fun isConfigured(): Boolean = false

    override fun statusSnapshot(): ProviderHealthSnapshot = ProviderHealthSnapshot(
        providerId = id,
        displayName = displayName,
        authType = authType,
        state = if (authType == ProviderAuthType.LICENSED_CONTRACT) {
            ProviderOperationalState.LICENSE_RESTRICTED
        } else {
            ProviderOperationalState.MISSING_CREDENTIALS
        },
        circuitState = "CLOSED",
        rateLimitRemaining = 0,
        rateLimitQuota = 0,
        lastLatencyMs = null,
        lastSyncUtc = null,
        requiredSecretName = requiredSecretName,
        capabilities = capabilities,
        note = note
    )

    override suspend fun fetchFixtures(competition: CompetitionInfo, dateParam: String?) =
        Result.failure<ProviderFetchResult<List<MatchFixture>>>(IllegalStateException("$displayName: $note"))

    override suspend fun fetchStandings(competition: CompetitionInfo) =
        Result.failure<ProviderFetchResult<List<StandingRow>>>(IllegalStateException("$displayName: $note"))

    override suspend fun fetchMatchDetail(fixture: MatchFixture) =
        Result.failure<ProviderFetchResult<MatchTelemetryDetail>>(IllegalStateException("$displayName: $note"))
}

object ExternalProviderCatalog {
    fun unconfiguredAdapters(): List<CredentialedProviderAdapter> = listOf(
        CredentialedProviderAdapter(
            id = "api_football",
            displayName = "API-Football (v3)",
            authType = ProviderAuthType.API_KEY_REQUIRED,
            requiredSecretName = "API_FOOTBALL_KEY (server-side proxy)",
            capabilities = listOf(
                ProviderCapability.FIXTURES, ProviderCapability.LIVE_SCORES,
                ProviderCapability.STANDINGS, ProviderCapability.LINEUPS,
                ProviderCapability.INJURIES, ProviderCapability.PLAYER_STATS,
                ProviderCapability.MATCH_EVENTS
            ),
            note = "Requires server-side secret API_FOOTBALL_KEY. Never embed private keys inside APK."
        ),
        CredentialedProviderAdapter(
            id = "sportmonks",
            displayName = "Sportmonks Football API",
            authType = ProviderAuthType.API_KEY_REQUIRED,
            requiredSecretName = "SPORTMONKS_API_TOKEN (server-side proxy)",
            capabilities = listOf(
                ProviderCapability.FIXTURES, ProviderCapability.LIVE_SCORES,
                ProviderCapability.EXPECTED_GOALS, ProviderCapability.LINEUPS,
                ProviderCapability.INJURIES, ProviderCapability.PLAYER_STATS
            ),
            note = "Requires paid Sportmonks token routed through backend proxy."
        ),
        CredentialedProviderAdapter(
            id = "statsbomb",
            displayName = "StatsBomb (Event / xG)",
            authType = ProviderAuthType.LICENSED_CONTRACT,
            requiredSecretName = "STATSBOMB_CLIENT_CREDENTIALS",
            capabilities = listOf(
                ProviderCapability.EXPECTED_GOALS, ProviderCapability.MATCH_EVENTS,
                ProviderCapability.PLAYER_STATS, ProviderCapability.HISTORICAL_RESULTS
            ),
            note = "Commercial license required for live feeds & pressing event telemetry."
        ),
        CredentialedProviderAdapter(
            id = "football_data_co_uk",
            displayName = "Football-Data.co.uk (CSV)",
            authType = ProviderAuthType.PUBLIC_NO_KEY,
            requiredSecretName = null,
            capabilities = listOf(ProviderCapability.HISTORICAL_RESULTS),
            note = "Batch historical CSV ingestion belongs on the server ML training pipeline (not live mobile sync)."
        ),
        CredentialedProviderAdapter(
            id = "understat",
            displayName = "Understat (xG Archive)",
            authType = ProviderAuthType.LICENSED_CONTRACT,
            requiredSecretName = null,
            capabilities = listOf(ProviderCapability.EXPECTED_GOALS, ProviderCapability.HISTORICAL_RESULTS),
            note = "Only permitted where explicitly licensed; disabled by default to respect provider terms."
        )
    )
}
