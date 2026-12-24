package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.flowDataStore: DataStore<Preferences> by preferencesDataStore(name = "flow_vpn_settings")

class SettingsDataStore(private val context: Context) {
    private object Keys {
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect")
        val CONNECTION_TIMEOUT = intPreferencesKey("connection_timeout_sec")
        val DEFAULT_DNS = stringPreferencesKey("default_dns")
        val SECONDARY_DNS = stringPreferencesKey("secondary_dns")
        val MTU = intPreferencesKey("mtu")
        val BATTERY_SAVER = booleanPreferencesKey("battery_saver_mode")
        val ROUTE_IPV6_SAFELY = booleanPreferencesKey("route_ipv6_safely")
        val LANGUAGE_TAG = stringPreferencesKey("language_tag")
        val ACTIVE_PROFILE_ID = longPreferencesKey("active_profile_id")
    }

    val settingsFlow: Flow<AppSettings> = context.flowDataStore.data.map { prefs ->
        AppSettings(
            autoReconnect = prefs[Keys.AUTO_RECONNECT] ?: true,
            connectionTimeoutSec = prefs[Keys.CONNECTION_TIMEOUT] ?: 15,
            defaultDns = prefs[Keys.DEFAULT_DNS] ?: "1.1.1.1",
            secondaryDns = prefs[Keys.SECONDARY_DNS] ?: "8.8.8.8",
            mtu = prefs[Keys.MTU] ?: 1400,
            batterySaverMode = prefs[Keys.BATTERY_SAVER] ?: true,
            routeIpv6Safely = prefs[Keys.ROUTE_IPV6_SAFELY] ?: true,
            languageTag = prefs[Keys.LANGUAGE_TAG] ?: if (java.util.Locale.getDefault().language == "ar") "ar" else "en",
            activeProfileId = prefs[Keys.ACTIVE_PROFILE_ID]?.takeIf { it > 0L }
        )
    }

    suspend fun setAutoReconnect(enabled: Boolean) {
        context.flowDataStore.edit { it[Keys.AUTO_RECONNECT] = enabled }
    }

    suspend fun setConnectionTimeout(seconds: Int) {
        context.flowDataStore.edit { it[Keys.CONNECTION_TIMEOUT] = seconds.coerceIn(5, 60) }
    }

    suspend fun setDns(primary: String, secondary: String) {
        context.flowDataStore.edit {
            it[Keys.DEFAULT_DNS] = primary.trim().ifEmpty { "1.1.1.1" }
            it[Keys.SECONDARY_DNS] = secondary.trim().ifEmpty { "8.8.8.8" }
        }
    }

    suspend fun setMtu(mtu: Int) {
        context.flowDataStore.edit { it[Keys.MTU] = mtu.coerceIn(1280, 1500) }
    }

    suspend fun setBatterySaver(enabled: Boolean) {
        context.flowDataStore.edit { it[Keys.BATTERY_SAVER] = enabled }
    }

    suspend fun setRouteIpv6Safely(enabled: Boolean) {
        context.flowDataStore.edit { it[Keys.ROUTE_IPV6_SAFELY] = enabled }
    }

    suspend fun setLanguageTag(tag: String) {
        context.flowDataStore.edit { it[Keys.LANGUAGE_TAG] = tag }
    }

    suspend fun setActiveProfileId(id: Long?) {
        context.flowDataStore.edit {
            if (id == null || id <= 0L) it.remove(Keys.ACTIVE_PROFILE_ID)
            else it[Keys.ACTIVE_PROFILE_ID] = id
        }
    }
}
