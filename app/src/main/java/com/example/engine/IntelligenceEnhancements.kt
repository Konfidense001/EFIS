package com.example.engine

import com.example.data.model.MatchFixture
import com.example.data.model.MatchTelemetryDetail
import com.example.data.model.StandingRow
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Plain-English match verdict with transparent evidence, risk warning,
 * data completeness score, and readability index (so noisy fixtures can be skipped honestly).
 */
data class MatchVerdictSummary(
    val headline: String,
    val recommendationLabel: String, // "STRONG READ", "MODERATE READ", "LOW DATA · SKIP", "HIGH VARIANCE · SKIP"
    val shouldSkip: Boolean,
    val readabilityScore: Int, // 0..100
    val dataCompletenessPercent: Int, // 0..100
    val drivers: List<String>, // Top 3 concrete reasons FOR
    val mainRisk: String // 1 clear risk AGAINST
)

data class FormMomentum(
    val rawForm: String,
    val weightedPointsPerMatch: Double, // 0..3
    val trendLabel: String // "Surging", "Steady", "Cooling"
)

data class MatchContextSignals(
    val homeForm: FormMomentum?,
    val awayForm: FormMomentum?,
    val lineupStatus: String, // "CONFIRMED", "PARTIAL", "PENDING"
    val restNote: String,
    val isCongestedFixture: Boolean,
    val venueDisplay: String?,
    val styleMatchupTitle: String,
    val styleBars: List<StyleComparisonBar>,
    val externalContextNote: String
)

data class StyleComparisonBar(
    val label: String,
    val homeValue: Float, // 0..1
    val awayValue: Float, // 0..1
    val homeText: String,
    val awayText: String
)

data class WhatIfScenario(
    val homeKeyPlayerOut: Boolean = false,
    val awayKeyPlayerOut: Boolean = false,
    val homeRedCard: Boolean = false,
    val awayRedCard: Boolean = false,
    val openingGoalState: Int = 0 // 0 = 0-0, +1 = Home leads 1-0, -1 = Away leads 0-1
) {
    val isModified: Boolean
        get() = homeKeyPlayerOut || awayKeyPlayerOut || homeRedCard || awayRedCard || openingGoalState != 0
}

data class WhatIfResult(
    val adjustedLambdaHome: Double,
    val adjustedLambdaAway: Double,
    val probs: OutcomeProbs,
    val bttsProb: Double,
    val over25Prob: Double,
    val deltaHome: Double,
    val deltaDraw: Double,
    val deltaAway: Double
)

data class GlossaryEntry(
    val term: String,
    val shortDef: String,
    val tip: String
)

data class TeamComparisonResult(
    val home: StandingRow,
    val away: StandingRow,
    val projectedProbs: OutcomeProbs,
    val expectedHomeGoals: Double,
    val expectedAwayGoals: Double,
    val homeStyle: String,
    val awayStyle: String,
    val edgeSummary: String
)

object IntelligenceEnhancements {

