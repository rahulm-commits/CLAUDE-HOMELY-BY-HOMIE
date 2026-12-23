package com.example.ui.datamanagement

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.datamanagement.DmcAuditLogEntity
import com.example.data.datamanagement.DmcAuditStatus
import com.example.data.datamanagement.DmcBackupEntity
import com.example.data.datamanagement.DmcEntityType
import com.example.data.datamanagement.DmcRecoveryPreview
import com.example.data.datamanagement.DmcRecoveryResult
import com.example.data.datamanagement.DmcScheduleConfig
import com.example.data.datamanagement.DmcSecurityStatus
import com.example.ui.theme.semanticColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DmcAdminSecurityGate(
  securityStatus: DmcSecurityStatus,
  onSetupPin: (pin: String, confirmPin: String) -> Unit,
  onUnlockWithPin: (pin: String) -> Unit,
) {
  var pinInput by remember { mutableStateOf("") }
  var confirmPinInput by remember { mutableStateOf("") }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .padding(20.dp),
    verticalArrangement = Arrangement.Center,
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Card(
      shape = RoundedCornerShape(20.dp),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          Icon(Icons.Rounded.AdminPanelSettings, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
          Column {
            Text("Administrator Security Gate", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("Account: ${securityStatus.currentEmail}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        }

        if (!securityStatus.isEmailAuthorized) {
          Surface(color = MaterialTheme.semanticColors.dangerContainer, shape = RoundedCornerShape(12.dp)) {
            Text(
              text = securityStatus.denialReason.ifBlank { "Access denied: administrator privileges required." },
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.semanticColors.danger,
              modifier = Modifier.padding(12.dp),
            )
          }
        } else if (!securityStatus.hasPinConfigured) {
          Text(
            text = "First-time setup: Create a secure Administrator PIN (stored locally as a salted PBKDF2-SHA256 hash) to protect backups, sync & restore.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedTextField(
            value = pinInput,
            onValueChange = { pinInput = it },
            label = { Text("Create Admin PIN (min 4 chars)") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("dmc_setup_pin_input"),
          )
          OutlinedTextField(
            value = confirmPinInput,
            onValueChange = { confirmPinInput = it },
            label = { Text("Confirm Admin PIN") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("dmc_confirm_pin_input"),
          )
          Button(
            onClick = { onSetupPin(pinInput, confirmPinInput) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("dmc_save_pin_button"),
          ) {
            Text("Set PIN & Unlock Vault")
          }
        } else {
          Text(
            text = "Enter your Administrator PIN to open the Data Management Centre.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedTextField(
            value = pinInput,
            onValueChange = { pinInput = it },
            label = { Text("Administrator PIN") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("dmc_unlock_pin_input"),
          )
          Button(
            onClick = { onUnlockWithPin(pinInput) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("dmc_unlock_button"),
          ) {
            Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Unlock Data Management Centre")
          }
        }
      }
    }
  }
}

@Composable
fun DmcRecoveryTab(
  backups: List<DmcBackupEntity>,
  selectedBackup: DmcBackupEntity?,
  preview: DmcRecoveryPreview?,
  lastResult: DmcRecoveryResult?,
  onLoadPreview: (DmcBackupEntity, Set<DmcEntityType>) -> Unit,
  onVerifyBackup: (DmcBackupEntity) -> Unit,
  onExecuteRestore: (Set<DmcEntityType>, Boolean) -> Unit,
) {
  val dateFmt = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }
  var chosenEntities by remember { mutableStateOf(DmcEntityType.entries.toSet()) }
  var allowOverwriteNewer by remember { mutableStateOf(false) }
  var showConfirmModal by remember { mutableStateOf(false) }
  var confirmPhrase by remember { mutableStateOf("") }

  val jsonBackups = remember(backups) { backups.filter { it.format.equals("JSON", ignoreCase = true) } }

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .testTag("dmc_recovery_list"),
    contentPadding = PaddingValues(14.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Surface(
        color = MaterialTheme.semanticColors.warningContainer,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.semanticColors.warning.copy(alpha = 0.5f)),
      ) {
        Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Rounded.Shield, contentDescription = null, tint = MaterialTheme.semanticColors.warning)
          Text(
            text = "Safe Recovery Policy: A fresh PRE_RESTORE snapshot of current server/app data is ALWAYS created automatically before any restoration runs.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.semanticColors.warning,
          )
        }
      }
    }

    if (lastResult != null) {
      item {
        Surface(
          color = if (lastResult.success) MaterialTheme.semanticColors.successContainer else MaterialTheme.semanticColors.dangerContainer,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(lastResult.message, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
            if (lastResult.failedDetails.isNotEmpty()) {
              lastResult.failedDetails.forEach { detail ->
                Text("• $detail", style = MaterialTheme.typography.labelSmall)
              }
            } else if (lastResult.cloudSyncWarning.isNotBlank()) {
              Text("Notes: ${lastResult.cloudSyncWarning}", style = MaterialTheme.typography.labelSmall)
            }
          }
        }
      }
    }

    item {
      Text("Select Entity Scopes & Backup Point", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
      LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
        items(DmcEntityType.entries) { et ->
          val on = et in chosenEntities
          FilterChipBox(et.displayLabel, on) {
            chosenEntities = if (on && chosenEntities.size > 1) chosenEntities - et else chosenEntities + et
          }
        }
      }
    }

    items(jsonBackups, key = { it.id }) { bk ->
      val isSelected = selectedBackup?.id == bk.id
      Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
      ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(bk.fileName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
          Text(
            text = "${dateFmt.format(Date(bk.createdAtMillis))} • ${bk.recordCount} records • ${bk.verificationStatus}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onVerifyBackup(bk) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
              Icon(Icons.Rounded.VerifiedUser, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Verify")
            }
            Button(
              onClick = { onLoadPreview(bk, chosenEntities) },
              modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("dmc_preview_restore_btn_${bk.id}"),
            ) {
              Text("Preview Restore")
            }
          }
        }
      }
    }

    if (preview != null) {
      item {
        Card(
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Restoration Preview: ${preview.backupName}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text("Integrity: ${preview.integrityResult.message}", style = MaterialTheme.typography.bodySmall, color = if (preview.integrityResult.isValid) MaterialTheme.semanticColors.success else MaterialTheme.semanticColors.danger)
            Text("Eligible Inserts: ${preview.toInsertCount} • Safe Updates: ${preview.toUpdateSafeCount}", style = MaterialTheme.typography.bodySmall)
            Text("Protected Newer Server Records: ${preview.protectedNewerServerCount} • Conflicts: ${preview.conflictCount}", style = MaterialTheme.typography.bodySmall)
            if (preview.immutableCloudOrdersNote.isNotBlank()) {
              Text(preview.immutableCloudOrdersNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.semanticColors.warning)
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text("Allow overwriting newer server records / conflicts", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
              Switch(checked = allowOverwriteNewer, onCheckedChange = { allowOverwriteNewer = it })
            }
            Button(
              onClick = { confirmPhrase = ""; showConfirmModal = true },
              enabled = preview.integrityResult.isValid,
              colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.semanticColors.danger),
              modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("dmc_execute_restore_btn"),
            ) {
              Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text("Restore Selected Snapshot")
            }
          }
        }
      }
    }
  }

  if (showConfirmModal && preview != null) {
    AlertDialog(
      onDismissRequest = { showConfirmModal = false },
      icon = { Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.semanticColors.danger) },
      title = { Text("Confirm Administrator Restore") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "This will restore records from ${preview.backupName} after automatically saving a fresh PRE_RESTORE checkpoint. Type RESTORE below to confirm.",
            style = MaterialTheme.typography.bodySmall,
          )
          OutlinedTextField(
            value = confirmPhrase,
            onValueChange = { confirmPhrase = it },
            label = { Text("Type RESTORE to proceed") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("dmc_confirm_restore_input"),
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            showConfirmModal = false
            onExecuteRestore(chosenEntities, allowOverwriteNewer)
          },
          enabled = confirmPhrase.trim().equals("RESTORE", ignoreCase = false),
          modifier = Modifier.testTag("dmc_confirm_restore_button"),
        ) {
          Text("Confirm Restore")
        }
      },
      dismissButton = {
        TextButton(onClick = { showConfirmModal = false }) { Text("Cancel") }
      },
    )
  }
}

