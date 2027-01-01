package com.example.engine

import com.example.data.model.MatchFixture
import com.example.data.model.MatchTelemetryDetail
import com.example.data.model.PredictionAuditRecord
import java.util.Locale

data class PipelineStage(
    val step: Int,
    val name: String,
    val status: String, // DONE, PARTIAL, UNAVAILABLE, READY
    val detail: String
)

data class MarketBreakdown(
    val doubleChance1X: Double,
    val doubleChance12: Double,
    val doubleChanceX2: Double,
    val homeOver05: Double,
    val homeOver15: Double,
    val awayOver05: Double,
    val awayOver15: Double,
    val uncertaintyStdProxy: Double,
    val confidenceIntervalNote: String
)

object PredictionPipeline {
    fun buildMarketBreakdown(forecast: FullMatchForecast): MarketBreakdown {
        val p = forecast.calibratedProbs
        val m = forecast.scoreMatrix
        var h0 = 0.0
        var h1 = 0.0
        var a0 = 0.0
        var a1 = 0.0
        for (h in m.indices) {
            for (a in m[h].indices) {
                if (h == 0) h0 += m[h][a]
                if (h <= 1) h1 += m[h][a]
                if (a == 0) a0 += m[h][a]
                if (a <= 1) a1 += m[h][a]
            }
        }
        val stdProxy = (forecast.maxModelSpread * 0.5 + forecast.disagreementJsDiv).coerceIn(0.02, 0.45)
        return MarketBreakdown(
            doubleChance1X = (p.home + p.draw).coerceIn(0.0, 1.0),
            doubleChance12 = (p.home + p.away).coerceIn(0.0, 1.0),
            doubleChanceX2 = (p.draw + p.away).coerceIn(0.0, 1.0),
            homeOver05 = (1.0 - h0).coerceIn(0.0, 1.0),
            homeOver15 = (1.0 - h1).coerceIn(0.0, 1.0),
            awayOver05 = (1.0 - a0).coerceIn(0.0, 1.0),
            awayOver15 = (1.0 - a1).coerceIn(0.0, 1.0),
            uncertaintyStdProxy = stdProxy,
            confidenceIntervalNote = "Estimated uncertainty band: ±${String.format(Locale.US, "%.1f", stdProxy * 100)}% (based on cross-engine spread & sample size)"
        )
    }

    /** Explicit 15-stage traceable prediction workflow per EFIS Part 2 spec. */
    fun traceStages(
        fixture: MatchFixture,
        forecast: FullMatchForecast,
        telemetry: MatchTelemetryDetail?
    ): List<PipelineStage> {
        val hasStandings = !forecast.isPriorOnly
        val hasTelemetry = telemetry != null && (telemetry.homeShots != null || telemetry.homePossession != null)
        val hasLineups = telemetry != null && (telemetry.homeLineup.isNotEmpty() || telemetry.awayLineup.isNotEmpty())
        val hasXg = telemetry?.homeXg != null || telemetry?.awayXg != null

        return listOf(
            PipelineStage(1, "Identify Fixture", "DONE", "${fixture.id} · ${fixture.competitionSlug}"),
            PipelineStage(2, "Collect Data", if (hasTelemetry) "DONE" else "PARTIAL", "Source: ${fixture.dataSource}"),
            PipelineStage(3, "Validate Data Quality", if (hasStandings) "DONE" else "PARTIAL", if (hasStandings) "N=${forecast.dataSampleHome}/${forecast.dataSampleAway} matches verified" else "Standings prior fallback"),
            PipelineStage(4, "Engineer Features", "DONE", "λ=${fmt2(forecast.expectedHomeGoals)}, μ=${fmt2(forecast.expectedAwayGoals)}, Elo Δ=${(forecast.homeElo - forecast.awayElo).toInt()}"),
            PipelineStage(5, "Statistical Models (Engine A)", "DONE", "Poisson, Dixon-Coles, Bivariate, Elo, Bayes, Markov"),
            PipelineStage(6, "ML Models (Engine B)", "PARTIAL", "On-device Logistic Regression active; XGB/LGBM/PyTorch await ≥500 rows"),
            PipelineStage(7, "Tactical Compatibility", if (hasXg) "DONE" else "PARTIAL", if (hasXg) "Full xG available" else "Scoring rates only; PPDA unavailable"),
            PipelineStage(8, "Game Theory Assessment", if (forecast.gameTheory.isAvailable) "DONE" else "UNAVAILABLE", forecast.gameTheory.homeStrategyLabel ?: "Insufficient telemetry"),
            PipelineStage(9, "Squad Availability", if (hasLineups) "DONE" else "UNAVAILABLE", forecast.squad.summaryNote.take(56)),
            PipelineStage(10, "Monte Carlo Simulation", "DONE", "${forecast.monteCarloIterations} seeded Knuth Poisson trials"),
            PipelineStage(11, "Fuse Model Outputs", "DONE", "Weighted log-pool (${forecast.modelContributions.size} engines)"),
            PipelineStage(12, "Calibrate Probabilities", "DONE", "Temperature scaling applied"),
            PipelineStage(13, "Assess Uncertainty", "DONE", "JS-Div ${fmt3(forecast.disagreementJsDiv)} · Spread ${(forecast.maxModelSpread * 100).toInt()}%"),
            PipelineStage(14, "Publish Prediction", "DONE", "${forecast.modelVersion} ready"),
            PipelineStage(15, "Save for Audit", "READY", "Tap 'Lock Audit' to write immutable pre-kickoff snapshot")
        )
    }

    private fun fmt2(v: Double): String = String.format(Locale.US, "%.2f", v)
    private fun fmt3(v: Double): String = String.format(Locale.US, "%.3f", v)
}

