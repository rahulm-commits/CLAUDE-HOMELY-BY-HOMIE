package com.example.ui.datamanagement

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.datamanagement.DmcAuditLogEntity
import com.example.data.datamanagement.DmcAuditStatus
import com.example.data.datamanagement.DmcBackupEntity
import com.example.data.datamanagement.DmcBackupType
import com.example.data.datamanagement.DmcDashboardMetrics
import com.example.data.datamanagement.DmcDatasetSnapshot
import com.example.data.datamanagement.DmcDiffCategory
import com.example.data.datamanagement.DmcEntityType
import com.example.data.datamanagement.DmcLaptopOverviewResponse
import com.example.data.datamanagement.DmcRecordSortOption
import com.example.data.datamanagement.DmcRecoveryPreview
import com.example.data.datamanagement.DmcRecoveryResult
import com.example.data.datamanagement.DmcRepository
import com.example.data.datamanagement.DmcScheduleConfig
import com.example.data.datamanagement.DmcSecurityStatus
import com.example.data.datamanagement.DmcSyncComparison
import com.example.data.datamanagement.DmcSyncReportEntity
import com.example.data.datamanagement.DmcUnifiedRecord
import com.example.data.local.ServerConfigStore
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class DmcTab(val label: String) {
  DASHBOARD("Dashboard"),
  VIEWER("Records"),
  BACKUPS("Backups"),
  SYNC("Manual Sync"),
  RECOVERY("Recovery"),
  AUDIT("Audit & Security"),
}

