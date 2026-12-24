package com.example

import com.example.data.local.VpnProfileEntity
import com.example.data.model.ConfigFormat
import com.example.data.model.TunnelProtocol
import com.example.utils.ConfigParserRegistry
import com.example.utils.ConfigValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ConfigEngineTest {

    @Test
    fun jsonExportAndImportRoundTrip() {
        val original = VpnProfileEntity(
            name = "Office Proxy",
            protocol = TunnelProtocol.HTTP_CONNECT.name,
            host = "proxy.example.com",
            port = 8080,
            username = "alice",
            sniHost = "api.example.com",
            dnsPrimary = "1.1.1.1",
            dnsSecondary = "8.8.8.8",
            mtu = 1400
        )
        val exported = ConfigParserRegistry.exportProfile(original)
        val outcome = ConfigParserRegistry.parse("office.json", exported.toByteArray(Charsets.UTF_8))

        assertTrue(outcome.success)
        assertEquals(ConfigFormat.JSON, outcome.format)
        assertFalse(outcome.requiresManualCompletion)
        assertNotNull(outcome.profile)
        assertEquals("Office Proxy", outcome.profile?.name)
        assertEquals("proxy.example.com", outcome.profile?.host)
        assertEquals(8080, outcome.profile?.port)
    }

    @Test
    fun wireGuardConfParsesInterfaceAndPeer() {
        val conf = """
            [Interface]
            PrivateKey = AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=
            Address = 10.7.0.2/32
            DNS = 1.1.1.1, 9.9.9.9
            MTU = 1380

            [Peer]
            PublicKey = BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB=
            AllowedIPs = 0.0.0.0/0
            Endpoint = vpn.example.com:51820
        """.trimIndent()

        val outcome = ConfigParserRegistry.parse("wg0.conf", conf.toByteArray(Charsets.UTF_8))
        assertTrue(outcome.success)
        assertEquals(ConfigFormat.WIREGUARD_CONF, outcome.format)
        assertEquals("vpn.example.com", outcome.profile?.host)
        assertEquals(51820, outcome.profile?.port)
        assertEquals(1380, outcome.profile?.mtu)
        assertEquals("9.9.9.9", outcome.profile?.dnsSecondary)
    }

    @Test
    fun proprietaryFormatReturnsHonestEditableStub() {
        val fakeEncrypted = byteArrayOf(0xDE.toByte(), 0xAD.toByte(), 0xBE.toByte(), 0xEF.toByte(), 0x01, 0x02)
        val outcome = ConfigParserRegistry.parse("sample.ehi", fakeEncrypted)

        assertTrue(outcome.success)
        assertEquals(ConfigFormat.EHI, outcome.format)
        assertTrue(outcome.requiresManualCompletion)
        assertTrue(outcome.profile?.isTemplate == true)
        assertEquals("Binary / Encrypted", outcome.rawMetadata["encoding"])
    }

    @Test
    fun validatorRejectsInvalidPortAndDns() {
        val bad = VpnProfileEntity(
            name = "",
            protocol = TunnelProtocol.SSH.name,
            host = "",
            port = 70000,
            dnsPrimary = "999.1.1.1",
            mtu = 1000
        )
        val result = ConfigValidator.validate(bad)
        assertFalse(result.isValid)
        assertTrue(result.errors.size >= 4)
    }

    @Test
    fun dohPacketParserAndResponseBuilderWork() {
        val dnsQuery = com.example.vpn.DohTunnelEngine.buildDnsAQuery("example.com")
        assertEquals("example.com", com.example.vpn.DohTunnelEngine.extractQueryDomain(dnsQuery))

        val engine = com.example.vpn.DohTunnelEngine(
            host = "cloudflare-dns.com",
            port = 443,
            path = "/dns-query",
            primaryDnsBootstrap = "1.1.1.1",
            secondaryDnsBootstrap = "1.0.0.1",
            timeoutSec = 10,
            vpnService = null
        )

        val ipLen = 20
        val udpLen = 8 + dnsQuery.size
        val totalLen = ipLen + udpLen
        val packet = ByteArray(totalLen)
        packet[0] = 0x45.toByte()
        packet[2] = ((totalLen shr 8) and 0xFF).toByte()
        packet[3] = (totalLen and 0xFF).toByte()
        packet[9] = 17.toByte() // UDP
        // src 10.8.0.2
        packet[12] = 10; packet[13] = 8; packet[14] = 0; packet[15] = 2
        // dst 10.8.0.1
        packet[16] = 10; packet[17] = 8; packet[18] = 0; packet[19] = 1
        // src port 54321
        packet[20] = (54321 shr 8).toByte(); packet[21] = (54321 and 0xFF).toByte()
        // dst port 53
        packet[22] = 0; packet[23] = 53
        // udp length
        packet[24] = ((udpLen shr 8) and 0xFF).toByte()
        packet[25] = (udpLen and 0xFF).toByte()
        System.arraycopy(dnsQuery, 0, packet, 28, dnsQuery.size)

        val parsed = engine.parseUdpDnsQuery(packet, packet.size)
        assertNotNull(parsed)
        assertEquals(53, parsed!!.dstPort)
        assertEquals(54321, parsed.srcPort)

        val replyPacket = engine.buildUdpDnsResponsePacket(parsed, dnsQuery)
        assertEquals(totalLen, replyPacket.size)
        // Verify swapped IP src/dst (10.8.0.1 -> 10.8.0.2)
        assertEquals(1, replyPacket[15].toInt())
        assertEquals(2, replyPacket[19].toInt())
        // Verify swapped ports (53 -> 54321)
        assertEquals(53, ((replyPacket[20].toInt() and 0xFF) shl 8) or (replyPacket[21].toInt() and 0xFF))
        assertEquals(54321, ((replyPacket[22].toInt() and 0xFF) shl 8) or (replyPacket[23].toInt() and 0xFF))
        engine.close()
    }
}
