package com.example.data.model

sealed class TunnelState {
    data object Disconnected : TunnelState()
    data class Connecting(
        val profileName: String,
        val protocol: TunnelProtocol,
        val stage: String
    ) : TunnelState()
    data class Connected(
        val profileId: Long,
        val profileName: String,
        val serverHost: String,
        val serverPort: Int,
        val protocol: TunnelProtocol,
        val connectedAtMillis: Long,
        val tunnelAddress: String,
        val activeDns: String,
        val note: String = "",
        val isDnsTunnel: Boolean = false
    ) : TunnelState()
    data class Error(
        val message: String,
        val code: String = "TUNNEL_ERROR",
        val timestampMillis: Long = System.currentTimeMillis()
    ) : TunnelState()
    data object Stopping : TunnelState()
}

data class TrafficStats(
    val downloadBytesPerSec: Long = 0L,
    val uploadBytesPerSec: Long = 0L,
    val totalDownloadBytes: Long = 0L,
    val totalUploadBytes: Long = 0L,
    val pingMs: Long? = null,
    val sessionDurationSec: Long = 0L,
    val queriesRelayed: Long = 0L
)

data class NetworkSnapshot(
    val isOnline: Boolean = false,
    val transportType: String = "None",
    val isValidated: Boolean = false,
    val isMetered: Boolean = false,
    val localIp: String = "—",
    val gatewayIp: String = "—",
    val dnsServers: List<String> = emptyList(),
    val interfaceName: String = "—",
    val subnetPrefix: String? = null,
    val mtu: Int? = null,
    val linkSpeedMbps: Int? = null,
    val lastCheckedMillis: Long = System.currentTimeMillis()
)

data class DiagnosticCheck(
    val title: String,
    val target: String,
    val passed: Boolean,
    val latencyMs: Long? = null,
    val detail: String
)

data class LanDevice(
    val ipAddress: String,
    val hostname: String,
    val reachabilityMs: Long,
    val openPorts: List<Int>,
    val serviceHints: List<String>,
    val riskSummary: String
)

data class ValidationResult(
    val isValid: Boolean,
    val errors: List<String> = emptyList(),
    val warnings: List<String> = emptyList()
)

data class ConfigImportOutcome(
    val format: ConfigFormat,
    val success: Boolean,
    val profile: com.example.data.local.VpnProfileEntity? = null,
    val message: String,
    val requiresManualCompletion: Boolean = false,
    val rawMetadata: Map<String, String> = emptyMap()
)

data class AppSettings(
    val autoReconnect: Boolean = true,
    val connectionTimeoutSec: Int = 15,
    val defaultDns: String = "1.1.1.1",
    val secondaryDns: String = "8.8.8.8",
    val mtu: Int = 1400,
    val batterySaverMode: Boolean = true,
    val routeIpv6Safely: Boolean = true,
    val languageTag: String = "en",
    val activeProfileId: Long? = null
)
