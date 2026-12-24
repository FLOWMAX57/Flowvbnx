package com.example.data.repository

import com.example.data.local.ConnectionLogDao
import com.example.data.local.ConnectionLogEntity
import com.example.data.local.CveDao
import com.example.data.local.CveEntryEntity
import com.example.data.local.OfflineCveSeedData
import com.example.data.local.VpnProfileDao
import com.example.data.local.VpnProfileEntity
import com.example.data.model.LogLevel
import kotlinx.coroutines.flow.Flow

class FlowRepository(
    private val profileDao: VpnProfileDao,
    private val logDao: ConnectionLogDao,
    private val cveDao: CveDao
) {
    val profiles: Flow<List<VpnProfileEntity>> = profileDao.observeAll()
    val recentLogs: Flow<List<ConnectionLogEntity>> = logDao.observeRecent()
    val allCves: Flow<List<CveEntryEntity>> = cveDao.observeAll()

    suspend fun ensureSeeded() {
        if (cveDao.count() == 0) {
            cveDao.insertAll(OfflineCveSeedData.entries)
        }
        if (profileDao.count() == 0) {
            com.example.data.local.BuiltInProfiles.entries.forEach { profileDao.insert(it) }
        }
    }

    fun searchCves(query: String): Flow<List<CveEntryEntity>> {
        val trimmed = query.trim()
        return if (trimmed.isEmpty()) cveDao.observeAll() else cveDao.search(trimmed)
    }

    suspend fun getProfile(id: Long): VpnProfileEntity? = profileDao.getById(id)

    suspend fun saveProfile(profile: VpnProfileEntity): Long {
        val updated = profile.copy(updatedAt = System.currentTimeMillis())
        return if (updated.id == 0L) profileDao.insert(updated)
        else {
            profileDao.update(updated)
            updated.id
        }
    }

    suspend fun deleteProfile(profile: VpnProfileEntity) {
        profileDao.delete(profile)
    }

    suspend fun updatePing(id: Long, pingMs: Long?) {
        profileDao.updatePing(id, pingMs, System.currentTimeMillis())
    }

    suspend fun log(level: LogLevel, source: String, message: String) {
        logDao.insert(
            ConnectionLogEntity(
                level = level.tag,
                source = source,
                message = message
            )
        )
        logDao.pruneOldLogs()
    }

    suspend fun getLogsSnapshot(): List<ConnectionLogEntity> = logDao.getRecentSnapshot()

    suspend fun clearLogs() {
        logDao.clearAll()
    }
}
