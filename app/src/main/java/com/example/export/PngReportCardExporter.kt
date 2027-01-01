package com.example.export

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.example.data.model.MatchFixture
import com.example.data.providers.MatchWeatherInfo
import com.example.data.providers.UtcClock
import com.example.engine.AdaptiveCalibrationParams
import com.example.engine.AuditMetricsSummary
import com.example.engine.EventFeedBadge
import com.example.engine.FullMatchForecast
import com.example.engine.MatchEventScanSummary
import com.example.engine.MatchVerdictSummary
import com.example.engine.SelfLearningEvaluationReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

data class DailyBriefingEntry(
    val fixture: MatchFixture,
    val forecast: FullMatchForecast,
    val verdict: MatchVerdictSummary
)

/**
 * Zero-permission PNG Image Report Card exporter.
 * Renders crisp 1080x1520 frosted white-glass intelligence cards and supports
 * sharing via FileProvider or saving to Pictures/EFIS via MediaStore (API 29+).
 */
object PngReportCardExporter {
    private const val CARD_W = 1080
    private const val CARD_H = 1520
    private const val PAD = 56f

    private val BG_TOP = Color.parseColor("#030506")
    private val BG_MID = Color.parseColor("#071015")
    private val BG_BOT = Color.parseColor("#030506")
    private val GLASS_FILL = Color.argb(180, 14, 21, 27)
    private val GLASS_FILL_SOFT = Color.argb(135, 18, 25, 32)
    private val GLASS_BORDER = Color.argb(95, 255, 255, 255)
    private val GLASS_BORDER_SUBTLE = Color.argb(46, 255, 255, 255)
    private val TEXT_PRIMARY = Color.parseColor("#F3FAFC")
    private val TEXT_SECONDARY = Color.parseColor("#9CB0B8")
    private val TEXT_MUTED = Color.parseColor("#6D828A")
    private val CYAN = Color.parseColor("#00E5FF")
    private val LIVE_GREEN = Color.parseColor("#2BE4A7")
    private val BRONZE = Color.parseColor("#C7A07A")
    private val DANGER_RED = Color.parseColor("#FF6B6B")
    private val AMBER = Color.parseColor("#FFC857")

