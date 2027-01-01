package com.example.data.repository

import android.content.Context
import com.example.data.model.CompetitionRegion
import com.example.data.model.MatchFixture
import com.example.data.model.MatchStatus
import com.example.data.model.StandingRow
import com.example.data.model.TeamRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class OfflineSnapshot(
    val savedAtEpochMs: Long,
    val fixtures: List<MatchFixture>,
    val standings: Map<String, List<StandingRow>>
)

/**
 * Local snapshot cache so dashboards & predictions open instantly on launch or slow networks.
 * Stores strictly real previously synced records and surfaces cache age transparently.
 */
class OfflineSnapshotCache(context: Context) {
    private val cacheFile = File(context.filesDir, "efis_snapshot_cache.json")

    suspend fun save(
        fixtures: List<MatchFixture>,
        standings: Map<String, List<StandingRow>>
    ) = withContext(Dispatchers.IO) {
        try {
            val root = JSONObject()
            root.put("savedAtEpochMs", System.currentTimeMillis())

            val fixArr = JSONArray()
            fixtures.take(160).forEach { f ->
                fixArr.put(
                    JSONObject().apply {
                        put("id", f.id)
                        put("slug", f.competitionSlug)
                        put("compName", f.competitionName)
                        put("region", f.competitionRegion.name)
                        put("iso", f.kickoffIso)
                        put("epoch", f.kickoffEpochMs)
                        put("status", f.status.name)
                        put("detail", f.statusDetail)
                        f.clockMinute?.let { put("min", it) }
                        f.venue?.let { put("venue", it) }
                        put("hId", f.homeTeam.id)
                        put("hName", f.homeTeam.name)
                        put("hShort", f.homeTeam.shortName)
                        put("hAbbr", f.homeTeam.abbreviation)
                        f.homeTeam.logoUrl?.let { put("hLogo", it) }
                        f.homeTeam.form?.let { put("hForm", it) }
                        put("aId", f.awayTeam.id)
                        put("aName", f.awayTeam.name)
                        put("aShort", f.awayTeam.shortName)
                        put("aAbbr", f.awayTeam.abbreviation)
                        f.awayTeam.logoUrl?.let { put("aLogo", it) }
                        f.awayTeam.form?.let { put("aForm", it) }
                        f.homeScore?.let { put("hs", it) }
                        f.awayScore?.let { put("as", it) }
                        put("src", f.dataSource)
                    }
                )
            }
            root.put("fixtures", fixArr)

            val stdObj = JSONObject()
            standings.forEach { (slug, rows) ->
                val arr = JSONArray()
                rows.forEach { r ->
                    arr.put(
                        JSONObject().apply {
                            put("rank", r.rank)
                            put("id", r.teamId)
                            put("name", r.teamName)
                            put("short", r.shortName)
                            r.logoUrl?.let { put("logo", it) }
                            put("slug", r.competitionSlug)
                            put("compName", r.competitionName)
                            put("p", r.played)
                            put("w", r.wins)
                            put("d", r.draws)
                            put("l", r.losses)
                            put("gf", r.goalsFor)
                            put("ga", r.goalsAgainst)
                            put("pts", r.points)
                        }
                    )
                }
                stdObj.put(slug, arr)
            }
            root.put("standings", stdObj)
            cacheFile.writeText(root.toString())
        } catch (_: Exception) {
            // Cache persistence is best-effort; never block main flow
        }
    }

    suspend fun load(): OfflineSnapshot? = withContext(Dispatchers.IO) {
        if (!cacheFile.exists()) return@withContext null
        try {
            val root = JSONObject(cacheFile.readText())
            val savedAt = root.optLong("savedAtEpochMs", 0L)
            val fixArr = root.optJSONArray("fixtures") ?: JSONArray()
            val fixtures = buildList {
                for (i in 0 until fixArr.length()) {
                    val o = fixArr.optJSONObject(i) ?: continue
                    val region = runCatching { CompetitionRegion.valueOf(o.optString("region")) }
                        .getOrDefault(CompetitionRegion.EUROPE_TOP)
                    val status = runCatching { MatchStatus.valueOf(o.optString("status")) }
                        .getOrDefault(MatchStatus.SCHEDULED)
                    add(
                        MatchFixture(
                            id = o.optString("id"),
                            competitionSlug = o.optString("slug"),
                            competitionName = o.optString("compName"),
                            competitionRegion = region,
                            kickoffIso = o.optString("iso"),
                            kickoffEpochMs = o.optLong("epoch", Long.MAX_VALUE),
                            status = status,
                            statusDetail = o.optString("detail"),
                            clockMinute = if (o.has("min")) o.optInt("min") else null,
                            venue = o.optString("venue").takeIf { it.isNotBlank() },
                            homeTeam = TeamRef(
                                id = o.optString("hId"),
                                name = o.optString("hName"),
                                shortName = o.optString("hShort"),
                                abbreviation = o.optString("hAbbr"),
                                logoUrl = o.optString("hLogo").takeIf { it.isNotBlank() },
                                form = o.optString("hForm").takeIf { it.isNotBlank() },
                                recordSummary = null
                            ),
                            awayTeam = TeamRef(
                                id = o.optString("aId"),
                                name = o.optString("aName"),
                                shortName = o.optString("aShort"),
                                abbreviation = o.optString("aAbbr"),
                                logoUrl = o.optString("aLogo").takeIf { it.isNotBlank() },
                                form = o.optString("aForm").takeIf { it.isNotBlank() },
                                recordSummary = null
                            ),
                            homeScore = if (o.has("hs")) o.optInt("hs") else null,
                            awayScore = if (o.has("as")) o.optInt("as") else null,
                            dataSource = "${o.optString("src", "EFIS Feed")} (Cached)"
                        )
                    )
                }
            }
            val stdObj = root.optJSONObject("standings") ?: JSONObject()
            val standings = mutableMapOf<String, List<StandingRow>>()
            val keys = stdObj.keys()
            while (keys.hasNext()) {
                val slug = keys.next()
                val arr = stdObj.optJSONArray(slug) ?: continue
                standings[slug] = buildList {
                    for (j in 0 until arr.length()) {
                        val r = arr.optJSONObject(j) ?: continue
                        add(
                            StandingRow(
                                rank = r.optInt("rank"),
                                teamId = r.optString("id"),
                                teamName = r.optString("name"),
                                shortName = r.optString("short"),
                                logoUrl = r.optString("logo").takeIf { it.isNotBlank() },
                                competitionSlug = r.optString("slug"),
                                competitionName = r.optString("compName"),
                                played = r.optInt("p"),
                                wins = r.optInt("w"),
                                draws = r.optInt("d"),
                                losses = r.optInt("l"),
                                goalsFor = r.optInt("gf"),
                                goalsAgainst = r.optInt("ga"),
                                points = r.optInt("pts")
                            )
                        )
                    }
                }
            }
            if (fixtures.isEmpty()) null else OfflineSnapshot(savedAt, fixtures, standings)
        } catch (_: Exception) {
            null
        }
    }
}