class DmcViewModel(
  private val dmcRepository: DmcRepository,
  private val serverConfigStore: ServerConfigStore,
  private val currentUserEmail: String,
  private val currentDisplayName: String,
  private val isLocalTestMode: Boolean,
) : ViewModel() {

  private val adminIdentity: String
    get() = currentUserEmail.ifBlank { currentDisplayName.ifBlank { "Administrator" } }

  val backups: StateFlow<List<DmcBackupEntity>> = dmcRepository.observeBackups()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  val auditLogs: StateFlow<List<DmcAuditLogEntity>> = dmcRepository.observeAuditLogs()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  val syncReports: StateFlow<List<DmcSyncReportEntity>> = dmcRepository.observeSyncReports()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  val scheduleConfig: StateFlow<DmcScheduleConfig> = dmcRepository.observeScheduleConfig()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DmcScheduleConfig())

  private val _securityStatus = MutableStateFlow(DmcSecurityStatus())
  val securityStatus: StateFlow<DmcSecurityStatus> = _securityStatus.asStateFlow()

  private val _liveSnapshot = MutableStateFlow(DmcDatasetSnapshot())
  val liveSnapshot: StateFlow<DmcDatasetSnapshot> = _liveSnapshot.asStateFlow()

  private val _unifiedRecords = MutableStateFlow<List<DmcUnifiedRecord>>(emptyList())
  val unifiedRecords: StateFlow<List<DmcUnifiedRecord>> = _unifiedRecords.asStateFlow()

  private val _metrics = MutableStateFlow(DmcDashboardMetrics())
  val metrics: StateFlow<DmcDashboardMetrics> = _metrics.asStateFlow()

  private val _laptopOverview = MutableStateFlow<DmcLaptopOverviewResponse?>(null)
  val laptopOverview: StateFlow<DmcLaptopOverviewResponse?> = _laptopOverview.asStateFlow()

  private val _isBusy = MutableStateFlow(false)
  val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

  // Sync Manager state
  private val _externalSnapshot = MutableStateFlow<DmcDatasetSnapshot?>(null)
  val externalSnapshot: StateFlow<DmcDatasetSnapshot?> = _externalSnapshot.asStateFlow()

  private val _syncComparison = MutableStateFlow<DmcSyncComparison?>(null)
  val syncComparison: StateFlow<DmcSyncComparison?> = _syncComparison.asStateFlow()

  private val _selectedSyncKeys = MutableStateFlow<Set<String>>(emptySet())
  val selectedSyncKeys: StateFlow<Set<String>> = _selectedSyncKeys.asStateFlow()

  // Recovery Manager state
  private val _recoveryBackupEntity = MutableStateFlow<DmcBackupEntity?>(null)
  val recoveryBackupEntity: StateFlow<DmcBackupEntity?> = _recoveryBackupEntity.asStateFlow()

  private val _recoverySnapshot = MutableStateFlow<DmcDatasetSnapshot?>(null)
  val recoverySnapshot: StateFlow<DmcDatasetSnapshot?> = _recoverySnapshot.asStateFlow()

  private val _recoveryPreview = MutableStateFlow<DmcRecoveryPreview?>(null)
  val recoveryPreview: StateFlow<DmcRecoveryPreview?> = _recoveryPreview.asStateFlow()

  private val _lastRecoveryResult = MutableStateFlow<DmcRecoveryResult?>(null)
  val lastRecoveryResult: StateFlow<DmcRecoveryResult?> = _lastRecoveryResult.asStateFlow()

  private val _feedback = MutableSharedFlow<String>(extraBufferCapacity = 12)
  val feedback: SharedFlow<String> = _feedback.asSharedFlow()

  init {
    viewModelScope.launch {
      refreshSecurityState()
      refreshDashboardAndRecords()
      // Check if an automatic scheduled backup is due on open
      if (_securityStatus.value.isEmailAuthorized) {
        val autoCreated = dmcRepository.runScheduledBackupIfDue(adminIdentity)
        if (autoCreated != null) {
          _feedback.tryEmit("Scheduled backup completed: ${autoCreated.fileName}")
          refreshDashboardAndRecords()
        }
      }
    }
  }

  fun refreshSecurityState() {
    viewModelScope.launch {
      val authorized = dmcRepository.securityManager.isEmailAuthorized(currentUserEmail, isLocalTestMode)
      val hasPin = dmcRepository.securityManager.hasPinConfigured()
      _securityStatus.value = _securityStatus.value.copy(
        isEmailAuthorized = authorized,
        currentEmail = adminIdentity,
        hasPinConfigured = hasPin,
        denialReason = if (authorized) "" else "Account '$currentUserEmail' is not in the authorized administrator list.",
      )
    }
  }

  fun setupPinAndUnlock(pin: String, confirmPin: String) {
    if (pin != confirmPin) {
      _feedback.tryEmit("PIN and confirmation do not match.")
      return
    }
    viewModelScope.launch {
      val res = dmcRepository.securityManager.configureAdminPin(pin)
      if (res.isSuccess) {
        _securityStatus.value = _securityStatus.value.copy(hasPinConfigured = true, isUnlocked = true)
        dmcRepository.recordAudit(adminIdentity, "ADMIN_PIN_SETUP", "security", "Administrator PIN configured & session unlocked", DmcAuditStatus.SUCCESS)
        refreshDashboardAndRecords()
        _feedback.tryEmit("Administrator PIN saved & unlocked.")
      } else {
        _feedback.tryEmit(res.exceptionOrNull()?.localizedMessage ?: "Invalid PIN")
      }
    }
  }

  fun verifyPinAndUnlock(pin: String) {
    viewModelScope.launch {
      val ok = dmcRepository.securityManager.verifyAdminPin(pin)
      if (ok) {
        _securityStatus.value = _securityStatus.value.copy(isUnlocked = true)
        dmcRepository.recordAudit(adminIdentity, "ADMIN_UNLOCK", "security", "Administrator unlocked Data Management Centre", DmcAuditStatus.SUCCESS)
        refreshDashboardAndRecords()
      } else {
        dmcRepository.recordAudit(adminIdentity, "ADMIN_UNLOCK", "security", "Incorrect administrator PIN attempt", DmcAuditStatus.FAILED)
        _feedback.tryEmit("Incorrect administrator PIN.")
      }
    }
  }

  fun lockAdminSession() {
    _securityStatus.value = _securityStatus.value.copy(isUnlocked = false)
  }

  fun addAuthorizedAdminEmail(email: String) {
    if (!_securityStatus.value.isUnlocked) return
    viewModelScope.launch {
      val res = dmcRepository.securityManager.addAuthorizedAdminEmail(email)
      if (res.isSuccess) {
        dmcRepository.recordAudit(adminIdentity, "ADMIN_EMAIL_ADD", email.trim(), "Authorized additional administrator email", DmcAuditStatus.SUCCESS)
        refreshSecurityState()
        _feedback.tryEmit("Added authorized admin: ${email.trim()}")
      } else {
        _feedback.tryEmit(res.exceptionOrNull()?.localizedMessage ?: "Failed")
      }
    }
  }

  fun refreshDashboardAndRecords() {
    viewModelScope.launch {
      val snap = dmcRepository.captureLiveSnapshot()
      _liveSnapshot.value = snap
      _unifiedRecords.value = dmcRepository.toUnifiedReadOnlyRecords(snap)

      val settings = serverConfigStore.getCurrentSettings()
      val laptopOv = if (settings.laptopServerEnabled && settings.laptopServerUrl.isNotBlank()) {
        dmcRepository.laptopApiClient.fetchOverview(settings.laptopServerUrl, settings.laptopApiToken).getOrNull()
      } else {
        null
      }
      _laptopOverview.value = laptopOv

      val bks = dmcRepository.dmcDao.getBackupsOnce()
      val auds = dmcRepository.dmcDao.getRecentAuditLogsOnce(250)
      _metrics.value = dmcRepository.buildDashboardMetrics(snap, bks, auds, laptopOv)
    }
  }

  fun createBackup(
    backupType: String,
    entities: Set<DmcEntityType>,
    format: String,
    notes: String = "",
    onShareReady: ((Uri, String) -> Unit)? = null,
  ) {
    if (!_securityStatus.value.isUnlocked) return
    viewModelScope.launch {
      _isBusy.value = true
      val res = dmcRepository.createBackup(
        backupType = backupType,
        selectedEntities = entities,
        format = format,
        adminIdentity = adminIdentity,
        notes = notes,
      )
      _isBusy.value = false
      if (res.isSuccess) {
        val manifest = res.getOrThrow()
        _feedback.tryEmit("Saved ${manifest.fileName} (${manifest.recordCount} records) into ${manifest.folderCategory}")
        refreshDashboardAndRecords()
        if (onShareReady != null) {
          val uri = dmcRepository.backupEngine.buildShareUri(manifest.localFilePath)
          if (uri != null) {
            onShareReady(uri, manifest.fileName)
          }
        }
      } else {
        _feedback.tryEmit("Backup failed: ${res.exceptionOrNull()?.localizedMessage ?: "Unknown"}")
      }
    }
  }

  fun verifyBackup(entity: DmcBackupEntity) {
    if (!_securityStatus.value.isUnlocked) return
    viewModelScope.launch {
      _isBusy.value = true
      val res = dmcRepository.verifyBackup(entity, adminIdentity)
      _isBusy.value = false
      _feedback.tryEmit("${entity.fileName}: ${res.message}")
      refreshDashboardAndRecords()
    }
  }

  fun updateSchedule(enabled: Boolean, intervalHours: Int) {
    if (!_securityStatus.value.isUnlocked) return
    viewModelScope.launch {
      dmcRepository.securityManager.updateAutoBackupSchedule(enabled, intervalHours)
      dmcRepository.recordAudit(
        adminIdentity,
        "SCHEDULE_UPDATE",
        "auto_backup",
        "Auto-backup set to ${if (enabled) "ON (${intervalHours}h)" else "OFF"}",
        DmcAuditStatus.SUCCESS,
      )
      _feedback.tryEmit("Scheduled backups ${if (enabled) "enabled (every ${intervalHours}h)" else "paused"}.")
    }
  }

  fun bindSafFolder(treeUri: Uri, label: String) {
    viewModelScope.launch {
      dmcRepository.securityManager.setSafFolderBinding(treeUri.toString(), label)
      dmcRepository.recordAudit(adminIdentity, "LAPTOP_FOLDER_BIND", label, "Authorized SAF backup folder: $label", DmcAuditStatus.SUCCESS)
      refreshDashboardAndRecords()
      _feedback.tryEmit("Authorized folder linked: $label")
    }
  }

  fun clearSafFolder() {
    viewModelScope.launch {
      dmcRepository.securityManager.clearSafFolderBinding()
      refreshDashboardAndRecords()
      _feedback.tryEmit("Unlinked external backup folder.")
    }
  }

  fun recordBackupDownloaded(entity: DmcBackupEntity) {
    viewModelScope.launch {
      dmcRepository.recordAudit(
        adminIdentity,
        "BACKUP_DOWNLOAD",
        entity.id,
        "Exported/shared backup file ${entity.fileName}",
        DmcAuditStatus.SUCCESS,
      )
    }
  }

  // Manual Sync Manager (Options A - H)
  fun downloadServerSnapshotToLaptopFolder(onShareReady: (Uri, String) -> Unit) {
    createBackup(
      backupType = DmcBackupType.FULL,
      entities = DmcEntityType.entries.toSet(),
      format = "JSON",
      notes = "Option A: Downloaded full server snapshot for laptop local archive",
      onShareReady = onShareReady,
    )
  }

  fun compareFromJsonText(rawJson: String, sourceLabel: String) {
    if (!_securityStatus.value.isUnlocked) return
    viewModelScope.launch {
      _isBusy.value = true
      val res = dmcRepository.compareWithExternalJson(rawJson, sourceLabel, adminIdentity)
      _isBusy.value = false
      if (res.isSuccess) {
        val (parsed, comp) = res.getOrThrow()
        _externalSnapshot.value = parsed.snapshot
        _syncComparison.value = comp
        _selectedSyncKeys.value = comp.differences
          .filter { it.safeToUpload }
          .map { "${it.entityType.jsonKey}:${it.recordId}" }
          .toSet()
        _feedback.tryEmit("Comparison ready: ${comp.differences.size} difference(s), ${comp.identicalCount} identical.")
      } else {
        _feedback.tryEmit("Comparison failed: ${res.exceptionOrNull()?.localizedMessage ?: "Invalid JSON"}")
      }
    }
  }

  fun compareAgainstLaptopServer() {
    if (!_securityStatus.value.isUnlocked) return
    viewModelScope.launch {
      _isBusy.value = true
      val settings = serverConfigStore.getCurrentSettings()
      val laptopJsonRes = dmcRepository.laptopApiClient.fetchLaptopServerExportJson(
        settings.laptopServerUrl,
        settings.laptopApiToken,
      )
      if (laptopJsonRes.isFailure) {
        _isBusy.value = false
        dmcRepository.recordAudit(adminIdentity, "SYNC_COMPARE_LAPTOP", "laptop_server", "Could not fetch laptop snapshot", DmcAuditStatus.FAILED)
        _feedback.tryEmit("Laptop Server unreachable: ${laptopJsonRes.exceptionOrNull()?.localizedMessage ?: "Check Wi-Fi URL"}")
        return@launch
      }
      _isBusy.value = false
      compareFromJsonText(laptopJsonRes.getOrThrow(), "Laptop Server (${settings.laptopServerUrl})")
    }
  }

  fun toggleSyncKeySelection(compositeKey: String) {
    val cur = _selectedSyncKeys.value.toMutableSet()
    if (compositeKey in cur) cur.remove(compositeKey) else cur.add(compositeKey)
    _selectedSyncKeys.value = cur
  }

  fun applySelectedLocalSyncChanges(allowConflictOverwrite: Boolean) {
    val ext = _externalSnapshot.value ?: return
    val comp = _syncComparison.value ?: return
    val chosenKeys = _selectedSyncKeys.value
    if (chosenKeys.isEmpty()) {
      _feedback.tryEmit("Select at least one record to upload/restore.")
      return
    }
    viewModelScope.launch {
      _isBusy.value = true
      val entities = comp.differences
        .filter { "${it.entityType.jsonKey}:${it.recordId}" in chosenKeys }
        .map { it.entityType }
        .toSet()
      val result = dmcRepository.executeConfirmedRestore(
        backupSnapshot = ext,
        selectedEntities = entities.ifEmpty { DmcEntityType.entries.toSet() },
        selectedRecordKeys = chosenKeys,
        allowOverwriteConflictsOrNewerServer = allowConflictOverwrite,
        confirmedByAdmin = true,
        adminIdentity = adminIdentity,
      )
      _isBusy.value = false
      _feedback.tryEmit(result.message)
      refreshDashboardAndRecords()
      // Re-run comparison after applying
      _syncComparison.value = null
      _externalSnapshot.value = null
    }
  }

  // Recovery Manager
  fun loadRecoveryPreview(
    backupEntity: DmcBackupEntity,
    selectedEntities: Set<DmcEntityType>,
  ) {
    if (!_securityStatus.value.isUnlocked) return
    viewModelScope.launch {
      _isBusy.value = true
      val res = dmcRepository.buildRecoveryPreviewFromFile(backupEntity, selectedEntities, adminIdentity)
      _isBusy.value = false
      if (res.isSuccess) {
        val (snap, preview) = res.getOrThrow()
        _recoveryBackupEntity.value = backupEntity
        _recoverySnapshot.value = snap
        _recoveryPreview.value = preview
      } else {
        _feedback.tryEmit("Preview failed: ${res.exceptionOrNull()?.localizedMessage ?: "Error"}")
      }
    }
  }

  fun executeConfirmedRecovery(
    selectedEntities: Set<DmcEntityType>,
    allowOverwriteNewerServer: Boolean,
  ) {
    val snap = _recoverySnapshot.value ?: return
    if (!_securityStatus.value.isUnlocked) return
    viewModelScope.launch {
      _isBusy.value = true
      val result = dmcRepository.executeConfirmedRestore(
        backupSnapshot = snap,
        selectedEntities = selectedEntities,
        selectedRecordKeys = emptySet(),
        allowOverwriteConflictsOrNewerServer = allowOverwriteNewerServer,
        confirmedByAdmin = true,
        adminIdentity = adminIdentity,
      )
      _isBusy.value = false
      _lastRecoveryResult.value = result
      _feedback.tryEmit(result.message)
      refreshDashboardAndRecords()
    }
  }

  fun filterAndSortRecords(
    records: List<DmcUnifiedRecord>,
    selectedEntity: DmcEntityType?,
    searchQuery: String,
    categoryFilter: String,
    dateFrom: String,
    dateTo: String,
    sortOption: DmcRecordSortOption,
  ): List<DmcUnifiedRecord> {
    val q = searchQuery.trim().lowercase()
    val filtered = records.filter { r ->
      val entityOk = selectedEntity == null || r.entityType == selectedEntity
      val catOk = categoryFilter == "ALL" || r.categoryTag.equals(categoryFilter, ignoreCase = true) || r.status.equals(categoryFilter, ignoreCase = true)
      val dateFromOk = dateFrom.isBlank() || r.recordDate.isBlank() || r.recordDate >= dateFrom.trim()
      val dateToOk = dateTo.isBlank() || r.recordDate.isBlank() || r.recordDate <= dateTo.trim()
      val searchOk = q.isEmpty() ||
        r.title.lowercase().contains(q) ||
        r.code.lowercase().contains(q) ||
        r.subtitle.lowercase().contains(q) ||
        r.id.lowercase().contains(q) ||
        r.status.lowercase().contains(q)
      entityOk && catOk && dateFromOk && dateToOk && searchOk
    }
    return when (sortOption) {
      DmcRecordSortOption.UPDATED_DESC -> filtered.sortedByDescending { it.updatedAtMillis }
      DmcRecordSortOption.UPDATED_ASC -> filtered.sortedBy { it.updatedAtMillis }
      DmcRecordSortOption.TITLE_ASC -> filtered.sortedBy { it.title.lowercase() }
      DmcRecordSortOption.TITLE_DESC -> filtered.sortedByDescending { it.title.lowercase() }
      DmcRecordSortOption.ENTITY -> filtered.sortedWith(compareBy({ it.entityType.ordinal }, { it.title.lowercase() }))
    }
  }
}