    suspend fun renderAndShareMatchCard(
        context: Context,
        fixture: MatchFixture,
        forecast: FullMatchForecast,
        verdict: MatchVerdictSummary,
        eventScan: MatchEventScanSummary,
        weather: MatchWeatherInfo?,
        saveToGallery: Boolean
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val bitmap = renderMatchCardBitmap(fixture, forecast, verdict, eventScan, weather)
            val slug = sanitizeFileName("EFIS_${fixture.homeTeam.shortName}_vs_${fixture.awayTeam.shortName}")
            if (saveToGallery) {
                saveBitmapToGallery(context, bitmap, "$slug.png")
            } else {
                shareBitmapViaSheet(context, bitmap, "$slug.png", "EFIS Match Report: ${fixture.homeTeam.shortName} vs ${fixture.awayTeam.shortName}")
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun renderAndShareDailyBriefCard(
        context: Context,
        entries: List<DailyBriefingEntry>,
        calibration: AdaptiveCalibrationParams,
        saveToGallery: Boolean
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val bitmap = renderDailyBriefBitmap(entries, calibration)
            val name = sanitizeFileName("EFIS_Daily_Brief_${UtcClock.nowIso().take(10)}")
            if (saveToGallery) {
                saveBitmapToGallery(context, bitmap, "$name.png")
            } else {
                shareBitmapViaSheet(context, bitmap, "$name.png", "EFIS Daily Match Briefing")
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun renderAndShareAuditCard(
        context: Context,
        summary: AuditMetricsSummary,
        report: SelfLearningEvaluationReport,
        calibration: AdaptiveCalibrationParams,
        saveToGallery: Boolean
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val bitmap = renderAuditCardBitmap(summary, report, calibration)
            val name = sanitizeFileName("EFIS_Audit_Report_${UtcClock.nowIso().take(10)}")
            if (saveToGallery) {
                saveBitmapToGallery(context, bitmap, "$name.png")
            } else {
                shareBitmapViaSheet(context, bitmap, "$name.png", "EFIS Model Performance Report")
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun renderMatchCardBitmap(
        fixture: MatchFixture,
        forecast: FullMatchForecast,
        verdict: MatchVerdictSummary,
        eventScan: MatchEventScanSummary,
        weather: MatchWeatherInfo?
    ): Bitmap {
        val bmp = Bitmap.createBitmap(CARD_W, CARD_H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        drawGlassBackdrop(c)

        var y = 58f
        y = drawHeader(c, y, "MATCH INTELLIGENCE REPORT", fixture.competitionName.uppercase(Locale.US))

        // 1. Hero Matchup Card
        val heroH = 290f
        drawGlassBox(c, PAD, y, CARD_W - PAD, y + heroH, 32f, highlight = true)
        drawText(c, fixture.statusDetail.uppercase(Locale.US), PAD + 36f, y + 48f, 22f, if (fixture.isLive) LIVE_GREEN else CYAN, bold = true)
        drawTextRight(c, "CONFIDENCE: ${forecast.confidenceTier}", CARD_W - PAD - 36f, y + 48f, 22f, if (forecast.confidenceTier == "HIGH") LIVE_GREEN else BRONZE, bold = true)

        val centerY = y + 135f
        val scoreStr = if (fixture.homeScore != null && fixture.awayScore != null) {
            "${fixture.homeScore}  –  ${fixture.awayScore}"
        } else "VS"
        drawCenteredText(c, scoreStr, CARD_W / 2f, centerY, 58f, if (fixture.isLive) LIVE_GREEN else CYAN, bold = true)
        drawText(c, fixture.homeTeam.shortName.take(14), PAD + 36f, centerY - 6f, 36f, TEXT_PRIMARY, bold = true)
        drawText(c, "Elo ${forecast.homeElo.toInt()} · N=${forecast.dataSampleHome}", PAD + 36f, centerY + 32f, 22f, TEXT_SECONDARY)

        drawTextRight(c, fixture.awayTeam.shortName.take(14), CARD_W - PAD - 36f, centerY - 6f, 36f, TEXT_PRIMARY, bold = true)
        drawTextRight(c, "Elo ${forecast.awayElo.toInt()} · N=${forecast.dataSampleAway}", CARD_W - PAD - 36f, centerY + 32f, 22f, TEXT_SECONDARY)

        // Tri Probability Bar
        val p = forecast.calibratedProbs
        drawProbBar(c, PAD + 36f, y + 204f, CARD_W - PAD - 36f, 26f, p.home, p.draw, p.away)
        drawText(c, "HOME ${(p.home * 100).toInt()}%", PAD + 36f, y + 262f, 23f, CYAN, bold = true)
        drawCenteredText(c, "DRAW ${(p.draw * 100).toInt()}%", CARD_W / 2f, y + 262f, 23f, TEXT_SECONDARY, bold = true)
        drawTextRight(c, "AWAY ${(p.away * 100).toInt()}%", CARD_W - PAD - 36f, y + 262f, 23f, BRONZE, bold = true)
        y += heroH + 26f

        // 2. KPI Strip (4 compact glass tiles)
        val gap = 16f
        val tileW = (CARD_W - PAD * 2 - gap * 3) / 4f
        val tileH = 128f
        val kpis = listOf(
            Triple("READABILITY", "${verdict.readabilityScore}%", if (verdict.shouldSkip) DANGER_RED else LIVE_GREEN),
            Triple("EXP. GOALS", String.format(Locale.US, "%.2f–%.2f", forecast.expectedHomeGoals, forecast.expectedAwayGoals), CYAN),
            Triple("OVER 2.5", "${(forecast.over25Prob * 100).toInt()}%", TEXT_PRIMARY),
            Triple("BTTS YES", "${(forecast.bttsProb * 100).toInt()}%", BRONZE)
        )
        kpis.forEachIndexed { idx, (label, value, col) ->
            val lx = PAD + idx * (tileW + gap)
            drawGlassBox(c, lx, y, lx + tileW, y + tileH, 22f)
            drawText(c, label, lx + 20f, y + 38f, 18f, TEXT_MUTED, bold = true)
            drawText(c, value, lx + 20f, y + 92f, 30f, col, bold = true)
        }
        y += tileH + 26f

        // 3. Verdict & Key Drivers Card
        val verdictH = 290f
        drawGlassBox(c, PAD, y, CARD_W - PAD, y + verdictH, 28f)
        drawText(c, "PLAIN-ENGLISH VERDICT", PAD + 32f, y + 44f, 20f, CYAN, bold = true)
        var cy = y + 66f
        cy += drawWrappedText(c, verdict.headline, PAD + 32f, cy, CARD_W - PAD * 2 - 64f, 30f, TEXT_PRIMARY, bold = true) + 14f
        verdict.drivers.take(3).forEach { driver ->
            cy += drawWrappedText(c, "• $driver", PAD + 32f, cy, CARD_W - PAD * 2 - 64f, 22f, TEXT_SECONDARY) + 8f
        }
        drawWrappedText(c, "Risk: ${verdict.mainRisk}", PAD + 32f, (cy + 4f).coerceAtMost(y + verdictH - 56f), CARD_W - PAD * 2 - 64f, 22f, AMBER)
        y += verdictH + 24f

        // 4. Goals & Match Event Scan
        val scanH = 240f
        drawGlassBox(c, PAD, y, CARD_W - PAD, y + scanH, 28f)
        drawText(c, "GOAL MARKETS & TIMING SCAN", PAD + 32f, y + 44f, 20f, BRONZE, bold = true)
        val topSl = forecast.topScorelines.take(3).joinToString("  ·  ") {
            "${it.homeGoals}–${it.awayGoals} (${(it.probability * 100).toInt()}%)"
        }
        drawText(c, "Most Likely: $topSl", PAD + 32f, y + 92f, 26f, TEXT_PRIMARY, bold = true)
        drawText(
            c,
            "O1.5 ${(forecast.over15Prob * 100).toInt()}%   ·   O2.5 ${(forecast.over25Prob * 100).toInt()}%   ·   O3.5 ${(forecast.over35Prob * 100).toInt()}%   ·   1H Home ${(forecast.firstHalfProbs.home * 100).toInt()}%",
            PAD + 32f,
            y + 138f,
            23f,
            TEXT_SECONDARY
        )
        val verifiedCount = eventScan.eventMetrics.count { it.status == EventFeedBadge.VERIFIED_LIVE }
        drawText(
            c,
            "Live Event Metrics Verified: $verifiedCount/${eventScan.eventMetrics.size} · Spread ${(forecast.maxModelSpread * 100).toInt()}% (JS ${String.format(Locale.US, "%.3f", forecast.disagreementJsDiv)})",
            PAD + 32f,
            y + 184f,
            21f,
            CYAN
        )
        val weatherLine = weather?.let {
            "Weather (${it.locationLabel}): ${it.conditionLabel} ${it.temperatureC.toInt()}°C · Wind ${it.windSpeedKmh.toInt()} km/h · Rain ${String.format(Locale.US, "%.1f", it.precipitationMm)}mm"
        } ?: "Weather: Venue forecast unavailable for this fixture"
        drawText(c, weatherLine.take(78), PAD + 32f, y + 218f, 19f, TEXT_MUTED)
        y += scanH + 24f

        // 5. Provenance & Disclaimer Footer
        drawFooter(c, "Source: ${fixture.dataSource} · Model ${forecast.modelVersion}")
        return bmp
    }

    private fun renderDailyBriefBitmap(
        entries: List<DailyBriefingEntry>,
        calibration: AdaptiveCalibrationParams
    ): Bitmap {
        val bmp = Bitmap.createBitmap(CARD_W, CARD_H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        drawGlassBackdrop(c)

        var y = 58f
        y = drawHeader(c, y, "DAILY MATCH BRIEFING", UtcClock.nowIso().take(10))

        drawGlassBox(c, PAD, y, CARD_W - PAD, y + 112f, 24f, highlight = true)
        drawText(c, "TOP HIGH-CLARITY FIXTURES", PAD + 32f, y + 46f, 22f, CYAN, bold = true)
        drawText(
            c,
            calibration.calibrationNote.take(76),
            PAD + 32f,
            y + 84f,
            21f,
            TEXT_SECONDARY
        )
        y += 140f

        entries.take(5).forEach { entry ->
            val cardH = 196f
            drawGlassBox(c, PAD, y, CARD_W - PAD, y + cardH, 26f)
            val f = entry.fixture
            val fc = entry.forecast
            val v = entry.verdict
            drawText(c, f.competitionName.uppercase(Locale.US), PAD + 30f, y + 38f, 18f, TEXT_MUTED, bold = true)
            drawTextRight(
                c,
                if (v.shouldSkip) "SKIP · ${v.readabilityScore}%" else "READ ${v.readabilityScore}%",
                CARD_W - PAD - 30f,
                y + 38f,
                20f,
                if (v.shouldSkip) DANGER_RED else LIVE_GREEN,
                bold = true
            )
            drawText(c, "${f.homeTeam.shortName} vs ${f.awayTeam.shortName}", PAD + 30f, y + 84f, 32f, TEXT_PRIMARY, bold = true)
            drawTextRight(
                c,
                "xG ${String.format(Locale.US, "%.2f–%.2f", fc.expectedHomeGoals, fc.expectedAwayGoals)}",
                CARD_W - PAD - 30f,
                y + 84f,
                24f,
                CYAN,
                bold = true
            )
            drawProbBar(c, PAD + 30f, y + 106f, CARD_W - PAD - 30f, 18f, fc.calibratedProbs.home, fc.calibratedProbs.draw, fc.calibratedProbs.away)
            drawText(c, v.headline.take(66), PAD + 30f, y + 162f, 22f, TEXT_SECONDARY)
            y += cardH + 18f
        }

        drawFooter(c, "Generated by EFIS Intelligence Terminal · Analytical data only")
        return bmp
    }

    private fun renderAuditCardBitmap(
        summary: AuditMetricsSummary,
        report: SelfLearningEvaluationReport,
        calibration: AdaptiveCalibrationParams
    ): Bitmap {
        val bmp = Bitmap.createBitmap(CARD_W, CARD_H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        drawGlassBackdrop(c)

        var y = 58f
        y = drawHeader(c, y, "MODEL PERFORMANCE REPORT", "IMMUTABLE AUDIT LEDGER")

        val gap = 18f
        val tw = (CARD_W - PAD * 2 - gap) / 2f
        val th = 160f
        val metrics = listOf(
            Triple("AUDITED MATCHES", "${summary.auditedCount}", LIVE_GREEN),
            Triple("MEAN BRIER SCORE", summary.meanBrierScore?.let { String.format(Locale.US, "%.3f", it) } ?: "N/A", CYAN),
            Triple("LOG LOSS", summary.meanLogLoss?.let { String.format(Locale.US, "%.3f", it) } ?: "N/A", TEXT_PRIMARY),
            Triple("CALIBRATION (ECE)", summary.expectedCalibrationError?.let { String.format(Locale.US, "%.3f", it) } ?: "N/A", BRONZE)
        )
        metrics.forEachIndexed { idx, (label, valStr, color) ->
            val col = idx % 2
            val row = idx / 2
            val lx = PAD + col * (tw + gap)
            val ty = y + row * (th + gap)
            drawGlassBox(c, lx, ty, lx + tw, ty + th, 26f, highlight = idx < 2)
            drawText(c, label, lx + 30f, ty + 48f, 21f, TEXT_MUTED, bold = true)
            drawText(c, valStr, lx + 30f, ty + 120f, 52f, color, bold = true)
        }
        y += th * 2 + gap + 32f

        // Self-Calibration Status
        drawGlassBox(c, PAD, y, CARD_W - PAD, y + 230f, 26f)
        drawText(c, "ADAPTIVE SELF-CALIBRATION & DRIFT", PAD + 32f, y + 46f, 21f, CYAN, bold = true)
        drawWrappedText(c, calibration.calibrationNote, PAD + 32f, y + 72f, CARD_W - PAD * 2 - 64f, 26f, TEXT_PRIMARY)
        drawText(c, "Drift Status: ${report.driftStatus.replace("_", " ")}", PAD + 32f, y + 150f, 24f, if (report.driftStatus == "DRIFT_DETECTED") DANGER_RED else LIVE_GREEN, bold = true)
        drawWrappedText(c, report.recurringWeakness, PAD + 32f, y + 170f, CARD_W - PAD * 2 - 64f, 22f, TEXT_SECONDARY)
        y += 260f

        // League breakdown
        if (report.competitionBreakdown.isNotEmpty()) {
            drawGlassBox(c, PAD, y, CARD_W - PAD, y + 360f, 26f)
            drawText(c, "VERIFIED LEAGUE BREAKDOWN", PAD + 32f, y + 46f, 21f, BRONZE, bold = true)
            var ry = y + 96f
            report.competitionBreakdown.take(5).forEach { row ->
                drawText(c, row.competitionName.take(28), PAD + 32f, ry, 25f, TEXT_PRIMARY, bold = true)
                drawTextRight(
                    c,
                    "N=${row.totalAudited} · Hit ${(row.hitRate * 100).toInt()}% · B ${String.format(Locale.US, "%.3f", row.meanBrier)}",
                    CARD_W - PAD - 32f,
                    ry,
                    22f,
                    CYAN
                )
                ry += 50f
            }
        }

        drawFooter(c, "EFIS Engine H · Immutable Audit Verification · Zero Betting Content")
        return bmp
    }

    private fun drawGlassBackdrop(c: Canvas) {
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, CARD_W.toFloat(), CARD_H.toFloat(),
                intArrayOf(BG_TOP, BG_MID, BG_BOT),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        c.drawRect(0f, 0f, CARD_W.toFloat(), CARD_H.toFloat(), bgPaint)

        // Subtle soft white glass ambient light orbs
        val orbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 520f, 520f, Color.argb(30, 255, 255, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        }
        c.drawCircle(180f, 140f, 440f, orbPaint)

        val orb2 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(CARD_W.toFloat(), CARD_H.toFloat(), 540f, 920f, Color.argb(24, 0, 229, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        }
        c.drawCircle(CARD_W - 120f, CARD_H - 220f, 460f, orb2)

        // Outer hairline frosted frame
        val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.argb(55, 255, 255, 255)
        }
        c.drawRoundRect(RectF(20f, 20f, CARD_W - 20f, CARD_H - 20f), 40f, 40f, framePaint)
    }

    private fun drawHeader(c: Canvas, startY: Float, title: String, subtitle: String): Float {
        // Brand diamond
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4f
            color = CYAN
        }
        val bx = PAD + 22f
        val by = startY + 26f
        c.drawLine(bx, by - 20f, bx + 20f, by, badgePaint)
        c.drawLine(bx + 20f, by, bx, by + 20f, badgePaint)
        c.drawLine(bx, by + 20f, bx - 20f, by, badgePaint)
        c.drawLine(bx - 20f, by, bx, by - 20f, badgePaint)
        drawText(c, "EFIS", PAD + 56f, startY + 38f, 36f, TEXT_PRIMARY, bold = true)
        drawTextRight(c, subtitle, CARD_W - PAD, startY + 34f, 22f, BRONZE, bold = true)
        drawText(c, title, PAD, startY + 86f, 26f, CYAN, bold = true)
        return startY + 118f
    }

    private fun drawFooter(c: Canvas, sourceText: String) {
        val y = CARD_H - 96f
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = GLASS_BORDER_SUBTLE
            strokeWidth = 2f
        }
        c.drawLine(PAD, y, CARD_W - PAD, y, linePaint)
        drawText(c, sourceText.take(72), PAD, y + 34f, 19f, TEXT_MUTED)
        drawTextRight(c, "UTC ${UtcClock.nowIso().take(16)}Z", CARD_W - PAD, y + 34f, 19f, TEXT_MUTED)
        drawText(c, "Probabilistic football intelligence only · No betting advice or fabricated metrics", PAD, y + 62f, 18f, TEXT_MUTED)
    }

    private fun drawGlassBox(
        c: Canvas,
        l: Float,
        t: Float,
        r: Float,
        b: Float,
        radius: Float,
        highlight: Boolean = false
    ) {
        val rect = RectF(l, t, r, b)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (highlight) GLASS_FILL else GLASS_FILL_SOFT
        }
        c.drawRoundRect(rect, radius, radius, fill)

        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = if (highlight) GLASS_BORDER else GLASS_BORDER_SUBTLE
        }
        c.drawRoundRect(rect, radius, radius, border)

        // Subtle white glass top edge reflection
        val shine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                l + radius, t, r - radius, t,
                intArrayOf(Color.TRANSPARENT, Color.argb(120, 255, 255, 255), Color.TRANSPARENT),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            strokeWidth = 2.5f
        }
        c.drawLine(l + radius, t + 1.5f, r - radius, t + 1.5f, shine)
    }

    private fun drawProbBar(c: Canvas, l: Float, t: Float, r: Float, h: Float, pH: Double, pD: Double, pA: Double) {
        val totalW = r - l
        val sum = (pH + pD + pA).coerceAtLeast(0.001)
        val wH = (totalW * (pH / sum)).toFloat()
        val wD = (totalW * (pD / sum)).toFloat()

        val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(70, 255, 255, 255) }
        c.drawRoundRect(RectF(l, t, r, t + h), h / 2f, h / 2f, track)

        c.drawRoundRect(RectF(l, t, l + wH, t + h), h / 2f, h / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CYAN })
        c.drawRect(RectF(l + wH + 2f, t, l + wH + wD - 2f, t + h), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(180, 156, 176, 184) })
        c.drawRoundRect(RectF(l + wH + wD, t, r, t + h), h / 2f, h / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = BRONZE })
    }

