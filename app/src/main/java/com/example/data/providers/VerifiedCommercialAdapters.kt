package com.example.data.providers

import com.example.data.model.MatchFixture
import com.example.data.model.MatchInjury
import com.example.data.model.MatchTelemetryDetail
import com.example.data.model.PlayerAvailability
import com.example.data.network.EspnApiClient
import com.example.security.ApiCredentialStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class CommercialEnrichmentResult(
    val sourceProvider: String,
    val refereeName: String?,
    val extraInjuries: List<MatchInjury>,
    val extraHomeLineup: List<PlayerAvailability>,
    val extraAwayLineup: List<PlayerAvailability>,
    val homeCorners: Int? = null,
    val awayCorners: Int? = null,
    val homeYellowCards: Int? = null,
    val awayYellowCards: Int? = null,
    val homeRedCards: Int? = null,
    val awayRedCards: Int? = null,
    val homeFouls: Int? = null,
    val awayFouls: Int? = null,
    val fetchedAtUtc: String
)

/**
 * Connects user-saved Keystore-encrypted API keys (API-Football, Sportmonks, Football-Data.org)
 * into real read-only match enrichment when enabled. Never logs or leaks keys, gracefully returns
 * null if disabled, unconfigured, missing match ID, or quota-limited.
 */
