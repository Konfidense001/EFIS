package com.example.data.repository

import android.util.Log
import com.example.data.model.CompetitionCatalog
import com.example.data.model.CompetitionInfo
import com.example.data.model.FeedHealthEntry
import com.example.data.model.MatchEvent
import com.example.data.model.MatchFixture
import com.example.data.model.MatchInjury
import com.example.data.model.MatchStatus
import com.example.data.model.MatchTelemetryDetail
import com.example.data.model.PlayerAvailability
import com.example.data.model.StandingRow
import com.example.data.model.TeamRef
import com.example.data.network.EspnApiClient
import com.example.data.network.EspnSoccerService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

data class FeedSyncResult(
    val fixtures: List<MatchFixture>,
    val standings: Map<String, List<StandingRow>>,
    val feedHealth: List<FeedHealthEntry>,
    val lastSyncedAtEpochMs: Long
)

class FootballDataRepository(
    private val service: EspnSoccerService = EspnApiClient.service
) {
    private val standingsCache = ConcurrentHashMap<String, List<StandingRow>>()
    private val summaryCache = ConcurrentHashMap<String, MatchTelemetryDetail>()
    private val semaphore = Semaphore(permits = 4)

    suspend fun syncCompetitions(
        competitions: List<CompetitionInfo>,
        dateParam: String? = null,
        includeStandings: Boolean = true
    ): FeedSyncResult = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val healthEntries = mutableListOf<FeedHealthEntry>()
        val allFixtures = mutableListOf<MatchFixture>()

        coroutineScope {
            val fixtureJobs = competitions.map { comp ->
                async {
                    semaphore.withPermit {
                        fetchLeagueScoreboard(comp, dateParam, now)
                    }
                }
            }
            val results = fixtureJobs.awaitAll()
            results.forEach { (fixtures, health) ->
                allFixtures.addAll(fixtures)
                healthEntries.add(health)
            }

            if (includeStandings) {
                val standingComps = competitions.filter { !it.isCupOrIntl || it.slug == "uefa.champions" || it.slug == "caf.champions" }
                val standingJobs = standingComps.map { comp ->
                    async {
                        semaphore.withPermit {
                            if (standingsCache.containsKey(comp.slug)) {
                                comp.slug to standingsCache[comp.slug].orEmpty()
                            } else {
                                comp.slug to fetchStandings(comp)
                            }
                        }
                    }
                }
                standingJobs.awaitAll().forEach { (slug, rows) ->
                    if (rows.isNotEmpty()) standingsCache[slug] = rows
                }
            }
        }

        val sortedFixtures = allFixtures
            .distinctBy { it.id }
            .sortedWith(
                compareBy<MatchFixture>(
                    { if (it.isLive) 0 else if (it.isUpcoming) 1 else 2 },
                    { it.kickoffEpochMs }
                )
            )

        FeedSyncResult(
            fixtures = sortedFixtures,
            standings = standingsCache.toMap(),
            feedHealth = healthEntries.sortedBy { it.competitionName },
            lastSyncedAtEpochMs = now
        )
    }

    suspend fun fetchStandingsForCompetition(comp: CompetitionInfo, forceRefresh: Boolean = false): List<StandingRow> =
        withContext(Dispatchers.IO) {
            if (!forceRefresh && standingsCache.containsKey(comp.slug)) {
                return@withContext standingsCache[comp.slug].orEmpty()
            }
            val rows = fetchStandings(comp)
            if (rows.isNotEmpty()) standingsCache[comp.slug] = rows
            rows
        }

    suspend fun fetchMatchDetail(
        fixture: MatchFixture,
        forceRefresh: Boolean = false
    ): Result<MatchTelemetryDetail> = withContext(Dispatchers.IO) {
        val cacheKey = "${fixture.competitionSlug}_${fixture.id}"
        if (!forceRefresh && !fixture.isLive) {
            summaryCache[cacheKey]?.let { return@withContext Result.success(it) }
        }
        try {
            val response = service.getMatchSummary(fixture.competitionSlug, fixture.id)
            if (!response.isSuccessful) {
                return@withContext Result.failure(
                    IllegalStateException("Match summary HTTP ${response.code()} from feed")
                )
            }
            val raw = response.body()?.string().orEmpty()
            if (raw.isBlank()) {
                return@withContext Result.failure(IllegalStateException("Empty summary response"))
            }
            val detail = parseMatchSummary(fixture, raw)
            summaryCache[cacheKey] = detail
            Result.success(detail)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Failed fetching summary for ${fixture.id}", e)
            Result.failure(e)
        }
    }

    private suspend fun fetchLeagueScoreboard(
        comp: CompetitionInfo,
        dateParam: String?,
        nowMs: Long
    ): Pair<List<MatchFixture>, FeedHealthEntry> {
        val start = System.currentTimeMillis()
        return try {
            val response = service.getScoreboard(comp.slug, dateParam)
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            if (!response.isSuccessful) {
                return emptyList<MatchFixture>() to FeedHealthEntry(
                    competitionSlug = comp.slug,
                    competitionName = comp.name,
                    region = comp.region,
                    isHealthy = false,
                    httpCode = response.code(),
                    latencyMs = latency,
                    itemCount = 0,
                    lastSyncEpochMs = nowMs,
                    statusMessage = "HTTP ${response.code()} — Feed unavailable"
                )
            }
            val body = response.body()?.string().orEmpty()
            val fixtures = parseScoreboard(comp, body)
            fixtures to FeedHealthEntry(
                competitionSlug = comp.slug,
                competitionName = comp.name,
                region = comp.region,
                isHealthy = true,
                httpCode = response.code(),
                latencyMs = latency,
                itemCount = fixtures.size,
                lastSyncEpochMs = nowMs,
                statusMessage = if (fixtures.isEmpty()) "Connected · No fixtures on date" else "Live feed healthy"
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            Log.w(TAG, "Scoreboard error for ${comp.slug}: ${e.message}")
            emptyList<MatchFixture>() to FeedHealthEntry(
                competitionSlug = comp.slug,
                competitionName = comp.name,
                region = comp.region,
                isHealthy = false,
                httpCode = null,
                latencyMs = latency,
                itemCount = 0,
                lastSyncEpochMs = nowMs,
                statusMessage = e.localizedMessage ?: "Network error"
            )
        }
    }

    private suspend fun fetchStandings(comp: CompetitionInfo): List<StandingRow> {
        return try {
            val response = service.getStandingsRaw(EspnApiClient.standingsUrl(comp.slug))
            if (!response.isSuccessful) return emptyList()
            val raw = response.body()?.string().orEmpty()
            if (raw.isBlank()) return emptyList()
            parseStandings(comp, raw)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Standings fetch failed for ${comp.slug}: ${e.message}")
            emptyList()
        }
    }

    private fun parseScoreboard(comp: CompetitionInfo, rawJson: String): List<MatchFixture> {
        if (rawJson.isBlank()) return emptyList()
        val root = JSONObject(rawJson)
        val events = root.optJSONArray("events") ?: return emptyList()
        val result = mutableListOf<MatchFixture>()
        for (i in 0 until events.length()) {
            val event = events.optJSONObject(i) ?: continue
            val eventId = event.optString("id").takeIf { it.isNotBlank() } ?: continue
            val dateIso = event.optString("date")
            val epochMs = parseIsoToEpoch(dateIso)
            val compArray = event.optJSONArray("competitions") ?: continue
            val matchObj = compArray.optJSONObject(0) ?: continue
            val competitors = matchObj.optJSONArray("competitors") ?: continue
            if (competitors.length() < 2) continue

            val homeJson = findCompetitor(competitors, "home") ?: competitors.optJSONObject(0)
            val awayJson = findCompetitor(competitors, "away") ?: competitors.optJSONObject(1)

            val statusObj = matchObj.optJSONObject("status") ?: event.optJSONObject("status")
            val typeObj = statusObj?.optJSONObject("type")
            val stateStr = typeObj?.optString("state").orEmpty()
            val completedFlag = typeObj?.optBoolean("completed", false) ?: false
            val statusDetail = typeObj?.optString("shortDetail").orEmpty()
                .ifBlank { typeObj?.optString("description").orEmpty() }
            val displayClock = statusObj?.optString("displayClock").orEmpty()
            val clockMinute = parseClockMinute(displayClock, statusDetail)

            val status = when {
                completedFlag || stateStr == "post" -> MatchStatus.COMPLETED
                statusDetail.contains("HT", ignoreCase = true) -> MatchStatus.HALFTIME
                stateStr == "in" -> MatchStatus.LIVE
                statusDetail.contains("Postponed", ignoreCase = true) -> MatchStatus.POSTPONED
                stateStr == "pre" -> MatchStatus.SCHEDULED
                else -> MatchStatus.UNKNOWN
            }

            val homeScore = homeJson.optString("score").toIntOrNull()
                ?.takeIf { status != MatchStatus.SCHEDULED }
            val awayScore = awayJson.optString("score").toIntOrNull()
                ?.takeIf { status != MatchStatus.SCHEDULED }

            val homeStats = extractStatsMap(homeJson.optJSONArray("statistics"))
            val awayStats = extractStatsMap(awayJson.optJSONArray("statistics"))

            val homePoss = homeStats["possessionPct"] ?: homeStats["possession"]
            val awayPoss = awayStats["possessionPct"] ?: awayStats["possession"]
            val hasTelemetry = homeStats.isNotEmpty() || awayStats.isNotEmpty()

            val venue = matchObj.optJSONObject("venue")?.optString("fullName")?.takeIf { it.isNotBlank() }

            result.add(
                MatchFixture(
                    id = eventId,
                    competitionSlug = comp.slug,
                    competitionName = comp.name,
                    competitionRegion = comp.region,
                    kickoffIso = dateIso.ifBlank { "TBD" },
                    kickoffEpochMs = epochMs,
                    status = status,
                    statusDetail = statusDetail.ifBlank { "Scheduled" },
                    clockMinute = clockMinute,
                    venue = venue,
                    homeTeam = parseTeamRef(homeJson),
                    awayTeam = parseTeamRef(awayJson),
                    homeScore = homeScore,
                    awayScore = awayScore,
                    homeShots = homeStats["totalShots"]?.toInt(),
                    awayShots = awayStats["totalShots"]?.toInt(),
                    homeShotsOnTarget = homeStats["shotsOnTarget"]?.toInt(),
                    awayShotsOnTarget = awayStats["shotsOnTarget"]?.toInt(),
                    homePossession = homePoss,
                    awayPossession = awayPoss,
                    homeCorners = homeStats["wonCorners"]?.toInt(),
                    awayCorners = awayStats["wonCorners"]?.toInt(),
                    homeRedCards = homeStats["redCards"]?.toInt(),
                    awayRedCards = awayStats["redCards"]?.toInt(),
                    homeYellowCards = homeStats["yellowCards"]?.toInt(),
                    awayYellowCards = awayStats["yellowCards"]?.toInt(),
                    hasTelemetry = hasTelemetry
                )
            )
        }
        return result
    }

    private fun parseStandings(comp: CompetitionInfo, rawJson: String): List<StandingRow> {
        val root = JSONObject(rawJson)
        val children = root.optJSONArray("children") ?: return emptyList()
        val entriesList = mutableListOf<StandingRow>()
        for (c in 0 until children.length()) {
            val child = children.optJSONObject(c) ?: continue
            val entries = child.optJSONObject("standings")?.optJSONArray("entries") ?: continue
            for (i in 0 until entries.length()) {
                val entry = entries.optJSONObject(i) ?: continue
                val team = entry.optJSONObject("team") ?: continue
                val stats = entry.optJSONArray("stats") ?: JSONArray()
                val statMap = mutableMapOf<String, Double>()
                for (s in 0 until stats.length()) {
                    val st = stats.optJSONObject(s) ?: continue
                    val key = st.optString("name")
                    if (key.isNotBlank() && st.has("value") && !st.isNull("value")) {
                        statMap[key] = st.optDouble("value", 0.0)
                    }
                }
                val logos = team.optJSONArray("logos")
                val logoUrl = logos?.optJSONObject(0)?.optString("href")?.takeIf { it.isNotBlank() }
                entriesList.add(
                    StandingRow(
                        rank = (statMap["rank"]?.toInt() ?: (i + 1)),
                        teamId = team.optString("id"),
                        teamName = team.optString("displayName").ifBlank { team.optString("name") },
                        shortName = team.optString("shortDisplayName").ifBlank { team.optString("name") },
                        logoUrl = logoUrl,
                        competitionSlug = comp.slug,
                        competitionName = comp.name,
                        played = statMap["gamesPlayed"]?.toInt() ?: 0,
                        wins = statMap["wins"]?.toInt() ?: 0,
                        draws = statMap["ties"]?.toInt() ?: 0,
                        losses = statMap["losses"]?.toInt() ?: 0,
                        goalsFor = statMap["pointsFor"]?.toInt() ?: 0,
                        goalsAgainst = statMap["pointsAgainst"]?.toInt() ?: 0,
                        points = statMap["points"]?.toInt() ?: 0
                    )
                )
            }
            if (entriesList.isNotEmpty()) break // primary league table
        }
        return entriesList.sortedBy { it.rank }
    }

    private fun parseMatchSummary(fixture: MatchFixture, rawJson: String): MatchTelemetryDetail {
        val root = JSONObject(rawJson)
        val boxTeams = root.optJSONObject("boxscore")?.optJSONArray("teams")
        var homeStats = emptyMap<String, Double>()
        var awayStats = emptyMap<String, Double>()
        var homeFormation: String? = null
        var awayFormation: String? = null

        if (boxTeams != null) {
            for (i in 0 until boxTeams.length()) {
                val t = boxTeams.optJSONObject(i) ?: continue
                val teamId = t.optJSONObject("team")?.optString("id")
                val map = extractStatsMap(t.optJSONArray("statistics"))
                if (teamId == fixture.homeTeam.id || (i == 0 && homeStats.isEmpty())) {
                    homeStats = map
                } else {
                    awayStats = map
                }
            }
        }

        val homeLineup = mutableListOf<PlayerAvailability>()
        val awayLineup = mutableListOf<PlayerAvailability>()
        val rosters = root.optJSONArray("rosters")
        if (rosters != null) {
            for (i in 0 until rosters.length()) {
                val roster = rosters.optJSONObject(i) ?: continue
                val isHome = roster.optString("homeAway") == "home" ||
                    roster.optJSONObject("team")?.optString("id") == fixture.homeTeam.id
                val formation = roster.optString("formation").takeIf { it.isNotBlank() }
                if (isHome) homeFormation = formation else awayFormation = formation
                val players = roster.optJSONArray("roster") ?: continue
                for (p in 0 until players.length()) {
                    val pl = players.optJSONObject(p) ?: continue
                    val athlete = pl.optJSONObject("athlete") ?: continue
                    val item = PlayerAvailability(
                        name = athlete.optString("displayName").ifBlank { athlete.optString("shortName") },
                        position = pl.optJSONObject("position")?.optString("abbreviation")?.takeIf { it.isNotBlank() },
                        jersey = pl.optString("jersey").takeIf { it.isNotBlank() },
                        isStarter = pl.optBoolean("starter", false)
                    )
                    if (isHome) homeLineup.add(item) else awayLineup.add(item)
                }
            }
        }

        val events = mutableListOf<MatchEvent>()
        val keyEvents = root.optJSONArray("keyEvents")
        if (keyEvents != null) {
            for (i in 0 until keyEvents.length()) {
                val ev = keyEvents.optJSONObject(i) ?: continue
                val minute = ev.optJSONObject("clock")?.optString("displayValue").orEmpty().ifBlank { "-" }
                val teamName = ev.optJSONObject("team")?.optString("displayName")?.takeIf { it.isNotBlank() }
                val typeText = ev.optJSONObject("type")?.optString("text").orEmpty().ifBlank { "Event" }
                val text = ev.optString("text").takeIf { it.isNotBlank() }
                val participants = ev.optJSONArray("participants")
                val playerName = participants?.optJSONObject(0)
                    ?.optJSONObject("athlete")?.optString("displayName")?.takeIf { it.isNotBlank() }
                events.add(MatchEvent(minute, teamName, typeText, playerName, text))
            }
        }

        val injuries = mutableListOf<MatchInjury>()
        val injArr = root.optJSONArray("injuries")
        if (injArr != null) {
            for (i in 0 until injArr.length()) {
                val teamBlock = injArr.optJSONObject(i) ?: continue
                val teamName = teamBlock.optJSONObject("team")?.optString("displayName").orEmpty()
                val list = teamBlock.optJSONArray("injuries") ?: continue
                for (j in 0 until list.length()) {
                    val inj = list.optJSONObject(j) ?: continue
                    val player = inj.optJSONObject("athlete")?.optString("displayName").orEmpty()
                    val status = inj.optString("status").ifBlank { "Reported" }
                    val detail = inj.optString("longComment").takeIf { it.isNotBlank() }
                        ?: inj.optString("shortComment").takeIf { it.isNotBlank() }
                    if (player.isNotBlank()) injuries.add(MatchInjury(teamName, player, status, detail))
                }
            }
        }

        val missing = mutableListOf<String>()
        if (homeStats["expectedGoals"] == null && awayStats["expectedGoals"] == null) {
            missing.add("Expected goals (xG) telemetry is not supplied by this public feed.")
        }
        if (homeLineup.isEmpty() && awayLineup.isEmpty()) {
            missing.add("Official starting lineups are not yet published for this match.")
        }
        if (injuries.isEmpty()) {
            missing.add("No verified injury/suspension entries returned by feed.")
        }
        missing.add("Pressing intensity (PPDA) & tracking coordinates unavailable on public tier.")

        return MatchTelemetryDetail(
            fixtureId = fixture.id,
            competitionSlug = fixture.competitionSlug,
            homePossession = homeStats["possessionPct"],
            awayPossession = awayStats["possessionPct"],
            homeShots = homeStats["totalShots"]?.toInt(),
            awayShots = awayStats["totalShots"]?.toInt(),
            homeShotsOnTarget = homeStats["shotsOnTarget"]?.toInt(),
            awayShotsOnTarget = awayStats["shotsOnTarget"]?.toInt(),
            homeCorners = homeStats["wonCorners"]?.toInt(),
            awayCorners = awayStats["wonCorners"]?.toInt(),
            homeFouls = homeStats["foulsCommitted"]?.toInt(),
            awayFouls = awayStats["foulsCommitted"]?.toInt(),
            homeRedCards = homeStats["redCards"]?.toInt(),
            awayRedCards = awayStats["redCards"]?.toInt(),
            homeYellowCards = homeStats["yellowCards"]?.toInt(),
            awayYellowCards = awayStats["yellowCards"]?.toInt(),
            homeOffsides = homeStats["offsides"]?.toInt(),
            awayOffsides = awayStats["offsides"]?.toInt(),
            homePasses = homeStats["totalPasses"]?.toInt(),
            awayPasses = awayStats["totalPasses"]?.toInt(),
            homeFormation = homeFormation,
            awayFormation = awayFormation,
            homeXg = homeStats["expectedGoals"],
            awayXg = awayStats["expectedGoals"],
            events = events,
            homeLineup = homeLineup,
            awayLineup = awayLineup,
            injuries = injuries,
            fetchedAtEpochMs = System.currentTimeMillis(),
            missingNotices = missing
        )
    }

    private fun extractStatsMap(arr: JSONArray?): Map<String, Double> {
        if (arr == null) return emptyMap()
        val map = mutableMapOf<String, Double>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val name = item.optString("name")
            if (name.isBlank()) continue
            val raw = item.optString("displayValue")
            val numeric = raw.replace("%", "").trim().toDoubleOrNull()
                ?: if (item.has("value") && !item.isNull("value")) item.optDouble("value") else null
            if (numeric != null && numeric.isFinite()) {
                map[name] = numeric
            }
        }
        return map
    }

    private fun findCompetitor(arr: JSONArray, side: String): JSONObject? {
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            if (obj.optString("homeAway") == side) return obj
        }
        return null
    }

    private fun parseTeamRef(json: JSONObject): TeamRef {
        val team = json.optJSONObject("team") ?: JSONObject()
        val records = json.optJSONArray("records")
        val recordSummary = records?.optJSONObject(0)?.optString("summary")?.takeIf { it.isNotBlank() }
        val logo = team.optString("logo").takeIf { it.isNotBlank() }
            ?: team.optJSONArray("logos")?.optJSONObject(0)?.optString("href")?.takeIf { it.isNotBlank() }
        return TeamRef(
            id = team.optString("id"),
            name = team.optString("displayName").ifBlank { team.optString("name", "Unknown") },
            shortName = team.optString("shortDisplayName").ifBlank { team.optString("name", "Unknown") },
            abbreviation = team.optString("abbreviation").ifBlank { "TBD" },
            logoUrl = logo,
            form = json.optString("form").takeIf { it.isNotBlank() },
            recordSummary = recordSummary
        )
    }

    private fun parseIsoToEpoch(iso: String): Long {
        if (iso.isBlank()) return Long.MAX_VALUE
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'"
        )
        for (p in patterns) {
            try {
                val fmt = SimpleDateFormat(p, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val parsed: Date? = fmt.parse(iso)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
            }
        }
        return Long.MAX_VALUE
    }

    private fun parseClockMinute(clock: String, detail: String): Int? {
        if (detail.contains("HT", ignoreCase = true)) return 45
        val digits = Regex("(\\d{1,3})").find(clock)?.groupValues?.getOrNull(1)
        return digits?.toIntOrNull()?.coerceIn(0, 130)
    }

    companion object {
        private const val TAG = "FootballDataRepo"
    }
}
