package com.example.utils

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import com.example.data.local.VpnProfileEntity
import com.example.data.model.DiagnosticCheck
import com.example.data.model.LanDevice
import com.example.data.model.NetworkSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

object NetworkAnalyzer {

    fun isInternetAvailable(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun inspectNetwork(context: Context): NetworkSnapshot {
        val cm = context.getSystemService(ConnectivityManager::class.java)
            ?: return NetworkSnapshot()
        val network = cm.activeNetwork ?: return NetworkSnapshot()
        val caps = cm.getNetworkCapabilities(network) ?: return NetworkSnapshot()
        val props = cm.getLinkProperties(network)

        val transport = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> "Other"
        }

        val localIpv4 = props?.linkAddresses
            ?.mapNotNull { it.address as? Inet4Address }
            ?.firstOrNull { !it.isLoopbackAddress }
            ?.hostAddress

        val gateway = props?.routes
            ?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
            ?.gateway?.hostAddress ?: "—"

        val dnsServers = props?.dnsServers?.mapNotNull { it.hostAddress }.orEmpty()
        val subnetPrefix = localIpv4?.let { ip ->
            val parts = ip.split('.')
            if (parts.size == 4) "${parts[0]}.${parts[1]}.${parts[2]}" else null
        }

        val mtu = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            props?.mtu?.takeIf { it > 0 }
        } else null

        val downKbps = caps.linkDownstreamBandwidthKbps.takeIf { it > 0 }

