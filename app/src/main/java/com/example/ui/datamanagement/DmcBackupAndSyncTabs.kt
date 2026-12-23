package com.example.ui.datamanagement

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material3.TextField
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.datamanagement.DmcBackupEntity
import com.example.data.datamanagement.DmcBackupType
import com.example.data.datamanagement.DmcDiffCategory
import com.example.data.datamanagement.DmcEntityType
import com.example.data.datamanagement.DmcScheduleConfig
import com.example.data.datamanagement.DmcSyncComparison
import com.example.data.datamanagement.DmcSyncReportEntity
import com.example.data.datamanagement.DmcVerificationStatus
import com.example.ui.theme.semanticColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DmcBackupStorageTab(
  backups: List<DmcBackupEntity>,
  scheduleConfig: DmcScheduleConfig,
  onCreateBackup: (backupType: String, entities: Set<DmcEntityType>, format: String) -> Unit,
  onVerifyBackup: (DmcBackupEntity) -> Unit,
  onShareBackup: (DmcBackupEntity) -> Unit,
  onToggleSchedule: (Boolean, Int) -> Unit,
  onBindSafFolder: (android.net.Uri, String) -> Unit,
  onClearSafFolder: () -> Unit,
) {
  val context = LocalContext.current
  val dateFmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }
  var selectedEntities by remember { mutableStateOf(DmcEntityType.entries.toSet()) }
  var selectedIntervalHrs by remember(scheduleConfig.intervalHours) { mutableIntStateOf(scheduleConfig.intervalHours) }

  val folderPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocumentTree()
  ) { uri ->
    if (uri != null) {
      runCatching {
        context.contentResolver.takePersistableUriPermission(
          uri,
          Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        )
      }
      onBindSafFolder(uri, uri.lastPathSegment ?: "Authorized Folder")
    }
  }

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .testTag("dmc_backup_list"),
    contentPadding = PaddingValues(14.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // 1. Create Backup Controls
    item {
      Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("Create Timestamped Verified Backup", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
          Text(
            text = "Creates an immutable SHA-256 signed copy without overwriting previous backups.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(DmcEntityType.entries) { et ->
              val checked = et in selectedEntities
              FilterChipBox(et.displayLabel, checked) {
                selectedEntities = if (checked && selectedEntities.size > 1) selectedEntities - et else selectedEntities + et
              }
            }
          }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
              onClick = { onCreateBackup(DmcBackupType.FULL, DmcEntityType.entries.toSet(), "JSON") },
              modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("dmc_create_full_backup_btn"),
            ) {
              Icon(Icons.Rounded.Backup, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(5.dp))
              Text("Full JSON")
            }
            OutlinedButton(
              onClick = { onCreateBackup(DmcBackupType.SELECTIVE, selectedEntities, "CSV") },
              modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("dmc_create_selective_csv_btn"),
            ) {
              Text("Selective CSV")
            }
          }
          OutlinedButton(
            onClick = { onCreateBackup(DmcBackupType.SELECTIVE, selectedEntities, "JSON") },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
          ) {
            Text("Selective JSON (${selectedEntities.size} entity types)")
          }
        }
      }
    }

    // 2. Laptop Data Storage & Scheduled Auto-Backup Card
    item {
      Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Laptop Data Storage & Folder Structure", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
          Text(
            text = "Standard hierarchy: B2B_TRANSPORT_BACKUPS / {Full_Backups, Selective_Exports, Recovery_Points, Backup_Reports}",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = if (scheduleConfig.safTreeUri.isNotBlank()) {
              "Linked Folder: ${scheduleConfig.safTreeLabel}"
            } else {
              "Authorize a Downloads, Syncthing, Drive, or USB folder via Android SAF so backups auto-write into B2B_TRANSPORT_BACKUPS/."
            },
            style = MaterialTheme.typography.bodySmall,
          )
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
              onClick = { folderPicker.launch(null) },
              modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("dmc_bind_saf_folder_btn"),
            ) {
              Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text(if (scheduleConfig.safTreeUri.isBlank()) "Select Backup Folder" else "Change Folder")
            }
            if (scheduleConfig.safTreeUri.isNotBlank()) {
              OutlinedButton(onClick = onClearSafFolder, modifier = Modifier.heightIn(min = 48.dp)) { Text("Unlink") }
            }
          }

          HorizontalDivider()
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("Scheduled Automatic Backups", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
              Text("Runs verified full backup every ${selectedIntervalHrs}h when opened", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(
              checked = scheduleConfig.autoBackupEnabled,
              onCheckedChange = { onToggleSchedule(it, selectedIntervalHrs) },
              modifier = Modifier.testTag("dmc_schedule_switch"),
            )
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(6, 12, 24).forEach { hrs ->
              FilterChipBox("Every ${hrs}h", selectedIntervalHrs == hrs) {
                selectedIntervalHrs = hrs
                if (scheduleConfig.autoBackupEnabled) onToggleSchedule(true, hrs)
              }
            }
          }
        }
      }
    }

    // 3. Backup History List
    item {
      Text("Verified Backup History (${backups.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    }

    items(backups, key = { it.id }) { bk ->
      val verified = bk.verificationStatus == DmcVerificationStatus.VERIFIED
      Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, if (verified) MaterialTheme.semanticColors.success.copy(alpha = 0.45f) else MaterialTheme.semanticColors.danger.copy(alpha = 0.45f)),
      ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(bk.fileName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Surface(
              color = if (verified) MaterialTheme.semanticColors.successContainer else MaterialTheme.semanticColors.dangerContainer,
              shape = RoundedCornerShape(6.dp),
            ) {
              Text(
                text = bk.verificationStatus,
                style = MaterialTheme.typography.labelSmall,
                color = if (verified) MaterialTheme.semanticColors.success else MaterialTheme.semanticColors.danger,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
              )
            }
          }
          Text(
            text = "${bk.folderCategory} • ${bk.recordCount} recs • ${"%.1f".format(Locale.US, (bk.fileSizeBytes / 1024.0).coerceAtLeast(0.1))} KB • ${dateFmt.format(Date(bk.createdAtMillis))}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = "SHA-256: ${bk.sha256Checksum.take(24)}...",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
          )
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onVerifyBackup(bk) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
              Icon(Icons.Rounded.VerifiedUser, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Verify")
            }
            Button(onClick = { onShareBackup(bk) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
              Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Download / Save")
            }
          }
        }
      }
    }
  }
}