    val glossaryEntries: List<GlossaryEntry> = listOf(
        GlossaryEntry(
            term = "xG / λ",
            shortDef = "Expected Goals — the average number of goals a team is projected to score based on chance quality and attack/defense strength.",
            tip = "Higher xG means more scoring threat, even if recent final scores were unlucky."
        ),
        GlossaryEntry(
            term = "Elo",
            shortDef = "A dynamic strength rating centered near 1500. Winning matches and strong goal difference push a team higher.",
            tip = "A 150-point Elo gap usually indicates a clear quality advantage."
        ),
        GlossaryEntry(
            term = "BTTS",
            shortDef = "Both Teams To Score — the probability that both clubs score at least 1 goal each.",
            tip = "Rises sharply when two open-attacking teams with leaky defenses meet."
        ),
        GlossaryEntry(
            term = "O2.5",
            shortDef = "Over 2.5 Goals — the chance a match finishes with 3 or more total goals.",
            tip = "Look at combined λ+μ: totals above 2.9 usually favor higher-scoring games."
        ),
        GlossaryEntry(
            term = "Double Chance",
            shortDef = "Combined probability of two outcomes (e.g., 1X = Home win or Draw; X2 = Draw or Away win).",
            tip = "Useful when a draw is heavily weighted in tight, low-scoring fixtures."
        ),
        GlossaryEntry(
            term = "Readability",
            shortDef = "A 0–100 score combining standings sample size, data completeness, and how closely all models agree.",
            tip = "High readability means cleaner evidence—NOT a guaranteed outcome."
        ),
        GlossaryEntry(
            term = "Disagreement (JS-Div)",
            shortDef = "Measures how far apart Dixon-Coles, Elo, Bivariate Poisson, Markov, and Logistic models are.",
            tip = "Wide spread (>16%) signals high variance where cautious skipping is smarter."
        ),
        GlossaryEntry(
            term = "Brier Score",
            shortDef = "Measures prediction accuracy AND calibration after full time. Lower is better (0.00 = perfect, 0.67 = random 3-way).",
            tip = "Beating the baseline over many audited matches proves real skill."
        ),
        GlossaryEntry(
            term = "LogLoss",
            shortDef = "Heavily penalizes being very confident and wrong. Lower is better.",
            tip = "Encourages honest probabilities instead of exaggerated 90% calls."
        ),
        GlossaryEntry(
            term = "Dixon-Coles",
            shortDef = "A refined football Poisson model that corrects low-score ties like 0–0, 1–0, and 1–1.",
            tip = "More realistic for tight tactical matches than basic independent Poisson."
        ),
        GlossaryEntry(
            term = "Monte Carlo",
            shortDef = "Runs thousands of simulated matches using seeded Poisson draws to check stability of scores and totals.",
            tip = "More trials reduce simulation noise in estimated goal distributions."
        ),
        GlossaryEntry(
            term = "Uncertainty Band",
            shortDef = "Shows the approximate ±% margin of error around probabilities based on sample size and model spread.",
            tip = "A tight band (±4–6%) means steadier model consensus."
        )
    )

    fun parseWeightedForm(formRaw: String?): FormMomentum? {
        val cleaned = formRaw?.uppercase(Locale.US)?.filter { it == 'W' || it == 'D' || it == 'L' }.orEmpty()
        if (cleaned.isEmpty()) return null
        // Assume most recent match is at the end (ESPN format e.g. "WWDLW")
        val recent = cleaned.takeLast(5)
        var wSum = 0.0
        var ptsSum = 0.0
        val count = recent.length
        recent.forEachIndexed { idx, ch ->
            val ageFromLatest = (count - 1) - idx
            val weight = 0.78.pow(ageFromLatest.toDouble()) // exponential decay toward newest
            val pts = when (ch) {
                'W' -> 3.0
                'D' -> 1.0
                else -> 0.0
            }
            ptsSum += pts * weight
            wSum += weight
        }
        val weightedPpm = if (wSum > 0) ptsSum / wSum else 0.0
        val trend = when {
            weightedPpm >= 2.1 -> "Surging"
            weightedPpm >= 1.15 -> "Steady"
            else -> "Cooling"
        }
        return FormMomentum(
            rawForm = recent,
            weightedPointsPerMatch = weightedPpm,
            trendLabel = trend
        )
    }

    fun evaluateDataCompleteness(
        fixture: MatchFixture,
        forecast: FullMatchForecast,
        telemetry: MatchTelemetryDetail?
    ): Int {
        var score = 20 // Verified fixture identity & schedule
        if (!forecast.isPriorOnly) {
            score += if (minOf(forecast.dataSampleHome, forecast.dataSampleAway) >= 12) 30 else 18
        }
        if (!fixture.homeTeam.form.isNullOrBlank() || !fixture.awayTeam.form.isNullOrBlank()) score += 10
        if (!fixture.venue.isNullOrBlank()) score += 5
        if (telemetry != null) {
            if (telemetry.homeLineup.isNotEmpty() || telemetry.awayLineup.isNotEmpty()) score += 15
            if (telemetry.injuries.isNotEmpty()) score += 5
            if (telemetry.homeShots != null || telemetry.homePossession != null) score += 10
            if (telemetry.homeXg != null || telemetry.awayXg != null) score += 5
        }
        return score.coerceIn(10, 100)
    }

