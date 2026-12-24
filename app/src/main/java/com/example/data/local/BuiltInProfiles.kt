package com.example.data.local

import com.example.data.model.TunnelProtocol

object BuiltInProfiles {
    val entries: List<VpnProfileEntity> = listOf(
        VpnProfileEntity(
            name = "Cloudflare 1.1.1.1",
            protocol = TunnelProtocol.DOH_TUNNEL.name,
            host = "cloudflare-dns.com",
            port = 443,
            sniHost = "cloudflare-dns.com",
            wsPath = "/dns-query",
            dnsPrimary = "1.1.1.1",
            dnsSecondary = "1.0.0.1",
            mtu = 1400,
            useTls = true,
            sourceFormat = "BUILT-IN",
            notes = "Ready to connect immediately. Routes & encrypts device DNS over HTTPS (RFC 8484) via Cloudflare."
        ),
        VpnProfileEntity(
            name = "Google Secure DNS",
            protocol = TunnelProtocol.DOH_TUNNEL.name,
            host = "dns.google",
            port = 443,
            sniHost = "dns.google",
            wsPath = "/dns-query",
            dnsPrimary = "8.8.8.8",
            dnsSecondary = "8.8.4.4",
            mtu = 1400,
            useTls = true,
            sourceFormat = "BUILT-IN",
            notes = "Ready to connect immediately. Encrypts device DNS queries via Google Public DNS-over-HTTPS."
        ),
        VpnProfileEntity(
            name = "Quad9 Malware Shield",
            protocol = TunnelProtocol.DOH_TUNNEL.name,
            host = "dns.quad9.net",
            port = 443,
            sniHost = "dns.quad9.net",
            wsPath = "/dns-query",
            dnsPrimary = "9.9.9.9",
            dnsSecondary = "149.112.112.112",
            mtu = 1400,
            useTls = true,
            sourceFormat = "BUILT-IN",
            notes = "Ready to connect immediately. Encrypted DoH resolver blocking known malicious domains."
        ),
        VpnProfileEntity(
            name = "AdGuard DNS Filter",
            protocol = TunnelProtocol.DOH_TUNNEL.name,
            host = "dns.adguard-dns.com",
            port = 443,
            sniHost = "dns.adguard-dns.com",
            wsPath = "/dns-query",
            dnsPrimary = "94.140.14.14",
            dnsSecondary = "94.140.15.15",
            mtu = 1400,
            useTls = true,
            sourceFormat = "BUILT-IN",
            notes = "Ready to connect immediately. Encrypted DoH resolver with ad & tracker domain filtering."
        )
    )

    /**
     * Hardcoded bootstrap IPv4 addresses prevent DNS resolution deadlocks
     * when the Android VpnService sets the virtual DNS server (10.8.0.1).
     */
    fun bootstrapIpsFor(host: String, fallbackPrimary: String, fallbackSecondary: String): List<String> {
        val known = when (host.lowercase().trim()) {
            "cloudflare-dns.com", "one.one.one.one" -> listOf("1.1.1.1", "1.0.0.1")
            "dns.google" -> listOf("8.8.8.8", "8.8.4.4")
            "dns.quad9.net" -> listOf("9.9.9.9", "149.112.112.112")
            "dns.adguard-dns.com", "dns.adguard.com" -> listOf("94.140.14.14", "94.140.15.15")
            else -> emptyList()
        }
        return (known + listOf(fallbackPrimary, fallbackSecondary))
            .map { it.trim() }
            .filter { it.matches(Regex("^((25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\.){3}(25[0-5]|2[0-4]\\d|[01]?\\d\\d?)$")) }
            .distinct()
    }
}
