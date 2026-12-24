package com.example.vpn

import android.net.VpnService
import android.util.Base64
import com.example.data.local.VpnProfileEntity
import com.example.data.model.TunnelProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.BufferedReader
import java.io.Closeable
import java.io.InputStreamReader
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.net.SocketFactory
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLParameters
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

data class HandshakeResult(
    val success: Boolean,
    val protocol: TunnelProtocol,
    val rttMs: Long? = null,
    val detail: String,
    val errorCode: String? = null,
    val sessionResource: Closeable? = null
)

class TunnelTransport {

    suspend fun establish(
        profile: VpnProfileEntity,
        timeoutSec: Int,
        vpnService: VpnService?
    ): HandshakeResult = withContext(Dispatchers.IO) {
        val protocol = TunnelProtocol.fromString(profile.protocol)
        val timeoutMs = timeoutSec.coerceIn(5, 60) * 1000
        try {
            when (protocol) {
                TunnelProtocol.DOH_TUNNEL -> verifyDohTunnel(profile, timeoutSec, vpnService)
                TunnelProtocol.SSH -> verifySshServer(profile, timeoutMs, vpnService)
                TunnelProtocol.SSL_TLS -> verifyTlsEndpoint(profile, timeoutMs, vpnService)
                TunnelProtocol.WEBSOCKET -> verifyWebSocket(profile, timeoutMs, vpnService)
                TunnelProtocol.SOCKS5 -> verifySocks5(profile, timeoutMs, vpnService)
                TunnelProtocol.HTTP_CONNECT -> verifyHttpConnect(profile, timeoutMs, vpnService)
                TunnelProtocol.WIREGUARD -> verifyWireGuard(profile, timeoutMs, vpnService)
            }
        } catch (e: Exception) {
            HandshakeResult(
                success = false,
                protocol = protocol,
                detail = e.message ?: "Connection failed (${e.javaClass.simpleName})",
                errorCode = "HANDSHAKE_ERROR"
            )
        }
    }

    private suspend fun verifyDohTunnel(
        profile: VpnProfileEntity,
        timeoutSec: Int,
        vpnService: VpnService?
    ): HandshakeResult {
        val engine = DohTunnelEngine.fromProfile(profile, timeoutSec, vpnService)
        val probe = engine.probe("example.com")
        return if (probe.success) {
            HandshakeResult(
                success = true,
                protocol = TunnelProtocol.DOH_TUNNEL,
                rttMs = probe.rttMs,
                detail = "DoH encrypted DNS active (${probe.resolvedSummary})",
                sessionResource = engine
            )
        } else {
            engine.close()
            HandshakeResult(
                success = false,
                protocol = TunnelProtocol.DOH_TUNNEL,
                rttMs = probe.rttMs,
                detail = probe.error ?: "DNS-over-HTTPS probe failed",
                errorCode = "DOH_PROBE_FAILED"
            )
        }
    }

    private fun createProtectedSocket(vpnService: VpnService?): Socket {
        val socket = Socket()
        vpnService?.protect(socket)
        return socket
    }

    private fun verifySshServer(
        profile: VpnProfileEntity,
        timeoutMs: Int,
        vpnService: VpnService?
    ): HandshakeResult {
        val socket = createProtectedSocket(vpnService)
        val start = System.currentTimeMillis()
        return try {
            socket.connect(InetSocketAddress(profile.host, profile.port), timeoutMs)
            socket.soTimeout = timeoutMs
            val rtt = System.currentTimeMillis() - start
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            val banner = reader.readLine()?.trim().orEmpty()
            if (banner.startsWith("SSH-")) {
                HandshakeResult(
                    success = true,
                    protocol = TunnelProtocol.SSH,
                    rttMs = rtt,
                    detail = "SSH banner verified: $banner",
                    sessionResource = socket
                )
            } else {
                socket.close()
                HandshakeResult(
                    success = false,
                    protocol = TunnelProtocol.SSH,
                    rttMs = rtt,
                    detail = "Server responded without SSH banner (${banner.take(40)})",
                    errorCode = "INVALID_SSH_BANNER"
                )
            }
        } catch (e: Exception) {
            runCatching { socket.close() }
            throw e
        }
    }

