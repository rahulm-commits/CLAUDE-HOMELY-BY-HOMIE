package com.example.data.datamanagement

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "dmc_backup_records")
data class DmcBackupEntity(
  @PrimaryKey val id: String,
  val backupType: String,
  val folderCategory: String,
  val fileName: String,
  val relativePath: String,
  val localFilePath: String,
  val safUri: String = "",
  val format: String = "JSON",
  val fileSizeBytes: Long = 0L,
  val sha256Checksum: String,
  val recordCount: Int = 0,
  val includedEntitiesCsv: String = "",
  val createdAtMillis: Long,
  val createdBy: String = "",
  val verifiedAtMillis: Long = 0L,
  val verificationStatus: String = DmcVerificationStatus.VERIFIED,
  val notes: String = "",
)

/**
 * Append-only audit log table.
 * Security rule: DmcAuditDao exposes only INSERT and READ queries — never UPDATE or DELETE.
 */
@Entity(tableName = "dmc_audit_logs")
data class DmcAuditLogEntity(
  @PrimaryKey val id: String,
  val timestampMillis: Long,
  val adminIdentity: String,
  val operationType: String,
  val targetEntity: String = "",
  val summary: String,
  val status: String,
  val detailsJson: String = "{}",
  val previousEntryHash: String = "GENESIS",
  val entryHash: String,
)

@Entity(tableName = "dmc_sync_reports")
data class DmcSyncReportEntity(
  @PrimaryKey val id: String,
  val generatedAtMillis: Long,
  val adminIdentity: String,
  val sourceLabel: String,
  val summary: String,
  val missingOnServerCount: Int,
  val missingLocalCount: Int,
  val modifiedNewerLocalCount: Int,
  val modifiedNewerServerCount: Int,
  val conflictCount: Int,
  val appliedCount: Int = 0,
  val skippedNewerServerCount: Int = 0,
  val reportFilePath: String = "",
  val reportJson: String = "{}",
)

@Dao
interface DmcDao {

  @Query("SELECT * FROM dmc_backup_records ORDER BY createdAtMillis DESC")
  fun observeBackups(): Flow<List<DmcBackupEntity>>

  @Query("SELECT * FROM dmc_backup_records ORDER BY createdAtMillis DESC")
  suspend fun getBackupsOnce(): List<DmcBackupEntity>

  @Query("SELECT * FROM dmc_backup_records WHERE id = :id LIMIT 1")
  suspend fun getBackupById(id: String): DmcBackupEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertBackup(entity: DmcBackupEntity)

  @Query("UPDATE dmc_backup_records SET verifiedAtMillis = :verifiedAtMillis, verificationStatus = :status WHERE id = :id")
  suspend fun updateBackupVerification(id: String, verifiedAtMillis: Long, status: String)

  @Query("SELECT * FROM dmc_audit_logs ORDER BY timestampMillis DESC")
  fun observeAuditLogs(): Flow<List<DmcAuditLogEntity>>

  @Query("SELECT * FROM dmc_audit_logs ORDER BY timestampMillis DESC LIMIT :limit")
  suspend fun getRecentAuditLogsOnce(limit: Int = 100): List<DmcAuditLogEntity>

  @Query("SELECT * FROM dmc_audit_logs ORDER BY timestampMillis DESC LIMIT 1")
  suspend fun getLatestAuditLogOnce(): DmcAuditLogEntity?

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun appendAuditLog(entry: DmcAuditLogEntity)

  @Query("SELECT * FROM dmc_sync_reports ORDER BY generatedAtMillis DESC")
  fun observeSyncReports(): Flow<List<DmcSyncReportEntity>>

  @Query("SELECT * FROM dmc_sync_reports ORDER BY generatedAtMillis DESC")
  suspend fun getSyncReportsOnce(): List<DmcSyncReportEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertSyncReport(report: DmcSyncReportEntity)
}

@Database(
  entities = [
    DmcBackupEntity::class,
    DmcAuditLogEntity::class,
    DmcSyncReportEntity::class,
  ],
  version = 1,
  exportSchema = false,
)
abstract class DmcDatabase : RoomDatabase() {
  abstract fun dmcDao(): DmcDao

  companion object {
    @Volatile
    private var INSTANCE: DmcDatabase? = null

    fun getInstance(context: Context): DmcDatabase {
      return INSTANCE ?: synchronized(this) {
        INSTANCE ?: Room.databaseBuilder(
          context.applicationContext,
          DmcDatabase::class.java,
          "dmc_module.db",
        )
          .build()
          .also { INSTANCE = it }
      }
    }
  }
}