@Composable
fun DmcManualSyncTab(
  comparison: DmcSyncComparison?,
  selectedKeys: Set<String>,
  syncReports: List<DmcSyncReportEntity>,
  onDownloadServerToLaptop: () -> Unit,
  onCompareLaptopServer: () -> Unit,
  onCompareUploadedJson: (String, String) -> Unit,
  onToggleKey: (String) -> Unit,
  onApplySelectedSync: (Boolean) -> Unit,
) {
  val context = LocalContext.current
  var allowConflictOverwrite by remember { mutableStateOf(false) }
  var showReportModal by remember { mutableStateOf<DmcSyncComparison?>(null) }

  val filePicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri ->
    if (uri != null) {
      runCatching {
        context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
      }.onSuccess { text ->
        if (text.isNotBlank()) {
          onCompareUploadedJson(text, uri.lastPathSegment ?: "Picked Backup File")
        }
      }
    }
  }

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .testTag("dmc_sync_list"),
    contentPadding = PaddingValues(14.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Manual Synchronization Manager (A–H)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
          Text(
            text = "Compare local/laptop backup data against live server records using IDs, content digests & timestamps. Newer server data is NEVER automatically overwritten.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Button(
            onClick = onDownloadServerToLaptop,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("dmc_sync_download_server_btn"),
          ) {
            Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("A. Download Server Data to Laptop")
          }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
              onClick = onCompareLaptopServer,
              modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("dmc_sync_compare_laptop_btn"),
            ) {
              Icon(Icons.Rounded.CompareArrows, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("C. Compare Laptop")
            }
            OutlinedButton(
              onClick = { filePicker.launch(arrayOf("application/json", "*/*")) },
              modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("dmc_sync_pick_file_btn"),
            ) {
              Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("B. Pick Local JSON")
            }
          }
        }
      }
    }

    if (comparison != null) {
      item {
        Card(
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.semanticColors.info.copy(alpha = 0.4f)),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Comparison Preview (${comparison.sourceLabel})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(comparison.reportSummary, style = MaterialTheme.typography.bodySmall)
            Text("D. Missing on Server: ${comparison.missingOnServerCount} | Missing Locally: ${comparison.missingLocallyCount}", style = MaterialTheme.typography.labelSmall)
            Text("E. Newer Local: ${comparison.modifiedNewerLocalCount} | F. Protected Newer Server: ${comparison.modifiedNewerServerCount} | Conflicts: ${comparison.conflictCount}", style = MaterialTheme.typography.labelSmall)
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text("Allow admin override of conflicts/newer server", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
              Switch(checked = allowConflictOverwrite, onCheckedChange = { allowConflictOverwrite = it })
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Button(
                onClick = { onApplySelectedSync(allowConflictOverwrite) },
                enabled = selectedKeys.isNotEmpty(),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("dmc_sync_apply_btn"),
              ) {
                Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("G. Restore/Upload (${selectedKeys.size})")
              }
              OutlinedButton(
                onClick = { showReportModal = comparison },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
              ) {
                Text("H. Sync Report")
              }
            }
          }
        }
      }

      items(comparison.differences, key = { "${it.entityType.jsonKey}:${it.recordId}:${it.category.name}" }) { diff ->
        val composite = "${diff.entityType.jsonKey}:${diff.recordId}"
        val checked = composite in selectedKeys
        val canSelect = !diff.category.isConflictOrProtected || allowConflictOverwrite
        Card(
          shape = RoundedCornerShape(12.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(
            1.dp,
            if (diff.category == DmcDiffCategory.MODIFIED_NEWER_SERVER || diff.category == DmcDiffCategory.CONFLICT) {
              MaterialTheme.semanticColors.warning.copy(alpha = 0.5f)
            } else {
              MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
            },
          ),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clickable(enabled = canSelect) { onToggleKey(composite) }
              .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Checkbox(
              checked = checked,
              onCheckedChange = if (canSelect) ({ onToggleKey(composite) }) else null,
              enabled = canSelect,
            )
            Column(modifier = Modifier.weight(1f)) {
              Text("[${diff.entityType.jsonKey}] ${diff.title}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
              Text(diff.category.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
              Text("Local: ${diff.localSummary}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              Text("Server: ${diff.serverSummary}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
          }
        }
      }
    }

    if (syncReports.isNotEmpty()) {
      item {
        Text("Generated Synchronization Reports (${syncReports.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
      }
      items(syncReports.take(10), key = { it.id }) { rep ->
        Card(
          shape = RoundedCornerShape(12.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
          Column(modifier = Modifier.padding(12.dp)) {
            Text(rep.sourceLabel, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Text(rep.summary, style = MaterialTheme.typography.bodySmall)
          }
        }
      }
    }
  }

  showReportModal?.let { rep ->
    AlertDialog(
      onDismissRequest = { showReportModal = null },
      title = { Text("Synchronization Report") },
      text = {
        Text(rep.reportJson.take(3500), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
      },
      confirmButton = {
        TextButton(onClick = { showReportModal = null }) { Text("Close") }
      },
    )
  }
}
