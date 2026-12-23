package com.example.data.datamanagement

import com.example.data.model.DeliveryRoute
import com.example.data.model.HubProfile
import com.example.data.model.OrderRecord
import com.example.data.model.PaymentTransaction
import com.example.data.model.Product
import com.example.data.model.Shop
import com.example.data.model.StockItem
import com.example.data.model.Supplier
import com.example.data.model.SupplierBill

enum class DmcEntityType(
  val jsonKey: String,
  val displayLabel: String,
) {
  SHOPS("shops", "Customers (Shops)"),
  ORDERS("orders", "Orders & Bookings"),
  ROUTES("routes", "Routes & Fleet"),
  STOCKS("stocks", "Warehouse Stocks"),
  PRODUCTS("products", "Products Catalog"),
  PAYMENTS("payments", "Payments Ledger"),
  SUPPLIER_BILLS("supplierBills", "Supplier Bills"),
  SUPPLIERS("suppliers", "Suppliers Directory"),
  ;

  companion object {
    fun fromKey(key: String): DmcEntityType? = entries.firstOrNull { it.jsonKey.equals(key, ignoreCase = true) }
  }
}

object DmcFolderCategory {
  const val ROOT = "B2B_TRANSPORT_BACKUPS"
  const val FULL_BACKUPS = "Full_Backups"
  const val SELECTIVE_EXPORTS = "Selective_Exports"
  const val RECOVERY_POINTS = "Recovery_Points"
  const val BACKUP_REPORTS = "Backup_Reports"
}

object DmcBackupType {
  const val FULL = "FULL"
  const val SELECTIVE = "SELECTIVE"
  const val PRE_RESTORE = "PRE_RESTORE"
  const val SCHEDULED = "SCHEDULED"
}

object DmcVerificationStatus {
  const val VERIFIED = "VERIFIED"
  const val FAILED = "FAILED"
  const val LEGACY_UNHASHED = "LEGACY_UNHASHED"
}

object DmcAuditStatus {
  const val SUCCESS = "SUCCESS"
  const val FAILED = "FAILED"
  const val BLOCKED = "BLOCKED"
}

data class DmcDatasetSnapshot(
  val exportedAtMillis: Long = System.currentTimeMillis(),
  val exportedAtIso: String = "",
  val userId: String = "",
  val sourceLabel: String = "Live Database",
  val routes: List<DeliveryRoute> = emptyList(),
  val shops: List<Shop> = emptyList(),
  val orders: List<OrderRecord> = emptyList(),
  val stocks: List<StockItem> = emptyList(),
  val products: List<Product> = emptyList(),
  val payments: List<PaymentTransaction> = emptyList(),
  val supplierBills: List<SupplierBill> = emptyList(),
  val suppliers: List<Supplier> = emptyList(),
  val updatedAtMillisByKey: Map<String, Long> = emptyMap(),
  val hubs: List<HubProfile> = emptyList(),
) {
  fun totalRecords(): Int =
    routes.size + shops.size + orders.size + stocks.size +
      products.size + payments.size + supplierBills.size + suppliers.size

  fun countFor(type: DmcEntityType): Int = when (type) {
    DmcEntityType.ROUTES -> routes.size
    DmcEntityType.SHOPS -> shops.size
    DmcEntityType.ORDERS -> orders.size
    DmcEntityType.STOCKS -> stocks.size
    DmcEntityType.PRODUCTS -> products.size
    DmcEntityType.PAYMENTS -> payments.size
    DmcEntityType.SUPPLIER_BILLS -> supplierBills.size
    DmcEntityType.SUPPLIERS -> suppliers.size
  }

  fun updatedAtMillisFor(type: DmcEntityType, id: String, fallbackMillis: Long = 0L): Long {
    val composite = "${type.jsonKey}:$id"
    return updatedAtMillisByKey[composite] ?: fallbackMillis
  }
}

data class DmcDashboardMetrics(
  val totalRecords: Int = 0,
  val totalCustomers: Int = 0,
  val activeCustomers: Int = 0,
  val totalOrders: Int = 0,
  val totalBookings: Int = 0,
  val totalDrivers: Int = 0,
  val totalVehicles: Int = 0,
  val totalRoutes: Int = 0,
  val totalProducts: Int = 0,
  val totalStocks: Int = 0,
  val totalPayments: Int = 0,
  val totalSupplierBills: Int = 0,
  val totalSuppliers: Int = 0,
  val lastSuccessfulBackupAtMillis: Long = 0L,
  val lastSuccessfulBackupName: String = "No backup created yet",
  val latestLocalBackupInfo: String = "No local backup stored yet",
  val cloudServerStatus: String = "Checking...",
  val laptopServerStatus: String = "Disabled",
  val backupStorageStatus: String = "Ready (Internal Vault)",
  val syncStatus: String = "Ready",
  val pendingQueueCount: Int = 0,
  val availableRecoveryPoints: Int = 0,
  val totalBackupsCount: Int = 0,
  val auditEventsCount: Int = 0,
)

