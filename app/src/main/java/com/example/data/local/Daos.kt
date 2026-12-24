package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface VpnProfileDao {
    @Query("SELECT * FROM vpn_profiles ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<VpnProfileEntity>>

    @Query("SELECT * FROM vpn_profiles WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): VpnProfileEntity?

    @Query("SELECT * FROM vpn_profiles WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<VpnProfileEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(profile: VpnProfileEntity): Long

    @Update
    suspend fun update(profile: VpnProfileEntity)

    @Delete
    suspend fun delete(profile: VpnProfileEntity)

    @Query("DELETE FROM vpn_profiles WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE vpn_profiles SET lastPingMs = :pingMs, lastTestedAt = :testedAt WHERE id = :id")
    suspend fun updatePing(id: Long, pingMs: Long?, testedAt: Long)

    @Query("SELECT COUNT(*) FROM vpn_profiles")
    suspend fun count(): Int
}

@Dao
interface ConnectionLogDao {
    @Query("SELECT * FROM connection_logs ORDER BY timestampMillis DESC LIMIT 500")
    fun observeRecent(): Flow<List<ConnectionLogEntity>>

    @Query("SELECT * FROM connection_logs ORDER BY timestampMillis DESC LIMIT 500")
    suspend fun getRecentSnapshot(): List<ConnectionLogEntity>

    @Insert
    suspend fun insert(log: ConnectionLogEntity)

    @Query("DELETE FROM connection_logs")
    suspend fun clearAll()

    @Query("DELETE FROM connection_logs WHERE id NOT IN (SELECT id FROM connection_logs ORDER BY timestampMillis DESC LIMIT 500)")
    suspend fun pruneOldLogs()
}

@Dao
interface CveDao {
    @Query("SELECT * FROM cve_entries ORDER BY cvssScore DESC")
    fun observeAll(): Flow<List<CveEntryEntity>>

    @Query(
        """
        SELECT * FROM cve_entries
        WHERE cveId LIKE '%' || :query || '%'
           OR title LIKE '%' || :query || '%'
           OR product LIKE '%' || :query || '%'
           OR category LIKE '%' || :query || '%'
           OR description LIKE '%' || :query || '%'
           OR affectedPorts LIKE '%' || :query || '%'
        ORDER BY cvssScore DESC
        """
    )
    fun search(query: String): Flow<List<CveEntryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<CveEntryEntity>)

    @Query("SELECT COUNT(*) FROM cve_entries")
    suspend fun count(): Int
}
