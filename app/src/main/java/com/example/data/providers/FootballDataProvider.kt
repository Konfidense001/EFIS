package com.example.data.providers

import com.example.data.model.CompetitionInfo
import com.example.data.model.MatchFixture
import com.example.data.model.MatchTelemetryDetail
import com.example.data.model.StandingRow

enum class ProviderAuthType {
    PUBLIC_NO_KEY,
    API_KEY_REQUIRED,
    LICENSED_CONTRACT
}

enum class ProviderOperationalState {
    ACTIVE,
    DEGRADED,
    CIRCUIT_OPEN,
    MISSING_CREDENTIALS,
    LICENSE_RESTRICTED
}

enum class ProviderCapability(val label: String) {
    FIXTURES("Fixtures"),
    LIVE_SCORES("Live Scores"),
    STANDINGS("Standings"),
    MATCH_EVENTS("Match Events"),
    LINEUPS("Lineups"),
    INJURIES("Injuries"),
    PLAYER_STATS("Player Stats"),
    EXPECTED_GOALS("xG Telemetry"),
    HISTORICAL_RESULTS("Historical Results")
}

data class ProviderHealthSnapshot(
    val providerId: String,
    val displayName: String,
    val authType: ProviderAuthType,
    val state: ProviderOperationalState,
    val circuitState: String, // CLOSED, OPEN, HALF_OPEN
    val rateLimitRemaining: Int,
    val rateLimitQuota: Int,
    val lastLatencyMs: Long?,
    val lastSyncUtc: String?,
    val requiredSecretName: String?,
    val capabilities: List<ProviderCapability>,
    val note: String
)

data class DataConflict(
    val fixtureKey: String,
    val field: String,
    val primarySource: String,
    val primaryValue: String,
    val secondarySource: String,
    val secondaryValue: String
)

data class DataQualityReport(
    val providerSource: String,
    val evaluatedAtUtc: String,
    val totalFixtures: Int,
    val missingScoresOnLive: Int,
    val missingStandingsTeams: Int,
    val missingTelemetryCount: Int,
    val conflicts: List<DataConflict>,
    val qualityScorePercent: Int
)

data class ProviderFetchResult<T>(
    val data: T,
    val sourceName: String,
    val fetchedAtUtc: String,
    val latencyMs: Long,
    val fromCache: Boolean = false
)

interface FootballDataProvider {
    val id: String
    val displayName: String
    val authType: ProviderAuthType
    val requiredSecretName: String?
    val capabilities: List<ProviderCapability>

    fun isConfigured(): Boolean
    fun statusSnapshot(): ProviderHealthSnapshot

    suspend fun fetchFixtures(
        competition: CompetitionInfo,
        dateParam: String?
    ): Result<ProviderFetchResult<List<MatchFixture>>>

    suspend fun fetchStandings(
        competition: CompetitionInfo
    ): Result<ProviderFetchResult<List<StandingRow>>>

    suspend fun fetchMatchDetail(
        fixture: MatchFixture
    ): Result<ProviderFetchResult<MatchTelemetryDetail>>
}