data class DmcUnifiedRecord(
  val entityType: DmcEntityType,
  val id: String,
  val code: String,
  val title: String,
  val subtitle: String,
  val categoryTag: String,
  val status: String,
  val recordDate: String,
  val updatedAtMillis: Long,
  val amountDisplay: String,
  val fieldsMap: Map<String, String>,
  val rawJsonPretty: String,
)

enum class DmcRecordSortOption(val label: String) {
  UPDATED_DESC("Newest First"),
  UPDATED_ASC("Oldest First"),
  TITLE_ASC("Name (A–Z)"),
  TITLE_DESC("Name (Z–A)"),
  ENTITY("By Entity Type"),
}

enum class DmcDiffCategory(val label: String, val isConflictOrProtected: Boolean) {
  MISSING_ON_SERVER("Missing on Server (Upload Eligible)", false),
  MISSING_LOCALLY("Missing Locally (Download Eligible)", false),
  MODIFIED_NEWER_LOCAL("Modified — Local Newer (Upload Eligible)", false),
  MODIFIED_NEWER_SERVER("Protected — Server Newer (Never Auto-Overwrite)", true),
  CONFLICT("Conflict — Admin Review Required", true),
}

data class DmcSyncDiffItem(
  val entityType: DmcEntityType,
  val recordId: String,
  val title: String,
  val category: DmcDiffCategory,
  val localSummary: String,
  val serverSummary: String,
  val localUpdatedAtMillis: Long,
  val serverUpdatedAtMillis: Long,
  val safeToUpload: Boolean,
  val safeToDownload: Boolean,
)

data class DmcSyncComparison(
  val comparisonId: String,
  val generatedAtMillis: Long,
  val sourceLabel: String,
  val serverLabel: String,
  val identicalCount: Int,
  val missingOnServerCount: Int,
  val missingLocallyCount: Int,
  val modifiedNewerLocalCount: Int,
  val modifiedNewerServerCount: Int,
  val conflictCount: Int,
  val differences: List<DmcSyncDiffItem>,
  val reportSummary: String,
  val reportJson: String,
  val reportFilePath: String = "",
)

data class DmcIntegrityResult(
  val isValid: Boolean,
  val status: String,
  val computedChecksum: String,
  val expectedChecksum: String,
  val recordCount: Int,
  val message: String,
)

data class DmcRecoveryPreview(
  val backupId: String,
  val backupName: String,
  val createdAtMillis: Long,
  val integrityResult: DmcIntegrityResult,
  val totalCandidateRecords: Int,
  val toInsertCount: Int,
  val toUpdateSafeCount: Int,
  val protectedNewerServerCount: Int,
  val conflictCount: Int,
  val immutableCloudOrdersNote: String,
  val entityCounts: Map<DmcEntityType, Int>,
)

data class DmcRecoveryResult(
  val success: Boolean,
  val appliedCount: Int,
  val verifiedCount: Int,
  val skippedNewerServerCount: Int,
  val cloudSyncWarning: String,
  val preRestoreBackupFileName: String,
  val message: String,
  val failedCount: Int = 0,
  val pendingCloudCount: Int = 0,
  val failedDetails: List<String> = emptyList(),
)

data class DmcScheduleConfig(
  val autoBackupEnabled: Boolean = false,
  val intervalHours: Int = 24,
  val lastAutoBackupAtMillis: Long = 0L,
  val safTreeUri: String = "",
  val safTreeLabel: String = "",
  val authorizedAdminEmails: List<String> = DEFAULT_ADMIN_EMAILS,
) {
  companion object {
    val DEFAULT_ADMIN_EMAILS = listOf("rahul.mathumal211@gmail.com")
  }
}

data class DmcSecurityStatus(
  val isEmailAuthorized: Boolean = false,
  val currentEmail: String = "",
  val hasPinConfigured: Boolean = false,
  val isUnlocked: Boolean = false,
  val denialReason: String = "",
)