@Composable
fun DmcAuditAndSecurityTab(
  auditLogs: List<DmcAuditLogEntity>,
  scheduleConfig: DmcScheduleConfig,
  currentAdminEmail: String,
  onAddAdminEmail: (String) -> Unit,
  onLockSession: () -> Unit,
) {
  val dateFmt = remember { SimpleDateFormat("dd MMM yyyy, HH:mm:ss", Locale.getDefault()) }
  var newAdminEmail by remember { mutableStateOf("") }

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .testTag("dmc_audit_list"),
    contentPadding = PaddingValues(14.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Administrator Access Control", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
          Text("Signed-in Admin: $currentAdminEmail", style = MaterialTheme.typography.bodySmall)
          Text(
            text = "Authorized Emails: ${scheduleConfig.authorizedAdminEmails.joinToString(", ")}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
              value = newAdminEmail,
              onValueChange = { newAdminEmail = it },
              label = { Text("Add Authorized Admin Email") },
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
            Button(
              onClick = {
                onAddAdminEmail(newAdminEmail)
                newAdminEmail = ""
              },
              modifier = Modifier.heightIn(min = 48.dp),
            ) {
              Icon(Icons.Rounded.PersonAdd, contentDescription = "Add Admin")
            }
          }
          OutlinedButton(
            onClick = onLockSession,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
          ) {
            Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Lock Vault Session Now")
          }
        }
      }
    }

    item {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(Icons.Rounded.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Text("Immutable Append-Only Audit Log (${auditLogs.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
      }
    }

    items(auditLogs, key = { it.id }) { log ->
      val statusColor = when (log.status) {
        DmcAuditStatus.SUCCESS -> MaterialTheme.semanticColors.success
        DmcAuditStatus.BLOCKED -> MaterialTheme.semanticColors.warning
        else -> MaterialTheme.semanticColors.danger
      }
      Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f)),
      ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(log.operationType, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(log.status, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = statusColor)
          }
          Text(log.summary, style = MaterialTheme.typography.bodySmall)
          HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
          Text(
            text = "${dateFmt.format(Date(log.timestampMillis))} • ${log.adminIdentity} • Hash ${log.entryHash.take(12)}...",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}
