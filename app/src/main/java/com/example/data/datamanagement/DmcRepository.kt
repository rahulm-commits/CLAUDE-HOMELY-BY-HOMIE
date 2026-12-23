package com.example.data.datamanagement

import android.content.Context
import com.example.data.local.HomelyDao
import com.example.data.local.ServerConfigStore
import com.example.data.model.DeliveryRoute
import com.example.data.model.OrderRecord
import com.example.data.model.OrderStatus
import com.example.data.model.StockItem
import com.example.data.repository.HomelyDataSource
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

class DmcRepository(
  private val context: Context,
  private val dataSource: HomelyDataSource,
  private val homelyDao: HomelyDao,
  private val serverConfigStore: ServerConfigStore,
  val dmcDao: DmcDao,
  val securityManager: DmcSecurityManager,
  val backupEngine: DmcBackupEngine = DmcBackupEngine(context),
  val laptopApiClient: DmcLaptopApiClient = DmcLaptopApiClient(),
  private val currentUserId: String,
  private val isLocalTestMode: Boolean,
  private val isOnlineProvider: () -> Boolean,
  private val orderRestoreHandler: suspend (OrderRecord) -> Result<String>,
  private val routeRestoreHandler: (suspend (DeliveryRoute) -> Result<Unit>)? = null,
  private val stockRestoreHandler: (suspend (StockItem) -> Result<Unit>)? = null,
  private val allHubsSnapshotProvider: (suspend () -> DmcDatasetSnapshot)? = null,
  private val pendingCloudCounter: (suspend (List<Pair<DmcEntityType, String>>) -> Int)? = null,
) {

  private val syncRecoveryEngine = DmcSyncAndRecoveryEngine(backupEngine)

  fun observeBackups(): Flow<List<DmcBackupEntity>> = dmcDao.observeBackups()

  fun observeAuditLogs(): Flow<List<DmcAuditLogEntity>> = dmcDao.observeAuditLogs()

  fun observeSyncReports(): Flow<List<DmcSyncReportEntity>> = dmcDao.observeSyncReports()

  fun observeScheduleConfig(): Flow<DmcScheduleConfig> = securityManager.scheduleConfigFlow

  suspend fun captureLiveSnapshot(): DmcDatasetSnapshot {
    val hubs = serverConfigStore.getCurrentHubs()
    val customSnapshot = allHubsSnapshotProvider?.invoke()
    if (customSnapshot != null) {
      return if (customSnapshot.hubs.isEmpty()) customSnapshot.copy(hubs = hubs) else customSnapshot
    }
    val routes = withTimeoutOrNull(1500L) { dataSource.observeRoutes().first() }.orEmpty()
    val shops = withTimeoutOrNull(1500L) { dataSource.observeShops(currentUserId).first() }.orEmpty()
    val orders = withTimeoutOrNull(1500L) { dataSource.observeOrders(currentUserId).first() }.orEmpty()
    val stocks = withTimeoutOrNull(1500L) { dataSource.observeStocks(currentUserId).first() }.orEmpty()
    val products = withTimeoutOrNull(1500L) { dataSource.observeProducts(currentUserId).first() }.orEmpty()
    val payments = withTimeoutOrNull(1500L) { dataSource.observePayments(currentUserId).first() }.orEmpty()
    val supplierBills = withTimeoutOrNull(1500L) { dataSource.observeSupplierBills(currentUserId).first() }.orEmpty()
    val suppliers = withTimeoutOrNull(1500L) { dataSource.observeSuppliers(currentUserId).first() }.orEmpty()

    val tsMap = mutableMapOf<String, Long>()
    shops.forEach { s ->
      val key = "${DmcEntityType.SHOPS.jsonKey}:${s.id.ifBlank { s.shopCode }}"
      tsMap[key] = s.updatedAt?.toDate()?.time ?: s.createdAt?.toDate()?.time ?: 0L
    }
    orders.forEach { o ->
      val key = "${DmcEntityType.ORDERS.jsonKey}:${o.id.ifBlank { o.orderCode }}"
      tsMap[key] = o.updatedAt?.toDate()?.time ?: o.createdAt?.toDate()?.time ?: 0L
    }
    stocks.forEach { st ->
      val key = "${DmcEntityType.STOCKS.jsonKey}:${st.id.ifBlank { st.productCode }}"
      tsMap[key] = st.updatedAt?.toDate()?.time ?: st.createdAt?.toDate()?.time ?: 0L
    }
    products.forEach { p ->
      val key = "${DmcEntityType.PRODUCTS.jsonKey}:${p.id.ifBlank { p.productCode }}"
      tsMap[key] = p.updatedAt?.toDate()?.time ?: p.createdAt?.toDate()?.time ?: 0L
    }
    payments.forEach { pay ->
      val key = "${DmcEntityType.PAYMENTS.jsonKey}:${pay.id.ifBlank { pay.receiptCode }}"
      tsMap[key] = pay.updatedAt?.toDate()?.time ?: pay.createdAt?.toDate()?.time ?: 0L
    }
    supplierBills.forEach { b ->
      val key = "${DmcEntityType.SUPPLIER_BILLS.jsonKey}:${b.id.ifBlank { b.billNumber }}"
      tsMap[key] = b.updatedAt?.toDate()?.time ?: b.createdAt?.toDate()?.time ?: 0L
    }
    suppliers.forEach { sup ->
      val key = "${DmcEntityType.SUPPLIERS.jsonKey}:${sup.id.ifBlank { sup.supplierCode }}"
      tsMap[key] = sup.updatedAt?.toDate()?.time ?: sup.createdAt?.toDate()?.time ?: 0L
    }

    val now = System.currentTimeMillis()
    return DmcDatasetSnapshot(
      exportedAtMillis = now,
      exportedAtIso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date(now)),
      userId = currentUserId,
      sourceLabel = "Live Application & Server Cache",
      routes = routes,
      shops = shops,
      orders = orders,
      stocks = stocks,
      products = products,
      payments = payments,
      supplierBills = supplierBills,
      suppliers = suppliers,
      updatedAtMillisByKey = tsMap,
      hubs = hubs,
    )
  }

  suspend fun buildDashboardMetrics(
    snapshot: DmcDatasetSnapshot,
    backups: List<DmcBackupEntity>,
    auditLogs: List<DmcAuditLogEntity>,
    laptopOverview: DmcLaptopOverviewResponse?,
  ): DmcDashboardMetrics {
    val settings = serverConfigStore.getCurrentSettings()
    val sched = securityManager.getScheduleConfig()
    val online = isOnlineProvider()

    val pendingCount =
      homelyDao.getPendingShopsOnce().count { !it.isFullySynced(settings.globalSyncEnabled, settings.laptopServerEnabled) } +
        homelyDao.getPendingOrdersOnce().count { !it.isFullySynced(settings.globalSyncEnabled, settings.laptopServerEnabled) } +
        homelyDao.getPendingRoutesOnce().count { !it.isFullySynced(settings.globalSyncEnabled, settings.laptopServerEnabled) } +
        homelyDao.getPendingStockUpdatesOnce().count { settings.globalSyncEnabled && !it.globalSynced } +
        homelyDao.getPendingProductsOnce().count { !it.isFullySynced(settings.globalSyncEnabled) } +
        homelyDao.getPendingPaymentsOnce().count { !it.isFullySynced(settings.globalSyncEnabled) } +
        homelyDao.getPendingSupplierBillsOnce().count { !it.isFullySynced(settings.globalSyncEnabled) } +
        homelyDao.getPendingSuppliersOnce().count { !it.isFullySynced(settings.globalSyncEnabled) }

    val distinctDrivers = snapshot.routes
      .map { it.driverName.trim() }
      .filter { it.isNotEmpty() }
      .distinctBy { it.lowercase() }
      .size
    val distinctVehicles = snapshot.routes
      .map { it.vehicle.trim() }
      .filter { it.isNotEmpty() }
      .distinctBy { it.lowercase() }
      .size
    val bookingsCount = snapshot.orders.count {
      OrderStatus.isActiveDispatch(it.status)
    }
    val verifiedBackups = backups.filter { it.verificationStatus == DmcVerificationStatus.VERIFIED }
    val lastVerified = verifiedBackups.maxByOrNull { it.createdAtMillis }
    val latestAny = backups.maxByOrNull { it.createdAtMillis }
    val recoveryPointsCount = backups.count { it.folderCategory == DmcFolderCategory.RECOVERY_POINTS }

    val cloudStatus = when {
      !settings.globalSyncEnabled -> "Paused"
      isLocalTestMode -> "Local Mode (Sign in for Cloud)"
      online -> "Connected (Firestore Ready)"
      else -> "Offline (Queued in Room)"
    }
    val laptopStatus = when {
      !settings.laptopServerEnabled -> "Disabled"
      laptopOverview?.reachable == true -> "Connected (${laptopOverview.totalRecords} server records)"
      else -> "Enabled (Not Reachable on LAN)"
    }
    val backupStorage = if (sched.safTreeUri.isNotBlank()) {
      "Internal Vault + SAF Folder (${sched.safTreeLabel.ifBlank { "Bound" }})"
    } else {
      "Internal Vault (Bind SAF Folder for Direct Laptop/Downloads Save)"
    }
    val latestLocalText = if (latestAny == null) {
      "No local backup saved yet"
    } else {
      val kb = (latestAny.fileSizeBytes / 1024.0).coerceAtLeast(0.1)
      "${latestAny.fileName} • ${latestAny.recordCount} recs • ${"%.1f".format(Locale.US, kb)} KB (${latestAny.verificationStatus})"
    }

    return DmcDashboardMetrics(
      totalRecords = snapshot.totalRecords(),
      totalCustomers = snapshot.shops.size,
      activeCustomers = snapshot.shops.count { it.status.equals("active", ignoreCase = true) },
      totalOrders = snapshot.orders.size,
      totalBookings = bookingsCount,
      totalDrivers = distinctDrivers,
      totalVehicles = distinctVehicles,
      totalRoutes = snapshot.routes.size,
      totalProducts = snapshot.products.size,
      totalStocks = snapshot.stocks.size,
      totalPayments = snapshot.payments.size,
      totalSupplierBills = snapshot.supplierBills.size,
      totalSuppliers = snapshot.suppliers.size,
      lastSuccessfulBackupAtMillis = lastVerified?.createdAtMillis ?: 0L,
      lastSuccessfulBackupName = lastVerified?.fileName ?: "None",
      latestLocalBackupInfo = latestLocalText,
      cloudServerStatus = cloudStatus,
      laptopServerStatus = laptopStatus,
      backupStorageStatus = backupStorage,
      syncStatus = if (pendingCount > 0) "$pendingCount Pending Upload" else settings.lastSyncSummary,
      pendingQueueCount = pendingCount,
      availableRecoveryPoints = recoveryPointsCount + (laptopOverview?.availableRecoveryPoints ?: 0),
      totalBackupsCount = backups.size,
      auditEventsCount = auditLogs.size,
    )
  }

  fun toUnifiedReadOnlyRecords(snapshot: DmcDatasetSnapshot): List<DmcUnifiedRecord> {
    val result = mutableListOf<DmcUnifiedRecord>()
    snapshot.shops.forEach { s ->
      val ts = snapshot.updatedAtMillisFor(DmcEntityType.SHOPS, s.id, s.updatedAt?.toDate()?.time ?: 0L)
      result += DmcUnifiedRecord(
        entityType = DmcEntityType.SHOPS,
        id = s.id.ifBlank { s.shopCode },
        code = s.shopCode,
        title = s.name.ifBlank { s.shopCode },
        subtitle = "${s.ownerName} • ${s.phone} • ${s.address}",
        categoryTag = s.routeId.ifBlank { "UNALLOCATED" },
        status = s.status,
        recordDate = s.lastOrderDate.ifBlank { s.enquiryDate },
        updatedAtMillis = ts,
        amountDisplay = s.inquiryStatus,
        fieldsMap = linkedMapOf(
          "Shop ID" to s.id,
          "Shop Code" to s.shopCode,
          "Name" to s.name,
          "Owner" to s.ownerName,
          "Phone" to s.phone,
          "Secondary Phone" to s.secondaryPhone,
          "Address" to s.address,
          "PIN" to s.pinCode,
          "Route" to s.routeId,
          "Status" to s.status,
          "Inquiry Status" to s.inquiryStatus,
          "Last Order Date" to s.lastOrderDate,
          "Price Notes" to s.confirmedPriceNotes,
          "Added By" to s.addedBy,
        ),
        rawJsonPretty = JSONObject().apply {
          put("id", s.id); put("shopCode", s.shopCode); put("name", s.name)
          put("ownerName", s.ownerName); put("phone", s.phone); put("address", s.address)
          put("routeId", s.routeId); put("status", s.status); put("note", s.note)
        }.toString(2),
      )
    }
    snapshot.orders.forEach { o ->
      val ts = snapshot.updatedAtMillisFor(DmcEntityType.ORDERS, o.id, o.updatedAt?.toDate()?.time ?: o.createdAt?.toDate()?.time ?: 0L)
      result += DmcUnifiedRecord(
        entityType = DmcEntityType.ORDERS,
        id = o.id.ifBlank { o.orderCode },
        code = o.orderCode,
        title = "${o.orderCode} • ${o.shopName}",
        subtitle = o.itemsSummary,
        categoryTag = o.routeId,
        status = o.status,
        recordDate = o.orderDate,
        updatedAtMillis = ts,
        amountDisplay = "₹${o.totalAmount.toInt()} (${o.itemCount} items)",
        fieldsMap = linkedMapOf(
          "Order ID" to o.id,
          "Order Code" to o.orderCode,
          "Shop" to "${o.shopName} (${o.shopCode})",
          "Route" to o.routeId,
          "Status" to o.status,
          "Order Date" to o.orderDate,
          "Total Amount" to "₹${"%.2f".format(Locale.US, o.totalAmount)}",
          "Item Count" to "${o.itemCount}",
          "Items" to o.itemsSummary,
          "Note" to o.note,
        ),
        rawJsonPretty = JSONObject().apply {
          put("id", o.id); put("orderCode", o.orderCode); put("shopName", o.shopName)
          put("status", o.status); put("totalAmount", o.totalAmount); put("orderDate", o.orderDate)
          put("itemsSummary", o.itemsSummary)
        }.toString(2),
      )
    }
    snapshot.routes.forEach { r ->
      val ts = snapshot.updatedAtMillisFor(DmcEntityType.ROUTES, r.id)
      result += DmcUnifiedRecord(
        entityType = DmcEntityType.ROUTES,
        id = r.id,
        code = r.id,
        title = r.name,
        subtitle = "${r.driverName} • ${r.vehicle} • ${r.dispatchWindow}",
        categoryTag = r.stagingBay,
        status = if (r.isActive) "active" else "inactive",
        recordDate = "",
        updatedAtMillis = ts,
        amountDisplay = "${r.stopOrderIds.size} stops • Cap ${r.maxCrates}",
        fieldsMap = linkedMapOf(
          "Route ID" to r.id,
          "Name" to r.name,
          "Driver" to r.driverName,
          "Driver Phone" to r.driverPhone,
          "Vehicle" to r.vehicle,
          "Window" to r.dispatchWindow,
          "Staging Bay" to r.stagingBay,
          "Max Crates" to "${r.maxCrates}",
          "Stop Order IDs" to r.stopOrderIds.joinToString(", "),
        ),
        rawJsonPretty = JSONObject().apply {
          put("id", r.id); put("name", r.name); put("driverName", r.driverName)
          put("vehicle", r.vehicle); put("stopOrderIds", r.stopOrderIds.joinToString(","))
        }.toString(2),
      )
    }
    snapshot.products.forEach { p ->
      val ts = snapshot.updatedAtMillisFor(DmcEntityType.PRODUCTS, p.id, p.updatedAt?.toDate()?.time ?: 0L)
      result += DmcUnifiedRecord(
        entityType = DmcEntityType.PRODUCTS,
        id = p.id.ifBlank { p.productCode },
        code = p.productCode,
        title = p.name,
        subtitle = "${p.category} • SKU: ${p.sku}",
        categoryTag = p.category,
        status = p.status,
        recordDate = p.addedDate,
        updatedAtMillis = ts,
        amountDisplay = "₹${p.wholesalePrice.toInt()} • Stock ${p.stockQuantity}",
        fieldsMap = linkedMapOf(
          "Product ID" to p.id,
          "Product Code" to p.productCode,
          "SKU" to p.sku,
          "Name" to p.name,
          "Category" to p.category,
          "Wholesale Price" to "₹${p.wholesalePrice}",
          "MRP" to "₹${p.mrp}",
          "Stock" to "${p.stockQuantity}",
          "Status" to p.status,
        ),
        rawJsonPretty = JSONObject().apply {
          put("id", p.id); put("productCode", p.productCode); put("name", p.name)
          put("wholesalePrice", p.wholesalePrice); put("stockQuantity", p.stockQuantity)
        }.toString(2),
      )
    }
    snapshot.stocks.forEach { st ->
      val ts = snapshot.updatedAtMillisFor(DmcEntityType.STOCKS, st.id, st.updatedAt?.toDate()?.time ?: 0L)
      result += DmcUnifiedRecord(
        entityType = DmcEntityType.STOCKS,
        id = st.id.ifBlank { st.productCode },
        code = st.productCode,
        title = "${st.productName} (${st.packSize})",
        subtitle = st.category,
        categoryTag = st.category,
        status = if (st.quantity <= st.minThreshold) "low_stock" else "in_stock",
        recordDate = "",
        updatedAtMillis = ts,
        amountDisplay = "Qty ${st.quantity} • ₹${st.unitPrice.toInt()}",
        fieldsMap = linkedMapOf(
          "Stock ID" to st.id,
          "Code" to st.productCode,
          "Product" to st.productName,
          "Pack Size" to st.packSize,
          "Quantity" to "${st.quantity}",
          "Threshold" to "${st.minThreshold}",
        ),
        rawJsonPretty = JSONObject().apply {
          put("id", st.id); put("productCode", st.productCode); put("quantity", st.quantity)
        }.toString(2),
      )
    }
    snapshot.payments.forEach { pay ->
      val ts = snapshot.updatedAtMillisFor(DmcEntityType.PAYMENTS, pay.id, pay.updatedAt?.toDate()?.time ?: 0L)
      result += DmcUnifiedRecord(
        entityType = DmcEntityType.PAYMENTS,
        id = pay.id.ifBlank { pay.receiptCode },
        code = pay.receiptCode,
        title = "${pay.receiptCode} • ${pay.partyName}",
        subtitle = "${pay.direction} via ${pay.paymentMethod} • Ref: ${pay.referenceNumber}",
        categoryTag = pay.paymentMethod,
        status = pay.direction,
        recordDate = pay.paymentDate,
        updatedAtMillis = ts,
        amountDisplay = "₹${pay.amount.toInt()}",
        fieldsMap = linkedMapOf(
          "Payment ID" to pay.id,
          "Receipt" to pay.receiptCode,
          "Direction" to pay.direction,
          "Party" to pay.partyName,
          "Amount" to "₹${pay.amount}",
          "Method" to pay.paymentMethod,
          "Date" to pay.paymentDate,
          "Reference" to pay.referenceNumber,
        ),
        rawJsonPretty = JSONObject().apply {
          put("id", pay.id); put("receiptCode", pay.receiptCode); put("partyName", pay.partyName)
          put("amount", pay.amount); put("paymentDate", pay.paymentDate)
        }.toString(2),
      )
    }
    snapshot.supplierBills.forEach { b ->
      val ts = snapshot.updatedAtMillisFor(DmcEntityType.SUPPLIER_BILLS, b.id, b.updatedAt?.toDate()?.time ?: 0L)
      result += DmcUnifiedRecord(
        entityType = DmcEntityType.SUPPLIER_BILLS,
        id = b.id.ifBlank { b.billNumber },
        code = b.billNumber,
        title = "${b.billNumber} • ${b.supplierName}",
        subtitle = "${b.category} • Due ${b.dueDate}",
        categoryTag = b.category,
        status = b.status,
        recordDate = b.billDate,
        updatedAtMillis = ts,
        amountDisplay = "₹${b.paidAmount.toInt()} / ₹${b.totalBilled.toInt()}",
        fieldsMap = linkedMapOf(
          "Bill ID" to b.id,
          "Bill Number" to b.billNumber,
          "Supplier" to b.supplierName,
          "Total Billed" to "₹${b.totalBilled}",
          "Paid Amount" to "₹${b.paidAmount}",
          "Due Date" to b.dueDate,
          "Status" to b.status,
        ),
        rawJsonPretty = JSONObject().apply {
          put("id", b.id); put("billNumber", b.billNumber); put("supplierName", b.supplierName)
          put("totalBilled", b.totalBilled); put("paidAmount", b.paidAmount); put("status", b.status)
        }.toString(2),
      )
    }
    snapshot.suppliers.forEach { sup ->
      val ts = snapshot.updatedAtMillisFor(DmcEntityType.SUPPLIERS, sup.id, sup.updatedAt?.toDate()?.time ?: 0L)
      result += DmcUnifiedRecord(
        entityType = DmcEntityType.SUPPLIERS,
        id = sup.id.ifBlank { sup.supplierCode },
        code = sup.supplierCode,
        title = sup.name,
        subtitle = "${sup.contactPerson} • ${sup.phone} • ${sup.address}",
        categoryTag = sup.category,
        status = sup.status,
        recordDate = sup.addedDate,
        updatedAtMillis = ts,
        amountDisplay = sup.creditTerms,
        fieldsMap = linkedMapOf(
          "Supplier ID" to sup.id,
          "Code" to sup.supplierCode,
          "Name" to sup.name,
          "Category" to sup.category,
          "Contact" to sup.contactPerson,
          "Phone" to sup.phone,
          "GSTIN" to sup.gstin,
          "Credit Terms" to sup.creditTerms,
          "Status" to sup.status,
        ),
        rawJsonPretty = JSONObject().apply {
          put("id", sup.id); put("supplierCode", sup.supplierCode); put("name", sup.name)
          put("phone", sup.phone); put("gstin", sup.gstin); put("status", sup.status)
        }.toString(2),
      )
    }
    return result
  }

  suspend fun createBackup(
    backupType: String,
    selectedEntities: Set<DmcEntityType>,
    format: String,
    adminIdentity: String,
    notes: String = "",
    alsoSaveOnLaptopIfReachable: Boolean = true,
  ): Result<DmcBackupEntity> {
    return runCatching {
      val snapshot = captureLiveSnapshot()
      val sched = securityManager.getScheduleConfig()
      val artifacts = backupEngine.createAndStoreBackup(
        snapshot = snapshot,
        backupType = backupType,
        selectedEntities = selectedEntities,
        format = format,
        adminIdentity = adminIdentity,
        safTreeUriString = sched.safTreeUri,
        notes = notes,
      )
      dmcDao.upsertBackup(artifacts.manifest)
      if (backupType == DmcBackupType.SCHEDULED) {
        securityManager.markAutoBackupRun(artifacts.manifest.createdAtMillis)
      }
      val settings = serverConfigStore.getCurrentSettings()
      var laptopSuffix = ""
      if (alsoSaveOnLaptopIfReachable && settings.laptopServerEnabled && settings.laptopServerUrl.isNotBlank()) {
        val laptopRes = laptopApiClient.triggerLaptopBackup(
          baseUrl = settings.laptopServerUrl,
          token = settings.laptopApiToken,
          backupType = backupType,
          format = format,
          entities = selectedEntities.map { it.jsonKey },
          adminIdentity = adminIdentity,
        )
        if (laptopRes.isSuccess) {
          laptopSuffix = " + Laptop copy (${laptopRes.getOrNull()})"
        }
      }
      recordAudit(
        adminIdentity = adminIdentity,
        operationType = "BACKUP_$backupType",
        targetEntity = selectedEntities.joinToString(",") { it.jsonKey },
        summary = "Created ${artifacts.manifest.fileName} (${artifacts.manifest.recordCount} recs, ${artifacts.manifest.format})$laptopSuffix",
        status = DmcAuditStatus.SUCCESS,
        detailsJson = JSONObject().apply {
          put("backupId", artifacts.manifest.id)
          put("sha256", artifacts.manifest.sha256Checksum)
          put("sizeBytes", artifacts.manifest.fileSizeBytes)
        }.toString(),
      )
      artifacts.manifest
    }.onFailure { err ->
      recordAudit(
        adminIdentity = adminIdentity,
        operationType = "BACKUP_$backupType",
        targetEntity = selectedEntities.joinToString(",") { it.jsonKey },
        summary = "Backup creation failed: ${err.localizedMessage ?: "Unknown"}",
        status = DmcAuditStatus.FAILED,
      )
    }
  }

  suspend fun runScheduledBackupIfDue(adminIdentity: String): DmcBackupEntity? {
    val sched = securityManager.getScheduleConfig()
    if (!sched.autoBackupEnabled) return null
    val intervalMs = sched.intervalHours.coerceAtLeast(1) * 3_600_000L
    val now = System.currentTimeMillis()
    if (now - sched.lastAutoBackupAtMillis < intervalMs) return null
    return createBackup(
      backupType = DmcBackupType.SCHEDULED,
      selectedEntities = DmcEntityType.entries.toSet(),
      format = "JSON",
      adminIdentity = "$adminIdentity (Auto Schedule)",
      notes = "Automatic scheduled backup (every ${sched.intervalHours}h)",
    ).getOrNull()
  }

  suspend fun verifyBackup(
    backupEntity: DmcBackupEntity,
    adminIdentity: String,
  ): DmcIntegrityResult {
    val res = backupEngine.verifyStoredBackup(backupEntity)
    dmcDao.updateBackupVerification(backupEntity.id, System.currentTimeMillis(), res.status)
    recordAudit(
      adminIdentity = adminIdentity,
      operationType = "VERIFY_BACKUP",
      targetEntity = backupEntity.id,
      summary = "Integrity ${res.status} for ${backupEntity.fileName}: ${res.message}",
      status = if (res.isValid) DmcAuditStatus.SUCCESS else DmcAuditStatus.FAILED,
    )
    return res
  }

  suspend fun compareWithExternalJson(
    rawJson: String,
    sourceLabel: String,
    adminIdentity: String,
  ): Result<Pair<DmcBackupEngine.ParsedBackupResult, DmcSyncComparison>> {
    val parsed = backupEngine.parseAndVerifyBackupJson(rawJson, sourceLabel = sourceLabel)
    if (parsed.isFailure) {
      val err = parsed.exceptionOrNull()?.localizedMessage ?: "Invalid backup JSON"
      recordAudit(adminIdentity, "SYNC_COMPARE", sourceLabel, "Validation failed: $err", DmcAuditStatus.FAILED)
      return Result.failure(parsed.exceptionOrNull()!!)
    }
    val parsedVal = parsed.getOrThrow()
    if (!parsedVal.integrity.isValid) {
      recordAudit(adminIdentity, "SYNC_COMPARE", sourceLabel, "Blocked corrupt snapshot: ${parsedVal.integrity.message}", DmcAuditStatus.FAILED)
      return Result.failure(IllegalStateException(parsedVal.integrity.message))
    }
    val liveSnapshot = captureLiveSnapshot()
    val sched = securityManager.getScheduleConfig()
    val comparison = syncRecoveryEngine.compareSnapshots(
      localSnapshot = parsedVal.snapshot,
      serverSnapshot = liveSnapshot,
      sourceLabel = sourceLabel,
      safTreeUriString = sched.safTreeUri,
    )
    dmcDao.upsertSyncReport(
      DmcSyncReportEntity(
        id = comparison.comparisonId,
        generatedAtMillis = comparison.generatedAtMillis,
        adminIdentity = adminIdentity,
        sourceLabel = sourceLabel,
        summary = comparison.reportSummary,
        missingOnServerCount = comparison.missingOnServerCount,
        missingLocalCount = comparison.missingLocallyCount,
        modifiedNewerLocalCount = comparison.modifiedNewerLocalCount,
        modifiedNewerServerCount = comparison.modifiedNewerServerCount,
        conflictCount = comparison.conflictCount,
        reportFilePath = comparison.reportFilePath,
        reportJson = comparison.reportJson,
      )
    )
    recordAudit(
      adminIdentity = adminIdentity,
      operationType = "SYNC_COMPARE",
      targetEntity = sourceLabel,
      summary = comparison.reportSummary,
      status = DmcAuditStatus.SUCCESS,
    )
    return Result.success(parsedVal to comparison)
  }

  suspend fun buildRecoveryPreviewFromFile(
    backupEntity: DmcBackupEntity,
    selectedEntities: Set<DmcEntityType>,
    adminIdentity: String,
  ): Result<Pair<DmcDatasetSnapshot, DmcRecoveryPreview>> {
    val file = java.io.File(backupEntity.localFilePath)
    if (!file.exists()) {
      recordAudit(adminIdentity, "RECOVERY_PREVIEW", backupEntity.id, "Backup file missing on disk", DmcAuditStatus.FAILED)
      return Result.failure(IllegalStateException("Backup file not found: ${backupEntity.fileName}"))
    }
    val raw = file.readText(Charsets.UTF_8)
    val parsed = backupEngine.parseAndVerifyBackupJson(
      rawJson = raw,
      expectedManifestChecksum = backupEntity.sha256Checksum,
      sourceLabel = backupEntity.fileName,
    )
    if (parsed.isFailure) {
      return Result.failure(parsed.exceptionOrNull()!!)
    }
    val pVal = parsed.getOrThrow()
    dmcDao.updateBackupVerification(backupEntity.id, System.currentTimeMillis(), pVal.integrity.status)
    if (!pVal.integrity.isValid) {
      recordAudit(adminIdentity, "RECOVERY_PREVIEW", backupEntity.id, "Blocked tampered backup: ${pVal.integrity.message}", DmcAuditStatus.FAILED)
      return Result.failure(IllegalStateException(pVal.integrity.message))
    }
    val current = captureLiveSnapshot()
    val preview = syncRecoveryEngine.buildRecoveryPreview(
      backupId = backupEntity.id,
      backupName = backupEntity.fileName,
      createdAtMillis = backupEntity.createdAtMillis,
      integrity = pVal.integrity,
      backupSnapshot = pVal.snapshot,
      currentServerSnapshot = current,
      selectedEntities = selectedEntities,
    )
    return Result.success(pVal.snapshot to preview)
  }

  suspend fun executeConfirmedRestore(
    backupSnapshot: DmcDatasetSnapshot,
    selectedEntities: Set<DmcEntityType>,
    selectedRecordKeys: Set<String> = emptySet(),
    allowOverwriteConflictsOrNewerServer: Boolean = false,
    confirmedByAdmin: Boolean,
    adminIdentity: String,
  ): DmcRecoveryResult {
    if (!confirmedByAdmin) {
      recordAudit(adminIdentity, "RESTORE", backupSnapshot.sourceLabel, "Blocked unconfirmed restore attempt", DmcAuditStatus.BLOCKED)
      return DmcRecoveryResult(false, 0, 0, 0, "", "", "Administrator confirmation required.")
    }
    val current = captureLiveSnapshot()
    val restorer = DmcSyncAndRecoveryEngine.RecordRestorer.fromDataSource(
      dataSource = dataSource,
      orderRestoreHandler = orderRestoreHandler,
      routeRestoreHandler = routeRestoreHandler ?: { dataSource.saveRoute(it) },
      stockRestoreHandler = stockRestoreHandler ?: { stock ->
        dataSource.updateStockQuantity(stock.id.ifBlank { stock.productCode }, stock.quantity)
      },
      hubRestoreHandler = { hubs -> serverConfigStore.addMissingHubs(hubs) },
    )
    val result = syncRecoveryEngine.applyRestore(
      backupSnapshot = backupSnapshot,
      currentServerSnapshot = current,
      selectedEntities = selectedEntities,
      selectedRecordKeys = selectedRecordKeys,
      allowOverwriteConflictsOrNewerServer = allowOverwriteConflictsOrNewerServer,
      confirmedByAdmin = true,
      restorer = restorer,
      createPreRestoreCheckpoint = {
        val pre = createBackup(
          backupType = DmcBackupType.PRE_RESTORE,
          selectedEntities = DmcEntityType.entries.toSet(),
          format = "JSON",
          adminIdentity = adminIdentity,
          notes = "Auto pre-restore checkpoint before applying ${backupSnapshot.sourceLabel}",
          alsoSaveOnLaptopIfReachable = true,
        ).getOrThrow()
        pre
      },
      readPostRestoreSnapshot = { captureLiveSnapshot() },
      countPendingCloudForTargets = pendingCloudCounter ?: { 0 },
    )
    recordAudit(
      adminIdentity = adminIdentity,
      operationType = "RESTORE",
      targetEntity = selectedEntities.joinToString(",") { it.jsonKey },
      summary = result.message,
      status = if (result.success) DmcAuditStatus.SUCCESS else DmcAuditStatus.FAILED,
    )
    return result
  }

  suspend fun recordAudit(
    adminIdentity: String,
    operationType: String,
    targetEntity: String,
    summary: String,
    status: String,
    detailsJson: String = "{}",
  ) {
    val nowMs = System.currentTimeMillis()
    val id = "aud_${nowMs}_${UUID.randomUUID().toString().take(8)}"
    val prev = dmcDao.getLatestAuditLogOnce()?.entryHash ?: "GENESIS"
    val chainPayload = "$prev|$id|$nowMs|$adminIdentity|$operationType|$targetEntity|$status|$summary|$detailsJson"
    val entryHash = DmcBackupEngine.sha256Hex(chainPayload.toByteArray(Charsets.UTF_8))
    dmcDao.appendAuditLog(
      DmcAuditLogEntity(
        id = id,
        timestampMillis = nowMs,
        adminIdentity = adminIdentity.ifBlank { "Admin" },
        operationType = operationType,
        targetEntity = targetEntity,
        summary = summary,
        status = status,
        detailsJson = detailsJson,
        previousEntryHash = prev,
        entryHash = entryHash,
      )
    )
  }
}
