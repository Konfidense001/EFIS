package com.example.engine

import com.example.data.model.PredictionAuditRecord
import java.util.Locale
import kotlin.math.abs

data class AdaptiveCalibrationParams(
    val activeSampleSize: Int,
    val homeAdvantageMultiplier: Double,
    val temperatureScale: Double,
    val drawRhoAdjustment: Double,
    val calibrationNote: String,
    val isActive: Boolean
) {
    companion object {
        val DEFAULT = AdaptiveCalibrationParams(
            activeSampleSize = 0,
            homeAdvantageMultiplier = 1.12,
            temperatureScale = 1.0,
            drawRhoAdjustment = -0.11,
            calibrationNote = "Using baseline priors (≥6 audited matches unlock adaptive self-calibration).",
            isActive = false
        )
    }
}

data class MissDiagnosis(
    val auditId: String,
    val matchLabel: String,
    val tag: String, // "DRAW_MISS", "HOME_BIAS", "FINISHING_VARIANCE", "UPSET", "CALIBRATION_SHARP"
    val explanation: String
)

/**
 * Transparent self-calibrating post-match feedback engine.
 * Adjusts bounded priors strictly from immutable, verified post-match audit records.
 */
object SelfCalibrationEngine {

    fun computeParams(records: List<PredictionAuditRecord>): AdaptiveCalibrationParams {
        val audited = records.filter { it.isAudited && it.actualOutcome != null }
        if (audited.size < 6) {
            return AdaptiveCalibrationParams.DEFAULT.copy(
                activeSampleSize = audited.size,
                calibrationNote = "Collected ${audited.size}/6 audited results needed for adaptive self-calibration."
            )
        }

        // Compare predicted average home win prob vs actual home win frequency
        val predHomeRate = audited.map { it.probHome }.average()
        val actHomeRate = audited.count { it.actualOutcome == "HOME" }.toDouble() / audited.size
        val homeGap = actHomeRate - predHomeRate
        val homeAdv = (1.12 + (homeGap * 0.28)).coerceIn(1.04, 1.22)

        // Compare predicted draw rate vs actual draw rate to tune Dixon-Coles rho
        val predDrawRate = audited.map { it.probDraw }.average()
        val actDrawRate = audited.count { it.actualOutcome == "DRAW" }.toDouble() / audited.size
        val drawGap = actDrawRate - predDrawRate
        val rho = (-0.11 - (drawGap * 0.25)).coerceIn(-0.20, -0.04)

        // Soften temperature if high-confidence predictions missed disproportionately
        val highConf = audited.filter { maxOf(it.probHome, it.probDraw, it.probAway) >= 0.58 }
        val highConfHit = if (highConf.isNotEmpty()) {
            highConf.count { it.predictedOutcome == it.actualOutcome }.toDouble() / highConf.size
        } else 0.58
        val highConfPred = if (highConf.isNotEmpty()) {
            highConf.map { maxOf(it.probHome, it.probDraw, it.probAway) }.average()
        } else 0.58
        val temp = (1.0 + (highConfPred - highConfHit) * 0.75).coerceIn(0.90, 1.28)

        val note = String.format(
            Locale.US,
            "Self-calibrated on N=%d verified audits · HomeAdv %.2f · Temp %.2f · ρ %.2f",
            audited.size,
            homeAdv,
            temp,
            rho
        )
        return AdaptiveCalibrationParams(
            activeSampleSize = audited.size,
            homeAdvantageMultiplier = homeAdv,
            temperatureScale = temp,
            drawRhoAdjustment = rho,
            calibrationNote = note,
            isActive = true
        )
    }

    fun diagnoseMisses(records: List<PredictionAuditRecord>): List<MissDiagnosis> {
        return records
            .filter { it.isAudited && it.predictionError == "MISS" }
            .take(8)
            .map { r ->
                val maxP = maxOf(r.probHome, r.probDraw, r.probAway)
                val hs = r.actualHomeScore ?: 0
                val as_ = r.actualAwayScore ?: 0
                val totalGoals = hs + as_
                val expTotal = r.expectedHomeGoals + r.expectedAwayGoals

                val (tag, why) = when {
                    r.actualOutcome == "DRAW" && r.predictedOutcome != "DRAW" ->
                        "DRAW_MISS" to "Match ended level ($hs–$as_) despite ${r.predictedOutcome.lowercase()} lean (${(maxP * 100).toInt()}%). Model draw band was too narrow."
                    maxP >= 0.58 ->
                        "CALIBRATION_SHARP" to "High-confidence pick (${(maxP * 100).toInt()}%) missed ($hs–$as_). Signals variance/lineup surprise or over-sharp calibration."
                    abs(totalGoals - expTotal) >= 2.2 ->
                        "FINISHING_VARIANCE" to "Actual goals ($totalGoals) diverged sharply from expected (${String.format(Locale.US, "%.1f", expTotal)}), pointing to finishing/GK swing or game state event."
                    r.predictedOutcome == "HOME" && r.actualOutcome == "AWAY" ->
                        "HOME_BIAS" to "Away side won ($hs–$as_) against home edge lean (${(r.probHome * 100).toInt()}%). Home-advantage prior slightly favored host."
                    else ->
                        "UPSET" to "Low-margin football variance flipped the outcome ($hs–$as_) vs lean (${(maxP * 100).toInt()}%)."
                }
                MissDiagnosis(
                    auditId = r.id,
                    matchLabel = "${r.homeTeam} vs ${r.awayTeam}",
                    tag = tag,
                    explanation = why
                )
            }
    }
}
