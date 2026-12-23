# BACKUP & RECOVERY ARCHITECTURE & RUNBOOK

## 1. Structured Backup Directory Layout
Both Android app internal backup vault (`context.filesDir/B2B_TRANSPORT_BACKUPS/`), Android SAF user-selected laptop-synced/USB folder (`OpenDocumentTree`), and Laptop Local Server (`DATA_DIR/B2B_TRANSPORT_BACKUPS/`) follow the exact standardized hierarchy:

```
B2B_TRANSPORT_BACKUPS/
├── Full_Backups/
│   └── homely_full_backup_YYYYMMDD_HHMMSS.json
├── Selective_Exports/
│   ├── homely_selective_shops_YYYYMMDD_HHMMSS.json
│   └── homely_selective_shops_YYYYMMDD_HHMMSS.csv
├── Recovery_Points/
│   └── homely_recovery_pre_restore_YYYYMMDD_HHMMSS.json
└── Backup_Reports/
    ├── homely_backup_report_YYYYMMDD_HHMMSS.json
    └── homely_sync_report_YYYYMMDD_HHMMSS.json
```

## 2. Integrity Verification Format
Every DMC `.json` backup envelope contains:
- `schemaVersion`: `1`
- `app`: `"Homely by Homie"`
- `backupId`, `backupType`, `createdAt`, `createdAtMillis`, `createdBy`
- `checksumAlgorithm`: `"SHA-256"`
- `checksumSha256`: Hex SHA-256 digest computed deterministically over sorted keys of the `data` object (`routes`, `shops`, `orders`, `stocks`, `products`, `payments`, `supplierBills`, `suppliers`).
- `counts`: Per-entity counts & `totalRecords`.
- `data`: Canonical object containing arrays for each entity.

Before verification passes or any sync/restore begins, `DmcBackupEngine.verifyBackupJson(...)` re-serializes `data` deterministically with sorted keys and confirms `computedSha256 == checksumSha256`. Legacy backups exported before DMC (flat `{ "shops": [...], ... }` without wrapper) are validated structurally and clearly labeled `"Legacy format (no envelope checksum)"`.

## 3. Android Browser / Local Storage Compliance (Play Policy)
- Android prohibits silent background writes to arbitrary external paths without legacy broad storage permissions (`WRITE_EXTERNAL_STORAGE` / `MANAGE_EXTERNAL_STORAGE`).
- **DMC uses two compliant mechanisms:**
  1. **User-Authorized Folder Tree (`OpenDocumentTree`):** Administrator picks any folder once (e.g., `Downloads/HomelyBackups`, Google Drive folder, OneDrive/Syncthing synced laptop folder, or USB OTG drive). Android SAF creates `B2B_TRANSPORT_BACKUPS/{Full_Backups,Selective_Exports,Recovery_Points,Backup_Reports}` inside it automatically whenever backups/exports are saved.
  2. **Single-File Save (`CreateDocument`) & Share Sheet (`FileProvider`) + LAN Laptop Direct Push (`/api/dmc/backups`):** Immediately writes files straight onto the laptop hard drive whenever Laptop Server is reachable.

## 4. Standard Operating Procedure: Recovery
1. Open **Data Management Centre -> Recovery** tab (requires Admin PIN unlock).
2. Select a verified backup from the list (or load an external `.json` backup via document picker).
3. Tap **Verify Integrity** to validate SHA-256 checksum & record structure.
4. Tap **Preview Restore** to review record counts, conflicts, and any immutable cloud `delivered`/`rejected` order restrictions.
5. Type `RESTORE` (or confirm explicit modal) and tap **Confirm Safe Restore**.
6. System automatically executes:
   - Step 1: Create `PRE_RESTORE` backup of current live data in `Recovery_Points/`.
   - Step 2: Restore eligible records without overwriting newer records unless explicitly overridden.
   - Step 3: Verify restored records against target snapshot and append immutable `RESTORE` audit record.

## 5. Source Code Rollback Point (Phase 2)
Created prior to Data Management Centre implementation:
- Archive path: `/tmp/homely_phase2_recovery_point.tar.gz`
- SHA-256: `0dd0314ad4f3243a3d02baf832f213e7b051003509ceef02c8cf1b0d8e9a914a`
- Rollback command if ever needed: `tar -xzf /tmp/homely_phase2_recovery_point.tar.gz -C /app/applet`
