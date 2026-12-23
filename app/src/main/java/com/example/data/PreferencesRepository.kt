package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "pingx_prefs")

enum class ThemeMode {
    DARK, LIGHT, SYSTEM
}

enum class RoutingMode(val label: String, val description: String) {
    FULL_TUNNEL("Full Tunnel", "Routes all device traffic through WireGuard (with any exclusions in .conf)"),
    CODM_ONLY("CODM Split-Tunnel", "Routes only the selected game package through WireGuard")
}

enum class DnsPreset(val label: String, val servers: String) {
    CONFIG("Keep .conf DNS", ""),
    CLOUDFLARE("Cloudflare", "1.1.1.1, 1.0.0.1"),
    GOOGLE("Google DNS", "8.8.8.8, 8.8.4.4"),
    QUAD9("Quad9", "9.9.9.9, 149.112.112.112"),
    CUSTOM("Custom", "")
}

data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val lastActiveTunnelId: Long? = null,
    val redactKeysInUi: Boolean = true,
    val autoResumeAlwaysOn: Boolean = true,
    val defaultDns: String = "1.1.1.1, 1.0.0.1",
    val defaultMtu: Int = 1420,
    val selectedGamePackage: String = "com.activision.callofduty.shooter",
    val routingMode: RoutingMode = RoutingMode.FULL_TUNNEL,
    val dnsPreset: DnsPreset = DnsPreset.CONFIG,
    val customDnsOverride: String = "",
    val probeHost: String = "",
    val probePort: Int = 443,
    val speedTestSizeMb: Int = 5,
    val stabilityNotificationEnabled: Boolean = true
) {
    val effectiveSessionDnsOverride: String?
        get() = when (dnsPreset) {
            DnsPreset.CONFIG -> null
            DnsPreset.CLOUDFLARE -> DnsPreset.CLOUDFLARE.servers
            DnsPreset.GOOGLE -> DnsPreset.GOOGLE.servers
            DnsPreset.QUAD9 -> DnsPreset.QUAD9.servers
            DnsPreset.CUSTOM -> customDnsOverride.trim().takeIf { it.isNotEmpty() }
        }
}

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val LAST_ACTIVE_TUNNEL_ID = longPreferencesKey("last_active_tunnel_id")
        val REDACT_KEYS = booleanPreferencesKey("redact_keys")
        val AUTO_RESUME_ALWAYS_ON = booleanPreferencesKey("auto_resume_always_on")
        val DEFAULT_DNS = stringPreferencesKey("default_dns")
        val DEFAULT_MTU = intPreferencesKey("default_mtu")
        val SELECTED_GAME_PKG = stringPreferencesKey("selected_game_pkg")
        val ROUTING_MODE = stringPreferencesKey("routing_mode")
        val DNS_PRESET = stringPreferencesKey("dns_preset")
        val CUSTOM_DNS_OVERRIDE = stringPreferencesKey("custom_dns_override")
        val PROBE_HOST = stringPreferencesKey("probe_host")
        val PROBE_PORT = intPreferencesKey("probe_port")
        val SPEED_TEST_MB = intPreferencesKey("speed_test_mb")
        val STABILITY_NOTIF = booleanPreferencesKey("stability_notif")
    }

    val preferences: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        val theme = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
            ?: ThemeMode.DARK
        val routing = prefs[Keys.ROUTING_MODE]?.let { runCatching { RoutingMode.valueOf(it) }.getOrNull() }
            ?: RoutingMode.FULL_TUNNEL
        val dnsPreset = prefs[Keys.DNS_PRESET]?.let { runCatching { DnsPreset.valueOf(it) }.getOrNull() }
            ?: DnsPreset.CONFIG

        UserPreferences(
            themeMode = theme,
            lastActiveTunnelId = prefs[Keys.LAST_ACTIVE_TUNNEL_ID]?.takeIf { it > 0L },
            redactKeysInUi = prefs[Keys.REDACT_KEYS] ?: true,
            autoResumeAlwaysOn = prefs[Keys.AUTO_RESUME_ALWAYS_ON] ?: true,
            defaultDns = prefs[Keys.DEFAULT_DNS] ?: "1.1.1.1, 1.0.0.1",
            defaultMtu = prefs[Keys.DEFAULT_MTU] ?: 1420,
            selectedGamePackage = prefs[Keys.SELECTED_GAME_PKG] ?: "com.activision.callofduty.shooter",
            routingMode = routing,
            dnsPreset = dnsPreset,
            customDnsOverride = prefs[Keys.CUSTOM_DNS_OVERRIDE] ?: "",
            probeHost = prefs[Keys.PROBE_HOST] ?: "",
            probePort = prefs[Keys.PROBE_PORT] ?: 443,
            speedTestSizeMb = prefs[Keys.SPEED_TEST_MB] ?: 5,
            stabilityNotificationEnabled = prefs[Keys.STABILITY_NOTIF] ?: true
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setLastActiveTunnelId(id: Long?) {
        context.dataStore.edit {
            if (id != null && id > 0L) it[Keys.LAST_ACTIVE_TUNNEL_ID] = id
            else it.remove(Keys.LAST_ACTIVE_TUNNEL_ID)
        }
    }

    suspend fun setRedactKeysInUi(redact: Boolean) {
        context.dataStore.edit { it[Keys.REDACT_KEYS] = redact }
    }

    suspend fun setAutoResumeAlwaysOn(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_RESUME_ALWAYS_ON] = enabled }
    }

    suspend fun setDefaultDns(dns: String) {
        context.dataStore.edit { it[Keys.DEFAULT_DNS] = dns.trim() }
    }

    suspend fun setDefaultMtu(mtu: Int) {
        context.dataStore.edit { it[Keys.DEFAULT_MTU] = mtu.coerceIn(1280, 1500) }
    }

    suspend fun setSelectedGamePackage(packageName: String) {
        context.dataStore.edit { it[Keys.SELECTED_GAME_PKG] = packageName.trim() }
    }

    suspend fun setRoutingMode(mode: RoutingMode) {
        context.dataStore.edit { it[Keys.ROUTING_MODE] = mode.name }
    }

    suspend fun setDnsPreset(preset: DnsPreset) {
        context.dataStore.edit { it[Keys.DNS_PRESET] = preset.name }
    }

    suspend fun setCustomDnsOverride(dns: String) {
        context.dataStore.edit { it[Keys.CUSTOM_DNS_OVERRIDE] = dns.trim() }
    }

    suspend fun setProbeTarget(host: String, port: Int) {
        context.dataStore.edit {
            it[Keys.PROBE_HOST] = host.trim()
            it[Keys.PROBE_PORT] = port.coerceIn(1, 65535)
        }
    }

    suspend fun setSpeedTestSizeMb(mb: Int) {
        context.dataStore.edit { it[Keys.SPEED_TEST_MB] = mb.coerceIn(1, 10) }
    }

    suspend fun setStabilityNotificationEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.STABILITY_NOTIF] = enabled }
    }
}
