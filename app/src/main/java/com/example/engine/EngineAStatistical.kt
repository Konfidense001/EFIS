package com.example.engine

import com.example.data.model.MatchFixture
import com.example.data.model.StandingRow
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.random.Random

object EngineAStatistical {
    private const val MAX_GOALS = 7
    private const val DIXON_COLES_RHO = -0.11
    private const val HOME_ADVANTAGE_RATIO = 1.12
    private const val DEFAULT_LEAGUE_GOALS_PER_TEAM = 1.38

    data class LambdaPair(
        val homeLambda: Double,
        val awayMu: Double,
        val leagueAvgGoals: Double,
        val sampleHome: Int,
        val sampleAway: Int,
        val isPriorOnly: Boolean
    )

    /**
     * Bayesian Hierarchical shrinkage estimator (Gamma-Poisson conjugate) combining
     * observed league standings attack/defense rates with a league-wide prior.
     */
    fun estimateLambdas(
        fixture: MatchFixture,
        leagueStandings: List<StandingRow>,
        telemetry: com.example.data.model.MatchTelemetryDetail? = null,
        homeAdvRatio: Double = HOME_ADVANTAGE_RATIO,
        weatherTempoMultiplier: Double = 1.0
    ): LambdaPair {
        val totalPlayed = leagueStandings.sumOf { it.played }
        val totalGoals = leagueStandings.sumOf { it.goalsFor }
        val leagueAvg = if (totalPlayed > 0) {
            (totalGoals.toDouble() / totalPlayed.toDouble()).coerceIn(0.85, 2.2)
        } else {
            DEFAULT_LEAGUE_GOALS_PER_TEAM
        }

        val homeRow = findTeamRow(fixture.homeTeam.id, fixture.homeTeam.name, leagueStandings)
        val awayRow = findTeamRow(fixture.awayTeam.id, fixture.awayTeam.name, leagueStandings)

        val priorWeight = 6.0 // Shrinkage pseudo-matches
        val homeAttack = if (homeRow != null && homeRow.played > 0) {
            (homeRow.goalsFor + priorWeight * leagueAvg) / ((homeRow.played + priorWeight) * leagueAvg)
        } else 1.0
        val homeDefense = if (homeRow != null && homeRow.played > 0) {
            (homeRow.goalsAgainst + priorWeight * leagueAvg) / ((homeRow.played + priorWeight) * leagueAvg)
        } else 1.0
        val awayAttack = if (awayRow != null && awayRow.played > 0) {
            (awayRow.goalsFor + priorWeight * leagueAvg) / ((awayRow.played + priorWeight) * leagueAvg)
        } else 1.0
        val awayDefense = if (awayRow != null && awayRow.played > 0) {
            (awayRow.goalsAgainst + priorWeight * leagueAvg) / ((awayRow.played + priorWeight) * leagueAvg)
        } else 1.0

        // Bounded recency-weighted form adjustment when real form string is available
        val hForm = IntelligenceEnhancements.parseWeightedForm(fixture.homeTeam.form)
        val aForm = IntelligenceEnhancements.parseWeightedForm(fixture.awayTeam.form)
        val hFormMult = hForm?.let { (0.92 + (it.weightedPointsPerMatch / 3.0) * 0.16).coerceIn(0.92, 1.08) } ?: 1.0
        val aFormMult = aForm?.let { (0.92 + (it.weightedPointsPerMatch / 3.0) * 0.16).coerceIn(0.92, 1.08) } ?: 1.0

        // Bounded injury attenuation strictly from verified OUT/DOUBTFUL feed entries
        val hInjOut = telemetry?.injuries?.count {
            it.teamName.contains(fixture.homeTeam.shortName, ignoreCase = true) &&
                (it.status.contains("out", ignoreCase = true) || it.status.contains("suspend", ignoreCase = true))
        } ?: 0
        val aInjOut = telemetry?.injuries?.count {
            it.teamName.contains(fixture.awayTeam.shortName, ignoreCase = true) &&
                (it.status.contains("out", ignoreCase = true) || it.status.contains("suspend", ignoreCase = true))
        } ?: 0
        val hInjMult = (1.0 - (hInjOut * 0.025).coerceAtMost(0.10))
        val aInjMult = (1.0 - (aInjOut * 0.025).coerceAtMost(0.10))

        val safeHomeAdv = homeAdvRatio.coerceIn(1.04, 1.22)
        val safeWeatherMult = weatherTempoMultiplier.coerceIn(0.88, 1.04)

        val rawHome = leagueAvg * homeAttack * awayDefense * safeHomeAdv * hFormMult * hInjMult * safeWeatherMult
        val rawAway = leagueAvg * awayAttack * homeDefense / safeHomeAdv.pow(0.45) * aFormMult * aInjMult * safeWeatherMult

        val sampleHome = homeRow?.played ?: 0
        val sampleAway = awayRow?.played ?: 0

        return LambdaPair(
            homeLambda = rawHome.coerceIn(0.35, 4.2),
            awayMu = rawAway.coerceAtLeast(0.30).coerceAtMost(3.8),
            leagueAvgGoals = leagueAvg,
            sampleHome = sampleHome,
            sampleAway = sampleAway,
            isPriorOnly = sampleHome == 0 || sampleAway == 0
        )
    }

