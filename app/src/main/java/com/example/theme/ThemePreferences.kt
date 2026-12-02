package com.example.theme

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.billPulseDataStore: DataStore<Preferences> by preferencesDataStore(name = "billpulse_prefs")

data class UserSettingsState(
    val palette: AppPalette = AppPalette.INDIGO,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val biometricEnabled: Boolean = false,
    val notificationsEnabled: Boolean = true,
    val termsAccepted: Boolean = false
)

class ThemePreferences(private val context: Context) {
    private object Keys {
        val PALETTE = stringPreferencesKey("app_palette")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_enabled")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val TERMS_ACCEPTED = booleanPreferencesKey("terms_accepted")
    }

    val settingsFlow: Flow<UserSettingsState> = context.billPulseDataStore.data.map { prefs ->
        val paletteName = prefs[Keys.PALETTE] ?: AppPalette.INDIGO.name
        val modeName = prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name
        UserSettingsState(
            palette = AppPalette.entries.firstOrNull { it.name == paletteName } ?: AppPalette.INDIGO,
            themeMode = ThemeMode.entries.firstOrNull { it.name == modeName } ?: ThemeMode.SYSTEM,
            biometricEnabled = prefs[Keys.BIOMETRIC_ENABLED] ?: false,
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
            termsAccepted = prefs[Keys.TERMS_ACCEPTED] ?: false
        )
    }

    suspend fun setPalette(palette: AppPalette) {
        context.billPulseDataStore.edit { it[Keys.PALETTE] = palette.name }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.billPulseDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        context.billPulseDataStore.edit { it[Keys.BIOMETRIC_ENABLED] = enabled }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.billPulseDataStore.edit { it[Keys.NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setTermsAccepted(accepted: Boolean) {
        context.billPulseDataStore.edit { it[Keys.TERMS_ACCEPTED] = accepted }
    }
}
