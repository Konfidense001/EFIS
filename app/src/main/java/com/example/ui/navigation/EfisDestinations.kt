package com.example.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Api
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector

enum class EfisDestination(
    val route: String,
    val label: String,
    val shortLabel: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val description: String
) {
    DASHBOARD("dashboard", "Dashboard", "Home", Icons.Filled.Dashboard, Icons.Outlined.Dashboard, "Command terminal overview"),
    FIXTURES("fixtures", "Fixtures", "Fixtures", Icons.Filled.CalendarMonth, Icons.Outlined.CalendarMonth, "Worldwide match calendar"),
    PREDICTIONS("predictions", "Predictions", "Predict", Icons.Filled.Insights, Icons.Outlined.Insights, "Hybrid Engine A–G forecasts"),
    LIVE_CENTRE("live_centre", "Live Centre", "Live", Icons.Filled.Radar, Icons.Outlined.Radar, "Real-time in-play engine"),
    COMPETITIONS("competitions", "Competitions", "Leagues", Icons.Filled.EmojiEvents, Icons.Outlined.EmojiEvents, "Global & regional tables"),
    ANALYTICS("analytics", "Analytics", "Analytics", Icons.Filled.Analytics, Icons.Outlined.Analytics, "Calibration, clusters & anomalies"),
    TEAM_INTEL("team_intel", "Team Intelligence", "Teams", Icons.Filled.Groups, Icons.Outlined.Groups, "Elo, profile & watchlist"),
    COMPARE("compare", "Compare Teams", "Compare", Icons.Filled.CompareArrows, Icons.Filled.CompareArrows, "Side-by-side club projections"),
    HISTORY("history", "Prediction History", "Audit Log", Icons.Filled.History, Icons.Outlined.History, "Immutable Engine H ledger"),
    API_KEYS("api_keys", "API Connections", "APIs", Icons.Filled.Api, Icons.Filled.Api, "Keys, toggles & live ping checks"),
    SETTINGS("settings", "Settings", "Settings", Icons.Filled.Settings, Icons.Outlined.Settings, "Theme, engine & feed health"),
    ADMIN("admin", "Admin Console", "Admin", Icons.Filled.AdminPanelSettings, Icons.Outlined.AdminPanelSettings, "Providers, circuit breakers & logs")
}
