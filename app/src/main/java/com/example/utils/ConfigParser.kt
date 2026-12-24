package com.example.utils

import com.example.data.local.ConnectionLogEntity
import com.example.data.local.VpnProfileEntity
import com.example.data.model.ConfigFormat
import com.example.data.model.ConfigImportOutcome
import com.example.data.model.TunnelProtocol
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

interface ConfigFormatParser {
    val supportedFormats: Set<ConfigFormat>
    fun parse(filename: String, rawBytes: ByteArray): ConfigImportOutcome
}

object ConfigParserRegistry {
    private val parsers: List<ConfigFormatParser> = listOf(
        JsonConfigParser(),
        WireGuardConfParser(),
        ProprietaryContainerParser()
    )

    fun parse(filename: String, rawBytes: ByteArray): ConfigImportOutcome {
        val format = ConfigFormat.fromFilename(filename)
        val parser = parsers.firstOrNull { format in it.supportedFormats }
            ?: ProprietaryContainerParser()
        return parser.parse(filename, rawBytes)
    }

    fun exportProfile(profile: VpnProfileEntity, asWireGuard: Boolean = false): String {
        val protocol = TunnelProtocol.fromString(profile.protocol)
        return if (asWireGuard || protocol == TunnelProtocol.WIREGUARD) {
            buildString {
                appendLine("# Exported by FLOW VPN X")
                appendLine("[Interface]")
                appendLine("PrivateKey = ${profile.wgPrivateKey}")
                appendLine("Address = ${profile.wgAddress.ifBlank { "10.0.0.2/32" }}")
                appendLine("DNS = ${profile.dnsPrimary.ifBlank { "1.1.1.1" }}, ${profile.dnsSecondary.ifBlank { "8.8.8.8" }}")
                appendLine("MTU = ${profile.mtu}")
                appendLine()
                appendLine("[Peer]")
                appendLine("PublicKey = ${profile.wgPeerPublicKey}")
                appendLine("AllowedIPs = ${profile.wgAllowedIps.ifBlank { "0.0.0.0/0" }}")
                appendLine("Endpoint = ${profile.host}:${profile.port}")
            }
        } else {
            JSONObject().apply {
                put("schema", "flowvpnx.profile.v1")
                put("name", profile.name)
                put("protocol", profile.protocol)
                put("host", profile.host)
                put("port", profile.port)
                put("username", profile.username)
                put("passwordOrKey", profile.passwordOrKey)
                put("sniHost", profile.sniHost)
                put("wsPath", profile.wsPath)
                put("customPayload", profile.customPayload)
                put("dnsPrimary", profile.dnsPrimary)
                put("dnsSecondary", profile.dnsSecondary)
                put("mtu", profile.mtu)
                put("useTls", profile.useTls)
                put("notes", profile.notes)
            }.toString(2)
        }
    }

    fun exportLogs(logs: List<ConnectionLogEntity>): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        return buildString {
            appendLine("FLOW VPN X - Connection Log Export")
            appendLine("Entries: ${logs.size}")
            appendLine("------------------------------------------------------------")
            logs.forEach { entry ->
                appendLine("[${fmt.format(Date(entry.timestampMillis))}] [${entry.level}] [${entry.source}] ${entry.message}")
            }
        }
    }
}

private class JsonConfigParser : ConfigFormatParser {
    override val supportedFormats = setOf(ConfigFormat.JSON)