    fun buildVerdictSummary(
        fixture: MatchFixture,
        forecast: FullMatchForecast,
        telemetry: MatchTelemetryDetail?
    ): MatchVerdictSummary {
        val completeness = evaluateDataCompleteness(fixture, forecast, telemetry)
        val p = forecast.calibratedProbs
        val homeName = fixture.homeTeam.shortName
        val awayName = fixture.awayTeam.shortName

        // Readability rewards strong sample size, tight model agreement, and high data completeness
        val sampleBonus = when {
            forecast.isPriorOnly -> 0
            minOf(forecast.dataSampleHome, forecast.dataSampleAway) >= 15 -> 30
            minOf(forecast.dataSampleHome, forecast.dataSampleAway) >= 8 -> 20
            else -> 10
        }
        val agreementBonus = ((1.0 - (forecast.maxModelSpread / 0.30).coerceIn(0.0, 1.0)) * 30.0).roundToInt()
        val clarityBonus = ((abs(p.maxProb - 0.36) / 0.36).coerceIn(0.0, 1.0) * 15.0).roundToInt()
        val completenessPart = (completeness * 0.25).roundToInt()
        val readability = (sampleBonus + agreementBonus + clarityBonus + completenessPart).coerceIn(8, 98)

        val shouldSkip = forecast.isPriorOnly || forecast.maxModelSpread >= 0.20 || readability < 42
        val recLabel = when {
            forecast.isPriorOnly -> "LOW DATA · SKIP"
            forecast.maxModelSpread >= 0.20 -> "HIGH VARIANCE · SKIP"
            readability >= 72 && p.maxProb >= 0.50 -> "STRONG READ"
            readability >= 54 -> "MODERATE READ"
            else -> "CAUTIOUS READ"
        }

        val favTeam = when (p.favoriteLabel) {
            "HOME" -> "$homeName win lean"
            "AWAY" -> "$awayName win lean"
            else -> "Tight draw profile"
        }
        val headline = when {
            forecast.isPriorOnly -> "Thin standings evidence — treat as baseline prior only."
            shouldSkip -> "Noisy matchup ($favTeam at ${(p.maxProb * 100).toInt()}%) — consider skipping."
            p.maxProb >= 0.56 -> "$favTeam (${(p.maxProb * 100).toInt()}%) backed by multi-engine consensus."
            forecast.over25Prob >= 0.62 -> "Open tempo profile: $favTeam with elevated goal expectation (${fmt1(forecast.expectedHomeGoals + forecast.expectedAwayGoals)} total xG)."
            else -> "Balanced contest — slight $favTeam (${(p.maxProb * 100).toInt()}%), draw ${(p.draw * 100).toInt()}%."
        }

        val drivers = mutableListOf<String>()
        val eloDiff = (forecast.homeElo - forecast.awayElo).roundToInt()
        if (!forecast.isPriorOnly && abs(eloDiff) >= 35) {
            val stronger = if (eloDiff > 0) homeName else awayName
            drivers.add("$stronger holds a ${abs(eloDiff)}-pt Elo strength edge (N=${forecast.dataSampleHome}/${forecast.dataSampleAway}).")
        } else if (!forecast.isPriorOnly) {
            drivers.add("Evenly matched ratings (Elo ${forecast.homeElo.toInt()} vs ${forecast.awayElo.toInt()}) keep draw weight high.")
        } else {
            drivers.add("League prior fallback applied because full season rows are not yet published.")
        }

        val homeForm = parseWeightedForm(fixture.homeTeam.form)
        val awayForm = parseWeightedForm(fixture.awayTeam.form)
        if (homeForm != null && awayForm != null) {
            val formEdge = homeForm.weightedPointsPerMatch - awayForm.weightedPointsPerMatch
            if (abs(formEdge) >= 0.45) {
                val hot = if (formEdge > 0) homeName else awayName
                val hotForm = if (formEdge > 0) homeForm else awayForm
                drivers.add("$hot carries sharper recent form (${hotForm.rawForm} · ${hotForm.trendLabel}).")
            }
        }

        val totalXg = forecast.expectedHomeGoals + forecast.expectedAwayGoals
        drivers.add(
            String.format(
                Locale.US,
                "Projected %.2f–%.2f goals (BTTS %d%% · O2.5 %d%%).",
                forecast.expectedHomeGoals,
                forecast.expectedAwayGoals,
                (forecast.bttsProb * 100).toInt(),
                (forecast.over25Prob * 100).toInt()
            )
        )

        if (telemetry != null && (telemetry.homeLineup.isNotEmpty() || telemetry.awayLineup.isNotEmpty())) {
            drivers.add("Verified lineups loaded (${telemetry.homeLineup.count { it.isStarter }} vs ${telemetry.awayLineup.count { it.isStarter }} starters).")
        } else if (drivers.size < 3) {
            drivers.add(
                if (forecast.maxModelSpread < 0.12) "Tight cross-engine agreement (${(forecast.maxModelSpread * 100).toInt()}% spread)."
                else "Double chance 1X/X2 offers safer context (total xG ${fmt1(totalXg)})."
            )
        }

        val mainRisk = when {
            forecast.isPriorOnly -> "Missing verified league standings for one or both teams."
            telemetry == null || (telemetry.homeLineup.isEmpty() && telemetry.awayLineup.isEmpty()) ->
                "Starting XIs are not confirmed yet — late rotation or injuries can swing probabilities."
            forecast.maxModelSpread >= 0.16 ->
                "Engines diverge by ${(forecast.maxModelSpread * 100).toInt()}%, indicating upset or tactical variance."
            telemetry.injuries.isNotEmpty() ->
                "${telemetry.injuries.size} verified availability report(s) may disrupt chemistry or tempo."
            p.draw >= 0.28 ->
                "Draw chance is elevated (${(p.draw * 100).toInt()}%) — a single mistake or low block can hold a tie."
            else ->
                "Red cards, early goals, or finishing variance can quickly overturn pre-match expectations."
        }

        return MatchVerdictSummary(
            headline = headline,
            recommendationLabel = recLabel,
            shouldSkip = shouldSkip,
            readabilityScore = readability,
            dataCompletenessPercent = completeness,
            drivers = drivers.take(3),
            mainRisk = mainRisk
        )
    }