    private fun verifyTlsEndpoint(
        profile: VpnProfileEntity,
        timeoutMs: Int,
        vpnService: VpnService?
    ): HandshakeResult {
        val rawSocket = createProtectedSocket(vpnService)
        val start = System.currentTimeMillis()
        return try {
            rawSocket.connect(InetSocketAddress(profile.host, profile.port), timeoutMs)
            rawSocket.soTimeout = timeoutMs
            val sniTarget = profile.sniHost.trim().ifEmpty { profile.host }
            val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
            val sslSocket = sslFactory.createSocket(rawSocket, sniTarget, profile.port, true) as SSLSocket
            val params = SSLParameters()
            if (sniTarget.isNotBlank() && !isNumericIp(sniTarget)) {
                params.serverNames = listOf(SNIHostName(sniTarget))
            }
            sslSocket.sslParameters = params
            sslSocket.startHandshake()
            val rtt = System.currentTimeMillis() - start
            val session = sslSocket.session
            HandshakeResult(
                success = true,
                protocol = TunnelProtocol.SSL_TLS,
                rttMs = rtt,
                detail = "TLS established (${session.protocol}, ${session.cipherSuite})",
                sessionResource = sslSocket
            )
        } catch (e: Exception) {
            runCatching { rawSocket.close() }
            throw e
        }
    }

