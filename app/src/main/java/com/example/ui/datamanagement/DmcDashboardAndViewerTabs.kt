package com.example.ui.datamanagement

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.datamanagement.DmcDashboardMetrics
import com.example.data.datamanagement.DmcEntityType
import com.example.data.datamanagement.DmcLaptopOverviewResponse
import com.example.data.datamanagement.DmcRecordSortOption
import com.example.data.datamanagement.DmcScheduleConfig
import com.example.data.datamanagement.DmcUnifiedRecord
import com.example.ui.theme.semanticColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DmcDashboardTab(
  metrics: DmcDashboardMetrics,
  scheduleConfig: DmcScheduleConfig,
  laptopOverview: DmcLaptopOverviewResponse?,
  onQuickBackupClick: () -> Unit,
  onOpenTab: (DmcTab) -> Unit,
) {
  val dateFmt = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .testTag("dmc_dashboard_list"),
    contentPadding = PaddingValues(14.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "Independent Operations Vault Summary",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
          )
          Text(
            text = "Live read-only telemetry across Customers, Transportation Orders, Bookings, Drivers, Vehicles, Catalog & Ledger.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Button(
              onClick = onQuickBackupClick,
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("dmc_quick_backup_btn"),
            ) {
              Icon(Icons.Rounded.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text("Full Backup Now", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OutlinedButton(
              onClick = { onOpenTab(DmcTab.SYNC) },
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("dmc_quick_sync_btn"),
            ) {
              Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text("Sync Manager", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
          }
        }
      }
    }

    // Core KPI Grid (Total records, Customers, Orders, Bookings, Drivers, Vehicles)
    item {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          DmcKpiTile("Total DB Records", "${metrics.totalRecords}", Icons.Rounded.Storage, MaterialTheme.colorScheme.primary, Modifier.weight(1f))
          DmcKpiTile("Customers (Shops)", "${metrics.totalCustomers} (${metrics.activeCustomers} active)", Icons.Rounded.People, MaterialTheme.semanticColors.info, Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          DmcKpiTile("Transport Orders", "${metrics.totalOrders}", Icons.Rounded.ShoppingCart, MaterialTheme.semanticColors.success, Modifier.weight(1f))
          DmcKpiTile("Active Bookings", "${metrics.totalBookings}", Icons.Rounded.ReceiptLong, MaterialTheme.semanticColors.warning, Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          DmcKpiTile("Drivers", "${metrics.totalDrivers}", Icons.Rounded.People, MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
          DmcKpiTile("Vehicles", "${metrics.totalVehicles}", Icons.Rounded.DirectionsCar, MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          DmcKpiTile("Products & Stocks", "${metrics.totalProducts} / ${metrics.totalStocks}", Icons.Rounded.Inventory2, MaterialTheme.colorScheme.primary, Modifier.weight(1f))
          DmcKpiTile("Recovery Points", "${metrics.availableRecoveryPoints}", Icons.Rounded.Restore, MaterialTheme.semanticColors.success, Modifier.weight(1f))
        }
      }
    }

    // Health & Status Card
    item {
      Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Infrastructure & Backup Health", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
          DmcStatusRow("Server DB (Cloud)", metrics.cloudServerStatus, Icons.Rounded.CloudDone)
          DmcStatusRow("Laptop Server", metrics.laptopServerStatus, Icons.Rounded.Computer)
          if (laptopOverview != null && laptopOverview.reachable) {
            DmcStatusRow("Laptop Vault Dir", laptopOverview.backupsRootDir, Icons.Rounded.Storage)
          }
          DmcStatusRow("Backup Storage", metrics.backupStorageStatus, Icons.Rounded.Storage)
          DmcStatusRow("Sync Status", metrics.syncStatus, Icons.Rounded.Sync)
          val lastBkTime = if (metrics.lastSuccessfulBackupAtMillis > 0L) {
            dateFmt.format(Date(metrics.lastSuccessfulBackupAtMillis))
          } else {
            "Never"
          }
          DmcStatusRow("Last Verified Backup", "$lastBkTime (${metrics.lastSuccessfulBackupName})", Icons.Rounded.CheckCircle)
          DmcStatusRow("Latest Local Backup", metrics.latestLocalBackupInfo, Icons.Rounded.History)
          DmcStatusRow(
            "Auto-Backup Schedule",
            if (scheduleConfig.autoBackupEnabled) "Enabled every ${scheduleConfig.intervalHours}h" else "Manual only",
            Icons.Rounded.Backup,
          )
        }
      }
    }
  }
}