    fun poissonPmf(k: Int, lambda: Double): Double {
        if (k < 0 || lambda <= 0.0) return 0.0
        var logFact = 0.0
        for (i in 2..k) logFact += ln(i.toDouble())
        return exp(k * ln(lambda) - lambda - logFact)
    }

    /** Independent Poisson matrix 0..MAX_GOALS */
    fun buildPoissonMatrix(lambda: Double, mu: Double): Array<DoubleArray> {
        val matrix = Array(MAX_GOALS + 1) { DoubleArray(MAX_GOALS + 1) }
        var total = 0.0
        for (h in 0..MAX_GOALS) {
            val ph = poissonPmf(h, lambda)
            for (a in 0..MAX_GOALS) {
                val p = ph * poissonPmf(a, mu)
                matrix[h][a] = p
                total += p
            }
        }
        if (total > 0.0) {
            for (h in 0..MAX_GOALS) for (a in 0..MAX_GOALS) matrix[h][a] /= total
        }
        return matrix
    }

    /** Dixon-Coles low-score dependence correction tau(x, y) */
    fun buildDixonColesMatrix(lambda: Double, mu: Double, rho: Double = DIXON_COLES_RHO): Array<DoubleArray> {
        val matrix = Array(MAX_GOALS + 1) { DoubleArray(MAX_GOALS + 1) }
        var total = 0.0
        for (h in 0..MAX_GOALS) {
            val ph = poissonPmf(h, lambda)
            for (a in 0..MAX_GOALS) {
                val tau = when {
                    h == 0 && a == 0 -> (1.0 - lambda * mu * rho).coerceAtLeast(0.05)
                    h == 0 && a == 1 -> (1.0 + lambda * rho).coerceAtLeast(0.05)
                    h == 1 && a == 0 -> (1.0 + mu * rho).coerceAtLeast(0.05)
                    h == 1 && a == 1 -> (1.0 - rho).coerceAtLeast(0.05)
                    else -> 1.0
                }
                val p = ph * poissonPmf(a, mu) * tau
                matrix[h][a] = p
                total += p
            }
        }
        if (total > 0.0) {
            for (h in 0..MAX_GOALS) for (a in 0..MAX_GOALS) matrix[h][a] /= total
        }
        return matrix
    }

    /** Bivariate Poisson with shared covariance parameter lambda3 capturing draw/tempo coupling */
    fun bivariatePoissonProbs(lambda: Double, mu: Double): OutcomeProbs {
        val l3 = (minOf(lambda, mu) * 0.14).coerceIn(0.04, 0.30)
        val l1 = (lambda - l3).coerceAtLeast(0.15)
        val l2 = (mu - l3).coerceAtLeast(0.15)
        val matrix = Array(MAX_GOALS + 1) { DoubleArray(MAX_GOALS + 1) }
        var total = 0.0
        for (h in 0..MAX_GOALS) {
            for (a in 0..MAX_GOALS) {
                var sum = 0.0
                val upper = minOf(h, a)
                for (k in 0..upper) {
                    sum += poissonPmf(h - k, l1) * poissonPmf(a - k, l2) * poissonPmf(k, l3)
                }
                matrix[h][a] = sum
                total += sum
            }
        }
        if (total > 0.0) {
            for (h in 0..MAX_GOALS) for (a in 0..MAX_GOALS) matrix[h][a] /= total
        }
        return probsFromMatrix(matrix)
    }

    /** Dynamic Elo rating expectation with empirical draw band scaled by total goal expectation */
    fun eloProbs(homeElo: Double, awayElo: Double, totalLambda: Double): OutcomeProbs {
        val adjustedDiff = (homeElo + 55.0) - awayElo // modest home field Elo bonus
        val expectedHome = 1.0 / (1.0 + 10.0.pow(-adjustedDiff / 400.0))
        val balanceFactor = (1.0 - abs(expectedHome - 0.5) * 1.4).coerceIn(0.25, 1.0)
        val goalDrawScale = exp(-0.18 * totalLambda).coerceIn(0.55, 0.92)
        val drawProb = (0.31 * balanceFactor * goalDrawScale).coerceIn(0.10, 0.35)
        val remaining = 1.0 - drawProb
        return OutcomeProbs(
            home = remaining * expectedHome,
            draw = drawProb,
            away = remaining * (1.0 - expectedHome)
        ).normalized()
    }