    override fun parse(filename: String, rawBytes: ByteArray): ConfigImportOutcome {
        return try {
            val text = rawBytes.toString(Charsets.UTF_8).trim()
            val obj = JSONObject(text)
            val protocol = TunnelProtocol.fromString(obj.optString("protocol", "HTTP_CONNECT"))
            val host = obj.optString("host", obj.optString("server", "")).trim()
            val port = obj.optInt("port", protocol.defaultPort)
            val name = obj.optString("name", filename.substringBeforeLast('.')).ifBlank { "Imported Profile" }

            val profile = VpnProfileEntity(
                name = name,
                protocol = protocol.name,
                host = host,
                port = port.coerceIn(1, 65535),
                username = obj.optString("username", ""),
                passwordOrKey = obj.optString("passwordOrKey", obj.optString("password", "")),
                sniHost = obj.optString("sniHost", obj.optString("sni", "")),
                wsPath = obj.optString("wsPath", "/"),
                customPayload = obj.optString("customPayload", obj.optString("payload", "")),
                dnsPrimary = obj.optString("dnsPrimary", "1.1.1.1"),
                dnsSecondary = obj.optString("dnsSecondary", "8.8.8.8"),
                mtu = obj.optInt("mtu", 1400).coerceIn(1280, 1500),
                useTls = obj.optBoolean("useTls", protocol.supportsTls),
                sourceFormat = "JSON",
                wgPrivateKey = obj.optString("wgPrivateKey", ""),
                wgPeerPublicKey = obj.optString("wgPeerPublicKey", ""),
                wgAddress = obj.optString("wgAddress", "10.0.0.2/32"),
                wgAllowedIps = obj.optString("wgAllowedIps", "0.0.0.0/0"),
                notes = obj.optString("notes", "Imported from $filename")
            )
            ConfigImportOutcome(
                format = ConfigFormat.JSON,
                success = true,
                profile = profile,
                message = "Imported JSON profile '$name'.",
                requiresManualCompletion = host.isBlank()
            )
        } catch (e: Exception) {
            ConfigImportOutcome(
                format = ConfigFormat.JSON,
                success = false,
                message = "Invalid JSON configuration: ${e.message}"
            )
        }
    }
}

private class WireGuardConfParser : ConfigFormatParser {
    override val supportedFormats = setOf(ConfigFormat.WIREGUARD_CONF)

    override fun parse(filename: String, rawBytes: ByteArray): ConfigImportOutcome {
        val text = rawBytes.toString(Charsets.UTF_8)
        var section = ""
        var privateKey = ""
        var address = "10.0.0.2/32"
        var dnsPrimary = "1.1.1.1"
        var dnsSecondary = "8.8.8.8"
        var mtu = 1420
        var publicKey = ""
        var allowedIps = "0.0.0.0/0"
        var host = ""
        var port = 51820

        text.lineSequence().forEach { rawLine ->
            val line = rawLine.substringBefore('#').trim()
            if (line.isEmpty()) return@forEach
            if (line.startsWith("[") && line.endsWith("]")) {
                section = line.lowercase(Locale.US)
                return@forEach
            }
            val eqIndex = line.indexOf('=')
            if (eqIndex <= 0) return@forEach
            val key = line.substring(0, eqIndex).trim().lowercase(Locale.US)
            val value = line.substring(eqIndex + 1).trim()

            when (section) {
                "[interface]" -> when (key) {
                    "privatekey" -> privateKey = value
                    "address" -> address = value.substringBefore(',').trim()
                    "dns" -> {
                        val parts = value.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                        if (parts.isNotEmpty()) dnsPrimary = parts[0]
                        if (parts.size > 1) dnsSecondary = parts[1]
                    }
                    "mtu" -> mtu = value.toIntOrNull()?.coerceIn(1280, 1500) ?: 1420
                }
                "[peer]" -> when (key) {
                    "publickey" -> publicKey = value
                    "allowedips" -> allowedIps = value
                    "endpoint" -> {
                        val (parsedHost, parsedPort) = parseEndpoint(value)
                        host = parsedHost
                        port = parsedPort
                    }
                }
            }
        }

        val name = filename.substringBeforeLast('.').ifBlank { "WireGuard Tunnel" }
        val profile = VpnProfileEntity(
            name = name,
            protocol = TunnelProtocol.WIREGUARD.name,
            host = host,
            port = port,
            dnsPrimary = dnsPrimary,
            dnsSecondary = dnsSecondary,
            mtu = mtu,
            sourceFormat = "CONF",
            wgPrivateKey = privateKey,
            wgPeerPublicKey = publicKey,
            wgAddress = address,
            wgAllowedIps = allowedIps,
            notes = "Imported WireGuard .conf ($filename)"
        )
        val incomplete = host.isBlank() || privateKey.isBlank() || publicKey.isBlank()
        return ConfigImportOutcome(
            format = ConfigFormat.WIREGUARD_CONF,
            success = true,
            profile = profile,
            message = if (incomplete) {
                "Parsed WireGuard .conf; complete missing endpoint or key fields before connecting."
            } else {
                "Imported WireGuard tunnel '$name'."
            },
            requiresManualCompletion = incomplete
        )
    }