    fun buildContextSignals(
        fixture: MatchFixture,
        allFixtures: List<MatchFixture>,
        homeRow: StandingRow?,
        awayRow: StandingRow?,
        telemetry: MatchTelemetryDetail?
    ): MatchContextSignals {
        val homeForm = parseWeightedForm(fixture.homeTeam.form)
        val awayForm = parseWeightedForm(fixture.awayTeam.form)

        val hStarters = telemetry?.homeLineup?.count { it.isStarter } ?: 0
        val aStarters = telemetry?.awayLineup?.count { it.isStarter } ?: 0
        val lineupStatus = when {
            hStarters >= 11 && aStarters >= 11 -> "CONFIRMED"
            hStarters > 0 || aStarters > 0 -> "PARTIAL"
            else -> "PENDING"
        }

        // Real turnaround check strictly against other loaded fixtures for these teams
        val dayMs = 86_400_000L
        val nearbyMatch = allFixtures.firstOrNull { other ->
            other.id != fixture.id &&
                (other.homeTeam.name.equals(fixture.homeTeam.name, ignoreCase = true) ||
                    other.awayTeam.name.equals(fixture.homeTeam.name, ignoreCase = true) ||
                    other.homeTeam.name.equals(fixture.awayTeam.name, ignoreCase = true) ||
                    other.awayTeam.name.equals(fixture.awayTeam.name, ignoreCase = true)) &&
                abs(other.kickoffEpochMs - fixture.kickoffEpochMs) in 1L..(3L * dayMs)
        }
        val isCongested = nearbyMatch != null
        val restNote = if (nearbyMatch != null) {
            val days = (abs(nearbyMatch.kickoffEpochMs - fixture.kickoffEpochMs) / dayMs.toDouble()).coerceAtLeast(1.0)
            "Tight turnaround (~${fmt1(days)}d) detected vs another loaded fixture — watch for rotation."
        } else {
            "No back-to-back congestion found within loaded ±3 day schedule window."
        }

        val hAtk = homeRow?.gfPerMatch ?: 1.35
        val aAtk = awayRow?.gfPerMatch ?: 1.35
        val hDef = homeRow?.gaPerMatch ?: 1.35
        val aDef = awayRow?.gaPerMatch ?: 1.35
        val hDefStrength = (2.6 - hDef).coerceIn(0.2, 2.4)
        val aDefStrength = (2.6 - aDef).coerceIn(0.2, 2.4)

        val bars = mutableListOf(
            StyleComparisonBar(
                label = "Attack Output",
                homeValue = (hAtk / 2.8).toFloat().coerceIn(0.08f, 1f),
                awayValue = (aAtk / 2.8).toFloat().coerceIn(0.08f, 1f),
                homeText = "${fmt2(hAtk)}/m",
                awayText = "${fmt2(aAtk)}/m"
            ),
            StyleComparisonBar(
                label = "Defensive Solidity",
                homeValue = (hDefStrength / 2.4).toFloat().coerceIn(0.08f, 1f),
                awayValue = (aDefStrength / 2.4).toFloat().coerceIn(0.08f, 1f),
                homeText = "${fmt2(hDef)} GA",
                awayText = "${fmt2(aDef)} GA"
            ),
            StyleComparisonBar(
                label = "Points Rate",
                homeValue = ((homeRow?.ppg ?: 1.3) / 3.0).toFloat().coerceIn(0.08f, 1f),
                awayValue = ((awayRow?.ppg ?: 1.3) / 3.0).toFloat().coerceIn(0.08f, 1f),
                homeText = fmt2(homeRow?.ppg ?: 0.0),
                awayText = fmt2(awayRow?.ppg ?: 0.0)
            )
        )
        val hPoss = telemetry?.homePossession ?: fixture.homePossession
        val aPoss = telemetry?.awayPossession ?: fixture.awayPossession
        if (hPoss != null && aPoss != null) {
            bars.add(
                StyleComparisonBar(
                    label = "Possession Share",
                    homeValue = (hPoss / 100.0).toFloat().coerceIn(0.1f, 0.9f),
                    awayValue = (aPoss / 100.0).toFloat().coerceIn(0.1f, 0.9f),
                    homeText = "${hPoss.toInt()}%",
                    awayText = "${aPoss.toInt()}%"
                )
            )
        }

        val matchupTitle = when {
            hAtk >= 1.8 && aAtk >= 1.8 -> "Open Transition Duel"
            hDef <= 1.0 && aDef <= 1.0 -> "Compact Tactical Chess Match"
            hAtk >= 1.8 && aDef <= 1.0 -> "Home Pressure vs Low Block"
            aAtk >= 1.8 && hDef <= 1.0 -> "Away Counter vs Home Block"
            else -> "Balanced League Matchup"
        }

        return MatchContextSignals(
            homeForm = homeForm,
            awayForm = awayForm,
            lineupStatus = lineupStatus,
            restNote = restNote,
            isCongestedFixture = isCongested,
            venueDisplay = fixture.venue?.takeIf { it.isNotBlank() },
            styleMatchupTitle = matchupTitle,
            styleBars = bars,
            externalContextNote = "Weather, pitch surface, altitude & referee card tendencies require a licensed external telemetry feed (not fabricated)."
        )
    }