    /**
     * 5-state discrete Markov Chain transition model for match dominance dynamics:
     * States: 0 (Away Dom), 1 (Away Ctrl), 2 (Neutral), 3 (Home Ctrl), 4 (Home Dom).
     * Projects stationary probability distribution skewed by relative lambda balance.
     */
    fun markovChainProbs(lambda: Double, mu: Double): OutcomeProbs {
        val edge = ((lambda - mu) / (lambda + mu + 0.5)).coerceIn(-0.65, 0.65)
        val up = (0.32 + edge * 0.22).coerceIn(0.08, 0.58)
        val down = (0.32 - edge * 0.22).coerceIn(0.08, 0.58)
        val stay = (1.0 - up - down).coerceAtLeast(0.12)

        val p = Array(5) { DoubleArray(5) }
        for (s in 0..4) {
            if (s == 0) {
                p[s][0] = stay + down
                p[s][1] = up
            } else if (s == 4) {
                p[s][4] = stay + up
                p[s][3] = down
            } else {
                p[s][s - 1] = down
                p[s][s] = stay
                p[s][s + 1] = up
            }
        }
        // Power iteration over 18 five-minute segments (90 minutes)
        var state = doubleArrayOf(0.05, 0.15, 0.60, 0.15, 0.05)
        repeat(18) {
            val next = DoubleArray(5)
            for (i in 0..4) {
                for (j in 0..4) {
                    next[j] += state[i] * p[i][j]
                }
            }
            state = next
        }
        val homeProb = state[3] * 0.72 + state[4] * 0.90 + state[2] * 0.25
        val awayProb = state[1] * 0.72 + state[0] * 0.90 + state[2] * 0.22
        val drawProb = state[2] * 0.53 + state[3] * 0.28 + state[1] * 0.28 + state[4] * 0.10 + state[0] * 0.10
        return OutcomeProbs(homeProb, drawProb, awayProb).normalized()
    }

    /** Seeded Knuth Poisson Monte Carlo Simulation */
    fun monteCarloSimulation(
        seed: Long,
        lambda: Double,
        mu: Double,
        iterations: Int
    ): Triple<OutcomeProbs, Double, Double> {
        val safeIter = iterations.coerceIn(1000, 25000)
        val rng = Random(seed)
        var homeWins = 0
        var draws = 0
        var awayWins = 0
        var btts = 0
        var over25 = 0

        for (i in 0 until safeIter) {
            val hg = samplePoisson(lambda, rng)
            val ag = samplePoisson(mu, rng)
            when {
                hg > ag -> homeWins++
                hg == ag -> draws++
                else -> awayWins++
            }
            if (hg > 0 && ag > 0) btts++
            if (hg + ag >= 3) over25++
        }
        val d = safeIter.toDouble()
        return Triple(
            OutcomeProbs(homeWins / d, draws / d, awayWins / d).normalized(),
            btts / d,
            over25 / d
        )
    }

    private fun samplePoisson(lambda: Double, rng: Random): Int {
        val l = exp(-lambda)
        var k = 0
        var p = 1.0
        do {
            k++
            p *= rng.nextDouble()
        } while (p > l)
        return (k - 1).coerceAtLeast(0)
    }

    fun probsFromMatrix(matrix: Array<DoubleArray>): OutcomeProbs {
        var home = 0.0
        var draw = 0.0
        var away = 0.0
        for (h in matrix.indices) {
            for (a in matrix[h].indices) {
                when {
                    h > a -> home += matrix[h][a]
                    h == a -> draw += matrix[h][a]
                    else -> away += matrix[h][a]
                }
            }
        }
        return OutcomeProbs(home, draw, away).normalized()
    }

    fun bttsFromMatrix(matrix: Array<DoubleArray>): Double {
        var p = 0.0
        for (h in 1 until matrix.size) for (a in 1 until matrix[h].size) p += matrix[h][a]
        return p.coerceIn(0.0, 1.0)
    }

    fun overLineFromMatrix(matrix: Array<DoubleArray>, threshold: Int): Double {
        var p = 0.0
        for (h in matrix.indices) for (a in matrix[h].indices) {
            if (h + a > threshold) p += matrix[h][a]
        }
        return p.coerceIn(0.0, 1.0)
    }

    fun topScorelines(matrix: Array<DoubleArray>, limit: Int = 6): List<ScorelineProb> {
        val list = mutableListOf<ScorelineProb>()
        for (h in 0..5) {
            for (a in 0..5) {
                list.add(ScorelineProb(h, a, matrix[h][a]))
            }
        }
        return list.sortedByDescending { it.probability }.take(limit)
    }

    fun findTeamRow(teamId: String, teamName: String, rows: List<StandingRow>): StandingRow? {
        if (rows.isEmpty()) return null
        rows.firstOrNull { teamId.isNotBlank() && it.teamId == teamId }?.let { return it }
        val norm = teamName.lowercase()
        return rows.firstOrNull {
            val rn = it.teamName.lowercase()
            rn == norm || rn.contains(norm) || norm.contains(rn)
        }
    }
}
