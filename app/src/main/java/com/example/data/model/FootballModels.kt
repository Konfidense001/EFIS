package com.example.data.model

enum class CompetitionRegion(val label: String) {
    ALL("Worldwide"),
    EUROPE_TOP("Europe Top"),
    EUROPE_LOWER("Lower Divs"),
    AFRICA("Africa"),
    INTERNATIONAL("International"),
    AMERICAS_ASIA("Americas & Asia"),
    WOMENS("Women's")
}

data class CompetitionInfo(
    val slug: String,
    val name: String,
    val shortName: String,
    val country: String,
    val region: CompetitionRegion,
    val isCupOrIntl: Boolean = false
)

enum class MatchStatus {
    SCHEDULED,
    LIVE,
    HALFTIME,
    COMPLETED,
    POSTPONED,
    UNKNOWN
}

data class TeamRef(
    val id: String,
    val name: String,
    val shortName: String,
    val abbreviation: String,
    val logoUrl: String?,
    val form: String?,
    val recordSummary: String?
)

data class MatchFixture(
    val id: String,
    val competitionSlug: String,
    val competitionName: String,
    val competitionRegion: CompetitionRegion,
    val kickoffIso: String,
    val kickoffEpochMs: Long,
    val status: MatchStatus,
    val statusDetail: String,
    val clockMinute: Int?,
    val venue: String?,
    val homeTeam: TeamRef,
    val awayTeam: TeamRef,
    val homeScore: Int?,
    val awayScore: Int?,
    val homeShots: Int? = null,
    val awayShots: Int? = null,
    val homeShotsOnTarget: Int? = null,
    val awayShotsOnTarget: Int? = null,
    val homePossession: Double? = null,
    val awayPossession: Double? = null,
    val homeCorners: Int? = null,
    val awayCorners: Int? = null,
    val homeRedCards: Int? = null,
    val awayRedCards: Int? = null,
    val homeYellowCards: Int? = null,
    val awayYellowCards: Int? = null,
    val homeXg: Double? = null,
    val awayXg: Double? = null,
    val hasTelemetry: Boolean = false,
    val dataSource: String = "ESPN Public Soccer Feed"
) {
    val isLive: Boolean get() = status == MatchStatus.LIVE || status == MatchStatus.HALFTIME
    val isCompleted: Boolean get() = status == MatchStatus.COMPLETED
    val isUpcoming: Boolean get() = status == MatchStatus.SCHEDULED
}

data class StandingRow(
    val rank: Int,
    val teamId: String,
    val teamName: String,
    val shortName: String,
    val logoUrl: String?,
    val competitionSlug: String,
    val competitionName: String,
    val played: Int,
    val wins: Int,
    val draws: Int,
    val losses: Int,
    val goalsFor: Int,
    val goalsAgainst: Int,
    val points: Int
) {
    val goalDifference: Int get() = goalsFor - goalsAgainst
    val ppg: Double get() = if (played > 0) points.toDouble() / played else 0.0
    val gfPerMatch: Double get() = if (played > 0) goalsFor.toDouble() / played else 0.0
    val gaPerMatch: Double get() = if (played > 0) goalsAgainst.toDouble() / played else 0.0
    val estimatedElo: Double
        get() {
            if (played <= 0) return 1500.0
            val gdPerGame = goalDifference.toDouble() / played
            return (1500.0 + (ppg - 1.35) * 180.0 + gdPerGame * 95.0).coerceIn(1150.0, 2050.0)
        }
}

data class MatchEvent(
    val minuteDisplay: String,
    val teamName: String?,
    val type: String,
    val playerName: String?,
    val detail: String?
)

data class PlayerAvailability(
    val name: String,
    val position: String?,
    val jersey: String?,
    val isStarter: Boolean
)

data class MatchInjury(
    val teamName: String,
    val playerName: String,
    val status: String,
    val detail: String?
)

data class MatchTelemetryDetail(
    val fixtureId: String,
    val competitionSlug: String,
    val homePossession: Double?,
    val awayPossession: Double?,
    val homeShots: Int?,
    val awayShots: Int?,
    val homeShotsOnTarget: Int?,
    val awayShotsOnTarget: Int?,
    val homeCorners: Int?,
    val awayCorners: Int?,
    val homeFouls: Int?,
    val awayFouls: Int?,
    val homeRedCards: Int?,
    val awayRedCards: Int?,
    val homeYellowCards: Int?,
    val awayYellowCards: Int?,
    val homeOffsides: Int?,
    val awayOffsides: Int?,
    val homePasses: Int?,
    val awayPasses: Int?,
    val homeFormation: String?,
    val awayFormation: String?,
    val homeXg: Double?,
    val awayXg: Double?,
    val events: List<MatchEvent>,
    val homeLineup: List<PlayerAvailability>,
    val awayLineup: List<PlayerAvailability>,
    val injuries: List<MatchInjury>,
    val fetchedAtEpochMs: Long,
    val missingNotices: List<String>
)

data class FeedHealthEntry(
    val competitionSlug: String,
    val competitionName: String,
    val region: CompetitionRegion,
    val isHealthy: Boolean,
    val httpCode: Int?,
    val latencyMs: Long,
    val itemCount: Int,
    val lastSyncEpochMs: Long,
    val statusMessage: String
)

data class IntelligenceAlert(
    val id: String,
    val severity: AlertSeverity,
    val title: String,
    val detail: String,
    val fixtureId: String?,
    val competitionName: String
)

enum class AlertSeverity {
    INFO,
    WARNING,
    HIGH_SIGNAL
}
