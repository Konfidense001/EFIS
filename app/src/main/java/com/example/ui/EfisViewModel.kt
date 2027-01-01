package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.EfisAiRepository
import com.example.data.model.AlertSeverity
import com.example.data.model.CompetitionCatalog
import com.example.data.model.CompetitionInfo
import com.example.data.model.CompetitionRegion
import com.example.data.model.FeedHealthEntry
import com.example.data.model.IntelligenceAlert
import com.example.data.model.MatchFixture
import com.example.data.model.MatchTelemetryDetail
import com.example.data.model.PredictionAuditRecord
import com.example.data.model.StandingRow
import com.example.data.model.UserPreferenceRecord
import com.example.data.model.WatchlistTeamRecord
import com.example.data.providers.DataQualityReport
import com.example.data.providers.EfisSystemLogger
import com.example.data.providers.MatchWeatherInfo
import com.example.data.providers.OpenMeteoWeatherProvider
import com.example.data.providers.ProviderHealthSnapshot
import com.example.data.providers.ProviderRegistry
import com.example.data.providers.SystemLogEntry
import com.example.data.providers.UtcClock
import com.example.data.providers.VerifiedCommercialEnrichmentService
import com.example.data.repository.EfisFirestoreRepository
import com.example.data.repository.FootballDataRepository
import com.example.data.repository.OfflineSnapshotCache
import com.example.data.repository.ThemePreferencesStore
import com.example.engine.AdaptiveCalibrationParams
import com.example.engine.AnomalySignal
import com.example.engine.AuditMetricsSummary
import com.example.engine.EfisIntelligenceEngine
import com.example.engine.FullMatchForecast
import com.example.engine.LiveDynamicForecast
import com.example.engine.MissDiagnosis
import com.example.engine.OutcomeProbs
import com.example.engine.SelfCalibrationEngine
import com.example.engine.SelfLearningEvaluationReport
import com.example.engine.SelfLearningEvaluator
import com.example.engine.TeamCluster
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

sealed interface AiBriefingState {
    data object Idle : AiBriefingState
    data object Loading : AiBriefingState
    data class Streaming(val text: String) : AiBriefingState
    data class Success(val text: String) : AiBriefingState
    data class Error(val message: String) : AiBriefingState
}

sealed interface CloudListState<out T> {
    data object Loading : CloudListState<Nothing>
    data class Success<T>(val data: T) : CloudListState<T>
    data class Error(val message: String) : CloudListState<Nothing>
}

data class EfisMainState(
    val isSyncing: Boolean = false,
    val syncError: String? = null,
    val lastSyncedEpochMs: Long = 0L,
    val fixtures: List<MatchFixture> = emptyList(),
    val standings: Map<String, List<StandingRow>> = emptyMap(),
    val feedHealth: List<FeedHealthEntry> = emptyList(),
    val forecasts: Map<String, FullMatchForecast> = emptyMap(),
    val anomalies: List<AnomalySignal> = emptyList(),
    val alerts: List<IntelligenceAlert> = emptyList(),
    val selectedRegion: CompetitionRegion = CompetitionRegion.ALL,
    val selectedCompetitionSlug: String? = null,
    val selectedDateOffsetDays: Int = 0, // -1 yesterday, 0 today, +1 tomorrow, +2 day after
    val searchQuery: String = "",
    val selectedFixtureId: String? = null,
    val selectedDetail: MatchTelemetryDetail? = null,
    val isDetailLoading: Boolean = false,
    val detailError: String? = null,
    val liveDynamicForecast: LiveDynamicForecast? = null,
    val aiState: AiBriefingState = AiBriefingState.Idle,
    val monteCarloIterations: Int = 5000,
    val selectedCompetitionForTable: String = "eng.1",
    val selectedTeamSearch: String = "",
    val teamClusters: List<TeamCluster> = emptyList(),
    val userMessage: String? = null,
    val providerSnapshots: List<ProviderHealthSnapshot> = emptyList(),
    val dataQualityReport: DataQualityReport? = null,
    val liveConnectionStatus: String = "CONNECTED",
    val liveLastPollUtc: String? = null,
    val liveProbHistory: Map<String, List<OutcomeProbs>> = emptyMap(),
    val isAnalystMode: Boolean = false,
    val smartAlertsEnabled: Boolean = true,
    val preLineupProbs: Map<String, OutcomeProbs> = emptyMap(),
    val isShowingCachedSnapshot: Boolean = false,
    val weatherByFixture: Map<String, MatchWeatherInfo> = emptyMap(),
    val enrichmentSourceByFixture: Map<String, String> = emptyMap(),
    val budgetTurboMode: Boolean = false
)

