package com.lume.tracker.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.lumeDataStore by preferencesDataStore(name = "lume_prefs")

data class LumeSettings(
    val userName: String = "",
    val appAlertsEnabled: Boolean = true,
    val darkGlass: Boolean = true,
    val glassBlurDp: Float = 20f,
    val glassAlpha: Float = 0.62f,
    val currency: String = "₹",
    val excludeTransfers: Boolean = true,
    val dedupEnabled: Boolean = true,
    val cooldownEnabled: Boolean = true,
    val appLockEnabled: Boolean = false
)

class LumePrefs(private val context: Context) {
    private object Keys {
        val USER_NAME = stringPreferencesKey("user_name")
        val APP_ALERTS = booleanPreferencesKey("app_alerts")
        val DARK_GLASS = booleanPreferencesKey("dark_glass")
        val GLASS_BLUR = floatPreferencesKey("glass_blur")
        val GLASS_ALPHA = floatPreferencesKey("glass_alpha")
        val CURRENCY = stringPreferencesKey("currency")
        val EXCLUDE_TRANSFERS = booleanPreferencesKey("exclude_transfers")
        val DEDUP_ENABLED = booleanPreferencesKey("dedup_enabled")
        val COOLDOWN_ENABLED = booleanPreferencesKey("cooldown_enabled")
        val APP_LOCK = booleanPreferencesKey("app_lock")
    }

    val settings: Flow<LumeSettings> = context.lumeDataStore.data.map { p ->
        LumeSettings(
            userName = p[Keys.USER_NAME] ?: "",
            appAlertsEnabled = p[Keys.APP_ALERTS] ?: true,
            darkGlass = p[Keys.DARK_GLASS] ?: true,
            glassBlurDp = p[Keys.GLASS_BLUR] ?: 20f,
            glassAlpha = p[Keys.GLASS_ALPHA] ?: 0.62f,
            currency = p[Keys.CURRENCY] ?: "₹",
            excludeTransfers = p[Keys.EXCLUDE_TRANSFERS] ?: true,
            dedupEnabled = p[Keys.DEDUP_ENABLED] ?: true,
            cooldownEnabled = p[Keys.COOLDOWN_ENABLED] ?: true,
            appLockEnabled = p[Keys.APP_LOCK] ?: false
        )
    }

    suspend fun current(): LumeSettings = settings.first()

    suspend fun setUserName(v: String) = context.lumeDataStore.edit { it[Keys.USER_NAME] = v.trim() }
    suspend fun setAppAlertsEnabled(v: Boolean) = context.lumeDataStore.edit { it[Keys.APP_ALERTS] = v }

    suspend fun setDarkGlass(v: Boolean) = context.lumeDataStore.edit { it[Keys.DARK_GLASS] = v }
    suspend fun setGlassBlur(v: Float) = context.lumeDataStore.edit { it[Keys.GLASS_BLUR] = v }
    suspend fun setGlassAlpha(v: Float) = context.lumeDataStore.edit { it[Keys.GLASS_ALPHA] = v }
    suspend fun setCurrency(v: String) = context.lumeDataStore.edit { it[Keys.CURRENCY] = v }
    suspend fun setExcludeTransfers(v: Boolean) = context.lumeDataStore.edit { it[Keys.EXCLUDE_TRANSFERS] = v }
    suspend fun setDedupEnabled(v: Boolean) = context.lumeDataStore.edit { it[Keys.DEDUP_ENABLED] = v }
    suspend fun setCooldownEnabled(v: Boolean) = context.lumeDataStore.edit { it[Keys.COOLDOWN_ENABLED] = v }
    suspend fun setAppLockEnabled(v: Boolean) = context.lumeDataStore.edit { it[Keys.APP_LOCK] = v }
}
