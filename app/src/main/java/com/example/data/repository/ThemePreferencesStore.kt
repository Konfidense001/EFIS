package com.example.data.repository

import android.app.ActivityManager
import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.efisDataStore by preferencesDataStore(name = "efis_prefs")

class ThemePreferencesStore(private val context: Context) {
    private val darkThemeKey = booleanPreferencesKey("dark_theme")
    private val mcIterationsKey = intPreferencesKey("mc_iterations")
    private val analystModeKey = booleanPreferencesKey("analyst_mode")
    private val smartAlertsKey = booleanPreferencesKey("smart_alerts_enabled")
    private val budgetTurboKey = booleanPreferencesKey("budget_turbo_mode")

    private val defaultLowRam: Boolean by lazy {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        (am?.isLowRamDevice == true) || Runtime.getRuntime().maxMemory() <= 268_435_456L
    }

    val isDarkTheme: Flow<Boolean> = context.efisDataStore.data.map { prefs ->
        prefs[darkThemeKey] ?: true
    }

    val monteCarloIterations: Flow<Int> = context.efisDataStore.data.map { prefs ->
        (prefs[mcIterationsKey] ?: 5000).coerceIn(1000, 25000)
    }

    val isAnalystMode: Flow<Boolean> = context.efisDataStore.data.map { prefs ->
        prefs[analystModeKey] ?: false
    }

    val smartAlertsEnabled: Flow<Boolean> = context.efisDataStore.data.map { prefs ->
        prefs[smartAlertsKey] ?: true
    }

    val budgetTurboMode: Flow<Boolean> = context.efisDataStore.data.map { prefs ->
        prefs[budgetTurboKey] ?: defaultLowRam
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.efisDataStore.edit { it[darkThemeKey] = enabled }
    }

    suspend fun setMonteCarloIterations(count: Int) {
        context.efisDataStore.edit { it[mcIterationsKey] = count.coerceIn(1000, 25000) }
    }

    suspend fun setAnalystMode(enabled: Boolean) {
        context.efisDataStore.edit { it[analystModeKey] = enabled }
    }

    suspend fun setSmartAlertsEnabled(enabled: Boolean) {
        context.efisDataStore.edit { it[smartAlertsKey] = enabled }
    }

    suspend fun setBudgetTurboMode(enabled: Boolean) {
        context.efisDataStore.edit { it[budgetTurboKey] = enabled }
    }
}