    private fun drawText(c: Canvas, text: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean = false) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = size
            typeface = if (bold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
        }
        c.drawText(text, x, y, p)
    }

    private fun drawTextRight(c: Canvas, text: String, rightX: Float, y: Float, size: Float, color: Int, bold: Boolean = false) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = size
            textAlign = Paint.Align.RIGHT
            typeface = if (bold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
        }
        c.drawText(text, rightX, y, p)
    }

    private fun drawCenteredText(c: Canvas, text: String, centerX: Float, y: Float, size: Float, color: Int, bold: Boolean = false) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = size
            textAlign = Paint.Align.CENTER
            typeface = if (bold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
        }
        c.drawText(text, centerX, y, p)
    }

    private fun drawWrappedText(
        c: Canvas,
        text: String,
        x: Float,
        y: Float,
        width: Float,
        size: Float,
        color: Int,
        bold: Boolean = false
    ): Float {
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = size
            typeface = if (bold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
        }
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, tp, width.toInt().coerceAtLeast(100))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(4f, 1.0f)
            .setMaxLines(3)
            .build()
        c.save()
        c.translate(x, y)
        layout.draw(c)
        c.restore()
        return layout.height.toFloat()
    }

    private fun shareBitmapViaSheet(context: Context, bmp: Bitmap, fileName: String, title: String): Result<String> {
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        val file = File(dir, fileName)
        FileOutputStream(file).use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 95, out) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
        return Result.success("PNG report card ready to share.")
    }

    private fun saveBitmapToGallery(context: Context, bmp: Bitmap, fileName: String): Result<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/EFIS")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return Result.failure(IllegalStateException("Unable to create gallery entry."))
            resolver.openOutputStream(uri)?.use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 95, out)
            } ?: return Result.failure(IllegalStateException("Unable to write PNG image."))
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            Result.success("Saved PNG report card to Pictures/EFIS.")
        } else {
            // Zero-permission fallback on older Android: open share sheet so user can save safely
            shareBitmapViaSheet(context, bmp, fileName, "Save EFIS PNG Report Card")
        }
    }

    private fun sanitizeFileName(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(64)
}