    private fun verifyWebSocket(
        profile: VpnProfileEntity,
        timeoutMs: Int,
        vpnService: VpnService?
    ): HandshakeResult {
        val scheme = if (profile.useTls || profile.port == 443) "wss" else "ws"
        val path = profile.wsPath.trim().let { if (it.startsWith("/")) it else "/$it" }
        val url = "$scheme://${profile.host}:${profile.port}$path"
        val sniHost = profile.sniHost.trim().ifEmpty { profile.host }

        val protectedFactory = object : SocketFactory() {
            private val delegate = getDefault()
            override fun createSocket(): Socket = delegate.createSocket().also { vpnService?.protect(it) }
            override fun createSocket(host: String?, port: Int): Socket =
                delegate.createSocket(host, port).also { vpnService?.protect(it) }
            override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket =
                delegate.createSocket(host, port, localHost, localPort).also { vpnService?.protect(it) }
            override fun createSocket(host: InetAddress?, port: Int): Socket =
                delegate.createSocket(host, port).also { vpnService?.protect(it) }
            override fun createSocket(address: InetAddress?, port: Int, localAddress: InetAddress?, localPort: Int): Socket =
                delegate.createSocket(address, port, localAddress, localPort).also { vpnService?.protect(it) }
        }

        val client = OkHttpClient.Builder()
            .connectTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            .socketFactory(protectedFactory)
            .build()

        val request = Request.Builder()
            .url(url)
            .header("Host", sniHost)
            .build()

        val latch = CountDownLatch(1)
        val resultRef = AtomicReference<HandshakeResult?>()
        val start = System.currentTimeMillis()
        val ws = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val rtt = System.currentTimeMillis() - start
                resultRef.set(
                    HandshakeResult(
                        success = true,
                        protocol = TunnelProtocol.WEBSOCKET,
                        rttMs = rtt,
                        detail = "WebSocket upgrade succeeded (HTTP ${response.code})",
                        sessionResource = Closeable {
                            runCatching { webSocket.close(1000, "Tunnel stopped") }
                        }
                    )
                )
                latch.countDown()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val codeInfo = response?.let { "HTTP ${it.code} " }.orEmpty()
                resultRef.set(
                    HandshakeResult(
                        success = false,
                        protocol = TunnelProtocol.WEBSOCKET,
                        detail = "${codeInfo}${t.message ?: "WebSocket handshake failed"}",
                        errorCode = "WS_HANDSHAKE_FAILED"
                    )
                )
                latch.countDown()
            }
        })

        val completed = latch.await(timeoutMs.toLong() + 1000L, TimeUnit.MILLISECONDS)
        if (!completed) {
            ws.cancel()
            return HandshakeResult(
                success = false,
                protocol = TunnelProtocol.WEBSOCKET,
                detail = "WebSocket handshake timed out after ${timeoutMs / 1000}s",
                errorCode = "TIMEOUT"
            )
        }
        return resultRef.get() ?: HandshakeResult(
            success = false,
            protocol = TunnelProtocol.WEBSOCKET,
            detail = "No response from WebSocket server",
            errorCode = "WS_NO_RESPONSE"
        )
    }

    private fun verifySocks5(
        profile: VpnProfileEntity,
        timeoutMs: Int,
        vpnService: VpnService?
    ): HandshakeResult {
        val socket = createProtectedSocket(vpnService)
        val start = System.currentTimeMillis()
        return try {
            socket.connect(InetSocketAddress(profile.host, profile.port), timeoutMs)
            socket.soTimeout = timeoutMs
            val out = socket.getOutputStream()
            val input = socket.getInputStream()

            val hasAuth = profile.username.isNotBlank() || profile.passwordOrKey.isNotBlank()
            val greeting = if (hasAuth) byteArrayOf(0x05, 0x02, 0x00, 0x02) else byteArrayOf(0x05, 0x01, 0x00)
            out.write(greeting)
            out.flush()

            val reply = ByteArray(2)
            val read = input.read(reply)
            if (read != 2 || reply[0] != 0x05.toByte()) {
                socket.close()
                return HandshakeResult(
                    success = false,
                    protocol = TunnelProtocol.SOCKS5,
                    detail = "Invalid SOCKS5 reply from server",
                    errorCode = "SOCKS5_INVALID"
                )
            }

            when (reply[1]) {
                0x00.toByte() -> {
                    val rtt = System.currentTimeMillis() - start
                    HandshakeResult(
                        success = true,
                        protocol = TunnelProtocol.SOCKS5,
                        rttMs = rtt,
                        detail = "SOCKS5 ready (no auth required)",
                        sessionResource = socket
                    )
                }
                0x02.toByte() -> {
                    val user = profile.username.toByteArray(Charsets.UTF_8)
                    val pass = profile.passwordOrKey.toByteArray(Charsets.UTF_8)
                    val authPacket = byteArrayOf(0x01, user.size.toByte()) + user + byteArrayOf(pass.size.toByte()) + pass
                    out.write(authPacket)
                    out.flush()
                    val authReply = ByteArray(2)
                    val authRead = input.read(authReply)
                    val rtt = System.currentTimeMillis() - start
                    if (authRead == 2 && authReply[1] == 0x00.toByte()) {
                        HandshakeResult(
                            success = true,
                            protocol = TunnelProtocol.SOCKS5,
                            rttMs = rtt,
                            detail = "SOCKS5 authenticated successfully",
                            sessionResource = socket
                        )
                    } else {
                        socket.close()
                        HandshakeResult(
                            success = false,
                            protocol = TunnelProtocol.SOCKS5,
                            rttMs = rtt,
                            detail = "SOCKS5 username/password authentication rejected",
                            errorCode = "SOCKS5_AUTH_FAILED"
                        )
                    }
                }
                else -> {
                    socket.close()
                    HandshakeResult(
                        success = false,
                        protocol = TunnelProtocol.SOCKS5,
                        detail = "SOCKS5 server rejected authentication methods (0x${reply[1].toString(16)})",
                        errorCode = "SOCKS5_METHOD_REJECTED"
                    )
                }
            }
        } catch (e: Exception) {
            runCatching { socket.close() }
            throw e
        }
    }

    private fun verifyHttpConnect(
        profile: VpnProfileEntity,
        timeoutMs: Int,
        vpnService: VpnService?
    ): HandshakeResult {
        val socket = createProtectedSocket(vpnService)
        val start = System.currentTimeMillis()
        return try {
            socket.connect(InetSocketAddress(profile.host, profile.port), timeoutMs)
            socket.soTimeout = timeoutMs
            val out = socket.getOutputStream()
            val targetHost = profile.sniHost.trim().ifEmpty { "connectivitycheck.gstatic.com" }
            val authHeader = if (profile.username.isNotBlank()) {
                val token = Base64.encodeToString(
                    "${profile.username}:${profile.passwordOrKey}".toByteArray(Charsets.UTF_8),
                    Base64.NO_WRAP
                )
                "Proxy-Authorization: Basic $token\r\n"
            } else ""

            val req = buildString {
                append("CONNECT $targetHost:443 HTTP/1.1\r\n")
                append("Host: $targetHost:443\r\n")
                append("User-Agent: FlowVPNX/1.0\r\n")
                append(authHeader)
                append("Proxy-Connection: keep-alive\r\n\r\n")
            }
            out.write(req.toByteArray(Charsets.UTF_8))
            out.flush()

            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            val statusLine = reader.readLine()?.trim().orEmpty()
            val rtt = System.currentTimeMillis() - start

            if (statusLine.contains(" 200")) {
                HandshakeResult(
                    success = true,
                    protocol = TunnelProtocol.HTTP_CONNECT,
                    rttMs = rtt,
                    detail = "HTTP CONNECT accepted ($statusLine)",
                    sessionResource = socket
                )
            } else {
                socket.close()
                HandshakeResult(
                    success = false,
                    protocol = TunnelProtocol.HTTP_CONNECT,
                    rttMs = rtt,
                    detail = "Proxy rejected CONNECT: ${statusLine.ifEmpty { "empty response" }}",
                    errorCode = "HTTP_CONNECT_REJECTED"
                )
            }
        } catch (e: Exception) {
            runCatching { socket.close() }
            throw e
        }
    }

    private fun verifyWireGuard(
        profile: VpnProfileEntity,
        timeoutMs: Int,
        vpnService: VpnService?
    ): HandshakeResult {
        val privValid = isValidWireGuardKey(profile.wgPrivateKey)
        val pubValid = isValidWireGuardKey(profile.wgPeerPublicKey)
        if (!privValid || !pubValid) {
            return HandshakeResult(
                success = false,
                protocol = TunnelProtocol.WIREGUARD,
                detail = "WireGuard requires valid 32-byte Base64 PrivateKey and Peer PublicKey.",
                errorCode = "WG_INVALID_KEYS"
            )
        }
        // Verify endpoint DNS/UDP socket setup honestly (WireGuard userspace Noise_IKpsk2 requires native libwg-go.so).
        val start = System.currentTimeMillis()
        val address = InetAddress.getByName(profile.host)
        val udp = DatagramSocket()
        vpnService?.protect(udp)
        udp.soTimeout = timeoutMs
        udp.connect(address, profile.port)
        val rtt = System.currentTimeMillis() - start
        return HandshakeResult(
            success = true,
            protocol = TunnelProtocol.WIREGUARD,
            rttMs = rtt,
            detail = "WG keys & UDP socket validated (${address.hostAddress}:${profile.port}). Note: full Noise encryption requires native wg-go module.",
            sessionResource = udp
        )
    }

    private fun isValidWireGuardKey(key: String): Boolean {
        val trimmed = key.trim()
        if (trimmed.isEmpty()) return false
        return try {
            Base64.decode(trimmed, Base64.DEFAULT).size == 32
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    private fun isNumericIp(host: String): Boolean {
        return host.matches(Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")) || host.contains(":")
    }
}
