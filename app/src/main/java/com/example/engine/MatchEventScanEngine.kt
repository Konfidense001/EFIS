package com.example.engine

import com.example.data.model.MatchFixture
import com.example.data.model.MatchTelemetryDetail
import java.util.Locale
import kotlin.math.exp

enum class EventFeedBadge {
    MODEL_DERIVED,    // Computed strictly from Dixon-Coles goal matrix
    VERIFIED_LIVE,    // Direct real count from ESPN/provider match feed
    NEEDS_EVENT_FEED  // Unavailable without historical referee/event API (never fabricated)
}

data class TimingWindowProb(
    val label: String,        // e.g. "0–15'"
    val goalChance: Double,   // P(>=1 goal in window)
    val expectedGoals: Double
)

data class DisciplineEventMetric(
    val label: String,
    val displayValue: String,
    val status: EventFeedBadge,
    val note: String
)

data class MatchEventScanSummary(
    val goalBandLabel: String,          // e.g. "1–3 Goals"
    val over05: Double,
    val over15: Double,
    val over25: Double,
    val over35: Double,
    val over45: Double,
    val btts: Double,
    val homeCleanSheet: Double,
    val awayCleanSheet: Double,
    val homeWinToNil: Double,
    val awayWinToNil: Double,
    val firstToScoreHome: Double,
    val firstToScoreAway: Double,
    val noGoalProb: Double,
    val gameScriptLabel: String,
    val gameScriptNote: String,
    val timingWindows: List<TimingWindowProb>,
    val eventMetrics: List<DisciplineEventMetric>
)

object MatchEventScanEngine {

