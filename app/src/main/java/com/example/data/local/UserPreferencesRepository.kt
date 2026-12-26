package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.telemetryPrefsDataStore by preferencesDataStore(name = "voltpulse_prefs")

enum class ThemeMode(val label: String) {
    DARK("Dark Lab"),
    LIGHT("Light Paper"),
    SYSTEM("System")
}

enum class PrivilegeBackendMode(val label: String) {
    AUTO("Auto"),
    SHIZUKU("Shizuku"),
    ROOT("Root (su)")
}

data class UserPreferences(
    val pollIntervalSeconds: Int = 5,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val showSystemProcesses: Boolean = true,
    val useFahrenheit: Boolean = false,
    val privilegeMode: PrivilegeBackendMode = PrivilegeBackendMode.AUTO
)

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val POLL_INTERVAL_SEC = intPreferencesKey("poll_interval_sec")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val SHOW_SYSTEM = booleanPreferencesKey("show_system_processes")
        val USE_FAHRENHEIT = booleanPreferencesKey("use_fahrenheit")
        val PRIVILEGE_MODE = stringPreferencesKey("privilege_mode")
    }

    val preferences: Flow<UserPreferences> = context.telemetryPrefsDataStore.data.map { prefs ->
        val theme = prefs[Keys.THEME_MODE]?.let { name ->
            ThemeMode.entries.firstOrNull { it.name == name }
        } ?: ThemeMode.DARK
        val privMode = prefs[Keys.PRIVILEGE_MODE]?.let { name ->
            PrivilegeBackendMode.entries.firstOrNull { it.name == name }
        } ?: PrivilegeBackendMode.AUTO
        UserPreferences(
            pollIntervalSeconds = prefs[Keys.POLL_INTERVAL_SEC] ?: 5,
            themeMode = theme,
            showSystemProcesses = prefs[Keys.SHOW_SYSTEM] ?: true,
            useFahrenheit = prefs[Keys.USE_FAHRENHEIT] ?: false,
            privilegeMode = privMode
        )
    }

    suspend fun setPollIntervalSeconds(seconds: Int) {
        context.telemetryPrefsDataStore.edit { it[Keys.POLL_INTERVAL_SEC] = seconds }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.telemetryPrefsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setShowSystemProcesses(show: Boolean) {
        context.telemetryPrefsDataStore.edit { it[Keys.SHOW_SYSTEM] = show }
    }

    suspend fun setUseFahrenheit(useFahrenheit: Boolean) {
        context.telemetryPrefsDataStore.edit { it[Keys.USE_FAHRENHEIT] = useFahrenheit }
    }

    suspend fun setPrivilegeMode(mode: PrivilegeBackendMode) {
        context.telemetryPrefsDataStore.edit { it[Keys.PRIVILEGE_MODE] = mode.name }
    }
}