@Composable
private fun DmcKpiTile(
  label: String,
  value: String,
  icon: ImageVector,
  accent: Color,
  modifier: Modifier = Modifier,
) {
  Card(
    modifier = modifier,
    shape = RoundedCornerShape(14.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Icon(imageVector = icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
      Text(text = value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

@Composable
private fun DmcStatusRow(label: String, value: String, icon: ImageVector) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.Top,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Icon(imageVector = icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp).padding(top = 2.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      Text(text = value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
    }
  }
}

@Composable
fun DmcReadOnlyViewerTab(
  viewModel: DmcViewModel,
  records: List<DmcUnifiedRecord>,
  onExportSelection: (Set<DmcEntityType>, String) -> Unit,
) {
  var selectedEntity by remember { mutableStateOf<DmcEntityType?>(null) }
  var searchQuery by remember { mutableStateOf("") }
  var categoryFilter by remember { mutableStateOf("ALL") }
  var dateFrom by remember { mutableStateOf("") }
  var dateTo by remember { mutableStateOf("") }
  var sortOption by remember { mutableStateOf(DmcRecordSortOption.UPDATED_DESC) }
  var currentPage by remember { mutableIntStateOf(1) }
  var inspectedRecord by remember { mutableStateOf<DmcUnifiedRecord?>(null) }
  val pageSize = 20

  val categoryOptions = remember(records, selectedEntity) {
    val cats = records
      .filter { selectedEntity == null || it.entityType == selectedEntity }
      .flatMap { listOf(it.categoryTag, it.status) }
      .map { it.trim() }
      .filter { it.isNotEmpty() }
      .distinct()
      .sorted()
      .take(12)
    listOf("ALL") + cats
  }

  val filtered = remember(records, selectedEntity, searchQuery, categoryFilter, dateFrom, dateTo, sortOption) {
    viewModel.filterAndSortRecords(records, selectedEntity, searchQuery, categoryFilter, dateFrom, dateTo, sortOption)
  }
  val totalPages = ((filtered.size + pageSize - 1) / pageSize).coerceAtLeast(1)
  val safePage = currentPage.coerceIn(1, totalPages)
  val paged = remember(filtered, safePage) {
    filtered.drop((safePage - 1) * pageSize).take(pageSize)
  }

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .testTag("dmc_viewer_list"),
    contentPadding = PaddingValues(14.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    item {
      Surface(
        color = MaterialTheme.semanticColors.infoContainer,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.semanticColors.info.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.padding(10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.semanticColors.info, modifier = Modifier.size(18.dp))
          Text(
            text = "Strictly Read-Only Viewer: Inspect, search, filter, sort, and export without modifying live records.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.semanticColors.info,
          )
        }
      }
    }

    item {
      OutlinedTextField(
        value = searchQuery,
        onValueChange = { searchQuery = it; currentPage = 1 },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        label = { Text("Search code, shop, order, driver, product, phone...") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("dmc_viewer_search"),
      )
    }

    item {
      LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
          FilterChipBox("All Entities", selectedEntity == null) { selectedEntity = null; categoryFilter = "ALL"; currentPage = 1 }
        }
        items(DmcEntityType.entries) { et ->
          FilterChipBox(et.displayLabel, selectedEntity == et) { selectedEntity = et; categoryFilter = "ALL"; currentPage = 1 }
        }
      }
    }

    item {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = dateFrom,
          onValueChange = { dateFrom = it; currentPage = 1 },
          label = { Text("From YYYY-MM-DD") },
          singleLine = true,
          modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
          value = dateTo,
          onValueChange = { dateTo = it; currentPage = 1 },
          label = { Text("To YYYY-MM-DD") },
          singleLine = true,
          modifier = Modifier.weight(1f),
        )
      }
    }

    item {
      LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(categoryOptions) { cat ->
          FilterChipBox(cat, categoryFilter == cat) { categoryFilter = cat; currentPage = 1 }
        }
      }
    }

    item {
      LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(DmcRecordSortOption.entries) { s ->
          FilterChipBox("Sort: ${s.label}", sortOption == s) { sortOption = s; currentPage = 1 }
        }
      }
    }

    item {
      val exportTargets = selectedEntity?.let { setOf(it) } ?: DmcEntityType.entries.toSet()
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Showing ${paged.size} of ${filtered.size} (Page $safePage/$totalPages)",
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.SemiBold,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          OutlinedButton(
            onClick = { onExportSelection(exportTargets, "JSON") },
            modifier = Modifier.heightIn(min = 48.dp).testTag("dmc_viewer_export_json"),
          ) {
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("JSON")
          }
          OutlinedButton(
            onClick = { onExportSelection(exportTargets, "CSV") },
            modifier = Modifier.heightIn(min = 48.dp).testTag("dmc_viewer_export_csv"),
          ) {
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("CSV")
          }
        }
      }
    }

    items(paged, key = { "${it.entityType.name}:${it.id}" }) { rec ->
      Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(14.dp))
          .clickable { inspectedRecord = rec },
      ) {
        Row(
          modifier = Modifier.padding(12.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
              Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(6.dp)) {
                Text(
                  text = rec.entityType.jsonKey.uppercase(),
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.primary,
                  fontWeight = FontWeight.Bold,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
              }
              Text(
                text = rec.status,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Text(text = rec.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(text = rec.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (rec.amountDisplay.isNotBlank() || rec.recordDate.isNotBlank()) {
              Text(
                text = listOfNotNull(rec.amountDisplay.takeIf { it.isNotBlank() }, rec.recordDate.takeIf { it.isNotBlank() }).joinToString(" • "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary,
              )
            }
          }
          Icon(Icons.Rounded.Visibility, contentDescription = "Inspect Record", tint = MaterialTheme.colorScheme.primary)
        }
      }
    }

    if (totalPages > 1) {
      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          OutlinedButton(
            onClick = { if (safePage > 1) currentPage = safePage - 1 },
            enabled = safePage > 1,
            modifier = Modifier.heightIn(min = 48.dp),
          ) { Text("Previous") }
          Text("Page $safePage / $totalPages", style = MaterialTheme.typography.labelMedium)
          OutlinedButton(
            onClick = { if (safePage < totalPages) currentPage = safePage + 1 },
            enabled = safePage < totalPages,
            modifier = Modifier.heightIn(min = 48.dp),
          ) { Text("Next") }
        }
      }
    }
  }

  inspectedRecord?.let { rec ->
    AlertDialog(
      onDismissRequest = { inspectedRecord = null },
      title = { Text("Read-Only Record Details") },
      text = {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 380.dp)
            .verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text("${rec.entityType.displayLabel} • ${rec.code.ifBlank { rec.id }}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
          HorizontalDivider()
          rec.fieldsMap.forEach { (k, v) ->
            if (v.isNotBlank()) {
              Text("$k: $v", style = MaterialTheme.typography.bodySmall)
            }
          }
          HorizontalDivider()
          SelectionContainer {
            Text(
              text = rec.rawJsonPretty,
              style = MaterialTheme.typography.labelSmall,
              fontFamily = FontFamily.Monospace,
              modifier = Modifier.horizontalScroll(rememberScrollState()),
            )
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { inspectedRecord = null }) { Text("Close") }
      },
    )
  }
}

@Composable
internal fun FilterChipBox(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
) {
  Surface(
    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
    shape = RoundedCornerShape(9.dp),
    border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
    modifier = Modifier
      .heightIn(min = 38.dp)
      .clip(RoundedCornerShape(9.dp))
      .clickable(onClick = onClick),
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
      color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
    )
  }
}
