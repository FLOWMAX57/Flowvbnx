package com.example.vpn

import android.net.VpnService
import com.example.data.local.BuiltInProfiles
import com.example.data.local.VpnProfileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.net.SocketFactory

data class DohProbeResult(
    val success: Boolean,
    val rttMs: Long? = null,
    val resolvedSummary: String = "",
    val error: String? = null
)

/**
 * Real RFC 8484 DNS-over-HTTPS client and IPv4/UDP packet relay for Android VpnService.
 * Uses protected sockets and bootstrap IPv4 addresses so DoH lookups never loop or deadlock.
 */
class DohTunnelEngine(
    private val host: String,
    private val port: Int,
    private val path: String,
    primaryDnsBootstrap: String,
    secondaryDnsBootstrap: String,
    timeoutSec: Int,
    vpnService: VpnService?
) : Closeable {

    private val mediaType = "application/dns-message".toMediaType()
    private val endpointUrl: String = run {
        val cleanPath = path.trim().let {
            if (it.isEmpty()) "/dns-query" else if (it.startsWith("/")) it else "/$it"
        }
        "https://${host.trim()}:$port$cleanPath"
    }

    private val bootstrapIps = BuiltInProfiles.bootstrapIpsFor(host, primaryDnsBootstrap, secondaryDnsBootstrap)
    private val ipIdCounter = AtomicInteger(1000)

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(timeoutSec.coerceIn(5, 30).toLong(), TimeUnit.SECONDS)
        .readTimeout(timeoutSec.coerceIn(5, 30).toLong(), TimeUnit.SECONDS)
        .writeTimeout(timeoutSec.coerceIn(5, 30).toLong(), TimeUnit.SECONDS)
        .dns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                if (hostname.equals(host, ignoreCase = true) && bootstrapIps.isNotEmpty()) {
                    return bootstrapIps.map { InetAddress.getByName(it) }
                }
                return Dns.SYSTEM.lookup(hostname)
            }
        })
        .socketFactory(object : SocketFactory() {
            private val delegate = getDefault()
            override fun createSocket(): Socket = delegate.createSocket().also { vpnService?.protect(it) }
            override fun createSocket(h: String?, p: Int): Socket =
                delegate.createSocket(h, p).also { vpnService?.protect(it) }
            override fun createSocket(h: String?, p: Int, lh: InetAddress?, lp: Int): Socket =
                delegate.createSocket(h, p, lh, lp).also { vpnService?.protect(it) }
            override fun createSocket(h: InetAddress?, p: Int): Socket =
                delegate.createSocket(h, p).also { vpnService?.protect(it) }
            override fun createSocket(a: InetAddress?, p: Int, la: InetAddress?, lp: Int): Socket =
                delegate.createSocket(a, p, la, lp).also { vpnService?.protect(it) }
        })
        .build()

    fun exchangeDnsWire(queryWire: ByteArray): ByteArray? {
        val request = Request.Builder()
            .url(endpointUrl)
            .header("Accept", "application/dns-message")
            .post(queryWire.toRequestBody(mediaType))
            .build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) null else response.body?.bytes()
        }
    }

    suspend fun probe(domain: String = "example.com"): DohProbeResult = withContext(Dispatchers.IO) {
        val query = buildDnsAQuery(domain)
        val start = System.currentTimeMillis()
        try {
            val request = Request.Builder()
                .url(endpointUrl)
                .header("Accept", "application/dns-message")
                .post(query.toRequestBody(mediaType))
                .build()
            client.newCall(request).execute().use { response ->
                val rtt = System.currentTimeMillis() - start
                if (!response.isSuccessful) {
                    return@withContext DohProbeResult(
                        success = false,
                        rttMs = rtt,
                        error = "DoH server returned HTTP ${response.code}"
                    )
                }
                val body = response.body?.bytes()
                if (body == null || body.size < 12) {
                    return@withContext DohProbeResult(
                        success = false,
                        rttMs = rtt,
                        error = "Empty DNS response from $host"
                    )
                }
                val ips = extractIpv4Answers(body)
                val summary = if (ips.isNotEmpty()) {
                    "$domain -> ${ips.joinToString(", ")}"
                } else {
                    "$domain resolved (${body.size} B DNS reply)"
                }
                DohProbeResult(
                    success = true,
                    rttMs = rtt,
                    resolvedSummary = summary
                )
            }
        } catch (e: Exception) {
            DohProbeResult(
                success = false,
                error = e.message ?: "DoH probe failed (${e.javaClass.simpleName})"
            )
        }
    }

    /**
     * Parses a raw IPv4 UDP port-53 packet from the Android TUN stream.
     * Returns null for non-IPv4, non-UDP, or non-DNS packets.
     */
    fun parseUdpDnsQuery(packet: ByteArray, length: Int): ParsedDnsPacket? {
        if (length < 28) return null
        val version = (packet[0].toInt() shr 4) and 0x0F
        if (version != 4) return null
        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (ihl < 20 || length < ihl + 8) return null
        val protocol = packet[9].toInt() and 0xFF
        if (protocol != 17) return null // UDP only

        val srcPort = readUInt16(packet, ihl)
        val dstPort = readUInt16(packet, ihl + 2)
        if (dstPort != 53) return null

        val udpLength = readUInt16(packet, ihl + 4)
        val payloadOffset = ihl + 8
        val payloadLength = udpLength - 8
        if (payloadLength <= 0 || payloadOffset + payloadLength > length) return null

        val srcIp = packet.copyOfRange(12, 16)
        val dstIp = packet.copyOfRange(16, 20)
        val dnsPayload = packet.copyOfRange(payloadOffset, payloadOffset + payloadLength)
        return ParsedDnsPacket(
            srcIp = srcIp,
            dstIp = dstIp,
            srcPort = srcPort,
            dstPort = dstPort,
            dnsQuery = dnsPayload
        )
    }

    /**
     * Builds a valid IPv4 + UDP DNS reply packet with accurate IPv4 header
     * and RFC 768 UDP checksums to write back to the Android TUN descriptor.
     */
    fun buildUdpDnsResponsePacket(query: ParsedDnsPacket, dnsResponse: ByteArray): ByteArray {
        val ipHeaderLen = 20
        val udpHeaderLen = 8
        val udpLen = udpHeaderLen + dnsResponse.size
        val totalLen = ipHeaderLen + udpLen
        val out = ByteArray(totalLen)

        // IPv4 Header (swap src and dst IP)
        out[0] = 0x45.toByte() // Version 4, IHL 5
        out[1] = 0x00.toByte()
        writeUInt16(out, 2, totalLen)
        writeUInt16(out, 4, ipIdCounter.getAndIncrement() and 0xFFFF)
        out[6] = 0x40.toByte() // Don't Fragment
        out[7] = 0x00.toByte()
        out[8] = 64.toByte() // TTL
        out[9] = 17.toByte() // UDP
        out[10] = 0
        out[11] = 0
        System.arraycopy(query.dstIp, 0, out, 12, 4) // src = original dst (10.8.0.1)
        System.arraycopy(query.srcIp, 0, out, 16, 4) // dst = original src (10.8.0.2)
        val ipChecksum = computeIpv4Checksum(out, 0, ipHeaderLen)
        writeUInt16(out, 10, ipChecksum)

        // UDP Header (swap src and dst port)
        writeUInt16(out, ipHeaderLen, query.dstPort)
        writeUInt16(out, ipHeaderLen + 2, query.srcPort)
        writeUInt16(out, ipHeaderLen + 4, udpLen)
        writeUInt16(out, ipHeaderLen + 6, 0)

        // DNS Payload
        System.arraycopy(dnsResponse, 0, out, ipHeaderLen + udpHeaderLen, dnsResponse.size)

        // UDP Checksum over IPv4 pseudo-header + UDP segment
        val udpChecksum = computeUdpChecksum(out, ipHeaderLen, udpLen, query.dstIp, query.srcIp)
        writeUInt16(out, ipHeaderLen + 6, udpChecksum)
        return out
    }

    override fun close() {
        runCatching { client.dispatcher.cancelAll() }
        runCatching { client.connectionPool.evictAll() }
    }

    data class ParsedDnsPacket(
        val srcIp: ByteArray,
        val dstIp: ByteArray,
        val srcPort: Int,
        val dstPort: Int,
        val dnsQuery: ByteArray
    )

    companion object {
        fun fromProfile(profile: VpnProfileEntity, timeoutSec: Int, vpnService: VpnService?): DohTunnelEngine {
            return DohTunnelEngine(
                host = profile.host.trim(),
                port = profile.port.coerceIn(1, 65535),
                path = profile.wsPath.ifBlank { "/dns-query" },
                primaryDnsBootstrap = profile.dnsPrimary,
                secondaryDnsBootstrap = profile.dnsSecondary,
                timeoutSec = timeoutSec,
                vpnService = vpnService
            )
        }

        fun buildDnsAQuery(domain: String): ByteArray {
            val out = ByteArrayOutputStream()
            // Transaction ID
            out.write(0x12)
            out.write(0x34)
            // Flags: standard recursive query (RD=1)
            out.write(0x01)
            out.write(0x00)
            // QDCOUNT = 1, ANCOUNT = 0, NSCOUNT = 0, ARCOUNT = 0
            out.write(byteArrayOf(0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00))
            domain.trim().trimEnd('.').split('.').filter { it.isNotEmpty() }.forEach { label ->
                val bytes = label.toByteArray(Charsets.US_ASCII)
                out.write(bytes.size)
                out.write(bytes)
            }
            out.write(0x00) // End of QNAME
            out.write(byteArrayOf(0x00, 0x01)) // QTYPE = A
            out.write(byteArrayOf(0x00, 0x01)) // QCLASS = IN
            return out.toByteArray()
        }

        fun extractQueryDomain(dnsQuery: ByteArray): String? {
            if (dnsQuery.size < 13) return null
            val labels = mutableListOf<String>()
            var idx = 12
            while (idx < dnsQuery.size) {
                val len = dnsQuery[idx].toInt() and 0xFF
                if (len == 0) break
                if (len >= 0xC0 || idx + 1 + len > dnsQuery.size) return null
                labels.add(String(dnsQuery, idx + 1, len, Charsets.US_ASCII))
                idx += 1 + len
            }
            return labels.takeIf { it.isNotEmpty() }?.joinToString(".")
        }

        fun extractIpv4Answers(dnsResponse: ByteArray): List<String> {
            if (dnsResponse.size < 12) return emptyList()
            val qdCount = readUInt16(dnsResponse, 4)
            val anCount = readUInt16(dnsResponse, 6)
            var idx = 12
            // Skip questions
            repeat(qdCount) {
                idx = skipDnsName(dnsResponse, idx)
                idx += 4 // QTYPE + QCLASS
                if (idx > dnsResponse.size) return emptyList()
            }
            val ips = mutableListOf<String>()
            repeat(anCount) {
                idx = skipDnsName(dnsResponse, idx)
                if (idx + 10 > dnsResponse.size) return ips
                val type = readUInt16(dnsResponse, idx)
                val rdLen = readUInt16(dnsResponse, idx + 8)
                idx += 10
                if (idx + rdLen > dnsResponse.size) return ips
                if (type == 1 && rdLen == 4) {
                    val ip = (0..3).joinToString(".") { (dnsResponse[idx + it].toInt() and 0xFF).toString() }
                    ips.add(ip)
                }
                idx += rdLen
            }
            return ips
        }

        private fun skipDnsName(buf: ByteArray, start: Int): Int {
            var idx = start
            while (idx < buf.size) {
                val len = buf[idx].toInt() and 0xFF
                if (len == 0) return idx + 1
                if ((len and 0xC0) == 0xC0) return idx + 2
                idx += 1 + len
            }
            return buf.size
        }

        private fun readUInt16(buf: ByteArray, offset: Int): Int {
            return ((buf[offset].toInt() and 0xFF) shl 8) or (buf[offset + 1].toInt() and 0xFF)
        }

        private fun writeUInt16(buf: ByteArray, offset: Int, value: Int) {
            buf[offset] = ((value shr 8) and 0xFF).toByte()
            buf[offset + 1] = (value and 0xFF).toByte()
        }

        private fun computeIpv4Checksum(buf: ByteArray, offset: Int, length: Int): Int {
            var sum = 0L
            var i = offset
            while (i < offset + length) {
                sum += ((buf[i].toInt() and 0xFF) shl 8) or (buf[i + 1].toInt() and 0xFF)
                i += 2
            }
            while ((sum shr 16) != 0L) {
                sum = (sum and 0xFFFFL) + (sum shr 16)
            }
            return (sum.inv() and 0xFFFFL).toInt()
        }

        private fun computeUdpChecksum(
            buf: ByteArray,
            udpOffset: Int,
            udpLength: Int,
            srcIp: ByteArray,
            dstIp: ByteArray
        ): Int {
            var sum = 0L
            // Pseudo-header: src IP + dst IP + protocol(17) + UDP length
            sum += ((srcIp[0].toInt() and 0xFF) shl 8) or (srcIp[1].toInt() and 0xFF)
            sum += ((srcIp[2].toInt() and 0xFF) shl 8) or (srcIp[3].toInt() and 0xFF)
            sum += ((dstIp[0].toInt() and 0xFF) shl 8) or (dstIp[1].toInt() and 0xFF)
            sum += ((dstIp[2].toInt() and 0xFF) shl 8) or (dstIp[3].toInt() and 0xFF)
            sum += 17L
            sum += udpLength.toLong()

            var i = 0
            while (i < udpLength - 1) {
                sum += ((buf[udpOffset + i].toInt() and 0xFF) shl 8) or (buf[udpOffset + i + 1].toInt() and 0xFF)
                i += 2
            }
            if (udpLength % 2 == 1) {
                sum += ((buf[udpOffset + udpLength - 1].toInt() and 0xFF) shl 8)
            }
            while ((sum shr 16) != 0L) {
                sum = (sum and 0xFFFFL) + (sum shr 16)
            }
            val result = (sum.inv() and 0xFFFFL).toInt()
            return if (result == 0) 0xFFFF else result
        }
    }
}