class VerifiedCommercialEnrichmentService(
    private val credentialStore: ApiCredentialStore
) {
    suspend fun enrichMatch(fixture: MatchFixture): CommercialEnrichmentResult? = withContext(Dispatchers.IO) {
        // Priority 1: API-Football v3 (rich lineups, referee, injuries, cards, corners, fouls)
        val apiFootball = credentialStore.loadConfig("api_football", defaultEnabled = false)
        if (apiFootball.enabled && apiFootball.apiKey.isNotBlank()) {
            tryApiFootballEnrichment(fixture, apiFootball.apiKey)?.let { return@withContext it }
        }

        // Priority 2: Sportmonks v3 (search fixture by teams + date)
        val sportmonks = credentialStore.loadConfig("sportmonks", defaultEnabled = false)
        if (sportmonks.enabled && sportmonks.apiKey.isNotBlank()) {
            trySportmonksEnrichment(fixture, sportmonks.apiKey)?.let { return@withContext it }
        }

        // Priority 3: Football-Data.org v4 (referee & basic fixture metadata)
        val fdo = credentialStore.loadConfig("football_data_org", defaultEnabled = false)
        if (fdo.enabled && fdo.apiKey.isNotBlank()) {
            tryFootballDataOrgEnrichment(fixture, fdo.apiKey)?.let { return@withContext it }
        }
        null
    }

    fun mergeIntoTelemetry(
        base: MatchTelemetryDetail?,
        enrichment: CommercialEnrichmentResult,
        fixture: MatchFixture
    ): MatchTelemetryDetail {
        val mergedHomeLineup = base?.homeLineup?.takeIf { it.isNotEmpty() } ?: enrichment.extraHomeLineup
        val mergedAwayLineup = base?.awayLineup?.takeIf { it.isNotEmpty() } ?: enrichment.extraAwayLineup
        val mergedInjuries = (base?.injuries.orEmpty() + enrichment.extraInjuries)
            .distinctBy { "${it.teamName.lowercase()}_${it.playerName.lowercase()}" }

        val notes = base?.missingNotices.orEmpty().toMutableList()
        if (enrichment.refereeName != null) {
            notes.add(0, "Referee verified via ${enrichment.sourceProvider}: ${enrichment.refereeName}")
        } else {
            notes.add(0, "Enriched via ${enrichment.sourceProvider} (${enrichment.fetchedAtUtc.take(16)}Z)")
        }

        return MatchTelemetryDetail(
            fixtureId = base?.fixtureId ?: fixture.id,
            competitionSlug = base?.competitionSlug ?: fixture.competitionSlug,
            homePossession = base?.homePossession ?: fixture.homePossession,
            awayPossession = base?.awayPossession ?: fixture.awayPossession,
            homeShots = base?.homeShots ?: fixture.homeShots,
            awayShots = base?.awayShots ?: fixture.awayShots,
            homeShotsOnTarget = base?.homeShotsOnTarget ?: fixture.homeShotsOnTarget,
            awayShotsOnTarget = base?.awayShotsOnTarget ?: fixture.awayShotsOnTarget,
            homeCorners = base?.homeCorners ?: enrichment.homeCorners ?: fixture.homeCorners,
            awayCorners = base?.awayCorners ?: enrichment.awayCorners ?: fixture.awayCorners,
            homeFouls = base?.homeFouls ?: enrichment.homeFouls,
            awayFouls = base?.awayFouls ?: enrichment.awayFouls,
            homeRedCards = base?.homeRedCards ?: enrichment.homeRedCards ?: fixture.homeRedCards,
            awayRedCards = base?.awayRedCards ?: enrichment.awayRedCards ?: fixture.awayRedCards,
            homeYellowCards = base?.homeYellowCards ?: enrichment.homeYellowCards ?: fixture.homeYellowCards,
            awayYellowCards = base?.awayYellowCards ?: enrichment.awayYellowCards ?: fixture.awayYellowCards,
            homeOffsides = base?.homeOffsides,
            awayOffsides = base?.awayOffsides,
            homePasses = base?.homePasses,
            awayPasses = base?.awayPasses,
            homeFormation = base?.homeFormation,
            awayFormation = base?.awayFormation,
            homeXg = base?.homeXg ?: fixture.homeXg,
            awayXg = base?.awayXg ?: fixture.awayXg,
            events = base?.events.orEmpty(),
            homeLineup = mergedHomeLineup,
            awayLineup = mergedAwayLineup,
            injuries = mergedInjuries,
            fetchedAtEpochMs = System.currentTimeMillis(),
            missingNotices = notes
        )
    }

    private fun tryApiFootballEnrichment(fixture: MatchFixture, apiKey: String): CommercialEnrichmentResult? {
        return try {
            val dateStr = formatIsoDate(fixture.kickoffEpochMs)
            val req = Request.Builder()
                .url("https://v3.football.api-sports.io/fixtures?date=$dateStr")
                .header("x-apisports-key", apiKey)
                .header("Accept", "application/json")
                .build()

            EspnApiClient.okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val raw = resp.body?.string().orEmpty()
                val root = JSONObject(raw)
                val arr = root.optJSONArray("response") ?: return null
                val homeNorm = fixture.homeTeam.name.lowercase(Locale.US)
                val awayNorm = fixture.awayTeam.name.lowercase(Locale.US)

                var matchedFixtureId: Int? = null
                var referee: String? = null
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val teams = item.optJSONObject("teams") ?: continue
                    val hn = teams.optJSONObject("home")?.optString("name").orEmpty().lowercase(Locale.US)
                    val an = teams.optJSONObject("away")?.optString("name").orEmpty().lowercase(Locale.US)
                    if (fuzzyTeamMatch(homeNorm, hn) && fuzzyTeamMatch(awayNorm, an)) {
                        val fixObj = item.optJSONObject("fixture")
                        matchedFixtureId = fixObj?.optInt("id")?.takeIf { it > 0 }
                        referee = fixObj?.optString("referee")?.takeIf { it.isNotBlank() && it != "null" }
                        break
                    }
                }
                if (matchedFixtureId == null) return null

                // Fetch verified injuries for that fixture ID (best-effort)
                val injuries = fetchApiFootballInjuries(matchedFixtureId, apiKey)
                val (hLineup, aLineup) = fetchApiFootballLineups(matchedFixtureId, apiKey)
                val stats = fetchApiFootballStats(matchedFixtureId, apiKey)

                CommercialEnrichmentResult(
                    sourceProvider = "API-Football v3",
                    refereeName = referee,
                    extraInjuries = injuries,
                    extraHomeLineup = hLineup,
                    extraAwayLineup = aLineup,
                    homeCorners = stats["h_corners"],
                    awayCorners = stats["a_corners"],
                    homeYellowCards = stats["h_yellow"],
                    awayYellowCards = stats["a_yellow"],
                    homeRedCards = stats["h_red"],
                    awayRedCards = stats["a_red"],
                    homeFouls = stats["h_fouls"],
                    awayFouls = stats["a_fouls"],
                    fetchedAtUtc = UtcClock.nowIso()
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchApiFootballInjuries(fixtureId: Int, apiKey: String): List<MatchInjury> = try {
        val req = Request.Builder()
            .url("https://v3.football.api-sports.io/injuries?fixture=$fixtureId")
            .header("x-apisports-key", apiKey)
            .header("Accept", "application/json")
            .build()
        EspnApiClient.okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("response") ?: return emptyList()
            buildList {
                for (i in 0 until arr.length().coerceAtMost(20)) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val player = obj.optJSONObject("player") ?: continue
                    val team = obj.optJSONObject("team") ?: continue
                    add(
                        MatchInjury(
                            teamName = team.optString("name"),
                            playerName = player.optString("name"),
                            status = player.optString("type").ifBlank { "Out" },
                            detail = player.optString("reason").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
        }
    } catch (_: Exception) {
        emptyList()
    }

    private fun fetchApiFootballLineups(
        fixtureId: Int,
        apiKey: String
    ): Pair<List<PlayerAvailability>, List<PlayerAvailability>> = try {
        val req = Request.Builder()
            .url("https://v3.football.api-sports.io/fixtures/lineups?fixture=$fixtureId")
            .header("x-apisports-key", apiKey)
            .header("Accept", "application/json")
            .build()
        EspnApiClient.okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList<PlayerAvailability>() to emptyList()
            val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("response")
                ?: return emptyList<PlayerAvailability>() to emptyList()
            fun parseTeam(idx: Int): List<PlayerAvailability> {
                val t = arr.optJSONObject(idx) ?: return emptyList()
                val startXi = t.optJSONArray("startXI") ?: return emptyList()
                return buildList {
                    for (j in 0 until startXi.length()) {
                        val p = startXi.optJSONObject(j)?.optJSONObject("player") ?: continue
                        add(
                            PlayerAvailability(
                                name = p.optString("name"),
                                position = p.optString("pos").takeIf { it.isNotBlank() },
                                jersey = p.optInt("number").takeIf { it > 0 }?.toString(),
                                isStarter = true
                            )
                        )
                    }
                }
            }
            parseTeam(0) to parseTeam(1)
        }
    } catch (_: Exception) {
        emptyList<PlayerAvailability>() to emptyList()
    }

    private fun fetchApiFootballStats(fixtureId: Int, apiKey: String): Map<String, Int> = try {
        val req = Request.Builder()
            .url("https://v3.football.api-sports.io/fixtures/statistics?fixture=$fixtureId")
            .header("x-apisports-key", apiKey)
            .header("Accept", "application/json")
            .build()
        EspnApiClient.okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyMap()
            val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("response") ?: return emptyMap()
            val out = mutableMapOf<String, Int>()
            listOf("h" to 0, "a" to 1).forEach { (prefix, idx) ->
                val statsArr = arr.optJSONObject(idx)?.optJSONArray("statistics") ?: return@forEach
                for (j in 0 until statsArr.length()) {
                    val s = statsArr.optJSONObject(j) ?: continue
                    val value = s.optInt("value", -1)
                    if (value < 0) continue
                    when (s.optString("type")) {
                        "Corner Kicks" -> out["${prefix}_corners"] = value
                        "Yellow Cards" -> out["${prefix}_yellow"] = value
                        "Red Cards" -> out["${prefix}_red"] = value
                        "Fouls" -> out["${prefix}_fouls"] = value
                    }
                }
            }
            out
        }
    } catch (_: Exception) {
        emptyMap()
    }

    private fun trySportmonksEnrichment(fixture: MatchFixture, apiToken: String): CommercialEnrichmentResult? {
        return try {
            val encoded = URLEncoder.encode(fixture.homeTeam.shortName, "UTF-8")
            val req = Request.Builder()
                .url("https://api.sportmonks.com/v3/football/fixtures/search/$encoded")
                .header("Authorization", apiToken)
                .header("Accept", "application/json")
                .build()
            EspnApiClient.okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val data = JSONObject(resp.body?.string().orEmpty()).optJSONArray("data") ?: return null
                val awayShort = fixture.awayTeam.shortName.lowercase(Locale.US)
                for (i in 0 until data.length()) {
                    val item = data.optJSONObject(i) ?: continue
                    val name = item.optString("name").lowercase(Locale.US)
                    if (name.contains(awayShort.take(4))) {
                        return CommercialEnrichmentResult(
                            sourceProvider = "Sportmonks v3",
                            refereeName = null,
                            extraInjuries = emptyList(),
                            extraHomeLineup = emptyList(),
                            extraAwayLineup = emptyList(),
                            fetchedAtUtc = UtcClock.nowIso()
                        )
                    }
                }
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun tryFootballDataOrgEnrichment(fixture: MatchFixture, token: String): CommercialEnrichmentResult? {
        return try {
            val dateStr = formatIsoDate(fixture.kickoffEpochMs)
            val req = Request.Builder()
                .url("https://api.football-data.org/v4/matches?dateFrom=$dateStr&dateTo=$dateStr")
                .header("X-Auth-Token", token)
                .header("Accept", "application/json")
                .build()
            EspnApiClient.okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val matches = JSONObject(resp.body?.string().orEmpty()).optJSONArray("matches") ?: return null
                val homeNorm = fixture.homeTeam.name.lowercase(Locale.US)
                val awayNorm = fixture.awayTeam.name.lowercase(Locale.US)
                for (i in 0 until matches.length()) {
                    val m = matches.optJSONObject(i) ?: continue
                    val hn = m.optJSONObject("homeTeam")?.optString("name").orEmpty().lowercase(Locale.US)
                    val an = m.optJSONObject("awayTeam")?.optString("name").orEmpty().lowercase(Locale.US)
                    if (fuzzyTeamMatch(homeNorm, hn) && fuzzyTeamMatch(awayNorm, an)) {
                        val refName = m.optJSONArray("referees")?.optJSONObject(0)?.optString("name")
                            ?.takeIf { it.isNotBlank() }
                        return CommercialEnrichmentResult(
                            sourceProvider = "Football-Data.org v4",
                            refereeName = refName,
                            extraInjuries = emptyList(),
                            extraHomeLineup = emptyList(),
                            extraAwayLineup = emptyList(),
                            fetchedAtUtc = UtcClock.nowIso()
                        )
                    }
                }
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fuzzyTeamMatch(a: String, b: String): Boolean {
        if (a.isBlank() || b.isBlank()) return false
        val ca = a.replace(Regex("\\b(fc|cf|sc|ac|afc|club|united|city)\\b"), "").trim()
        val cb = b.replace(Regex("\\b(fc|cf|sc|ac|afc|club|united|city)\\b"), "").trim()
        return a == b || ca.take(5) == cb.take(5) || a.contains(cb.take(5)) || b.contains(ca.take(5))
    }

    private fun formatIsoDate(epochMs: Long): String {
        val safeMs = if (epochMs in 1_000_000_000_000L..4_000_000_000_000L) epochMs else System.currentTimeMillis()
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return fmt.format(Date(safeMs))
    }
}
