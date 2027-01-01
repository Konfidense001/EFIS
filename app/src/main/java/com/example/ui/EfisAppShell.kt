package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.ai.EfisAiRepository
import com.example.data.providers.VerifiedCommercialEnrichmentService
import com.example.data.repository.EfisFirestoreRepository
import com.example.data.repository.FootballDataRepository
import com.example.data.repository.OfflineSnapshotCache
import com.example.data.repository.ThemePreferencesStore
import com.example.ui.auth.performSignOut
import com.example.ui.components.EfisBackdrop
import com.example.ui.components.FloatingGlassDock
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassElevation
import com.example.ui.components.rememberReducedMotionEnabled
import com.example.ui.navigation.EfisDestination
import com.example.security.ApiCredentialStore
import com.example.ui.screens.AdminDashboardScreen
import com.example.ui.screens.AnalyticsScreen
import com.example.ui.screens.ApiConnectionsScreen
import com.example.ui.screens.CompareTeamsScreen
import com.example.ui.screens.CompetitionsScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.FixturesScreen
import com.example.ui.screens.LiveCentreScreen
import com.example.ui.screens.MatchIntelligenceDetailScreen
import com.example.ui.screens.PredictionHistoryScreen
import com.example.ui.screens.PredictionsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TeamIntelligenceScreen
import com.example.ui.theme.LocalEfisGlass

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EfisAuthenticatedApp(
    currentUserId: String,
    userEmail: String?,
    onThemeChanged: (Boolean) -> Unit,
    isCloudSession: Boolean = true
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }

    val viewModel: EfisViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) { "APPLICATION_KEY missing" }
                val credStore = ApiCredentialStore(app)
                EfisViewModel(
                    currentUserId = currentUserId,
                    footballRepo = FootballDataRepository(),
                    firestoreRepo = EfisFirestoreRepository.create(app),
                    aiRepo = EfisAiRepository(app),
                    themeStore = ThemePreferencesStore(app),
                    snapshotCache = OfflineSnapshotCache(app),
                    enrichmentService = VerifiedCommercialEnrichmentService(credStore)
                )
            }
        }
    )

    val apiViewModel: ApiConnectionsViewModel = viewModel(
        key = "api_$currentUserId",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) { "APPLICATION_KEY missing" }
                ApiConnectionsViewModel(ApiCredentialStore(app))
            }
        }
    )

    val state by viewModel.state.collectAsStateWithLifecycle()
    val apiConnections by apiViewModel.connections.collectAsStateWithLifecycle()
    val isDarkTheme by viewModel.isDarkTheme.collectAsStateWithLifecycle()
    val auditsState by viewModel.auditsState.collectAsStateWithLifecycle()
    val watchlistState by viewModel.watchlistState.collectAsStateWithLifecycle()
    val auditSummary by viewModel.auditSummary.collectAsStateWithLifecycle()
    val selfLearningReport by viewModel.selfLearningReport.collectAsStateWithLifecycle()
    val calibrationParams by viewModel.calibrationParams.collectAsStateWithLifecycle()
    val missDiagnoses by viewModel.missDiagnoses.collectAsStateWithLifecycle()
    val systemLogs by viewModel.systemLogs.collectAsStateWithLifecycle()

    LaunchedEffect(isDarkTheme) {
        onThemeChanged(isDarkTheme)
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(state.userMessage) {
        state.userMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeMessage()
        }
    }

    var currentDestination by remember { mutableStateOf(EfisDestination.DASHBOARD) }
    var showHubSheet by remember { mutableStateOf(false) }

    val selectedFixture = state.selectedFixtureId?.let { id ->
        state.fixtures.firstOrNull { it.id == id }
    }
    val selectedForecast = selectedFixture?.let { state.forecasts[it.id] }
    val liveCount = state.fixtures.count { it.isLive }
    val glass = LocalEfisGlass.current

    // Return to Dashboard from secondary tabs on back press
    if (selectedFixture == null && currentDestination != EfisDestination.DASHBOARD) {
        BackHandler { currentDestination = EfisDestination.DASHBOARD }
    }

    EfisBackdrop {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWideScreen = maxWidth >= 700.dp

            Row(modifier = Modifier.fillMaxSize()) {
                if (isWideScreen) {
                    NavigationRail(
                        containerColor = glass.glassFillFloating.copy(alpha = 0.94f),
                        modifier = Modifier.fillMaxHeight().statusBarsPadding()
                    ) {
                        EfisDestination.entries.forEach { dest ->
                            val selected = selectedFixture == null && currentDestination == dest
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    viewModel.closeFixtureDetail()
                                    currentDestination = dest
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label,
                                        tint = if (selected) glass.accent else glass.textSecondary
                                    )
                                },
                                label = {
                                    Text(
                                        dest.shortLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) glass.accent else glass.textSecondary
                                    )
                                }
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .statusBarsPadding()
                ) {
                    val contentModifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 840.dp)
                        .align(Alignment.TopCenter)

                    if (selectedFixture != null && selectedForecast != null) {
                        MatchIntelligenceDetailScreen(
                            fixture = selectedFixture,
                            forecast = selectedForecast,
                            telemetry = state.selectedDetail?.takeIf { it.fixtureId == selectedFixture.id },
                            allFixtures = state.fixtures,
                            homeRow = state.standings[selectedFixture.competitionSlug]?.let {
                                com.example.engine.EngineAStatistical.findTeamRow(selectedFixture.homeTeam.id, selectedFixture.homeTeam.name, it)
                            },
                            awayRow = state.standings[selectedFixture.competitionSlug]?.let {
                                com.example.engine.EngineAStatistical.findTeamRow(selectedFixture.awayTeam.id, selectedFixture.awayTeam.name, it)
                            },
                            preLineupProbs = state.preLineupProbs[selectedFixture.id],
                            isAnalystMode = state.isAnalystMode,
                            onToggleAnalystMode = viewModel::setAnalystMode,
                            isDetailLoading = state.isDetailLoading,
                            detailError = state.detailError,
                            liveForecast = state.liveDynamicForecast,
                            aiState = state.aiState,
                            weather = state.weatherByFixture[selectedFixture.id],
                            enrichmentSource = state.enrichmentSourceByFixture[selectedFixture.id],
                            onBack = { viewModel.closeFixtureDetail() },
                            onGenerateAiBriefing = { viewModel.generateAiBriefing(selectedFixture) },
                            onAskAiFollowUp = { q -> viewModel.askAiFollowUp(selectedFixture, q) },
                            onLockPrediction = { viewModel.lockPredictionToAudit(selectedFixture) },
                            onRefreshLineupCheck = { viewModel.refreshLineupImpactCheck(selectedFixture) },
                            onFeedback = viewModel::showMessage,
                            modifier = contentModifier
                        )
                    } else {
                        val reducedMotion = rememberReducedMotionEnabled() || state.budgetTurboMode
                        AnimatedContent(
                            targetState = currentDestination,
                            transitionSpec = {
                                if (reducedMotion) {
                                    androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
                                } else {
                                    fadeIn() togetherWith fadeOut()
                                }
                            },
                            label = "efisTabTransition"
                        ) { dest ->
                            when (dest) {
                                EfisDestination.DASHBOARD -> DashboardScreen(
                                    state = state,
                                    auditSummary = auditSummary,
                                    calibration = calibrationParams,
                                    watchedCount = (watchlistState as? CloudListState.Success)?.data?.size ?: 0,
                                    onRefresh = { viewModel.refreshFeeds() },
                                    onSearchChange = viewModel::updateSearchQuery,
                                    onSelectRegion = viewModel::selectRegion,
                                    onFixtureClick = viewModel::openFixtureDetail,
                                    onNavigate = { currentDestination = it },
                                    onToggleAnalystMode = viewModel::setAnalystMode,
                                    onFeedback = viewModel::showMessage,
                                    modifier = contentModifier
                                )
                                EfisDestination.FIXTURES -> FixturesScreen(
                                    state = state,
                                    onSearchChange = viewModel::updateSearchQuery,
                                    onSelectRegion = viewModel::selectRegion,
                                    onSelectDateOffset = viewModel::selectDateOffset,
                                    onRefresh = { viewModel.refreshFeeds() },
                                    onFixtureClick = viewModel::openFixtureDetail,
                                    modifier = contentModifier
                                )
                                EfisDestination.LIVE_CENTRE -> LiveCentreScreen(
                                    state = state,
                                    onRefresh = { viewModel.refreshFeeds() },
                                    onPollLive = { viewModel.pollLiveFixturesOnce() },
                                    onFixtureClick = viewModel::openFixtureDetail,
                                    modifier = contentModifier
                                )
                                EfisDestination.PREDICTIONS -> PredictionsScreen(
                                    state = state,
                                    calibration = calibrationParams,
                                    onSearchChange = viewModel::updateSearchQuery,
                                    onFixtureClick = viewModel::openFixtureDetail,
                                    onRefresh = { viewModel.refreshFeeds() },
                                    onToggleAnalystMode = viewModel::setAnalystMode,
                                    onFeedback = viewModel::showMessage,
                                    modifier = contentModifier
                                )
                                EfisDestination.COMPETITIONS -> CompetitionsScreen(
                                    state = state,
                                    onSelectCompetitionTable = viewModel::selectCompetitionForTable,
                                    modifier = contentModifier
                                )
                                EfisDestination.ANALYTICS -> AnalyticsScreen(
                                    state = state,
                                    auditSummary = auditSummary,
                                    selfLearningReport = selfLearningReport,
                                    calibration = calibrationParams,
                                    missDiagnoses = missDiagnoses,
                                    onFeedback = viewModel::showMessage,
                                    modifier = contentModifier
                                )
                                EfisDestination.TEAM_INTEL -> TeamIntelligenceScreen(
                                    state = state,
                                    watchlist = (watchlistState as? CloudListState.Success)?.data.orEmpty(),
                                    onSearchChange = viewModel::updateSearchQuery,
                                    onToggleWatch = viewModel::toggleWatchlist,
                                    modifier = contentModifier
                                )
                                EfisDestination.COMPARE -> CompareTeamsScreen(
                                    state = state,
                                    modifier = contentModifier
                                )
                                EfisDestination.HISTORY -> PredictionHistoryScreen(
                                    auditsState = auditsState,
                                    auditSummary = auditSummary,
                                    availableFixtures = state.fixtures,
                                    onSettleAudit = viewModel::settleAudit,
                                    onAutoVerify = viewModel::autoVerifyCompletedAudit,
                                    onDeletePending = viewModel::deletePendingAudit,
                                    modifier = contentModifier
                                )
                                EfisDestination.API_KEYS -> ApiConnectionsScreen(
                                    connections = apiConnections,
                                    onSaveCredential = apiViewModel::saveCredential,
                                    onToggleEnabled = apiViewModel::toggleEnabled,
                                    onPingProvider = apiViewModel::pingProvider,
                                    onPingAllEnabled = apiViewModel::pingAllEnabled,
                                    onClearCredential = apiViewModel::clearCredential,
                                    modifier = contentModifier
                                )
                                EfisDestination.SETTINGS -> SettingsScreen(
                                    state = state,
                                    userEmail = userEmail,
                                    isDarkTheme = isDarkTheme,
                                    onToggleTheme = { viewModel.setDarkTheme(it) },
                                    onToggleAnalystMode = viewModel::setAnalystMode,
                                    onToggleSmartAlerts = viewModel::setSmartAlertsEnabled,
                                    onToggleBudgetTurbo = viewModel::setBudgetTurboMode,
                                    onSetMonteCarlo = viewModel::setMonteCarloIterations,
                                    onOpenApiConnections = { currentDestination = EfisDestination.API_KEYS },
                                    onSignOut = if (isCloudSession) ({ performSignOut(credentialManager, scope) }) else null,
                                    modifier = contentModifier
                                )
                                EfisDestination.ADMIN -> AdminDashboardScreen(
                                    state = state,
                                    userEmail = userEmail,
                                    selfLearningReport = selfLearningReport,
                                    systemLogs = systemLogs,
                                    onRefreshHealth = viewModel::refreshProviderHealth,
                                    onResetCircuits = viewModel::resetProviderCircuits,
                                    onClearLogs = viewModel::clearSystemLogs,
                                    onTriggerEvaluationCheck = viewModel::runChronologicalEvalCheck,
                                    modifier = contentModifier
                                )
                            }
                        }
                    }

                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = if (isWideScreen) 24.dp else 94.dp, start = 16.dp, end = 16.dp)
                    )

                    if (!isWideScreen) {
                        FloatingGlassDock(
                            current = currentDestination,
                            liveCount = liveCount,
                            onSelect = { dest ->
                                viewModel.closeFixtureDetail()
                                currentDestination = dest
                            },
                            onOpenHub = { showHubSheet = true },
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )
                    }
                }
            }
        }
    }

    if (showHubSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showHubSheet = false },
            sheetState = sheetState,
            containerColor = glass.glassFillFloating
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text("EFIS Command Hub", style = MaterialTheme.typography.headlineMedium, color = glass.textPrimary)
                Text("All ${EfisDestination.entries.size} intelligence terminal modules", style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
                Spacer(Modifier.height(14.dp))
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 104.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)
                ) {
                    items(EfisDestination.entries) { dest ->
                        val active = currentDestination == dest
                        GlassCard(
                            elevation = if (active) GlassElevation.ELEVATED else GlassElevation.SURFACE,
                            accentRim = active,
                            warmTint = !active,
                            padding = PaddingValues(12.dp),
                            onClick = {
                                showHubSheet = false
                                viewModel.closeFixtureDetail()
                                currentDestination = dest
                            }
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = if (active) dest.selectedIcon else dest.unselectedIcon,
                                    contentDescription = dest.label,
                                    tint = if (active) glass.accent else glass.bronze,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = dest.shortLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (active) glass.accent else glass.textPrimary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