    private fun parseEndpoint(endpoint: String): Pair<String, Int> {
        val trimmed = endpoint.trim()
        return if (trimmed.startsWith("[")) {
            val closeBracket = trimmed.indexOf(']')
            val h = if (closeBracket > 1) trimmed.substring(1, closeBracket) else trimmed
            val p = trimmed.substringAfter("]:", "51820").toIntOrNull() ?: 51820
            h to p.coerceIn(1, 65535)
        } else {
            val colon = trimmed.lastIndexOf(':')
            if (colon > 0) {
                val h = trimmed.substring(0, colon)
                val p = trimmed.substring(colon + 1).toIntOrNull() ?: 51820
                h to p.coerceIn(1, 65535)
            } else {
                trimmed to 51820
            }
        }
    }
}

/**
 * Extensible parser for undocumented/proprietary container formats (.ehi, .hat, .hc).
 * Never fakes decryption: inspects magic header bytes, extracts readable ASCII metadata
 * when present, and creates an editable stub profile tagged for manual completion.
 */
private class ProprietaryContainerParser : ConfigFormatParser {
    override val supportedFormats = setOf(
        ConfigFormat.EHI,
        ConfigFormat.HAT,
        ConfigFormat.HC,
        ConfigFormat.UNKNOWN
    )

    override fun parse(filename: String, rawBytes: ByteArray): ConfigImportOutcome {
        val format = ConfigFormat.fromFilename(filename)
        val magicHex = rawBytes.take(4).joinToString(" ") { "%02X".format(it) }
        val isZip = rawBytes.size >= 2 && rawBytes[0] == 0x50.toByte() && rawBytes[1] == 0x4B.toByte()
        val printableRatio = if (rawBytes.isEmpty()) 0.0 else {
            rawBytes.count { it in 32..126 || it == 9.toByte() || it == 10.toByte() || it == 13.toByte() }
                .toDouble() / rawBytes.size
        }

        val metadata = mutableMapOf(
            "format" to format.extension.uppercase(Locale.US),
            "sizeBytes" to rawBytes.size.toString(),
            "magicHeader" to magicHex,
            "encoding" to when {
                isZip -> "ZIP Container"
                printableRatio > 0.8 -> "Plaintext / Structured"
                else -> "Binary / Encrypted"
            }
        )

        var detectedHost = ""
        var detectedPort: Int? = null
        var detectedSni = ""
        if (printableRatio > 0.75) {
            val text = rawBytes.toString(Charsets.UTF_8)
            val kvLines = text.lineSequence().take(80)
            kvLines.forEach { line ->
                val idx = line.indexOfAny(charArrayOf('=', ':'))
                if (idx in 1..28) {
                    val k = line.substring(0, idx).trim().lowercase(Locale.US)
                    val v = line.substring(idx + 1).trim()
                    if (v.isNotEmpty() && v.length < 128) {
                        when (k) {
                            "host", "server", "remote" -> if (detectedHost.isEmpty()) detectedHost = v
                            "port" -> if (detectedPort == null) detectedPort = v.toIntOrNull()
                            "sni", "bug_host", "server_name" -> if (detectedSni.isEmpty()) detectedSni = v
                        }
                    }
                }
            }
        }

        val suggestedProtocol = when (format) {
            ConfigFormat.EHI -> TunnelProtocol.SSH
            ConfigFormat.HAT -> TunnelProtocol.SSL_TLS
            ConfigFormat.HC -> TunnelProtocol.WEBSOCKET
            else -> TunnelProtocol.HTTP_CONNECT
        }

        val profileName = filename.substringBeforeLast('.').ifBlank { "${format.extension.uppercase()} Profile" }
        val profile = VpnProfileEntity(
            name = profileName,
            protocol = suggestedProtocol.name,
            host = detectedHost,
            port = (detectedPort ?: suggestedProtocol.defaultPort).coerceIn(1, 65535),
            sniHost = detectedSni,
            sourceFormat = format.extension.uppercase(Locale.US),
            isTemplate = detectedHost.isBlank(),
            notes = buildString {
                append("${format.displayName} is a proprietary container (${metadata["encoding"]}, ${rawBytes.size} B, header $magicHex). ")
                append("Flow VPN X does not bypass proprietary encryption. Complete your authorized server host, port, and credentials manually.")
            }
        )

        return ConfigImportOutcome(
            format = format,
            success = true,
            profile = profile,
            message = "${format.displayName} detected (${metadata["encoding"]}). Editable stub created — proprietary encryption is not bypassed.",
            requiresManualCompletion = true,
            rawMetadata = metadata
        )
    }
}
