package com.example.utils

import android.util.Base64
import com.example.data.local.VpnProfileEntity
import com.example.data.model.TunnelProtocol
import com.example.data.model.ValidationResult

object ConfigValidator {
    private val ipv4Regex = Regex("^((25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\.){3}(25[0-5]|2[0-4]\\d|[01]?\\d\\d?)$")
    private val hostRegex = Regex("^[a-zA-Z0-9.-]+$")

    fun validate(profile: VpnProfileEntity): ValidationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val protocol = TunnelProtocol.fromString(profile.protocol)

        if (profile.name.isBlank()) {
            errors.add("Profile name is required.")
        }

        val host = profile.host.trim()
        if (host.isEmpty()) {
            errors.add("Server host or IP address is required.")
        } else if (!hostRegex.matches(host) && !host.contains(':')) {
            errors.add("Server host contains invalid characters.")
        }

        if (profile.port !in 1..65535) {
            errors.add("Port must be between 1 and 65535.")
        }

        if (profile.mtu !in 1280..1500) {
            errors.add("MTU must be between 1280 and 1500.")
        }

        if (profile.dnsPrimary.isNotBlank() && !isValidIpv4(profile.dnsPrimary.trim())) {
            errors.add("Primary DNS must be a valid IPv4 address.")
        }

        if (profile.dnsSecondary.isNotBlank() && !isValidIpv4(profile.dnsSecondary.trim())) {
            errors.add("Secondary DNS must be a valid IPv4 address.")
        }

        when (protocol) {
            TunnelProtocol.DOH_TUNNEL -> {
                if (profile.wsPath.isNotBlank() && !profile.wsPath.startsWith("/")) {
                    warnings.add("DoH path should start with '/' (e.g. /dns-query).")
                }
            }
            TunnelProtocol.WIREGUARD -> {
                if (!isValidWgKey(profile.wgPrivateKey)) {
                    errors.add("WireGuard PrivateKey must be a valid 32-byte Base64 key.")
                }
                if (!isValidWgKey(profile.wgPeerPublicKey)) {
                    errors.add("WireGuard Peer PublicKey must be a valid 32-byte Base64 key.")
                }
                if (!profile.wgAddress.contains('/')) {
                    warnings.add("WireGuard Address should include a CIDR mask (e.g. 10.0.0.2/32).")
                }
            }
            TunnelProtocol.WEBSOCKET -> {
                if (profile.wsPath.isNotBlank() && !profile.wsPath.startsWith("/")) {
                    warnings.add("WebSocket path should start with '/'.")
                }
            }
            TunnelProtocol.SSH -> {
                if (profile.username.isBlank()) {
                    warnings.add("No SSH username set; server may reject login.")
                }
            }
            TunnelProtocol.SSL_TLS -> {
                if (profile.sniHost.isBlank()) {
                    warnings.add("SNI host is blank; defaulting to server hostname.")
                }
            }
            TunnelProtocol.SOCKS5, TunnelProtocol.HTTP_CONNECT -> {
                if (profile.username.isBlank() && profile.passwordOrKey.isNotBlank()) {
                    warnings.add("Password provided without username.")
                }
            }
        }

        if (profile.isTemplate) {
            warnings.add("This profile is marked as a template. Replace placeholder host/credentials before connecting.")
        }

        return ValidationResult(
            isValid = errors.isEmpty(),
            errors = errors,
            warnings = warnings
        )
    }

    fun isValidIpv4(ip: String): Boolean = ipv4Regex.matches(ip)

    fun isValidWgKey(key: String): Boolean {
        val trimmed = key.trim()
        if (trimmed.isEmpty()) return false
        return try {
            Base64.decode(trimmed, Base64.DEFAULT).size == 32
        } catch (_: IllegalArgumentException) {
            false
        }
    }
}
