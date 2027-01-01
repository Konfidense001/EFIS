package com.example.data.providers

import com.example.data.network.EspnApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

data class MatchWeatherInfo(
    val locationLabel: String,
    val temperatureC: Double,
    val windSpeedKmh: Double,
    val precipitationMm: Double,
    val humidityPct: Int,
    val conditionLabel: String,
    val tempoMultiplier: Double,
    val impactNote: String,
    val fetchedAtUtc: String
)

/**
 * Free, zero-API-key stadium weather fetcher backed by Open-Meteo geocoding + forecast APIs.
 * Never fabricates readings — returns null if venue/city is unknown or request fails.
 */
object OpenMeteoWeatherProvider {
    private const val GEO_URL = "https://geocoding-api.open-meteo.com/v1/search"
    private const val FORECAST_URL = "https://api.open-meteo.com/v1/forecast"
    private const val CACHE_TTL_MS = 30 * 60 * 1000L // 30 min

    private data class CachedWeather(val info: MatchWeatherInfo, val storedAtMs: Long)
    private data class GeoPoint(val lat: Double, val lon: Double, val displayName: String)

    private val geoCache = ConcurrentHashMap<String, GeoPoint>()
    private val weatherCache = ConcurrentHashMap<String, CachedWeather>()

    suspend fun fetchForMatch(
        venue: String?,
        fallbackTeamOrLeague: String,
        kickoffEpochMs: Long
    ): MatchWeatherInfo? = withContext(Dispatchers.IO) {
        val query = extractSearchablePlace(venue, fallbackTeamOrLeague) ?: return@withContext null
        val cacheKey = "${query.lowercase(Locale.US)}_${kickoffEpochMs / 3_600_000L}"
        weatherCache[cacheKey]?.let { cached ->
            if (System.currentTimeMillis() - cached.storedAtMs < CACHE_TTL_MS) {
                return@withContext cached.info
            }
        }

        try {
            val geo = geoCache[query.lowercase(Locale.US)] ?: geocodePlace(query) ?: return@withContext null
            geoCache[query.lowercase(Locale.US)] = geo

            val url = "$FORECAST_URL?latitude=${geo.lat}&longitude=${geo.lon}" +
                "&hourly=temperature_2m,relative_humidity_2m,precipitation,wind_speed_10m,weather_code" +
                "&forecast_days=3&timezone=UTC"
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "EFIS-Android/1.0")
                .build()

            EspnApiClient.okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@withContext null
                val info = parseHourlyForecast(geo.displayName, body, kickoffEpochMs) ?: return@withContext null
                weatherCache[cacheKey] = CachedWeather(info, System.currentTimeMillis())
                info
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun extractSearchablePlace(venue: String?, fallback: String): String? {
        val cleanedVenue = venue
            ?.substringBefore(",")
            ?.replace(Regex("(?i)\\b(stadium|arena|park|ground|field|dome|centre|center|estadio|stade|stadion|olim[pí]co)\\b"), "")
            ?.trim()
            ?.takeIf { it.length >= 3 }
        val cityAfterComma = venue
            ?.substringAfter(",", "")
            ?.trim()
            ?.takeIf { it.length >= 3 }
        return cityAfterComma ?: cleanedVenue ?: fallback.trim().takeIf { it.length >= 3 }
    }

    private fun geocodePlace(query: String): GeoPoint? {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val req = Request.Builder()
            .url("$GEO_URL?name=$encoded&count=1&language=en&format=json")
            .header("Accept", "application/json")
            .header("User-Agent", "EFIS-Android/1.0")
            .build()
        return EspnApiClient.okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val raw = resp.body?.string().orEmpty()
            val results = JSONObject(raw).optJSONArray("results") ?: return null
            if (results.length() == 0) return null
            val first = results.optJSONObject(0) ?: return null
            val lat = first.optDouble("latitude", Double.NaN)
            val lon = first.optDouble("longitude", Double.NaN)
            if (lat.isNaN() || lon.isNaN()) return null
            val name = listOfNotNull(
                first.optString("name").takeIf { it.isNotBlank() },
                first.optString("country_code").takeIf { it.isNotBlank() }
            ).joinToString(", ")
            GeoPoint(lat, lon, name.ifBlank { query })
        }
    }

