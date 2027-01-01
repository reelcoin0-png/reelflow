package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.reelsFlowDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "reelsflow_prefs"
)

data class LocalAppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val notifyDiscovered: Boolean = true,
    val notifyAnalysisComplete: Boolean = true,
    val notifyApprovalRequired: Boolean = true,
    val notifyUploads: Boolean = true,
    val notifyAuthExpired: Boolean = true,
    val scheduleIntervalMinutes: Int = 60,
    val wifiOnlyUpload: Boolean = true,
    val quotaUnitsUsedToday: Int = 0,
    val youtubeOAuthClientId: String = "",
    val instagramAppId: String = "",
    val oauthBackendBaseUrl: String = "",
    val regionalFilterEnabled: Boolean = false,
    val regionalHintLabel: String = "Global"
)

class AppPreferences(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val NOTIFY_DISCOVERED = booleanPreferencesKey("notify_discovered")
        val NOTIFY_ANALYSIS = booleanPreferencesKey("notify_analysis")
        val NOTIFY_APPROVAL = booleanPreferencesKey("notify_approval")
        val NOTIFY_UPLOADS = booleanPreferencesKey("notify_uploads")
        val NOTIFY_AUTH = booleanPreferencesKey("notify_auth")
        val SCHEDULE_MINUTES = intPreferencesKey("schedule_minutes")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only")
        val QUOTA_USED = intPreferencesKey("quota_used_today")
        val YT_CLIENT_ID = stringPreferencesKey("yt_oauth_client_id")
        val IG_APP_ID = stringPreferencesKey("ig_app_id")
        val BACKEND_URL = stringPreferencesKey("oauth_backend_base_url")
        val REGIONAL_ENABLED = booleanPreferencesKey("regional_filter_enabled")
        val REGIONAL_LABEL = stringPreferencesKey("regional_hint_label")
    }

    val settingsFlow: Flow<LocalAppSettings> = context.reelsFlowDataStore.data.map { prefs ->
        val themeRaw = prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name
        LocalAppSettings(
            themeMode = ThemeMode.entries.firstOrNull { it.name == themeRaw } ?: ThemeMode.SYSTEM,
            notifyDiscovered = prefs[Keys.NOTIFY_DISCOVERED] ?: true,
            notifyAnalysisComplete = prefs[Keys.NOTIFY_ANALYSIS] ?: true,
            notifyApprovalRequired = prefs[Keys.NOTIFY_APPROVAL] ?: true,
            notifyUploads = prefs[Keys.NOTIFY_UPLOADS] ?: true,
            notifyAuthExpired = prefs[Keys.NOTIFY_AUTH] ?: true,
            scheduleIntervalMinutes = prefs[Keys.SCHEDULE_MINUTES] ?: 60,
            wifiOnlyUpload = prefs[Keys.WIFI_ONLY] ?: true,
            quotaUnitsUsedToday = prefs[Keys.QUOTA_USED] ?: 0,
            youtubeOAuthClientId = prefs[Keys.YT_CLIENT_ID].orEmpty(),
            instagramAppId = prefs[Keys.IG_APP_ID].orEmpty(),
            oauthBackendBaseUrl = prefs[Keys.BACKEND_URL].orEmpty(),
            regionalFilterEnabled = prefs[Keys.REGIONAL_ENABLED] ?: false,
            regionalHintLabel = prefs[Keys.REGIONAL_LABEL] ?: "Global"
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.reelsFlowDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun updateNotificationPrefs(
        discovered: Boolean,
        analysis: Boolean,
        approval: Boolean,
        uploads: Boolean,
        authExpired: Boolean
    ) {
        context.reelsFlowDataStore.edit {
            it[Keys.NOTIFY_DISCOVERED] = discovered
            it[Keys.NOTIFY_ANALYSIS] = analysis
            it[Keys.NOTIFY_APPROVAL] = approval
            it[Keys.NOTIFY_UPLOADS] = uploads
            it[Keys.NOTIFY_AUTH] = authExpired
        }
    }

    suspend fun setScheduleConfig(minutes: Int, wifiOnly: Boolean) {
        context.reelsFlowDataStore.edit {
            it[Keys.SCHEDULE_MINUTES] = minutes.coerceAtLeast(15)
            it[Keys.WIFI_ONLY] = wifiOnly
        }
    }

    suspend fun addQuotaUsage(units: Int) {
        context.reelsFlowDataStore.edit {
            val current = it[Keys.QUOTA_USED] ?: 0
            it[Keys.QUOTA_USED] = (current + units).coerceAtLeast(0)
        }
    }

    suspend fun saveOAuthConfig(
        youtubeClientId: String,
        instagramAppId: String,
        backendBaseUrl: String
    ) {
        val sanitizedBackend = backendBaseUrl.trim().let { url ->
            if (url.isEmpty() || url.startsWith("https://")) url else ""
        }
        context.reelsFlowDataStore.edit {
            it[Keys.YT_CLIENT_ID] = youtubeClientId.trim()
            it[Keys.IG_APP_ID] = instagramAppId.trim()
            it[Keys.BACKEND_URL] = sanitizedBackend
        }
    }

    suspend fun setRegionalFilter(enabled: Boolean, label: String) {
        context.reelsFlowDataStore.edit {
            it[Keys.REGIONAL_ENABLED] = enabled
            it[Keys.REGIONAL_LABEL] = label.ifBlank { "Global" }
        }
    }
}
