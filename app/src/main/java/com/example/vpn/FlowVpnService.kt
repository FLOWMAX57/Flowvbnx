package com.example.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.TrafficStats as AndroidTrafficStats
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.Process
import androidx.core.app.NotificationCompat
import com.example.FlowVpnApp
import com.example.MainActivity
import com.example.R
import com.example.data.model.LogLevel
import com.example.data.model.TrafficStats
import com.example.data.model.TunnelProtocol
import com.example.data.model.TunnelState
import com.example.utils.ConfigValidator
import com.example.utils.NetworkAnalyzer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.Closeable
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicLong

class FlowVpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val transport = TunnelTransport()

    private var vpnInterface: ParcelFileDescriptor? = null
    private var upstreamResource: Closeable? = null
    private var activeDohEngine: DohTunnelEngine? = null
    private var tunnelJob: Job? = null
    private var relayJob: Job? = null
    private var statsJob: Job? = null
    private var activeProfileId: Long = -1L
    private var autoReconnectEnabled = true
    private var batterySaverEnabled = true
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    private val relayedTxBytes = AtomicLong(0L)
    private val relayedRxBytes = AtomicLong(0L)
    private val relayedQueries = AtomicLong(0L)
    private val lastRttMs = AtomicLong(-1L)

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISCONNECT -> {
                serviceScope.launch { stopTunnel(userInitiated = true) }
                return START_NOT_STICKY
            }
            ACTION_CONNECT -> {
                val profileId = intent.getLongExtra(EXTRA_PROFILE_ID, -1L)
                if (profileId > 0L) {
                    activeProfileId = profileId
                    startForegroundCompat(buildNotification(getString(R.string.status_connecting), ""))
                    tunnelJob?.cancel()
                    tunnelJob = serviceScope.launch { establishTunnel(profileId) }
                } else {
                    stopSelf()
                }
            }
        }
        return START_STICKY
    }

    private suspend fun establishTunnel(profileId: Long) {
        val app = applicationContext as FlowVpnApp
        val repo = app.container.repository
        val settings = app.container.settingsStore.settingsFlow.first()
        autoReconnectEnabled = settings.autoReconnect
        batterySaverEnabled = settings.batterySaverMode

        val profile = repo.getProfile(profileId)
        if (profile == null) {
            fail("Selected profile no longer exists", "PROFILE_MISSING")
            return
        }

        val protocol = TunnelProtocol.fromString(profile.protocol)
        val validation = ConfigValidator.validate(profile)
        if (!validation.isValid) {
            fail("Config validation failed: ${validation.errors.first()}", "VALIDATION_FAILED")
            return
        }

        if (!NetworkAnalyzer.isInternetAvailable(this)) {
            fail("No active network connection. Reconnect Wi-Fi/Data or use Offline Mode tools.", "OFFLINE")
            return
        }

        VpnRuntimeState.setState(
            TunnelState.Connecting(
                profileName = profile.name,
                protocol = protocol,
                stage = if (protocol == TunnelProtocol.DOH_TUNNEL) {
                    "Verifying encrypted DoH resolver (${profile.host})…"
                } else {
                    "Performing ${protocol.displayName} handshake…"
                }
            )
        )
        repo.log(LogLevel.INFO, "VPN", "Starting ${protocol.displayName} to ${profile.host}:${profile.port}")

        val handshake = transport.establish(profile, settings.connectionTimeoutSec, this)
        if (!handshake.success) {
            repo.updatePing(profile.id, null)
            fail(handshake.detail, handshake.errorCode ?: "HANDSHAKE_FAILED")
            return
        }

        upstreamResource = handshake.sessionResource
        activeDohEngine = handshake.sessionResource as? DohTunnelEngine
        relayedTxBytes.set(0L)
        relayedRxBytes.set(0L)
        relayedQueries.set(0L)
        lastRttMs.set(handshake.rttMs ?: -1L)

        handshake.rttMs?.let { repo.updatePing(profile.id, it) }
        repo.log(LogLevel.SUCCESS, protocol.shortCode, handshake.detail)

        VpnRuntimeState.setState(
            TunnelState.Connecting(
                profileName = profile.name,
                protocol = protocol,
                stage = "Configuring Android TUN interface…"
            )
        )

        val dnsPrimary = profile.dnsPrimary.trim().ifEmpty { settings.defaultDns }
        val tunnelIp = if (protocol == TunnelProtocol.WIREGUARD) {
            profile.wgAddress.substringBefore('/').ifBlank { "10.0.0.2" }
        } else {
            VIRTUAL_CLIENT_IP
        }

        val isDohMode = protocol == TunnelProtocol.DOH_TUNNEL && activeDohEngine != null

        val builder = Builder()
            .setSession("FLOW VPN X • ${profile.name}")
            .setMtu(profile.mtu.coerceIn(1280, 1500))
            .addAddress(tunnelIp, 32)
            .apply {
                if (isDohMode) {
                    // Route ONLY the virtual DNS server IP through TUN so all device DNS queries
                    // are genuinely intercepted and encrypted over HTTPS without breaking/blackholing
                    // normal TCP/UDP app traffic.
                    addDnsServer(VIRTUAL_DNS_IP)
                    addRoute(VIRTUAL_DNS_IP, 32)
                } else {
                    // Avoid blackholing device internet when only the control handshake is verified.
                    // Configure DNS server on TUN and route DNS traffic safely.
                    if (isValidIp(dnsPrimary)) {
                        addDnsServer(dnsPrimary)
                        addRoute(dnsPrimary, 32)
                    }
                    runCatching { addDisallowedApplication(packageName) }
                }
            }

        val established = try {
            builder.establish()
        } catch (e: Exception) {
            fail("TUN establish failed: ${e.message}", "TUN_ERROR")
            return
        }

        if (established == null) {
            fail("VPN permission revoked or blocked by system.", "PERMISSION_DENIED")
            return
        }

        vpnInterface = established
        val connectedAt = System.currentTimeMillis()
        VpnRuntimeState.setState(
            TunnelState.Connected(
                profileId = profile.id,
                profileName = profile.name,
                serverHost = profile.host,
                serverPort = profile.port,
                protocol = protocol,
                connectedAtMillis = connectedAt,
                tunnelAddress = tunnelIp,
                activeDns = if (isDohMode) "$VIRTUAL_DNS_IP → ${profile.host}" else dnsPrimary,
                note = handshake.detail,
                isDnsTunnel = isDohMode
            )
        )
        repo.log(
            LogLevel.SUCCESS,
            "TUN",
            if (isDohMode) {
                "Encrypted DNS tunnel active ($tunnelIp, virtual DNS $VIRTUAL_DNS_IP → https://${profile.host}${profile.wsPath})"
            } else {
                "TUN established ($tunnelIp, MTU ${profile.mtu}, DNS $dnsPrimary)"
            }
        )
        updateNotification(getString(R.string.status_connected), "${profile.name} • ${protocol.shortCode}")

        registerReconnectMonitor()
        startPacketRelayAndStats(established, connectedAt, handshake.rttMs, isDohMode)
    }

    private fun startPacketRelayAndStats(
        pfd: ParcelFileDescriptor,
        connectedAt: Long,
        initialPing: Long?,
        isDohMode: Boolean
    ) {
        relayJob?.cancel()
        statsJob?.cancel()

        val dohEngine = activeDohEngine
        val app = applicationContext as FlowVpnApp

        relayJob = serviceScope.launch {
            val input = FileInputStream(pfd.fileDescriptor)
            val output = FileOutputStream(pfd.fileDescriptor)
            val writeLock = Any()
            val packetBuffer = ByteArray(16384) // Lightweight 16 KB buffer for 4GB RAM devices

            try {
                while (isActive && vpnInterface != null) {
                    val length = input.read(packetBuffer)
                    if (length <= 0) {
                        if (length < 0) break
                        continue
                    }

                    if (isDohMode && dohEngine != null) {
                        val parsed = dohEngine.parseUdpDnsQuery(packetBuffer, length) ?: continue
                        val queryCopy = parsed
                        relayedTxBytes.addAndGet(length.toLong())

                        // Dispatch DoH exchange asynchronously so concurrent app DNS lookups stay fast.
                        serviceScope.launch {
                            val start = System.currentTimeMillis()
                            val dnsReply = runCatching {
                                dohEngine.exchangeDnsWire(queryCopy.dnsQuery)
                            }.getOrNull()
                            if (dnsReply != null && dnsReply.isNotEmpty() && vpnInterface != null) {
                                val rtt = System.currentTimeMillis() - start
                                lastRttMs.set(rtt)
                                val responsePacket = dohEngine.buildUdpDnsResponsePacket(queryCopy, dnsReply)
                                val wrote = runCatching {
                                    synchronized(writeLock) {
                                        output.write(responsePacket)
                                        output.flush()
                                    }
                                    true
                                }.getOrDefault(false)
                                if (wrote) {
                                    relayedRxBytes.addAndGet(responsePacket.size.toLong())
                                    val count = relayedQueries.incrementAndGet()
                                    if (count <= 5L || count % 25L == 0L) {
                                        val domain = DohTunnelEngine.extractQueryDomain(queryCopy.dnsQuery) ?: "DNS"
                                        app.container.repository.log(
                                            LogLevel.INFO,
                                            "DoH",
                                            "#$count $domain (${rtt} ms, ${dnsReply.size} B)"
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                // Stream closed cleanly when tunnel stops
            }
        }

        statsJob = serviceScope.launch {
            val uid = Process.myUid()
            val baseUidRx = AndroidTrafficStats.getUidRxBytes(uid).coerceAtLeast(0L)
            val baseUidTx = AndroidTrafficStats.getUidTxBytes(uid).coerceAtLeast(0L)
            var prevRx = 0L
            var prevTx = 0L
            var prevTime = System.currentTimeMillis()
            val intervalMs = if (batterySaverEnabled) 1500L else 1000L

            while (isActive && vpnInterface != null) {
                delay(intervalMs)
                val now = System.currentTimeMillis()
                val elapsedSec = ((now - prevTime).coerceAtLeast(1L)) / 1000.0

                val totalRx = if (isDohMode) {
                    relayedRxBytes.get()
                } else {
                    (AndroidTrafficStats.getUidRxBytes(uid) - baseUidRx).coerceAtLeast(0L)
                }
                val totalTx = if (isDohMode) {
                    relayedTxBytes.get()
                } else {
                    (AndroidTrafficStats.getUidTxBytes(uid) - baseUidTx).coerceAtLeast(0L)
                }

                val downRate = ((totalRx - prevRx) / elapsedSec).toLong().coerceAtLeast(0L)
                val upRate = ((totalTx - prevTx) / elapsedSec).toLong().coerceAtLeast(0L)
                val currentPing = lastRttMs.get().takeIf { it >= 0L } ?: initialPing

                VpnRuntimeState.updateTraffic(
                    TrafficStats(
                        downloadBytesPerSec = downRate,
                        uploadBytesPerSec = upRate,
                        totalDownloadBytes = totalRx,
                        totalUploadBytes = totalTx,
                        pingMs = currentPing,
                        sessionDurationSec = (now - connectedAt) / 1000L,
                        queriesRelayed = relayedQueries.get()
                    )
                )

                prevRx = totalRx
                prevTx = totalTx
                prevTime = now
            }
        }
    }

    private fun registerReconnectMonitor() {
        unregisterReconnectMonitor()
        if (!autoReconnectEnabled) return
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onLost(network: Network) {
                val app = applicationContext as FlowVpnApp
                serviceScope.launch {
                    app.container.repository.log(LogLevel.WARN, "NET", "Underlying network lost; monitoring for recovery.")
                }
            }

            override fun onAvailable(network: Network) {
                val state = VpnRuntimeState.tunnelState.value
                if (autoReconnectEnabled && activeProfileId > 0L && state is TunnelState.Error) {
                    tunnelJob?.cancel()
                    tunnelJob = serviceScope.launch { establishTunnel(activeProfileId) }
                }
            }
        }
        networkCallback = callback
        runCatching {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(request, callback)
        }
    }

    private fun unregisterReconnectMonitor() {
        val cb = networkCallback ?: return
        networkCallback = null
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        runCatching { cm.unregisterNetworkCallback(cb) }
    }

    private suspend fun fail(message: String, code: String) {
        val app = applicationContext as FlowVpnApp
        app.container.repository.log(LogLevel.ERROR, code, message)
        closeResources()
        VpnRuntimeState.setState(TunnelState.Error(message = message, code = code))
        VpnRuntimeState.resetTraffic()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private suspend fun stopTunnel(userInitiated: Boolean) {
        VpnRuntimeState.setState(TunnelState.Stopping)
        unregisterReconnectMonitor()
        tunnelJob?.cancel()
        relayJob?.cancel()
        statsJob?.cancel()
        closeResources()
        VpnRuntimeState.resetTraffic()
        VpnRuntimeState.setState(TunnelState.Disconnected)
        if (userInitiated) {
            val app = applicationContext as FlowVpnApp
            app.container.repository.log(LogLevel.INFO, "VPN", "Tunnel disconnected by user.")
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun closeResources() {
        runCatching { upstreamResource?.close() }
        upstreamResource = null
        activeDohEngine = null
        runCatching { vpnInterface?.close() }
        vpnInterface = null
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(title: String, subtitle: String) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.notify(NOTIFICATION_ID, buildNotification(title, subtitle))
    }

    private fun buildNotification(title: String, subtitle: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FlowVpnService::class.java).apply { action = ACTION_DISCONNECT },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(subtitle.ifBlank { getString(R.string.brand_wordmark) })
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.action_disconnect), stopIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun isValidIp(ip: String): Boolean {
        return ip.matches(Regex("^((25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\.){3}(25[0-5]|2[0-4]\\d|[01]?\\d\\d?)$"))
    }

    override fun onRevoke() {
        serviceScope.launch { stopTunnel(userInitiated = false) }
        super.onRevoke()
    }

    override fun onDestroy() {
        unregisterReconnectMonitor()
        tunnelJob?.cancel()
        relayJob?.cancel()
        statsJob?.cancel()
        closeResources()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_CONNECT = "com.example.vpn.ACTION_CONNECT"
        const val ACTION_DISCONNECT = "com.example.vpn.ACTION_DISCONNECT"
        const val EXTRA_PROFILE_ID = "extra_profile_id"
        private const val CHANNEL_ID = "flow_vpn_tunnel_channel"
        private const val NOTIFICATION_ID = 4091
        private const val VIRTUAL_CLIENT_IP = "10.8.0.2"
        private const val VIRTUAL_DNS_IP = "10.8.0.1"

        fun start(context: Context, profileId: Long) {
            val intent = Intent(context, FlowVpnService::class.java).apply {
                action = ACTION_CONNECT
                putExtra(EXTRA_PROFILE_ID, profileId)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, FlowVpnService::class.java).apply {
                action = ACTION_DISCONNECT
            }
            context.startService(intent)
        }
    }
}