        return NetworkSnapshot(
            isOnline = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
            transportType = transport,
            isValidated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
            isMetered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
            localIp = localIpv4 ?: "—",
            gatewayIp = gateway,
            dnsServers = dnsServers,
            interfaceName = props?.interfaceName ?: "—",
            subnetPrefix = subnetPrefix,
            mtu = mtu,
            linkSpeedMbps = downKbps?.let { it / 1000 },
            lastCheckedMillis = System.currentTimeMillis()
        )
    }

    suspend fun measureTcpPing(host: String, port: Int, timeoutMs: Int = 3000): Long? =
        withContext(Dispatchers.IO) {
            val socket = Socket()
            val start = System.currentTimeMillis()
            try {
                socket.connect(InetSocketAddress(host.trim(), port), timeoutMs)
                System.currentTimeMillis() - start
            } catch (_: Exception) {
                null
            } finally {
                runCatching { socket.close() }
            }
        }

    suspend fun runDiagnosticSuite(
        context: Context,
        activeProfile: VpnProfileEntity?
    ): List<DiagnosticCheck> = withContext(Dispatchers.IO) {
        val snapshot = inspectNetwork(context)
        val checks = mutableListOf<DiagnosticCheck>()

        checks.add(
            DiagnosticCheck(
                title = "Network Interface",
                target = snapshot.interfaceName,
                passed = snapshot.isOnline,
                detail = if (snapshot.isOnline) {
                    "${snapshot.transportType} active (local ${snapshot.localIp}, metered=${snapshot.isMetered})"
                } else {
                    "No active internet-capable network detected."
                }
            )
        )

        val dnsTarget = snapshot.dnsServers.firstOrNull() ?: "1.1.1.1"
        val dnsStart = System.currentTimeMillis()
        val dnsResolved = try {
            InetAddress.getByName("connectivitycheck.gstatic.com").hostAddress
        } catch (_: Exception) {
            null
        }
        val dnsMs = System.currentTimeMillis() - dnsStart
        checks.add(
            DiagnosticCheck(
                title = "DNS Resolution",
                target = dnsTarget,
                passed = dnsResolved != null,
                latencyMs = if (dnsResolved != null) dnsMs else null,
                detail = if (dnsResolved != null) {
                    "Resolved via system DNS (${snapshot.dnsServers.joinToString().ifEmpty { "default" }}) -> $dnsResolved"
                } else {
                    "DNS lookup failed. Check connection or custom DNS settings."
                }
            )
        )

        if (snapshot.gatewayIp != "—") {
            val gwPing = measureTcpPing(snapshot.gatewayIp, 80, 1500)
                ?: measureTcpPing(snapshot.gatewayIp, 53, 1500)
            checks.add(
                DiagnosticCheck(
                    title = "Local Gateway",
                    target = snapshot.gatewayIp,
                    passed = gwPing != null,
                    latencyMs = gwPing,
                    detail = if (gwPing != null) {
                        "Gateway responsive over TCP."
                    } else {
                        "Gateway did not accept TCP probe on 53/80 (ICMP/filtered is normal)."
                    }
                )
            )
        }

        val cfPing = measureTcpPing("1.1.1.1", 443, 2500)
        checks.add(
            DiagnosticCheck(
                title = "Public HTTPS Reachability",
                target = "1.1.1.1:443",
                passed = cfPing != null,
                latencyMs = cfPing,
                detail = if (cfPing != null) {
                    "Outbound TCP/443 reachable."
                } else {
                    "Unable to reach 1.1.1.1:443 — device may be offline or restricted."
                }
            )
        )

        if (activeProfile != null && activeProfile.host.isNotBlank()) {
            val profilePing = measureTcpPing(activeProfile.host, activeProfile.port, 3500)
            checks.add(
                DiagnosticCheck(
                    title = "Active Profile Server",
                    target = "${activeProfile.host}:${activeProfile.port}",
                    passed = profilePing != null,
                    latencyMs = profilePing,
                    detail = if (profilePing != null) {
                        "${activeProfile.protocol} server accepted TCP connection."
                    } else {
                        "Server unreachable or timed out on port ${activeProfile.port}."
                    }
                )
            )
        }

        checks
    }

    /**
     * Lightweight defensive local-subnet check for authorized Wi-Fi networks only.
     * Uses bounded concurrency (12 permits) to stay gentle on 4GB RAM devices.
     */
    suspend fun scanAuthorizedLan(
        context: Context,
        onProgress: (Float) -> Unit
    ): List<LanDevice> = withContext(Dispatchers.IO) {
        val snapshot = inspectNetwork(context)
        val prefix = snapshot.subnetPrefix ?: return@withContext emptyList()
        val semaphore = Semaphore(12)
        val commonPorts = listOf(22 to "SSH", 53 to "DNS", 80 to "HTTP", 443 to "HTTPS", 8080 to "HTTP-Alt")
        val hosts = (1..254).toList()
        var completed = 0
        val lock = Any()

        coroutineScope {
            hosts.map { lastOctet ->
                async {
                    semaphore.withPermit {
                        val ip = "$prefix.$lastOctet"
                        val result = probeHost(ip, commonPorts, isGateway = ip == snapshot.gatewayIp)
                        synchronized(lock) {
                            completed++
                            onProgress(completed.toFloat() / hosts.size)
                        }
                        result
                    }
                }
            }.awaitAll().filterNotNull().sortedBy {
                it.ipAddress.substringAfterLast('.').toIntOrNull() ?: 999
            }
        }
    }

    private fun probeHost(
        ip: String,
        commonPorts: List<Pair<Int, String>>,
        isGateway: Boolean
    ): LanDevice? {
        val start = System.currentTimeMillis()
        val reachable = try {
            InetAddress.getByName(ip).isReachable(300)
        } catch (_: Exception) {
            false
        }

        val openPorts = mutableListOf<Int>()
        val hints = mutableListOf<String>()
        for ((port, label) in commonPorts) {
            val s = Socket()
            try {
                s.connect(InetSocketAddress(ip, port), 180)
                openPorts.add(port)
                hints.add("$port/$label")
            } catch (_: Exception) {
                // Closed or filtered
            } finally {
                runCatching { s.close() }
            }
        }

        if (!reachable && openPorts.isEmpty()) return null

        val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        val hostName = when {
            isGateway -> "Router / Gateway"
            else -> runCatching {
                val h = InetAddress.getByName(ip).canonicalHostName
                if (h == ip) "LAN Device" else h
            }.getOrDefault("LAN Device")
        }

        val riskSummary = when {
            22 in openPorts -> "SSH exposed — review CVE-2024-6387 & CVE-2023-48795"
            53 in openPorts && isGateway -> "DNS service — keep firmware patched (CVE-2020-25681)"
            80 in openPorts && 443 !in openPorts -> "Unencrypted HTTP admin port exposed"
            openPorts.isEmpty() -> "Host online (no common admin ports open)"
            else -> "Verify TLS/service patch levels in Offline CVE tab"
        }

        return LanDevice(
            ipAddress = ip,
            hostname = hostName,
            reachabilityMs = elapsed,
            openPorts = openPorts,
            serviceHints = hints,
            riskSummary = riskSummary
        )
    }
}
