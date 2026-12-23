package com.example.data.datamanagement

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import com.example.data.model.DeliveryRoute
import com.example.data.model.HubCatalog
import com.example.data.model.HubProfile
import com.example.data.model.OrderRecord
import com.example.data.model.OrderStatus
import com.example.data.model.PaymentDirection
import com.example.data.model.PaymentMethod
import com.example.data.model.PaymentTransaction
import com.example.data.model.Product
import com.example.data.model.ProductStatus
import com.example.data.model.RoutesCatalog
import com.example.data.model.Shop
import com.example.data.model.ShopStatus
import com.example.data.model.InquiryStatus
import com.example.data.model.StockItem
import com.example.data.model.Supplier
import com.example.data.model.SupplierBill
import com.example.data.model.SupplierBillStatus
import com.example.data.model.SupplierStatus
import com.google.firebase.Timestamp
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToLong
import org.json.JSONArray
import org.json.JSONObject

class DmcBackupEngine(private val context: Context) {

  data class WrittenBackupArtifacts(
    val manifest: DmcBackupEntity,
    val rawContent: String,
    val reportFilePath: String,
  )

  data class ParsedBackupResult(
    val snapshot: DmcDatasetSnapshot,
    val integrity: DmcIntegrityResult,
    val backupType: String,
    val createdBy: String,
    val notes: String,
  )

  fun ensureInternalFolders(): Map<String, File> {
    val root = File(context.filesDir, DmcFolderCategory.ROOT).apply { mkdirs() }
    return mapOf(
      DmcFolderCategory.ROOT to root,
      DmcFolderCategory.FULL_BACKUPS to File(root, DmcFolderCategory.FULL_BACKUPS).apply { mkdirs() },
      DmcFolderCategory.SELECTIVE_EXPORTS to File(root, DmcFolderCategory.SELECTIVE_EXPORTS).apply { mkdirs() },
      DmcFolderCategory.RECOVERY_POINTS to File(root, DmcFolderCategory.RECOVERY_POINTS).apply { mkdirs() },
      DmcFolderCategory.BACKUP_REPORTS to File(root, DmcFolderCategory.BACKUP_REPORTS).apply { mkdirs() },
    )
  }

  fun createAndStoreBackup(
    snapshot: DmcDatasetSnapshot,
    backupType: String,
    selectedEntities: Set<DmcEntityType>,
    format: String,
    adminIdentity: String,
    safTreeUriString: String = "",
    notes: String = "",
  ): WrittenBackupArtifacts {
    val folders = ensureInternalFolders()
    val effectiveEntities = selectedEntities.ifEmpty { DmcEntityType.entries.toSet() }
    val folderCategory = when (backupType) {
      DmcBackupType.PRE_RESTORE -> DmcFolderCategory.RECOVERY_POINTS
      DmcBackupType.SELECTIVE -> DmcFolderCategory.SELECTIVE_EXPORTS
      else -> DmcFolderCategory.FULL_BACKUPS
    }
    val nowMs = System.currentTimeMillis()
    val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(nowMs))
    val backupId = "bkp_${ts}_${UUID.randomUUID().toString().replace("-", "").take(6)}"
    val formatUpper = if (format.equals("CSV", ignoreCase = true)) "CSV" else "JSON"
    val scopeTag = if (effectiveEntities.size == DmcEntityType.entries.size) {
      "all"
    } else {
      effectiveEntities.take(2).joinToString("_") { it.jsonKey.lowercase() }
    }
    val prefix = when (backupType) {
      DmcBackupType.PRE_RESTORE -> "homely_recovery_pre_restore"
      DmcBackupType.SCHEDULED -> "homely_scheduled_backup"
      DmcBackupType.SELECTIVE -> "homely_selective_$scopeTag"
      else -> "homely_full_backup"
    }
    val ext = if (formatUpper == "CSV") "csv" else "json"
    val fileName = "${prefix}_$ts.$ext"
    val targetFolder = folders.getValue(folderCategory)
    val outFile = File(targetFolder, fileName)
    val relPath = "${DmcFolderCategory.ROOT}/$folderCategory/$fileName"

    val filteredSnapshot = filterSnapshot(snapshot, effectiveEntities)
    val dataObj = buildDataJsonObject(filteredSnapshot)

