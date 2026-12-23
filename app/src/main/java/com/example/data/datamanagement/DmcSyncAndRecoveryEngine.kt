package com.example.data.datamanagement

import com.example.data.model.DeliveryRoute
import com.example.data.model.HubCatalog
import com.example.data.model.HubProfile
import com.example.data.model.OrderRecord
import com.example.data.model.OrderStatus
import com.example.data.model.PaymentTransaction
import com.example.data.model.Product
import com.example.data.model.Shop
import com.example.data.model.StockItem
import com.example.data.model.Supplier
import com.example.data.model.SupplierBill
import com.example.data.repository.HomelyDataSource
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

class DmcSyncAndRecoveryEngine(
  private val backupEngine: DmcBackupEngine,
) {

  interface RecordRestorer {
    suspend fun saveShop(shop: Shop): Result<String>
    suspend fun restoreOrder(order: OrderRecord): Result<String>
    suspend fun saveRoute(route: DeliveryRoute): Result<Unit>
    suspend fun restoreRoute(route: DeliveryRoute): Result<Unit> = saveRoute(route)
    suspend fun updateStockQuantity(stockId: String, newQuantity: Int): Result<Unit>
    suspend fun restoreStock(stock: StockItem): Result<Unit> =
      updateStockQuantity(stock.id.ifBlank { stock.productCode }, stock.quantity)
    suspend fun restoreMissingHubs(hubs: List<HubProfile>): Int = 0
    suspend fun saveProduct(product: Product): Result<String>
    suspend fun recordPayment(payment: PaymentTransaction): Result<String>
    suspend fun saveSupplierBill(bill: SupplierBill): Result<String>
    suspend fun saveSupplier(supplier: Supplier): Result<String>

    companion object {
      fun fromDataSource(
        dataSource: HomelyDataSource,
        orderRestoreHandler: suspend (OrderRecord) -> Result<String>,
        routeRestoreHandler: suspend (DeliveryRoute) -> Result<Unit> = { dataSource.saveRoute(it) },
        stockRestoreHandler: suspend (StockItem) -> Result<Unit> = { stock ->
          dataSource.updateStockQuantity(stock.id.ifBlank { stock.productCode }, stock.quantity)
        },
        hubRestoreHandler: suspend (List<HubProfile>) -> Int = { 0 },
      ): RecordRestorer = object : RecordRestorer {
        override suspend fun saveShop(shop: Shop) = dataSource.saveShop(shop)
        override suspend fun restoreOrder(order: OrderRecord) = orderRestoreHandler(order)
        override suspend fun saveRoute(route: DeliveryRoute) = dataSource.saveRoute(route)
        override suspend fun restoreRoute(route: DeliveryRoute) = routeRestoreHandler(route)
        override suspend fun updateStockQuantity(stockId: String, newQuantity: Int) =
          dataSource.updateStockQuantity(stockId, newQuantity)
        override suspend fun restoreStock(stock: StockItem) = stockRestoreHandler(stock)
        override suspend fun restoreMissingHubs(hubs: List<HubProfile>) = hubRestoreHandler(hubs)
        override suspend fun saveProduct(product: Product) = dataSource.saveProduct(product)
        override suspend fun recordPayment(payment: PaymentTransaction) = dataSource.recordPayment(payment)
        override suspend fun saveSupplierBill(bill: SupplierBill) = dataSource.saveSupplierBill(bill)
        override suspend fun saveSupplier(supplier: Supplier) = dataSource.saveSupplier(supplier)
      }
    }
  }

  fun compareSnapshots(
    localSnapshot: DmcDatasetSnapshot,
    serverSnapshot: DmcDatasetSnapshot,
    sourceLabel: String,
    serverLabel: String = "Current App & Server DB",
    safTreeUriString: String = "",
  ): DmcSyncComparison {
    val diffs = mutableListOf<DmcSyncDiffItem>()
    var identicalCount = 0
    var missingOnServerCount = 0
    var missingLocallyCount = 0
    var modifiedNewerLocalCount = 0
    var modifiedNewerServerCount = 0
    var conflictCount = 0

    DmcEntityType.entries.forEach { entityType ->
      val localItems = indexEntities(entityType, localSnapshot)
      val serverItems = indexEntities(entityType, serverSnapshot)
      val allIds = (localItems.keys + serverItems.keys).toSortedSet()

      allIds.forEach { id ->
        val localEntry = localItems[id]
        val serverEntry = serverItems[id]
        when {
          localEntry != null && serverEntry == null -> {
            missingOnServerCount++
            diffs += DmcSyncDiffItem(
              entityType = entityType,
              recordId = id,
              title = localEntry.title,
              category = DmcDiffCategory.MISSING_ON_SERVER,
              localSummary = localEntry.summary,
              serverSummary = "Not present on server",
              localUpdatedAtMillis = localEntry.updatedAtMillis,
              serverUpdatedAtMillis = 0L,
              safeToUpload = true,
              safeToDownload = false,
            )
          }
          localEntry == null && serverEntry != null -> {
            missingLocallyCount++
            diffs += DmcSyncDiffItem(
              entityType = entityType,
              recordId = id,
              title = serverEntry.title,
              category = DmcDiffCategory.MISSING_LOCALLY,
              localSummary = "Not present in local snapshot",
              serverSummary = serverEntry.summary,
              localUpdatedAtMillis = 0L,
              serverUpdatedAtMillis = serverEntry.updatedAtMillis,
              safeToUpload = false,
              safeToDownload = true,
            )
          }
          localEntry != null && serverEntry != null -> {
            if (localEntry.contentDigest == serverEntry.contentDigest) {
              identicalCount++
            } else {
              val lTs = localEntry.updatedAtMillis
              val sTs = serverEntry.updatedAtMillis
              val category = when {
                lTs > sTs -> {
                  modifiedNewerLocalCount++
                  DmcDiffCategory.MODIFIED_NEWER_LOCAL
                }
                sTs > lTs -> {
                  modifiedNewerServerCount++
                  DmcDiffCategory.MODIFIED_NEWER_SERVER
                }
                else -> {
                  conflictCount++
                  DmcDiffCategory.CONFLICT
                }
              }
              diffs += DmcSyncDiffItem(
                entityType = entityType,
                recordId = id,
                title = localEntry.title.ifBlank { serverEntry.title },
                category = category,
                localSummary = localEntry.summary,
                serverSummary = serverEntry.summary,
                localUpdatedAtMillis = lTs,
                serverUpdatedAtMillis = sTs,
                safeToUpload = category == DmcDiffCategory.MODIFIED_NEWER_LOCAL,
                safeToDownload = category == DmcDiffCategory.MODIFIED_NEWER_SERVER,
              )
            }
          }
        }
      }
    }

    val nowMs = System.currentTimeMillis()
    val reportId = "sync_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(nowMs))}_${UUID.randomUUID().toString().take(6)}"
    val summary =
      "$missingOnServerCount missing on server • $missingLocallyCount missing locally • " +
        "$modifiedNewerLocalCount newer local • $modifiedNewerServerCount newer server protected • " +
        "$conflictCount conflicts • $identicalCount identical"

    val reportJson = JSONObject().apply {
      put("reportId", reportId)
      put("generatedAtMillis", nowMs)
      put("sourceLabel", sourceLabel)
      put("serverLabel", serverLabel)
      put("summary", summary)
      put(
        "counts",
        JSONObject().apply {
          put("identical", identicalCount)
          put("missingOnServer", missingOnServerCount)
          put("missingLocally", missingLocallyCount)
          put("modifiedNewerLocal", modifiedNewerLocalCount)
          put("modifiedNewerServer", modifiedNewerServerCount)
          put("conflicts", conflictCount)
        },
      )
      put(
        "differences",
        JSONArray().apply {
          diffs.forEach { d ->
            put(
              JSONObject().apply {
                put("entityType", d.entityType.jsonKey)
                put("recordId", d.recordId)
                put("title", d.title)
                put("category", d.category.name)
                put("localSummary", d.localSummary)
                put("serverSummary", d.serverSummary)
                put("localUpdatedAtMillis", d.localUpdatedAtMillis)
                put("serverUpdatedAtMillis", d.serverUpdatedAtMillis)
                put("safeToUpload", d.safeToUpload)
                put("safeToDownload", d.safeToDownload)
              }
            )
          }
        },
      )
    }.toString(2)

    val reportPath = backupEngine.storeReportFile(
      filePrefix = "homely_sync_report",
      jsonContent = reportJson,
      safTreeUriString = safTreeUriString,
    )

    return DmcSyncComparison(
      comparisonId = reportId,
      generatedAtMillis = nowMs,
      sourceLabel = sourceLabel,
      serverLabel = serverLabel,
      identicalCount = identicalCount,
      missingOnServerCount = missingOnServerCount,
      missingLocallyCount = missingLocallyCount,
      modifiedNewerLocalCount = modifiedNewerLocalCount,
      modifiedNewerServerCount = modifiedNewerServerCount,
      conflictCount = conflictCount,
      differences = diffs,
      reportSummary = summary,
      reportJson = reportJson,
      reportFilePath = reportPath,
    )
  }

  fun buildRecoveryPreview(
    backupId: String,
    backupName: String,
    createdAtMillis: Long,
    integrity: DmcIntegrityResult,
    backupSnapshot: DmcDatasetSnapshot,
    currentServerSnapshot: DmcDatasetSnapshot,
    selectedEntities: Set<DmcEntityType>,
    selectedRecordKeys: Set<String> = emptySet(),
  ): DmcRecoveryPreview {
    val activeEntities = selectedEntities.ifEmpty { DmcEntityType.entries.toSet() }
    val comparison = compareSnapshots(
      localSnapshot = backupSnapshot,
      serverSnapshot = currentServerSnapshot,
      sourceLabel = backupName,
    )
    var toInsert = 0
    var toUpdateSafe = 0
    var protectedNewerServer = 0
    var conflicts = 0

    comparison.differences
      .filter { it.entityType in activeEntities }
      .filter { selectedRecordKeys.isEmpty() || "${it.entityType.jsonKey}:${it.recordId}" in selectedRecordKeys }
      .forEach { d ->
        when (d.category) {
          DmcDiffCategory.MISSING_ON_SERVER -> toInsert++
          DmcDiffCategory.MODIFIED_NEWER_LOCAL -> toUpdateSafe++
          DmcDiffCategory.MODIFIED_NEWER_SERVER -> protectedNewerServer++
          DmcDiffCategory.CONFLICT -> conflicts++
          DmcDiffCategory.MISSING_LOCALLY -> Unit
        }
      }

    val immutableOrdersCount = backupSnapshot.orders.count { ord ->
      val existing = currentServerSnapshot.orders.firstOrNull { it.id == ord.id || it.orderCode == ord.orderCode }
      existing != null && OrderStatus.isTerminal(existing.status)
    }
    val immutableNote = if (immutableOrdersCount > 0) {
      "$immutableOrdersCount delivered/rejected order(s) exist on server: Firestore rules block remote edits on finalized orders, so updates stay protected in local/laptop cache."
    } else {
      ""
    }

    val entityCounts = activeEntities.associateWith { backupSnapshot.countFor(it) }
    val totalCandidates = entityCounts.values.sum()

    return DmcRecoveryPreview(
      backupId = backupId,
      backupName = backupName,
      createdAtMillis = createdAtMillis,
      integrityResult = integrity,
      totalCandidateRecords = totalCandidates,
      toInsertCount = toInsert,
      toUpdateSafeCount = toUpdateSafe,
      protectedNewerServerCount = protectedNewerServer,
      conflictCount = conflicts,
      immutableCloudOrdersNote = immutableNote,
      entityCounts = entityCounts,
    )
  }

  suspend fun applyRestore(
    backupSnapshot: DmcDatasetSnapshot,
    currentServerSnapshot: DmcDatasetSnapshot,
    selectedEntities: Set<DmcEntityType>,
    selectedRecordKeys: Set<String> = emptySet(),
    allowOverwriteConflictsOrNewerServer: Boolean = false,
    confirmedByAdmin: Boolean,
    restorer: RecordRestorer,
    createPreRestoreCheckpoint: suspend () -> DmcBackupEntity,
    readPostRestoreSnapshot: suspend () -> DmcDatasetSnapshot,
    countPendingCloudForTargets: suspend (List<Pair<DmcEntityType, String>>) -> Int = { 0 },
  ): DmcRecoveryResult {
    if (!confirmedByAdmin) {
      return DmcRecoveryResult(
        success = false,
        appliedCount = 0,
        verifiedCount = 0,
        skippedNewerServerCount = 0,
        cloudSyncWarning = "",
        preRestoreBackupFileName = "",
        message = "Restore aborted: explicit administrator confirmation is required.",
      )
    }

    // Mandatory Step 1: Create fresh pre-restore recovery checkpoint before touching live DB
    val preRestoreManifest = createPreRestoreCheckpoint()

    // Step 2: Add any missing hubs before restoring records (never overwrites existing or changes active hub)
    val hubsAdded = restorer.restoreMissingHubs(backupSnapshot.hubs)

    val activeEntities = selectedEntities.ifEmpty { DmcEntityType.entries.toSet() }
    val comparison = compareSnapshots(
      localSnapshot = backupSnapshot,
      serverSnapshot = currentServerSnapshot,
      sourceLabel = backupSnapshot.sourceLabel,
    )

    val protectedOrConflictKeys = comparison.differences
      .filter {
        it.category == DmcDiffCategory.MODIFIED_NEWER_SERVER || it.category == DmcDiffCategory.CONFLICT
      }
      .map { "${it.entityType.jsonKey}:${it.recordId}" }
      .toSet()

    val identicalKeys = mutableSetOf<String>()
    DmcEntityType.entries.forEach { type ->
      val lMap = indexEntities(type, backupSnapshot)
      val sMap = indexEntities(type, currentServerSnapshot)
      lMap.forEach { (id, lEntry) ->
        val sEntry = sMap[id]
        if (sEntry != null && sEntry.contentDigest == lEntry.contentDigest) {
          identicalKeys += "${type.jsonKey}:$id"
        }
      }
    }

    var applied = 0
    var skippedNewerOrConflict = 0
    val restoredTargets = mutableListOf<Pair<DmcEntityType, String>>()
    val cloudWarnings = mutableListOf<String>()

    fun shouldProcess(type: DmcEntityType, keyId: String): Boolean {
      if (type !in activeEntities) return false
      val composite = "${type.jsonKey}:$keyId"
      if (selectedRecordKeys.isNotEmpty() && composite !in selectedRecordKeys) return false
      if (composite in identicalKeys) return false
      if (composite in protectedOrConflictKeys && !allowOverwriteConflictsOrNewerServer) {
        skippedNewerOrConflict++
        return false
      }
      return true
    }

    backupSnapshot.routes.forEach { route ->
      if (shouldProcess(DmcEntityType.ROUTES, route.id)) {
        val r = restorer.restoreRoute(route)
        if (r.isSuccess) {
          applied++
          restoredTargets += DmcEntityType.ROUTES to route.id
        } else {
          cloudWarnings += "Route ${route.id}: ${r.exceptionOrNull()?.localizedMessage ?: "failed"}"
        }
      }
    }

    backupSnapshot.shops.forEach { shop ->
      val keyId = shop.id.ifBlank { shop.shopCode }
      if (keyId.isNotBlank() && shouldProcess(DmcEntityType.SHOPS, keyId)) {
        val r = restorer.saveShop(shop.copy(id = keyId))
        if (r.isSuccess) {
          applied++
          restoredTargets += DmcEntityType.SHOPS to keyId
        } else {
          cloudWarnings += "Shop $keyId: ${r.exceptionOrNull()?.localizedMessage ?: "failed"}"
        }
      }
    }

    backupSnapshot.orders.forEach { order ->
      val keyId = order.id.ifBlank { order.orderCode }
      if (keyId.isNotBlank() && shouldProcess(DmcEntityType.ORDERS, keyId)) {
        val r = restorer.restoreOrder(order.copy(id = keyId))
        if (r.isSuccess) {
          applied++
          restoredTargets += DmcEntityType.ORDERS to keyId
        } else {
          cloudWarnings += "Order $keyId: ${r.exceptionOrNull()?.localizedMessage ?: "failed"}"
        }
      }
    }

    backupSnapshot.stocks.forEach { stock ->
      val keyId = stock.id.ifBlank { stock.productCode }
      if (keyId.isNotBlank() && shouldProcess(DmcEntityType.STOCKS, keyId)) {
        val r = restorer.restoreStock(stock.copy(id = keyId))
        if (r.isSuccess) {
          applied++
          restoredTargets += DmcEntityType.STOCKS to keyId
        } else {
          cloudWarnings += "Stock $keyId: ${r.exceptionOrNull()?.localizedMessage ?: "failed"}"
        }
      }
    }

    backupSnapshot.products.forEach { product ->
      val keyId = product.id.ifBlank { product.productCode }
      if (keyId.isNotBlank() && shouldProcess(DmcEntityType.PRODUCTS, keyId)) {
        val r = restorer.saveProduct(product.copy(id = keyId))
        if (r.isSuccess) {
          applied++
          restoredTargets += DmcEntityType.PRODUCTS to keyId
        } else {
          cloudWarnings += "Product $keyId: ${r.exceptionOrNull()?.localizedMessage ?: "failed"}"
        }
      }
    }

    backupSnapshot.payments.forEach { payment ->
      val keyId = payment.id.ifBlank { payment.receiptCode }
      if (keyId.isNotBlank() && shouldProcess(DmcEntityType.PAYMENTS, keyId)) {
        val r = restorer.recordPayment(payment.copy(id = keyId))
        if (r.isSuccess) {
          applied++
          restoredTargets += DmcEntityType.PAYMENTS to keyId
        } else {
          cloudWarnings += "Payment $keyId: ${r.exceptionOrNull()?.localizedMessage ?: "failed"}"
        }
      }
    }

    backupSnapshot.supplierBills.forEach { bill ->
      val keyId = bill.id.ifBlank { bill.billNumber }
      if (keyId.isNotBlank() && shouldProcess(DmcEntityType.SUPPLIER_BILLS, keyId)) {
        val r = restorer.saveSupplierBill(bill.copy(id = keyId))
        if (r.isSuccess) {
          applied++
          restoredTargets += DmcEntityType.SUPPLIER_BILLS to keyId
        } else {
          cloudWarnings += "Bill $keyId: ${r.exceptionOrNull()?.localizedMessage ?: "failed"}"
        }
      }
    }

    backupSnapshot.suppliers.forEach { supplier ->
      val keyId = supplier.id.ifBlank { supplier.supplierCode }
      if (keyId.isNotBlank() && shouldProcess(DmcEntityType.SUPPLIERS, keyId)) {
        val r = restorer.saveSupplier(supplier.copy(id = keyId))
        if (r.isSuccess) {
          applied++
          restoredTargets += DmcEntityType.SUPPLIERS to keyId
        } else {
          cloudWarnings += "Supplier $keyId: ${r.exceptionOrNull()?.localizedMessage ?: "failed"}"
        }
      }
    }

    // Post-restore verification step
    val postSnapshot = readPostRestoreSnapshot()
    val verified = restoredTargets.count { (type, targetId) ->
      val postIndexed = indexEntities(type, postSnapshot)
      targetId in postIndexed
    }
    val pendingCloudCount = countPendingCloudForTargets(restoredTargets)
    val failedCount = cloudWarnings.size
    val allSucceeded = failedCount == 0

    val warningSummary = cloudWarnings.take(5).joinToString(" | ")
    val message = buildString {
      append("Restored $applied record(s), verified $verified/$applied")
      if (failedCount > 0) append(" • Failed $failedCount")
      if (skippedNewerOrConflict > 0) append(" • Protected $skippedNewerOrConflict newer server/conflict record(s)")
      if (pendingCloudCount > 0) append(" • $pendingCloudCount waiting for cloud upload")
      if (hubsAdded > 0) append(" • Added $hubsAdded missing hub(s)")
      append(" • Pre-restore checkpoint: ${preRestoreManifest.fileName}")
    }

    return DmcRecoveryResult(
      success = allSucceeded,
      appliedCount = applied,
      verifiedCount = verified,
      skippedNewerServerCount = skippedNewerOrConflict,
      cloudSyncWarning = warningSummary,
      preRestoreBackupFileName = preRestoreManifest.fileName,
      message = message,
      failedCount = failedCount,
      pendingCloudCount = pendingCloudCount,
      failedDetails = cloudWarnings.toList(),
    )
  }

  private data class IndexedEntry(
    val id: String,
    val title: String,
    val summary: String,
    val updatedAtMillis: Long,
    val contentDigest: String,
  )

  private fun indexEntities(
    type: DmcEntityType,
    snapshot: DmcDatasetSnapshot,
  ): Map<String, IndexedEntry> {
    val map = LinkedHashMap<String, IndexedEntry>()
    when (type) {
      DmcEntityType.ROUTES -> snapshot.routes.forEach { r ->
        val ts = snapshot.updatedAtMillisFor(type, r.id)
        val hubId = HubCatalog.normalizeHubId(r.hubId)
        val digest = hashFields(r.id, hubId, r.name, r.vehicle, r.maxCrates, r.driverName, r.driverPhone, r.dispatchWindow, r.stagingBay, r.isActive, r.stopOrderIds.joinToString(","))
        map[r.id] = IndexedEntry(r.id, r.name, "${r.driverName} | ${r.vehicle} (${r.stopOrderIds.size} stops)", ts, digest)
      }
      DmcEntityType.SHOPS -> snapshot.shops.forEach { s ->
        val key = s.id.ifBlank { s.shopCode }
        if (key.isNotBlank()) {
          val ts = snapshot.updatedAtMillisFor(type, key, s.updatedAt?.toDate()?.time ?: 0L)
          val hubId = HubCatalog.normalizeHubId(s.hubId)
          val digest = hashFields(hubId, s.shopCode, s.name, s.ownerName, s.phone, s.address, s.pinCode, s.routeId, s.status, s.inquiryStatus, s.confirmedPriceNotes, s.note)
          map[key] = IndexedEntry(key, s.name.ifBlank { s.shopCode }, "${s.shopCode} • ${s.routeId} • ${s.status}", ts, digest)
        }
      }
      DmcEntityType.ORDERS -> snapshot.orders.forEach { o ->
        val key = o.id.ifBlank { o.orderCode }
        if (key.isNotBlank()) {
          val ts = snapshot.updatedAtMillisFor(type, key, o.updatedAt?.toDate()?.time ?: o.createdAt?.toDate()?.time ?: 0L)
          val hubId = HubCatalog.normalizeHubId(o.hubId)
          val digest = hashFields(hubId, o.orderCode, o.shopCode, o.shopName, o.routeId, o.status, "%.2f".format(Locale.US, o.totalAmount), o.itemCount, o.itemsSummary, o.orderDate, o.note)
          map[key] = IndexedEntry(key, "${o.orderCode} (${o.shopName})", "${o.status.uppercase()} • ₹${o.totalAmount.toInt()} • ${o.orderDate}", ts, digest)
        }
      }
      DmcEntityType.STOCKS -> snapshot.stocks.forEach { st ->
        val key = st.id.ifBlank { st.productCode }
        if (key.isNotBlank()) {
          val ts = snapshot.updatedAtMillisFor(type, key, st.updatedAt?.toDate()?.time ?: 0L)
          val hubId = HubCatalog.normalizeHubId(st.hubId)
          val digest = hashFields(hubId, st.productCode, st.productName, st.packSize, st.category, st.quantity, st.minThreshold, "%.2f".format(Locale.US, st.unitPrice))
          map[key] = IndexedEntry(key, st.productName, "${st.productCode} • Qty=${st.quantity}", ts, digest)
        }
      }
      DmcEntityType.PRODUCTS -> snapshot.products.forEach { p ->
        val key = p.id.ifBlank { p.productCode }
        if (key.isNotBlank()) {
          val ts = snapshot.updatedAtMillisFor(type, key, p.updatedAt?.toDate()?.time ?: 0L)
          val hubId = HubCatalog.normalizeHubId(p.hubId)
          val digest = hashFields(hubId, p.productCode, p.sku, p.name, p.category, "%.2f".format(Locale.US, p.wholesalePrice), "%.2f".format(Locale.US, p.mrp), p.stockQuantity, p.status, p.variantsJson)
          map[key] = IndexedEntry(key, p.name, "${p.productCode} • ₹${p.wholesalePrice.toInt()} • Stock=${p.stockQuantity}", ts, digest)
        }
      }
      DmcEntityType.PAYMENTS -> snapshot.payments.forEach { pay ->
        val key = pay.id.ifBlank { pay.receiptCode }
        if (key.isNotBlank()) {
          val ts = snapshot.updatedAtMillisFor(type, key, pay.updatedAt?.toDate()?.time ?: 0L)
          val hubId = HubCatalog.normalizeHubId(pay.hubId)
          val digest = hashFields(hubId, pay.receiptCode, pay.direction, pay.partyName, pay.invoiceRef, "%.2f".format(Locale.US, pay.amount), pay.paymentMethod, pay.paymentDate, pay.note)
          map[key] = IndexedEntry(key, "${pay.receiptCode} • ${pay.partyName}", "${pay.direction} • ₹${pay.amount.toInt()} • ${pay.paymentDate}", ts, digest)
        }
      }
      DmcEntityType.SUPPLIER_BILLS -> snapshot.supplierBills.forEach { b ->
        val key = b.id.ifBlank { b.billNumber }
        if (key.isNotBlank()) {
          val ts = snapshot.updatedAtMillisFor(type, key, b.updatedAt?.toDate()?.time ?: 0L)
          val hubId = HubCatalog.normalizeHubId(b.hubId)
          val digest = hashFields(hubId, b.supplierCode, b.supplierName, b.billNumber, "%.2f".format(Locale.US, b.totalBilled), "%.2f".format(Locale.US, b.paidAmount), b.dueDate, b.status, b.notes)
          map[key] = IndexedEntry(key, "${b.billNumber} • ${b.supplierName}", "${b.status} • Paid ₹${b.paidAmount.toInt()}/${b.totalBilled.toInt()}", ts, digest)
        }
      }
      DmcEntityType.SUPPLIERS -> snapshot.suppliers.forEach { s ->
        val key = s.id.ifBlank { s.supplierCode }
        if (key.isNotBlank()) {
          val ts = snapshot.updatedAtMillisFor(type, key, s.updatedAt?.toDate()?.time ?: 0L)
          val hubId = HubCatalog.normalizeHubId(s.hubId)
          val digest = hashFields(hubId, s.supplierCode, s.name, s.category, s.contactPerson, s.phone, s.address, s.gstin, s.status, s.creditTerms)
          map[key] = IndexedEntry(key, s.name, "${s.supplierCode} • ${s.status} • ${s.phone}", ts, digest)
        }
      }
    }
    return map
  }

  private fun hashFields(vararg parts: Any?): String {
    val joined = parts.joinToString("|") { it?.toString()?.trim().orEmpty() }
    return DmcBackupEngine.sha256Hex(joined.toByteArray(Charsets.UTF_8))
  }
}