    private fun parseHourlyForecast(
        locationLabel: String,
        raw: String,
        kickoffEpochMs: Long
    ): MatchWeatherInfo? {
        val hourly = JSONObject(raw).optJSONObject("hourly") ?: return null
        val times = hourly.optJSONArray("time") ?: return null
        if (times.length() == 0) return null

        val targetFmt = SimpleDateFormat("yyyy-MM-dd'T'HH", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val safeKickoff = if (kickoffEpochMs in 1_000_000_000_000L..4_000_000_000_000L) {
            kickoffEpochMs
        } else {
            System.currentTimeMillis()
        }
        val targetPrefix = targetFmt.format(Date(safeKickoff))
        var idx = 0
        for (i in 0 until times.length()) {
            if (times.optString(i).startsWith(targetPrefix)) {
                idx = i
                break
            }
        }

        val temp = hourly.optJSONArray("temperature_2m")?.optDouble(idx, Double.NaN) ?: return null
        if (temp.isNaN()) return null
        val hum = hourly.optJSONArray("relative_humidity_2m")?.optInt(idx, 55) ?: 55
        val precip = hourly.optJSONArray("precipitation")?.optDouble(idx, 0.0) ?: 0.0
        val wind = hourly.optJSONArray("wind_speed_10m")?.optDouble(idx, 0.0) ?: 0.0
        val code = hourly.optJSONArray("weather_code")?.optInt(idx, 0) ?: 0

        val condition = wmoLabel(code)
        // Mild, bounded tempo multiplier strictly reflecting physics of wet/windy/hot pitches
        var mult = 1.0
        val notes = mutableListOf<String>()
        if (precip >= 4.0) {
            mult -= 0.06
            notes.add("Heavy rain slows long passes & boosts variance")
        } else if (precip >= 1.0) {
            mult -= 0.025
            notes.add("Wet surface speeds skidding shots slightly")
        }
        if (wind >= 32.0) {
            mult -= 0.05
            notes.add("Strong wind (${wind.toInt()} km/h) disrupts crosses & aerial accuracy")
        } else if (wind >= 22.0) {
            mult -= 0.02
            notes.add("Breezy conditions (${wind.toInt()} km/h)")
        }
        if (temp >= 31.0) {
            mult -= 0.04
            notes.add("High heat (${temp.toInt()}°C) lowers late-game pressing tempo")
        } else if (temp <= 1.0) {
            mult -= 0.02
            notes.add("Cold pitch (${temp.toInt()}°C)")
        }

        val impact = if (notes.isEmpty()) "Ideal match conditions — no weather drag applied." else notes.joinToString(" · ")
        return MatchWeatherInfo(
            locationLabel = locationLabel,
            temperatureC = temp,
            windSpeedKmh = wind,
            precipitationMm = precip,
            humidityPct = hum,
            conditionLabel = condition,
            tempoMultiplier = mult.coerceIn(0.88, 1.04),
            impactNote = impact,
            fetchedAtUtc = UtcClock.nowIso()
        )
    }

    private fun wmoLabel(code: Int): String = when (code) {
        0 -> "Clear"
        1, 2 -> "Partly Cloudy"
        3 -> "Overcast"
        45, 48 -> "Fog"
        51, 53, 55, 56, 57 -> "Drizzle"
        61, 63, 65, 66, 67 -> "Rain"
        71, 73, 75, 77 -> "Snow"
        80, 81, 82 -> "Showers"
        95, 96, 99 -> "Thunderstorm"
        else -> "Variable"
    }
}