    val rawContent: String
    val checksum: String
    if (formatUpper == "CSV") {
      rawContent = buildCsvExport(filteredSnapshot, effectiveEntities)
      checksum = sha256Hex(rawContent.toByteArray(Charsets.UTF_8))
    } else {
      checksum = computeDataChecksumSha256(dataObj)
      val envelope = JSONObject().apply {
        put("schemaVersion", 1)
        put("app", "Homely by Homie")
        put("backupId", backupId)
        put("backupType", backupType)
        put("createdAt", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date(nowMs)))
        put("createdAtMillis", nowMs)
        put("createdBy", adminIdentity)
        put("checksumAlgorithm", "SHA-256")
        put("checksumSha256", checksum)
        put("notes", notes)
        put(
          "counts",
          JSONObject().apply {
            DmcEntityType.entries.forEach { put(it.jsonKey, filteredSnapshot.countFor(it)) }
          },
        )
        put("totalRecords", filteredSnapshot.totalRecords())
        put("hubs", encodeHubsJson(snapshot.hubs))
        put("data", dataObj)
      }
      rawContent = envelope.toString(2)
    }

    val rawBytes = rawContent.toByteArray(Charsets.UTF_8)
    outFile.writeBytes(rawBytes)

    // Write structured backup report to Backup_Reports/
    val reportFileName = "homely_backup_report_${ts}_${backupId.takeLast(4)}.json"
    val reportFile = File(folders.getValue(DmcFolderCategory.BACKUP_REPORTS), reportFileName)
    val reportJson = JSONObject().apply {
      put("backupId", backupId)
      put("backupType", backupType)
      put("folderCategory", folderCategory)
      put("fileName", fileName)
      put("relativePath", relPath)
      put("format", formatUpper)
      put("fileSizeBytes", rawBytes.size.toLong())
      put("sha256Checksum", checksum)
      put("recordCount", filteredSnapshot.totalRecords())
      put("createdAtMillis", nowMs)
      put("createdBy", adminIdentity)
      put("status", DmcVerificationStatus.VERIFIED)
    }.toString(2)
    reportFile.writeText(reportJson, Charsets.UTF_8)

    val safFileUri = if (safTreeUriString.isNotBlank()) {
      runCatching {
        val mime = if (formatUpper == "CSV") "text/csv" else "application/json"
        writeFileToSafStructure(
          treeUri = Uri.parse(safTreeUriString),
          subFolderName = folderCategory,
          fileName = fileName,
          mimeType = mime,
          bytes = rawBytes,
        ).also {
          writeFileToSafStructure(
            treeUri = Uri.parse(safTreeUriString),
            subFolderName = DmcFolderCategory.BACKUP_REPORTS,
            fileName = reportFileName,
            mimeType = "application/json",
            bytes = reportJson.toByteArray(Charsets.UTF_8),
          )
        }
      }.getOrDefault("")
    } else {
      ""
    }

    val manifest = DmcBackupEntity(
      id = backupId,
      backupType = backupType,
      folderCategory = folderCategory,
      fileName = fileName,
      relativePath = relPath,
      localFilePath = outFile.absolutePath,
      safUri = safFileUri,
      format = formatUpper,
      fileSizeBytes = rawBytes.size.toLong(),
      sha256Checksum = checksum,
      recordCount = filteredSnapshot.totalRecords(),
      includedEntitiesCsv = effectiveEntities.joinToString(",") { it.jsonKey },
      createdAtMillis = nowMs,
      createdBy = adminIdentity,
      verifiedAtMillis = nowMs,
      verificationStatus = DmcVerificationStatus.VERIFIED,
      notes = notes,
    )
    return WrittenBackupArtifacts(manifest, rawContent, reportFile.absolutePath)
  }

  fun storeReportFile(
    filePrefix: String,
    jsonContent: String,
    safTreeUriString: String = "",
  ): String {
    val folders = ensureInternalFolders()
    val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    val fileName = "${filePrefix}_$ts.json"
    val file = File(folders.getValue(DmcFolderCategory.BACKUP_REPORTS), fileName)
    val bytes = jsonContent.toByteArray(Charsets.UTF_8)
    file.writeBytes(bytes)
    if (safTreeUriString.isNotBlank()) {
      runCatching {
        writeFileToSafStructure(
          treeUri = Uri.parse(safTreeUriString),
          subFolderName = DmcFolderCategory.BACKUP_REPORTS,
          fileName = fileName,
          mimeType = "application/json",
          bytes = bytes,
        )
      }
    }
    return file.absolutePath
  }

  fun verifyStoredBackup(entity: DmcBackupEntity): DmcIntegrityResult {
    val file = File(entity.localFilePath)
    if (!file.exists() || !file.isFile) {
      return DmcIntegrityResult(
        isValid = false,
        status = DmcVerificationStatus.FAILED,
        computedChecksum = "",
        expectedChecksum = entity.sha256Checksum,
        recordCount = entity.recordCount,
        message = "Backup file missing on device storage: ${entity.fileName}",
      )
    }
    val bytes = file.readBytes()
    if (entity.format.equals("CSV", ignoreCase = true)) {
      val computed = sha256Hex(bytes)
      val ok = computed.equals(entity.sha256Checksum, ignoreCase = true)
      return DmcIntegrityResult(
        isValid = ok,
        status = if (ok) DmcVerificationStatus.VERIFIED else DmcVerificationStatus.FAILED,
        computedChecksum = computed,
        expectedChecksum = entity.sha256Checksum,
        recordCount = entity.recordCount,
        message = if (ok) "CSV backup SHA-256 verified intact." else "CSV checksum mismatch — file may be tampered.",
      )
    }
    val parsed = parseAndVerifyBackupJson(bytes.toString(Charsets.UTF_8), expectedManifestChecksum = entity.sha256Checksum)
    return parsed.fold(
      onSuccess = { it.integrity },
      onFailure = { err ->
        DmcIntegrityResult(
          isValid = false,
          status = DmcVerificationStatus.FAILED,
          computedChecksum = "",
          expectedChecksum = entity.sha256Checksum,
          recordCount = entity.recordCount,
          message = err.localizedMessage ?: "Corrupt JSON backup file",
        )
      },
    )
  }

  fun parseAndVerifyBackupJson(
    rawJson: String,
    expectedManifestChecksum: String? = null,
    sourceLabel: String = "Backup Snapshot",
  ): Result<ParsedBackupResult> {
    if (rawJson.isBlank()) {
      return Result.failure(IllegalArgumentException("Backup file is empty."))
    }
    return runCatching {
      val root = JSONObject(rawJson)
      val isEnvelope = root.has("data") && root.optJSONObject("data") != null
      val dataObj = if (isEnvelope) root.getJSONObject("data") else root

      val recognizedKeys = DmcEntityType.entries.count { dataObj.optJSONArray(it.jsonKey) != null }
      if (recognizedKeys == 0) {
        throw IllegalArgumentException("Invalid backup schema: no recognized B2B data collections found.")
      }

      val canonicalData = JSONObject().apply {
        DmcEntityType.entries.forEach { entityType ->
          put(entityType.jsonKey, dataObj.optJSONArray(entityType.jsonKey) ?: JSONArray())
        }
      }
      val computedChecksum = computeDataChecksumSha256(canonicalData)
      val envelopeChecksum = root.optString("checksumSha256", "").trim().lowercase()
      val targetExpected = (expectedManifestChecksum?.takeIf { it.isNotBlank() } ?: envelopeChecksum).lowercase()

      val integrity = when {
        targetExpected.isNotBlank() && computedChecksum.equals(targetExpected, ignoreCase = true) -> DmcIntegrityResult(
          isValid = true,
          status = DmcVerificationStatus.VERIFIED,
          computedChecksum = computedChecksum,
          expectedChecksum = targetExpected,
          recordCount = 0,
          message = "SHA-256 payload checksum verified.",
        )
        targetExpected.isNotBlank() -> DmcIntegrityResult(
          isValid = false,
          status = DmcVerificationStatus.FAILED,
          computedChecksum = computedChecksum,
          expectedChecksum = targetExpected,
          recordCount = 0,
          message = "Checksum mismatch (expected ${targetExpected.take(12)}..., got ${computedChecksum.take(12)}...). File corrupted or tampered.",
        )
        else -> DmcIntegrityResult(
          isValid = true,
          status = DmcVerificationStatus.LEGACY_UNHASHED,
          computedChecksum = computedChecksum,
          expectedChecksum = "",
          recordCount = 0,
          message = "Legacy snapshot schema valid (no envelope SHA-256 header present).",
        )
      }

      val snapshot = decodeSnapshotFromDataJson(
        dataObj = canonicalData,
        exportedAtMillis = root.optLong("createdAtMillis", root.optLong("exportedAtMillis", System.currentTimeMillis())),
        exportedAtIso = root.optString("createdAt", root.optString("exportedAt", "")),
        userId = root.optString("userId", ""),
        sourceLabel = sourceLabel,
        hubs = decodeHubsJson(root.optJSONArray("hubs")),
      )
      ParsedBackupResult(
        snapshot = snapshot,
        integrity = integrity.copy(recordCount = snapshot.totalRecords()),
        backupType = root.optString("backupType", DmcBackupType.FULL),
        createdBy = root.optString("createdBy", "Unknown"),
        notes = root.optString("notes", ""),
      )
    }
  }

  fun buildShareUri(filePath: String): Uri? {
    val file = File(filePath)
    if (!file.exists()) return null
    return FileProvider.getUriForFile(
      context,
      "${context.packageName}.fileprovider",
      file,
    )
  }

  fun writeFileToSafStructure(
    treeUri: Uri,
    subFolderName: String,
    fileName: String,
    mimeType: String,
    bytes: ByteArray,
  ): String {
    val resolver = context.contentResolver
    val rootTreeDocId = DocumentsContract.getTreeDocumentId(treeUri)
    val rootDirUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootTreeDocId)
    val b2bRootUri = findOrCreateSafDirectory(treeUri, rootDirUri, DmcFolderCategory.ROOT)
    // Pre-create all 4 standard subfolders so laptop structure stays uniform
    listOf(
      DmcFolderCategory.FULL_BACKUPS,
      DmcFolderCategory.SELECTIVE_EXPORTS,
      DmcFolderCategory.RECOVERY_POINTS,
      DmcFolderCategory.BACKUP_REPORTS,
    ).forEach { folder ->
      findOrCreateSafDirectory(treeUri, b2bRootUri, folder)
    }
    val subDirUri = findOrCreateSafDirectory(treeUri, b2bRootUri, subFolderName)
    val createdUri = DocumentsContract.createDocument(resolver, subDirUri, mimeType, fileName)
      ?: throw IllegalStateException("Could not create document $fileName in selected folder.")
    resolver.openOutputStream(createdUri, "w")?.use { out ->
      out.write(bytes)
      out.flush()
    } ?: throw IllegalStateException("Unable to open output stream for $fileName")
    return createdUri.toString()
  }

  private fun findOrCreateSafDirectory(treeUri: Uri, parentDocUri: Uri, dirName: String): Uri {
    val resolver = context.contentResolver
    val parentDocId = DocumentsContract.getDocumentId(parentDocUri)
    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
    val projection = arrayOf(
      DocumentsContract.Document.COLUMN_DOCUMENT_ID,
      DocumentsContract.Document.COLUMN_DISPLAY_NAME,
      DocumentsContract.Document.COLUMN_MIME_TYPE,
    )
    resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
      val idIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
      val nameIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
      val mimeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
      while (cursor.moveToNext()) {
        if (
          cursor.getString(nameIdx) == dirName &&
          cursor.getString(mimeIdx) == DocumentsContract.Document.MIME_TYPE_DIR
        ) {
          return DocumentsContract.buildDocumentUriUsingTree(treeUri, cursor.getString(idIdx))
        }
      }
    }
    return DocumentsContract.createDocument(
      resolver,
      parentDocUri,
      DocumentsContract.Document.MIME_TYPE_DIR,
      dirName,
    ) ?: throw IllegalStateException("Failed to create folder $dirName via SAF.")
  }

  private fun filterSnapshot(
    snapshot: DmcDatasetSnapshot,
    selected: Set<DmcEntityType>,
  ): DmcDatasetSnapshot {
    return snapshot.copy(
      routes = if (DmcEntityType.ROUTES in selected) snapshot.routes else emptyList(),
      shops = if (DmcEntityType.SHOPS in selected) snapshot.shops else emptyList(),
      orders = if (DmcEntityType.ORDERS in selected) snapshot.orders else emptyList(),
      stocks = if (DmcEntityType.STOCKS in selected) snapshot.stocks else emptyList(),
      products = if (DmcEntityType.PRODUCTS in selected) snapshot.products else emptyList(),
      payments = if (DmcEntityType.PAYMENTS in selected) snapshot.payments else emptyList(),
      supplierBills = if (DmcEntityType.SUPPLIER_BILLS in selected) snapshot.supplierBills else emptyList(),
      suppliers = if (DmcEntityType.SUPPLIERS in selected) snapshot.suppliers else emptyList(),
    )
  }

  fun buildDataJsonObject(snapshot: DmcDatasetSnapshot): JSONObject {
    return JSONObject().apply {
      put(
        "routes",
        JSONArray().apply {
          snapshot.routes.forEach { r ->
            put(
              JSONObject().apply {
                put("id", r.id)
                put("hubId", HubCatalog.normalizeHubId(r.hubId))
                put("name", r.name)
                put("vehicle", r.vehicle)
                put("maxCrates", r.maxCrates)
                put("driverName", r.driverName)
                put("driverPhone", r.driverPhone)
                put("dispatchWindow", r.dispatchWindow)
                put("stagingBay", r.stagingBay)
                put("colorIndex", r.colorIndex)
                put("isActive", r.isActive)
                put("stopOrderIds", JSONArray(r.stopOrderIds))
                put("updatedAtMillis", snapshot.updatedAtMillisFor(DmcEntityType.ROUTES, r.id))
              }
            )
          }
        },
      )
      put(
        "shops",
        JSONArray().apply {
          snapshot.shops.forEach { s ->
            val fallbackTs = s.updatedAt?.toDate()?.time ?: s.createdAt?.toDate()?.time ?: 0L
            put(
              JSONObject().apply {
                put("id", s.id)
                put("userId", s.userId)
                put("hubId", HubCatalog.normalizeHubId(s.hubId))
                put("shopCode", s.shopCode)
                put("name", s.name)
                put("ownerName", s.ownerName)
                put("phone", s.phone)
                put("secondaryPhone", s.secondaryPhone)
                put("address", s.address)
                put("pinCode", s.pinCode)
                put("routeId", s.routeId)
                put("photoUri", s.photoUri)
                put("latitude", s.latitude)
                put("longitude", s.longitude)
                put("note", s.note)
                put("status", s.status)
                put("inquiryStatus", s.inquiryStatus)
                put("enquiryDate", s.enquiryDate)
                put("callDate", s.callDate)
                put("lastOrderDate", s.lastOrderDate)
                put("lastCallDate", s.lastCallDate)
                put("confirmedPriceNotes", s.confirmedPriceNotes)
                put("mapsLink", s.mapsLink)
                put("addedBy", s.addedBy)
                put("updatedAtMillis", snapshot.updatedAtMillisFor(DmcEntityType.SHOPS, s.id, fallbackTs))
              }
            )
          }
        },
      )
      put(
        "orders",
        JSONArray().apply {
          snapshot.orders.forEach { o ->
            val fallbackTs = o.updatedAt?.toDate()?.time ?: o.createdAt?.toDate()?.time ?: 0L
            put(
              JSONObject().apply {
                put("id", o.id)
                put("userId", o.userId)
                put("hubId", HubCatalog.normalizeHubId(o.hubId))
                put("orderCode", o.orderCode)
                put("shopId", o.shopId)
                put("shopCode", o.shopCode)
                put("shopName", o.shopName)
                put("routeId", o.routeId)
                put("status", o.status)
                put("totalAmount", o.totalAmount)
                put("itemCount", o.itemCount)
                put("itemsSummary", o.itemsSummary)
                put("orderDate", o.orderDate)
                put("note", o.note)
                put("updatedAtMillis", snapshot.updatedAtMillisFor(DmcEntityType.ORDERS, o.id, fallbackTs))
              }
            )
          }
        },
      )
      put(
        "stocks",
        JSONArray().apply {
          snapshot.stocks.forEach { st ->
            val fallbackTs = st.updatedAt?.toDate()?.time ?: st.createdAt?.toDate()?.time ?: 0L
            put(
              JSONObject().apply {
                put("id", st.id)
                put("userId", st.userId)
                put("hubId", HubCatalog.normalizeHubId(st.hubId))
                put("productCode", st.productCode)
                put("productName", st.productName)
                put("packSize", st.packSize)
                put("category", st.category)
                put("quantity", st.quantity)
                put("minThreshold", st.minThreshold)
                put("unitPrice", st.unitPrice)
                put("updatedAtMillis", snapshot.updatedAtMillisFor(DmcEntityType.STOCKS, st.id, fallbackTs))
              }
            )
          }
        },
      )
      put(
        "products",
        JSONArray().apply {
          snapshot.products.forEach { p ->
            val fallbackTs = p.updatedAt?.toDate()?.time ?: p.createdAt?.toDate()?.time ?: 0L
            put(
              JSONObject().apply {
                put("id", p.id)
                put("userId", p.userId)
                put("hubId", HubCatalog.normalizeHubId(p.hubId))
                put("productCode", p.productCode)
                put("sku", p.sku)
                put("barcode", p.barcode)
                put("name", p.name)
                put("category", p.category)
                put("brand", p.brand)
                put("baseUnit", p.baseUnit)
                put("sellingUnit", p.sellingUnit)
                put("casePack", p.casePack)
                put("packSize", p.packSize)
                put("wholesalePrice", p.wholesalePrice)
                put("mrp", p.mrp)
                put("stockQuantity", p.stockQuantity)
                put("minThreshold", p.minThreshold)
                put("photoUri", p.photoUri)
                put("notes", p.notes)
                put("status", p.status)
                put("salesVelocity", p.salesVelocity)
                put("hasVariants", p.hasVariants)
                put("variantsJson", p.variantsJson)
                put("addedDate", p.addedDate)
                put("updatedAtMillis", snapshot.updatedAtMillisFor(DmcEntityType.PRODUCTS, p.id, fallbackTs))
              }
            )
          }
        },
      )
      put(
        "payments",
        JSONArray().apply {
          snapshot.payments.forEach { pay ->
            val fallbackTs = pay.updatedAt?.toDate()?.time ?: pay.createdAt?.toDate()?.time ?: 0L
            put(
              JSONObject().apply {
                put("id", pay.id)
                put("userId", pay.userId)
                put("hubId", HubCatalog.normalizeHubId(pay.hubId))
                put("receiptCode", pay.receiptCode)
                put("direction", pay.direction)
                put("partyId", pay.partyId)
                put("partyCode", pay.partyCode)
                put("partyName", pay.partyName)
                put("contactName", pay.contactName)
                put("phone", pay.phone)
                put("invoiceRef", pay.invoiceRef)
                put("amount", pay.amount)
                put("paymentMethod", pay.paymentMethod)
                put("referenceNumber", pay.referenceNumber)
                put("paymentDate", pay.paymentDate)
                put("recordedBy", pay.recordedBy)
                put("note", pay.note)
                put("updatedAtMillis", snapshot.updatedAtMillisFor(DmcEntityType.PAYMENTS, pay.id, fallbackTs))
              }
            )
          }
        },
      )
      put(
        "supplierBills",
        JSONArray().apply {
          snapshot.supplierBills.forEach { b ->
            val fallbackTs = b.updatedAt?.toDate()?.time ?: b.createdAt?.toDate()?.time ?: 0L
            put(
              JSONObject().apply {
                put("id", b.id)
                put("userId", b.userId)
                put("hubId", HubCatalog.normalizeHubId(b.hubId))
                put("supplierCode", b.supplierCode)
                put("supplierName", b.supplierName)
                put("contactPerson", b.contactPerson)
                put("phone", b.phone)
                put("location", b.location)
                put("category", b.category)
                put("billNumber", b.billNumber)
                put("totalBilled", b.totalBilled)
                put("paidAmount", b.paidAmount)
                put("billDate", b.billDate)
                put("dueDate", b.dueDate)
                put("status", b.status)
                put("notes", b.notes)
                put("updatedAtMillis", snapshot.updatedAtMillisFor(DmcEntityType.SUPPLIER_BILLS, b.id, fallbackTs))
              }
            )
          }
        },
      )
      put(
        "suppliers",
        JSONArray().apply {
          snapshot.suppliers.forEach { s ->
            val fallbackTs = s.updatedAt?.toDate()?.time ?: s.createdAt?.toDate()?.time ?: 0L
            put(
              JSONObject().apply {
                put("id", s.id)
                put("userId", s.userId)
                put("hubId", HubCatalog.normalizeHubId(s.hubId))
                put("supplierCode", s.supplierCode)
                put("name", s.name)
                put("category", s.category)
                put("contactPerson", s.contactPerson)
                put("contactRole", s.contactRole)
                put("altContactPerson", s.altContactPerson)
                put("phone", s.phone)
                put("altPhone", s.altPhone)
                put("email", s.email)
                put("address", s.address)
                put("pinCode", s.pinCode)
                put("mapsLink", s.mapsLink)
                put("latitude", s.latitude)
                put("longitude", s.longitude)
                put("photoUri", s.photoUri)
                put("gstin", s.gstin)
                put("kycVerified", s.kycVerified)
                put("creditTerms", s.creditTerms)
                put("confirmedPriceNotes", s.confirmedPriceNotes)
                put("notes", s.notes)
                put("status", s.status)
                put("addedDate", s.addedDate)
                put("addedBy", s.addedBy)
                put("updatedAtMillis", snapshot.updatedAtMillisFor(DmcEntityType.SUPPLIERS, s.id, fallbackTs))
              }
            )
          }
        },
      )
    }
  }

  private fun decodeSnapshotFromDataJson(
    dataObj: JSONObject,
    exportedAtMillis: Long,
    exportedAtIso: String,
    userId: String,
    sourceLabel: String,
    hubs: List<HubProfile> = emptyList(),
  ): DmcDatasetSnapshot {
    val updatedMap = mutableMapOf<String, Long>()
    fun recordTs(type: DmcEntityType, id: String, ts: Long) {
      if (id.isNotBlank() && ts > 0L) {
        updatedMap["${type.jsonKey}:$id"] = ts
      }
    }

    val routes = buildList {
      val arr = dataObj.optJSONArray("routes") ?: JSONArray()
      for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val id = o.optString("id", "").trim()
        if (id.isBlank()) continue
        val stopsArr = o.optJSONArray("stopOrderIds") ?: JSONArray()
        val stops = buildList {
          for (j in 0 until stopsArr.length()) {
            stopsArr.optString(j).trim().takeIf { it.isNotEmpty() }?.let { add(it) }
          }
        }
        val ts = o.optLong("updatedAtMillis", 0L)
        recordTs(DmcEntityType.ROUTES, id, ts)
        add(
          DeliveryRoute(
            id = id,
            name = o.optString("name", id),
            vehicle = o.optString("vehicle", ""),
            maxCrates = o.optInt("maxCrates", 35),
            driverName = o.optString("driverName", ""),
            driverPhone = o.optString("driverPhone", ""),
            dispatchWindow = o.optString("dispatchWindow", ""),
            stagingBay = o.optString("stagingBay", ""),
            colorIndex = o.optInt("colorIndex", 0),
            isActive = o.optBoolean("isActive", true),
            stopOrderIds = stops,
            hubId = HubCatalog.normalizeHubId(o.optString("hubId", "")),
          )
        )
      }
    }

    val shops = buildList {
      val arr = dataObj.optJSONArray("shops") ?: JSONArray()
      for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val id = o.optString("id", "").ifBlank { o.optString("shopCode", "") }.trim()
        if (id.isBlank()) continue
        val ts = o.optLong("updatedAtMillis", 0L)
        recordTs(DmcEntityType.SHOPS, id, ts)
        val tsObj = ts.takeIf { it > 0L }?.let { Timestamp(it / 1000L, 0) }
        add(
          Shop(
            id = id,
            userId = o.optString("userId", userId),
            hubId = HubCatalog.normalizeHubId(o.optString("hubId", "")),
            shopCode = o.optString("shopCode", ""),
            name = o.optString("name", ""),
            ownerName = o.optString("ownerName", ""),
            phone = o.optString("phone", ""),
            secondaryPhone = o.optString("secondaryPhone", ""),
            address = o.optString("address", ""),
            pinCode = o.optString("pinCode", ""),
            routeId = o.optString("routeId", RoutesCatalog.UNALLOCATED),
            photoUri = o.optString("photoUri", ""),
            latitude = o.optDouble("latitude", 0.0),
            longitude = o.optDouble("longitude", 0.0),
            note = o.optString("note", ""),
            status = o.optString("status", ShopStatus.ACTIVE),
            inquiryStatus = o.optString("inquiryStatus", InquiryStatus.PENDING_INQUIRY),
            enquiryDate = o.optString("enquiryDate", ""),
            callDate = o.optString("callDate", ""),
            lastOrderDate = o.optString("lastOrderDate", ""),
            lastCallDate = o.optString("lastCallDate", ""),
            confirmedPriceNotes = o.optString("confirmedPriceNotes", ""),
            mapsLink = o.optString("mapsLink", ""),
            addedBy = o.optString("addedBy", ""),
            updatedAt = tsObj,
          )
        )
      }
    }

    val orders = buildList {
      val arr = dataObj.optJSONArray("orders") ?: JSONArray()
      for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val id = o.optString("id", "").ifBlank { o.optString("orderCode", "") }.trim()
        if (id.isBlank()) continue
        val ts = o.optLong("updatedAtMillis", 0L)
        recordTs(DmcEntityType.ORDERS, id, ts)
        val tsObj = ts.takeIf { it > 0L }?.let { Timestamp(it / 1000L, 0) }
        add(
          OrderRecord(
            id = id,
            userId = o.optString("userId", userId),
            hubId = HubCatalog.normalizeHubId(o.optString("hubId", "")),
            orderCode = o.optString("orderCode", ""),
            shopId = o.optString("shopId", ""),
            shopCode = o.optString("shopCode", ""),
            shopName = o.optString("shopName", ""),
            routeId = o.optString("routeId", RoutesCatalog.UNALLOCATED),
            status = o.optString("status", OrderStatus.CONFIRMED),
            totalAmount = o.optDouble("totalAmount", 0.0),
            itemCount = o.optInt("itemCount", 1),
            itemsSummary = o.optString("itemsSummary", ""),
            orderDate = o.optString("orderDate", ""),
            note = o.optString("note", ""),
            updatedAt = tsObj,
          )
        )
      }
    }

    val stocks = buildList {
      val arr = dataObj.optJSONArray("stocks") ?: JSONArray()
      for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val id = o.optString("id", "").ifBlank { o.optString("productCode", "") }.trim()
        if (id.isBlank()) continue
        val ts = o.optLong("updatedAtMillis", 0L)
        recordTs(DmcEntityType.STOCKS, id, ts)
        val tsObj = ts.takeIf { it > 0L }?.let { Timestamp(it / 1000L, 0) }
        add(
          StockItem(
            id = id,
            userId = o.optString("userId", userId),
            hubId = HubCatalog.normalizeHubId(o.optString("hubId", "")),
            productCode = o.optString("productCode", ""),
            productName = o.optString("productName", ""),
            packSize = o.optString("packSize", ""),
            category = o.optString("category", ""),
            quantity = o.optInt("quantity", 0),
            minThreshold = o.optInt("minThreshold", 30),
            unitPrice = o.optDouble("unitPrice", 0.0),
            updatedAt = tsObj,
          )
        )
      }
    }

    val products = buildList {
      val arr = dataObj.optJSONArray("products") ?: JSONArray()
      for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val id = o.optString("id", "").ifBlank { o.optString("productCode", "") }.trim()
        if (id.isBlank()) continue
        val ts = o.optLong("updatedAtMillis", 0L)
        recordTs(DmcEntityType.PRODUCTS, id, ts)
        val tsObj = ts.takeIf { it > 0L }?.let { Timestamp(it / 1000L, 0) }
        add(
          Product(
            id = id,
            userId = o.optString("userId", userId),
            hubId = HubCatalog.normalizeHubId(o.optString("hubId", "")),
            productCode = o.optString("productCode", ""),
            sku = o.optString("sku", ""),
            barcode = o.optString("barcode", ""),
            name = o.optString("name", ""),
            category = o.optString("category", ""),
            brand = o.optString("brand", ""),
            baseUnit = o.optString("baseUnit", "Gram (g)"),
            sellingUnit = o.optString("sellingUnit", "Pouch / Packet"),
            casePack = o.optString("casePack", ""),
            packSize = o.optString("packSize", ""),
            wholesalePrice = o.optDouble("wholesalePrice", 0.0),
            mrp = o.optDouble("mrp", 0.0),
            stockQuantity = o.optInt("stockQuantity", 0),
            minThreshold = o.optInt("minThreshold", 30),
            photoUri = o.optString("photoUri", ""),
            notes = o.optString("notes", ""),
            status = o.optString("status", ProductStatus.ACTIVE),
            salesVelocity = o.optInt("salesVelocity", 0),
            hasVariants = o.optBoolean("hasVariants", false),
            variantsJson = o.optString("variantsJson", ""),
            addedDate = o.optString("addedDate", ""),
            updatedAt = tsObj,
          )
        )
      }
    }

    val payments = buildList {
      val arr = dataObj.optJSONArray("payments") ?: JSONArray()
      for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val id = o.optString("id", "").ifBlank { o.optString("receiptCode", "") }.trim()
        if (id.isBlank()) continue
        val ts = o.optLong("updatedAtMillis", 0L)
        recordTs(DmcEntityType.PAYMENTS, id, ts)
        val tsObj = ts.takeIf { it > 0L }?.let { Timestamp(it / 1000L, 0) }
        add(
          PaymentTransaction(
            id = id,
            userId = o.optString("userId", userId),
            hubId = HubCatalog.normalizeHubId(o.optString("hubId", "")),
            receiptCode = o.optString("receiptCode", ""),
            direction = o.optString("direction", PaymentDirection.COLLECT),
            partyId = o.optString("partyId", ""),
            partyCode = o.optString("partyCode", ""),
            partyName = o.optString("partyName", ""),
            contactName = o.optString("contactName", ""),
            phone = o.optString("phone", ""),
            invoiceRef = o.optString("invoiceRef", ""),
            amount = o.optDouble("amount", 0.0),
            paymentMethod = o.optString("paymentMethod", PaymentMethod.UPI),
            referenceNumber = o.optString("referenceNumber", ""),
            paymentDate = o.optString("paymentDate", ""),
            recordedBy = o.optString("recordedBy", ""),
            note = o.optString("note", ""),
            updatedAt = tsObj,
          )
        )
      }
    }

    val supplierBills = buildList {
      val arr = dataObj.optJSONArray("supplierBills") ?: JSONArray()
      for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val id = o.optString("id", "").ifBlank { o.optString("billNumber", "") }.trim()
        if (id.isBlank()) continue
        val ts = o.optLong("updatedAtMillis", 0L)
        recordTs(DmcEntityType.SUPPLIER_BILLS, id, ts)
        val tsObj = ts.takeIf { it > 0L }?.let { Timestamp(it / 1000L, 0) }
        add(
          SupplierBill(
            id = id,
            userId = o.optString("userId", userId),
            hubId = HubCatalog.normalizeHubId(o.optString("hubId", "")),
            supplierCode = o.optString("supplierCode", ""),
            supplierName = o.optString("supplierName", ""),
            contactPerson = o.optString("contactPerson", ""),
            phone = o.optString("phone", ""),
            location = o.optString("location", ""),
            category = o.optString("category", ""),
            billNumber = o.optString("billNumber", ""),
            totalBilled = o.optDouble("totalBilled", 0.0),
            paidAmount = o.optDouble("paidAmount", 0.0),
            billDate = o.optString("billDate", ""),
            dueDate = o.optString("dueDate", ""),
            status = o.optString("status", SupplierBillStatus.PENDING),
            notes = o.optString("notes", ""),
            updatedAt = tsObj,
          )
        )
      }
    }

    val suppliers = buildList {
      val arr = dataObj.optJSONArray("suppliers") ?: JSONArray()
      for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val id = o.optString("id", "").ifBlank { o.optString("supplierCode", "") }.trim()
        if (id.isBlank()) continue
        val ts = o.optLong("updatedAtMillis", 0L)
        recordTs(DmcEntityType.SUPPLIERS, id, ts)
        val tsObj = ts.takeIf { it > 0L }?.let { Timestamp(it / 1000L, 0) }
        add(
          Supplier(
            id = id,
            userId = o.optString("userId", userId),
            hubId = HubCatalog.normalizeHubId(o.optString("hubId", "")),
            supplierCode = o.optString("supplierCode", ""),
            name = o.optString("name", ""),
            category = o.optString("category", ""),
            contactPerson = o.optString("contactPerson", ""),
            contactRole = o.optString("contactRole", ""),
            altContactPerson = o.optString("altContactPerson", ""),
            phone = o.optString("phone", ""),
            altPhone = o.optString("altPhone", ""),
            email = o.optString("email", ""),
            address = o.optString("address", ""),
            pinCode = o.optString("pinCode", ""),
            mapsLink = o.optString("mapsLink", ""),
            latitude = o.optDouble("latitude", 0.0),
            longitude = o.optDouble("longitude", 0.0),
            photoUri = o.optString("photoUri", ""),
            gstin = o.optString("gstin", ""),
            kycVerified = o.optBoolean("kycVerified", true),
            creditTerms = o.optString("creditTerms", ""),
            confirmedPriceNotes = o.optString("confirmedPriceNotes", ""),
            notes = o.optString("notes", ""),
            status = o.optString("status", SupplierStatus.ACTIVE),
            addedDate = o.optString("addedDate", ""),
            addedBy = o.optString("addedBy", ""),
            updatedAt = tsObj,
          )
        )
      }
    }

    return DmcDatasetSnapshot(
      exportedAtMillis = exportedAtMillis,
      exportedAtIso = exportedAtIso,
      userId = userId,
      sourceLabel = sourceLabel,
      routes = routes,
      shops = shops,
      orders = orders,
      stocks = stocks,
      products = products,
      payments = payments,
      supplierBills = supplierBills,
      suppliers = suppliers,
      updatedAtMillisByKey = updatedMap,
      hubs = hubs,
    )
  }

  private fun buildCsvExport(
    snapshot: DmcDatasetSnapshot,
    selected: Set<DmcEntityType>,
  ): String {
    val sb = StringBuilder()
    fun row(vararg cells: Any?) {
      sb.append(
        cells.joinToString(",") { cell ->
          val raw = cell?.toString().orEmpty()
          if (raw.contains(',') || raw.contains('"') || raw.contains('\n') || raw.contains('\r')) {
            "\"${raw.replace("\"", "\"\"")}\""
          } else {
            raw
          }
        }
      ).append('\n')
    }

    row("entityType", "id", "code", "nameOrTitle", "partyOrRoute", "status", "date", "amountOrQty", "phoneOrVehicle", "notesOrDetails")
    if (DmcEntityType.SHOPS in selected) {
      snapshot.shops.forEach { s ->
        row("shops", s.id, s.shopCode, s.name, s.routeId, s.status, s.lastOrderDate.ifBlank { s.enquiryDate }, "", s.phone, "${s.ownerName} | ${s.address}")
      }
    }
    if (DmcEntityType.ORDERS in selected) {
      snapshot.orders.forEach { o ->
        row("orders", o.id, o.orderCode, o.shopName, o.routeId, o.status, o.orderDate, o.totalAmount, o.shopCode, o.itemsSummary)
      }
    }
    if (DmcEntityType.ROUTES in selected) {
      snapshot.routes.forEach { r ->
        row("routes", r.id, r.id, r.name, r.driverName, if (r.isActive) "active" else "inactive", "", r.maxCrates, r.vehicle, "${r.dispatchWindow} | Stops=${r.stopOrderIds.size}")
      }
    }
    if (DmcEntityType.STOCKS in selected) {
      snapshot.stocks.forEach { st ->
        row("stocks", st.id, st.productCode, st.productName, st.category, "active", "", st.quantity, st.packSize, "Unit ₹${st.unitPrice}")
      }
    }
    if (DmcEntityType.PRODUCTS in selected) {
      snapshot.products.forEach { p ->
        row("products", p.id, p.productCode, p.name, p.category, p.status, p.addedDate, p.wholesalePrice, p.sku, "Stock=${p.stockQuantity}")
      }
    }
    if (DmcEntityType.PAYMENTS in selected) {
      snapshot.payments.forEach { pay ->
        row("payments", pay.id, pay.receiptCode, pay.partyName, pay.direction, pay.paymentMethod, pay.paymentDate, pay.amount, pay.phone, pay.note)
      }
    }
    if (DmcEntityType.SUPPLIER_BILLS in selected) {
      snapshot.supplierBills.forEach { b ->
        row("supplierBills", b.id, b.billNumber, b.supplierName, b.supplierCode, b.status, b.billDate, b.totalBilled - b.paidAmount, b.phone, "Due=${b.dueDate}")
      }
    }
    if (DmcEntityType.SUPPLIERS in selected) {
      snapshot.suppliers.forEach { sup ->
        row("suppliers", sup.id, sup.supplierCode, sup.name, sup.category, sup.status, sup.addedDate, "", sup.phone, sup.address)
      }
    }
    return sb.toString()
  }

  companion object {
    fun encodeHubsJson(hubs: List<HubProfile>): JSONArray = JSONArray().apply {
      hubs.distinctBy { HubCatalog.normalizeHubId(it.id) }.forEach { hub ->
        val cleanId = HubCatalog.normalizeHubId(hub.id)
        put(
          JSONObject().apply {
            put("id", cleanId)
            put("name", hub.name)
            put("code", hub.code)
            put("city", hub.city)
            put("state", hub.state)
            put("address", hub.address)
            put("latitude", hub.latitude)
            put("longitude", hub.longitude)
            put("isDefault", cleanId == HubCatalog.DEFAULT_HUB_ID)
            put("updatedAtMillis", hub.updatedAtMillis)
          }
        )
      }
    }

    fun decodeHubsJson(arr: JSONArray?): List<HubProfile> {
      if (arr == null) return emptyList()
      return buildList {
        for (i in 0 until arr.length()) {
          val obj = arr.optJSONObject(i) ?: continue
          val rawId = obj.optString("id", "").trim()
          if (rawId.isBlank()) continue
          val id = HubCatalog.normalizeHubId(rawId)
          add(
            HubProfile(
              id = id,
              name = obj.optString("name", id).trim().ifBlank { id },
              code = obj.optString("code", HubCatalog.DEFAULT_HUB_CODE).trim(),
              city = obj.optString("city", "").trim(),
              state = obj.optString("state", "").trim(),
              address = obj.optString("address", "").trim(),
              latitude = obj.optDouble("latitude", HubCatalog.DEFAULT_HUB_LAT),
              longitude = obj.optDouble("longitude", HubCatalog.DEFAULT_HUB_LNG),
              isDefault = when (val raw = obj.opt("isDefault")) {
                is Boolean -> raw
                is Number -> raw.toInt() != 0
                is String -> raw.equals("true", ignoreCase = true) || raw == "1"
                else -> id == HubCatalog.DEFAULT_HUB_ID
              },
              updatedAtMillis = obj.optLong("updatedAtMillis", 0L),
            )
          )
        }
      }
    }

    fun computeDataChecksumSha256(dataObj: JSONObject): String {
      val canonical = toCanonicalJsonString(dataObj)
      return sha256Hex(canonical.toByteArray(Charsets.UTF_8))
    }

    fun sha256Hex(bytes: ByteArray): String {
      val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
      return digest.joinToString("") { "%02x".format(it) }
    }

    fun toCanonicalJsonString(value: Any?): String = buildString {
      appendCanonical(value, this)
    }

    private fun appendCanonical(value: Any?, sb: StringBuilder) {
      when (value) {
        null, JSONObject.NULL -> sb.append("null")
        is JSONObject -> {
          sb.append('{')
          val keys = value.keys().asSequence().toList().sorted()
          keys.forEachIndexed { idx, key ->
            if (idx > 0) sb.append(',')
            sb.append(JSONObject.quote(key)).append(':')
            appendCanonical(value.opt(key), sb)
          }
          sb.append('}')
        }
        is JSONArray -> {
          sb.append('[')
          for (i in 0 until value.length()) {
            if (i > 0) sb.append(',')
            appendCanonical(value.opt(i), sb)
          }
          sb.append(']')
        }
        is String -> sb.append(JSONObject.quote(value))
        is Boolean -> sb.append(if (value) "true" else "false")
        is Int, is Long -> sb.append(value.toString())
        is Number -> {
          val d = value.toDouble()
          if (d.isNaN() || d.isInfinite()) {
            sb.append('0')
          } else if (abs(d - floor(d)) < 1e-9) {
            sb.append(d.roundToLong().toString())
          } else {
            val rounded = (d * 1_000_000.0).roundToLong() / 1_000_000.0
            sb.append(rounded.toString())
          }
        }
        else -> sb.append(JSONObject.quote(value.toString()))
      }
    }
  }
}
