package com.example.engine

import com.example.data.model.MatchFixture
import com.example.data.providers.MatchWeatherInfo
import java.util.Locale
import kotlin.math.roundToInt

data class SlipLegAnalysis(
    val fixture: MatchFixture,
    val forecast: FullMatchForecast,
    val verdict: MatchVerdictSummary,
    val marketLabel: String,
    val marketProb: Double,
    val conservativeLabel: String,
    val conservativeProb: Double,
    val isHighRisk: Boolean,
    val riskReason: String?
)

data class SlipScanReport(
    val legs: List<SlipLegAnalysis>,
    val combinedProbability: Double,
    val conservativeCombinedProbability: Double,
    val avgReadability: Int,
    val riskGrade: String, // "LOW VARIANCE", "MODERATE", "HIGH VOLATILITY"
    val warnings: List<String>,
    val recommendation: String
)

/**
 * Ultra-fast sub-millisecond multi-match accumulator/edge scanner.
 * Runs purely over already-computed forecasts in memory with zero network overhead.
 */
object SlipScannerEngine {

    fun scan(
        selectedFixtures: List<MatchFixture>,
        forecasts: Map<String, FullMatchForecast>,
        weatherByFixture: Map<String, MatchWeatherInfo> = emptyMap(),
        useConservativeMode: Boolean = false
    ): SlipScanReport {
        val legs = selectedFixtures.take(5).mapNotNull { fix ->
            val fc = forecasts[fix.id] ?: return@mapNotNull null
            val verdict = IntelligenceEnhancements.buildVerdictSummary(fix, fc, null)
            val p = fc.calibratedProbs

            val dcHomeDraw = (p.home + p.draw).coerceIn(0.0, 0.99)
            val dcAwayDraw = (p.away + p.draw).coerceIn(0.0, 0.99)
            val (bestConservativeLabel, bestConservativeProb) = listOf(
                "${fix.homeTeam.shortName} or Draw" to dcHomeDraw,
                "${fix.awayTeam.shortName} or Draw" to dcAwayDraw,
                "Over 1.5 Goals" to fc.over15Prob
            ).maxByOrNull { it.second } ?: ("Over 1.5 Goals" to fc.over15Prob)

            val candidates = listOf(
                "${fix.homeTeam.shortName} Win" to p.home,
                "${fix.awayTeam.shortName} Win" to p.away,
                "Over 2.5 Goals" to fc.over25Prob,
                "BTTS Yes" to fc.bttsProb,
                bestConservativeLabel to bestConservativeProb
            )

            val primaryPick = if (useConservativeMode) {
                bestConservativeLabel to bestConservativeProb
            } else {
                candidates
                    .filter { it.second >= 0.56 }
                    .maxByOrNull { (label, prob) ->
                        // Slightly prefer high-signal direct outcomes when prob >= 58%
                        if ("Win" in label || "Over 2.5" in label || "BTTS" in label) prob + 0.03 else prob
                    }
                    ?: candidates.maxByOrNull { it.second }!!
            }

            val weather = weatherByFixture[fix.id]
            val weatherSlowdown = weather != null && weather.tempoMultiplier < 0.96
            val highRisk = verdict.shouldSkip || fc.isPriorOnly || fc.maxModelSpread >= 0.14 || primaryPick.second < 0.55
            val reason = when {
                fc.isPriorOnly -> "League-prior only (missing standings sample)"
                verdict.shouldSkip -> "Low readability (${verdict.readabilityScore}%): ${verdict.mainRisk}"
                fc.maxModelSpread >= 0.14 -> "Wide model spread (${(fc.maxModelSpread * 100).toInt()}%)"
                weatherSlowdown -> "Heavy weather (${weather?.conditionLabel}) slows tempo"
                primaryPick.second < 0.55 -> "Coin-flip margin (${(primaryPick.second * 100).toInt()}%)"
                else -> null
            }

            SlipLegAnalysis(
                fixture = fix,
                forecast = fc,
                verdict = verdict,
                marketLabel = primaryPick.first,
                marketProb = primaryPick.second.coerceIn(0.01, 0.99),
                conservativeLabel = bestConservativeLabel,
                conservativeProb = bestConservativeProb.coerceIn(0.01, 0.99),
                isHighRisk = highRisk,
                riskReason = reason
            )
        }

        if (legs.isEmpty()) {
            return SlipScanReport(
                legs = emptyList(),
                combinedProbability = 0.0,
                conservativeCombinedProbability = 0.0,
                avgReadability = 0,
                riskGrade = "EMPTY",
                warnings = emptyList(),
                recommendation = "Select 2–5 matches to run an edge & variance scan."
            )
        }

        var combined = 1.0
        var conservativeCombined = 1.0
        legs.forEach {
            combined *= it.marketProb
            conservativeCombined *= it.conservativeProb
        }

        val warnings = mutableListOf<String>()
        // Same-league correlation check
        val byComp = legs.groupBy { it.fixture.competitionName }.filterValues { it.size >= 2 }
        byComp.forEach { (comp, group) ->
            warnings.add("League correlation: ${group.size} legs share $comp (shared officiating/weather variance).")
        }
        // High-risk legs
        val riskyLegs = legs.filter { it.isHighRisk }
        if (riskyLegs.isNotEmpty()) {
            warnings.add("${riskyLegs.size} volatile leg(s): ${riskyLegs.joinToString { it.fixture.homeTeam.shortName + " v " + it.fixture.awayTeam.shortName }}.")
        }
        if (legs.size >= 4 && combined < 0.25) {
            warnings.add("4+ leg compounding drops combined probability to ${(combined * 100).roundToInt()}%.")
        }

        val avgRead = legs.map { it.verdict.readabilityScore }.average().roundToInt()
        val riskGrade = when {
            legs.size < 2 -> if (riskyLegs.isEmpty()) "SINGLE READ" else "VOLATILE"
            riskyLegs.size >= 2 || combined < 0.22 || avgRead < 55 -> "HIGH VOLATILITY"
            riskyLegs.isNotEmpty() || warnings.isNotEmpty() || combined < 0.40 -> "MODERATE"
            else -> "LOW VARIANCE"
        }

        val recommendation = when {
            legs.size < 2 -> "Add at least 1 more fixture to evaluate combined correlation and compounding risk."
            !useConservativeMode && conservativeCombined - combined >= 0.12 ->
                String.format(
                    Locale.US,
                    "Switching to Conservative Floor boosts combined probability from %.0f%% to %.0f%%.",
                    combined * 100,
                    conservativeCombined * 100
                )
            riskyLegs.isEmpty() ->
                "Clean multi-match structure: strong readability (${avgRead}%) with low inter-model divergence."
            else ->
                "Consider dropping or softening ${riskyLegs.first().fixture.homeTeam.shortName} vs ${riskyLegs.first().fixture.awayTeam.shortName} to stabilize variance."
        }

        return SlipScanReport(
            legs = legs,
            combinedProbability = combined.coerceIn(0.0, 1.0),
            conservativeCombinedProbability = conservativeCombined.coerceIn(0.0, 1.0),
            avgReadability = avgRead,
            riskGrade = riskGrade,
            warnings = warnings,
            recommendation = recommendation
        )
    }
}
