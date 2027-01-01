package com.example.engine

data class OutcomeProbs(
    val home: Double,
    val draw: Double,
    val away: Double
) {
    fun normalized(): OutcomeProbs {
        val h = home.coerceAtLeast(1e-6)
        val d = draw.coerceAtLeast(1e-6)
        val a = away.coerceAtLeast(1e-6)
        val sum = h + d + a
        return OutcomeProbs(h / sum, d / sum, a / sum)
    }

    val favoriteLabel: String
        get() = when {
            home >= draw && home >= away -> "HOME"
            away >= home && away >= draw -> "AWAY"
            else -> "DRAW"
        }

    val maxProb: Double get() = maxOf(home, draw, away)
}

data class ScorelineProb(
    val homeGoals: Int,
    val awayGoals: Int,
    val probability: Double
)

data class ModelContribution(
    val engineName: String,
    val modelName: String,
    val status: String, // "ACTIVE", "PRIOR", "BASELINE"
    val probs: OutcomeProbs,
    val weight: Double,
    val note: String
)

data class GameTheoryAssessment(
    val isAvailable: Boolean,
    val homeStrategyLabel: String?,
    val awayStrategyLabel: String?,
    val equilibriumNote: String,
    val strategicRiskIndex: Double?,
    val payoffMatrixSummary: String?
)

data class TacticalComparison(
    val homeAttackIndex: Double?,
    val awayAttackIndex: Double?,
    val homeDefenseIndex: Double?,
    val awayDefenseIndex: Double?,
    val homeEfficiencyNote: String,
    val awayEfficiencyNote: String,
    val unavailableMetrics: List<String>
)

data class SquadAssessment(
    val homeFormation: String?,
    val awayFormation: String?,
    val homeStartersCount: Int,
    val awayStartersCount: Int,
    val homeInjuriesCount: Int,
    val awayInjuriesCount: Int,
    val summaryNote: String
)

data class AnomalySignal(
    val teamName: String,
    val competitionName: String,
    val metric: String,
    val zScore: Double,
    val explanation: String
)

data class TeamCluster(
    val teamId: String,
    val teamName: String,
    val attackPerMatch: Double,
    val concededPerMatch: Double,
    val clusterLabel: String,
    val eloEstimate: Double
)

data class LiveDynamicForecast(
    val minute: Int,
    val remainingFraction: Double,
    val currentHomeScore: Int,
    val currentAwayScore: Int,
    val liveLambdaHome: Double,
    val liveLambdaAway: Double,
    val probs: OutcomeProbs,
    val bttsProb: Double,
    val over25Prob: Double,
    val momentumLabel: String,
    val factorsApplied: List<String>
)

data class FullMatchForecast(
    val fixtureId: String,
    val modelVersion: String,
    val dataSampleHome: Int,
    val dataSampleAway: Int,
    val isPriorOnly: Boolean,
    val expectedHomeGoals: Double,
    val expectedAwayGoals: Double,
    val homeElo: Double,
    val awayElo: Double,
    val ensembleProbs: OutcomeProbs,
    val calibratedProbs: OutcomeProbs,
    val bttsProb: Double,
    val over15Prob: Double,
    val over25Prob: Double,
    val over35Prob: Double,
    val firstHalfProbs: OutcomeProbs,
    val topScorelines: List<ScorelineProb>,
    val scoreMatrix: Array<DoubleArray>, // 6x6 (0..5)
    val modelContributions: List<ModelContribution>,
    val disagreementJsDiv: Double,
    val maxModelSpread: Double,
    val confidenceTier: String, // "HIGH", "MEDIUM", "LOW"
    val confidenceReason: String,
    val monteCarloIterations: Int,
    val gameTheory: GameTheoryAssessment,
    val tactical: TacticalComparison,
    val squad: SquadAssessment,
    val inputSnapshot: String
)

data class ReliabilityBin(
    val label: String,
    val avgPredicted: Double,
    val actualHitRate: Double,
    val count: Int
)

data class AuditMetricsSummary(
    val totalPredictions: Int,
    val auditedCount: Int,
    val pendingCount: Int,
    val accuracyRate: Double?,
    val meanBrierScore: Double?,
    val meanLogLoss: Double?,
    val expectedCalibrationError: Double?,
    val reliabilityBins: List<ReliabilityBin>
)
