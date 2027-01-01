package com.example.data.providers

import com.example.data.model.CompetitionCatalog
import com.example.data.model.CompetitionInfo
import com.example.data.model.MatchFixture
import com.example.data.model.StandingRow
import com.example.data.repository.FootballDataRepository
import kotlinx.coroutines.CancellationException

/**
 * Provider-independent orchestrator handling primary/secondary fallback,
 * cross-provider conflict detection, data quality scoring, and health snapshots.
 */
class ProviderRegistry(
    footballRepo: FootballDataRepository
) {
    val espnAdapter = EspnProviderAdapter(footballRepo)
    val openLigaAdapter = OpenLigaDbAdapter()
    private val credentialedAdapters = ExternalProviderCatalog.unconfiguredAdapters()

    fun allHealthSnapshots(): List<ProviderHealthSnapshot> = buildList {
        add(espnAdapter.statusSnapshot())
        add(openLigaAdapter.statusSnapshot())
        addAll(credentialedAdapters.map { it.statusSnapshot() })
    }

    fun resetAllCircuits() {
        espnAdapter.resetCircuit()
        openLigaAdapter.resetCircuit()
        espnAdapter.clearCache()
    }

    suspend fun evaluateDataQualityAndConflicts(
        primaryFixtures: List<MatchFixture>,
        standings: Map<String, List<StandingRow>>
    ): DataQualityReport {
        val conflicts = mutableListOf<DataConflict>()
        val hasBundesliga = primaryFixtures.any { it.competitionSlug == "ger.1" }
        if (hasBundesliga) {
            try {
                val backupRes = openLigaAdapter.fetchFixtures(
                    CompetitionCatalog.bySlug("ger.1") ?: CompetitionInfo("ger.1", "Bundesliga", "BUN", "Germany", com.example.data.model.CompetitionRegion.EUROPE_TOP),
                    null
                )
                backupRes.getOrNull()?.data?.let { secondary ->
                    primaryFixtures.filter { it.competitionSlug == "ger.1" && it.isCompleted }.forEach { pf ->
                        val match = secondary.firstOrNull { sf ->
                            val hn = pf.homeTeam.name.lowercase()
                            val an = pf.awayTeam.name.lowercase()
                            (sf.homeTeam.name.lowercase().contains(hn.take(5)) || hn.contains(sf.homeTeam.name.lowercase().take(5))) &&
                                (sf.awayTeam.name.lowercase().contains(an.take(5)) || an.contains(sf.awayTeam.name.lowercase().take(5)))
                        }
                        if (match != null && match.homeScore != null && pf.homeScore != null) {
                            if (match.homeScore != pf.homeScore || match.awayScore != pf.awayScore) {
                                conflicts.add(
                                    DataConflict(
                                        fixtureKey = "${pf.homeTeam.shortName} vs ${pf.awayTeam.shortName}",
                                        field = "Final Score",
                                        primarySource = espnAdapter.displayName,
                                        primaryValue = "${pf.homeScore}-${pf.awayScore}",
                                        secondarySource = openLigaAdapter.displayName,
                                        secondaryValue = "${match.homeScore}-${match.awayScore}"
                                    )
                                )
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Secondary check is best-effort; logged inside OpenLigaDbAdapter
            }
        }

        val missingLiveScores = primaryFixtures.count { it.isLive && (it.homeScore == null || it.awayScore == null) }
        val missingTelemetry = primaryFixtures.count { !it.hasTelemetry && (it.isLive || it.isCompleted) }
        val missingStandingsCount = primaryFixtures.count { standings[it.competitionSlug].isNullOrEmpty() }

        val penalties = (missingLiveScores * 12) + (conflicts.size * 15) +
            (if (primaryFixtures.isNotEmpty()) (missingStandingsCount * 20 / primaryFixtures.size) else 0) +
            (if (primaryFixtures.isNotEmpty()) (missingTelemetry * 10 / primaryFixtures.size) else 0)
        val score = (100 - penalties).coerceIn(15, 100)

        return DataQualityReport(
            providerSource = espnAdapter.displayName,
            evaluatedAtUtc = UtcClock.nowIso(),
            totalFixtures = primaryFixtures.size,
            missingScoresOnLive = missingLiveScores,
            missingStandingsTeams = missingStandingsCount,
            missingTelemetryCount = missingTelemetry,
            conflicts = conflicts,
            qualityScorePercent = score
        )
    }
}
