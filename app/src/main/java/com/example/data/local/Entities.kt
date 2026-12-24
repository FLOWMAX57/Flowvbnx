package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "vpn_profiles")
data class VpnProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val protocol: String,
    val host: String,
    val port: Int,
    val username: String = "",
    val passwordOrKey: String = "",
    val sniHost: String = "",
    val wsPath: String = "/",
    val customPayload: String = "",
    val dnsPrimary: String = "1.1.1.1",
    val dnsSecondary: String = "8.8.8.8",
    val mtu: Int = 1400,
    val useTls: Boolean = false,
    val sourceFormat: String = "CUSTOM",
    val wgPrivateKey: String = "",
    val wgPeerPublicKey: String = "",
    val wgAddress: String = "10.0.0.2/32",
    val wgAllowedIps: String = "0.0.0.0/0",
    val notes: String = "",
    val isTemplate: Boolean = false,
    val lastPingMs: Long? = null,
    val lastTestedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "connection_logs")
data class ConnectionLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMillis: Long = System.currentTimeMillis(),
    val level: String,
    val source: String,
    val message: String
)

@Entity(tableName = "cve_entries")
data class CveEntryEntity(
    @PrimaryKey val cveId: String,
    val title: String,
    val product: String,
    val category: String,
    val severity: String,
    val cvssScore: Double,
    val affectedPorts: String,
    val description: String,
    val remediation: String,
    val publishedYear: Int
)
