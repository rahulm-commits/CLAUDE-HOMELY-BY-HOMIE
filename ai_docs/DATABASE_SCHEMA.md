# DATABASE SCHEMA REFERENCE

> **Strict Rule:** Do not modify schemas in `HomelyDatabase` (`homely_local.db`, version 9), `firestore.rules`, or core SQLite tables in `laptop_server/server.py` (`homely_laptop.db`) unless explicitly performing a planned migration.

---

## 1. Google Cloud Firestore (`firestore.rules`)
All documents live under `/users/{userId}/<collection>/{docId}`, enforced by `isOwner(userId)` (`request.auth != null && request.auth.uid == userId`), strict key whitelists (`keys().hasOnly(...)` / `hasAll(...)`), and `isValidTimestamp`.

1. **`shops/{shopId}`**: `userId`, `shopCode`, `name`, `ownerName`, `phone`, `secondaryPhone`, `address`, `pinCode`, `routeId`, `photoUri`, `latitude`, `longitude`, `note`, `status` (`active|inactive|deleted`), `inquiryStatus` (`pending_inquiry|confirmed|unattended|no_order`), `enquiryDate`, `callDate`, `lastOrderDate`, `lastCallDate`, `confirmedPriceNotes`, `mapsLink`, `addedBy`, `createdAt`, `updatedAt`.
2. **`orders/{orderId}`**: `userId`, `orderCode`, `shopId`, `shopCode`, `shopName`, `routeId`, `status` (`pending|confirmed|delivered|rejected`), `totalAmount`, `itemCount`, `itemsSummary`, `orderDate`, `note`, `createdAt`, `updatedAt`.
   - **Rule Guard:** Orders with `existing().status in ['delivered', 'rejected']` reject Firestore `update` writes to preserve immutable delivery history.
3. **`stocks/{stockId}`**: `userId`, `productCode`, `productName`, `packSize`, `category`, `quantity`, `minThreshold`, `unitPrice`, `createdAt`, `updatedAt`.
4. **`meta/{metaId}`**: `userId`, `shopRegTarget`, `vehiclesToDispatch`, `vehiclesOnRoad`, `returnsCollected`, `toCollectAmount`, `toCollectShops`, `toSuppliersAmount`, `toSuppliersCount`, `seeded`, `createdAt`, `updatedAt`.
5. **`products/{productId}`**: `userId`, `productCode`, `sku`, `barcode`, `name`, `category`, `brand`, `baseUnit`, `sellingUnit`, `casePack`, `packSize`, `wholesalePrice`, `mrp`, `stockQuantity`, `minThreshold`, `photoUri`, `notes`, `status` (`active|inactive|draft`), `salesVelocity`, `hasVariants`, `variantsJson`, `addedDate`, `createdAt`, `updatedAt`.
6. **`payments/{paymentId}`**: `userId`, `receiptCode`, `direction` (`collect|pay_supplier`), `partyId`, `partyCode`, `partyName`, `contactName`, `phone`, `invoiceRef`, `amount` (> 0), `paymentMethod` (`cash|upi|bank|cheque`), `referenceNumber`, `paymentDate`, `recordedBy`, `note`, `createdAt`, `updatedAt`.
7. **`supplierBills/{billId}`**: `userId`, `supplierCode`, `supplierName`, `contactPerson`, `phone`, `location`, `category`, `billNumber`, `totalBilled`, `paidAmount`, `billDate`, `dueDate`, `status` (`pending|overdue|settled`), `notes`, `createdAt`, `updatedAt`.
8. **`suppliers/{supplierId}`**: `userId`, `supplierCode`, `name`, `category`, `contactPerson`, `contactRole`, `altContactPerson`, `phone`, `altPhone`, `email`, `address`, `pinCode`, `mapsLink`, `latitude`, `longitude`, `photoUri`, `gstin`, `kycVerified`, `creditTerms`, `confirmedPriceNotes`, `notes`, `status` (`active|inactive|deleted`), `addedDate`, `addedBy`, `createdAt`, `updatedAt`.
9. **`routes/{routeId}`**: `userId`, `name`, `vehicle`, `maxCrates`, `driverName`, `driverPhone`, `dispatchWindow`, `stagingBay`, `colorIndex`, `isActive`, `stopOrderIds` (list of ordered shop IDs), `createdAt`, `updatedAt`.

---

## 2. Android Core Room Database (`homely_local.db`, Version 9)
Contains 17 entities (zero modifications allowed by DMC):
- **Pending Offline Queues:** `pending_shops`, `pending_orders`, `pending_routes`, `pending_stock_updates`, `pending_products`, `pending_payments`, `pending_supplier_bills`, `pending_suppliers`.
- **Cached Offline Mirrors:** `cached_shops`, `cached_orders`, `delivery_routes`, `cached_stocks`, `cached_meta`, `cached_products`, `cached_payments`, `cached_supplier_bills`, `cached_suppliers`.

---

## 3. Laptop Server Core SQLite (`homely_laptop.db`)
- Core tables: `shops`, `orders`, `routes`, `products`, `payments`, `supplier_bills`, `suppliers`.
- Auto-synced snapshots inside `DATA_DIR`: `homely_data.json` & `homely_shops.csv`.

---

## 4. Independent DMC Room Database (`dmc_module.db`, Version 1)
Isolated completely from `homely_local.db`:
- **`dmc_backup_records`**: `id` (PK), `backupType` (`FULL|SELECTIVE|PRE_RESTORE|SCHEDULED`), `folderCategory` (`Full_Backups|Selective_Exports|Recovery_Points|Backup_Reports`), `fileName`, `relativePath`, `localFilePath`, `safUri`, `format` (`JSON|CSV`), `fileSizeBytes`, `sha256Checksum`, `recordCount`, `includedEntitiesCsv`, `createdAtMillis`, `createdBy`, `verifiedAtMillis`, `verificationStatus` (`VERIFIED|FAILED|UNVERIFIED`), `notes`.
- **`dmc_audit_logs`** *(Append-Only Immutable)*: `id` (PK), `timestampMillis`, `adminIdentity`, `operationType`, `targetEntity`, `summary`, `status` (`SUCCESS|FAILED|BLOCKED`), `detailsJson`, `previousEntryHash`, `entryHash`.
  - Exposes ONLY `@Insert` and `@Query` in `DmcDao` (no `@Update`, no `@Delete`).
- **`dmc_sync_reports`**: `id` (PK), `generatedAtMillis`, `adminIdentity`, `sourceLabel`, `summary`, `missingOnServerCount`, `missingLocalCount`, `modifiedNewerLocalCount`, `modifiedNewerServerCount`, `conflictCount`, `appliedCount`, `skippedNewerServerCount`, `reportFilePath`, `reportJson`.

Laptop Server DMC Tables (in `homely_laptop.db`, added non-destructively via `dmc_extension.py`):
- `dmc_backups`, `dmc_audit_logs`, `dmc_sync_reports`.