    /** Interactive What-If simulator grounded directly on Dixon-Coles math */
    fun simulateWhatIf(
        base: FullMatchForecast,
        scenario: WhatIfScenario
    ): WhatIfResult {
        var lam = base.expectedHomeGoals
        var mu = base.expectedAwayGoals

        if (scenario.homeKeyPlayerOut) {
            lam *= 0.88
            mu *= 1.04
        }
        if (scenario.awayKeyPlayerOut) {
            mu *= 0.88
            lam *= 1.04
        }
        if (scenario.homeRedCard) {
            lam *= 0.78
            mu *= 1.15
        }
        if (scenario.awayRedCard) {
            mu *= 0.78
            lam *= 1.15
        }

        val hs = if (scenario.openingGoalState == 1) 1 else 0
        val as_ = if (scenario.openingGoalState == -1) 1 else 0
        // If an opening goal happened (~25'–35' avg), slightly trim remaining goal window (~0.80)
        val remScale = if (scenario.openingGoalState != 0) 0.80 else 1.0
        val adjLam = (lam * remScale).coerceIn(0.12, 4.5)
        val adjMu = (mu * remScale).coerceIn(0.12, 4.5)

        val matrix = EngineAStatistical.buildDixonColesMatrix(adjLam, adjMu)
        var pH = 0.0
        var pD = 0.0
        var pA = 0.0
        var btts = 0.0
        var over25 = 0.0
        for (dh in matrix.indices) {
            for (da in matrix[dh].indices) {
                val fh = hs + dh
                val fa = as_ + da
                val p = matrix[dh][da]
                when {
                    fh > fa -> pH += p
                    fh == fa -> pD += p
                    else -> pA += p
                }
                if (fh > 0 && fa > 0) btts += p
                if (fh + fa >= 3) over25 += p
            }
        }
        val probs = OutcomeProbs(pH, pD, pA).normalized()
        return WhatIfResult(
            adjustedLambdaHome = adjLam,
            adjustedLambdaAway = adjMu,
            probs = probs,
            bttsProb = btts.coerceIn(0.0, 1.0),
            over25Prob = over25.coerceIn(0.0, 1.0),
            deltaHome = probs.home - base.calibratedProbs.home,
            deltaDraw = probs.draw - base.calibratedProbs.draw,
            deltaAway = probs.away - base.calibratedProbs.away
        )
    }

