package com.example.ai

import android.content.Context
import android.util.Log
import com.example.data.model.MatchFixture
import com.example.data.model.MatchTelemetryDetail
import com.example.engine.FullMatchForecast
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import java.util.Locale

private const val TAG = "EfisAiRepo"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

class EfisAiRepository(
    private val context: Context? = null
) {
    private fun isFirebaseReady(): Boolean =
        context?.let { FirebaseApp.getApps(it).isNotEmpty() }
            ?: runCatching { FirebaseApp.getInstance() }.isSuccess

    private val systemPrompt = content {
        text(
            """
            You are the EFIS (Elite Football Intelligence System) Analytical Briefing Engine.
            STRICT RULES:
            1. Base EVERY factual statement exclusively on the verified quantitative telemetry provided in the user prompt.
            2. NEVER fabricate injuries, lineups, xG, PPDA, pressing numbers, odds, past results, or team news that were not provided.
            3. Explicitly note when telemetry is incomplete or based on league-prior shrinkage.
            4. Never give betting tips, stake recommendations, wagers, or gambling odds. Frame all output strictly as probabilistic football intelligence and statistical reasoning.
            5. Organize output concisely with these exact short headings:
               - Why This Probability
               - Supporting Factors
               - Threatening Factors & Risks
               - Strongest Influencing Variables
               - What Could Change the Forecast
               - Data Limitations
            """.trimIndent()
        )
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = systemPrompt
        )

    private val primaryModel by lazy {
        createModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun streamMatchExplanation(
        fixture: MatchFixture,
        forecast: FullMatchForecast,
        telemetry: MatchTelemetryDetail?,
        weatherNote: String? = null,
        calibrationNote: String? = null,
        onChunk: (String) -> Unit
    ): Result<String> {
        if (!isFirebaseReady()) {
            val summary = buildQuantitativeFallbackBriefing(fixture, forecast, telemetry, weatherNote, calibrationNote)
            onChunk(summary)
            return Result.success(summary)
        }
        val prompt = buildMatchPrompt(fixture, forecast, telemetry, weatherNote, calibrationNote)
        return streamWithFallback(prompt, onChunk)
    }

    suspend fun streamFollowUpAnswer(
        fixture: MatchFixture,
        forecast: FullMatchForecast,
        telemetry: MatchTelemetryDetail?,
        weatherNote: String? = null,
        calibrationNote: String? = null,
        question: String,
        priorBriefing: String?,
        onChunk: (String) -> Unit
    ): Result<String> {
        if (!isFirebaseReady()) {
            val answer = buildQuantitativeFollowUp(fixture, forecast, telemetry, weatherNote, question)
            onChunk(answer)
            return Result.success(answer)
        }
        val grounded = buildString {
            appendLine(buildMatchPrompt(fixture, forecast, telemetry, weatherNote, calibrationNote))
            if (!priorBriefing.isNullOrBlank()) {
                appendLine()
                appendLine("Previous Briefing Summary (for continuity):")
                appendLine(priorBriefing.take(1200))
            }
            appendLine()
            appendLine("USER FOLLOW-UP QUESTION: ${question.trim()}")
            appendLine("Answer directly in 3–5 concise, plain-English bullet points grounded strictly in the verified data above. Never invent stats or give betting advice.")
        }
        return streamWithFallback(grounded, onChunk)
    }

    private fun buildQuantitativeFallbackBriefing(
        fixture: MatchFixture,
        forecast: FullMatchForecast,
        telemetry: MatchTelemetryDetail?,
        weatherNote: String?,
        calibrationNote: String?
    ): String {
        val hPct = String.format(Locale.US, "%.1f%%", forecast.calibratedProbs.home * 100)
        val dPct = String.format(Locale.US, "%.1f%%", forecast.calibratedProbs.draw * 100)
        val aPct = String.format(Locale.US, "%.1f%%", forecast.calibratedProbs.away * 100)
        val xG = String.format(Locale.US, "%.2f – %.2f", forecast.expectedHomeGoals, forecast.expectedAwayGoals)
        val btts = String.format(Locale.US, "%.1f%%", forecast.bttsProb * 100)
        val o25 = String.format(Locale.US, "%.1f%%", forecast.over25Prob * 100)
        return buildString {
            appendLine("Why This Probability")
            appendLine("${fixture.homeTeam.name} vs ${fixture.awayTeam.name} projects to Home $hPct | Draw $dPct | Away $aPct with expected goals $xG (BTTS $btts, Over 2.5 $o25).")
            appendLine()
            appendLine("Supporting Factors")
            appendLine("Elo differential (${forecast.homeElo.toInt()} vs ${forecast.awayElo.toInt()}) and ${forecast.modelContributions.size} ensemble engines yield ${forecast.confidenceTier} confidence. ${forecast.confidenceReason}")
            appendLine()
            appendLine("Threatening Factors & Risks")
            appendLine("Inter-model JS-Divergence is ${String.format(Locale.US, "%.4f", forecast.disagreementJsDiv)} with max home spread ${String.format(Locale.US, "%.1f%%", forecast.maxModelSpread * 100)}. ${forecast.gameTheory.equilibriumNote}")
            appendLine()
            appendLine("Strongest Influencing Variables")
            appendLine("Home sample N=${forecast.dataSampleHome}, Away sample N=${forecast.dataSampleAway}. ${forecast.squad.summaryNote}")
            appendLine()
            appendLine("What Could Change the Forecast")
            if (!weatherNote.isNullOrBlank()) appendLine("Verified stadium weather: $weatherNote.")
            if (telemetry != null && telemetry.injuries.isNotEmpty()) {
                appendLine("Reported absences: ${telemetry.injuries.take(5).joinToString { "${it.playerName} (${it.status})" }}.")
            } else {
                appendLine("Confirmed starting XI sheets, early red cards, or tactical tempo shifts before kickoff.")
            }
            appendLine()
            appendLine("Data Limitations")
            appendLine("Generated by the on-device Engines A–G quantitative synthesizer (cloud Gemini AI unavailable in standalone APK without google-services.json). ${calibrationNote ?: ""}".trim())
        }
    }

    private fun buildQuantitativeFollowUp(
        fixture: MatchFixture,
        forecast: FullMatchForecast,
        telemetry: MatchTelemetryDetail?,
        weatherNote: String?,
        question: String
    ): String = buildString {
        appendLine("Quantitative Answer (${fixture.homeTeam.name} vs ${fixture.awayTeam.name}):")
        appendLine("• Question: ${question.trim()}")
        appendLine("• Calibrated 1X2: Home ${String.format(Locale.US, "%.1f%%", forecast.calibratedProbs.home * 100)} / Draw ${String.format(Locale.US, "%.1f%%", forecast.calibratedProbs.draw * 100)} / Away ${String.format(Locale.US, "%.1f%%", forecast.calibratedProbs.away * 100)}")
        appendLine("• Expected Goals & Markets: λ=${String.format(Locale.US, "%.2f", forecast.expectedHomeGoals)} vs μ=${String.format(Locale.US, "%.2f", forecast.expectedAwayGoals)} | BTTS ${String.format(Locale.US, "%.1f%%", forecast.bttsProb * 100)} | Over 2.5 ${String.format(Locale.US, "%.1f%%", forecast.over25Prob * 100)}")
        if (!weatherNote.isNullOrBlank()) appendLine("• Stadium Weather: $weatherNote")
        if (telemetry != null) {
            appendLine("• Live/Feed Telemetry: Shots ${telemetry.homeShots ?: "N/A"}-${telemetry.awayShots ?: "N/A"}, Corners ${telemetry.homeCorners ?: "N/A"}-${telemetry.awayCorners ?: "N/A"}, Fouls ${telemetry.homeFouls ?: "N/A"}-${telemetry.awayFouls ?: "N/A"}.")
        } else {
            appendLine("• Telemetry note: Detailed lineups/shot telemetry not yet published in feed; values reflect Engines A–G statistical priors.")
        }
    }

    private suspend fun streamWithFallback(
        prompt: String,
        onChunk: (String) -> Unit
    ): Result<String> {
        return try {
            val fullText = runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                        onChunk(buffer.toString())
                    }
                }
                buffer.toString()
            }
            if (fullText.isBlank()) {
                Result.failure(IllegalStateException("AI engine returned an empty response."))
            } else {
                Result.success(fullText)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI stream timed out after fallback", e)
            Result.failure(IllegalStateException("AI response timed out. Please retry."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI stream failed", e)
            Result.failure(e)
        }
    }

    private fun buildMatchPrompt(
        fixture: MatchFixture,
        forecast: FullMatchForecast,
        telemetry: MatchTelemetryDetail?,
        weatherNote: String? = null,
        calibrationNote: String? = null
    ): String = buildString {
        appendLine("Match: ${fixture.homeTeam.name} (Home) vs ${fixture.awayTeam.name} (Away)")
        appendLine("Competition: ${fixture.competitionName} | Status: ${fixture.statusDetail}")
        if (fixture.homeScore != null && fixture.awayScore != null) {
            appendLine("Current Score: ${fixture.homeScore}-${fixture.awayScore} (Minute: ${fixture.clockMinute ?: "N/A"})")
        }
        appendLine("Model Version: ${forecast.modelVersion} | Confidence Tier: ${forecast.confidenceTier}")
        appendLine("Confidence Basis: ${forecast.confidenceReason}")
        appendLine("Real Season Sample Size: Home N=${forecast.dataSampleHome}, Away N=${forecast.dataSampleAway}")
        appendLine("Estimated Elo: Home ${forecast.homeElo.toInt()} vs Away ${forecast.awayElo.toInt()}")
        appendLine(
            String.format(
                Locale.US,
                "Calibrated Outcome Probabilities: Home %.1f%% | Draw %.1f%% | Away %.1f%%",
                forecast.calibratedProbs.home * 100,
                forecast.calibratedProbs.draw * 100,
                forecast.calibratedProbs.away * 100
            )
        )
        appendLine(
            String.format(
                Locale.US,
                "Expected Goals (lambda/mu): %.2f vs %.2f | BTTS %.1f%% | Over 2.5 %.1f%%",
                forecast.expectedHomeGoals,
                forecast.expectedAwayGoals,
                forecast.bttsProb * 100,
                forecast.over25Prob * 100
            )
        )
        appendLine(
            String.format(
                Locale.US,
                "Model Disagreement: JS-Divergence %.4f | Max Home Prob Spread %.1f%%",
                forecast.disagreementJsDiv,
                forecast.maxModelSpread * 100
            )
        )
        if (!weatherNote.isNullOrBlank()) {
            appendLine("Verified Stadium Weather (Open-Meteo): $weatherNote")
        }
        if (!calibrationNote.isNullOrBlank()) {
            appendLine("Historical Self-Calibration Status: $calibrationNote")
        }
        appendLine("Engine Breakdown:")
        forecast.modelContributions.forEach { m ->
            appendLine(
                String.format(
                    Locale.US,
                    "- %s (%s, w=%.2f): H %.1f%% / D %.1f%% / A %.1f%%",
                    m.modelName,
                    m.status,
                    m.weight,
                    m.probs.home * 100,
                    m.probs.draw * 100,
                    m.probs.away * 100
                )
            )
        }
        appendLine("Game Theory Assessment: ${forecast.gameTheory.equilibriumNote}")
        appendLine("Squad Summary: ${forecast.squad.summaryNote}")
        if (telemetry != null) {
            appendLine(
                "Observed Match Telemetry: Poss=${telemetry.homePossession ?: "N/A"}/${telemetry.awayPossession ?: "N/A"}, " +
                    "Shots=${telemetry.homeShots ?: "N/A"}/${telemetry.awayShots ?: "N/A"}, " +
                    "SoT=${telemetry.homeShotsOnTarget ?: "N/A"}/${telemetry.awayShotsOnTarget ?: "N/A"}, " +
                    "Corners=${telemetry.homeCorners ?: "N/A"}/${telemetry.awayCorners ?: "N/A"}, " +
                    "Fouls=${telemetry.homeFouls ?: "N/A"}/${telemetry.awayFouls ?: "N/A"}, " +
                    "Yellow=${telemetry.homeYellowCards ?: "N/A"}/${telemetry.awayYellowCards ?: "N/A"}, " +
                    "RedCards=${telemetry.homeRedCards ?: 0}/${telemetry.awayRedCards ?: 0}, " +
                    "Feed xG=${telemetry.homeXg ?: "Unavailable"}/${telemetry.awayXg ?: "Unavailable"}"
            )
            if (telemetry.injuries.isNotEmpty()) {
                appendLine("Verified Injury Reports: ${telemetry.injuries.take(8).joinToString { "${it.playerName} (${it.status})" }}")
            }
        } else {
            appendLine("Observed Match Telemetry: Detailed summary feed not yet loaded.")
        }
        appendLine("Provide an objective analytical intelligence briefing grounded ONLY in the above verified figures.")
    }
}