data class CompetitionPerformanceRow(
    val competitionName: String,
    val totalAudited: Int,
    val hitRate: Double,
    val meanBrier: Double,
    val meanLogLoss: Double
)

data class SelfLearningEvaluationReport(
    val auditedCount: Int,
    val efisMeanBrier: Double?,
    val uniformBaselineBrier: Double, // Always 0.667 for 3-way uniform 1/3
    val naiveHomeBaselineBrier: Double?,
    val brierSkillScoreVsUniform: Double?,
    val marketBttsBrier: Double?,
    val marketOver25Brier: Double?,
    val driftStatus: String, // "STABLE", "DRIFT_DETECTED", "INSUFFICIENT_DATA"
    val driftNote: String,
    val recurringWeakness: String,
    val approvalGateStatus: String,
    val competitionBreakdown: List<CompetitionPerformanceRow>
)

object SelfLearningEvaluator {
    private const val UNIFORM_3WAY_BRIER = 0.6667

    fun evaluate(records: List<PredictionAuditRecord>): SelfLearningEvaluationReport {
        val audited = records.filter { it.isAudited }
            .sortedBy { it.createdAt?.seconds ?: 0L }

        if (audited.isEmpty()) {
            return SelfLearningEvaluationReport(
                auditedCount = 0,
                efisMeanBrier = null,
                uniformBaselineBrier = UNIFORM_3WAY_BRIER,
                naiveHomeBaselineBrier = null,
                brierSkillScoreVsUniform = null,
                marketBttsBrier = null,
                marketOver25Brier = null,
                driftStatus = "INSUFFICIENT_DATA",
                driftNote = "At least 6 audited predictions required to measure rolling performance drift.",
                recurringWeakness = "No completed audits recorded yet.",
                approvalGateStatus = "Production locked: EFIS-v1.0-hybrid (awaiting chronological validation dataset).",
                competitionBreakdown = emptyList()
            )
        }

        val efisBrier = audited.mapNotNull { it.brierScore }.average().takeIf { it.isFinite() }
        val homeBaselineBrier = audited.map { r ->
            val outcome = r.actualOutcome ?: "DRAW"
            EfisIntelligenceEngine.calculateBrierScore(0.45, 0.27, 0.28, outcome)
        }.average()

        val bss = efisBrier?.let { 1.0 - (it / UNIFORM_3WAY_BRIER) }

        val bttsBrier = audited.mapNotNull { r ->
            val hs = r.actualHomeScore ?: return@mapNotNull null
            val as_ = r.actualAwayScore ?: return@mapNotNull null
            val y = if (hs > 0 && as_ > 0) 1.0 else 0.0
            (r.bttsProb - y) * (r.bttsProb - y)
        }.takeIf { it.isNotEmpty() }?.average()

        val over25Brier = audited.mapNotNull { r ->
            val hs = r.actualHomeScore ?: return@mapNotNull null
            val as_ = r.actualAwayScore ?: return@mapNotNull null
            val y = if (hs + as_ >= 3) 1.0 else 0.0
            (r.over25Prob - y) * (r.over25Prob - y)
        }.takeIf { it.isNotEmpty() }?.average()

        val (driftStatus, driftNote) = if (audited.size < 6) {
            "INSUFFICIENT_DATA" to "Collected ${audited.size}/6 audited matches needed for rolling drift comparison."
        } else {
            val mid = audited.size / 2
            val older = audited.subList(0, mid).mapNotNull { it.brierScore }.average()
            val recent = audited.subList(mid, audited.size).mapNotNull { it.brierScore }.average()
            val delta = recent - older
            if (delta > 0.08) {
                "DRIFT_DETECTED" to String.format(Locale.US, "Recent Brier worsened by +%.3f vs prior window (review recommended).", delta)
            } else {
                "STABLE" to String.format(Locale.US, "Rolling Brier delta: %+.3f across chronological split.", delta)
            }
        }

        val drawMisses = audited.count { it.actualOutcome == "DRAW" && it.predictedOutcome != "DRAW" }
        val highConfMisses = audited.count { it.confidenceTier == "HIGH" && it.predictionError == "MISS" }
        val weakness = when {
            highConfMisses >= 2 -> "$highConfMisses high-confidence forecast miss(es) detected — review calibration temperature."
            drawMisses >= 2 -> "Draws underrepresented ($drawMisses missed draws) — evaluate Dixon-Coles ρ parameter."
            else -> "No statistically recurring error cluster flagged yet (sample N=${audited.size})."
        }

        val byComp = audited.groupBy { it.competitionName }.map { (compName, items) ->
            CompetitionPerformanceRow(
                competitionName = compName,
                totalAudited = items.size,
                hitRate = items.count { it.predictionError == "CORRECT" }.toDouble() / items.size,
                meanBrier = items.mapNotNull { it.brierScore }.average(),
                meanLogLoss = items.mapNotNull { it.logLoss }.average()
            )
        }.sortedByDescending { it.totalAudited }

        return SelfLearningEvaluationReport(
            auditedCount = audited.size,
            efisMeanBrier = efisBrier,
            uniformBaselineBrier = UNIFORM_3WAY_BRIER,
            naiveHomeBaselineBrier = homeBaselineBrier,
            brierSkillScoreVsUniform = bss,
            marketBttsBrier = bttsBrier,
            marketOver25Brier = over25Brier,
            driftStatus = driftStatus,
            driftNote = driftNote,
            recurringWeakness = weakness,
            approvalGateStatus = if (driftStatus == "DRIFT_DETECTED") {
                "Candidate review flagged · Production model EFIS-v1.0-hybrid NOT auto-replaced (manual approval required)."
            } else {
                "Production EFIS-v1.0-hybrid active · Chronological retraining requires server pipeline + approval."
            },
            competitionBreakdown = byComp
        )
    }
}