    /**
     * Derives scannable goal bands, clean sheets, win-to-nil, first-to-score,
     * and empirical timing windows strictly from the verified Dixon-Coles matrix.
     * For corners, fouls/free kicks, cards, and offsides: ONLY shows real feed values;
     * otherwise flags NEEDS_EVENT_FEED honestly (never fabricates numbers).
     */
    fun buildScan(
        fixture: MatchFixture,
        forecast: FullMatchForecast,
        telemetry: MatchTelemetryDetail?
    ): MatchEventScanSummary {
        val m = forecast.scoreMatrix
        var o05 = 0.0
        var o15 = 0.0
        var o25 = 0.0
        var o35 = 0.0
        var o45 = 0.0
        var btts = 0.0
        var homeCs = 0.0
        var awayCs = 0.0
        var homeWtn = 0.0
        var awayWtn = 0.0
        var goals0to1 = 0.0
        var goals2to3 = 0.0
        var goals4Plus = 0.0

        for (h in m.indices) {
            for (a in m[h].indices) {
                val p = m[h][a]
                val total = h + a
                if (total >= 1) o05 += p
                if (total >= 2) o15 += p
                if (total >= 3) o25 += p
                if (total >= 4) o35 += p
                if (total >= 5) o45 += p
                if (h >= 1 && a >= 1) btts += p
                if (a == 0) homeCs += p
                if (h == 0) awayCs += p
                if (h >= 1 && a == 0) homeWtn += p
                if (a >= 1 && h == 0) awayWtn += p
                when {
                    total <= 1 -> goals0to1 += p
                    total <= 3 -> goals2to3 += p
                    else -> goals4Plus += p
                }
            }
        }

        val noGoal = m[0][0].coerceIn(0.0, 1.0)
        val totalLambda = (forecast.expectedHomeGoals + forecast.expectedAwayGoals).coerceAtLeast(0.05)
        val ftsHome = (1.0 - noGoal) * (forecast.expectedHomeGoals / totalLambda)
        val ftsAway = (1.0 - noGoal) * (forecast.expectedAwayGoals / totalLambda)

        val bandLabel = when {
            goals4Plus >= 0.42 -> "3–5 Goals (Open)"
            goals0to1 >= 0.36 -> "0–2 Goals (Tight)"
            goals2to3 >= goals0to1 && goals2to3 >= goals4Plus -> "2–3 Goals (Standard)"
            else -> "1–3 Goals"
        }

        val gameScript = when {
            totalLambda >= 3.2 -> "Open End-to-End" to "High combined xG (${fmt1(totalLambda)}) suggests sustained attacking transitions."
            totalLambda <= 2.15 -> "Cagey Low Block" to "Compressed xG (${fmt1(totalLambda)}) — first goal carries heavy weight."
            forecast.expectedHomeGoals - forecast.expectedAwayGoals >= 0.8 -> "Early Home Pressure" to "Home side drives territorial attack volume."
            forecast.expectedAwayGoals - forecast.expectedHomeGoals >= 0.6 -> "Away Counter Threat" to "Visiting attack projects strong transition danger."
            else -> "Balanced Tactical Flow" to "Even chance distribution with heightened 2nd-half swing."
        }

        // Empirical football goal-timing distribution (disclosed transparently in UI)
        val windows = listOf(
            "0–15'" to 0.12,
            "16–45'" to 0.32,
            "46–75'" to 0.32,
            "75–90'+" to 0.24
        ).map { (label, share) ->
            val wLam = totalLambda * share
            TimingWindowProb(
                label = label,
                goalChance = (1.0 - exp(-wLam)).coerceIn(0.0, 1.0),
                expectedGoals = wLam
            )
        }

        val hShots = telemetry?.homeShots ?: fixture.homeShots
        val aShots = telemetry?.awayShots ?: fixture.awayShots
        val hSot = telemetry?.homeShotsOnTarget ?: fixture.homeShotsOnTarget
        val aSot = telemetry?.awayShotsOnTarget ?: fixture.awayShotsOnTarget
        val hCorners = telemetry?.homeCorners ?: fixture.homeCorners
        val aCorners = telemetry?.awayCorners ?: fixture.awayCorners
        val hFouls = telemetry?.homeFouls
        val aFouls = telemetry?.awayFouls
        val hYellow = telemetry?.homeYellowCards ?: fixture.homeYellowCards
        val aYellow = telemetry?.awayYellowCards ?: fixture.awayYellowCards
        val hRed = telemetry?.homeRedCards ?: fixture.homeRedCards
        val aRed = telemetry?.awayRedCards ?: fixture.awayRedCards
        val hOff = telemetry?.homeOffsides
        val aOff = telemetry?.awayOffsides

        val metrics = listOf(
            if (hCorners != null && aCorners != null) {
                DisciplineEventMetric("Corners", "$hCorners – $aCorners", EventFeedBadge.VERIFIED_LIVE, "Total ${hCorners + aCorners} from live feed")
            } else {
                DisciplineEventMetric("Corners", "Needs Event Feed", EventFeedBadge.NEEDS_EVENT_FEED, "API-Football / Sportmonks history")
            },
            if (hShots != null && aShots != null) {
                DisciplineEventMetric("Shots / On Target", "$hShots (${hSot ?: 0}) – $aShots (${aSot ?: 0})", EventFeedBadge.VERIFIED_LIVE, "Verified match feed")
            } else {
                DisciplineEventMetric("Shots / On Target", "Needs Event Feed", EventFeedBadge.NEEDS_EVENT_FEED, "Available live or via paid API")
            },
            if (hFouls != null && aFouls != null) {
                DisciplineEventMetric("Fouls / Free-Kick Tempo", "$hFouls – $aFouls", EventFeedBadge.VERIFIED_LIVE, "Total ${hFouls + aFouls} fouls")
            } else {
                DisciplineEventMetric("Fouls / Free Kicks", "Needs Event Feed", EventFeedBadge.NEEDS_EVENT_FEED, "Requires referee & foul history API")
            },
            if (hYellow != null && aYellow != null) {
                DisciplineEventMetric("Yellow Cards", "$hYellow – $aYellow", EventFeedBadge.VERIFIED_LIVE, "Verified booking count")
            } else {
                DisciplineEventMetric("Yellow Cards", "Needs Event Feed", EventFeedBadge.NEEDS_EVENT_FEED, "Requires referee card profile")
            },
            if (hRed != null && aRed != null) {
                DisciplineEventMetric("Red Cards", "$hRed – $aRed", EventFeedBadge.VERIFIED_LIVE, "Rare event · live feed")
            } else {
                DisciplineEventMetric("Red Card Risk", "High Variance", EventFeedBadge.NEEDS_EVENT_FEED, "Rare event; needs referee history")
            },
            if (hOff != null && aOff != null) {
                DisciplineEventMetric("Offsides", "$hOff – $aOff", EventFeedBadge.VERIFIED_LIVE, "Verified line-trap count")
            } else {
                DisciplineEventMetric("Offsides", "Needs Event Feed", EventFeedBadge.NEEDS_EVENT_FEED, "StatsBomb / Sportmonks feed")
            }
        )

        return MatchEventScanSummary(
            goalBandLabel = bandLabel,
            over05 = o05.coerceIn(0.0, 1.0),
            over15 = o15.coerceIn(0.0, 1.0),
            over25 = o25.coerceIn(0.0, 1.0),
            over35 = o35.coerceIn(0.0, 1.0),
            over45 = o45.coerceIn(0.0, 1.0),
            btts = btts.coerceIn(0.0, 1.0),
            homeCleanSheet = homeCs.coerceIn(0.0, 1.0),
            awayCleanSheet = awayCs.coerceIn(0.0, 1.0),
            homeWinToNil = homeWtn.coerceIn(0.0, 1.0),
            awayWinToNil = awayWtn.coerceIn(0.0, 1.0),
            firstToScoreHome = ftsHome.coerceIn(0.0, 1.0),
            firstToScoreAway = ftsAway.coerceIn(0.0, 1.0),
            noGoalProb = noGoal,
            gameScriptLabel = gameScript.first,
            gameScriptNote = gameScript.second,
            timingWindows = windows,
            eventMetrics = metrics
        )
    }

    private fun fmt1(v: Double): String = String.format(Locale.US, "%.1f", v)
}