class EfisViewModel(
    private val currentUserId: String,
    private val footballRepo: FootballDataRepository,
    private val firestoreRepo: EfisFirestoreRepository,
    private val aiRepo: EfisAiRepository,
    private val themeStore: ThemePreferencesStore,
    private val snapshotCache: OfflineSnapshotCache? = null,
    private val enrichmentService: VerifiedCommercialEnrichmentService? = null
) : ViewModel() {

    private val providerRegistry = ProviderRegistry(footballRepo)

    private val _state = MutableStateFlow(
        EfisMainState(providerSnapshots = providerRegistry.allHealthSnapshots())
    )
    val state: StateFlow<EfisMainState> = _state.asStateFlow()

    private val _systemLogs = MutableStateFlow<List<SystemLogEntry>>(EfisSystemLogger.snapshot())
    val systemLogs: StateFlow<List<SystemLogEntry>> = _systemLogs.asStateFlow()

    val isDarkTheme: StateFlow<Boolean> = themeStore.isDarkTheme
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), true)

    val auditsState: StateFlow<CloudListState<List<PredictionAuditRecord>>> =
        firestoreRepo.observeAudits(currentUserId)
            .map<List<PredictionAuditRecord>, CloudListState<List<PredictionAuditRecord>>> {
                CloudListState.Success(it)
            }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsError == null && error is CancellationException) throw error
                val root = fsError ?: error
                Log.w(TAG, "Error observing audits", root)
                emit(CloudListState.Error(root.message ?: "Unable to sync prediction audits."))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), CloudListState.Loading)

    val watchlistState: StateFlow<CloudListState<List<WatchlistTeamRecord>>> =
        firestoreRepo.observeWatchlist(currentUserId)
            .map<List<WatchlistTeamRecord>, CloudListState<List<WatchlistTeamRecord>>> {
                CloudListState.Success(it)
            }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsError == null && error is CancellationException) throw error
                val root = fsError ?: error
                Log.w(TAG, "Error observing watchlist", root)
                emit(CloudListState.Error(root.message ?: "Unable to sync watchlist."))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), CloudListState.Loading)

    val preferencesRecord: StateFlow<UserPreferenceRecord?> =
        firestoreRepo.observePreferences(currentUserId)
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsError == null && error is CancellationException) throw error
                Log.w(TAG, "Error observing preferences", fsError ?: error)
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val auditSummary: StateFlow<AuditMetricsSummary> = auditsState
        .map { st ->
            val list = (st as? CloudListState.Success)?.data.orEmpty()
            EfisIntelligenceEngine.summarizeAuditMetrics(list)
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000L),
            EfisIntelligenceEngine.summarizeAuditMetrics(emptyList())
        )

    val selfLearningReport: StateFlow<SelfLearningEvaluationReport> = auditsState
        .map { st ->
            val list = (st as? CloudListState.Success)?.data.orEmpty()
            SelfLearningEvaluator.evaluate(list)
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000L),
            SelfLearningEvaluator.evaluate(emptyList())
        )

    val calibrationParams: StateFlow<AdaptiveCalibrationParams> = auditsState
        .map { st ->
            val list = (st as? CloudListState.Success)?.data.orEmpty()
            SelfCalibrationEngine.computeParams(list)
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000L),
            AdaptiveCalibrationParams.DEFAULT
        )

    val missDiagnoses: StateFlow<List<MissDiagnosis>> = auditsState
        .map { st ->
            val list = (st as? CloudListState.Success)?.data.orEmpty()
            SelfCalibrationEngine.diagnoseMisses(list)
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000L),
            emptyList()
        )

    init {
        viewModelScope.launch {
            themeStore.monteCarloIterations.collect { iter ->
                _state.update { it.copy(monteCarloIterations = iter) }
            }
        }
        viewModelScope.launch {
            themeStore.isAnalystMode.collect { analyst ->
                _state.update { it.copy(isAnalystMode = analyst) }
            }
        }
        viewModelScope.launch {
            themeStore.smartAlertsEnabled.collect { enabled ->
                _state.update { it.copy(smartAlertsEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            themeStore.budgetTurboMode.collect { turbo ->
                _state.update { it.copy(budgetTurboMode = turbo) }
            }
        }
        // Load last verified snapshot immediately for fast startup / offline resilience
        viewModelScope.launch {
            snapshotCache?.load()?.let { cached ->
                if (_state.value.fixtures.isEmpty()) {
                    val iter = effectiveMcIterations(_state.value)
                    val cal = calibrationParams.value
                    val cachedForecasts = cached.fixtures.associate { fix ->
                        fix.id to EfisIntelligenceEngine.forecastMatch(
                            fixture = fix,
                            leagueStandings = cached.standings[fix.competitionSlug].orEmpty(),
                            telemetry = null,
                            monteCarloIterations = iter,
                            calibrationParams = cal
                        )
                    }
                    _state.update {
                        it.copy(
                            fixtures = cached.fixtures,
                            standings = cached.standings,
                            forecasts = cachedForecasts,
                            lastSyncedEpochMs = cached.savedAtEpochMs,
                            isShowingCachedSnapshot = true
                        )
                    }
                }
            }
        }
        EfisSystemLogger.info("EFIS", "Intelligence terminal initialized (weather + enrichment + cache ready)")
        publishSystemLogs()
        refreshFeeds()
    }

    fun refreshFeeds(customCompetitions: List<CompetitionInfo>? = null) {
        viewModelScope.launch {
            _state.update { it.copy(isSyncing = true, syncError = null) }
            val dateStr = formatDateParam(_state.value.selectedDateOffsetDays)
            val comps = customCompetitions ?: run {
                val region = _state.value.selectedRegion
                if (region == CompetitionRegion.ALL) {
                    CompetitionCatalog.coreSyncSlugs.mapNotNull { CompetitionCatalog.bySlug(it) }
                } else {
                    CompetitionCatalog.byRegion(region)
                }
            }
            val syncStartMs = System.currentTimeMillis()
            try {
                val sync = footballRepo.syncCompetitions(
                    competitions = comps,
                    dateParam = dateStr,
                    includeStandings = true
                )
                val latencyMs = (System.currentTimeMillis() - syncStartMs).coerceAtLeast(1L)
                val allUnhealthy = sync.feedHealth.isNotEmpty() && sync.feedHealth.all { h -> !h.isHealthy }
                providerRegistry.espnAdapter.recordSyncTelemetry(
                    latencyMs = latencyMs,
                    healthy = !allUnhealthy,
                    note = if (allUnhealthy) "All ESPN feeds unreachable" else "Synced ${sync.fixtures.size} fixtures (${comps.size} leagues)"
                )

                val brierBias = auditSummary.value.meanBrierScore
                val iter = effectiveMcIterations(_state.value)
                val cal = calibrationParams.value
                val weatherMap = _state.value.weatherByFixture
                val forecastMap = sync.fixtures.associate { fix ->
                    val rows = sync.standings[fix.competitionSlug].orEmpty()
                    fix.id to EfisIntelligenceEngine.forecastMatch(
                        fixture = fix,
                        leagueStandings = rows,
                        telemetry = null,
                        monteCarloIterations = iter,
                        historicalBrierBias = brierBias,
                        weatherInfo = weatherMap[fix.id],
                        calibrationParams = cal
                    )
                }
                if (!allUnhealthy && sync.fixtures.isNotEmpty()) {
                    snapshotCache?.save(sync.fixtures, sync.standings)
                }
                val anomalies = EfisIntelligenceEngine.detectAnomalies(sync.standings)
                val alerts = buildAlerts(sync.fixtures, forecastMap, sync.feedHealth, anomalies)
                val tableSlug = _state.value.selectedCompetitionForTable
                val clusters = EfisIntelligenceEngine.clusterStandings(
                    sync.standings[tableSlug] ?: sync.standings.values.firstOrNull().orEmpty()
                )
                val qualityReport = providerRegistry.evaluateDataQualityAndConflicts(
                    primaryFixtures = sync.fixtures,
                    standings = sync.standings
                )
                val pollUtc = UtcClock.nowIso()
                val connStatus = when {
                    allUnhealthy -> "OFFLINE"
                    sync.feedHealth.any { !it.isHealthy } -> "DELAYED"
                    else -> "CONNECTED"
                }

                if (allUnhealthy) {
                    EfisSystemLogger.error("SYNC", "All ${sync.feedHealth.size} feeds offline for $dateStr")
                } else {
                    EfisSystemLogger.info(
                        "SYNC",
                        "Loaded ${sync.fixtures.size} fixtures in ${latencyMs}ms · Quality ${qualityReport.qualityScorePercent}% · Conflicts ${qualityReport.conflicts.size}"
                    )
                }
                if (qualityReport.conflicts.isNotEmpty()) {
                    EfisSystemLogger.warn("CONFLICT", "${qualityReport.conflicts.size} cross-provider score conflict(s) detected")
                }
                publishSystemLogs()

                _state.update { prev ->
                    val updatedHistory = appendLiveProbHistory(prev.liveProbHistory, sync.fixtures, forecastMap)
                    prev.copy(
                        isSyncing = false,
                        lastSyncedEpochMs = sync.lastSyncedAtEpochMs,
                        fixtures = sync.fixtures,
                        standings = sync.standings,
                        feedHealth = sync.feedHealth,
                        forecasts = forecastMap,
                        anomalies = anomalies,
                        alerts = alerts,
                        teamClusters = clusters,
                        providerSnapshots = providerRegistry.allHealthSnapshots(),
                        dataQualityReport = qualityReport,
                        liveConnectionStatus = connStatus,
                        liveLastPollUtc = pollUtc,
                        liveProbHistory = updatedHistory,
                        isShowingCachedSnapshot = allUnhealthy && prev.fixtures.isNotEmpty(),
                        syncError = if (allUnhealthy) {
                            "Unable to reach live football feeds. Showing last cached snapshot when available."
                        } else null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val latencyMs = (System.currentTimeMillis() - syncStartMs).coerceAtLeast(1L)
                providerRegistry.espnAdapter.recordSyncTelemetry(
                    latencyMs = latencyMs,
                    healthy = false,
                    note = e.localizedMessage ?: "Sync exception"
                )
                EfisSystemLogger.error("SYNC", e.localizedMessage ?: "Feed sync failed")
                publishSystemLogs()
                Log.e(TAG, "Feed sync failed", e)
                _state.update {
                    it.copy(
                        isSyncing = false,
                        providerSnapshots = providerRegistry.allHealthSnapshots(),
                        liveConnectionStatus = "OFFLINE",
                        syncError = e.localizedMessage ?: "Failed to sync worldwide football feeds."
                    )
                }
            }
        }
    }

    fun selectRegion(region: CompetitionRegion) {
        _state.update { it.copy(selectedRegion = region, selectedCompetitionSlug = null) }
        refreshFeeds()
    }

    fun selectCompetitionFilter(slug: String?) {
        _state.update { it.copy(selectedCompetitionSlug = slug) }
        if (slug != null && _state.value.feedHealth.none { it.competitionSlug == slug }) {
            CompetitionCatalog.bySlug(slug)?.let { refreshFeeds(listOf(it)) }
        }
    }

    fun selectDateOffset(offsetDays: Int) {
        _state.update { it.copy(selectedDateOffsetDays = offsetDays) }
        refreshFeeds()
    }

    fun updateSearchQuery(q: String) {
        _state.update { it.copy(searchQuery = q) }
    }

    fun selectCompetitionForTable(slug: String) {
        _state.update { it.copy(selectedCompetitionForTable = slug) }
        val comp = CompetitionCatalog.bySlug(slug) ?: return
        viewModelScope.launch {
            val rows = footballRepo.fetchStandingsForCompetition(comp)
            _state.update { st ->
                val updated = st.standings.toMutableMap().apply { if (rows.isNotEmpty()) put(slug, rows) }
                st.copy(
                    standings = updated,
                    teamClusters = EfisIntelligenceEngine.clusterStandings(rows)
                )
            }
        }
    }

    fun openFixtureDetail(fixture: MatchFixture) {
        loadFixtureDetailInternal(fixture, forceRefresh = fixture.isLive, notifyOnComplete = false)
    }

    fun refreshLineupImpactCheck(fixture: MatchFixture) {
        loadFixtureDetailInternal(fixture, forceRefresh = true, notifyOnComplete = true)
    }

    private fun loadFixtureDetailInternal(
        fixture: MatchFixture,
        forceRefresh: Boolean,
        notifyOnComplete: Boolean
    ) {
        _state.update {
            it.copy(
                selectedFixtureId = fixture.id,
                selectedDetail = if (notifyOnComplete) it.selectedDetail else null,
                isDetailLoading = true,
                detailError = null,
                liveDynamicForecast = if (notifyOnComplete) it.liveDynamicForecast else null,
                aiState = if (notifyOnComplete) it.aiState else AiBriefingState.Idle
            )
        }
        viewModelScope.launch {
            val iter = effectiveMcIterations(_state.value)
            val baseForecast = _state.value.forecasts[fixture.id]
                ?: EfisIntelligenceEngine.forecastMatch(
                    fixture,
                    _state.value.standings[fixture.competitionSlug].orEmpty(),
                    null,
                    iter
                )
            if (fixture.isLive) {
                _state.update {
                    it.copy(
                        liveDynamicForecast = EfisIntelligenceEngine.computeLiveForecast(fixture, baseForecast, null)
                    )
                }
            }
            val weather = OpenMeteoWeatherProvider.fetchForMatch(
                venue = fixture.venue,
                fallbackTeamOrLeague = fixture.homeTeam.name,
                kickoffEpochMs = fixture.kickoffEpochMs
            )
            val commercialEnrichment = enrichmentService?.enrichMatch(fixture)
            val result = footballRepo.fetchMatchDetail(fixture, forceRefresh = forceRefresh)
            val cal = calibrationParams.value
            result.fold(
                onSuccess = { rawDetail ->
                    val detail = if (commercialEnrichment != null && enrichmentService != null) {
                        enrichmentService.mergeIntoTelemetry(rawDetail, commercialEnrichment, fixture)
                    } else rawDetail
                    val updatedForecast = EfisIntelligenceEngine.forecastMatch(
                        fixture = fixture,
                        leagueStandings = _state.value.standings[fixture.competitionSlug].orEmpty(),
                        telemetry = detail,
                        monteCarloIterations = iter,
                        historicalBrierBias = auditSummary.value.meanBrierScore,
                        weatherInfo = weather,
                        calibrationParams = cal
                    )
                    val liveDyn = if (fixture.isLive) {
                        EfisIntelligenceEngine.computeLiveForecast(fixture, updatedForecast, detail)
                    } else null
                    _state.update { st ->
                        val updatedPreLineup = if (st.preLineupProbs.containsKey(fixture.id)) {
                            st.preLineupProbs
                        } else {
                            st.preLineupProbs + (fixture.id to baseForecast.calibratedProbs)
                        }
                        st.copy(
                            isDetailLoading = false,
                            selectedDetail = detail,
                            forecasts = st.forecasts + (fixture.id to updatedForecast),
                            preLineupProbs = updatedPreLineup,
                            weatherByFixture = if (weather != null) st.weatherByFixture + (fixture.id to weather) else st.weatherByFixture,
                            enrichmentSourceByFixture = if (commercialEnrichment != null) {
                                st.enrichmentSourceByFixture + (fixture.id to commercialEnrichment.sourceProvider)
                            } else st.enrichmentSourceByFixture,
                            liveDynamicForecast = liveDyn
                        )
                    }
                    if (notifyOnComplete) {
                        val injCount = detail.injuries.size
                        showMessage(
                            if (injCount > 0) {
                                "Lineup impact updated: $injCount availability report(s) applied."
                            } else {
                                "On-demand lineup & match telemetry re-checked."
                            }
                        )
                    }
                },
                onFailure = { err ->
                    val updatedForecast = if (weather != null) {
                        EfisIntelligenceEngine.forecastMatch(
                            fixture = fixture,
                            leagueStandings = _state.value.standings[fixture.competitionSlug].orEmpty(),
                            telemetry = null,
                            monteCarloIterations = iter,
                            historicalBrierBias = auditSummary.value.meanBrierScore,
                            weatherInfo = weather,
                            calibrationParams = cal
                        )
                    } else null
                    _state.update { st ->
                        st.copy(
                            isDetailLoading = false,
                            weatherByFixture = if (weather != null) st.weatherByFixture + (fixture.id to weather) else st.weatherByFixture,
                            forecasts = if (updatedForecast != null) st.forecasts + (fixture.id to updatedForecast) else st.forecasts,
                            detailError = err.localizedMessage ?: "Match summary telemetry unavailable."
                        )
                    }
                    if (notifyOnComplete) {
                        showMessage("Lineup re-check failed: ${err.localizedMessage ?: "Network unavailable"}")
                    }
                }
            )
        }
    }

    fun closeFixtureDetail() {
        _state.update { it.copy(selectedFixtureId = null, selectedDetail = null, aiState = AiBriefingState.Idle) }
    }

    fun generateAiBriefing(fixture: MatchFixture) {
        val forecast = _state.value.forecasts[fixture.id] ?: return
        val detail = _state.value.selectedDetail?.takeIf { it.fixtureId == fixture.id }
        val weatherNote = _state.value.weatherByFixture[fixture.id]?.let {
            "${it.locationLabel}: ${it.conditionLabel}, ${it.temperatureC.toInt()}°C, wind ${it.windSpeedKmh.toInt()} km/h, rain ${it.precipitationMm}mm — ${it.impactNote}"
        }
        val calNote = calibrationParams.value.calibrationNote
        _state.update { it.copy(aiState = AiBriefingState.Loading) }
        viewModelScope.launch {
            val result = aiRepo.streamMatchExplanation(
                fixture = fixture,
                forecast = forecast,
                telemetry = detail,
                weatherNote = weatherNote,
                calibrationNote = calNote,
                onChunk = { accumulated ->
                    _state.update { it.copy(aiState = AiBriefingState.Streaming(accumulated)) }
                }
            )
            result.fold(
                onSuccess = { text ->
                    _state.update { it.copy(aiState = AiBriefingState.Success(text)) }
                },
                onFailure = { err ->
                    _state.update {
                        it.copy(
                            aiState = AiBriefingState.Error(
                                err.localizedMessage ?: "AI briefing failed. Check network or Firebase AI status."
                            )
                        )
                    }
                }
            )
        }
    }

    fun askAiFollowUp(fixture: MatchFixture, question: String) {
        val forecast = _state.value.forecasts[fixture.id] ?: return
        val detail = _state.value.selectedDetail?.takeIf { it.fixtureId == fixture.id }
        val weatherNote = _state.value.weatherByFixture[fixture.id]?.let {
            "${it.locationLabel}: ${it.conditionLabel}, ${it.temperatureC.toInt()}°C, wind ${it.windSpeedKmh.toInt()} km/h, rain ${it.precipitationMm}mm — ${it.impactNote}"
        }
        val prior = (_state.value.aiState as? AiBriefingState.Success)?.text
        _state.update { it.copy(aiState = AiBriefingState.Loading) }
        viewModelScope.launch {
            val result = aiRepo.streamFollowUpAnswer(
                fixture = fixture,
                forecast = forecast,
                telemetry = detail,
                weatherNote = weatherNote,
                calibrationNote = calibrationParams.value.calibrationNote,
                question = question,
                priorBriefing = prior,
                onChunk = { accumulated ->
                    _state.update { it.copy(aiState = AiBriefingState.Streaming(accumulated)) }
                }
            )
            result.fold(
                onSuccess = { text -> _state.update { it.copy(aiState = AiBriefingState.Success(text)) } },
                onFailure = { err ->
                    _state.update {
                        it.copy(aiState = AiBriefingState.Error(err.localizedMessage ?: "AI follow-up failed."))
                    }
                }
            )
        }
    }

    fun lockPredictionToAudit(fixture: MatchFixture) {
        val forecast = _state.value.forecasts[fixture.id] ?: return
        val aiText = when (val ai = _state.value.aiState) {
            is AiBriefingState.Success -> ai.text
            else -> null
        }
        viewModelScope.launch {
            val res = firestoreRepo.lockPreKickoffPrediction(currentUserId, fixture, forecast, aiText)
            res.fold(
                onSuccess = {
                    showMessage("Prediction locked in immutable Audit Ledger (${forecast.modelVersion}).")
                },
                onFailure = { err ->
                    showMessage("Audit lock failed: ${err.localizedMessage ?: "Permission or network error"}")
                }
            )
        }
    }

    fun settleAudit(audit: PredictionAuditRecord, homeScore: Int, awayScore: Int) {
        viewModelScope.launch {
            val res = firestoreRepo.settlePredictionAudit(currentUserId, audit, homeScore, awayScore)
            res.fold(
                onSuccess = { showMessage("Prediction permanently audited. Record is now immutable.") },
                onFailure = { err -> showMessage("Settlement failed: ${err.localizedMessage ?: "Error"}") }
            )
        }
    }

    fun deletePendingAudit(auditId: String) {
        viewModelScope.launch {
            val res = firestoreRepo.deletePendingAudit(currentUserId, auditId)
            res.fold(
                onSuccess = { showMessage("Pending draft removed.") },
                onFailure = { err -> showMessage("Cannot delete: ${err.localizedMessage ?: "Locked record"}") }
            )
        }
    }

    fun toggleWatchlist(teamId: String, teamName: String, compSlug: String, compName: String, badgeUrl: String?) {
        val list = (watchlistState.value as? CloudListState.Success)?.data.orEmpty()
        val isWatched = list.any { it.teamName.equals(teamName, ignoreCase = true) }
        viewModelScope.launch {
            val res = firestoreRepo.toggleWatchlistTeam(
                userId = currentUserId,
                teamIdRaw = teamId.ifBlank { teamName },
                teamName = teamName,
                competitionId = compSlug,
                competitionName = compName,
                badgeUrl = badgeUrl,
                currentlyWatched = isWatched
            )
            res.fold(
                onSuccess = { showMessage(if (isWatched) "Removed $teamName from watchlist." else "Added $teamName to watchlist.") },
                onFailure = { err -> showMessage("Watchlist error: ${err.localizedMessage ?: "Failed"}") }
            )
        }
    }

    fun setDarkTheme(enabled: Boolean) {
        viewModelScope.launch {
            themeStore.setDarkTheme(enabled)
            val existing = preferencesRecord.value != null
            firestoreRepo.savePreferences(
                userId = currentUserId,
                darkTheme = enabled,
                preferredRegion = _state.value.selectedRegion.name,
                defaultModelEngine = "ENSEMBLE",
                monteCarloIterations = _state.value.monteCarloIterations,
                exists = existing
            )
        }
    }

    fun setAnalystMode(enabled: Boolean) {
        _state.update { it.copy(isAnalystMode = enabled) }
        viewModelScope.launch { themeStore.setAnalystMode(enabled) }
    }

    fun setSmartAlertsEnabled(enabled: Boolean) {
        _state.update { it.copy(smartAlertsEnabled = enabled) }
        viewModelScope.launch { themeStore.setSmartAlertsEnabled(enabled) }
        showMessage(if (enabled) "Smart lineup & divergence alerts enabled." else "Smart alerts muted.")
    }

    private fun effectiveMcIterations(st: EfisMainState): Int =
        if (st.budgetTurboMode) st.monteCarloIterations.coerceAtMost(1500) else st.monteCarloIterations

    fun setBudgetTurboMode(enabled: Boolean) {
        _state.update { it.copy(budgetTurboMode = enabled) }
        viewModelScope.launch {
            themeStore.setBudgetTurboMode(enabled)
            val st = _state.value
            val iter = effectiveMcIterations(st)
            val cal = calibrationParams.value
            val brier = auditSummary.value.meanBrierScore
            val updated = st.fixtures.associate { f ->
                f.id to EfisIntelligenceEngine.forecastMatch(
                    fixture = f,
                    leagueStandings = st.standings[f.competitionSlug].orEmpty(),
                    telemetry = st.selectedDetail?.takeIf { it.fixtureId == f.id },
                    monteCarloIterations = iter,
                    historicalBrierBias = brier,
                    weatherInfo = st.weatherByFixture[f.id],
                    calibrationParams = cal
                )
            }
            _state.update { it.copy(forecasts = updated) }
            showMessage(
                if (enabled) "Budget Turbo Mode ON: 1.5k trials, glow effects & background polling paused."
                else "Budget Turbo Mode OFF: full visual & simulation depth restored."
            )
        }
    }

    fun setMonteCarloIterations(iterations: Int) {
        val clamped = iterations.coerceIn(1000, 25000)
        _state.update { it.copy(monteCarloIterations = clamped) }
        viewModelScope.launch {
            themeStore.setMonteCarloIterations(clamped)
            val existing = preferencesRecord.value != null
            firestoreRepo.savePreferences(
                userId = currentUserId,
                darkTheme = isDarkTheme.value,
                preferredRegion = _state.value.selectedRegion.name,
                defaultModelEngine = "ENSEMBLE",
                monteCarloIterations = clamped,
                exists = existing
            )
            // Recompute forecasts with updated iteration count (respecting Budget Turbo cap)
            val st = _state.value
            val iter = effectiveMcIterations(st)
            val updated = st.fixtures.associate { f ->
                f.id to EfisIntelligenceEngine.forecastMatch(
                    f,
                    st.standings[f.competitionSlug].orEmpty(),
                    st.selectedDetail?.takeIf { it.fixtureId == f.id },
                    iter,
                    auditSummary.value.meanBrierScore
                )
            }
            _state.update { it.copy(forecasts = updated) }
            showMessage("Monte Carlo simulation set to $iter trials.")
        }
    }

    fun pollLiveFixturesOnce() {
        viewModelScope.launch {
            if (_state.value.isSyncing) return@launch
            _state.update { it.copy(liveConnectionStatus = "POLLING") }
            val startMs = System.currentTimeMillis()
            val liveSlugs = _state.value.fixtures.filter { it.isLive }.map { it.competitionSlug }.distinct()
            val comps = if (liveSlugs.isNotEmpty()) {
                liveSlugs.mapNotNull { CompetitionCatalog.bySlug(it) }
            } else {
                CompetitionCatalog.coreSyncSlugs.take(6).mapNotNull { CompetitionCatalog.bySlug(it) }
            }
            try {
                val sync = footballRepo.syncCompetitions(
                    competitions = comps,
                    dateParam = formatDateParam(0),
                    includeStandings = false
                )
                val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                val anyHealthy = sync.feedHealth.any { it.isHealthy }
                providerRegistry.espnAdapter.recordSyncTelemetry(
                    latencyMs = latency,
                    healthy = anyHealthy,
                    note = if (anyHealthy) "Live poll OK (${sync.fixtures.count { it.isLive }} in-play)" else "Live poll failed"
                )
                val pollUtc = UtcClock.nowIso()
                _state.update { prev ->
                    val mergedById = prev.fixtures.associateBy { it.id }.toMutableMap()
                    sync.fixtures.forEach { mergedById[it.id] = it }
                    val mergedList = mergedById.values.toList()
                    val iter = prev.monteCarloIterations
                    val brierBias = auditSummary.value.meanBrierScore
                    val updatedForecasts = prev.forecasts.toMutableMap()
                    sync.fixtures.forEach { fix ->
                        val rows = prev.standings[fix.competitionSlug].orEmpty()
                        updatedForecasts[fix.id] = EfisIntelligenceEngine.forecastMatch(
                            fixture = fix,
                            leagueStandings = rows,
                            telemetry = prev.selectedDetail?.takeIf { it.fixtureId == fix.id },
                            monteCarloIterations = iter,
                            historicalBrierBias = brierBias
                        )
                    }
                    val updatedHistory = appendLiveProbHistory(prev.liveProbHistory, sync.fixtures, updatedForecasts)
                    prev.copy(
                        fixtures = mergedList,
                        forecasts = updatedForecasts,
                        providerSnapshots = providerRegistry.allHealthSnapshots(),
                        liveConnectionStatus = if (anyHealthy) "CONNECTED" else "DELAYED",
                        liveLastPollUtc = pollUtc,
                        liveProbHistory = updatedHistory
                    )
                }
                EfisSystemLogger.info("LIVE", "Polled ${comps.size} feeds in ${latency}ms (${sync.fixtures.count { it.isLive }} live)")
                publishSystemLogs()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                EfisSystemLogger.warn("LIVE", "Polling error: ${e.localizedMessage ?: "Timeout"}")
                publishSystemLogs()
                _state.update { it.copy(liveConnectionStatus = "DELAYED") }
            }
        }
    }

    fun refreshProviderHealth() {
        _state.update { it.copy(providerSnapshots = providerRegistry.allHealthSnapshots()) }
        refreshFeeds()
    }

    fun resetProviderCircuits() {
        providerRegistry.resetAllCircuits()
        _state.update { it.copy(providerSnapshots = providerRegistry.allHealthSnapshots()) }
        publishSystemLogs()
        showMessage("Circuit breakers reset and TTL cache cleared.")
    }

    fun clearSystemLogs() {
        EfisSystemLogger.clear()
        publishSystemLogs()
        showMessage("Runtime diagnostics log cleared.")
    }

    fun runChronologicalEvalCheck() {
        val report = selfLearningReport.value
        EfisSystemLogger.info(
            "EVAL",
            "Drift check: ${report.driftStatus} (N=${report.auditedCount}, Brier=${report.efisMeanBrier?.let { String.format(Locale.US, "%.3f", it) } ?: "N/A"})"
        )
        publishSystemLogs()
        showMessage("Drift check: ${report.driftStatus} — ${report.driftNote}")
    }

    fun autoVerifyCompletedAudit(audit: PredictionAuditRecord) {
        val matched = _state.value.fixtures.firstOrNull {
            it.id == audit.fixtureId && it.isCompleted && it.homeScore != null && it.awayScore != null
        }
        if (matched == null) {
            showMessage("No completed score for ${audit.homeTeam} vs ${audit.awayTeam} in active feed yet.")
            return
        }
        settleAudit(audit, matched.homeScore!!, matched.awayScore!!)
    }

    private fun appendLiveProbHistory(
        existing: Map<String, List<OutcomeProbs>>,
        fixtures: List<MatchFixture>,
        forecasts: Map<String, FullMatchForecast>
    ): Map<String, List<OutcomeProbs>> {
        val out = existing.toMutableMap()
        fixtures.filter { it.isLive }.forEach { fix ->
            val base = forecasts[fix.id] ?: return@forEach
            val point = EfisIntelligenceEngine.computeLiveForecast(fix, base, null).probs
            val current = out[fix.id].orEmpty()
            val last = current.lastOrNull()
            val changed = last == null ||
                kotlin.math.abs(last.home - point.home) > 0.002 ||
                kotlin.math.abs(last.draw - point.draw) > 0.002 ||
                kotlin.math.abs(last.away - point.away) > 0.002 ||
                current.size < 2
            if (changed) {
                out[fix.id] = (current + point).takeLast(20)
            }
        }
        return out
    }

    private fun publishSystemLogs() {
        _systemLogs.value = EfisSystemLogger.snapshot()
    }

    fun showMessage(msg: String) {
        _state.update { it.copy(userMessage = msg) }
    }

    fun consumeMessage() {
        _state.update { it.copy(userMessage = null) }
    }

    fun filteredFixtures(source: List<MatchFixture> = _state.value.fixtures): List<MatchFixture> {
        val q = _state.value.searchQuery.trim().lowercase()
        val slug = _state.value.selectedCompetitionSlug
        return source.filter { f ->
            val matchSlug = slug == null || f.competitionSlug == slug
            val matchQuery = q.isEmpty() ||
                f.homeTeam.name.lowercase().contains(q) ||
                f.awayTeam.name.lowercase().contains(q) ||
                f.competitionName.lowercase().contains(q)
            matchSlug && matchQuery
        }
    }

    private fun buildAlerts(
        fixtures: List<MatchFixture>,
        forecasts: Map<String, FullMatchForecast>,
        health: List<FeedHealthEntry>,
        anomalies: List<AnomalySignal>
    ): List<IntelligenceAlert> {
        val out = mutableListOf<IntelligenceAlert>()
        fixtures.filter { it.isLive }.take(2).forEach { live ->
            out.add(
                IntelligenceAlert(
                    id = "live_${live.id}",
                    severity = AlertSeverity.HIGH_SIGNAL,
                    title = "Live In-Play: ${live.homeTeam.shortName} vs ${live.awayTeam.shortName}",
                    detail = "${live.statusDetail} · Dynamic Bayesian probability updater active.",
                    fixtureId = live.id,
                    competitionName = live.competitionName
                )
            )
        }
        forecasts.values
            .filter { it.maxModelSpread >= 0.16 && !it.isPriorOnly }
            .take(2)
            .forEach { fc ->
                val fix = fixtures.firstOrNull { it.id == fc.fixtureId } ?: return@forEach
                out.add(
                    IntelligenceAlert(
                        id = "disagree_${fix.id}",
                        severity = AlertSeverity.WARNING,
                        title = "Model Divergence: ${fix.homeTeam.shortName} vs ${fix.awayTeam.shortName}",
                        detail = "Engine spread ${(fc.maxModelSpread * 100).toInt()}% across Dixon-Coles, Elo & Logistic models.",
                        fixtureId = fix.id,
                        competitionName = fix.competitionName
                    )
                )
            }
        anomalies.take(2).forEach { anom ->
            out.add(
                IntelligenceAlert(
                    id = "anom_${anom.teamName}_${anom.metric}",
                    severity = AlertSeverity.INFO,
                    title = "Anomaly: ${anom.teamName}",
                    detail = anom.explanation,
                    fixtureId = null,
                    competitionName = anom.competitionName
                )
            )
        }
        val unhealthyCount = health.count { !it.isHealthy }
        if (unhealthyCount > 0) {
            out.add(
                IntelligenceAlert(
                    id = "health_warn",
                    severity = AlertSeverity.WARNING,
                    title = "$unhealthyCount feed(s) offline or rate-limited",
                    detail = "EFIS will never fabricate fixtures for unavailable leagues.",
                    fixtureId = null,
                    competitionName = "Feed Monitor"
                )
            )
        }
        val watchedNames = (watchlistState.value as? CloudListState.Success)?.data
            ?.map { it.teamName.lowercase() }?.toSet().orEmpty()
        if (watchedNames.isNotEmpty() && _state.value.smartAlertsEnabled) {
            fixtures.filter {
                watchedNames.contains(it.homeTeam.name.lowercase()) ||
                    watchedNames.contains(it.awayTeam.name.lowercase())
            }.take(2).forEach { wf ->
                out.add(
                    0,
                    IntelligenceAlert(
                        id = "watch_${wf.id}",
                        severity = AlertSeverity.HIGH_SIGNAL,
                        title = "Watchlist: ${wf.homeTeam.shortName} vs ${wf.awayTeam.shortName}",
                        detail = "${wf.statusDetail} · Open match to refresh lineups & check shift.",
                        fixtureId = wf.id,
                        competitionName = wf.competitionName
                    )
                )
            }
        }
        return out
    }

    private fun formatDateParam(offsetDays: Int): String {
        val cal = Calendar.getInstance(TimeZone.getDefault()).apply {
            add(Calendar.DAY_OF_YEAR, offsetDays)
        }
        val fmt = SimpleDateFormat("yyyyMMdd", Locale.US)
        return fmt.format(cal.time)
    }

    companion object {
        private const val TAG = "EfisViewModel"
    }
}
