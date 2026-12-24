package com.example.data.model

enum class TunnelProtocol(
    val displayName: String,
    val defaultPort: Int,
    val shortCode: String,
    val supportsTls: Boolean
) {
    DOH_TUNNEL("DNS-over-HTTPS", 443, "DoH", true),
    SSH("SSH Tunnel", 22, "SSH", false),
    SSL_TLS("SSL / TLS", 443, "TLS", true),
    WEBSOCKET("WebSocket", 443, "WS", true),
    SOCKS5("SOCKS5 Proxy", 1080, "S5", false),
    HTTP_CONNECT("HTTP CONNECT", 8080, "HTTP", false),
    WIREGUARD("WireGuard", 51820, "WG", false);

    companion object {
        fun fromString(value: String?): TunnelProtocol {
            val normalized = value?.trim()?.uppercase() ?: return DOH_TUNNEL
            return when {
                normalized.contains("DOH") || normalized.contains("HTTPS_DNS") -> DOH_TUNNEL
                normalized.contains("WIRE") || normalized == "WG" -> WIREGUARD
                normalized.contains("SOCKS") || normalized == "S5" -> SOCKS5
                normalized.contains("WS") || normalized.contains("WEBSOCKET") -> WEBSOCKET
                normalized.contains("SSL") || normalized.contains("TLS") -> SSL_TLS
                normalized.contains("SSH") -> SSH
                else -> HTTP_CONNECT
            }
        }
    }
}

enum class ConfigFormat(val extension: String, val displayName: String, val isProprietary: Boolean) {
    JSON("json", "Flow VPN JSON", false),
    WIREGUARD_CONF("conf", "WireGuard (.conf)", false),
    EHI("ehi", "HTTP Injector (.ehi)", true),
    HAT("hat", "HA Tunnel (.hat)", true),
    HC("hc", "HTTP Custom (.hc)", true),
    UNKNOWN("txt", "Custom Text", true);

    companion object {
        fun fromFilename(name: String?): ConfigFormat {
            val ext = name?.substringAfterLast('.', "")?.lowercase().orEmpty()
            return entries.firstOrNull { it.extension == ext } ?: UNKNOWN
        }
    }
}

enum class LogLevel(val tag: String) {
    INFO("INFO"),
    SUCCESS("OK"),
    WARN("WARN"),
    ERROR("ERR"),
    DEBUG("DBG")
}
