package com.example.ui.datamanagement

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.HomelyDetailTopBar
import com.example.ui.theme.semanticColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DmcMainScreen(
  viewModel: DmcViewModel,
  onBack: () -> Unit,
) {
  BackHandler(onBack = onBack)

  val context = LocalContext.current
  val securityStatus by viewModel.securityStatus.collectAsStateWithLifecycle()
  val metrics by viewModel.metrics.collectAsStateWithLifecycle()
  val unifiedRecords by viewModel.unifiedRecords.collectAsStateWithLifecycle()
  val backups by viewModel.backups.collectAsStateWithLifecycle()
  val auditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()
  val syncReports by viewModel.syncReports.collectAsStateWithLifecycle()
  val scheduleConfig by viewModel.scheduleConfig.collectAsStateWithLifecycle()
  val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
  val syncComparison by viewModel.syncComparison.collectAsStateWithLifecycle()
  val selectedSyncKeys by viewModel.selectedSyncKeys.collectAsStateWithLifecycle()
  val recoveryBackupEntity by viewModel.recoveryBackupEntity.collectAsStateWithLifecycle()
  val recoveryPreview by viewModel.recoveryPreview.collectAsStateWithLifecycle()
  val lastRecoveryResult by viewModel.lastRecoveryResult.collectAsStateWithLifecycle()
  val laptopOverview by viewModel.laptopOverview.collectAsStateWithLifecycle()

  var activeTab by rememberSaveable { mutableStateOf(DmcTab.DASHBOARD) }
  val snackbarHostState = remember { SnackbarHostState() }

  LaunchedEffect(viewModel) {
    viewModel.feedback.collect { msg ->
      snackbarHostState.showSnackbar(msg)
    }
  }

  val shareFile: (Uri, String) -> Unit = { uri, title ->
    val mime = if (title.endsWith(".csv", ignoreCase = true)) "text/csv" else "application/json"
    val intent = Intent(Intent.ACTION_SEND).apply {
      type = mime
      putExtra(Intent.EXTRA_STREAM, uri)
      putExtra(Intent.EXTRA_SUBJECT, "Homely Data Management: $title")
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching {
      context.startActivity(
        Intent.createChooser(intent, "Save or Share $title").apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      )
    }
  }

  Scaffold(
    contentWindowInsets = WindowInsets.safeDrawing,
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    topBar = {
      Column(modifier = Modifier.fillMaxWidth()) {
        HomelyDetailTopBar(
          title = "Data Management Centre",
          subtitle = "Admin Vault • Backups, Sync & Recovery",
          leadingIcon = Icons.Rounded.AdminPanelSettings,
          backTestTag = "dmc_back_button",
          onBack = onBack,
          actions = {
            if (securityStatus.isUnlocked) {
              IconButton(
                onClick = { viewModel.refreshDashboardAndRecords() },
                modifier = Modifier.testTag("dmc_refresh_button"),
              ) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh DMC metrics")
              }
              IconButton(
                onClick = { viewModel.lockAdminSession() },
                modifier = Modifier.testTag("dmc_lock_button"),
              ) {
                Icon(
                  Icons.Rounded.Lock,
                  contentDescription = "Lock Admin Session",
                  tint = MaterialTheme.semanticColors.warning,
                )
              }
            }
          },
        )
        if (isBusy) {
          LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        if (securityStatus.isEmailAuthorized && securityStatus.isUnlocked) {
          LazyRow(
            modifier = Modifier
              .fillMaxWidth()
              .background(MaterialTheme.colorScheme.surface)
              .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            items(DmcTab.entries) { tab ->
              val selected = tab == activeTab
              Surface(
                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                  .clip(RoundedCornerShape(10.dp))
                  .clickable { activeTab = tab }
                  .testTag("dmc_tab_${tab.name.lowercase()}"),
              ) {
                Text(
                  text = tab.label,
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                  color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
              }
            }
          }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
      }
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .background(MaterialTheme.colorScheme.background),
    ) {
      if (!securityStatus.isEmailAuthorized || !securityStatus.isUnlocked) {
        DmcAdminSecurityGate(
          securityStatus = securityStatus,
          onSetupPin = { pin, confirm -> viewModel.setupPinAndUnlock(pin, confirm) },
          onUnlockWithPin = { pin -> viewModel.verifyPinAndUnlock(pin) },
        )
      } else {
        when (activeTab) {
          DmcTab.DASHBOARD -> DmcDashboardTab(
            metrics = metrics,
            scheduleConfig = scheduleConfig,
            laptopOverview = laptopOverview,
            onQuickBackupClick = {
              viewModel.createBackup(
                backupType = com.example.data.datamanagement.DmcBackupType.FULL,
                entities = com.example.data.datamanagement.DmcEntityType.entries.toSet(),
                format = "JSON",
                notes = "Quick Full Backup from DMC Dashboard",
              )
            },
            onOpenTab = { activeTab = it },
          )

          DmcTab.VIEWER -> DmcReadOnlyViewerTab(
            viewModel = viewModel,
            records = unifiedRecords,
            onExportSelection = { entities, format ->
              viewModel.createBackup(
                backupType = com.example.data.datamanagement.DmcBackupType.SELECTIVE,
                entities = entities,
                format = format,
                notes = "Selective Read-Only Export from Record Viewer",
                onShareReady = shareFile,
              )
            },
          )

          DmcTab.BACKUPS -> DmcBackupStorageTab(
            backups = backups,
            scheduleConfig = scheduleConfig,
            onCreateBackup = { type, entities, format ->
              viewModel.createBackup(type, entities, format)
            },
            onVerifyBackup = { viewModel.verifyBackup(it) },
            onShareBackup = { entity ->
              val uri = com.example.data.datamanagement.DmcBackupEngine(context).buildShareUri(entity.localFilePath)
              if (uri != null) {
                viewModel.recordBackupDownloaded(entity)
                shareFile(uri, entity.fileName)
              }
            },
            onToggleSchedule = { enabled, hrs -> viewModel.updateSchedule(enabled, hrs) },
            onBindSafFolder = { uri, label -> viewModel.bindSafFolder(uri, label) },
            onClearSafFolder = { viewModel.clearSafFolder() },
          )

          DmcTab.SYNC -> DmcManualSyncTab(
            comparison = syncComparison,
            selectedKeys = selectedSyncKeys,
            syncReports = syncReports,
            onDownloadServerToLaptop = {
              viewModel.downloadServerSnapshotToLaptopFolder(shareFile)
            },
            onCompareLaptopServer = { viewModel.compareAgainstLaptopServer() },
            onCompareUploadedJson = { json, label -> viewModel.compareFromJsonText(json, label) },
            onToggleKey = { viewModel.toggleSyncKeySelection(it) },
            onApplySelectedSync = { allowOverwrite ->
              viewModel.applySelectedLocalSyncChanges(allowOverwrite)
            },
          )

          DmcTab.RECOVERY -> DmcRecoveryTab(
            backups = backups,
            selectedBackup = recoveryBackupEntity,
            preview = recoveryPreview,
            lastResult = lastRecoveryResult,
            onLoadPreview = { entity, entities -> viewModel.loadRecoveryPreview(entity, entities) },
            onVerifyBackup = { viewModel.verifyBackup(it) },
            onExecuteRestore = { entities, allowOverwrite ->
              viewModel.executeConfirmedRecovery(entities, allowOverwrite)
            },
          )

          DmcTab.AUDIT -> DmcAuditAndSecurityTab(
            auditLogs = auditLogs,
            scheduleConfig = scheduleConfig,
            currentAdminEmail = securityStatus.currentEmail,
            onAddAdminEmail = { viewModel.addAuthorizedAdminEmail(it) },
            onLockSession = { viewModel.lockAdminSession() },
          )
        }
      }
    }
  }
}
