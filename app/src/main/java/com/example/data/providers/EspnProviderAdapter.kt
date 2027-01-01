package com.example.data.providers

import com.example.data.model.CompetitionInfo
import com.example.data.model.MatchFixture
import com.example.data.model.MatchStatus
import com.example.data.model.MatchTelemetryDetail
import com.example.data.model.StandingRow
import com.example.data.repository.FootballDataRepository
import kotlinx.coroutines.CancellationException

/**
 * Primary live unauthenticated provider adapter wrapping ESPN Public Soccer Feed
 * with circuit breaker, rate limiter, TTL response cache, retry backoff, and UTC provenance.
 */
class EspnProviderAdapter(
    private val repository: FootballDataRepository
) : FootballDataProvider {
    override val id: String = "espn_public"
    override val displayName: String = "ESPN Public Soccer Feed"
    override val authType: ProviderAuthType = ProviderAuthType.PUBLIC_NO_KEY
    override val requiredSecretName: String? = null
    override val capabilities: List<ProviderCapability> = listOf(
        ProviderCapability.FIXTURES,
        ProviderCapability.LIVE_SCORES,
        ProviderCapability.STANDINGS,
        ProviderCapability.MATCH_EVENTS,
        ProviderCapability.LINEUPS,
        ProviderCapability.INJURIES
    )

    private val circuit = ProviderCircuitBreaker(failureThreshold = 4, openCooldownMs = 25_000L)
    private val limiter = ProviderRateLimiter(quotaPerMinute = 120)
    private val cache = TtlCache<String, ProviderFetchResult<List<MatchFixture>>>(ttlMs = 45_000L)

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
            note = lastError ?: "Primary live worldwide feed · Cache entries: ${cache.size()}"
        )
    }

    fun resetCircuit() {
        circuit.reset()
        lastError = null
        EfisSystemLogger.info("ESPN", "Circuit breaker manually reset")
    }

    fun recordSyncTelemetry(latencyMs: Long, healthy: Boolean, note: String) {
        lastLatencyMs = latencyMs
        lastSyncUtc = UtcClock.nowIso()
        if (healthy) {
            circuit.recordSuccess()
            lastError = null
        } else {
            circuit.recordFailure()
            lastError = note
        }
    }

    override suspend fun fetchFixtures(
        competition: CompetitionInfo,
        dateParam: String?
    ): Result<ProviderFetchResult<List<MatchFixture>>> {
        val key = "${competition.slug}_${dateParam ?: "today"}"
        cache.get(key)?.let { return Result.success(it.copy(fromCache = true)) }
        if (!circuit.allowRequest()) {
            return Result.failure(IllegalStateException("ESPN circuit breaker OPEN"))
        }
        if (!limiter.tryAcquire()) {
            return Result.failure(IllegalStateException("ESPN client rate limit reached"))
        }
        val start = System.currentTimeMillis()
        return withBackoffRetry(attempts = 2) {
            try {
                val res = repository.syncCompetitions(listOf(competition), dateParam, includeStandings = false)
                val latency = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                val utc = UtcClock.nowIso()
                val health = res.feedHealth.firstOrNull()
                if (health != null && !health.isHealthy) {
                    circuit.recordFailure()
                    lastError = health.statusMessage
                    EfisSystemLogger.warn("ESPN", "${competition.slug}: ${health.statusMessage}")
                    Result.failure(IllegalStateException(health.statusMessage))
                } else {
                    recordSyncTelemetry(latency, true, "OK")
                    val payload = ProviderFetchResult(res.fixtures, displayName, utc, latency, false)
                    cache.put(key, payload)
                    Result.success(payload)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                recordSyncTelemetry(System.currentTimeMillis() - start, false, e.localizedMessage ?: "Error")
                Result.failure(e)
            }
        }
    }

    override suspend fun fetchStandings(competition: CompetitionInfo): Result<ProviderFetchResult<List<StandingRow>>> {
        val start = System.currentTimeMillis()
        return try {
            val rows = repository.fetchStandingsForCompetition(competition)
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            Result.success(ProviderFetchResult(rows, displayName, UtcClock.nowIso(), latency))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun fetchMatchDetail(fixture: MatchFixture): Result<ProviderFetchResult<MatchTelemetryDetail>> {
        val start = System.currentTimeMillis()
        return repository.fetchMatchDetail(fixture, forceRefresh = fixture.status == MatchStatus.LIVE).map {
            ProviderFetchResult(it, displayName, UtcClock.nowIso(), (System.currentTimeMillis() - start).coerceAtLeast(1L))
        }
    }

    fun clearCache() {
        cache.clear()
        EfisSystemLogger.info("ESPN", "TTL cache cleared")
    }
}