    /** Real neutral-site/home-indexed team comparison using Dixon-Coles */
    fun compareTeams(home: StandingRow, away: StandingRow): TeamComparisonResult {
        val leagueAvg = ((home.gfPerMatch + away.gfPerMatch) / 2.0).coerceIn(0.95, 2.0)
        val hAtk = ((home.gfPerMatch + 0.5) / (leagueAvg + 0.5)).coerceIn(0.55, 1.85)
        val hDef = ((home.gaPerMatch + 0.5) / (leagueAvg + 0.5)).coerceIn(0.55, 1.85)
        val aAtk = ((away.gfPerMatch + 0.5) / (leagueAvg + 0.5)).coerceIn(0.55, 1.85)
        val aDef = ((away.gaPerMatch + 0.5) / (leagueAvg + 0.5)).coerceIn(0.55, 1.85)

        val lam = (leagueAvg * hAtk * aDef * 1.10).coerceIn(0.35, 3.8)
        val mu = (leagueAvg * aAtk * hDef * 0.96).coerceIn(0.35, 3.6)
        val matrix = EngineAStatistical.buildDixonColesMatrix(lam, mu)
        val probs = EngineAStatistical.probsFromMatrix(matrix)

        fun styleOf(r: StandingRow): String = when {
            r.gfPerMatch >= 1.75 && r.gaPerMatch <= 1.05 -> "Dominant"
            r.gfPerMatch >= 1.65 -> "Open Attack"
            r.gaPerMatch <= 1.05 -> "Compact Block"
            else -> "Balanced"
        }
        val eloDelta = (home.estimatedElo - away.estimatedElo).roundToInt()
        val edgeSummary = when {
            eloDelta >= 60 -> "${home.shortName} holds a strong rating advantage (+$eloDelta Elo)."
            eloDelta <= -60 -> "${away.shortName} holds a strong rating advantage (+${abs(eloDelta)} Elo)."
            else -> "Closely matched clubs ($eloDelta Elo diff) — home edge & finishing decide margins."
        }
        return TeamComparisonResult(
            home = home,
            away = away,
            projectedProbs = probs,
            expectedHomeGoals = lam,
            expectedAwayGoals = mu,
            homeStyle = styleOf(home),
            awayStyle = styleOf(away),
            edgeSummary = edgeSummary
        )
    }

    fun buildShareBriefText(
        fixture: MatchFixture,
        forecast: FullMatchForecast,
        verdict: MatchVerdictSummary
    ): String {
        val p = forecast.calibratedProbs
        return buildString {
            appendLine("EFIS Match Intelligence Brief")
            appendLine("${fixture.homeTeam.name} vs ${fixture.awayTeam.name}")
            appendLine("Competition: ${fixture.competitionName}")
            appendLine("Verdict: ${verdict.recommendationLabel} (Readability ${verdict.readabilityScore}/100)")
            appendLine(verdict.headline)
            appendLine()
            appendLine(
                String.format(
                    Locale.US,
                    "Probabilities: Home %.1f%% | Draw %.1f%% | Away %.1f%%",
                    p.home * 100, p.draw * 100, p.away * 100
                )
            )
            appendLine(
                String.format(
                    Locale.US,
                    "Expected Goals: %.2f – %.2f | BTTS %.0f%% | Over 2.5 %.0f%%",
                    forecast.expectedHomeGoals, forecast.expectedAwayGoals,
                    forecast.bttsProb * 100, forecast.over25Prob * 100
                )
            )
            appendLine()
            appendLine("Top Drivers:")
            verdict.drivers.forEach { appendLine("• $it") }
            appendLine("Main Risk: ${verdict.mainRisk}")
            appendLine("Model: ${forecast.modelVersion} · Source: ${fixture.dataSource}")
            appendLine("Analytical forecast only — zero betting advice.")
        }
    }

    private fun fmt1(v: Double): String = String.format(Locale.US, "%.1f", v)
    private fun fmt2(v: Double): String = String.format(Locale.US, "%.2f", v)
}
